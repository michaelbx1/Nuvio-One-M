package com.nuvio.app.features.cloud

import com.nuvio.app.features.addons.httpRequestRaw
import com.nuvio.app.features.debrid.DebridApiJson
import com.nuvio.app.features.debrid.DebridProviders
import com.nuvio.app.features.debrid.encodeFormValue
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.*

internal class AllDebridCloudLibraryProviderApi : CloudLibraryProviderApi {
    override val provider = DebridProviders.AllDebrid

    private suspend fun request(key: String, endpoint: String, form: String = ""): JsonObject {
        val response = httpRequestRaw(
            method = "POST", url = "https://api.alldebrid.com/$endpoint",
            headers = mapOf("Authorization" to "Bearer $key", "Accept" to "application/json",
                "Content-Type" to "application/x-www-form-urlencoded"),
            body = form,
        )
        check(response.status in 200..299) { "AllDebrid request failed (${response.status})" }
        val root = DebridApiJson.json.parseToJsonElement(response.body) as? JsonObject
            ?: error("Invalid AllDebrid response")
        check(root.string("status") == "success") { "AllDebrid rejected the request" }
        return root["data"] as? JsonObject ?: error("Missing AllDebrid data")
    }

    private fun JsonObject.string(key: String): String? =
        (get(key) as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.rows(key: String): List<JsonObject> =
        (get(key) as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }

    private data class Entry(val path: String, val link: String?, val bytes: Long?)

    private fun flatten(nodes: List<JsonObject>, prefix: String = "", depth: Int = 0): List<Entry> {
        if (depth > 32) return emptyList()
        return nodes.flatMap { node ->
            val name = node.string("n")?.takeIf { it.isNotBlank() } ?: return@flatMap emptyList()
            val path = if (prefix.isEmpty()) name else "$prefix/$name"
            val children = node.rows("e")
            if (children.isNotEmpty()) flatten(children, path, depth + 1)
            else listOf(Entry(path, node.string("l"), node.string("s")?.toLongOrNull()))
        }
    }

    private fun Entry.playable(): Boolean = link?.startsWith("https://") == true &&
        path.substringAfterLast('.', "").lowercase() in
        setOf("mkv", "mp4", "avi", "mov", "m4v", "webm", "ts", "m2ts", "mpg", "mpeg")

    private suspend fun entries(key: String, ids: List<String>): Map<String, List<Entry>> {
        val result = mutableMapOf<String, List<Entry>>()
        for (batch in ids.chunked(20)) {
            val form = batch.joinToString("&") { "id%5B%5D=$it" }
            val data = request(key, "v4/magnet/files", form)
            for (row in data.rows("magnets")) {
                val id = row.string("id") ?: continue
                if (id in batch && row["error"] == null) result[id] = flatten(row.rows("files"))
            }
        }
        return result
    }

    override suspend fun listItems(apiKey: String): Result<List<CloudLibraryItem>> = try {
        val rows = request(apiKey, "v4.1/magnet/status").rows("magnets")
        val readyIds = rows.filter { it.string("statusCode") == "4" }
            .mapNotNull { it.string("id")?.takeIf { id -> id.toLongOrNull()?.let { n -> n > 0 } == true } }
        val files = entries(apiKey, readyIds)
        Result.success(rows.mapNotNull { row ->
            val id = row.string("id")?.takeIf { it.toLongOrNull()?.let { n -> n > 0 } == true }
                ?: return@mapNotNull null
            val name = row.string("filename") ?: return@mapNotNull null
            CloudLibraryItem(providerId = provider.id, providerName = provider.displayName,
                id = id, type = CloudLibraryItemType.Torrent, name = name,
                status = row.string("status"), sizeBytes = row.string("size")?.toLongOrNull(),
                files = files[id].orEmpty().map { entry ->
                    CloudLibraryFile(id = entry.path, name = entry.path, sizeBytes = entry.bytes,
                        playable = entry.playable())
                }.distinctBy { it.id })
        }.distinctBy { it.id })
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        Result.failure(IllegalStateException("Could not refresh AllDebrid cloud"))
    }

    override suspend fun resolvePlayback(apiKey: String, item: CloudLibraryItem, file: CloudLibraryFile): CloudLibraryPlaybackResult {
        if (!file.playable || item.providerId != provider.id || item.id.toLongOrNull()?.let { it > 0 } != true)
            return CloudLibraryPlaybackResult.NotPlayable
        return try {
            val entry = entries(apiKey, listOf(item.id))[item.id].orEmpty()
                .singleOrNull { it.path == file.id && it.playable() }
                ?: return CloudLibraryPlaybackResult.NotPlayable
            val link = entry.link ?: return CloudLibraryPlaybackResult.NotPlayable
            val data = request(apiKey, "v4/link/unlock", "link=${encodeFormValue(link)}")
            val url = data.string("link")?.takeIf { it.startsWith("https://") }
                ?: return CloudLibraryPlaybackResult.Failed()
            CloudLibraryPlaybackResult.Success(url, data.string("filename") ?: file.name,
                data.string("filesize")?.toLongOrNull() ?: file.sizeBytes)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            CloudLibraryPlaybackResult.Failed()
        }
    }
}
