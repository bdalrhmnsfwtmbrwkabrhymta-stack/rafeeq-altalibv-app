package com.example.domain.prayer

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

data class OnlineMuezzinItem(
    val id: String,
    val titleArabic: String,
    val titleEnglish: String,
    val location: String,
    val audioUrl: String,
    val quality: String = "320 kbps HD"
)

object AdhanAudioDownloaderManager {
    private const val TAG = "AdhanAudioDownloader"
    private const val ADHAN_VOICES_DIR = "adhan_voices"

    /**
     * اتشالت بالكامل: كانت بتشاور على ملفات في ريبو GitHub تالت (Kiwifu/adhan-mp3)
     * مصدرها وترخيصها غير موثّقين، ومكتوب عليها «320 kbps HD» وهي مش كده.
     *
     * بديلها: مكتبة أصوات الأذان (١٨ صوت) من GitHub releases بتاعتنا، وكل صوت
     * فيه رخصته ومؤلفه وحجمه الحقيقي من الكتالوج.
     */
    val ONLINE_MUEZZIN_LIST: List<OnlineMuezzinItem> = emptyList()

    fun getVoiceDir(context: Context): File {
        val dir = File(context.filesDir, ADHAN_VOICES_DIR)
        if (!dir.exists()) {
            dir.mkdirs()
        }
        return dir
    }

    fun getDownloadedVoiceFile(context: Context, voiceIdOrName: String): File {
        val safeFileName = voiceIdOrName.replace("[^a-zA-Z0-9_]".toRegex(), "_") + ".mp3"
        return File(getVoiceDir(context), safeFileName)
    }

    fun isDownloaded(context: Context, voiceIdOrName: String): Boolean {
        val file = getDownloadedVoiceFile(context, voiceIdOrName)
        return file.exists() && file.length() > 10 * 1024 // > 10KB
    }

    suspend fun autoSyncHighQualityPacks(context: Context): Int {
        var syncedCount = 0
        for (item in ONLINE_MUEZZIN_LIST) {
            if (isDownloaded(context, item.id)) {
                syncedCount++
            } else {
                if (downloadVoice(context, item) {}) {
                    syncedCount++
                }
            }
        }
        return syncedCount
    }

    suspend fun downloadVoice(
        context: Context,
        voice: OnlineMuezzinItem,
        onProgress: (Int) -> Unit
    ): Boolean = withContext(Dispatchers.IO) {
        val targetFile = getDownloadedVoiceFile(context, voice.id)
        val tempFile = File(getVoiceDir(context), "${voice.id}_temp.mp3")

        try {
            val url = URL(voice.audioUrl)
            val connection = url.openConnection() as HttpURLConnection
            connection.connectTimeout = 15000
            connection.readTimeout = 15000
            connection.requestMethod = "GET"
            connection.instanceFollowRedirects = true
            connection.connect()

            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                Log.e(TAG, "Server returned HTTP ${connection.responseCode} for ${voice.titleArabic}")
                return@withContext false
            }

            val fileLength = connection.contentLength
            val inputStream = connection.inputStream
            val outputStream = FileOutputStream(tempFile)

            val data = ByteArray(4096)
            var total: Long = 0
            var count: Int

            while (inputStream.read(data).also { count = it } != -1) {
                total += count.toLong()
                if (fileLength > 0) {
                    val progress = (total * 100 / fileLength).toInt()
                    withContext(Dispatchers.Main) {
                        onProgress(progress)
                    }
                }
                outputStream.write(data, 0, count)
            }

            outputStream.flush()
            outputStream.close()
            inputStream.close()

            if (tempFile.length() > 10 * 1024) {
                if (targetFile.exists()) targetFile.delete()
                tempFile.renameTo(targetFile)
                val titleFile = getDownloadedVoiceFile(context, voice.titleArabic)
                if (titleFile.exists()) titleFile.delete()
                try {
                    targetFile.copyTo(titleFile, overwrite = true)
                } catch (_: Exception) {}

                Log.d(TAG, "Successfully downloaded adhan voice: ${voice.titleArabic}")
                return@withContext true
            } else {
                tempFile.delete()
                return@withContext false
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed downloading adhan voice ${voice.titleArabic}", e)
            try { tempFile.delete() } catch (_: Exception) {}
            return@withContext false
        }
    }

    fun deleteDownloadedVoice(context: Context, voiceIdOrName: String): Boolean {
        return try {
            val file = getDownloadedVoiceFile(context, voiceIdOrName)
            if (file.exists()) file.delete() else true
        } catch (e: Exception) {
            false
        }
    }
}
