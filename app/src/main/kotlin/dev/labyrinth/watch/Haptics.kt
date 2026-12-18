package dev.labyrinth.watch

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import labyrinth.core.HapticPolicy

/** Один короткий слабый импульс (решение «когда и насколько» — в [HapticPolicy] ядра). */
class Haptics(context: Context) {
    private val vibrator: Vibrator? =
        if (Build.VERSION.SDK_INT >= 31) context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        else context.getSystemService(Vibrator::class.java)

    fun pulse(amplitude: Int) {
        val v = vibrator ?: return
        if (!v.hasVibrator()) return
        val effect = if (v.hasAmplitudeControl())
            VibrationEffect.createOneShot(HapticPolicy.PULSE_MS, amplitude.coerceIn(1, 255))
        else
            VibrationEffect.createOneShot(HapticPolicy.PULSE_MS, VibrationEffect.DEFAULT_AMPLITUDE)
        v.vibrate(effect)
    }
}
