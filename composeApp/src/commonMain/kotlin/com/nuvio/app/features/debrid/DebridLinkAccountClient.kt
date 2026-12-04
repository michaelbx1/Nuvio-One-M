package com.nuvio.app.features.debrid

import com.nuvio.app.features.addons.httpRequestRaw
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

internal object DebridLinkAccountClient {
    suspend fun validateApiKey(apiKey: String): Boolean {
        val key = apiKey.trim()
        if (key.isBlank() || key.any { it.isWhitespace() }) return false
        return try {
            val response = httpRequestRaw(
                method = "GET",
                url = "https://debrid-link.com/api/v2/account/infos",
                headers = mapOf("Authorization" to "Bearer $key", "Accept" to "application/json"),
                body = "",
            )
            val root = DebridApiJson.json.parseToJsonElement(response.body) as? JsonObject
                ?: return false
            response.status in 200..299 &&
                (root["success"] as? JsonPrimitive)?.booleanOrNull == true &&
                root["value"] is JsonObject
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }
}
