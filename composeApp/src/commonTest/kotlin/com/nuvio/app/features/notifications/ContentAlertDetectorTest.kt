package com.nuvio.app.features.notifications

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ContentAlertDetectorTest {
    private val iptv = ContentAlertSource(ContentAlertOrigin.IPTV, "provider-1", "movies")
    private val addon = ContentAlertSource(ContentAlertOrigin.ADDON, "addon-1", "movies")
    private val all = ContentAlertSettings(ContentAlertSettings.choices.toSet())
    private val movie = ContentAlertItem("1", ContentAlertMedia.MOVIE, "Movie", 10)
    private val show = ContentAlertItem("2", ContentAlertMedia.SHOW, "Show")
    private val episode = ContentAlertItem("3", ContentAlertMedia.EPISODE, "Episode", 12)

    @Test fun eightIndependentSwitches() {
        assertEquals(8, ContentAlertSettings.choices.size)
        val enabled = ContentAlertSettings().withEnabled(ContentAlertOrigin.IPTV, ContentAlertKind.MOVIE_ADDED, true)
        assertEquals(1, enabled.enabled.size)
        assertTrue(!enabled.isEnabled(ContentAlertOrigin.ADDON, ContentAlertKind.MOVIE_ADDED))
    }

    @Test fun initialImportIsSilentAndIncompleteImportDoesNotChangeState() {
        val first = ContentAlertDetector.scan(iptv, null, listOf(movie), 10, true, all)
        assertTrue(first.events.isEmpty())
        val partial = ContentAlertDetector.scan(iptv, first.state, listOf(show), 11, false, all)
        assertEquals(first.state, partial.state)
        assertTrue(partial.events.isEmpty())
    }

    @Test fun additionsAreSeparateFromReleases() {
        val first = ContentAlertDetector.scan(iptv, null, emptyList(), 11, true, all)
        val next = ContentAlertDetector.scan(iptv, first.state, listOf(movie, show, episode), 12, true, all)
        assertEquals(setOf(ContentAlertKind.MOVIE_ADDED, ContentAlertKind.SHOW_ADDED,
            ContentAlertKind.EPISODE_RELEASED), next.events.map { it.kind }.toSet())
        assertEquals(3, next.events.size)
    }

    @Test fun futureReleaseFiresOnceEvenAfterReappearance() {
        val future = movie.copy(releaseEpochDay = 12)
        val first = ContentAlertDetector.scan(addon, null, listOf(future), 10, true, all)
        val release = ContentAlertDetector.scan(addon, first.state, listOf(future), 12, true, all)
        assertEquals(listOf(ContentAlertKind.MOVIE_RELEASED), release.events.map { it.kind })
        val absent = ContentAlertDetector.scan(addon, release.state, emptyList(), 13, true, all)
        val again = ContentAlertDetector.scan(addon, absent.state, listOf(future), 14, true, all)
        assertTrue(again.events.isEmpty())
    }

    @Test fun enablingSwitchDoesNotReplayHistory() {
        val first = ContentAlertDetector.scan(addon, null, emptyList(), 10, true, all)
        val disabled = ContentAlertDetector.scan(addon, first.state, listOf(movie), 11, true, ContentAlertSettings())
        val enabled = ContentAlertDetector.scan(addon, disabled.state, listOf(movie), 11, true, all)
        assertTrue(enabled.events.isEmpty())
    }
}
