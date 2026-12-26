package app.secondshow.play

import android.content.Context
import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.LoudnessEnhancer
import android.os.Build
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import app.secondshow.data.Desk

/** Moves sound against the picture. The picture follows the audio clock, so shifting the clock shifts the sound. */
@OptIn(UnstableApi::class)
class ShiftedSink(sink: AudioSink, private val shiftUs: () -> Long) : ForwardingAudioSink(sink) {
    override fun getCurrentPositionUs(sourceEnded: Boolean): Long {
        val at = super.getCurrentPositionUs(sourceEnded)
        return if (at == AudioSink.CURRENT_POSITION_NOT_SET) at else at + shiftUs()
    }
}

/** Clear voices, night listening, bass, treble and boost. Nothing is switched in until something is turned up. */
class SoundDesk(private val session: Int) {
    private var shape: DynamicsProcessing? = null
    private var boost: LoudnessEnhancer? = null
    val available: Boolean get() = Build.VERSION.SDK_INT >= 28

    fun set(desk: Desk, bass: Float, treble: Float) {
        if (!available) return
        runCatching { shape?.release() }
        shape = null
        if (desk == Desk.Plain && bass == 0f && treble == 0f) return
        runCatching {
            val config = DynamicsProcessing.Config.Builder(
                DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION, 2, true, 4, true, 3, false, 0, true,
            ).build()
            val tone = when (desk) {
                Desk.Plain -> floatArrayOf(0f, 0f, 0f, 0f)
                Desk.Voices -> floatArrayOf(-7f, -3f, 4.5f, 0f)
                Desk.Night -> floatArrayOf(-6f, -2f, 2f, -1f)
            }
            val edges = floatArrayOf(110f, 320f, 4200f, 20000f)
            edges.forEachIndexed { i, edge ->
                val gain = tone[i] + when (i) { 0 -> bass; 1 -> bass * 0.5f; 3 -> treble; else -> 0f }
                config.setPreEqBandAllChannelsTo(i, DynamicsProcessing.EqBand(true, edge, gain))
            }
            val bands = floatArrayOf(250f, 4000f, 20000f)
            bands.forEachIndexed { i, edge ->
                val (ratio, threshold, make) = when (desk) {
                    Desk.Plain -> Triple(1f, 0f, 0f)
                    Desk.Voices -> if (i == 1) Triple(2.2f, -30f, 6f) else Triple(1.6f, -26f, 1f)
                    Desk.Night -> Triple(4f, -34f, if (i == 1) 11f else 6f)
                }
                config.setMbcBandAllChannelsTo(i, DynamicsProcessing.MbcBand(true, edge, 8f, 180f, ratio, threshold, 6f, -90f, 1f, 0f, make))
            }
            config.setLimiterAllChannelsTo(DynamicsProcessing.Limiter(true, true, 0, 1f, 60f, 10f, -1.5f, 0f))
            shape = DynamicsProcessing(0, session, config).apply { enabled = true }
        }
    }

    /** [over] is 0 for the phone's own top volume and 1 for twice as loud. */
    fun boost(over: Float) {
        runCatching {
            if (over <= 0.005f) {
                boost?.enabled = false
            } else {
                val b = boost ?: LoudnessEnhancer(session).also { boost = it }
                b.setTargetGain((over * 1200).toInt())
                b.enabled = true
            }
        }
    }

    fun release() {
        runCatching { shape?.release() }
        runCatching { boost?.release() }
        shape = null
        boost = null
    }
}

/** One volume, from silent to twice the phone's loudest, without the coarse steps of the volume keys. */
class Loudness(context: Context, private val desk: () -> SoundDesk, private val gain: (Float) -> Unit) {
    private val audio = context.getSystemService(android.media.AudioManager::class.java)
    private val top = audio.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC).coerceAtLeast(1)
    private var fine = 1f
    private var over = 0f
    private var lastStep = -1

    fun now(): Float {
        val step = audio.getStreamVolume(android.media.AudioManager.STREAM_MUSIC)
        if (step != lastStep) {
            // The keys or another app changed it: their step is the truth.
            fine = 1f
            if (step < top) over = 0f
        }
        return step * fine / top + over
    }

    fun set(level: Float) {
        val l = level.coerceIn(0f, 2f)
        over = (l - 1f).coerceAtLeast(0f)
        val base = l.coerceAtMost(1f) * top
        val step = kotlin.math.ceil(base - 0.001f).toInt().coerceIn(0, top)
        fine = if (step == 0) 1f else base / step
        runCatching { audio.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, step, 0) }
        lastStep = audio.getStreamVolume(android.media.AudioManager.STREAM_MUSIC)
        gain(fine)
        desk().boost(over)
    }

    fun keysUsed() {
        fine = 1f
        gain(1f)
        if (audio.getStreamVolume(android.media.AudioManager.STREAM_MUSIC) < top) {
            over = 0f
            desk().boost(0f)
        }
        lastStep = audio.getStreamVolume(android.media.AudioManager.STREAM_MUSIC)
    }
}
