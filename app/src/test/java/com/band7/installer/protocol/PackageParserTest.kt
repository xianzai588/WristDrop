package com.band7.installer.protocol

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class PackageParserTest {
    @Test
    fun `parses raw bin as watchface or MB7 app mode 0x08`() {
        val raw = byteArrayOf(0x5A, 0x45, 0x50, 0x50, 0x01, 0x02)
        val result = PackageParser.parse("cool_watchface.bin", raw).getOrThrow()
        assertEquals(InstallMode.WATCHFACE_OR_MB7_BIN, result.detectedMode)
        assertEquals(ByteUtils.crc32(raw), result.crc32)
    }

    @Test
    fun `parses compiled Band 7 zip-based bin as mode 0x08 and extracts name, id, and icon`() {
        val appJson = """{"app":{"appId":26411,"appName":"Ebook","appType":"app","vender":"BandDev","description":"English desc","icon":"assets/icon.png","version":{"name":"2.1.0"}},"i18n":{"zh-CN":{"appName":"电子书阅读器","description":"支持手环 7 离线阅读 TXT"}}}"""
        val fakeIcon = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x01, 0x02)
        val bin = buildZip(
            "app.json" to appJson.toByteArray(Charsets.UTF_8),
            "assets/icon.png" to fakeIcon
        )
        val result = PackageParser.parse("ebook.bin", bin).getOrThrow()
        assertEquals(InstallMode.WATCHFACE_OR_MB7_BIN, result.detectedMode)
        assertEquals(PackageKind.APP, result.kind)
        assertEquals("电子书阅读器", result.appName)
        assertEquals("支持手环 7 离线阅读 TXT", result.appDescription)
        assertEquals("BandDev", result.appAuthor)
        assertEquals("26411", result.appId)
        assertEquals("2.1.0", result.appVersion)
        assertNotNull(result.iconBytes)
        assertArrayEquals(fakeIcon, result.iconBytes)
    }

    @Test
    fun `recursively extracts inner bin metadata from zip wrapper`() {
        val appJson = """{"app":{"appId":999,"appName":"计算器","appType":"app","version":{"name":"1.0.0"}}}"""
        val innerBin = buildZip("app.json" to appJson.toByteArray(Charsets.UTF_8))
        val wrapperZip = buildZip("demo/calc.bin" to innerBin)
        val result = PackageParser.parse("calculator.zip", wrapperZip).getOrThrow()
        assertEquals(InstallMode.WATCHFACE_OR_MB7_BIN, result.detectedMode)
        assertEquals("计算器", result.appName)
        assertEquals("999", result.appId)
        assertEquals("demo/calc.bin", result.extractedInnerName)
    }

    @Test
    fun `detects zab package as mode 0xA0`() {
        val appJson = """{"app":{"appId":123456,"appName":"DemoApp","version":{"name":"1.2.0"}}}"""
        val zip = buildZip("app.json" to appJson.toByteArray(Charsets.UTF_8))
        val result = PackageParser.parse("demo.zab", zip).getOrThrow()
        assertEquals(InstallMode.ZEPPOS_APP, result.detectedMode)
        assertEquals("123456", result.appId)
        assertEquals("DemoApp", result.appName)
        assertEquals("1.2.0", result.appVersion)
    }

    @Test
    fun `extracts tall preview from nested device zip and decodes Zepp TGA`() {
        val tgaHeader = ByteArray(18).apply {
            this[1] = 1; this[2] = 1
            this[5] = 1; this[6] = 0; this[7] = 32
            this[12] = 2; this[13] = 0; this[14] = 2; this[15] = 0; this[16] = 8
        }
        val tgaPalette = byteArrayOf(0x00, 0x00, 0xFF.toByte(), 0xFF.toByte())
        val tgaPixels = byteArrayOf(0, 0, 0, 0)
        val previewTga = tgaHeader + tgaPalette + tgaPixels

        val appJson = """{"app":{"appId":555,"appName":"极简表盘","appType":"watchface","preview":"assets/preview.png"}}"""
        val deviceZip = buildZip(
            "app.json" to appJson.toByteArray(Charsets.UTF_8),
            "assets/preview.png" to previewTga
        )
        val zab = buildZip("device.zip" to deviceZip)
        val result = PackageParser.parse("minimal.zab", zab).getOrThrow()
        assertEquals(PackageKind.WATCHFACE, result.kind)
        assertEquals("极简表盘", result.appName)
        assertNotNull(result.previewBytes)
        assertEquals('B'.code.toByte(), result.previewBytes!![0])
        assertEquals('M'.code.toByte(), result.previewBytes!![1])
    }

    @Test
    fun `rejects empty file`() {
        assertTrue(PackageParser.parse("empty.bin", ByteArray(0)).isFailure)
    }

    private fun buildZip(vararg entries: Pair<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zos ->
            for ((name, data) in entries) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(data)
                zos.closeEntry()
            }
        }
        return out.toByteArray()
    }
}
