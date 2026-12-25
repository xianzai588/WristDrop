package com.band7.installer.model

import com.band7.installer.protocol.ParsedPackage
import java.util.UUID

/**
 * Pure-Kotlin helpers for deduplicating and managing batch install & batch uninstall queues.
 */
object BatchQueueUtils {

    data class MergeResult(
        val queue: List<InstallQueueItem>,
        val addedCount: Int,
        val duplicateCount: Int
    )

    private fun dedupKey(pkg: ParsedPackage): String =
        "${pkg.fileName.lowercase()}|${pkg.sizeBytes}|${pkg.crc32}"

    /**
     * Merges [incoming] packages into [existing] (or replaces it when [append] is false),
     * skipping exact duplicate files (same name, byte size, and CRC32).
     */
    fun mergeInstallQueue(
        existing: List<InstallQueueItem>,
        incoming: List<ParsedPackage>,
        append: Boolean,
        idGenerator: () -> String = { UUID.randomUUID().toString() }
    ): MergeResult {
        val base = if (append) existing.toMutableList() else mutableListOf()
        val seen = base.map { dedupKey(it.pkg) }.toMutableSet()
        var added = 0
        var dupes = 0
        for (pkg in incoming) {
            val key = dedupKey(pkg)
            if (seen.add(key)) {
                base.add(
                    InstallQueueItem(
                        id = idGenerator(),
                        pkg = pkg,
                        mode = pkg.detectedMode,
                        status = BatchItemStatus.PENDING
                    )
                )
                added++
            } else {
                dupes++
            }
        }
        return MergeResult(queue = base, addedCount = added, duplicateCount = dupes)
    }

    /**
     * Deduplicates batch uninstall targets by normalized uppercase hex App ID, preserving order.
     */
    fun deduplicateUninstallTargets(targets: List<BatchUninstallTarget>): List<BatchUninstallTarget> {
        val seen = HashSet<String>(targets.size)
        val result = ArrayList<BatchUninstallTarget>(targets.size)
        for (t in targets) {
            val key = t.appIdHex.uppercase()
            if (seen.add(key)) {
                result.add(t.copy(appIdHex = key))
            }
        }
        return result
    }
}
