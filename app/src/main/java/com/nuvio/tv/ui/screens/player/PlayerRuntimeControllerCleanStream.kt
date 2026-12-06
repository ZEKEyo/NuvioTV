package com.nuvio.tv.ui.screens.player

import android.net.Uri
import android.os.SystemClock
import android.text.SpannableStringBuilder
import android.util.Log
import androidx.media3.common.text.Cue
import androidx.media3.extractor.text.CuesWithTiming
import com.nuvio.tv.ui.screens.player.cleanstream.cleanStreamAnalysisFormat
import com.nuvio.tv.ui.screens.player.cleanstream.CleanCue
import com.nuvio.tv.ui.screens.player.cleanstream.CleanStreamAudio
import com.nuvio.tv.ui.screens.player.cleanstream.CleanStreamListener
import com.nuvio.tv.ui.screens.player.cleanstream.CleanStreamMpvReader
import com.nuvio.tv.ui.screens.player.cleanstream.ProfanityMatcher
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Clean Stream profanity filter, wired into the player.
 *
 * With "Clean swears" on (subtitle settings), every subtitle, built-in or from an addon, is
 * censored on screen, and swears are muted:
 *  - Listening on: audio is heard ahead of playback and transcribed on-device, and each swear is
 *    placed on the exact word ([com.nuvio.tv.ui.screens.player.cleanstream.CleanStreamEngine]).
 *    ExoPlayer is silenced sample-accurately in its audio output; libmpv via its mute property.
 *  - Listening off, or a swear that can't be placed: the subtitle line is muted.
 * Subtitles from the Clean Stream addon also carry an invisible U+2060 marker on each swear's span.
 */
internal const val CLEAN_STREAM_MUTE_MARK = '⁠'

private const val CLEAN_STREAM_TICK_MS = 30L
private const val CLEAN_STREAM_LOG_TAG = "CleanStream"
private const val CLEAN_STREAM_PAD_MS = 120L
private const val CLEAN_STREAM_SEEK_US = 2_500_000L
private val cleanStreamMatcher: ProfanityMatcher = ProfanityMatcher.standard()

/** Read by the subtitle renderers, which run outside the controller. */
internal object CleanStreamDisplay {
    @Volatile var censor: Boolean = false

    fun censorText(text: String): String = if (censor) cleanStreamMatcher.censor(text) else text

    fun censorCues(cues: List<Cue>): List<Cue> {
        if (!censor || cues.isEmpty()) return cues
        var changed = false
        val out = cues.map { cue ->
            val text = cue.text ?: return@map cue
            val hits = cleanStreamMatcher.find(text)
            if (hits.isEmpty()) return@map cue
            changed = true
            val censored = SpannableStringBuilder(text)
            for (hit in hits) {
                for (i in hit[0] until hit[1]) if (!censored[i].isWhitespace()) censored.replace(i, i + 1, "*")
            }
            cue.buildUpon().setText(censored).build()
        }
        return if (changed) out else cues
    }
}

internal fun PlayerRuntimeController.startCleanStream() {
    cleanStreamJob?.cancel()
    cleanStreamJob = scope.launch {
        launch { subtitleCueTracker.state.collect { onCleanStreamVisibleText(it) } }
        while (isActive) {
            runCatching { cleanStreamTick() }
                .onFailure { Log.w(PlayerRuntimeController.TAG, "Clean Stream: ${it.message}") }
            delay(CLEAN_STREAM_TICK_MS)
        }
    }
}

private fun PlayerRuntimeController.cleanStreamTick() {
    val style = currentPlayerSettingsForReport.subtitleStyle
    if (!style.cleanSwears) {
        if (CleanStreamDisplay.censor || cleanStreamListener != null || cleanStreamCueKey != null) stopCleanStream()
        return
    }
    CleanStreamDisplay.censor = true
    cleanStreamEngine.setLogger { Log.i(CLEAN_STREAM_LOG_TAG, it) }
    cleanStreamEngine.setOptions(cleanStreamMatcher, style.cleanSwearsListen, style.cleanSwearsListenAll, CLEAN_STREAM_PAD_MS)
    CleanStreamAudio.schedule = cleanStreamEngine.schedule

    if (cleanStreamStreamUrl != currentStreamUrl) {
        // Another film or episode: start over.
        stopCleanStreamListening()
        cleanStreamEngine.reset()
        cleanStreamCueKey = null
        cleanStreamStreamUrl = currentStreamUrl
    }

    val posMs = currentPlaybackPositionMs() ?: return
    val posUs = posMs * 1_000L
    if (abs(posUs - cleanStreamLastPosUs) > CLEAN_STREAM_SEEK_US) cleanStreamEngine.onSeek(posUs)
    cleanStreamLastPosUs = posUs

    if (style.cleanSwearsListen) ensureCleanStreamListening() else stopCleanStreamListening()
    cleanStreamListener?.let { listener ->
        listener.playheadUs = posUs
        // Back off while the player is buffering or has less than 8 s buffered.
        listener.playerStarved = _exoPlayer?.let { exo ->
            exo.playbackState == androidx.media3.common.Player.STATE_BUFFERING ||
                exo.bufferedPosition - exo.currentPosition < 8_000L
        } ?: false
    }
    refreshCleanStreamCues()
    cleanStreamEngine.tick(posUs)
    applyCleanStreamMute(posUs)
    logCleanStreamSummary(posUs)
}

