package com.nuvio.app.features.cloud

import com.nuvio.app.features.debrid.DebridProviders
import com.nuvio.app.features.debrid.RealDebridApiClient
import kotlinx.coroutines.CancellationException

internal class RealDebridCloudLibraryProviderApi : CloudLibraryProviderApi {
    override val provider = DebridProviders.RealDebrid

    override suspend fun listItems(apiKey: String): Result<List<CloudLibraryItem>> {
        return try {
            val items = mutableListOf<CloudLibraryItem>()
            for (page in 1..100) {
                val response = RealDebridApiClient.listTorrents(apiKey, page, 100)
                check(response.isSuccessful) { "Real-Debrid listing failed (${response.status})" }
                val rows = response.body ?: error("Invalid Real-Debrid response")
                for (row in rows) {
                    val id = row.id ?: continue
                    val name = row.filename ?: row.originalFilename ?: continue
                    val files = if (row.status == "downloaded") {
                        val detail = RealDebridApiClient.getTorrentInfo(apiKey, id)
                        val info = detail.body
                        if (!detail.isSuccessful || info == null) emptyList()
                        else {
                            val selected = info.files.orEmpty().filter { it.selected == 1 }
                            val matched = selected.size == info.links.orEmpty().size
                            selected.mapNotNull { entry ->
                                val fileId = entry.id?.toString() ?: return@mapNotNull null
                                val filename = entry.displayName().takeIf { it.isNotBlank() } ?: return@mapNotNull null
                                CloudLibraryFile(id = fileId, name = filename, sizeBytes = entry.bytes,
                                    playable = matched && filename.substringAfterLast('.', "").lowercase() in
                                    setOf("mkv", "mp4", "avi", "mov", "m4v", "webm", "ts", "m2ts", "mpg", "mpeg"))
                            }
                        }
                    } else emptyList()
                    items.add(CloudLibraryItem(providerId = provider.id, providerName = provider.displayName,
                        id = id, type = CloudLibraryItemType.Torrent, name = name,
                        status = row.status, sizeBytes = row.bytes,
                        progressFraction = row.progress?.coerceIn(0, 100)?.div(100f), files = files))
                }
                if (rows.size < 100) break
            }
            Result.success(items.distinctBy { it.id })
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun resolvePlayback(apiKey: String, item: CloudLibraryItem, file: CloudLibraryFile): CloudLibraryPlaybackResult {
        if (!file.playable || item.providerId != provider.id) return CloudLibraryPlaybackResult.NotPlayable
        return try {
            val response = RealDebridApiClient.getTorrentInfo(apiKey, item.id)
            val info = response.body
            if (!response.isSuccessful || info == null || info.status != "downloaded") return CloudLibraryPlaybackResult.NotPlayable
            val selected = info.files.orEmpty().filter { it.selected == 1 }
            val links = info.links.orEmpty()
            if (selected.size != links.size) return CloudLibraryPlaybackResult.Failed("File links could not be matched safely")
            val index = selected.indexOfFirst { it.id?.toString() == file.id }
            val link = links.getOrNull(index) ?: return CloudLibraryPlaybackResult.NotPlayable
            val resolved = RealDebridApiClient.unrestrictLink(apiKey, link)
            val body = resolved.body
            val url = body?.download?.takeIf { it.startsWith("https://") }
            if (!resolved.isSuccessful || body == null || url == null) return CloudLibraryPlaybackResult.Failed()
            CloudLibraryPlaybackResult.Success(url, body.filename ?: file.name, body.filesize ?: file.sizeBytes)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            CloudLibraryPlaybackResult.Failed()
        }
    }
}
