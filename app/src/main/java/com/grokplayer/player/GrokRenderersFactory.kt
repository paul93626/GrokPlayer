@file:OptIn(UnstableApi::class)

package com.grokplayer.player

import android.content.Context
import android.os.Handler
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.ChannelMixingAudioProcessor
import androidx.media3.common.audio.ChannelMixingMatrix
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.mediacodec.MediaCodecInfo
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import com.grokplayer.domain.DecoderPreference
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.FfmpegAudioRenderer

@UnstableApi
class GrokRenderersFactory(
    context: Context,
    private val latency: LatencyAudioProcessor,
    preference: DecoderPreference,
) : DefaultRenderersFactory(context) {

    init {
        setEnableDecoderFallback(true)
        setMediaCodecSelector(PreferringDecoderSelector(preference))
    }

    /** FFmpeg goes after MediaCodec, so it only takes formats the device can't decode (DTS, TrueHD). */
    override fun buildAudioRenderers(
        context: Context,
        extensionRendererMode: Int,
        mediaCodecSelector: MediaCodecSelector,
        enableDecoderFallback: Boolean,
        audioSink: AudioSink,
        eventHandler: Handler,
        eventListener: AudioRendererEventListener,
        out: ArrayList<Renderer>,
    ) {
        super.buildAudioRenderers(
            context,
            extensionRendererMode,
            mediaCodecSelector,
            enableDecoderFallback,
            audioSink,
            eventHandler,
            eventListener,
            out,
        )
        out.add(FfmpegAudioRenderer(eventHandler, eventListener, audioSink))
    }

    override fun buildAudioSink(
        context: Context,
        enableFloatOutput: Boolean,
        enableAudioOutputPlaybackParams: Boolean,
    ): AudioSink? {
        return DefaultAudioSink.Builder(context)
            .setEnableFloatOutput(enableFloatOutput)
            .setEnableAudioOutputPlaybackParameters(enableAudioOutputPlaybackParams)
            .setAudioProcessors(arrayOf<AudioProcessor>(stereoDownmix(), latency))
            .build()
    }
}

/**
 * Mixes anything with more than 2 channels down to stereo ourselves. The phone's own
 * multichannel downmix garbles dialogue (the center channel), so we do it here instead.
 */
private fun stereoDownmix(): ChannelMixingAudioProcessor {
    // note: always downmixes, even on multichannel outputs (HDMI/USB). Skip it when the output device reports more than 2 channels.
    return ChannelMixingAudioProcessor().apply {
        for (count in 1..8) {
            putChannelMixingMatrix(stereoDownmixMatrix(count))
        }
    }
}

/** Builds the input-count -> stereo matrix. Roles follow the Android/ExoPlayer channel order. */
internal fun stereoDownmixMatrix(channelCount: Int): ChannelMixingMatrix {
    if (channelCount == 1) return ChannelMixingMatrix(1, 1, floatArrayOf(1f))
    if (channelCount == 2) return ChannelMixingMatrix(2, 2, floatArrayOf(1f, 0f, 0f, 1f))
    val roles = when (channelCount) {
        3 -> listOf("L", "R", "C")
        4 -> listOf("L", "R", "BL", "BR")
        5 -> listOf("L", "R", "C", "BL", "BR")
        6 -> listOf("L", "R", "C", "LFE", "BL", "BR")
        7 -> listOf("L", "R", "C", "LFE", "BC", "SL", "SR")
        else -> listOf("L", "R", "C", "LFE", "BL", "BR", "SL", "SR")
    }
    val k = 0.7071f
    // (toL, toR) per role.
    val mix = roles.map { role ->
        when (role) {
            "L" -> 1f to 0f
            "R" -> 0f to 1f
            "C" -> k to k
            "BL", "SL" -> k to 0f
            "BR", "SR" -> 0f to k
            "BC" -> 0.5f to 0.5f
            else -> 0f to 0f // LFE
        }
    }
    // Normalize by the L column sum so the mix can't clip (L and R sums are equal).
    val scale = 1f / mix.sumOf { it.first.toDouble() }.toFloat()
    val coefficients = FloatArray(channelCount * 2)
    mix.forEachIndexed { input, (toL, toR) ->
        coefficients[input * 2] = toL * scale
        coefficients[input * 2 + 1] = toR * scale
    }
    return ChannelMixingMatrix(channelCount, 2, coefficients)
}

@UnstableApi
private class PreferringDecoderSelector(
    private val preference: DecoderPreference,
) : MediaCodecSelector {
    override fun getDecoderInfos(
        mimeType: String,
        requiresSecureDecoder: Boolean,
        requiresTunnelingDecoder: Boolean,
    ): List<MediaCodecInfo> {
        val infos = MediaCodecSelector.DEFAULT.getDecoderInfos(
            mimeType,
            requiresSecureDecoder,
            requiresTunnelingDecoder,
        )
        return when (preference) {
            DecoderPreference.AUTO -> infos
            DecoderPreference.SOFTWARE -> infos.sortedByDescending { it.softwareOnly }
            DecoderPreference.HARDWARE -> infos.sortedBy { it.softwareOnly }
        }
    }
}
