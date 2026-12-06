@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.nuvio.tv.ui.screens.player.cleanstream

import android.net.Uri
import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.ExtractorsFactory
import com.nuvio.tv.ui.screens.player.audiosync.AudioSampleSink
import com.nuvio.tv.ui.screens.player.audiosync.AudioSpotSampler
import com.nuvio.tv.ui.screens.player.audiosync.AudioSyncExtractorsFactory
import com.nuvio.tv.ui.screens.player.audiosync.PlaybackAudioTap
import com.nuvio.tv.ui.screens.player.audiosync.PlaybackPcmListener
import java.nio.ByteBuffer
import kotlin.math.abs

/**
 * Clean Stream hooks into ExoPlayer, installed once per player like Nuvio's audio-sync taps:
 *  - [wrapExtractors] copies the selected audio track to the active [CleanStreamListener] while it is
 *    demuxed, i.e. well ahead of playback;
 *  - [wrapAudioSink] silences scheduled ranges sample-accurately right before the audio output, and
 *    lets the listener hear decoded audio when the look-ahead copy can't be decoded.
 * Nothing changes while no listener/schedule is attached.
 */
internal object CleanStreamAudio {
    @Volatile var listener: CleanStreamListener? = null
    @Volatile var schedule: MuteSchedule? = null

    /** False while the output is passthrough (still encoded), where samples can't be silenced. */
    @Volatile var outputIsPcm: Boolean = true
        private set

    fun wrapExtractors(factory: ExtractorsFactory): ExtractorsFactory =
        AudioSyncExtractorsFactory(factory, object : AudioSampleSink {
            override fun wantsSamples(format: Format): Boolean = listener?.wantsSamples(format) == true
            override fun onSample(format: Format, timeUs: Long, data: ByteArray, offset: Int, size: Int) {
                listener?.onSample(format, timeUs, data, offset, size)
            }
            override fun onDiscontinuity() {
                listener?.onDiscontinuity()
            }
        })

    fun wrapAudioSink(sink: AudioSink): AudioSink =
        // The tap hears the original audio; muting happens after it.
        PlaybackAudioTap(MuteSink(sink), object : PlaybackPcmListener {
            override fun wantsPlaybackPcm(mediaTimeUs: Long, durationUs: Long): Boolean =
                listener?.wantsPlaybackPcm(mediaTimeUs, durationUs) == true
            override fun onPlaybackPcm(mono: FloatArray, frames: Int, sampleRate: Int, mediaTimeUs: Long) {
                listener?.onPlaybackPcm(mono, frames, sampleRate, mediaTimeUs)
            }
        })

    /**
     * Silences scheduled ranges in the decoded PCM. Decoder output buffers can be read-only, so a
     * buffer that needs muting is copied first; the copy is handed on (and handed on again while the
     * output consumes it partially, as AudioSink requires the same buffer until it is consumed).
     */
    private class MuteSink(sink: AudioSink) : ForwardingAudioSink(sink) {
        private var format: Format? = null
        private var streamOffsetUs = 0L
        private var pendingIn: ByteBuffer? = null
        private var pendingOut: ByteBuffer? = null
        private var scratch: ByteBuffer? = null

        override fun configure(inputFormat: Format, specifiedBufferSize: Int, outputChannels: IntArray?) {
            format = inputFormat.takeIf {
                it.sampleMimeType == MimeTypes.AUDIO_RAW &&
                    (it.pcmEncoding == C.ENCODING_PCM_16BIT || it.pcmEncoding == C.ENCODING_PCM_FLOAT) &&
                    it.channelCount > 0 && it.sampleRate > 0
            }
            outputIsPcm = format != null
            clearPending()
            super.configure(inputFormat, specifiedBufferSize, outputChannels)
        }

        override fun setOutputStreamOffsetUs(outputStreamOffsetUs: Long) {
            streamOffsetUs = outputStreamOffsetUs
            super.setOutputStreamOffsetUs(outputStreamOffsetUs)
        }

