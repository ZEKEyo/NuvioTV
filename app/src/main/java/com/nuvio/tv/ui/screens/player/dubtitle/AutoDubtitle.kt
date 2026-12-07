package com.nuvio.tv.ui.screens.player.dubtitle

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.nuvio.tv.domain.model.Subtitle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Nuvio Sift: subtitles written from what the speech model hears, for dubs no subtitle file
 * matches. Sift transcribes everything a little ahead of playback ("Listen to everything" is
 * switched on for it), the heard words are grouped into lines here, and the player shows the line
 * being spoken. Swears are censored like any other subtitle.
 */
internal object AutoDubtitle {
    const val URL = "sift-auto://dubtitle"

    val SUBTITLE = Subtitle(
        id = "sift-autodub",
        url = URL,
        lang = "eng",
        addonName = "Sift",
        addonLogo = null,
        label = "Auto-generated dubtitle (Nuvio Sift)",
    )

    @Volatile var active: Boolean = false
        set(value) {
            field = value
            if (!value) lineState.value = null
        }

    private val lineState = MutableStateFlow<String?>(null)
    val line: StateFlow<String?> = lineState.asStateFlow()

    private const val GAP_US = 700_000L
    private const val MAX_LINE_US = 4_500_000L
    private const val MAX_CHARS = 42
    private const val LEAD_US = 150_000L
    private const val LINGER_US = 900_000L

    /** Words as (start µs, end µs, text), in order. Publishes the line being spoken at [playheadUs]. */
    fun update(words: List<Triple<Long, Long, String>>, playheadUs: Long, censor: (String) -> String) {
        if (!active) return
        var shown: String? = null
        var start = 0L
        var end = 0L
        val current = StringBuilder()
        fun close() {
            if (current.isNotEmpty() && playheadUs >= start - LEAD_US && playheadUs <= end + LINGER_US) {
                shown = current.toString()
            }
            current.setLength(0)
        }
        for ((wordStart, wordEnd, text) in words.sortedBy { it.first }) {
            val word = text.lowercase().let { if (it == "i" || it.startsWith("i'")) "I" + it.drop(1) else it }
            val breaks = current.isEmpty() || wordStart - end > GAP_US || wordEnd - start > MAX_LINE_US ||
                current.length + 1 + word.length > MAX_CHARS
            if (breaks) {
                close()
                start = wordStart
            } else {
                current.append(' ')
            }
            current.append(word)
            end = wordEnd
        }
        close()
        lineState.value = shown?.replaceFirstChar { it.uppercase() }?.let(censor)
    }
}

/** The auto-generated dubtitle line, drawn like a plain subtitle. */
@Composable
internal fun AutoDubtitleCaption(modifier: Modifier = Modifier) {
    val text by AutoDubtitle.line.collectAsState()
    val line = text ?: return
    Text(
        text = line,
        textAlign = TextAlign.Center,
        modifier = modifier.padding(horizontal = 48.dp),
        style = TextStyle(
            color = Color.White,
            fontSize = 28.sp,
            fontWeight = FontWeight.Medium,
            shadow = Shadow(color = Color.Black, offset = Offset(2f, 2f), blurRadius = 6f),
        ),
    )
}
