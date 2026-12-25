package com.band7.installer.protocol

import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream

enum class InstallMode(
    val modeByte: Byte,
    val label: String,
    val shortLabel: String,
    val description: String,
    val isDangerous: Boolean = false
) {
    WATCHFACE_OR_MB7_BIN(
        modeByte = HuamiConstants.MODE_WATCHFACE_OR_MB7_APP,
        label = "表盘 / 手环7小程序 (0x08)",
        shortLabel = "标准安装 (0x08)",
        description = "小米手环 7 通用格式，适合绝大多数 .bin 表盘和第三方小程序"
    ),
    ZEPPOS_APP(
        modeByte = HuamiConstants.MODE_ZEPPOS_APP,
        label = "Zepp OS 应用包 (0xA0)",
        shortLabel = "应用包 (0xA0)",
        description = "适合 Zepp OS 原生 .zab 打包应用"
    ),
    FIRMWARE_UIHH(
        modeByte = HuamiConstants.MODE_FIRMWARE_UIHH,
        label = "固件升级包 (0xFD)",
        shortLabel = "固件升级 (0xFD)",
        description = "高风险：仅用于与小米手环 7 型号严格匹配的固件包",
        isDangerous = true
    )
}

enum class PackageKind(val label: String) {
    APP("小程序"),
    WATCHFACE("表盘"),
    FIRMWARE("固件包"),
    UNKNOWN("安装包")
}

data class ParsedPackage(
    val fileName: String,
    val payload: ByteArray,
    val crc32: Int,
    val detectedMode: InstallMode,
    val kind: PackageKind = PackageKind.UNKNOWN,
    val summary: String,
    val appId: String? = null,
    val appName: String? = null,
    val appDescription: String? = null,
    val appAuthor: String? = null,
    val appVersion: String? = null,
    val iconBytes: ByteArray? = null,
    val previewBytes: ByteArray? = null,
    val extractedInnerName: String? = null,
    val warnings: List<String> = emptyList()
) {
    val sizeBytes: Int get() = payload.size
    val crc32Hex: String get() = String.format("%08X", crc32)
    val displayTitle: String
        get() = appName?.takeIf { it.isNotBlank() }
            ?: extractedInnerName?.substringAfterLast('/')?.substringBeforeLast('.')
            ?: fileName.substringBeforeLast('.')

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ParsedPackage) return false
        return fileName == other.fileName &&
            crc32 == other.crc32 &&
            detectedMode == other.detectedMode &&
            payload.contentEquals(other.payload)
    }

    override fun hashCode(): Int {
        var result = fileName.hashCode()
        result = 31 * result + payload.contentHashCode()
        result = 31 * result + crc32
        result = 31 * result + detectedMode.hashCode()
        return result
    }
}

object PackageParser {
    private const val MAX_PACKAGE_BYTES = 32 * 1024 * 1024

    fun parse(fileName: String, rawBytes: ByteArray): Result<ParsedPackage> {
        if (rawBytes.isEmpty()) {
            return Result.failure(IllegalArgumentException("所选文件为空"))
        }
        if (rawBytes.size > MAX_PACKAGE_BYTES) {
            return Result.failure(IllegalArgumentException("文件超过 32 MB，可能不是小米手环 7 的安装包"))
        }

        val lowerName = fileName.lowercase()
        val isZipMagic = rawBytes.size >= 4 &&
            rawBytes[0] == 0x50.toByte() &&
            rawBytes[1] == 0x4B.toByte() &&
            rawBytes[2] == 0x03.toByte() &&
            rawBytes[3] == 0x04.toByte()

        val isUihhMagic = rawBytes.size >= 4 &&
            rawBytes[0] == 'U'.code.toByte() &&
            rawBytes[1] == 'I'.code.toByte() &&
            rawBytes[2] == 'H'.code.toByte() &&
            rawBytes[3] == 'H'.code.toByte()

        return when {
            isUihhMagic -> parseUihh(fileName, rawBytes)
            isZipMagic -> parseZipLikePackage(fileName, rawBytes)
            lowerName.endsWith(".zip") || lowerName.endsWith(".zab") ->
                parseRawBinary(fileName, rawBytes, listOf("文件后缀是压缩包，但内容并非标准 ZIP"))
            else -> parseRawBinary(fileName, rawBytes)
        }
    }