        override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
            if (buffer === pendingIn) {
                val out = pendingOut!!
                val consumed = super.handleBuffer(out, presentationTimeUs, encodedAccessUnitCount)
                if (consumed) finish(buffer)
                return consumed
            }
            val f = format
            val plan = schedule
            if (f != null && plan != null && plan.size() > 0) {
                val isFloat = f.pcmEncoding == C.ENCODING_PCM_FLOAT
                val frameBytes = (if (isFloat) 4 else 2) * f.channelCount
                val startUs = presentationTimeUs - streamOffsetUs
                val durationUs = buffer.remaining() / frameBytes * 1_000_000L / f.sampleRate
                if (plan.overlapping(startUs - PcmMuter.RAMP_US, startUs + durationUs + PcmMuter.RAMP_US).isNotEmpty()) {
                    val copy = copyOf(buffer)
                    runCatching { PcmMuter.apply(copy, isFloat, f.channelCount, f.sampleRate, startUs, plan) }
                        .onFailure { Log.w("CleanStream", "mute failed: ${it.message}") }
                    val consumed = super.handleBuffer(copy, presentationTimeUs, encodedAccessUnitCount)
                    if (consumed) finish(buffer) else { pendingIn = buffer; pendingOut = copy }
                    return consumed
                }
            }
            return super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
        }

        private fun copyOf(buffer: ByteBuffer): ByteBuffer {
            val size = buffer.remaining()
            var out = scratch
            if (out == null || out.capacity() < size) {
                out = ByteBuffer.allocateDirect(maxOf(size, 16_384))
                scratch = out
            }
            out!!.clear()
            out.order(buffer.order())
            out.put(buffer.duplicate())
            out.flip()
            return out
        }

        private fun finish(original: ByteBuffer) {
            original.position(original.limit())
            pendingIn = null
            pendingOut = null
        }

        private fun clearPending() {
            pendingIn = null
            pendingOut = null
        }

        override fun flush() {
            clearPending()
            super.flush()
        }

        override fun handleDiscontinuity() {
            clearPending()
            super.handleDiscontinuity()
        }

        override fun reset() {
            clearPending()
            super.reset()
        }
    }
}

/**
 * libmpv plays the stream itself, so nothing is demuxed through ExoPlayer. This reads the audio
 * ahead of the playhead over its own connection (Nuvio's [AudioSpotSampler]), one stretch at a
 * time, into the listener. It costs extra bandwidth (the video in each stretch is downloaded too).
 */
internal class CleanStreamMpvReader(
    private val uri: Uri,
    private val dataSourceFactory: DataSource.Factory,
    private val sink: AudioSampleSink,
    private val playheadMs: () -> Long,
) {
    @Volatile private var stopped = false
    private var readUntilMs = -1L
    private val thread = Thread({ loop() }, "CleanStreamMpvReader").apply { isDaemon = true }

    fun start() = thread.start()

    fun stop() {
        stopped = true
        thread.interrupt()
    }

    private fun loop() {
        while (!stopped) {
            try {
                val head = playheadMs()
                if (readUntilMs < head || readUntilMs - head > AHEAD_MS + STRETCH_MS * 2) readUntilMs = head
                if (readUntilMs - head >= AHEAD_MS) {
                    Thread.sleep(400)
                    continue
                }
                val from = readUntilMs
                val sampler = AudioSpotSampler(uri, dataSourceFactory, BUDGET, BUDGET, STRETCH_MS)
                val result = sampler.run(
                    spotsMs = listOf(from),
                    spotMs = STRETCH_MS,
                    maxWorkers = 1,
                    newWorker = { AudioSyncExtractorsFactory(DefaultExtractorsFactory(), sink) },
                    mayAddConnection = { false },
                    isCancelled = { stopped || abs(playheadMs() - head) > SEEK_JUMP_MS },
                    onSpot = { _, _ -> },
                )
                if (result.failure != null) {
                    Log.w("CleanStream", "mpv look-ahead read failed: ${result.failure}")
                    Thread.sleep(3_000)
                }
                if (readUntilMs == from) readUntilMs = from + STRETCH_MS
            } catch (_: InterruptedException) {
                return
            } catch (error: Throwable) {
                Log.w("CleanStream", "mpv look-ahead error: ${error.message}")
                try { Thread.sleep(3_000) } catch (_: InterruptedException) { return }
            }
        }
    }

    private companion object {
        const val AHEAD_MS = 30_000L
        const val STRETCH_MS = 15_000L
        const val SEEK_JUMP_MS = 20_000L
        const val BUDGET = Long.MAX_VALUE / 4
    }
}
