package com.nuvio.app.features.debrid

import com.nuvio.app.features.addons.httpRequestRaw
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.*

internal object EasyDebridAccountClient {
    /** Resolve a user-authorized source only when the requested video is unambiguous. */
    suspend fun resolveSource(apiKey: String, source: String): DirectDebridResolveResult {
        if (apiKey.isBlank() || apiKey.any { it.isWhitespace() } || source.isBlank())
            return DirectDebridResolveResult.Error
        return try {
            val response = httpRequestRaw(
                method = "POST",
                url = "https://easydebrid.com/api/v1/link/generate",
                headers = mapOf("Authorization" to "Bearer $apiKey", "Accept" to "application/json",
                    "Content-Type" to "application/json"),
                body = buildJsonObject { put("url", source) }.toString(),
            )
            if (response.status !in 200..299) return DirectDebridResolveResult.Error
            val root = DebridApiJson.json.parseToJsonElement(response.body) as? JsonObject
                ?: return DirectDebridResolveResult.Error
            val videos = (root["files"] as? JsonArray).orEmpty().mapNotNull { raw ->
                val file = raw as? JsonObject ?: return@mapNotNull null
                val name = (file["filename"] as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
                if (name.substringAfterLast('.', "").lowercase() !in setOf("mp4","mkv","webm","mov","avi","m4v","ts","m2ts"))
                    return@mapNotNull null
                val url = (file["url"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.startsWith("https://") }
                    ?: return@mapNotNull null
                DirectDebridResolveResult.Success(url, name, (file["size"] as? JsonPrimitive)?.longOrNull)
            }
            videos.singleOrNull() ?: DirectDebridResolveResult.Stale
        } catch (e: CancellationException) { throw e } catch (_: Exception) { DirectDebridResolveResult.Error }
    }

    suspend fun validateApiKey(apiKey: String): Boolean {
        val key = apiKey.trim()
        if (key.isBlank() || key.any { it.isWhitespace() }) return false
        return try {
            val response = httpRequestRaw(
                method = "GET",
                url = "https://easydebrid.com/api/v1/user/details",
                headers = mapOf("Authorization" to "Bearer $key", "Accept" to "application/json"),
                body = "",
            )
            if (response.status !in 200..299) return false
            val root = DebridApiJson.json.parseToJsonElement(response.body) as? JsonObject
                ?: return false
            root.isNotEmpty() && "error" !in root && "errors" !in root
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }
}
