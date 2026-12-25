package com.band7.installer.protocol

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppsAndDisplayProtocolTest {
    @Test
    fun `buildDeleteApp matches Suiteki getAppBytes payload layout`() {
        val payload = ZeppOsAppsProtocol.buildDeleteApp(0x0000672B)
        assertEquals(20, payload.size)
        assertArrayEquals(
            ByteUtils.hexToBytes("020103000000000000000000000000002B670000"),
            payload
        )
    }

    @Test
    fun `parseAppIdInput supports hex with prefix, bare hex, and decimal`() {
        assertEquals(0x0000672B, ZeppOsAppsProtocol.parseAppIdInput("0x0000672B"))
        assertEquals(0x0000672B, ZeppOsAppsProtocol.parseAppIdInput("672b"))
        assertEquals(26411, ZeppOsAppsProtocol.parseAppIdInput("26411"))
        assertNull(ZeppOsAppsProtocol.parseAppIdInput("not-an-id"))
        assertNull(ZeppOsAppsProtocol.parseAppIdInput("-1"))
        assertNull(ZeppOsAppsProtocol.parseAppIdInput("0x"))
        assertNull(ZeppOsAppsProtocol.parseAppIdInput("0x1234567890"))
    }

    @Test
    fun `watchface protocol parses list, active id, and set command`() {
        val listPayload = ByteArray(3 + 8).apply {
            this[0] = WatchfaceProtocol.CMD_LIST_RET
            this[1] = 0x01
            this[2] = 0x02
            System.arraycopy(ByteUtils.uint32Le(0x00002CF1), 0, this, 3, 4)
            System.arraycopy(ByteUtils.uint32Le(0x00009999), 0, this, 7, 4)
        }
        val listEvt = WatchfaceProtocol.parsePayload(listPayload)
        assertTrue(listEvt is WatchfaceEvent.WatchfaceList)
        assertEquals(listOf("00002CF1", "00009999"), (listEvt as WatchfaceEvent.WatchfaceList).idsHex)

        val curPayload = byteArrayOf(WatchfaceProtocol.CMD_CURRENT_RET) + ByteUtils.uint32Le(0x00002CF1)
        val curEvt = WatchfaceProtocol.parsePayload(curPayload)
        assertEquals(WatchfaceEvent.CurrentWatchface("00002CF1"), curEvt)

        assertArrayEquals(
            byteArrayOf(0x07, 0xF1.toByte(), 0x2C, 0x00, 0x00),
            WatchfaceProtocol.buildSetWatchface(0x00002CF1)
        )
    }

    @Test
    fun `mergeAppLists separates watchfaces, apps, system items, and marks unknown when 0x0023 unavailable`() {
        val appsFromA0 = listOf(
            InstalledApp(appIdHex = "0000672B", appIdInt = 0x672B, version = "1.5.0", fromAppsService = true),
            InstalledApp(appIdHex = "00009999", appIdInt = 0x9999, version = "1.0.0", fromAppsService = true)
        )
        val dispItems = listOf(
            InstalledApp(appIdHex = "00000002", appIdInt = 2, fromDisplayItems = true, displayName = "心率", isSystemApp = true),
            InstalledApp(appIdHex = "0000672B", appIdInt = 0x672B, fromDisplayItems = true)
        )
        val merged = Band7SystemApps.mergeAppLists(
            fromAppsService = appsFromA0,
            fromDisplayItems = dispItems,
            localMeta = mapOf(
                "0000672B" to Band7SystemApps.LocalAppMeta(
                    name = "电子书",
                    installedAt = 1000L,
                    description = "TXT 小说阅读器",
                    author = "DemoDev"
                )
            ),
            watchfaceIds = setOf("00009999", "00002CF1"),
            currentWatchfaceId = "00002CF1",
            watchfaceQuerySucceeded = true
        )

        val app = merged.first { it.appIdHex == "0000672B" }
        assertEquals(InstalledType.APP, app.type)
        assertEquals("电子书", app.customNote)
        assertEquals("TXT 小说阅读器", app.description)
        assertEquals("DemoDev", app.author)

        val customWf = merged.first { it.appIdHex == "00009999" }
        assertEquals(InstalledType.WATCHFACE, customWf.type)
        assertFalse(customWf.isBuiltInWatchface)
        assertFalse(customWf.isCurrentWatchface)

        val activeBuiltIn = merged.first { it.appIdHex == "00002CF1" }
        assertEquals(InstalledType.WATCHFACE, activeBuiltIn.type)
        assertTrue(activeBuiltIn.isBuiltInWatchface)
        assertTrue(activeBuiltIn.isCurrentWatchface)
        assertEquals("大字简约（内置）", activeBuiltIn.displayName)

        // When 0x0023 was NOT queried AND 0x0026 was NOT queried, items only in 0x00A0 must be UNKNOWN
        val unverified = Band7SystemApps.mergeAppLists(
            fromAppsService = listOf(InstalledApp(appIdHex = "00009999", appIdInt = 0x9999, fromAppsService = true)),
            fromDisplayItems = emptyList(),
            watchfaceIds = emptySet(),
            watchfaceQuerySucceeded = false,
            displayItemsQuerySucceeded = false
        )
        assertEquals(InstalledType.UNKNOWN, unverified.first().type)

        // When 0x0026 succeeded (returning the band's app drawer), items absent from 0x0026 are watchfaces!
        val inferred = Band7SystemApps.mergeAppLists(
            fromAppsService = listOf(
                InstalledApp(appIdHex = "0000973D", appIdInt = 0x973D, version = "2.0.1", fromAppsService = true),
                InstalledApp(appIdHex = "09E6F151", appIdInt = 0x09E6F151, version = "1.0", fromAppsService = true)
            ),
            fromDisplayItems = listOf(
                InstalledApp(appIdHex = "0000973D", appIdInt = 0x973D, fromDisplayItems = true),
                InstalledApp(appIdHex = "00000002", appIdInt = 2, fromDisplayItems = true, isSystemApp = true)
            ),
            watchfaceIds = emptySet(),
            watchfaceQuerySucceeded = false,
            displayItemsQuerySucceeded = true
        )
        assertEquals(InstalledType.APP, inferred.first { it.appIdHex == "0000973D" }.type)
        assertEquals(InstalledType.WATCHFACE, inferred.first { it.appIdHex == "09E6F151" }.type)

        // Manual user tagging works in coexist mode without 0x0023 / 0x0026
        val userTagged = Band7SystemApps.mergeAppLists(
            fromAppsService = listOf(
                InstalledApp(appIdHex = "0000AAAA", appIdInt = 0xAAAA, fromAppsService = true),
                InstalledApp(appIdHex = "0000BBBB", appIdInt = 0xBBBB, fromAppsService = true)
            ),
            fromDisplayItems = emptyList(),
            localMeta = mapOf(
                "0000AAAA" to Band7SystemApps.LocalAppMeta(name = "", kindLabel = "表盘"),
                "0000BBBB" to Band7SystemApps.LocalAppMeta(name = "第三方小爱", kindLabel = "小程序")
            ),
            watchfaceIds = emptySet(),
            watchfaceQuerySucceeded = false,
            displayItemsQuerySucceeded = false
        )
        val taggedWf = userTagged.first { it.appIdHex == "0000AAAA" }
        assertEquals(InstalledType.WATCHFACE, taggedWf.type)
        assertNull(taggedWf.customNote)
        val taggedApp = userTagged.first { it.appIdHex == "0000BBBB" }
        assertEquals(InstalledType.APP, taggedApp.type)
        assertEquals("第三方小爱", taggedApp.customNote)
    }

    @Test
    fun `maps numeric Huami Band 7 deviceSource codes to readable names`() {
        assertEquals("小米手环 7 NFC 版", com.band7.installer.data.HuamiCloudClient.humanDeviceName("260", ""))
        assertEquals("小米手环 7 NFC 版（海外）", com.band7.installer.data.HuamiCloudClient.humanDeviceName("261", ""))
        assertEquals("小米手环 7（标准版）", com.band7.installer.data.HuamiCloudClient.humanDeviceName("262", ""))
        assertEquals("小米手环 7（海外标准版）", com.band7.installer.data.HuamiCloudClient.humanDeviceName("263", ""))
        assertEquals("小米手环 7 NFC 版", com.band7.installer.data.HuamiCloudClient.humanDeviceName("", "260"))
        assertEquals("小米手环 7 NFC 版", com.band7.installer.data.HuamiCloudClient.humanDeviceName("M2130B1", ""))
        assertEquals("小米手环 7（标准版）", com.band7.installer.data.HuamiCloudClient.humanDeviceName("M2129B1", ""))
    }

    @Test
    fun `parseAppsListPayload parses semicolon list and delete ack`() {
        val header = ByteArray(16).apply {
            this[0] = 0x02
            this[1] = 0x00
            this[2] = 0x01
        }
        val text = "0000672B-1.0.2;00000004-2.0.0\u0000".toByteArray(Charsets.UTF_8)
        val evt = ZeppOsAppsProtocol.parseAppsPayload(header + text)
        assertTrue(evt is AppsEvent.AppList)
        val list = (evt as AppsEvent.AppList).apps
        assertEquals(2, list.size)
        assertEquals("0000672B", list[0].appIdHex)
        assertEquals("1.0.2", list[0].version)
        assertFalse(list[0].isSystemApp)
        assertTrue(list[1].isSystemApp)
        assertEquals("天气", list[1].displayName)

        val ack = ZeppOsAppsProtocol.parseAppsPayload(ByteArray(17).apply {
            this[0] = 0x02; this[1] = 0x00; this[2] = 0x03; this[16] = 0x00
        })
        assertTrue(ack is AppsEvent.DeleteAck)
        assertEquals(0, (ack as AppsEvent.DeleteAck).status)
    }
}
