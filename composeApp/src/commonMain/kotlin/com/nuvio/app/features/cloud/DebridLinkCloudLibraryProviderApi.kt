package com.nuvio.app.features.cloud

import com.nuvio.app.features.addons.httpRequestRaw
import com.nuvio.app.features.debrid.DebridApiJson
import com.nuvio.app.features.debrid.DebridProviders
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.*

/** Read-only access to existing seedbox files. Never creates or deletes transfers. */
internal class DebridLinkCloudLibraryProviderApi : CloudLibraryProviderApi {
    override val provider = DebridProviders.DebridLink

    private fun JsonObject.str(key: String): String? =
        (get(key) as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.rows(key: String): List<JsonObject> =
        (get(key) as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }

    private suspend fun listRows(key: String): List<JsonObject> {
        val rows = mutableListOf<JsonObject>()
        val seen = mutableSetOf<String>()
        for (offset in 0 until 10000 step 100) {
            val response = httpRequestRaw(
                method = "GET",
                url = "https://debrid-link.com/api/v2/seedbox/list?offset=$offset&limit=100",
                headers = mapOf("Authorization" to "Bearer $key", "Accept" to "application/json"),
                body = "",
            )
            check(response.status in 200..299) { "Debrid-Link request failed (${response.status})" }
            val root = DebridApiJson.json.parseToJsonElement(response.body) as? JsonObject
                ?: error("Invalid Debrid-Link response")
            check((root["success"] as? JsonPrimitive)?.booleanOrNull == true) { "Debrid-Link rejected the request" }
            val page = (root["value"] as? JsonArray)?.mapNotNull { it as? JsonObject }
                ?: error("Invalid Debrid-Link listing")
            var added = 0
            for (row in page) {
                val id = row.str("id") ?: continue
                if (seen.add(id)) { rows.add(row); added++ }
            }
            if (page.size < 100 || added == 0) break
        }
        return rows
    }

    private fun video(name: String): Boolean = name.substringAfterLast('.', "").lowercase() in
        setOf("mkv", "mp4", "avi", "mov", "m4v", "webm", "ts", "m2ts", "mpg", "mpeg")
    private fun JsonObject.safeUrl(): String? = str("downloadUrl")?.takeIf { it.startsWith("https://") }
    private fun JsonObject.fileKey(): String? = str("id") ?: str("name")

    override suspend fun listItems(apiKey: String): Result<List<CloudLibraryItem>> = try {
        Result.success(listRows(apiKey).mapNotNull { row ->
            val id = row.str("id") ?: return@mapNotNull null
            val name = row.str("name") ?: return@mapNotNull null
            val files = row.rows("files").mapNotNull { file ->
                val filename = file.str("name") ?: return@mapNotNull null
                CloudLibraryFile(id = file.fileKey(), name = filename,
                    sizeBytes = file.str("size")?.toLongOrNull(),
                    playable = video(filename) && file.safeUrl() != null &&
                        file.str("downloadPercent")?.toDoubleOrNull()?.let { it >= 100 } != false)
            }
            CloudLibraryItem(providerId = provider.id, providerName = provider.displayName,
                id = id, type = CloudLibraryItemType.Torrent, name = name,
                sizeBytes = row.str("size")?.toLongOrNull(),
                progressFraction = row.str("downloadPercent")?.toFloatOrNull()?.coerceIn(0f, 100f)?.div(100f),
                files = files)
        })
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        Result.failure(IllegalStateException("Could not refresh Debrid-Link cloud"))
    }

    override suspend fun resolvePlayback(apiKey: String, item: CloudLibraryItem, file: CloudLibraryFile): CloudLibraryPlaybackResult {
        if (!file.playable || item.providerId != provider.id) return CloudLibraryPlaybackResult.NotPlayable
        return try {
            val row = listRows(apiKey).singleOrNull { it.str("id") == item.id }
                ?: return CloudLibraryPlaybackResult.NotPlayable
            val entry = row.rows("files").singleOrNull { it.fileKey() == file.id && it.str("name") == file.name }
                ?: return CloudLibraryPlaybackResult.NotPlayable
            if (!video(file.name) || entry.str("downloadPercent")?.toDoubleOrNull()?.let { it < 100 } == true)
                return CloudLibraryPlaybackResult.NotPlayable
            val url = entry.safeUrl() ?: return CloudLibraryPlaybackResult.NotPlayable
            CloudLibraryPlaybackResult.Success(url, file.name, entry.str("size")?.toLongOrNull() ?: file.sizeBytes)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            CloudLibraryPlaybackResult.Failed()
        }
    }
}
