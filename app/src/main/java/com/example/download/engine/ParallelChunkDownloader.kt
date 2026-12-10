package com.example.download.engine

import com.example.download.core.data.RoomChunkMetadataStore
import com.example.download.core.downloader.ChunkMetadataStore
import com.example.download.core.downloader.DownloadJobSpec
import com.example.download.core.downloader.SegmentedDownloadEngine
import com.example.download.core.model.DownloadEngineException
import com.example.download.core.model.DownloadError
import com.example.download.core.model.EngineDownloadState
import com.example.download.data.ChunkEntity
import com.example.download.data.DownloadDao
import com.example.download.data.DownloadEntity
import com.example.download.data.DownloadStatus
import com.example.download.data.LiveProgressSnapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Protocol
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit

class ExpiredDownloadUrlException(val statusCode: Int) : IOException("HTTP $statusCode")

data class ProbeMetadata(
    val totalBytes: Long,
    val supportsRange: Boolean,
    val etag: String?,
    val lastModified: String?
)

/**
 * Compatibility facade preserving public API signatures while delegating all chunked HTTP
 * transfers, ETag/Last-Modified server-change checks, strict HTTP 206 verification, and
 * final integrity checks to [SegmentedDownloadEngine].
 *
 * On top of the engine this facade owns the transfer-level stall watchdog. The engine detects a
 * dead connection only per request (OkHttp connect 15 s / read 25 s and a bounded retry ladder),
 * so a transfer whose workers are alive but receiving nothing could sit at zero bytes per second
 * without ever producing a verdict. The watchdog watches the byte counter itself: if it stops
 * advancing for [STALL_WINDOW_MS] once bytes have started, or for [FIRST_BYTE_GRACE_MS] before the
 * first byte arrives, the attempt is cancelled and retried. The retry re-enters
 * [SegmentedDownloadEngine.download] with the same download id, part file and server metadata, so
 * it continues from the bytes already on disk instead of starting over. Only after
 * [MAX_STALL_RETRIES] automatic retries does the failure surface as
 * [DownloadError.DownloadStalled], naming the byte count, the retry count and the last HTTP state.
 */
