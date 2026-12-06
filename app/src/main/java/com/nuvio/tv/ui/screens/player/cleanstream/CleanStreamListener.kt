@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.nuvio.tv.ui.screens.player.cleanstream

import android.content.Context
import android.os.Process
import android.util.Log
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import com.nuvio.tv.R
import com.nuvio.tv.ui.screens.player.audiosync.AudioSampleSink
import com.nuvio.tv.ui.screens.player.audiosync.AudioSyncDecoder
import com.nuvio.tv.ui.screens.player.audiosync.PlaybackPcmListener
import com.nuvio.tv.ui.screens.player.audiosync.SileroVad
import com.nuvio.tv.ui.screens.player.audiosync.SileroVadWeights
import com.nuvio.tv.ui.screens.player.audiosync.SpeechAnalyzer
import com.nuvio.tv.ui.screens.player.audiosync.SpeechTimeline
import com.nuvio.tv.ui.screens.player.audiosync.SpotConnections
import com.nuvio.tv.ui.screens.player.audiosync.asr.AsrModel
import com.nuvio.tv.ui.screens.player.audiosync.asr.SharedRecognizer
import com.nuvio.tv.ui.screens.player.audiosync.asr.SherpaSpeechToText
import com.nuvio.tv.ui.screens.player.audiosync.asr.SpeechSegmenter
import java.util.PriorityQueue
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Clean Stream: hears the film's audio ahead of playback and turns it into words for
 * [CleanStreamEngine].
 *
 * Reuses Nuvio's audio-sync building blocks: compressed audio copied while ExoPlayer demuxes it
 * (as far ahead as the player buffers) or sampled ahead over its own connection (libmpv), decoded
 * on a background thread ([AudioSyncDecoder]), cut into speech segments by Silero VAD
 * ([SpeechSegmenter]) and transcribed on-device by the shared sherpa-onnx recogniser.
 * Segments are transcribed nearest-first; ones playback has already passed are dropped.
 */
