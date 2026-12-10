package com.example.download.engine

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.util.Locale

object StorageHelper {

    const val APP_FOLDER_NAME = "رسالة"
    val LEGACY_FOLDER_NAMES: List<String> = listOf("Zajil", "HawasElDirasa")
    val ALL_FOLDER_NAMES: List<String> = listOf(APP_FOLDER_NAME) + LEGACY_FOLDER_NAMES
    private const val TEMP_DIR_NAME = "smart_download_parts"

    data class DiscoveredDownloadFile(
        val uriString: String,
        val displayPath: String,
        val fileName: String,
        val mimeType: String,
        val sizeBytes: Long,
        val isAudioOnly: Boolean,
        val lastModifiedMs: Long
    )

    fun sanitizeFileName(rawTitle: String, ext: String, maxLen: Int = 80): String {
        val cleanExt = ext.trim().lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]"), "")
            .ifBlank { "mp4" }
        val base = rawTitle
            .replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_")
            .replace(Regex("\\s+"), " ")
            .trim()
            .trim('.')
            .ifBlank { "media_${System.currentTimeMillis()}" }
            .take(maxLen)
            .trim()
        return "$base.$cleanExt"
    }

    /**
     * مكان الأجزاء المؤقتة: filesDir مش cacheDir.
     *
     * cacheDir النظام ممكن يمسحه في أي وقت (ضغط تخزين، أو المستخدم بيمسح الكاش)،
     * وساعتها تقدّم التحميل يضيع من غير ما حد يعرف. filesDir بيتشال بس لما
     * المستخدم يمسح بيانات التطبيق أو يشيله، فالتقدّم بيفضل موجود والاستئناف بيكمّل.
     */
    fun getTempPartDir(context: Context): File {
        val appCtx = context.applicationContext
        val dir = File(appCtx.filesDir, TEMP_DIR_NAME)
        if (!dir.exists()) dir.mkdirs()
        runCatching { migrateLegacyCacheParts(appCtx, dir) }
        return dir
    }

    /** ينقل أي أجزاء قديمة كانت في cacheDir للمكان الجديد بدل ما تتوه. */
    private fun migrateLegacyCacheParts(context: Context, target: File) {
        val legacy = File(context.cacheDir, TEMP_DIR_NAME)
        if (!legacy.isDirectory) return
        if (legacy.absolutePath == target.absolutePath) return
        legacy.listFiles()?.forEach { old ->
            val dest = File(target, old.name)
            if (dest.exists()) {
                old.delete()
                return@forEach
            }
            val moved = runCatching { old.renameTo(dest) }.getOrDefault(false)
            if (!moved) {
                runCatching {
                    old.copyTo(dest, overwrite = true)
                    old.delete()
                }
            }
        }
        runCatching { legacy.delete() }
    }

    fun prepareTempPartFile(context: Context, downloadId: String, fileName: String): File {
        val dir = getTempPartDir(context)
        val safeName = fileName.replace(Regex("[^A-Za-z0-9._\\-\\u0600-\\u06FF ]"), "_")
        return File(dir, "${downloadId}_$safeName.part")
    }

    fun prepareYtDlpTempBase(context: Context, downloadId: String): File {
        val dir = getTempPartDir(context)
        return File(dir, "yt_$downloadId")
    }

    fun hasEnoughFreeSpace(context: Context, requiredBytes: Long): Boolean {
        if (requiredBytes <= 0L) return true
        val safetyMargin = 20L * 1024L * 1024L
        val needed = requiredBytes + safetyMargin
        return try {
            val internalStat = StatFs(context.filesDir.absolutePath)
            if (internalStat.availableBytes < needed) return false
            val externalDir = context.getExternalFilesDir(null)
            if (externalDir != null) {
                val extStat = StatFs(externalDir.absolutePath)
                if (extStat.availableBytes < needed) return false
            }
            true
        } catch (_: Throwable) {
            true
        }
    }

    fun moveTempFileToPublicDownloads(
        context: Context,
        sourceFile: File,
        desiredFileName: String,
        mimeType: String,
        isAudioOnly: Boolean
    ): Result<Pair<String, String>> {
        if (!sourceFile.exists() || sourceFile.length() <= 0L) {
            return Result.failure(IOException("الملف المؤقت فارغ أو غير موجود"))
        }

        val subFolder = if (isAudioOnly) "Audio" else "Video"
        val relativeFolder = "${Environment.DIRECTORY_DOWNLOADS}/$APP_FOLDER_NAME/$subFolder"

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            moveViaMediaStoreQ(context, sourceFile, desiredFileName, mimeType, relativeFolder)
        } else {
            moveViaLegacyPublicDir(context, sourceFile, desiredFileName, mimeType, subFolder)
        }
    }

    private fun moveViaMediaStoreQ(
        context: Context,
        sourceFile: File,
        desiredFileName: String,
        mimeType: String,
        relativeFolder: String
    ): Result<Pair<String, String>> {
        val resolver = context.contentResolver
        val dotIndex = desiredFileName.lastIndexOf('.')
        val baseName = if (dotIndex > 0) desiredFileName.substring(0, dotIndex) else desiredFileName
        val ext = if (dotIndex > 0) desiredFileName.substring(dotIndex) else ""

        var attempt = 0
        var finalName = desiredFileName
        var insertedUri: Uri? = null

        return try {
            while (attempt < 50 && insertedUri == null) {
                finalName = if (attempt == 0) desiredFileName else "${baseName}_($attempt)$ext"
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, finalName)
                    put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        put(MediaStore.MediaColumns.RELATIVE_PATH, relativeFolder)
                        put(MediaStore.MediaColumns.IS_PENDING, 1)
                    }
                }
                val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI
                } else {
                    MediaStore.Files.getContentUri("external")
                }
                try {
                    insertedUri = resolver.insert(collection, values)
                } catch (_: Throwable) {
                    attempt++
                }
                if (insertedUri == null) attempt++
            }

            val targetUri = insertedUri ?: return Result.failure(
                IOException("تعذر إنشاء ملف الوجهة في مجلد التنزيلات")
            )

            resolver.openOutputStream(targetUri)?.use { out ->
                FileInputStream(sourceFile).use { input ->
                    val buffer = ByteArray(128 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        out.write(buffer, 0, read)
                    }
                    out.flush()
                }
            } ?: return Result.failure(IOException("تعذر فتح مسار الكتابة في التنزيلات"))

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val publishValues = ContentValues().apply {
                    put(MediaStore.MediaColumns.IS_PENDING, 0)
                }
                resolver.update(targetUri, publishValues, null, null)
            }

            runCatching { sourceFile.delete() }
            val finalDisplay = "$relativeFolder/$finalName"
            com.example.download.service.DownloadNotificationManager.scanFileIntoGallery(
                context = context,
                resolvedFile = null,
                savedUriString = targetUri.toString(),
                displayPath = finalDisplay,
                mimeType = mimeType
            )
            Result.success(targetUri.toString() to finalDisplay)
        } catch (t: Throwable) {
            insertedUri?.let { runCatching { resolver.delete(it, null, null) } }
            Result.failure(t)
        }
    }

    @Suppress("DEPRECATION")
    private fun moveViaLegacyPublicDir(
        context: Context,
        sourceFile: File,
        desiredFileName: String,
        mimeType: String,
        subFolder: String
    ): Result<Pair<String, String>> {
        return try {
            val downloadsRoot = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            val targetDir = File(File(downloadsRoot, APP_FOLDER_NAME), subFolder)
            if (!targetDir.exists() && !targetDir.mkdirs()) {
                return moveViaAppExternalFallback(context, sourceFile, desiredFileName, subFolder)
            }

            val destFile = resolveUniqueFile(targetDir, desiredFileName)
            FileInputStream(sourceFile).use { input ->
                destFile.outputStream().use { output ->
                    val buffer = ByteArray(128 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                    }
                    output.flush()
                }
            }
            runCatching { sourceFile.delete() }
            runCatching {
                MediaScannerConnection.scanFile(
                    context,
                    arrayOf(destFile.absolutePath),
                    arrayOf(mimeType),
                    null
                )
            }
            Result.success(Uri.fromFile(destFile).toString() to "Download/$APP_FOLDER_NAME/$subFolder/${destFile.name}")
        } catch (_: SecurityException) {
            moveViaAppExternalFallback(context, sourceFile, desiredFileName, subFolder)
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    private fun moveViaAppExternalFallback(
        context: Context,
        sourceFile: File,
        desiredFileName: String,
        subFolder: String
    ): Result<Pair<String, String>> {
        return try {
            val baseDir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
            val targetDir = File(File(baseDir, APP_FOLDER_NAME), subFolder)
            if (!targetDir.exists()) targetDir.mkdirs()
            val destFile = resolveUniqueFile(targetDir, desiredFileName)
            sourceFile.copyTo(destFile, overwrite = false)
            runCatching { sourceFile.delete() }
            Result.success(Uri.fromFile(destFile).toString() to destFile.absolutePath)
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    private fun resolveUniqueFile(dir: File, desiredName: String): File {
        var candidate = File(dir, desiredName)
        if (!candidate.exists()) return candidate
        val dotIdx = desiredName.lastIndexOf('.')
        val base = if (dotIdx > 0) desiredName.substring(0, dotIdx) else desiredName
        val ext = if (dotIdx > 0) desiredName.substring(dotIdx) else ""
        var counter = 1
        while (candidate.exists() && counter < 500) {
            candidate = File(dir, "${base}_($counter)$ext")
            counter++
        }
        return candidate
    }

    fun cleanupOrphanPartFiles(context: Context, activeDownloadIds: Set<String>): Int {
        var deletedCount = 0
        val now = System.currentTimeMillis()

        fun cleanDirPartFiles(dir: File, deleteNonPartOldFiles: Boolean) {
            val files = dir.listFiles() ?: return
            for (file in files) {
                if (file.isDirectory) {
                    cleanDirPartFiles(file, deleteNonPartOldFiles = false)
                    continue
                }
                val name = file.name
                val belongsToActive = activeDownloadIds.any { id ->
                    name.startsWith("${id}_") || name.startsWith("yt_$id") || name.contains(id)
                }
                if (!belongsToActive) {
                    val ageMs = now - file.lastModified()
                    val shouldDelete = if (deleteNonPartOldFiles) {
                        ageMs > 60_000L || !name.endsWith(".part")
                    } else {
                        name.endsWith(".part") && ageMs > 60_000L
                    }
                    if (shouldDelete && runCatching { file.delete() }.getOrDefault(false)) {
                        deletedCount++
                    }
                }
            }
        }

        cleanDirPartFiles(getTempPartDir(context), deleteNonPartOldFiles = true)

        // Also clean any leftover .part files in current ("رسالة") and legacy ("Zajil", "HawasElDirasa") folders
        getCandidateDownloadRoots(context).forEach { root ->
            ALL_FOLDER_NAMES.forEach { folderName ->
                val folder = File(root, folderName)
                if (folder.exists() && folder.isDirectory) {
                    cleanDirPartFiles(folder, deleteNonPartOldFiles = false)
                }
            }
        }
        return deletedCount
    }

    @Suppress("DEPRECATION")
    private fun getCandidateDownloadRoots(context: Context): List<File> {
        val roots = mutableListOf<File>()
        runCatching {
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)?.let { roots.add(it) }
        }
        runCatching {
            context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)?.let { roots.add(it) }
        }
        return roots.distinctBy { it.absolutePath }
    }

    fun buildDisplayPathVariants(displayPath: String?, fileName: String? = null): List<String> {
        val variants = linkedSetOf<String>()
        val raw = displayPath?.trim().orEmpty()
        if (raw.isNotBlank()) {
            variants.add(raw)
            val normalized = raw.trimStart('/')
            for (folder in ALL_FOLDER_NAMES) {
                for (otherFolder in ALL_FOLDER_NAMES) {
                    val prefix1 = "Download/$folder/"
                    if (normalized.startsWith(prefix1, ignoreCase = true)) {
                        val suffix = normalized.substring(prefix1.length)
                        variants.add("Download/$otherFolder/$suffix")
                    }
                }
            }
        }
        val cleanName = fileName?.trim()?.takeIf { it.isNotBlank() }
            ?: raw.substringAfterLast('/', "").takeIf { it.isNotBlank() && it.contains('.') }
        if (!cleanName.isNullOrBlank()) {
            val subFolders = listOf("Video", "Audio", "Study", "Image", "Document", "")
            for (folder in ALL_FOLDER_NAMES) {
                for (sub in subFolders) {
                    if (sub.isEmpty()) {
                        variants.add("Download/$folder/$cleanName")
                    } else {
                        variants.add("Download/$folder/$sub/$cleanName")
                    }
                }
            }
        }
        return variants.toList()
    }

    @Suppress("DEPRECATION")
    fun resolveExistingDownloadedFile(
        context: Context,
        outputUri: String?,
        displayPath: String?,
        fileName: String? = null
    ): File? {
        if (!outputUri.isNullOrBlank()) {
            val uri = runCatching { Uri.parse(outputUri) }.getOrNull()
            if (uri != null) {
                if (uri.scheme.equals("file", ignoreCase = true)) {
                    val f = uri.path?.let(::File)
                    if (f != null && f.exists() && f.length() > 0L) return f
                } else if (uri.scheme.equals("content", ignoreCase = true)) {
                    val dataPath = runCatching {
                        context.contentResolver.query(
                            uri,
                            arrayOf(MediaStore.MediaColumns.DATA),
                            null,
                            null,
                            null
                        )?.use { cursor ->
                            if (cursor.moveToFirst()) {
                                val idx = cursor.getColumnIndex(MediaStore.MediaColumns.DATA)
                                if (idx >= 0) cursor.getString(idx) else null
                            } else null
                        }
                    }.getOrNull()
                    if (!dataPath.isNullOrBlank()) {
                        val f = File(dataPath)
                        if (f.exists() && f.length() > 0L) return f
                    }
                }
            }
        }

        val publicRoot = runCatching { Environment.getExternalStorageDirectory() }.getOrNull()
        val downloadRoots = getCandidateDownloadRoots(context)
        val pathVariants = buildDisplayPathVariants(displayPath, fileName)

        for (variant in pathVariants) {
            val direct = File(variant)
            if (direct.isAbsolute && direct.exists() && direct.isFile && direct.length() > 0L) {
                return direct
            }
            if (publicRoot != null) {
                val underPublic = File(publicRoot, variant.trimStart('/'))
                if (underPublic.exists() && underPublic.isFile && underPublic.length() > 0L) {
                    return underPublic
                }
            }
            val relativeAfterDownload = variant.trimStart('/').removePrefix("Download/").removePrefix("download/")
            for (dlRoot in downloadRoots) {
                val candidate = File(dlRoot, relativeAfterDownload)
                if (candidate.exists() && candidate.isFile && candidate.length() > 0L) {
                    return candidate
                }
            }
        }

        val targetName = fileName?.trim()?.takeIf { it.isNotBlank() }
            ?: displayPath?.substringAfterLast('/')?.trim()?.takeIf { it.isNotBlank() && it.contains('.') }
        if (!targetName.isNullOrBlank() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val mediaStoreUri = queryMediaStoreUriByFileName(context, targetName)
            if (mediaStoreUri != null) {
                val dataPath = runCatching {
                    context.contentResolver.query(
                        mediaStoreUri,
                        arrayOf(MediaStore.MediaColumns.DATA),
                        null,
                        null,
                        null
                    )?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            val idx = cursor.getColumnIndex(MediaStore.MediaColumns.DATA)
                            if (idx >= 0) cursor.getString(idx) else null
                        } else null
                    }
                }.getOrNull()
                if (!dataPath.isNullOrBlank()) {
                    val f = File(dataPath)
                    if (f.exists() && f.length() > 0L) return f
                }
            }
        }

        return null
    }

    fun resolveExistingDownloadUri(
        context: Context,
        outputUri: String?,
        displayPath: String?,
        fileName: String? = null
    ): Uri? {
        if (!outputUri.isNullOrBlank()) {
            val parsed = runCatching { Uri.parse(outputUri) }.getOrNull()
            if (parsed != null) {
                when (parsed.scheme?.lowercase(Locale.ROOT)) {
                    "content" -> {
                        val openable = runCatching {
                            context.contentResolver.openAssetFileDescriptor(parsed, "r")?.use { true } ?: false
                        }.getOrDefault(false)
                        if (openable) return parsed
                    }
                    "file" -> {
                        val f = parsed.path?.let(::File)
                        if (f != null && f.exists() && f.length() > 0L) {
                            return runCatching {
                                androidx.core.content.FileProvider.getUriForFile(
                                    context,
                                    "${context.packageName}.fileprovider",
                                    f
                                )
                            }.getOrDefault(parsed)
                        }
                    }
                }
            }
        }

        val targetName = fileName?.trim()?.takeIf { it.isNotBlank() }
            ?: displayPath?.substringAfterLast('/')?.trim()?.takeIf { it.isNotBlank() && it.contains('.') }
        if (!targetName.isNullOrBlank() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            queryMediaStoreUriByFileName(context, targetName)?.let { return it }
        }

        val resolvedFile = resolveExistingDownloadedFile(context, outputUri, displayPath, fileName)
        if (resolvedFile != null && resolvedFile.exists()) {
            return runCatching {
                androidx.core.content.FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    resolvedFile
                )
            }.getOrElse { Uri.fromFile(resolvedFile) }
        }

        return outputUri?.takeIf { it.isNotBlank() }?.let { runCatching { Uri.parse(it) }.getOrNull() }
    }

    private fun queryMediaStoreUriByFileName(context: Context, targetFileName: String): Uri? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        return runCatching {
            val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
            val folderClauses = ALL_FOLDER_NAMES.joinToString(" OR ") {
                "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?"
            }
            val selection = "${MediaStore.MediaColumns.DISPLAY_NAME} = ? AND ($folderClauses)"
            val selectionArgs = arrayOf(targetFileName) + ALL_FOLDER_NAMES.map {
                "%${Environment.DIRECTORY_DOWNLOADS}/$it%"
            }.toTypedArray()

            context.contentResolver.query(
                collection,
                arrayOf(MediaStore.MediaColumns._ID),
                selection,
                selectionArgs,
                "${MediaStore.MediaColumns.DATE_ADDED} DESC"
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                    val id = cursor.getLong(idCol)
                    android.content.ContentUris.withAppendedId(collection, id)
                } else null
            }
        }.getOrNull()
    }

    fun querySavedFilesInAllFolders(context: Context): List<DiscoveredDownloadFile> {
        val discovered = linkedMapOf<String, DiscoveredDownloadFile>()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
                val folderClauses = ALL_FOLDER_NAMES.joinToString(" OR ") {
                    "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?"
                }
                val selectionArgs = ALL_FOLDER_NAMES.map {
                    "%${Environment.DIRECTORY_DOWNLOADS}/$it%"
                }.toTypedArray()

                context.contentResolver.query(
                    collection,
                    arrayOf(
                        MediaStore.MediaColumns._ID,
                        MediaStore.MediaColumns.DISPLAY_NAME,
                        MediaStore.MediaColumns.MIME_TYPE,
                        MediaStore.MediaColumns.SIZE,
                        MediaStore.MediaColumns.RELATIVE_PATH,
                        MediaStore.MediaColumns.DATE_MODIFIED
                    ),
                    folderClauses,
                    selectionArgs,
                    "${MediaStore.MediaColumns.DATE_MODIFIED} DESC"
                )?.use { cursor ->
                    val idCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                    val nameCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                    val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)
                    val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                    val relCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.RELATIVE_PATH)
                    val modCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_MODIFIED)

                    while (cursor.moveToNext()) {
                        val name = cursor.getString(nameCol)?.trim().orEmpty()
                        if (name.isBlank() || name.endsWith(".part", ignoreCase = true)) continue
                        val size = cursor.getLong(sizeCol)
                        if (size <= 0L) continue
                        val id = cursor.getLong(idCol)
                        val uri = android.content.ContentUris.withAppendedId(collection, id)
                        val relPath = cursor.getString(relCol)?.trimEnd('/').orEmpty()
                            .ifBlank { "Download/$APP_FOLDER_NAME" }
                        val mime = cursor.getString(mimeCol)?.ifBlank { inferMimeFromName(name) }
                            ?: inferMimeFromName(name)
                        val isAudio = mime.startsWith("audio/", ignoreCase = true) ||
                            relPath.endsWith("/Audio", ignoreCase = true)
                        val displayPath = "$relPath/$name"
                        val modifiedMs = cursor.getLong(modCol) * 1000L
                        discovered.putIfAbsent(
                            name.lowercase(Locale.ROOT),
                            DiscoveredDownloadFile(
                                uriString = uri.toString(),
                                displayPath = displayPath,
                                fileName = name,
                                mimeType = mime,
                                sizeBytes = size,
                                isAudioOnly = isAudio,
                                lastModifiedMs = if (modifiedMs > 0L) modifiedMs else System.currentTimeMillis()
                            )
                        )
                    }
                }
            }
        }

        getCandidateDownloadRoots(context).forEach { root ->
            ALL_FOLDER_NAMES.forEach { folderName ->
                val baseFolder = File(root, folderName)
                if (baseFolder.exists() && baseFolder.isDirectory) {
                    baseFolder.walkTopDown().forEach { file ->
                        if (file.isFile && !file.name.endsWith(".part", ignoreCase = true) && file.length() > 0L) {
                            val key = file.name.lowercase(Locale.ROOT)
                            if (!discovered.containsKey(key)) {
                                val mime = inferMimeFromName(file.name)
                                val parentName = file.parentFile?.name.orEmpty()
                                val subPath = if (parentName.equals(folderName, ignoreCase = true)) {
                                    "Download/$folderName/${file.name}"
                                } else {
                                    "Download/$folderName/$parentName/${file.name}"
                                }
                                discovered[key] = DiscoveredDownloadFile(
                                    uriString = Uri.fromFile(file).toString(),
                                    displayPath = subPath,
                                    fileName = file.name,
                                    mimeType = mime,
                                    sizeBytes = file.length(),
                                    isAudioOnly = mime.startsWith("audio/", ignoreCase = true) ||
                                        parentName.equals("Audio", ignoreCase = true),
                                    lastModifiedMs = file.lastModified()
                                )
                            }
                        }
                    }
                }
            }
        }

        return discovered.values.toList()
    }

    fun deleteDownloadedFile(
        context: Context,
        outputUri: String?,
        displayPath: String?,
        fileName: String? = null
    ): Boolean {
        var deletedAny = false
        val resolvedFile = resolveExistingDownloadedFile(context, outputUri, displayPath, fileName)
        if (!outputUri.isNullOrBlank()) {
            val uri = runCatching { Uri.parse(outputUri) }.getOrNull()
            if (uri != null && uri.scheme.equals("content", ignoreCase = true)) {
                val rows = runCatching { context.contentResolver.delete(uri, null, null) }.getOrDefault(0)
                if (rows > 0) deletedAny = true
            }
        }
        val targetName = fileName?.trim()?.takeIf { it.isNotBlank() }
            ?: displayPath?.substringAfterLast('/')?.trim()?.takeIf { it.isNotBlank() && it.contains('.') }
        if (!deletedAny && !targetName.isNullOrBlank() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            queryMediaStoreUriByFileName(context, targetName)?.let { mediaUri ->
                val rows = runCatching { context.contentResolver.delete(mediaUri, null, null) }.getOrDefault(0)
                if (rows > 0) deletedAny = true
            }
        }
        if (resolvedFile != null && resolvedFile.exists()) {
            if (runCatching { resolvedFile.delete() }.getOrDefault(false)) {
                deletedAny = true
            }
        }
        return deletedAny
    }

    private fun inferMimeFromName(fileName: String): String {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return when (ext) {
            "mp3" -> "audio/mpeg"
            "m4a", "aac" -> "audio/mp4"
            "ogg", "opus" -> "audio/ogg"
            "wav" -> "audio/wav"
            "webm" -> "video/webm"
            "mkv" -> "video/x-matroska"
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "pdf" -> "application/pdf"
            else -> "video/mp4"
        }
    }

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

    fun formatSpeed(bytesPerSec: Long): String {
        if (bytesPerSec <= 0L) return "0 ك.ب/ث"
        val kb = bytesPerSec / 1024.0
        if (kb < 1024.0) return String.format(Locale.US, "%.0f ك.ب/ث", kb)
        val mb = kb / 1024.0
        return String.format(Locale.US, "%.2f م.ب/ث", mb)
    }

    fun formatEta(seconds: Long): String {
        if (seconds <= 0L) return "--"
        val hrs = seconds / 3600
        val mins = (seconds % 3600) / 60
        val secs = seconds % 60
        return when {
            hrs > 0 -> String.format(Locale.US, "%d س %02d د", hrs, mins)
            mins > 0 -> String.format(Locale.US, "%d د %02d ث", mins, secs)
            else -> String.format(Locale.US, "%d ث", secs)
        }
    }
}
