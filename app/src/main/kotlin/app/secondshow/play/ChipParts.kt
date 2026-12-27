package app.secondshow.play

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ForwardingRenderer
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.RendererCapabilities
import app.secondshow.data.Channels
import io.github.anilbeesetti.nextlib.media3ext.renderer.OffsetRenderer
import java.nio.ByteBuffer

/**
 * A subtitle renderer that only takes the tracks it is told to. Android's player shows one subtitle at a time.
 * With two sets of these, the second subtitle has a set of its own, and the film stays on the video chip.
 */
@OptIn(UnstableApi::class)
class Picky(private val inner: Renderer, private val takes: (Format) -> Boolean) : ForwardingRenderer(inner) {
    val clock = inner as? OffsetRenderer
    private val can = object : RendererCapabilities {
        private val own = inner.capabilities
        override fun getName(): String = own.name
        override fun getTrackType(): Int = own.trackType
        override fun supportsFormat(format: Format): Int = if (takes(format)) own.supportsFormat(format) else RendererCapabilities.create(C.FORMAT_UNSUPPORTED_SUBTYPE)
        override fun supportsMixedMimeTypeAdaptation(): Int = own.supportsMixedMimeTypeAdaptation()
        override fun setListener(listener: RendererCapabilities.Listener) = own.setListener(listener)
        override fun clearListener() = own.clearListener()
    }

    override fun getCapabilities(): RendererCapabilities = can
}

/** One ear, wrong ears, or everything folded into two. Works on the sound as it passes, so a change is heard at once. */
@OptIn(UnstableApi::class)
class Mixer(private val how: () -> Channels) : BaseAudioProcessor() {
    override fun onConfigure(format: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat =
        if (format.channelCount >= 2 && (format.encoding == C.ENCODING_PCM_16BIT || format.encoding == C.ENCODING_PCM_FLOAT)) format else AudioProcessor.AudioFormat.NOT_SET

    override fun queueInput(input: ByteBuffer) {
        val n = input.remaining()
        if (n == 0) return
        val out = replaceOutputBuffer(n)
        val way = how()
        if (way == Channels.Film) { out.put(input); out.flip(); return }
        val c = inputAudioFormat.channelCount
        val float = inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
        val s = FloatArray(c)
        while (input.remaining() >= c * (if (float) 4 else 2)) {
            for (i in 0 until c) s[i] = if (float) input.getFloat() else input.getShort() / 32768f
            var l = s[0]
            var r = s[1]
            if (c >= 6) {
                // Front, middle, deep, back: the usual recipe for two ears.
                l = 0.42f * s[0] + 0.30f * s[2] + 0.28f * s[4] + (if (c >= 8) 0.2f * s[6] else 0f)
                r = 0.42f * s[1] + 0.30f * s[2] + 0.28f * s[5] + (if (c >= 8) 0.2f * s[7] else 0f)
            }
            when (way) {
                Channels.Mono -> { val m = (l + r) / 2; l = m; r = m }
                Channels.Swapped -> { val t = l; l = r; r = t }
                else -> Unit
            }
            for (i in 0 until c) {
                val v = when (i) { 0 -> l; 1 -> r; else -> 0f }
                if (float) out.putFloat(v) else out.putShort((v * 32767f).toInt().coerceIn(-32768, 32767).toShort())
            }
        }
        input.position(input.limit())
        out.flip()
    }
}
