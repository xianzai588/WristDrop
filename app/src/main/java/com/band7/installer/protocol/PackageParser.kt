package com.band7.installer.protocol

import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.Locale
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
    val crc32Hex: String get() = String.format(Locale.US, "%08X", crc32)
    val displayTitle: String
        get() = appName?.takeIf { it.isNotBlank() }
            ?: extractedInnerName?.substringAfterLast('/')?.substringBeforeLast('.')?.ifBlank { null }
            ?: fileName.substringBeforeLast('.').ifBlank { fileName }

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
    private const val MAX_IMAGE_ENTRIES = 80
    private const val MAX_SINGLE_IMAGE_BYTES = 1024 * 1024
    private const val MAX_TOTAL_IMAGE_BYTES = 6 * 1024 * 1024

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
        var appJsonIsPrimary = false
        var appJsonDepth = Int.MAX_VALUE
        val binEntries = mutableListOf<Pair<String, ByteArray>>()
        val imageEntries = LinkedHashMap<String, ByteArray>()
        var totalImageBytes = 0
        var nestedDeviceZip: ByteArray? = null
        var nestedDeviceZipDepth = Int.MAX_VALUE
        var hasDeviceAppDir = false

        try {
            ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory) {
                        val normName = entry.name.replace("\\", "/").trimStart('/')
                        val lower = normName.lowercase()
                        val baseName = lower.substringAfterLast('/')
                        val depth = lower.count { it == '/' }
                        if (!lower.contains("__macosx")) {
                            when {
                                baseName == "app.json" ||
                                    baseName == "manifest.json" ||
                                    baseName == "watchface.json" -> {
                                    val isPrimary = baseName == "app.json"
                                    val shouldTake = appJsonText == null ||
                                        (isPrimary && (!appJsonIsPrimary || depth < appJsonDepth)) ||
                                        (isPrimary == appJsonIsPrimary && depth < appJsonDepth)
                                    if (shouldTake) {
                                        appJsonText = readEntryBytes(zis, 256 * 1024).toString(Charsets.UTF_8)
                                        appJsonIsPrimary = isPrimary
                                        appJsonDepth = depth
                                    }
                                }
                                baseName.endsWith(".bin") -> {
                                    binEntries.add(normName to readEntryBytes(zis, MAX_PACKAGE_BYTES))
                                }
                                baseName == "device.zip" -> {
                                    if (nestedDeviceZip == null || depth < nestedDeviceZipDepth) {
                                        nestedDeviceZip = readEntryBytes(zis, MAX_PACKAGE_BYTES)
                                        nestedDeviceZipDepth = depth
                                    }
                                }
                                isCandidateImagePath(lower) -> {
                                    val priority = isPriorityImagePath(baseName)
                                    if ((imageEntries.size < MAX_IMAGE_ENTRIES && totalImageBytes < MAX_TOTAL_IMAGE_BYTES) || priority) {
                                        val img = readEntryBytes(zis, MAX_SINGLE_IMAGE_BYTES)
                                        if (img.isNotEmpty() && (priority || totalImageBytes + img.size <= MAX_TOTAL_IMAGE_BYTES)) {
                                            imageEntries[normName] = img
                                            totalImageBytes += img.size
                                        }
                                    }
                                }
                            }
                            if (lower.contains("device-app") || baseName.endsWith(".zpk")) {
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
        nestedDeviceZip?.let { nested ->
            extractImagesAndMetaFromZip(nested, imageEntries, totalImageBytes) { nestedJson, isPrimary ->
                if (appJsonText == null || (isPrimary && !appJsonIsPrimary)) {
                    appJsonText = nestedJson
                    appJsonIsPrimary = isPrimary
                }
            }
        }

        val meta = appJsonText?.let { extractAppMetadata(it) }
        // Targeted second pass if app.json declares an icon/preview path missed by the initial budget
        if (meta != null) {
            val wantedPaths = listOfNotNull(meta.iconPath, meta.previewPath).filter { it.isNotBlank() }
            val missing = wantedPaths.filter { raw -> findImageKey(imageEntries.keys, raw) == null }
            if (missing.isNotEmpty()) {
                extractSpecificImages(zipBytes, missing, imageEntries)
                nestedDeviceZip?.let { extractSpecificImages(it, missing, imageEntries) }
            }
        }

        val resolvedKind = when (meta?.appType?.lowercase()) {
            "watchface" -> PackageKind.WATCHFACE
            "app" -> PackageKind.APP
            else -> if (isZabExt || hasDeviceAppDir) PackageKind.APP else PackageKind.UNKNOWN
        }
        val (iconBytes, previewBytes) = pickIconAndPreview(
            kind = resolvedKind,
            iconPath = meta?.iconPath,
            previewPath = meta?.previewPath,
            images = imageEntries
        )

        // Case 1: Compiled Band 7 `.bin` (or zip with app.json)
        if (meta != null || isBinExt) {
            val kind = if (resolvedKind == PackageKind.UNKNOWN && isBinExt) PackageKind.UNKNOWN else resolvedKind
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

    private fun isPriorityImagePath(baseName: String): Boolean {
        return baseName.contains("icon") ||
            baseName.contains("preview") ||
            baseName.contains("cover") ||
            baseName.contains("thumb") ||
            baseName.contains("bg") ||
            baseName.contains("background")
    }

    private fun extractImagesAndMetaFromZip(
        nestedZip: ByteArray,
        imageEntries: LinkedHashMap<String, ByteArray>,
        initialImageBytes: Int,
        onJsonFound: (json: String, isPrimary: Boolean) -> Unit
    ) {
        var totalImageBytes = initialImageBytes
        var foundPrimaryJson = false
        var bestJsonDepth = Int.MAX_VALUE
        runCatching {
            ZipInputStream(ByteArrayInputStream(nestedZip)).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory) {
                        val normName = entry.name.replace("\\", "/").trimStart('/')
                        val lower = normName.lowercase()
                        val baseName = lower.substringAfterLast('/')
                        val depth = lower.count { it == '/' }
                        if (!lower.contains("__macosx")) {
                            when {
                                baseName == "app.json" ||
                                    baseName == "manifest.json" ||
                                    baseName == "watchface.json" -> {
                                    val isPrimary = baseName == "app.json"
                                    val shouldTake = (isPrimary && (!foundPrimaryJson || depth < bestJsonDepth)) ||
                                        (isPrimary == foundPrimaryJson && depth < bestJsonDepth)
                                    if (shouldTake) {
                                        onJsonFound(readEntryBytes(zis, 256 * 1024).toString(Charsets.UTF_8), isPrimary)
                                        foundPrimaryJson = isPrimary
                                        bestJsonDepth = depth
                                    }
                                }
                                isCandidateImagePath(lower) -> {
                                    val priority = isPriorityImagePath(baseName)
                                    if (((imageEntries.size < MAX_IMAGE_ENTRIES + 20 && totalImageBytes < MAX_TOTAL_IMAGE_BYTES) || priority) &&
                                        !imageEntries.containsKey(normName)
                                    ) {
                                        val img = readEntryBytes(zis, MAX_SINGLE_IMAGE_BYTES)
                                        if (img.isNotEmpty() && (priority || totalImageBytes + img.size <= MAX_TOTAL_IMAGE_BYTES)) {
                                            imageEntries[normName] = img
                                            totalImageBytes += img.size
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

    private fun extractSpecificImages(
        zipBytes: ByteArray,
        wantedRawPaths: List<String>,
        imageEntries: LinkedHashMap<String, ByteArray>
    ) {
        val wantedNorm = wantedRawPaths.map { it.replace("\\", "/").trimStart('/').lowercase() }.toSet()
        val wantedBase = wantedRawPaths.map { it.replace("\\", "/").substringAfterLast('/').lowercase() }.toSet()
        runCatching {
            ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory) {
                        val normName = entry.name.replace("\\", "/").trimStart('/')
                        val lower = normName.lowercase()
                        val base = lower.substringAfterLast('/')
                        if (!lower.contains("__macosx") &&
                            isCandidateImagePath(lower) &&
                            !imageEntries.containsKey(normName) &&
                            (lower in wantedNorm || base in wantedBase)
                        ) {
                            val img = readEntryBytes(zis, MAX_SINGLE_IMAGE_BYTES)
                            if (img.isNotEmpty()) imageEntries[normName] = img
                        }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
        }
    }

    private fun findImageKey(keys: Collection<String>, rawPath: String): String? {
        val normTarget = rawPath.replace("\\", "/").trimStart('/').lowercase()
        val baseTarget = normTarget.substringAfterLast('/')
        return keys.firstOrNull { it.lowercase() == normTarget }
            ?: keys.firstOrNull { it.lowercase().endsWith("/$normTarget") }
            ?: keys.firstOrNull { it.lowercase().substringAfterLast('/') == baseTarget }
    }

    /**
     * Picks the best displayable icon and watchface/screen preview from ZIP image entries,
     * decoding Zepp OS proprietary TGA images automatically and skipping blank/AOD/mask layers.
     *
     * - For mini-apps (`APP`): only populate `previewBytes` when `app.json` explicitly declares
     *   a `preview` or a non-blank `preview`/`cover` image exists (never treat a tall `bg.png`
     *   or solid-black canvas as a watchface preview!).
     * - For watchfaces (`WATCHFACE`): fall back to `iconBytes` when no distinct preview is found,
     *   because many Watchface Maker exports store the real dial preview in `icon`.
     */
    private fun pickIconAndPreview(
        kind: PackageKind,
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

        val nonBlank = decoded.filterValues { !it.isMostlyBlank }
        val pool = if (nonBlank.isNotEmpty()) nonBlank else decoded

        fun hasExcludedToken(path: String, strict: Boolean): Boolean {
            val base = path.lowercase().substringAfterLast('/').substringBeforeLast('.')
            val tokens = base.split('_', '-', '.', ' ', '/').filter { it.isNotEmpty() }
            if ("aod" in tokens || "mask" in tokens) return true
            if (strict) {
                return "blank" in tokens || "empty" in tokens || "overlay" in tokens
            }
            return false
        }

        // 1) Best icon (exact path -> path boundary suffix -> exact basename)
        val iconEntry = iconPath?.takeIf { it.isNotBlank() }?.let { raw ->
            findImageKey(pool.keys, raw)?.let { k -> pool.entries.firstOrNull { it.key == k } }
                ?: findImageKey(decoded.keys, raw)?.let { k -> decoded.entries.firstOrNull { it.key == k } }
        } ?: pool.entries.firstOrNull { it.key.lowercase().substringAfterLast('/').contains("icon") }
            ?: pool.entries.firstOrNull { (_, info) ->
                info.width in 32..256 && info.height in 32..256 &&
                    kotlin.math.abs(info.width - info.height) <= info.width / 3
            }

        // 2) Best preview (strictly skip blank/AOD/mask layers without falsely dropping e.g. black_gold_preview.png)
        val explicitCandidates = nonBlank.entries.filterNot { hasExcludedToken(it.key, strict = false) }
        val fallbackCandidates = nonBlank.entries.filterNot { hasExcludedToken(it.key, strict = true) }
        val explicitPreview = previewPath?.takeIf { it.isNotBlank() }?.let { raw ->
            findImageKey(explicitCandidates.map { it.key }, raw)?.let { k ->
                explicitCandidates.firstOrNull { it.key == k }
            }
        } ?: fallbackCandidates.firstOrNull {
            val base = it.key.lowercase().substringAfterLast('/')
            base.contains("preview") || base.contains("cover")
        }

        val previewEntry = when (kind) {
            PackageKind.APP -> {
                // Mini-apps should NOT use tall bg.png / random UI slices as a "watchface preview"
                explicitPreview?.takeIf { it.key != iconEntry?.key }
            }
            PackageKind.WATCHFACE -> {
                explicitPreview
                    ?: fallbackCandidates.firstOrNull { it.key.lowercase().substringAfterLast('/').contains("thumb") }
                    ?: fallbackCandidates.filter { (_, info) ->
                        info.height >= 240 && info.height > info.width * 1.35
                    }.maxByOrNull { (_, info) -> info.width * info.height }
                    ?: fallbackCandidates.firstOrNull {
                        val base = it.key.lowercase().substringAfterLast('/')
                        base.contains("bg") || base.contains("background")
                    }
                    ?: iconEntry?.takeIf { !it.value.isMostlyBlank }
            }
            else -> {
                explicitPreview
                    ?: fallbackCandidates.firstOrNull { it.key.lowercase().substringAfterLast('/').contains("thumb") }
                    ?: fallbackCandidates.filter { (_, info) ->
                        info.height >= 240 && info.height > info.width * 1.35
                    }.maxByOrNull { (_, info) -> info.width * info.height }
            }
        }

        val finalIcon = iconEntry?.value?.displayBytes
        val finalPreview = previewEntry?.value?.displayBytes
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

            val id = when {
                appObj.has("appId") && !appObj.isNull("appId") -> appObj.opt("appId")?.toString()?.takeIf { it.isNotBlank() }
                appObj.has("id") && !appObj.isNull("id") -> appObj.opt("id")?.toString()?.takeIf { it.isNotBlank() }
                else -> null
            }

            val rawName = appObj.optNonBlank("appName") ?: appObj.optNonBlank("name")
            val name = zh?.optNonBlank("appName")
                ?: zh?.optNonBlank("name")
                ?: rawName
                ?: en?.optNonBlank("appName")
                ?: en?.optNonBlank("name")

            val description = zh?.optNonBlank("description")
                ?: appObj.optNonBlank("description")
                ?: root.optNonBlank("description")
                ?: en?.optNonBlank("description")

            val author = appObj.optNonBlank("vender")
                ?: appObj.optNonBlank("vendor")
                ?: appObj.optNonBlank("author")
                ?: root.optNonBlank("author")

            val type = appObj.optNonBlank("appType") ?: appObj.optNonBlank("type")
            val icon = appObj.optNonBlank("icon")
            val preview = appObj.optNonBlank("preview") ?: root.optNonBlank("preview")
            val versionObj = appObj.optJSONObject("version")
            val version = versionObj?.optNonBlank("name") ?: appObj.optNonBlank("version")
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

    private fun JSONObject.optNonBlank(key: String): String? {
        if (!has(key) || isNull(key)) return null
        return optString(key).takeIf { it.isNotBlank() }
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