    private fun parseUihh(fileName: String, rawBytes: ByteArray): Result<ParsedPackage> {
        return Result.success(
            ParsedPackage(
                fileName = fileName,
                payload = rawBytes,
                crc32 = ByteUtils.crc32(rawBytes),
                detectedMode = InstallMode.FIRMWARE_UIHH,
                kind = PackageKind.FIRMWARE,
                summary = "已自动识别为小米手环 7 固件包",
                warnings = listOf("固件刷写存在风险，请务必确认该固件适配你的手环 7 型号（标准版 / NFC 版）")
            )
        )
    }

    private fun parseRawBinary(
        fileName: String,
        rawBytes: ByteArray,
        extraWarnings: List<String> = emptyList()
    ): Result<ParsedPackage> {
        val crc = ByteUtils.crc32(rawBytes)
        val warnings = extraWarnings.toMutableList()
        if (!fileName.lowercase().endsWith(".bin")) {
            warnings.add("非 .bin 文件，请确认它适配小米手环 7")
        }
        val kind = if (fileName.contains("表盘") || fileName.lowercase().contains("wf") || fileName.lowercase().contains("watchface")) {
            PackageKind.WATCHFACE
        } else {
            PackageKind.UNKNOWN
        }
        return Result.success(
            ParsedPackage(
                fileName = fileName,
                payload = rawBytes,
                crc32 = crc,
                detectedMode = InstallMode.WATCHFACE_OR_MB7_BIN,
                kind = kind,
                summary = if (kind == PackageKind.WATCHFACE) "已自动识别为手环 7 表盘" else "已自动识别为手环 7 安装包",
                warnings = warnings
            )
        )
    }

