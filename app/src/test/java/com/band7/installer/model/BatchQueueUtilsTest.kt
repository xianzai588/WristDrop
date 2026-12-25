package com.band7.installer.model

import com.band7.installer.protocol.InstallMode
import com.band7.installer.protocol.PackageKind
import com.band7.installer.protocol.ParsedPackage
import org.junit.Assert.assertEquals
import org.junit.Test

class BatchQueueUtilsTest {

    private fun fakePackage(name: String, bytes: ByteArray, crc: Int): ParsedPackage {
        return ParsedPackage(
            fileName = name,
            kind = PackageKind.APP,
            detectedMode = InstallMode.WATCHFACE_OR_MB7_BIN,
            payload = bytes,
            crc32 = crc,
            summary = "test"
        )
    }

    @Test
    fun `mergeInstallQueue replaces or appends while deduplicating exact duplicates`() {
        val p1 = fakePackage("app1.bin", ByteArray(100), 0x1111)
        val p2 = fakePackage("app2.bin", ByteArray(200), 0x2222)
        val p1Dup = fakePackage("APP1.BIN", ByteArray(100), 0x1111)
        val p3 = fakePackage("app3.bin", ByteArray(300), 0x3333)

        var seq = 0
        val genId = { "id-${++seq}" }

        val initial = BatchQueueUtils.mergeInstallQueue(
            existing = emptyList(),
            incoming = listOf(p1, p2, p1Dup),
            append = false,
            idGenerator = genId
        )
        assertEquals(2, initial.queue.size)
        assertEquals(2, initial.addedCount)
        assertEquals(1, initial.duplicateCount)

        val appended = BatchQueueUtils.mergeInstallQueue(
            existing = initial.queue,
            incoming = listOf(p2, p3),
            append = true,
            idGenerator = genId
        )
        assertEquals(3, appended.queue.size)
        assertEquals(1, appended.addedCount)
        assertEquals(1, appended.duplicateCount)
        assertEquals(listOf("app1.bin", "app2.bin", "app3.bin"), appended.queue.map { it.pkg.fileName })

        val replaced = BatchQueueUtils.mergeInstallQueue(
            existing = appended.queue,
            incoming = listOf(p3),
            append = false,
            idGenerator = genId
        )
        assertEquals(1, replaced.queue.size)
        assertEquals("app3.bin", replaced.queue.first().pkg.fileName)
    }

    @Test
    fun `deduplicateUninstallTargets normalizes hex case and preserves order`() {
        val targets = listOf(
            BatchUninstallTarget(0x672B, "0000672b", "App A"),
            BatchUninstallTarget(0x1234, "00001234", "App B"),
            BatchUninstallTarget(0x672B, "0000672B", "App A dup")
        )
        val deduped = BatchQueueUtils.deduplicateUninstallTargets(targets)
        assertEquals(2, deduped.size)
        assertEquals("0000672B", deduped[0].appIdHex)
        assertEquals("00001234", deduped[1].appIdHex)
        assertEquals("App A", deduped[0].label)
    }
}
