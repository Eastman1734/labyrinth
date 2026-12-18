package dev.labyrinth.watch

import android.hardware.Sensor
import android.os.Process
import android.util.Log
import java.util.Locale

/**
 * Лёгкая телеметрия для замера энергопотребления: раз в [WINDOW_S] секунд пишет в лог строку `PERF …`
 * (её разбирает tools\measure.ps1). Считает только то, что приложение знает точно: кадры, шаги физики, события датчиков,
 * «пачки» событий (приближение к числу пробуждений процессора), долю времени с остановленными кадрами и загрузку процессора.
 * Числа форматируются через Locale.US — на часах с русской локалью запятая в десятичных дробях ломала бы разбор.
 */
class PerfProbe {
    private var winStartNs = 0L
    private var cpuStartMs = 0L
    private var frames = 0
    private var steps = 0
    private var acc = 0
    private var grv = 0
    private var gyr = 0
    private var bursts = 0
    private var lastEventNs = 0L
    private var idleSinceNs = 0L
    private var idleNs = 0L

    fun reset(nowNs: Long) {
        winStartNs = nowNs; cpuStartMs = Process.getElapsedCpuTime()
        frames = 0; steps = 0; acc = 0; grv = 0; gyr = 0; bursts = 0; lastEventNs = 0L
        idleNs = 0L; if (idleSinceNs != 0L) idleSinceNs = nowNs
    }

    fun frame() { frames++ }
    fun step() { steps++ }

    fun sensor(type: Int, nowNs: Long) {
        when (type) { Sensor.TYPE_ACCELEROMETER -> acc++; Sensor.TYPE_GRAVITY -> grv++; Sensor.TYPE_GYROSCOPE -> gyr++ }
        if (nowNs - lastEventNs > BURST_GAP_NS) bursts++
        lastEventNs = nowNs
    }

    fun setIdle(idle: Boolean, nowNs: Long) {
        if (idle && idleSinceNs == 0L) idleSinceNs = nowNs
        else if (!idle && idleSinceNs != 0L) { idleNs += nowNs - idleSinceNs; idleSinceNs = 0L }
    }

    /** Вызывать из кадра и из слушателя датчиков (в простое кадров нет, а датчики идут). */
    fun maybeLog(nowNs: Long, tag: String) {
        if (winStartNs == 0L) { reset(nowNs); return }
        val spanNs = nowNs - winStartNs
        if (spanNs < WINDOW_S * 1_000_000_000L) return
        val s = spanNs / 1e9
        val openIdle = if (idleSinceNs != 0L) nowNs - idleSinceNs else 0L
        val idlePct = 100.0 * (idleNs + openIdle) / spanNs
        val cpuPct = 100.0 * (Process.getElapsedCpuTime() - cpuStartMs) / (s * 1000.0)
        Log.i(TAG, String.format(Locale.US, "PERF win=%.1f fps=%.1f steps=%.1f acc=%.1f grv=%.1f gyr=%.1f bursts=%.1f idle=%.0f cpu=%.1f %s",
            s, frames / s, steps / s, acc / s, grv / s, gyr / s, bursts / s, idlePct, cpuPct, tag))
        reset(nowNs)
    }

    private companion object {
        const val TAG = "Labyrinth"
        const val WINDOW_S = 5.0
        const val BURST_GAP_NS = 4_000_000L
    }
}
