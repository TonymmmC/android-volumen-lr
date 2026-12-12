package com.volumenlr.app

import android.content.Context
import android.content.SharedPreferences

/** Guarda los ajustes del usuario (se conservan al cerrar la app). */
object Prefs {
    /** Rango de cada lado, en decibelios (dB). 0 = sin cambio. */
    const val MIN_DB = -20
    const val MAX_DB = 15

    private const val FILE = "ajustes"
    private const val KEY_LEFT = "left_db"
    private const val KEY_RIGHT = "right_db"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_PER_APP = "per_app_mode"
    private const val KEY_SWAP = "swap_sides"

    private fun sp(c: Context): SharedPreferences =
        c.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    private fun clamp(db: Int) = db.coerceIn(MIN_DB, MAX_DB)

    fun leftDb(c: Context) = sp(c).getInt(KEY_LEFT, 0)
    fun rightDb(c: Context) = sp(c).getInt(KEY_RIGHT, 0)
    fun setLeftDb(c: Context, db: Int) = sp(c).edit().putInt(KEY_LEFT, clamp(db)).apply()
    fun setRightDb(c: Context, db: Int) = sp(c).edit().putInt(KEY_RIGHT, clamp(db)).apply()

    fun enabled(c: Context) = sp(c).getBoolean(KEY_ENABLED, false)
    fun setEnabled(c: Context, on: Boolean) = sp(c).edit().putBoolean(KEY_ENABLED, on).apply()

    /** false = modo global (todo el audio), true = modo por app (solo Android 9+). */
    fun perAppMode(c: Context) = sp(c).getBoolean(KEY_PER_APP, false)
    fun setPerAppMode(c: Context, on: Boolean) = sp(c).edit().putBoolean(KEY_PER_APP, on).apply()

    /** Por si en algún teléfono los lados salen al revés. */
    fun swapSides(c: Context) = sp(c).getBoolean(KEY_SWAP, false)
    fun setSwapSides(c: Context, on: Boolean) = sp(c).edit().putBoolean(KEY_SWAP, on).apply()

    fun format(db: Int) = if (db > 0) "+$db dB" else "$db dB"
}
