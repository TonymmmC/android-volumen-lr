package com.volumenlr.app

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

/**
 * Tono de prueba de 1,5 segundos por un solo lado (o por los dos).
 * Pasa por el mismo camino que la música, así que se oye con el ajuste aplicado:
 * sirve para comparar si el izquierdo y el derecho suenan igual de fuerte.
 */
object TestTone {
    enum class Side { LEFT, RIGHT, BOTH }

    private const val RATE = 44100
    private const val SECONDS = 1.5
    private const val FREQ = 440.0
    private const val AMPLITUDE = 0.25

    private var current: AudioTrack? = null
    private val handler = Handler(Looper.getMainLooper())

    fun play(side: Side) {
        stop()
        val frames = (RATE * SECONDS).toInt()
        val fade = RATE / 50 // 20 ms de entrada y salida suave, sin "clics"
        val data = ShortArray(frames * 2)
        for (i in 0 until frames) {
            val env = min(1.0, min(i, frames - 1 - i).toDouble() / fade)
            val s = (sin(2 * PI * FREQ * i / RATE) * AMPLITUDE * env * Short.MAX_VALUE).toInt().toShort()
            data[2 * i] = if (side != Side.RIGHT) s else 0      // izquierdo
            data[2 * i + 1] = if (side != Side.LEFT) s else 0   // derecho
        }

        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                    .build()
            )
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(data.size * 2)
            .build()
        track.write(data, 0, data.size)
        track.play()
        current = track
        handler.postDelayed({ if (current === track) stop() }, (SECONDS * 1000).toLong() + 200)
    }

    fun stop() {
        current?.let {
            try { it.stop() } catch (_: Throwable) { }
            it.release()
        }
        current = null
    }
}
