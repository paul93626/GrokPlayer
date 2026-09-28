@file:OptIn(UnstableApi::class)

package com.grokplayer.player

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import com.grokplayer.domain.AudioLatencySink
import java.nio.ByteBuffer
import kotlin.math.min

/**
 * PCM delay line so interpolated video can stay in step with audio.
 * [setDelayUs] may run off the audio thread; the ring is guarded by [lock].
 */
@UnstableApi
class LatencyAudioProcessor : BaseAudioProcessor(), AudioLatencySink {
    private val lock = Any()
    private var delayUs: Long = 0L
    private var sampleRate: Int = 0
    private var channelCount: Int = 0
    private var bytesPerFrame: Int = 0
    private var pcm = ByteArray(0)
    private var start = 0
    private var length = 0

    override fun setDelayUs(delayUs: Long) {
        val clamped = delayUs.coerceIn(0L, MAX_DELAY_US)
        synchronized(lock) {
            this.delayUs = clamped
        }
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        }
        synchronized(lock) {
            sampleRate = inputAudioFormat.sampleRate
            channelCount = inputAudioFormat.channelCount.coerceAtLeast(0)
            bytesPerFrame = channelCount * 2
            clearLocked()
        }
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val size = inputBuffer.remaining()
        if (size <= 0) return
        val incoming = ByteArray(size)
        inputBuffer.get(incoming)
        synchronized(lock) {
            if (sampleRate <= 0 || bytesPerFrame <= 0) {
                val out = replaceOutputBuffer(incoming.size)
                out.put(incoming)
                out.flip()
                return
            }
            appendLocked(incoming)
            val cap = maxStoredLocked()
            if (length > cap) {
                var drop = length - cap
                drop -= drop % bytesPerFrame
                if (drop > 0) discardLocked(drop)
            }
            val hold = delayBytesLocked()
            var emit = length - hold
            if (emit < 0) emit = 0
            emit -= emit % bytesPerFrame
            if (emit > 0) {
                val out = replaceOutputBuffer(emit)
                writeOutLocked(out, emit)
                out.flip()
            }
        }
    }

    override fun onQueueEndOfStream() {
        synchronized(lock) {
            if (bytesPerFrame <= 0 || length <= 0) {
                clearLocked()
                return
            }
            val emit = length - (length % bytesPerFrame)
            if (emit <= 0) {
                clearLocked()
                return
            }
            val out = replaceOutputBuffer(emit)
            writeOutLocked(out, emit)
            clearLocked()
            out.flip()
        }
    }

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        synchronized(lock) {
            clearLocked()
        }
    }

    override fun onReset() {
        synchronized(lock) {
            clearLocked()
            sampleRate = 0
            channelCount = 0
            bytesPerFrame = 0
        }
    }

    private fun delayBytesLocked(): Int {
        if (delayUs <= 0L || sampleRate <= 0 || bytesPerFrame <= 0) return 0
        val frame = bytesPerFrame.toLong()
        val raw = sampleRate.toLong() * frame * delayUs / 1_000_000L
        val aligned = raw - (raw % frame)
        return aligned.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    }

    private fun maxStoredLocked(): Int {
        if (sampleRate <= 0 || bytesPerFrame <= 0) return 48_000 * 4
        val oneSecond = sampleRate.toLong() * bytesPerFrame.toLong()
        return oneSecond.coerceIn(bytesPerFrame.toLong(), 2_000_000L).toInt()
    }

    private fun appendLocked(src: ByteArray) {
        if (src.isEmpty()) return
        ensureLocked(length + src.size)
        var tail = if (pcm.isEmpty()) 0 else (start + length) % pcm.size
        var offset = 0
        var remaining = src.size
        while (remaining > 0) {
            val space = pcm.size - tail
            val count = min(remaining, space)
            System.arraycopy(src, offset, pcm, tail, count)
            offset += count
            remaining -= count
            tail = (tail + count) % pcm.size
        }
        length += src.size
    }

    private fun writeOutLocked(dst: ByteBuffer, count: Int) {
        if (count <= 0 || pcm.isEmpty() || length <= 0) return
        val emit = min(count, length)
        val first = min(emit, pcm.size - start)
        dst.put(pcm, start, first)
        if (first < emit) dst.put(pcm, 0, emit - first)
        start = (start + emit) % pcm.size
        length -= emit
        if (length <= 0) {
            length = 0
            start = 0
        }
    }

    private fun discardLocked(count: Int) {
        if (count <= 0 || length <= 0 || pcm.isEmpty()) return
        val drop = min(count, length)
        start = (start + drop) % pcm.size
        length -= drop
        if (length <= 0) {
            length = 0
            start = 0
        }
    }

    private fun ensureLocked(needed: Int) {
        if (needed <= pcm.size) return
        var cap = if (pcm.isEmpty()) 8 * 1024 else pcm.size
        while (cap < needed) {
            cap = if (cap > 1_000_000) needed else cap * 2
        }
        val next = ByteArray(cap)
        if (length > 0 && pcm.isNotEmpty()) {
            val first = min(length, pcm.size - start)
            System.arraycopy(pcm, start, next, 0, first)
            if (first < length) System.arraycopy(pcm, 0, next, first, length - first)
        }
        pcm = next
        start = 0
    }

    private fun clearLocked() {
        start = 0
        length = 0
    }

    private companion object {
        const val MAX_DELAY_US = 250_000L
    }
}
