package com.nuvio.app.features.anilist

import kotlinx.coroutines.CancellationException

/** Public community score, distinct from the authenticated user's personal rating. */
internal object AniListCommunityRating {
    suspend fun lookup(contentId: String): Int? {
        val parts = parseAniListAnimeVideoId(contentId) ?: return null
        if (parts.id !in 1L..Int.MAX_VALUE.toLong()) return null
        return try {
            val media = when (parts.prefix) {
                "anilist" -> AniListTracker.api.mediaById(null, parts.id)?.first
                "mal" -> AniListTracker.api.mediaByMalId(null, parts.id)?.first
                else -> null
            }
            media?.averageScore?.takeIf { it in 0..100 }
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            null
        }
    }
}
