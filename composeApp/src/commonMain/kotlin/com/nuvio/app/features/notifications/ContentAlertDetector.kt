package com.nuvio.app.features.notifications

/** Source-specific alerts: a catalog addition is not evidence of a theatrical or episode release. */
enum class ContentAlertOrigin { IPTV, ADDON }
enum class ContentAlertKind { MOVIE_ADDED, SHOW_ADDED, MOVIE_RELEASED, EPISODE_RELEASED }
enum class ContentAlertMedia { MOVIE, SHOW, EPISODE }

data class ContentAlertPreference(val origin: ContentAlertOrigin, val kind: ContentAlertKind)

data class ContentAlertSettings(val enabled: Set<ContentAlertPreference> = emptySet()) {
    fun isEnabled(origin: ContentAlertOrigin, kind: ContentAlertKind): Boolean =
        ContentAlertPreference(origin, kind) in enabled

    fun withEnabled(origin: ContentAlertOrigin, kind: ContentAlertKind, on: Boolean): ContentAlertSettings {
        val preference = ContentAlertPreference(origin, kind)
        return copy(enabled = if (on) enabled + preference else enabled - preference)
    }

    companion object {
        val choices = ContentAlertOrigin.entries.flatMap { origin ->
            ContentAlertKind.entries.map { kind -> ContentAlertPreference(origin, kind) }
        }
    }
}

/** The caller must supply stable non-secret IDs, and provider-confirmed release dates if available. */
data class ContentAlertItem(
    val id: String,
    val media: ContentAlertMedia,
    val title: String,
    val releaseEpochDay: Long? = null,
    val deepLink: String? = null,
)

data class ContentAlertSource(val origin: ContentAlertOrigin, val sourceId: String, val catalogId: String)

/** Separate state per source/catalog and profile; never include a provider's URL or credentials. */
data class ContentAlertState(
    val source: ContentAlertSource,
    val lastSuccessfulEpochDay: Long,
    val knownKeys: Set<Pair<ContentAlertMedia, String>>,
    val handledReleases: Set<Pair<ContentAlertMedia, String>> = emptySet(),
)

data class ContentAlertEvent(
    val source: ContentAlertSource,
    val kind: ContentAlertKind,
    val item: ContentAlertItem,
)

data class ContentAlertScan(val state: ContentAlertState?, val events: List<ContentAlertEvent>)

/**
 * Diff a complete, successful snapshot. Do not pass a single page, partial import, or failed refresh
 * as complete. Initial imports establish a silent baseline. Missing release dates never become
 * release notifications, and reappearing IDs do not produce duplicate addition alerts.
 * Persist the returned state per profile even with switches off, so enabling one doesn't replay history.
 */
object ContentAlertDetector {
    fun scan(
        source: ContentAlertSource,
        previous: ContentAlertState?,
        items: List<ContentAlertItem>,
        todayEpochDay: Long,
        complete: Boolean,
        settings: ContentAlertSettings,
    ): ContentAlertScan {
        require(previous == null || previous.source == source) { "Mismatched alert source" }
        if (!complete || (previous != null && todayEpochDay < previous.lastSuccessfulEpochDay)) {
            return ContentAlertScan(previous, emptyList())
        }
        val unique = items.filter { it.id.isNotBlank() && it.title.isNotBlank() }
            .distinctBy { it.media to it.id }
        val known = previous?.knownKeys.orEmpty().toMutableSet()
        val handled = previous?.handledReleases.orEmpty().toMutableSet()
        val events = mutableListOf<ContentAlertEvent>()
        for (item in unique) {
            val key = item.media to item.id
            val isNew = known.add(key)
            val addedKind = when (item.media) {
                ContentAlertMedia.MOVIE -> ContentAlertKind.MOVIE_ADDED
                ContentAlertMedia.SHOW -> ContentAlertKind.SHOW_ADDED
                ContentAlertMedia.EPISODE -> null
            }
            if (previous != null && isNew && addedKind != null && settings.isEnabled(source.origin, addedKind)) {
                events += ContentAlertEvent(source, addedKind, item)
            }
            val releaseKind = when (item.media) {
                ContentAlertMedia.MOVIE -> ContentAlertKind.MOVIE_RELEASED
                ContentAlertMedia.EPISODE -> ContentAlertKind.EPISODE_RELEASED
                ContentAlertMedia.SHOW -> null
            }
            val released = item.releaseEpochDay
            if (releaseKind != null && released != null && released <= todayEpochDay && handled.add(key)) {
                if (previous != null && released >= previous.lastSuccessfulEpochDay &&
                    settings.isEnabled(source.origin, releaseKind)) {
                    events += ContentAlertEvent(source, releaseKind, item)
                }
            }
        }
        return ContentAlertScan(ContentAlertState(source, todayEpochDay, known, handled), events)
    }
}