    /**
     * Handles both:
     * 1) Compiled Xiaomi Smart Band 7 `.bin` packages (which are ZIP archives containing `app.json`!)
     * 2) `.zip` wrappers containing a single `.bin` file
     * 3) `.zab` / `.zip` Zepp OS packages
     */
    private fun parseZipLikePackage(fileName: String, zipBytes: ByteArray): Result<ParsedPackage> {
        val lowerName = fileName.lowercase()
        val isBinExt = lowerName.endsWith(".bin")
        val isZabExt = lowerName.endsWith(".zab")

        var appJsonText: String? = null
        val binEntries = mutableListOf<Pair<String, ByteArray>>()
        val imageEntries = LinkedHashMap<String, ByteArray>()
        var nestedDeviceZip: ByteArray? = null
        var hasDeviceAppDir = false

        try {
            ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory) {
                        val normName = entry.name.replace("\\", "/")
                        val lower = normName.lowercase()
                        if (!lower.contains("__macosx")) {
                            when {
                                lower.endsWith("app.json") ||
                                    lower.endsWith("manifest.json") ||
                                    lower.endsWith("watchface.json") -> {
                                    if (appJsonText == null || lower.endsWith("app.json")) {
                                        appJsonText = readEntryBytes(zis, 256 * 1024).toString(Charsets.UTF_8)
                                    }
                                }
                                lower.endsWith(".bin") -> {
                                    binEntries.add(normName to readEntryBytes(zis, MAX_PACKAGE_BYTES))
                                }
                                lower.endsWith("device.zip") -> {
                                    nestedDeviceZip = readEntryBytes(zis, MAX_PACKAGE_BYTES)
                                }
                                isCandidateImagePath(lower) -> {
                                    if (imageEntries.size < 40 || isPriorityImagePath(lower)) {
                                        val img = readEntryBytes(zis, 1024 * 1024)
                                        if (img.isNotEmpty()) imageEntries[normName] = img
                                    }
                                }
                            }
                            if (lower.contains("device-app") || lower.endsWith(".zpk")) {
                                hasDeviceAppDir = true
                            }
                        }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
        } catch (e: Exception) {
            return Result.failure(IllegalArgumentException("安装包解析失败: ${e.message}"))
        }

        // If this is a `.zab` / wrapper containing `device.zip`, inspect it for metadata & preview too
        if (nestedDeviceZip != null) {
            extractImagesAndMetaFromZip(nestedDeviceZip!!, imageEntries) { nestedJson ->
                if (appJsonText == null) appJsonText = nestedJson
            }
        }

        val meta = appJsonText?.let { extractAppMetadata(it) }
        val (iconBytes, previewBytes) = pickIconAndPreview(meta?.iconPath, meta?.previewPath, imageEntries)

        // Case 1: Compiled Band 7 `.bin` (or zip with app.json)
        if (meta != null || isBinExt) {
            val kind = when (meta?.appType?.lowercase()) {
                "watchface" -> PackageKind.WATCHFACE
                "app" -> PackageKind.APP
                else -> PackageKind.UNKNOWN
            }
            // CRITICAL: Xiaomi Smart Band 7 installs compiled `.bin` watchfaces AND mini-apps with mode 0x08!
            // Only `.zab` archives use 0xA0.
            val mode = if (isZabExt) InstallMode.ZEPPOS_APP else InstallMode.WATCHFACE_OR_MB7_BIN
            val summary = buildString {
                append("小米手环 7 ")
                append(kind.label)
                meta?.appVersion?.let { append(" · v$it") }
            }
            return Result.success(
                ParsedPackage(
                    fileName = fileName,
                    payload = zipBytes,
                    crc32 = ByteUtils.crc32(zipBytes),
                    detectedMode = mode,
                    kind = kind,
                    summary = summary,
                    appId = meta?.appId,
                    appName = meta?.appName,
                    appDescription = meta?.description,
                    appAuthor = meta?.author,
                    appVersion = meta?.appVersion,
                    iconBytes = iconBytes,
                    previewBytes = previewBytes
                )
            )
        }

        // Case 2: A zip wrapper containing a single `.bin` file inside (common on BandBBS)
        if (binEntries.size == 1 && !isZabExt) {
            val (innerName, innerBytes) = binEntries[0]
            // Recursively parse the inner `.bin` so we can read its app.json & icon too!
            val innerParsed = parse(innerName.substringAfterLast('/'), innerBytes).getOrNull()
            if (innerParsed != null) {
                return Result.success(
                    innerParsed.copy(
                        fileName = fileName,
                        extractedInnerName = innerName,
                        iconBytes = innerParsed.iconBytes ?: iconBytes,
                        previewBytes = innerParsed.previewBytes ?: previewBytes,
                        summary = "已自动提取 · ${innerParsed.summary}"
                    )
                )
            }
            return Result.success(
                ParsedPackage(
                    fileName = fileName,
                    payload = innerBytes,
                    crc32 = ByteUtils.crc32(innerBytes),
                    detectedMode = InstallMode.WATCHFACE_OR_MB7_BIN,
                    kind = PackageKind.UNKNOWN,
                    summary = "已自动提取内部安装包",
                    extractedInnerName = innerName,
                    iconBytes = iconBytes,
                    previewBytes = previewBytes
                )
            )
        }

        if (binEntries.size > 1) {
            return Result.failure(
                IllegalArgumentException(
                    "压缩包内包含 ${binEntries.size} 个 .bin 文件，请先解压后再选择要安装的那一个"
                )
            )
        }

        if (isZabExt || hasDeviceAppDir) {
            return Result.success(
                ParsedPackage(
                    fileName = fileName,
                    payload = zipBytes,
                    crc32 = ByteUtils.crc32(zipBytes),
                    detectedMode = InstallMode.ZEPPOS_APP,
                    kind = PackageKind.APP,
                    summary = "Zepp OS 应用包",
                    iconBytes = iconBytes,
                    previewBytes = previewBytes
                )
            )
        }

        return Result.success(
            ParsedPackage(
                fileName = fileName,
                payload = zipBytes,
                crc32 = ByteUtils.crc32(zipBytes),
                detectedMode = InstallMode.WATCHFACE_OR_MB7_BIN,
                kind = PackageKind.UNKNOWN,
                summary = "压缩包（未检测到清单信息）",
                iconBytes = iconBytes,
                previewBytes = previewBytes,
                warnings = listOf("未在压缩包内找到 app.json 或 .bin，请确认是否为小米手环 7 安装包")
            )
        )
    }

