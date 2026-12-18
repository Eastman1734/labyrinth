package dev.labyrinth.watch

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import labyrinth.core.SensorProfile
import labyrinth.core.TiltInput

/**
 * Подписка на акселерометр, TYPE_GRAVITY и гироскоп; отсчёты уходят в [TiltInput] как есть
 * (вся логика знаков, фильтра и поворота экрана — в ядре, где она покрыта тестами).
 *
 * Частота: «полная» — 100 Гц как раньше; «эко» — 50 Гц с пакетной доставкой (события копятся в сенсорном хабе и приходят
 * пачкой не реже раза в кадр), так процессор просыпается не по каждому отсчёту, а вместе с кадром.
 * Слушатель на главном потоке (как и весь игровой цикл) — без синхронизации.
 */
class SensorHub(context: Context, private val tilt: TiltInput, private val probe: PerfProbe? = null) : SensorEventListener {
    private val sm = context.getSystemService(SensorManager::class.java)
    private val accel: Sensor? = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val gravity: Sensor? = sm.getDefaultSensor(Sensor.TYPE_GRAVITY)
    private val gyro: Sensor? = sm.getDefaultSensor(Sensor.TYPE_GYROSCOPE)

    val hasAccelerometer get() = accel != null
    val hasGravity get() = gravity != null
    val hasGyroscope get() = gyro != null

    /** true — профиль «эко» (50 Гц пакетами), false — 100 Гц без пакетов. Применяется при следующем [start]. */
    var eco = true

    /** Вызывается после каждого отсчёта, уже переданного в [TiltInput] (нужно, чтобы будить цикл кадров из простоя). */
    var onSample: (() -> Unit)? = null

    private var idleMode = false

    fun start() {
        idleMode = false
        registerActive()
    }

    private fun registerActive() {
        val period = if (eco) SensorProfile.ECO_PERIOD_US else SensorProfile.FULL_PERIOD_US
        val batch = if (eco) SensorProfile.ECO_BATCH_US else SensorProfile.FULL_BATCH_US
        val ok = listOf(accel, gravity, gyro).map { sensor -> sensor?.let { sm.registerListener(this, it, period, batch) } }
        if (!capabilitiesLogged) {
            capabilitiesLogged = true
            fun d(s: Sensor?) = if (s == null) "нет" else "minDelay=${s.minDelay}us fifoMax=${s.fifoMaxEventCount} fifoReserved=${s.fifoReservedEventCount} mode=${s.reportingMode} wake=${s.isWakeUpSensor}"
            android.util.Log.i("Labyrinth", "SENSORS requested=${period}us batch=${batch}us registered=$ok | acc[${d(accel)}] grv[${d(gravity)}] gyr[${d(gyro)}]")
        }
    }

    /**
     * Простой: кадры остановлены, остаётся ТОЛЬКО акселерометр (50 Гц, без пакетов) — для пробуждения. Гравитационный датчик
     * и гироскоп выключаются: по замеру на часах три датчика по 100 Гц давали 300 событий/с и ~28% ядра даже без единого кадра.
     */
    fun enterIdle() {
        if (idleMode) return
        idleMode = true
        sm.unregisterListener(this)
        accel?.let { sm.registerListener(this, it, SensorProfile.IDLE_PERIOD_US, 0) }
    }

    /** Возврат из простоя: снова все датчики по рабочему профилю. Первые отсчёты после паузы фильтры принимают «с нуля». */
    fun exitIdle() {
        if (!idleMode) return
        idleMode = false
        sm.unregisterListener(this)
        registerActive()
    }

    /** Обязательно вызывать в onPause и в меню: датчики — один из главных источников расхода. */
    fun stop() { idleMode = false; sm.unregisterListener(this) }

    private companion object { var capabilitiesLogged = false }

    override fun onSensorChanged(e: SensorEvent) {
        val v = e.values
        val t = e.timestamp
        when (e.sensor.type) {
            Sensor.TYPE_ACCELEROMETER -> tilt.onAccelerometer(v[0].toDouble(), v[1].toDouble(), v[2].toDouble(), t)
            Sensor.TYPE_GRAVITY -> tilt.onGravity(v[0].toDouble(), v[1].toDouble(), v[2].toDouble(), t)
            Sensor.TYPE_GYROSCOPE -> tilt.onGyroscope(v[0].toDouble(), v[1].toDouble(), v[2].toDouble(), t)
        }
        probe?.sensor(e.sensor.type, System.nanoTime())
        onSample?.invoke()
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