class ParallelChunkDownloader(
    private val dao: DownloadDao
) {
    private val httpClient: OkHttpClient by lazy {
        val dispatcher = Dispatcher().apply {
            maxRequests = 64
            maxRequestsPerHost = 24
        }
        OkHttpClient.Builder()
            .dispatcher(dispatcher)
            .connectionPool(ConnectionPool(24, 5, TimeUnit.MINUTES))
            .protocols(listOf(Protocol.HTTP_1_1))
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    suspend fun download(
        entity: DownloadEntity,
        headers: Map<String, String>,
        requestedChunks: Int,
        speedLimitKBps: Int,
        onRefreshDirectUrl: suspend () -> Pair<String, Map<String, String>>?,
        onProgress: (downloadedBytes: Long, totalBytes: Long, snapshot: LiveProgressSnapshot) -> Unit,
        isPausedOrCanceled: () -> Boolean = { false }
    ): File {
        val store = RoomChunkMetadataStore(dao) { downloadId, state, err ->
            val legacyStatus = when (state) {
                EngineDownloadState.RETRYING -> DownloadStatus.DOWNLOADING
                else -> state.toSmartDownloadStatus()
            }
            if (state == EngineDownloadState.DOWNLOADING ||
                state == EngineDownloadState.RETRYING ||
                state == EngineDownloadState.VERIFYING ||
                state == EngineDownloadState.MERGING
            ) {
                dao.updateStatus(
                    id = downloadId,
                    status = legacyStatus,
                    threads = if (state == EngineDownloadState.VERIFYING || state == EngineDownloadState.MERGING) 1 else requestedChunks,
                    errorMsg = err?.userMessageAr,
                    diagnostic = err?.technicalDetail,
                    engineState = state.name,
                    errorCode = err?.code
                )
            }
        }
        val engine = SegmentedDownloadEngine(store, httpClient)
        val spec = DownloadJobSpec(
            downloadId = entity.id,
            url = entity.resolvedUrl.ifBlank { entity.originalUrl },
            headers = headers,
            targetPartFile = File(entity.tempPartPath),
            expectedMimeType = entity.mimeType,
            requestedChunks = requestedChunks,
            speedLimitKBps = speedLimitKBps,
            savedEtag = entity.etag,
            savedLastModified = entity.lastModified,
            savedTotalBytes = entity.totalBytes,
            failIfFileChangedOnServer = true,
            isPausedOrCanceled = isPausedOrCanceled,
            onRefreshExpiredUrl = onRefreshDirectUrl,
            onProgress = onProgress
        )
        return downloadWithStallRecovery(engine, store, spec, onProgress, isPausedOrCanceled)
    }

    suspend fun downloadSideTrack(
        downloadId: String,
        url: String,
        targetFile: File,
        expectedMimeType: String,
        headers: Map<String, String>,
        requestedChunks: Int,
        speedLimitKBps: Int,
        onRefreshDirectUrl: suspend () -> Pair<String, Map<String, String>>?,
        onProgress: (downloadedBytes: Long, totalBytes: Long, snapshot: LiveProgressSnapshot) -> Unit,
        isPausedOrCanceled: () -> Boolean = { false }
    ): File {
        val store = com.example.download.core.downloader.InMemoryChunkMetadataStore()
        val engine = SegmentedDownloadEngine(store, httpClient)
        val spec = DownloadJobSpec(
            downloadId = downloadId,
            url = url,
            headers = headers,
            targetPartFile = targetFile,
            expectedMimeType = expectedMimeType,
            requestedChunks = requestedChunks,
            speedLimitKBps = speedLimitKBps,
            failIfFileChangedOnServer = false,
            isPausedOrCanceled = isPausedOrCanceled,
            onRefreshExpiredUrl = onRefreshDirectUrl,
            onProgress = onProgress
        )
        return downloadWithStallRecovery(engine, store, spec, onProgress, isPausedOrCanceled)
    }

    private suspend fun downloadWithStallRecovery(
        engine: SegmentedDownloadEngine,
        store: ChunkMetadataStore,
        spec: DownloadJobSpec,
        onProgress: (downloadedBytes: Long, totalBytes: Long, snapshot: LiveProgressSnapshot) -> Unit,
        isPausedOrCanceled: () -> Boolean
    ): File {
        var automaticRetries = 0
        while (true) {
            val watchdog = StallWatchdog(isPausedOrCanceled)
            try {
                return runAttemptWithWatchdog(engine, spec, watchdog, onProgress)
            } catch (stall: StallDetectedException) {
                if (isPausedOrCanceled()) {
                    throw CancellationException("Download paused or cancelled")
                }
                if (automaticRetries >= MAX_STALL_RETRIES) {
                    throw DownloadEngineException(buildStallError(engine, spec, stall.snapshot, automaticRetries + 1))
                }
                automaticRetries++
                store.onStateChanged(spec.downloadId, EngineDownloadState.RETRYING)
            }
        }
    }

    private suspend fun runAttemptWithWatchdog(
        engine: SegmentedDownloadEngine,
        spec: DownloadJobSpec,
        watchdog: StallWatchdog,
        onProgress: (downloadedBytes: Long, totalBytes: Long, snapshot: LiveProgressSnapshot) -> Unit
    ): File = coroutineScope {
        var stallSnapshot: StallSnapshot? = null
        val watchedSpec = spec.copy(
            onProgress = { downloadedBytes, totalBytes, snapshot ->
                watchdog.record(downloadedBytes, totalBytes)
                onProgress(downloadedBytes, totalBytes, snapshot)
            }
        )
        val work = async { engine.download(watchedSpec) }
        val monitor = launch {
            while (isActive) {
                delay(WATCHDOG_TICK_MS)
                if (watchdog.isStalled()) {
                    stallSnapshot = watchdog.snapshot()
                    work.cancel()
                    return@launch
                }
            }
        }
        try {
            val result = work.await()
            monitor.cancel()
            result
        } catch (cancellation: CancellationException) {
            monitor.cancel()
            val hit = stallSnapshot
            if (hit == null) {
                throw cancellation
            }
            // A cancelled worker may still be inside a blocking socket read. Let it drain so the
            // retry cannot write the part file while the previous attempt still holds it.
            withTimeoutOrNull(WORKER_DRAIN_TIMEOUT_MS) { work.join() }
            throw StallDetectedException(hit)
        }
    }

    private fun buildStallError(
        engine: SegmentedDownloadEngine,
        spec: DownloadJobSpec,
        snapshot: StallSnapshot,
        attempts: Int
    ): DownloadError.DownloadStalled {
        val lastHttpState = runCatching {
            val probe = engine.probeServer(spec.url, spec.headers)
            "HTTP ${probe.statusCode} (${probe.contentType.ifBlank { "unknown type" }})"
        }.getOrElse { "probe failed: ${it.message ?: it::class.java.simpleName}" }

        val bytesOnDisk = runCatching { spec.targetPartFile.length() }.getOrDefault(0L)
        val resumable = bytesOnDisk > 0L &&
            (snapshot.totalBytes <= 0L || bytesOnDisk == snapshot.totalBytes)

        val technicalDetail = buildString {
            append("Stall watchdog: no byte progress for ")
            append(snapshot.stalledMs / 1000)
            append("s at ")
            append(snapshot.downloadedBytes)
            append("/")
            append(if (snapshot.totalBytes > 0L) snapshot.totalBytes.toString() else "unknown")
            append(" bytes, after ")
            append(attempts)
            append(" attempt(s) with automatic retry")
            append("; part file ")
            append(bytesOnDisk)
            append(" bytes")
            append("; resumable=")
            append(resumable)
            append("; last HTTP state ")
            append(lastHttpState)
        }

        return DownloadError.DownloadStalled(
            technicalDetail = technicalDetail,
            arabicMessageOverride = buildStallMessage(snapshot, attempts, resumable)
        )
    }

    private fun buildStallMessage(snapshot: StallSnapshot, attempts: Int, resumable: Boolean): String {
        val downloadedMb = formatMb(snapshot.downloadedBytes)
        val sizePart = if (snapshot.totalBytes > 0L) {
            "$downloadedMb من ${formatMb(snapshot.totalBytes)} ميجا"
        } else {
            "$downloadedMb ميجا"
        }
        val retriesPart = if (attempts > 1) {
            "جرّبنا تلقائيًا ${attempts - 1} مرة ووقف تاني."
        } else {
            "وقف قبل ما نجرّب تلقائيًا."
        }
        val resumePart = if (resumable) {
            "اضغط استئناف وهيكمّل من اللي اتنزل."
        } else {
            "اضغط استئناف، بس هنبدأ من الأول لأن مفيش جزء صالح نكمّل منه."
        }
        return "وقف التحميل: مفيش بيانات وصلت لمدة ${STALL_WINDOW_MS / 1000} ثانية. " +
            "$retriesPart نزّلنا $sizePart. $resumePart ولو اتكرر جرّب جودة أقل."
    }

    private fun formatMb(bytes: Long): String =
        String.format(Locale.US, "%.1f", bytes / (1024.0 * 1024.0))

    private class StallDetectedException(val snapshot: StallSnapshot) : IOException("Transfer stalled")

    private data class StallSnapshot(
        val downloadedBytes: Long,
        val totalBytes: Long,
        val stalledMs: Long,
        val sawFirstByte: Boolean
    )

    private class StallWatchdog(
        private val isPausedOrCanceled: () -> Boolean
    ) {
        private val lock = Any()
        private var lastAdvanceAt = System.currentTimeMillis()
        private var highestBytes = 0L
        private var totalBytes = 0L
        private var sawFirstByte = false

        fun record(downloadedBytes: Long, totalBytes: Long) {
            synchronized(lock) {
                if (downloadedBytes > highestBytes) {
                    highestBytes = downloadedBytes
                    lastAdvanceAt = System.currentTimeMillis()
                    if (downloadedBytes > 0L) sawFirstByte = true
                }
                if (totalBytes > 0L) this.totalBytes = totalBytes
            }
        }

        fun isStalled(): Boolean {
            if (isPausedOrCanceled()) return false
            val now = System.currentTimeMillis()
            val (lastAdvance, window) = synchronized(lock) {
                lastAdvanceAt to if (sawFirstByte) STALL_WINDOW_MS else FIRST_BYTE_GRACE_MS
            }
            return now - lastAdvance >= window
        }

        fun snapshot(): StallSnapshot = synchronized(lock) {
            StallSnapshot(
                downloadedBytes = highestBytes,
                totalBytes = totalBytes,
                stalledMs = System.currentTimeMillis() - lastAdvanceAt,
                sawFirstByte = sawFirstByte
            )
        }
    }

    companion object {
        private const val MIN_CHUNK_BYTES = 1024L * 1024L

        /** How long a transfer may show no byte progress once bytes are flowing. */
        private const val STALL_WINDOW_MS = 20_000L

        /** Longer grace before the first byte, so a slow start is not mistaken for a stall. */
        private const val FIRST_BYTE_GRACE_MS = 45_000L

        private const val WATCHDOG_TICK_MS = 2_000L

        /** Automatic retries before the stall is surfaced to the user. */
        private const val MAX_STALL_RETRIES = 2

        /** How long to wait for a cancelled attempt to release its sockets and file handles. */
        private const val WORKER_DRAIN_TIMEOUT_MS = 40_000L

        fun computeOptimalChunkCount(totalBytes: Long, supportsRange: Boolean, requestedChunks: Int): Int {
            if (!supportsRange || totalBytes < 2L * MIN_CHUNK_BYTES) return 1
            val maxBySize = (totalBytes / MIN_CHUNK_BYTES).toInt().coerceAtLeast(1)
            return requestedChunks.coerceIn(8, 16).coerceAtMost(maxBySize)
        }

        fun buildChunkEntities(
            downloadId: String,
            totalBytes: Long,
            chunkCount: Int,
            etag: String?
        ): List<ChunkEntity> {
            return SegmentedDownloadEngine.buildSegmentChunks(totalBytes, chunkCount, etag).map {
                ChunkEntity(
                    downloadId = downloadId,
                    chunkIndex = it.index,
                    startByte = it.startByte,
                    endByte = it.endByte,
                    downloadedBytes = it.downloadedBytes,
                    completed = it.completed,
                    etag = it.etag
                )
            }
        }
    }
}