    private fun isCandidateImagePath(lower: String): Boolean {
        return lower.endsWith(".png") ||
            lower.endsWith(".jpg") ||
            lower.endsWith(".jpeg") ||
            lower.endsWith(".webp") ||
            lower.endsWith(".tga")
    }

    private fun isPriorityImagePath(lower: String): Boolean {
        return lower.contains("icon") ||
            lower.contains("preview") ||
            lower.contains("cover") ||
            lower.contains("thumb") ||
            lower.contains("bg") ||
            lower.contains("background")
    }

    private fun extractImagesAndMetaFromZip(
        nestedZip: ByteArray,
        imageEntries: LinkedHashMap<String, ByteArray>,
        onJsonFound: (String) -> Unit
    ) {
        runCatching {
            ZipInputStream(ByteArrayInputStream(nestedZip)).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory) {
                        val normName = entry.name.replace("\\", "/")
                        val lower = normName.lowercase()
                        if (!lower.contains("__macosx")) {
                            when {
                                lower.endsWith("app.json") ||
                                    lower.endsWith("manifest.json") ||
                                    lower.endsWith("watchface.json") -> {
                                    onJsonFound(readEntryBytes(zis, 256 * 1024).toString(Charsets.UTF_8))
                                }
                                isCandidateImagePath(lower) -> {
                                    if (imageEntries.size < 60 || isPriorityImagePath(lower)) {
                                        val img = readEntryBytes(zis, 1024 * 1024)
                                        if (img.isNotEmpty() && !imageEntries.containsKey(normName)) {
                                            imageEntries[normName] = img
                                        }
                                    }
                                }
                            }
                        }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
        }
    }

    /**
     * Picks the best displayable icon and watchface/screen preview from ZIP image entries,
     * decoding Zepp OS proprietary TGA images automatically when encountered.
     */
    private fun pickIconAndPreview(
        iconPath: String?,
        previewPath: String?,
        images: Map<String, ByteArray>
    ): Pair<ByteArray?, ByteArray?> {
        if (images.isEmpty()) return null to null

        val decoded = LinkedHashMap<String, ZeppImageDecoder.ImageInfo>()
        for ((name, bytes) in images) {
            ZeppImageDecoder.decodeToDisplayable(bytes)?.let { decoded[name] = it }
        }
        if (decoded.isEmpty()) return null to null

        // 1) Best icon
        val iconEntry = iconPath?.takeIf { it.isNotBlank() }?.let { raw ->
            val target = raw.substringAfterLast('/').lowercase()
            decoded.entries.firstOrNull { it.key.lowercase().endsWith(target) }
        } ?: decoded.entries.firstOrNull { it.key.lowercase().contains("icon") }
            ?: decoded.entries.firstOrNull { (_, info) ->
                info.width in 32..256 && info.height in 32..256 &&
                    kotlin.math.abs(info.width - info.height) <= info.width / 3
            }

        // 2) Best preview (prefer explicit preview/cover/thumb, then tall Band 7 background/screen, then largest)
        val previewEntry = previewPath?.takeIf { it.isNotBlank() }?.let { raw ->
            val target = raw.substringAfterLast('/').lowercase()
            decoded.entries.firstOrNull { it.key.lowercase().endsWith(target) }
        } ?: decoded.entries.firstOrNull { it.key.lowercase().contains("preview") }
            ?: decoded.entries.firstOrNull { it.key.lowercase().contains("cover") }
            ?: decoded.entries.firstOrNull { it.key.lowercase().contains("thumb") }
            ?: decoded.entries.filter { (_, info) ->
                // Band 7 full screen is 192x490 (aspect ~2.55)
                info.height >= 240 && info.height > info.width * 1.35
            }.maxByOrNull { (_, info) -> info.width * info.height }
            ?: decoded.entries.firstOrNull {
                val l = it.key.lowercase()
                l.contains("bg") || l.contains("background")
            }

        val finalIcon = iconEntry?.value?.displayBytes
        val finalPreview = previewEntry?.value?.displayBytes
            ?: if (iconEntry == null) decoded.values.maxByOrNull { it.width * it.height }?.displayBytes else null

        return finalIcon to finalPreview
    }

