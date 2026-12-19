package com.example.studytools.files

import java.util.Locale

/**
 * Small storage helpers shared by the study-file tools.
 *
 * These used to live in the removed download engine. Only the pieces the tools actually
 * need were kept, and the on-disk folder name is unchanged so files saved by older
 * versions of the app keep being found.
 */
object FileStorage {

    const val APP_FOLDER_NAME = "رسالة"
    val LEGACY_FOLDER_NAMES: List<String> = listOf("Zajil", "HawasElDirasa")
    val ALL_FOLDER_NAMES: List<String> = listOf(APP_FOLDER_NAME) + LEGACY_FOLDER_NAMES

    fun formatBytes(bytes: Long): String {
        if (bytes < 0L) return "غير معروف"
        if (bytes < 1024L) return "$bytes ب"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format(Locale.US, "%.1f ك.ب", kb)
        val mb = kb / 1024.0
        if (mb < 1024.0) return String.format(Locale.US, "%.1f م.ب", mb)
        val gb = mb / 1024.0
        return String.format(Locale.US, "%.2f ج.ب", gb)
    }
}
