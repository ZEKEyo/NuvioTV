package com.nuvio.tv.ui.screens.player.dubtitle

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Nuvio Sift dubtitles: how well each English subtitle (by url) matches the words heard in the
 * playing audio. Filled by the audio sync controller, read by the subtitle list.
 */
internal object DubtitleStatus {
    /** At or above this, a subtitle is labelled a dubtitle (it follows the dub's wording). */
    const val DUBTITLE_PERCENT = 60

    /** At or above this, with enough words heard, the player may switch to it on its own. */
    const val AUTO_SWITCH_PERCENT = 85

    /** Words heard before a score is trusted enough to stop sampling or switch. */
    const val CONFIDENT_WORDS = 45

    @Volatile var enabled: Boolean = true
    @Volatile var autoSwitch: Boolean = true

    private val state = MutableStateFlow<Map<String, DubtitleScorer.Score>>(emptyMap())
    val scores: StateFlow<Map<String, DubtitleScorer.Score>> = state.asStateFlow()

    fun publish(scores: Map<String, DubtitleScorer.Score>) {
        state.value = scores
    }

    fun clear() {
        state.value = emptyMap()
    }

    /** The url of the best-matching subtitle, if it counts as a dubtitle. */
    fun bestDubtitleUrl(scores: Map<String, DubtitleScorer.Score>): String? =
        scores.entries.filter { it.value.percent >= DUBTITLE_PERCENT }.maxByOrNull { it.value.percent }?.key
}