internal class CleanStreamListener(
    context: Context,
    private val engine: CleanStreamEngine,
) : AudioSampleSink, PlaybackPcmListener {
    private val appContext = context.applicationContext
    private val lock = Object()
    // Lines with an undecided swear first, then nearest first.
    private val pending = PriorityQueue<Segment>(compareBy<Segment>({ !it.priority }, { it.startUs }))
    private val draining = AtomicBoolean(false)
    private val worker = Executors.newSingleThreadExecutor { runnable ->
        Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
            runnable.run()
        }, "CleanStreamAsr").apply { isDaemon = true }
    }

    private class Segment(val startUs: Long, val samples: FloatArray, val priority: Boolean)

    @Volatile private var decoder: AudioSyncDecoder? = null
    @Volatile private var decoderFailed = false
    @Volatile private var released = false
    @Volatile private var recognizer: SherpaSpeechToText? = null
    @Volatile private var recognizerTried = false
    @Volatile private var lockedTrackId: String? = null

    /** Look-ahead copy can't be decoded (e.g. a vendor-only codec): listen to playback output instead. */
    @Volatile private var useLiveAudio = false

    /**
     * The audio track to listen to (a lighter track of the same language when the film has one,
     * see cleanStreamAnalysisFormat); samples of other tracks are ignored.
     */
    @Volatile var selectedAudioFormat: Format? = null

    @Volatile var playheadUs: Long = 0L

    /** The player is buffering or low on buffer: transcription waits so playback gets the CPU. */
    @Volatile var playerStarved: Boolean = false

    @Volatile var status: String = "starting"
        private set

    @Volatile var segmentsHeard = 0
        private set

    val pendingSegments: Int get() = synchronized(pending) { pending.size }

    private fun ensureDecoder(): AudioSyncDecoder? {
        decoder?.let { return it }
        if (released || decoderFailed) return null
        synchronized(lock) {
            decoder?.let { return it }
            val weights = runCatching {
                appContext.resources.openRawResource(R.raw.silero_vad_v5_16k).use { SileroVadWeights.read(it) }
            }.getOrElse {
                Log.w(TAG, "VAD weights unavailable: ${it.message}")
                decoderFailed = true
                status = "speech detection unavailable"
                return null
            }
            val analyzer = SpeechAnalyzer(SileroVad(weights), SpeechTimeline())
            val liveAnalyzer = SpeechAnalyzer(SileroVad(weights), SpeechTimeline())
            analyzer.chunkListener = SpeechSegmenter(::onSegment)
            liveAnalyzer.chunkListener = SpeechSegmenter(::onSegment)
            // No vendor decoders: never compete with the player for its hardware decoder.
            return AudioSyncDecoder(analyzer, liveAnalyzer, allowVendorDecoders = false) { mime ->
                Log.i(TAG, "look-ahead decode unavailable for $mime; listening to playback output")
                useLiveAudio = true
            }.also { decoder = it }
        }
    }

    // ---- audio in -------------------------------------------------------------------------

    private fun isSelectedTrack(format: Format): Boolean {
        val selected = selectedAudioFormat
        val id = format.id?.substringAfterLast(':')
        if (selected == null) {
            // Unknown selection (libmpv sampling): stay with the first audio track seen.
            val locked = lockedTrackId ?: id.also { lockedTrackId = it }
            return locked == id
        }
        val selectedId = selected.id?.substringAfterLast(':')
        if (id != null && selectedId != null) return id == selectedId
        return format.sampleMimeType == selected.sampleMimeType &&
            format.language == selected.language &&
            format.channelCount == selected.channelCount
    }

    override fun wantsSamples(format: Format): Boolean {
        if (released || useLiveAudio || !isSelectedTrack(format)) return false
        val d = ensureDecoder() ?: return false
        if (!d.accepts(format)) {
            useLiveAudio = true
            return false
        }
        return true
    }

    /** True while samples are being skipped (audio far from any line with a swear). */
    @Volatile private var skipping = false

    override fun onSample(format: Format, timeUs: Long, data: ByteArray, offset: Int, size: Int) {
        if (!engine.wantsAudioAt(timeUs)) {
            skipping = true
            return
        }
        if (skipping) {
            skipping = false
            decoder?.discontinuity()
        }
        if (format.sampleMimeType == MimeTypes.AUDIO_DTS_HD) {
            // Decode only the lossy DTS core inside each DTS-HD frame (much lighter).
            val core = DtsCore.coreLength(data, offset, size)
            if (core > 0) {
                decoder?.offer(dtsCoreFormat(format), timeUs, data, offset, core)
                return
            }
        }
        decoder?.offer(format, timeUs, data, offset, size)
    }

    private var dtsHdFormat: Format? = null
    private var dtsCore: Format? = null

    private fun dtsCoreFormat(hd: Format): Format {
        if (hd !== dtsHdFormat) {
            dtsHdFormat = hd
            dtsCore = hd.buildUpon().setSampleMimeType(MimeTypes.AUDIO_DTS).setCodecs(null).build()
        }
        return dtsCore!!
    }

    override fun onDiscontinuity() {
        decoder?.discontinuity()
    }

    override fun wantsPlaybackPcm(mediaTimeUs: Long, durationUs: Long): Boolean = !released && useLiveAudio

    override fun onPlaybackPcm(mono: FloatArray, frames: Int, sampleRate: Int, mediaTimeUs: Long) {
        ensureDecoder()?.offerPlaybackPcm(mono, frames, sampleRate, mediaTimeUs)
    }

    // ---- speech segments ------------------------------------------------------------------

    private fun onSegment(startFrame: Int, samples: FloatArray) {
        if (released || samples.isEmpty()) return
        val startUs = startFrame.toLong() * SpeechTimeline.FRAME_DURATION_US
        val endUs = startUs + samples.size * 1_000_000L / SileroVad.SAMPLE_RATE
        if (endUs < playheadUs) return
        if (!engine.wantsSpeech(startUs, endUs)) return
        synchronized(pending) {
            pending.add(Segment(startUs, samples.copyOf(), engine.isPriority(startUs, endUs)))
            if (pending.size > MAX_PENDING) {
                // Drop what playback already passed, then the furthest-ahead ordinary speech.
                pending.removeAll { it.startUs + it.samples.size * 1_000_000L / SileroVad.SAMPLE_RATE < playheadUs }
                while (pending.size > MAX_PENDING) {
                    val victim = pending.filter { !it.priority }.maxByOrNull { it.startUs } ?: pending.maxByOrNull { it.startUs }
                    victim?.let { pending.remove(it) } ?: break
                }
            }
        }
        if (draining.compareAndSet(false, true)) {
            try {
                worker.execute(::drain)
            } catch (_: Exception) {
                draining.set(false)
            }
        }
    }

    private fun drain() {
        try {
            while (!released) {
                val segment = synchronized(pending) {
                    // Nearest upcoming first; drop what playback has already passed.
                    while (pending.isNotEmpty()) {
                        val head = pending.peek()!!
                        val headEnd = head.startUs + head.samples.size * 1_000_000L / SileroVad.SAMPLE_RATE
                        if (headEnd < playheadUs) pending.poll() else break
                    }
                    pending.poll()
                } ?: break
                // Give the player the processor while its buffer is low (waits at most a few seconds;
                // segments that playback passes meanwhile are dropped on the next round).
                var waitedMs = 0
                while (playerStarved && !released && waitedMs < STARVED_WAIT_MS) {
                    Thread.sleep(100)
                    waitedMs += 100
                }
                val segmentEnd = segment.startUs + segment.samples.size * 1_000_000L / SileroVad.SAMPLE_RATE
                if (segmentEnd < playheadUs) continue
                val rec = ensureRecognizer()
                if (rec == null) {
                    synchronized(pending) { pending.clear() }
                    break
                }
                val words = runCatching { rec.transcribe(segment.samples) }.getOrElse {
                    Log.w(TAG, "transcribe failed: ${it.message}")
                    emptyList()
                }
                segmentsHeard++
                engine.onHeard(toHeardWords(segment, words))
            }
        } finally {
            draining.set(false)
            val more = synchronized(pending) { pending.isNotEmpty() }
            if (more && !released && draining.compareAndSet(false, true)) {
                try { worker.execute(::drain) } catch (_: Exception) { draining.set(false) }
            }
        }
    }

    private fun toHeardWords(segment: Segment, words: List<Pair<Double, String>>): List<HeardWord> {
        val segEndUs = segment.startUs + segment.samples.size * 1_000_000L / SileroVad.SAMPLE_RATE
        return words.mapIndexed { index, (seconds, text) ->
            val start = segment.startUs + (seconds * 1_000_000.0).toLong()
            val nextStart = words.getOrNull(index + 1)?.let { segment.startUs + (it.first * 1_000_000.0).toLong() }
            val end = minOf(nextStart ?: segEndUs, start + MAX_WORD_US, segEndUs).coerceAtLeast(start + 80_000L)
            HeardWord(start, end, text)
        }
    }

    private fun ensureRecognizer(): SherpaSpeechToText? {
        recognizer?.let { return it }
        if (recognizerTried) return null
        recognizerTried = true
        if (!AsrModel.isReady(appContext)) {
            status = "speech model not downloaded (Settings → Audio sync); muting whole lines"
            return null
        }
        return runCatching {
            SharedRecognizer.acquire(
                AsrModel.directory(appContext),
                RECOGNIZER_THREADS,
                lowMemory = SpotConnections.isLowMemoryTv(appContext),
            )
        }.onSuccess {
            recognizer = it
            status = "listening"
        }.onFailure {
            Log.w(TAG, "speech recognizer unavailable: ${it.message}")
            status = "speech recognizer unavailable; muting whole lines"
        }.getOrNull()
    }

    fun release() {
        if (released) return
        released = true
        synchronized(pending) { pending.clear() }
        runCatching { decoder?.release() }
        worker.shutdown()
        if (recognizer != null) {
            recognizer = null
            SharedRecognizer.release()
        }
    }

    private companion object {
        const val TAG = "CleanStream"
        const val MAX_PENDING = 24
        const val MAX_WORD_US = 700_000L
        const val RECOGNIZER_THREADS = 1
        const val STARVED_WAIT_MS = 4_000
    }
}
