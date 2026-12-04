package com.nuvio.app.features.debrid

import com.nuvio.app.features.addons.httpRequestRaw
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** Validates a user-supplied OAuth token against the official account endpoint. */
internal object PutIoAccountClient {
    suspend fun validateApiKey(apiKey: String): Boolean {
        val token = apiKey.trim()
        if (token.isBlank() || token.any { it.isWhitespace() }) return false
        return try {
            val response = httpRequestRaw(
                method = "GET",
                url = "https://api.put.io/v2/account/info",
                headers = mapOf("Authorization" to "Bearer $token", "Accept" to "application/json"),
                body = "",
            )
            if (response.status !in 200..299) return false
            val root = DebridApiJson.json.parseToJsonElement(response.body) as? JsonObject
                ?: return false
            (root["status"] as? JsonPrimitive)?.contentOrNull == "OK" && root["info"] is JsonObject
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }
}
