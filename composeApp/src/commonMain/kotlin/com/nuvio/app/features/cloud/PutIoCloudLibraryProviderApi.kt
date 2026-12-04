package com.nuvio.app.features.cloud

import com.nuvio.app.features.addons.httpRequestRaw
import com.nuvio.app.features.debrid.DebridApiJson
import com.nuvio.app.features.debrid.DebridProviders
import com.nuvio.app.features.debrid.encodePathSegment
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.*

/** Read-only browsing of the signed-in user's existing files. */
internal class PutIoCloudLibraryProviderApi : CloudLibraryProviderApi {
    override val provider = DebridProviders.PutIo
    private val base = "https://api.put.io/v2"
    private fun JsonObject.str(key: String) = (get(key) as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.id() = str("id")?.toLongOrNull()?.takeIf { it > 0 }
    private fun JsonObject.folder() = str("content_type") == "application/x-directory" || str("file_type") == "FOLDER"
    private fun JsonObject.video() = !folder() && (str("content_type")?.startsWith("video/") == true ||
        str("name")?.substringAfterLast('.', "")?.lowercase() in setOf("mp4","mkv","webm","mov","avi","m4v","ts","m2ts","mpg","mpeg"))

    private suspend fun request(key: String, path: String): JsonObject {
        val response = httpRequestRaw(method = "GET", url = "$base/$path",
            headers = mapOf("Authorization" to "Bearer $key", "Accept" to "application/json"), body = "")
        check(response.status in 200..299) { "Put.io request failed (${response.status})" }
        val root = DebridApiJson.json.parseToJsonElement(response.body) as? JsonObject ?: error("Invalid response")
        check(root.str("status") == "OK") { "Put.io rejected the request" }
        return root
    }

    private suspend fun listFolder(key: String, parent: Long): List<JsonObject> {
        var root = request(key, "files/list?parent_id=$parent&per_page=100")
        val result = mutableListOf<JsonObject>()
        val cursors = mutableSetOf<String>()
        repeat(100) {
            val rows = root["files"] as? JsonArray ?: error("Invalid file listing")
            result.addAll(rows.mapNotNull { it as? JsonObject })
            val cursor = root.str("cursor")?.takeIf { it.isNotBlank() } ?: return result
            check(cursors.add(cursor)) { "Repeated listing cursor" }
            root = request(key, "files/list/continue?cursor=${encodePathSegment(cursor)}")
        }
        error("Put.io folder exceeds the listing limit")
    }

    private fun JsonObject.cloudFile(prefix: String = ""): CloudLibraryFile? {
        val id = id() ?: return null
        val name = str("name") ?: return null
        return CloudLibraryFile(id = id.toString(), name = prefix + name,
            sizeBytes = str("size")?.toLongOrNull(), mimeType = str("content_type"), playable = video())
    }

    override suspend fun listItems(apiKey: String): Result<List<CloudLibraryItem>> = try {
        val items = mutableListOf<CloudLibraryItem>()
        val seen = mutableSetOf<Long>()
        var folders = 0
        suspend fun walk(parent: Long, prefix: String, depth: Int): List<CloudLibraryFile> {
            check(depth <= 24 && ++folders <= 500) { "Put.io library exceeds browsing limit" }
            if (!seen.add(parent)) return emptyList()
            val files = mutableListOf<CloudLibraryFile>()
            for (row in listFolder(apiKey, parent)) {
                val id = row.id() ?: continue
                val name = row.str("name") ?: continue
                if (row.folder()) files.addAll(walk(id, "$prefix$name/", depth + 1))
                else row.cloudFile(prefix)?.let { files.add(it) }
            }
            return files
        }
        for (row in listFolder(apiKey, 0)) {
            val id = row.id() ?: continue
            val name = row.str("name") ?: continue
            val files = if (row.folder()) walk(id, "", 1) else listOfNotNull(row.cloudFile())
            if (files.isEmpty()) continue
            items.add(CloudLibraryItem(provider.id, provider.displayName, id.toString(), CloudLibraryItemType.File, name,
                status = "Ready", sizeBytes = files.mapNotNull { it.sizeBytes }.sum(), files = files.distinctBy { it.id }))
        }
        Result.success(items.distinctBy { it.id })
    } catch (e: CancellationException) { throw e } catch (_: Exception) {
        Result.failure(IllegalStateException("Could not refresh Put.io cloud"))
    }

    override suspend fun resolvePlayback(apiKey: String, item: CloudLibraryItem, file: CloudLibraryFile): CloudLibraryPlaybackResult {
        if (!file.playable || item.providerId != provider.id) return CloudLibraryPlaybackResult.NotPlayable
        val id = file.id?.toLongOrNull()?.takeIf { it > 0 } ?: return CloudLibraryPlaybackResult.NotPlayable
        return try {
            val info = request(apiKey, "files/$id")["file"] as? JsonObject ?: return CloudLibraryPlaybackResult.Failed()
            if (info.id() != id || !info.video()) return CloudLibraryPlaybackResult.NotPlayable
            val account = request(apiKey, "account/info?download_token=1")
            val token = account.str("download_token") ?: (account["info"] as? JsonObject)?.str("download_token")
            if (token.isNullOrBlank() || token == apiKey) return CloudLibraryPlaybackResult.Failed("Restricted download token unavailable")
            CloudLibraryPlaybackResult.Success("$base/files/$id/download?oauth_token=${encodePathSegment(token)}",
                info.str("name") ?: file.name, info.str("size")?.toLongOrNull() ?: file.sizeBytes)
        } catch (e: CancellationException) { throw e } catch (_: Exception) { CloudLibraryPlaybackResult.Failed() }
    }
}
