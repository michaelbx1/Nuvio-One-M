package com.nuvio.app.features.debrid

import com.nuvio.app.features.addons.httpRequestRaw
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Read-only account validation; credentials are supplied by the caller, never logged. */
internal object AllDebridAccountClient {
    suspend fun validateApiKey(apiKey: String): Boolean {
        val key = apiKey.trim()
        if (key.isBlank() || key.any { it.isWhitespace() }) return false
        return try {
            val response = httpRequestRaw(
                method = "GET",
                url = "https://api.alldebrid.com/v4/user",
                headers = mapOf("Authorization" to "Bearer $key", "Accept" to "application/json"),
                body = "",
            )
            response.status in 200..299 && isSuccessfulAccountResponse(response.body)
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            false
        }
    }

    internal fun isSuccessfulAccountResponse(body: String): Boolean {
        val root = runCatching { DebridApiJson.json.parseToJsonElement(body) as? JsonObject }.getOrNull()
            ?: return false
        val data = root["data"] as? JsonObject ?: return false
        return (root["status"] as? JsonPrimitive)?.content == "success" && data["user"] is JsonObject
    }
}
