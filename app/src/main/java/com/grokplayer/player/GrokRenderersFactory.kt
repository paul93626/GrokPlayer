@file:OptIn(UnstableApi::class)

package com.grokplayer.player

import android.content.Context
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.mediacodec.MediaCodecInfo
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import com.grokplayer.domain.DecoderPreference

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

    override fun buildAudioSink(
        context: Context,
        enableFloatOutput: Boolean,
        enableAudioOutputPlaybackParams: Boolean,
    ): AudioSink? {
        return DefaultAudioSink.Builder(context)
            .setEnableFloatOutput(enableFloatOutput)
            .setEnableAudioOutputPlaybackParameters(enableAudioOutputPlaybackParams)
            .setAudioProcessors(arrayOf<AudioProcessor>(latency))
            .build()
    }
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
