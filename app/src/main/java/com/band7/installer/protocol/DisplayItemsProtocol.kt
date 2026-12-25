package com.band7.installer.protocol

/**
 * Pure-Kotlin helper for querying Xiaomi Smart Band 7 app drawer / display items
 * over endpoint 0x0026 (encrypted), following Suiteki's BleAppInfo approach.
 */
object DisplayItemsProtocol {
    fun buildRequestDisplayItems(): ByteArray = byteArrayOf(0x03, 0x01)

    fun parseDisplayItemsPayload(payload: ByteArray): List<InstalledApp>? {
        if (payload.size < 4 || payload[0] != 0x04.toByte() || payload[1] != 0x01.toByte()) {
            return null
        }
        val count = payload[2].toInt() and 0xFF
        if (payload.size < 4 + count * 12) {
            return null
        }

        val result = ArrayList<InstalledApp>()
        for (i in 0 until count) {
            val base = 4 + i * 12
            val idAscii = String(payload, base, 8, Charsets.US_ASCII).trim().uppercase()
            val idLong = idAscii.toLongOrNull(16) ?: continue
            val idInt = idLong.toInt()
            val idHex = String.format(java.util.Locale.US, "%08X", idInt)
            val isSystem = Band7SystemApps.isSystemApp(idHex)
            result.add(
                InstalledApp(
                    appIdHex = idHex,
                    appIdInt = idInt,
                    fromDisplayItems = true,
                    displayName = Band7SystemApps.nameFor(idHex),
                    isSystemApp = isSystem
                )
            )
        }
        return result
    }
}

/**
 * Built-in system display item IDs on Xiaomi Smart Band 7 (Zepp OS),
 * used to separate third-party installed apps from native system modules.
 */
object Band7SystemApps {
    private val SYSTEM_NAMES: Map<String, String> = mapOf(
        "00000001" to "活力指标 / 状态",
        "00000002" to "心率",
        "00000003" to "运动",
        "00000004" to "天气",
        "00000009" to "闹钟",
        "0000000A" to "遥控拍照",
        "0000000B" to "音乐",
        "0000000C" to "秒表",
        "0000000D" to "倒计时",
        "0000000E" to "查找手机",
        "0000000F" to "手机静音",
        "00000010" to "卡包",
        "00000011" to "支付宝",
        "00000013" to "设置",
        "00000014" to "运动记录",
        "00000015" to "日程提醒",
        "00000016" to "指南针",
        "00000019" to "PAI 活力值",
        "0000001A" to "世界时钟",
        "0000001C" to "压力",
        "0000001D" to "女性健康",
        "0000001E" to "运动状态",
        "00000020" to "日历",
        "00000023" to "睡眠",
        "00000024" to "血氧",
        "00000025" to "电话",
        "00000026" to "事件提醒",
        "00000031" to "微信支付",
        "00000033" to "呼吸训练",
        "00000038" to "番茄专注",
        "0000003E" to "待办事项",
        "0000003F" to "小爱同学",
        "00000041" to "气压计",
        "00000042" to "语音备忘录",
        "00000044" to "日出日落",
        "00000045" to "一键测量",
        "00000047" to "会员卡",
        "00000100" to "Alexa",
        "00000101" to "离线语音",
        "00000102" to "手电筒"
    )

    fun isSystemApp(appIdHex: String): Boolean = SYSTEM_NAMES.containsKey(appIdHex.uppercase())

    fun nameFor(appIdHex: String): String? = SYSTEM_NAMES[appIdHex.uppercase()]

    /**
     * Merges apps from 0x00A0 (apps list) and 0x0026 (display items) by normalized 8-char hex App ID.
     */
    data class LocalAppMeta(
        val name: String,
        val installedAt: Long? = null,
        val description: String? = null,
        val author: String? = null,
        val kindLabel: String? = null,
        val fileName: String? = null,
        val sizeBytes: Int = 0,
        val iconPath: String? = null,
        val previewPath: String? = null
    )

