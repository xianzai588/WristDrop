package com.band7.installer.protocol

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class AuthKeyLogParserTest {
    @Test
    fun `extracts multiple unique auth keys from mixed Zepp Life and Mi Fitness logs`() {
        val log = """
            2026-01-01 DeviceInfo{model='Xiaomi Smart Band 7', name='Mi Band', macAddress='aa:bb:cc:dd:ee:ff', authKey='0123456789abcdef0123456789abcdef'}
            2026-01-02 Duplicate{authKey='0123456789ABCDEF0123456789ABCDEF', macAddress='aa:bb:cc:dd:ee:ff'}
            {"model":"m2130b1","mac":"11-22-33-44-55-66","auth_key":"0xffeeddccbbaa99887766554433221100"}
        """.trimIndent()

        val parsed = AuthKeyLogParser.parse(log)
        assertEquals(2, parsed.size)

        assertEquals("0123456789ABCDEF0123456789ABCDEF", parsed[0].authKey)
        assertEquals("AA:BB:CC:DD:EE:FF", parsed[0].mac)
        assertEquals("Xiaomi Smart Band 7", parsed[0].model)

        assertEquals("FFEEDDCCBBAA99887766554433221100", parsed[1].authKey)
        assertEquals("11:22:33:44:55:66", parsed[1].mac)
        assertEquals("m2130b1", parsed[1].model)
    }

    @Test
    fun `extracts encryptKey from zipped Mi Fitness diagnostic log archive`() {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zos ->
            zos.putNextEntry(ZipEntry("XiaomiFit.device.log"))
            zos.write(
                """{"productName":"Xiaomi Smart Band 7","mac":"AA:11:BB:22:CC:33","encryptKey":"abcdef0123456789abcdef0123456789"}"""
                    .toByteArray(Charsets.UTF_8)
            )
            zos.closeEntry()
        }
        val parsed = AuthKeyLogParser.parseBytes(out.toByteArray())
        assertEquals(1, parsed.size)
        assertEquals("ABCDEF0123456789ABCDEF0123456789", parsed[0].authKey)
        assertEquals("AA:11:BB:22:CC:33", parsed[0].mac)
        assertEquals("Xiaomi Smart Band 7", parsed[0].model)
    }
}
