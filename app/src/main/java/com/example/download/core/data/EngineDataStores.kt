package com.example.download.core.data

import com.example.download.core.downloader.ChunkMetadataStore
import com.example.download.core.downloader.SegmentChunk
import com.example.download.core.model.DownloadError
import com.example.download.core.model.EngineDownloadState
import com.example.download.data.ChunkEntity
import com.example.download.data.DownloadDao


class RoomChunkMetadataStore(
    private val dao: DownloadDao,
    private val onStateCallback: suspend (downloadId: String, state: EngineDownloadState, error: DownloadError?) -> Unit = { _, _, _ -> }
) : ChunkMetadataStore {

    override suspend fun getChunks(downloadId: String): List<SegmentChunk> {
        return dao.getChunksForDownload(downloadId).map {
            SegmentChunk(
                index = it.chunkIndex,
                startByte = it.startByte,
                endByte = it.endByte,
                downloadedBytes = it.downloadedBytes,
                completed = it.completed,
                etag = it.etag
            )
        }
    }

    override suspend fun saveChunks(downloadId: String, chunks: List<SegmentChunk>) {
        val entities = chunks.map {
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
        dao.replaceChunksForDownload(downloadId, entities)
    }

    override suspend fun clearChunks(downloadId: String) {
        dao.deleteChunksForDownload(downloadId)
    }

    override suspend fun updateProgress(
        downloadId: String,
        downloadedBytes: Long,
        totalBytes: Long,
        activeThreads: Int
    ) {
        dao.updateProgress(downloadId, downloadedBytes, totalBytes, activeThreads)
    }

    override suspend fun updateServerMetadata(
        downloadId: String,
        finalUrl: String,
        etag: String?,
        lastModified: String?
    ) {
        val existing = dao.getDownloadById(downloadId)
        dao.updateResolvedUrl(
            id = downloadId,
            resolvedUrl = finalUrl,
            headersJson = existing?.headersJson,
            etag = etag,
            lastModified = lastModified
        )
    }

    override suspend fun onStateChanged(
        downloadId: String,
        state: EngineDownloadState,
        error: DownloadError?
    ) {
        dao.updateEngineState(downloadId, state.name, error?.code)
        onStateCallback(downloadId, state, error)
    }
}