    private data class AppMeta(
        val appId: String?,
        val appName: String?,
        val description: String?,
        val author: String?,
        val appType: String?,
        val appVersion: String?,
        val iconPath: String?,
        val previewPath: String?
    )

    private fun extractAppMetadata(jsonText: String): AppMeta? {
        return try {
            val root = JSONObject(jsonText)
            val appObj = root.optJSONObject("app") ?: root
            val i18n = root.optJSONObject("i18n") ?: appObj.optJSONObject("i18n")
            val zh = i18n?.optJSONObject("zh-CN") ?: i18n?.optJSONObject("zh_CN") ?: i18n?.optJSONObject("zh")
            val en = i18n?.optJSONObject("en-US") ?: i18n?.optJSONObject("en_US") ?: i18n?.optJSONObject("en")

            val id = if (appObj.has("appId")) appObj.opt("appId")?.toString()
                else if (appObj.has("id")) appObj.opt("id")?.toString() else null

            val rawName = appObj.optString("appName").takeIf { it.isNotBlank() }
                ?: appObj.optString("name").takeIf { it.isNotBlank() }
            val name = zh?.optString("appName")?.takeIf { it.isNotBlank() }
                ?: zh?.optString("name")?.takeIf { it.isNotBlank() }
                ?: rawName
                ?: en?.optString("appName")?.takeIf { it.isNotBlank() }
                ?: en?.optString("name")?.takeIf { it.isNotBlank() }

            val description = zh?.optString("description")?.takeIf { it.isNotBlank() }
                ?: appObj.optString("description").takeIf { it.isNotBlank() }
                ?: root.optString("description").takeIf { it.isNotBlank() }
                ?: en?.optString("description")?.takeIf { it.isNotBlank() }

            val author = appObj.optString("vender").takeIf { it.isNotBlank() }
                ?: appObj.optString("vendor").takeIf { it.isNotBlank() }
                ?: appObj.optString("author").takeIf { it.isNotBlank() }
                ?: root.optString("author").takeIf { it.isNotBlank() }

            val type = appObj.optString("appType").takeIf { it.isNotBlank() }
                ?: appObj.optString("type").takeIf { it.isNotBlank() }
            val icon = appObj.optString("icon").takeIf { it.isNotBlank() }
            val preview = appObj.optString("preview").takeIf { it.isNotBlank() }
                ?: root.optString("preview").takeIf { it.isNotBlank() }
            val versionObj = appObj.optJSONObject("version")
            val version = versionObj?.optString("name")?.takeIf { it.isNotBlank() }
                ?: appObj.optString("version").takeIf { it.isNotBlank() }
            AppMeta(
                appId = id,
                appName = name,
                description = description,
                author = author,
                appType = type,
                appVersion = version,
                iconPath = icon,
                previewPath = preview
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun readEntryBytes(zis: ZipInputStream, maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (true) {
            val read = zis.read(buf)
            if (read <= 0) break
            total += read
            if (total > maxBytes) {
                throw IllegalArgumentException("压缩包解压后体积超出限制")
            }
            out.write(buf, 0, read)
        }
        return out.toByteArray()
    }
}
