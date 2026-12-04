package com.nuvio.app.features.debrid

import com.nuvio.app.features.addons.httpRequestRaw
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

internal object OffcloudAccountClient {
    suspend fun validateApiKey(apiKey: String): Boolean {
        val key = apiKey.trim()
        if (key.isBlank() || key.any { it.isWhitespace() }) return false
        return try {
            val response = httpRequestRaw(
                method = "GET",
                url = "https://offcloud.com/api/check?key=${encodePathSegment(key)}",
                headers = mapOf("Accept" to "application/json"),
                body = "",
            )
            if (response.status !in 200..299) return false
            val root = DebridApiJson.json.parseToJsonElement(response.body) as? JsonObject
                ?: return false
            (root["loggedIn"] as? JsonPrimitive)?.intOrNull == 1 && "error" !in root
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }
}
