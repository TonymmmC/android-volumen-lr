package com.volumenlr.app

import android.annotation.TargetApi
import android.media.audiofx.AudioEffect
import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.LoudnessEnhancer
import android.os.Build
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.util.UUID
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Aplica un volumen distinto al canal izquierdo y al derecho de una sesión de audio. */
interface ChannelGain {
    /** Ganancia de cada lado en dB (0 = sin cambio, positivo = más fuerte). */
    fun setGains(leftDb: Int, rightDb: Int)
    fun hasControl(): Boolean
    fun release()

    companion object {
        /**
         * Crea el motor adecuado para la versión de Android.
         * Lanza una excepción con un mensaje claro si el teléfono no lo permite.
         */
        fun create(session: Int): ChannelGain =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) DynamicsGain(session)
            else LegacyGain(session)

        /** Saca un mensaje legible de una excepción (incluida la de reflexión). */
        fun describe(e: Throwable): String {
            val real = if (e is InvocationTargetException && e.targetException != null) e.targetException else e
            return real.message ?: real.javaClass.simpleName
        }
    }
}

/**
 * Android 9 o más nuevo: efecto DynamicsProcessing, que tiene ganancia por canal.
 * Puede subir o bajar cada lado de forma independiente; un limitador evita distorsión.
 */
@TargetApi(Build.VERSION_CODES.P)
class DynamicsGain(session: Int) : ChannelGain {
    private val dp: DynamicsProcessing

    init {
        val config = DynamicsProcessing.Config.Builder(
            DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
            2,          // 2 canales: L y R
            false, 1,   // ecualizador previo: no se usa
            false, 1,   // compresor multibanda: no se usa
            false, 1,   // ecualizador posterior: no se usa
            true        // limitador: sí
        ).build()
        dp = DynamicsProcessing(Int.MAX_VALUE, session, config)
        dp.setLimiterAllChannelsTo(
            DynamicsProcessing.Limiter(
                true, true, 0,
                1f,     // ataque (ms)
                60f,    // liberación (ms)
                10f,    // relación
                -1f,    // umbral (dB)
                0f      // ganancia posterior (dB)
            )
        )
        dp.enabled = true
    }

    override fun setGains(leftDb: Int, rightDb: Int) {
        dp.setInputGainbyChannel(0, leftDb.toFloat())   // canal 0 = izquierdo
        dp.setInputGainbyChannel(1, rightDb.toFloat())  // canal 1 = derecho
    }

    override fun hasControl() = dp.hasControl()

    override fun release() {
        try { dp.enabled = false } catch (_: Throwable) { }
        try { dp.release() } catch (_: Throwable) { }
    }
}

/**
 * Android 8.0 y 8.1: no existe un efecto público con ganancia por canal.
 * Se combinan dos efectos que trae el propio sistema:
 *
 *  1. El efecto interno "Volume" del paquete de audio de Android (el que usa OpenSL ES).
 *     Tiene "posición estéreo" (balance), que baja un lado sin tocar el otro,
 *     y un nivel general. Solo puede BAJAR, no subir.
 *  2. LoudnessEnhancer (público desde Android 4.4), que SUBE el volumen de todo.
 *
 * Para subir el lado izquierdo: se sube todo con LoudnessEnhancer y se baja el
 * derecho con el balance. El resultado es el mismo que subir solo el izquierdo.
 *
 * El efecto "Volume" no está en la lista pública de Android, así que se crea por
 * reflexión. En Android 8.x eso está permitido; en Android 9+ se usa DynamicsGain.
 */
@TargetApi(Build.VERSION_CODES.O)
class LegacyGain(session: Int) : ChannelGain {

    companion object {
        /** Tipo "volumen" de OpenSL ES. */
        private val TYPE_VOLUME: UUID = UUID.fromString("09e8ede0-ddde-11db-b4f6-0002a5d5c51b")
        /** Implementación estándar de Android (paquete "bundle"). */
        private val IMPL_BUNDLE_VOLUME: UUID = UUID.fromString("119341a0-8469-11df-81f9-0002a5d5c51b")

        // Parámetros del efecto Volume (los mismos de OpenSL ES).
        private const val PARAM_LEVEL = 0                   // nivel general, milibelios (<= 0)
        private const val PARAM_ENABLE_STEREO_POSITION = 3  // activar balance (0/1)
        private const val PARAM_STEREO_POSITION = 4         // -1000 = solo izquierdo ... 1000 = solo derecho

        /** Cuántos dB baja un lado cuando la posición estéreo está al máximo (1000). */
        private const val DB_AT_FULL_POSITION = 96.0

        fun findVolumeEffect(): AudioEffect.Descriptor? {
            val all = try { AudioEffect.queryEffects() } catch (_: Throwable) { null } ?: return null
            return all.firstOrNull { it.uuid == IMPL_BUNDLE_VOLUME }
                ?: all.firstOrNull { it.type == TYPE_VOLUME }
        }
    }

    private val volume: AudioEffect
    private val loudness: LoudnessEnhancer?
    private val setParamShort: Method
    private val setParamInt: Method

    init {
        val desc = findVolumeEffect()
            ?: throw UnsupportedOperationException("este teléfono no trae el efecto de balance del sistema")

        val ctor = AudioEffect::class.java.getConstructor(
            UUID::class.java, UUID::class.java,
            Int::class.javaPrimitiveType, Int::class.javaPrimitiveType
        )
        volume = ctor.newInstance(desc.type, desc.uuid, Int.MAX_VALUE, session)
        setParamShort = AudioEffect::class.java.getMethod(
            "setParameter", Int::class.javaPrimitiveType, Short::class.javaPrimitiveType
        )
        setParamInt = AudioEffect::class.java.getMethod(
            "setParameter", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType
        )
        volume.enabled = true

        // El refuerzo es opcional: si no existe, igual se respeta la diferencia entre lados.
        loudness = try { LoudnessEnhancer(session) } catch (_: Throwable) { null }
    }

    override fun setGains(leftDb: Int, rightDb: Int) {
        // 1) Cuánto hay que subir todo (lo hace LoudnessEnhancer).
        val boost = max(max(leftDb, rightDb), 0)
        loudness?.let {
            it.setTargetGain(boost * 100)   // en milibelios
            it.enabled = boost > 0
        }

        // 2) Cuánto hay que bajar cada lado respecto de ese refuerzo.
        val cutLeft = boost - leftDb
        val cutRight = boost - rightDb
        val common = min(cutLeft, cutRight)   // se baja a los dos con el nivel general
        val diff = cutLeft - cutRight         // > 0: bajar izquierdo; < 0: bajar derecho

        val levelMb = (-common * 100).coerceIn(-9600, 0)
        val position = (diff * 1000.0 / DB_AT_FULL_POSITION).roundToInt().coerceIn(-1000, 1000)

        setParamInt.invoke(volume, PARAM_ENABLE_STEREO_POSITION, 1)
        setParamShort.invoke(volume, PARAM_STEREO_POSITION, position.toShort())
        setParamShort.invoke(volume, PARAM_LEVEL, levelMb.toShort())
    }

    override fun hasControl() = volume.hasControl()

    override fun release() {
        try { volume.enabled = false } catch (_: Throwable) { }
        try { volume.release() } catch (_: Throwable) { }
        loudness?.let {
            try { it.enabled = false } catch (_: Throwable) { }
            try { it.release() } catch (_: Throwable) { }
        }
    }
}
