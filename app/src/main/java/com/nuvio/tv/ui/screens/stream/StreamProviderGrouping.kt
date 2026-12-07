package com.nuvio.tv.ui.screens.stream

import com.nuvio.tv.domain.model.Stream

/**
 * Nuvio Sift: for anime, sources that look like an English dub ("Dual Audio", "Dub", multi-audio)
 * come first within each addon, those also mentioning English subtitles first of all.
 * Set by the stream screen from the setting "Prefer English dub sources for anime".
 */
@Volatile internal var siftPreferDubStreams: Boolean = false

private val DUB_HINT = Regex(
    "dual[ ._-]?audio|multi[ ._-]?audio|\\b(eng(lish)?[ ._-]?)?dub(bed|s)?\\b|\\beng\\s*\\+\\s*(jpn|jap)|\\ben\\s*\\+\\s*ja\\b",
    RegexOption.IGNORE_CASE
)
private val ENGLISH_SUB_HINT = Regex(
    "(eng(lish)?[ ._-]?subs?|multi[ ._-]?subs?|\\bsubs?[ ._-]?eng)",
    RegexOption.IGNORE_CASE
)

internal fun siftDubScore(stream: Stream): Int {
    val text = listOfNotNull(stream.name, stream.title, stream.description, stream.behaviorHints?.filename)
        .joinToString(" ")
    if (!DUB_HINT.containsMatchIn(text)) return 0
    return if (ENGLISH_SUB_HINT.containsMatchIn(text)) 2 else 1
}

internal fun groupStreamsByProvider(streams: List<Stream>): List<Stream> =
    (if (siftPreferDubStreams) streams.sortedByDescending(::siftDubScore) else streams)
        .groupBy { it.addonName }.values.flatMap { addonStreams ->
        addonStreams.groupBy { it.pluginSourceName?.takeIf(String::isNotBlank) ?: it.addonName }
            .entries.sortedBy { it.key.lowercase() }
            .flatMap { it.value }
    }

internal fun streamProviderHeader(stream: Stream, previous: Stream? = null): String? =
    stream.pluginSourceName?.takeIf {
        it.isNotBlank() && it != stream.addonName &&
            (previous?.addonName != stream.addonName || previous.pluginSourceName != it)
    }
