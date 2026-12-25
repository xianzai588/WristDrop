package com.band7.installer.ble

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BleScannerFilterTest {
    @Test
    fun `accepts Xiaomi Smart Band 7 variants and Huami advertisements`() {
        assertTrue(BleScanner.isBand7Candidate("Xiaomi Smart Band 7 NFC", hasHuamiUuid = false, hasHuamiMfg = false))
        assertTrue(BleScanner.isBand7Candidate("Mi Band 7", hasHuamiUuid = false, hasHuamiMfg = false))
        assertTrue(BleScanner.isBand7Candidate("小米手环 7", hasHuamiUuid = false, hasHuamiMfg = false))
        assertTrue(BleScanner.isBand7Candidate("M2130B1", hasHuamiUuid = false, hasHuamiMfg = false))
        assertTrue(BleScanner.isBand7Candidate("", hasHuamiUuid = true, hasHuamiMfg = false))
        assertTrue(BleScanner.isBand7Candidate("", hasHuamiUuid = false, hasHuamiMfg = true))
    }

    @Test
    fun `rejects non-Band-7 models and accessories`() {
        assertFalse(BleScanner.isBand7Candidate("Xiaomi Smart Band 7 Pro", hasHuamiUuid = true, hasHuamiMfg = true))
        assertFalse(BleScanner.isBand7Candidate("Xiaomi Smart Band 8", hasHuamiUuid = true, hasHuamiMfg = true))
        assertFalse(BleScanner.isBand7Candidate("Xiaomi Smart Band 9", hasHuamiUuid = true, hasHuamiMfg = true))
        assertFalse(BleScanner.isBand7Candidate("Xiaomi Smart Band 10", hasHuamiUuid = true, hasHuamiMfg = true))
        assertFalse(BleScanner.isBand7Candidate("Xiaomi Smart Band 11", hasHuamiUuid = true, hasHuamiMfg = true))
        assertFalse(BleScanner.isBand7Candidate("小米手环 12", hasHuamiUuid = true, hasHuamiMfg = true))
        assertFalse(BleScanner.isBand7Candidate("Redmi Buds 5", hasHuamiUuid = false, hasHuamiMfg = false))
        assertFalse(BleScanner.isBand7Candidate("Xiaomi Watch S3", hasHuamiUuid = true, hasHuamiMfg = false))
        assertFalse(BleScanner.isBand7Candidate("Unknown Device", hasHuamiUuid = false, hasHuamiMfg = false))
    }
}
