package dev.labyrinth.watch

import android.content.Context
import labyrinth.core.Progress

/** Все настройки и прогресс в одном SharedPreferences. Умолчания — здесь; «Сбросить настройки» возвращает их, не трогая прогресс. */
class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("labyrinth", Context.MODE_PRIVATE)

    private fun d(key: String, def: Double) = sp.getFloat(key, def.toFloat()).toDouble()
    private fun putD(key: String, v: Double) = sp.edit().putFloat(key, v.toFloat()).apply()

    // физика
    var gravity: Double get() = d("gravity", 1.6); set(v) = putD("gravity", v)
    var wallFriction: Double get() = d("wallFriction", 0.05); set(v) = putD("wallFriction", v)
    var restitution: Double get() = d("restitution", 0.35); set(v) = putD("restitution", v)
    var rolling: Double get() = d("rolling", 0.012); set(v) = putD("rolling", v)
    // управление
    var calm: Boolean get() = sp.getBoolean("calm", false); set(v) = sp.edit().putBoolean("calm", v).apply()
    var autoZero: Boolean get() = sp.getBoolean("autoZero", true); set(v) = sp.edit().putBoolean("autoZero", v).apply()
    // графика
    var parallax: Double get() = d("parallax", 1.8); set(v) = putD("parallax", v)
    var debug: Boolean get() = sp.getBoolean("debug", false); set(v) = sp.edit().putBoolean("debug", v).apply()
    // звук и вибро
    var music: Boolean get() = sp.getBoolean("music", true); set(v) = sp.edit().putBoolean("music", v).apply()
    var vibro: Boolean get() = sp.getBoolean("vibro", true); set(v) = sp.edit().putBoolean("vibro", v).apply()
    var vibroThreshold: Double get() = d("vibroThreshold", 700.0); set(v) = putD("vibroThreshold", v)
    var vibroStrength: Int get() = sp.getInt("vibroStrength", 2); set(v) = sp.edit().putInt("vibroStrength", v).apply()
    // энергия
    var sensorEco: Boolean get() = sp.getBoolean("sensorEco", true); set(v) = sp.edit().putBoolean("sensorEco", v).apply()
    var idleGate: Boolean get() = sp.getBoolean("idleGate", true); set(v) = sp.edit().putBoolean("idleGate", v).apply()
    var wallBrightness: Double get() = d("wallBrightness", 1.0); set(v) = putD("wallBrightness", v)
    /** Число слоёв-срезов стен (2…4): меньше слоёв — меньше работы GPU (по замеру кадр на GPU ≈12 мс из 16.7 при 7 слоях сцены). */
    var layers: Int get() = sp.getInt("layers", 4).coerceIn(2, 4); set(v) = sp.edit().putInt("layers", v.coerceIn(2, 4)).apply()
    // язык: "auto" — как в системе, иначе код ("ru", "ko"…)
    var lang: String get() = sp.getString("lang", "auto") ?: "auto"; set(v) = sp.edit().putString("lang", v).apply()
    // финал и «Супер-игра»
    var endingSeen: Boolean get() = sp.getBoolean("endingSeen", false); set(v) = sp.edit().putBoolean("endingSeen", v).apply()
    var superBest: Int get() = sp.getInt("superBest", 0); set(v) = sp.edit().putInt("superBest", v).apply()
    // прогресс
    var progress: String get() = sp.getString("progress", "") ?: ""; set(v) = sp.edit().putString("progress", v).apply()

    fun resetSettings() {
        sp.edit().apply {
            for (k in listOf("gravity", "wallFriction", "restitution", "rolling", "calm", "autoZero", "parallax", "debug",
                "music", "vibro", "vibroThreshold", "vibroStrength", "sensorEco", "idleGate", "wallBrightness", "layers", "lang")) remove(k)
        }.apply()
    }

    fun resetProgress() { progress = Progress().serialize(); superBest = 0; endingSeen = false }

    /** Строка для лога — чтобы можно было прислать значения и сделать их умолчаниями. */
    fun summary() = "gravity=%.2f wallFriction=%.3f restitution=%.2f rolling=%.4f parallax=%.1f autoZero=%s calm=%s vibro=%s thr=%.0f strength=%d sensorEco=%s idleGate=%s wallBrightness=%.1f layers=%d".format(java.util.Locale.US,
        gravity, wallFriction, restitution, rolling, parallax, autoZero, calm, vibro, vibroThreshold, vibroStrength, sensorEco, idleGate, wallBrightness, layers)
}
