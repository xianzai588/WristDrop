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
        assertEquals(0x89.toByte(), result.previewBytes!![0])
        assertEquals('P'.code.toByte(), result.previewBytes!![1])
        assertEquals('N'.code.toByte(), result.previewBytes!![2])
        assertEquals('G'.code.toByte(), result.previewBytes!![3])
    }

    @Test
    fun `mini-app ignores black bg layer while watchface skips blank preview and falls back to icon`() {
        fun makeSolidTga(w: Int, h: Int, b: Byte, g: Byte, r: Byte, a: Byte): ByteArray {
            val header = ByteArray(18).apply {
                this[1] = 1; this[2] = 1
                this[5] = 1; this[6] = 0; this[7] = 32
                this[12] = (w and 0xFF).toByte(); this[13] = ((w ushr 8) and 0xFF).toByte()
                this[14] = (h and 0xFF).toByte(); this[15] = ((h ushr 8) and 0xFF).toByte()
                this[16] = 8
            }
            val pal = byteArrayOf(b, g, r, a)
            return header + pal + ByteArray(w * h)
        }

        val blackBg = makeSolidTga(2, 2, 0, 0, 0, 0xFF.toByte())
        val redIcon = makeSolidTga(2, 2, 0, 0, 0xFF.toByte(), 0xFF.toByte())

        val appJson = """{"app":{"appId":1,"appName":"环管Pro","appType":"app","icon":"assets/icon.png"}}"""
        val appBin = buildZip(
            "app.json" to appJson.toByteArray(Charsets.UTF_8),
            "assets/icon.png" to redIcon,
            "assets/bg.png" to blackBg
        )
        val parsedApp = PackageParser.parse("tool.bin", appBin).getOrThrow()
        assertNotNull(parsedApp.iconBytes)
        assertEquals(null, parsedApp.previewBytes)

        val wfJson = """{"app":{"appId":2,"appName":"Rinami","appType":"watchface","icon":"assets/icon.png","preview":"assets/preview_aod.png"}}"""
        val wfBin = buildZip(
            "app.json" to wfJson.toByteArray(Charsets.UTF_8),
            "assets/icon.png" to redIcon,
            "assets/preview_aod.png" to blackBg
        )
        val parsedWf = PackageParser.parse("rinami.bin", wfBin).getOrThrow()
        assertNotNull(parsedWf.iconBytes)
        assertNotNull(parsedWf.previewBytes)
        assertArrayEquals(parsedWf.iconBytes, parsedWf.previewBytes)
    }

    @Test
    fun `keeps dark-named preview, avoids suffix collision, ignores json null, and fetches icon past sprite cap`() {
        fun makeSolidTga(w: Int, h: Int, b: Byte, g: Byte, r: Byte): ByteArray {
            val header = ByteArray(18).apply {
                this[1] = 1; this[2] = 1
                this[5] = 1; this[6] = 0; this[7] = 32
                this[12] = (w and 0xFF).toByte(); this[13] = ((w ushr 8) and 0xFF).toByte()
                this[14] = (h and 0xFF).toByte(); this[15] = ((h ushr 8) and 0xFF).toByte()
                this[16] = 8
            }
            val pal = byteArrayOf(b, g, r, 0xFF.toByte())
            return header + pal + ByteArray(w * h)
        }

        val green = makeSolidTga(2, 2, 0, 0xFF.toByte(), 0)
        val red = makeSolidTga(2, 2, 0, 0, 0xFF.toByte())
        val blue = makeSolidTga(2, 2, 0xFF.toByte(), 0, 0)

        // Exact basename match avoids "1.png" matching "11.png"; "black_gold_preview.png" is preserved; null is ignored
        val wfJson = """{"app":{"appId":9,"appName":"暗金表盘","description":null,"appType":"watchface","icon":"assets/1.png","preview":"assets/black_gold_preview.png"}}"""
        val wfBin = buildZip(
            "app.json" to wfJson.toByteArray(Charsets.UTF_8),
            "assets/11.png" to blue,
            "assets/1.png" to green,
            "assets/black_gold_preview.png" to red
        )
        val parsed = PackageParser.parse("dark_gold.bin", wfBin).getOrThrow()
        assertEquals(null, parsed.appDescription)
        assertArrayEquals(ZeppImageDecoder.decodeToDisplayable(green)!!.displayBytes, parsed.iconBytes)
        assertArrayEquals(ZeppImageDecoder.decodeToDisplayable(red)!!.displayBytes, parsed.previewBytes)

        // Nested device.zip app.json overrides outer manifest.json, and targeted 2nd pass finds custom-named icon past 80 sprites
        val entries = mutableListOf<Pair<String, ByteArray>>()
        entries.add("manifest.json" to """{"app":{"appId":1,"appName":"WrongOuter"}}""".toByteArray(Charsets.UTF_8))
        repeat(85) { idx -> entries.add("assets/sprite_$idx.png" to blue) }
        entries.add("assets/badge_logo.png" to red)
        val deviceZip = buildZip(
            "app.json" to """{"app":{"appId":42,"appName":"真名称","appType":"app","icon":"assets/badge_logo.png"}}""".toByteArray(Charsets.UTF_8)
        )
        entries.add("device.zip" to deviceZip)
        val zab = buildZip(*entries.toTypedArray())
        val parsedZab = PackageParser.parse("nested.zab", zab).getOrThrow()
        assertEquals("真名称", parsedZab.appName)
        assertEquals("42", parsedZab.appId)
        assertNotNull(parsedZab.iconBytes)
        assertArrayEquals(ZeppImageDecoder.decodeToDisplayable(red)!!.displayBytes, parsedZab.iconBytes)
    }

    @Test
    fun `rejects empty file`() {
        assertTrue(PackageParser.parse("empty.bin", ByteArray(0)).isFailure)
    }

    @Test
    fun `parses bundled wristdrop-storage companion bin cleanly`() {
        val binFile = java.io.File("../band7-storage/dist/wristdrop-storage.bin")
        assertTrue("companion bin should exist at ${binFile.absolutePath}", binFile.exists())
        val parsed = PackageParser.parse(binFile.name, binFile.readBytes()).getOrThrow()
        assertEquals(PackageKind.APP, parsed.kind)
        assertEquals("1092401", parsed.appId)
        assertEquals("腕落存储", parsed.appName)
        assertNotNull("icon TGA should decode cleanly", parsed.iconBytes)
        assertEquals("mini-app should not show watchface bezel preview", null, parsed.previewBytes)
        assertEquals(InstallMode.WATCHFACE_OR_MB7_BIN, parsed.detectedMode)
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