/** Every 10 s: how far ahead speech is transcribed and what was decided (adb logcat -s CleanStream). */
private fun PlayerRuntimeController.logCleanStreamSummary(posUs: Long) {
    val now = SystemClock.elapsedRealtime()
    if (now - cleanStreamSummaryAtMs < 10_000L) return
    cleanStreamSummaryAtMs = now
    val ahead = cleanStreamEngine.transcribedAheadUs(posUs)
    val aheadText = if (ahead == Long.MIN_VALUE) "-" else "${ahead / 100_000L / 10.0}s"
    val listener = cleanStreamListener
    Log.i(
        CLEAN_STREAM_LOG_TAG,
        "summary at ${posUs / 1_000_000L}s: ${listener?.status ?: "not listening"}, transcribed ahead=$aheadText, " +
            "queued=${listener?.pendingSegments ?: 0}, segments=${listener?.segmentsHeard ?: 0}, " +
            "cues=${if (cleanStreamEngine.cuesKnown()) "known ahead" else "built-in/unknown"}, ${cleanStreamEngine.stats()}"
    )
}

private fun PlayerRuntimeController.ensureCleanStreamListening() {
    val listener = cleanStreamListener ?: CleanStreamListener(context, cleanStreamEngine).also {
        cleanStreamListener = it
        CleanStreamAudio.listener = it
    }
    val now = SystemClock.elapsedRealtime()
    if (now - cleanStreamTrackCheckAtMs > 1_000L) {
        cleanStreamTrackCheckAtMs = now
        _exoPlayer?.let {
            val analysis = it.currentTracks.cleanStreamAnalysisFormat()
            if (analysis?.id != listener.selectedAudioFormat?.id) {
                Log.i(CLEAN_STREAM_LOG_TAG, "listening to audio track ${analysis?.id} ${analysis?.sampleMimeType} " +
                    "${analysis?.channelCount}ch ${analysis?.language ?: ""} ${analysis?.label ?: ""}")
            }
            listener.selectedAudioFormat = analysis
        }
    }
    val mpv = isUsingMpvEngine()
    if (mpv && cleanStreamMpvReader == null && currentStreamUrl.isNotBlank()) {
        cleanStreamMpvReader = CleanStreamMpvReader(
            uri = Uri.parse(currentStreamUrl),
            dataSourceFactory = PlayerPlaybackNetworking.createDataSourceFactory(context, currentHeaders),
            sink = listener,
            playheadMs = { cleanStreamLastPosUs / 1_000L },
        ).also { it.start() }
    } else if (!mpv && cleanStreamMpvReader != null) {
        cleanStreamMpvReader?.stop()
        cleanStreamMpvReader = null
    }
}

private fun PlayerRuntimeController.stopCleanStreamListening() {
    cleanStreamMpvReader?.stop()
    cleanStreamMpvReader = null
    cleanStreamListener?.let {
        if (CleanStreamAudio.listener === it) CleanStreamAudio.listener = null
        it.release()
    }
    cleanStreamListener = null
}

/** Addon subtitles are known ahead: load all their lines so swears are decided before they play. */
private fun PlayerRuntimeController.refreshCleanStreamCues() {
    val subtitle = _uiState.value.selectedAddonSubtitle
    val offsetUs = subtitleDelayUs.get() - audioDelayUs.get()
    // ExoPlayer's sidecar lines are what is actually shown (AutoSync may have retimed them): prefer
    // them, and reload whenever they are replaced. libmpv loads the file itself, so fetch it.
    val sidecar = sidecarTimedCues.takeIf { activeSidecarSubtitleKey != null && it.isNotEmpty() && !isUsingMpvEngine() }
    val key = subtitle?.let { "${it.url}|$offsetUs|${sidecar?.let(System::identityHashCode) ?: 0}" }
    if (key == cleanStreamCueKey) return
    cleanStreamCueKey = key
    cleanStreamCueJob?.cancel()
    if (subtitle == null) {
        cleanStreamEngine.setCues(null)
        return
    }
    if (sidecar != null) {
        cleanStreamEngine.setCues(sidecar.toCleanCues().map { it.shifted(offsetUs) })
        return
    }
    cleanStreamEngine.setCues(null) // until loaded, behave as for built-in subtitles
    cleanStreamCueJob = scope.launch {
        val fetched = withContext(Dispatchers.IO) {
            runCatching { CleanCue.parse(fetchSubtitleText(subtitle.url, subtitle.headers.orEmpty())) }
                .onFailure { Log.w(PlayerRuntimeController.TAG, "Clean Stream: subtitle download failed: ${it.message}") }
                .getOrNull()
        }
        if (cleanStreamCueKey == key && !fetched.isNullOrEmpty()) cleanStreamEngine.setCues(fetched.map { it.shifted(offsetUs) })
    }
}