    fun mergeAppLists(
        fromAppsService: List<InstalledApp>,
        fromDisplayItems: List<InstalledApp>,
        localMeta: Map<String, LocalAppMeta> = emptyMap(),
        watchfaceIds: Set<String> = emptySet(),
        currentWatchfaceId: String? = null,
        watchfaceQuerySucceeded: Boolean = false,
        displayItemsQuerySucceeded: Boolean = false
    ): List<InstalledApp> {
        val map = LinkedHashMap<String, InstalledApp>()
        val normalizedWfIds = watchfaceIds.map { it.uppercase() }.toSet()
        val normalizedCurrentWf = currentWatchfaceId?.uppercase()

        for (app in fromAppsService) {
            map[app.appIdHex] = app
        }
        for (item in fromDisplayItems) {
            val existing = map[item.appIdHex]
            if (existing == null) {
                map[item.appIdHex] = item
            } else {
                map[item.appIdHex] = existing.copy(fromDisplayItems = true)
            }
        }
        // Also ensure watchfaces returned by 0x0023 appear even if omitted from 0x00A0
        for (wfHex in normalizedWfIds) {
            val existing = map[wfHex]
            if (existing == null) {
                val idInt = wfHex.toLongOrNull(16)?.toInt() ?: continue
                map[wfHex] = InstalledApp(
                    appIdHex = wfHex,
                    appIdInt = idInt,
                    type = InstalledType.WATCHFACE,
                    fromWatchfaces = true,
                    isCurrentWatchface = wfHex == normalizedCurrentWf,
                    isBuiltInWatchface = WatchfaceProtocol.isBuiltIn(wfHex),
                    displayName = WatchfaceProtocol.builtInNameFor(wfHex)
                )
            } else {
                map[wfHex] = existing.copy(
                    fromWatchfaces = true,
                    isCurrentWatchface = wfHex == normalizedCurrentWf,
                    isBuiltInWatchface = WatchfaceProtocol.isBuiltIn(wfHex),
                    displayName = existing.displayName ?: WatchfaceProtocol.builtInNameFor(wfHex)
                )
            }
        }

        return map.values.map { app ->
            val hex = app.appIdHex.uppercase()
            val local = localMeta[hex]
            val isSys = app.isSystemApp || isSystemApp(hex)
            val isBuiltInWf = app.isBuiltInWatchface || WatchfaceProtocol.isBuiltIn(hex)
            // Watchfaces never appear in 0x0026 (the band's app drawer).
            // So if 0x0026 succeeded and returned the app drawer, any non-system 0x00A0 entry
            // absent from 0x0026 is classified as a watchface even when 0x0023 isn't supported.
            val inferredWatchfaceByDrawer = displayItemsQuerySucceeded &&
                !isSys &&
                !app.fromDisplayItems &&
                app.fromAppsService
            val isWf = app.fromWatchfaces ||
                normalizedWfIds.contains(hex) ||
                isBuiltInWf ||
                local?.kindLabel == "表盘" ||
                inferredWatchfaceByDrawer

            val resolvedType = when {
                isWf -> InstalledType.WATCHFACE
                isSys -> InstalledType.SYSTEM
                app.fromDisplayItems || local?.kindLabel == "小程序" || watchfaceQuerySucceeded -> InstalledType.APP
                else -> InstalledType.UNKNOWN
            }

            val resolvedKindLabel = local?.kindLabel ?: when (resolvedType) {
                InstalledType.WATCHFACE -> if (isBuiltInWf) "内置表盘" else "表盘"
                InstalledType.APP -> "小程序"
                InstalledType.SYSTEM -> "系统模块"
                InstalledType.UNKNOWN -> "待确认类型"
            }

            val defaultDescription = when {
                local?.description != null -> local.description
                inferredWatchfaceByDrawer && !app.fromWatchfaces ->
                    "未出现在手环应用菜单中（判定为已安装表盘）· ID 0x$hex"
                else -> app.description
            }

            app.copy(
                type = resolvedType,
                isCurrentWatchface = isWf && (hex == normalizedCurrentWf),
                isBuiltInWatchface = isBuiltInWf,
                customNote = local?.name?.takeIf { it.isNotBlank() } ?: app.customNote,
                description = defaultDescription,
                author = local?.author ?: app.author,
                kindLabel = resolvedKindLabel,
                fileName = local?.fileName ?: app.fileName,
                sizeBytes = if (local != null && local.sizeBytes > 0) local.sizeBytes else app.sizeBytes,
                iconPath = local?.iconPath ?: app.iconPath,
                previewPath = local?.previewPath ?: app.previewPath,
                installedAt = local?.installedAt ?: app.installedAt,
                displayName = app.displayName ?: nameFor(hex) ?: WatchfaceProtocol.builtInNameFor(hex),
                isSystemApp = isSys
            )
        }.sortedWith(
            compareBy<InstalledApp> {
                when (it.type) {
                    InstalledType.APP -> 0
                    InstalledType.UNKNOWN -> 1
                    InstalledType.WATCHFACE -> if (it.isCurrentWatchface) 2 else if (it.isBuiltInWatchface) 4 else 3
                    InstalledType.SYSTEM -> 5
                }
            }
                .thenByDescending { it.installedAt ?: 0L }
                .thenBy { it.appIdHex }
        )
    }
}