// The addon splits each swear line into pieces (before / the swear / after). Join them back into
// one line, as when the file is parsed directly, so one line isn't treated as three lines.
private fun List<CuesWithTiming>.toCleanCues(): List<CleanCue> =
    CleanCue.joinMarkerSplits(
        mapNotNull { timed ->
            val text = timed.cues.mapNotNull { it.text?.toString() }.joinToString("\n")
            if (text.isBlank() || timed.startTimeUs == androidx.media3.common.C.TIME_UNSET) null
            else CleanCue(timed.startTimeUs, timed.endTimeUs, text)
        }.sortedBy { it.startUs }
    )

private fun CleanCue.shifted(offsetUs: Long): CleanCue =
    if (offsetUs == 0L) this
    else CleanCue(startUs + offsetUs, endUs + offsetUs, text, markerSpans.map { longArrayOf(it[0] + offsetUs, it[1] + offsetUs) })

private fun fetchSubtitleText(url: String, headers: Map<String, String>): String {
    val connection = URL(url).openConnection()
    connection.connectTimeout = 10_000
    connection.readTimeout = 15_000
    headers.forEach { (k, v) -> connection.setRequestProperty(k, v) }
    try {
        val bytes = connection.getInputStream().use { it.readBytes() }
        return try {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes)).toString()
        } catch (_: CharacterCodingException) {
            String(bytes, charset("windows-1252"))
        }
    } finally {
        (connection as? HttpURLConnection)?.disconnect()
    }
}

/** A line appeared on screen (any engine, any subtitle). */
private fun PlayerRuntimeController.onCleanStreamVisibleText(state: SubtitleCueState) {
    if (!currentPlayerSettingsForReport.subtitleStyle.cleanSwears) return
    val text = if (state.visible) state.text else ""
    if (text == cleanStreamLastText) return
    cleanStreamLastText = text
    val posUs = (currentPlaybackPositionMs() ?: 0L) * 1_000L
    cleanStreamLineMuted = text.isNotEmpty() && cleanStreamEngine.onVisibleLine(text, posUs)
    applyCleanStreamMute(posUs)
}

private fun PlayerRuntimeController.applyCleanStreamMute(posUs: Long) {
    val scheduled = cleanStreamEngine.schedule.isMuted(posUs)
    if (isUsingMpvEngine()) {
        val want = scheduled || cleanStreamLineMuted
        if (want != cleanStreamMpvMuted) {
            cleanStreamMpvMuted = want
            mpvView?.setProfanityMute(want)
        }
        return
    }
    // ExoPlayer: scheduled words are silenced in the audio output itself; the volume is only used
    // for whole-line fallbacks, and for passthrough audio, which can't be edited.
    val want = cleanStreamLineMuted || (scheduled && !CleanStreamAudio.outputIsPcm)
    if (want != cleanStreamExoMuted) {
        cleanStreamExoMuted = want
        _exoPlayer?.volume = if (want) 0f else 1f
    }
}

/** A player is being torn down or rebuilt: never carry a mute into the next one. */
internal fun PlayerRuntimeController.onCleanStreamPlayerReleased() {
    if (cleanStreamExoMuted) runCatching { _exoPlayer?.volume = 1f }
    if (cleanStreamMpvMuted) runCatching { mpvView?.setProfanityMute(false) }
    cleanStreamExoMuted = false
    cleanStreamMpvMuted = false
    cleanStreamLineMuted = false
    cleanStreamLastText = null
}

internal fun PlayerRuntimeController.stopCleanStream() {
    CleanStreamDisplay.censor = false
    stopCleanStreamListening()
    if (CleanStreamAudio.schedule === cleanStreamEngine.schedule) CleanStreamAudio.schedule = null
    cleanStreamCueJob?.cancel()
    cleanStreamCueJob = null
    cleanStreamCueKey = null
    cleanStreamEngine.reset()
    onCleanStreamPlayerReleased()
}

/** Diagnostics line for logs / the stats overlay. */
internal fun PlayerRuntimeController.cleanStreamStatus(): String =
    "CleanStream ${cleanStreamListener?.status ?: "not listening"} ${cleanStreamEngine.stats()}"

/** A cue that carries only the marker (the addon's "mute only" track): keep it off the screen. */
internal fun Cue.isCleanStreamMarkerOnly(): Boolean {
    val t = text ?: return false
    return t.isNotEmpty() && t.all { it == CLEAN_STREAM_MUTE_MARK || it.isWhitespace() }
}

internal fun List<Cue>.withoutCleanStreamMarkerOnly(): List<Cue> =
    if (none { it.isCleanStreamMarkerOnly() }) this else filterNot { it.isCleanStreamMarkerOnly() }
