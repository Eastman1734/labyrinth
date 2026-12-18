package labyrinth.core

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin

enum class TiltMode {
    /** Акселерометр: шарик реагирует и на наклон, и на рывки руки (как настоящая игрушка). */
    LIVE,
    /** TYPE_GRAVITY (фьюжн с гироскопом): только наклон, без реакции на встряску — спокойнее при ходьбе. */
    CALM,
}

/**
 * Превращает сырые показания датчиков Android в вход физики [BallWorld.step]. Чистый Kotlin, без Android.
 *
 * Конвенции датчиков Android: акселерометр И TYPE_GRAVITY на столе экраном вверх читают (0, 0, +9.81),
 * то есть вектор «вверх», а не вектор силы тяжести. Поэтому эффективная гравитация в плоскости экрана
 * равна −(x, y) показания: правая сторона вниз ⇒ x датчика < 0 ⇒ gx > 0 ⇒ шарик катится вправо.
 *
 * Выход (оси экрана: x вправо, y вверх; м/с²): [gx], [gy] после поворота дисплея, фильтра и вычитания нуля;
 * [omegaZ], [alphaZ] — угловая скорость и ускорение вокруг нормали к экрану (против часовой +).
 * Не потокобезопасен: вызывать из одного потока (или синхронизировать снаружи).
 */
class TiltInput(mode: TiltMode = TiltMode.LIVE) {
    var mode: TiltMode = mode
        set(value) {
            if (field != value) { field = value; needInit = true }
        }

    var gx: Double = 0.0; private set
    var gy: Double = 0.0; private set
    var omegaZ: Double = 0.0; private set
    var alphaZ: Double = 0.0; private set

    /**
     * Наклон для ЗРЕНИЯ (параллакс, подсветка): не зависит от режима игры и почти не реагирует на рывки.
     * Берётся из TYPE_GRAVITY (гироскоп, слитый с акселерометром), а если датчика нет — из акселерометра с большей постоянной времени.
     * Те же оси и тот же нуль, что у [gx]/[gy].
     */
    var viewGx: Double = 0.0; private set
    var viewGy: Double = 0.0; private set

    /**
     * Эффективное ускорение в плоскости экрана ТОЛЬКО по акселерометру (лёгкий фильтр), с тем же нулём. Нужно для пробуждения
     * из простоя: в простое приложение держит включённым один акселерометр, а гравитационный датчик и гироскоп выключены.
     */
    var accGx: Double = 0.0; private set
    var accGy: Double = 0.0; private set

    /** Пришёл ли хоть один отсчёт TYPE_GRAVITY (на часах без датчика режим CALM недоступен). */
    var gravitySensorSeen: Boolean = false; private set

    /** Текущий нуль наклона в осях экрана (м/с²). */
    var zeroX: Double = 0.0; private set
    var zeroY: Double = 0.0; private set

    private var rotation = 0 // Surface.ROTATION_0..3

    // последний сырой «эффективный» вектор по датчикам (оси экрана)
    private var accX = 0.0; private var accY = 0.0
    private var grvX = 0.0; private var grvY = 0.0

    private var fx = 0.0; private var fy = 0.0      // быстрый фильтр → выход
    private var sx = 0.0; private var sy = 0.0      // медленный фильтр → калибровка нуля
    private var needInit = true

    private var vfx = 0.0; private var vfy = 0.0    // фильтр «для зрения»
    private var lastViewNs = 0L
    private var afx = 0.0; private var afy = 0.0    // фильтр «только акселерометр»
    private var lastAccWakeNs = 0L

    private var lastAccNs = 0L
    private var lastGrvNs = 0L
    private var lastGyroNs = 0L
    private var wFiltered = 0.0
    private var wPrev = 0.0
    private var alphaFiltered = 0.0
    private var gyroInit = false

    /** Surface.ROTATION_0/90/180/270 → 0..3. Датчики не поворачиваются вместе с дисплеем — поворачиваем сами. */
    fun setDisplayRotation(rotation: Int) {
        val r = ((rotation % 4) + 4) % 4
        if (r != this.rotation) { this.rotation = r; needInit = true }
    }

    fun onAccelerometer(x: Double, y: Double, @Suppress("UNUSED_PARAMETER") z: Double, tNs: Long) {
        accX = -screenX(x, y); accY = -screenY(x, y)
        feedAccOnly(accX, accY, tNs)
        if (!gravitySensorSeen) feedView(accX, accY, tNs, TAU_VIEW_ACCEL)
        if (mode == TiltMode.LIVE) feed(accX, accY, tNs, ::lastAccSet, lastAccNs, TAU_LIVE)
        else lastAccNs = tNs
    }

    fun onGravity(x: Double, y: Double, @Suppress("UNUSED_PARAMETER") z: Double, tNs: Long) {
        gravitySensorSeen = true
        grvX = -screenX(x, y); grvY = -screenY(x, y)
        feedView(grvX, grvY, tNs, TAU_VIEW_GRAVITY)
        if (mode == TiltMode.CALM) feed(grvX, grvY, tNs, ::lastGrvSet, lastGrvNs, TAU_CALM)
        else lastGrvNs = tNs
    }

    /** Гироскоп: z — вращение вокруг нормали к экрану, от поворота дисплея не зависит. */
    fun onGyroscope(@Suppress("UNUSED_PARAMETER") x: Double, @Suppress("UNUSED_PARAMETER") y: Double, z: Double, tNs: Long) {
        val dt = (tNs - lastGyroNs) * 1e-9
        val first = !gyroInit || lastGyroNs == 0L || dt <= 0.0 || dt > MAX_GAP_S
        lastGyroNs = tNs
        if (first) {
            gyroInit = true
            wFiltered = z; wPrev = z; alphaFiltered = 0.0
        } else {
            wFiltered += (z - wFiltered) * (1.0 - exp(-dt / TAU_GYRO))
            val rawAlpha = (wFiltered - wPrev) / dt
            alphaFiltered += (rawAlpha - alphaFiltered) * (1.0 - exp(-dt / TAU_ALPHA))
            wPrev = wFiltered
        }
        omegaZ = wFiltered
        alphaZ = alphaFiltered.coerceIn(-MAX_ALPHA, MAX_ALPHA)
    }

    /**
     * Принять текущий наклон за нейтральный (рука не бывает горизонтальной).
     * Отказ (false) при наклоне круче ~40°: так калибруют по ошибке, когда часы стоят вертикально.
     */
    fun calibrateZero(): Boolean {
        if (needInit) return false
        if (hypot(sx, sy) > MAX_ZERO) return false
        zeroX = sx; zeroY = sy
        publish()
        return true
    }

    fun resetZero() { zeroX = 0.0; zeroY = 0.0; publish() }

    // ---- внутреннее ------------------------------------------------------------------------

    private fun lastAccSet(t: Long) { lastAccNs = t }
    private fun lastGrvSet(t: Long) { lastGrvNs = t }

    private fun feed(ex: Double, ey: Double, tNs: Long, setLast: (Long) -> Unit, lastNs: Long, tau: Double) {
        val dt = (tNs - lastNs) * 1e-9
        setLast(tNs)
        if (needInit || lastNs == 0L || dt <= 0.0 || dt > MAX_GAP_S) {
            fx = ex; fy = ey; sx = ex; sy = ey; needInit = false
        } else {
            val a = 1.0 - exp(-dt / tau)
            fx += (ex - fx) * a; fy += (ey - fy) * a
            val b = 1.0 - exp(-dt / TAU_ZERO)
            sx += (ex - sx) * b; sy += (ey - sy) * b
        }
        publish()
    }

    private fun publish() { gx = fx - zeroX; gy = fy - zeroY; viewGx = vfx - zeroX; viewGy = vfy - zeroY; accGx = afx - zeroX; accGy = afy - zeroY }

    private fun feedAccOnly(ex: Double, ey: Double, tNs: Long) {
        val dt = (tNs - lastAccWakeNs) * 1e-9
        val first = lastAccWakeNs == 0L || dt <= 0.0 || dt > MAX_GAP_S
        lastAccWakeNs = tNs
        if (first) { afx = ex; afy = ey } else { val a = 1.0 - exp(-dt / TAU_ACC_ONLY); afx += (ex - afx) * a; afy += (ey - afy) * a }
        accGx = afx - zeroX; accGy = afy - zeroY
    }

    private fun feedView(ex: Double, ey: Double, tNs: Long, tau: Double) {
        val dt = (tNs - lastViewNs) * 1e-9
        val first = lastViewNs == 0L || dt <= 0.0 || dt > MAX_GAP_S
        lastViewNs = tNs
        if (first || needInit) { vfx = ex; vfy = ey } else {
            val a = 1.0 - exp(-dt / tau)
            vfx += (ex - vfx) * a; vfy += (ey - vfy) * a
        }
        viewGx = vfx - zeroX; viewGy = vfy - zeroY
    }

    // Поворот вектора из осей устройства в оси экрана (семантика SensorManager.remapCoordinateSystem):
    // ROTATION_90: X' = Y, Y' = −X;  ROTATION_180: X' = −X, Y' = −Y;  ROTATION_270: X' = −Y, Y' = X.
    private fun screenX(x: Double, y: Double): Double = when (rotation) { 1 -> y; 2 -> -x; 3 -> -y; else -> x }
    private fun screenY(x: Double, y: Double): Double = when (rotation) { 1 -> -x; 2 -> -y; 3 -> x; else -> y }

    companion object {
        const val TAU_LIVE = 0.020   // с: акселерометр почти без запаздывания
        const val TAU_CALM = 0.050
        const val TAU_VIEW_GRAVITY = 0.060  // «для зрения» от TYPE_GRAVITY
        const val TAU_VIEW_ACCEL = 0.150    // «для зрения» от акселерометра (без датчика гравитации рывки надо гасить сильнее)
        const val TAU_ACC_ONLY = 0.030      // для пробуждения из простоя
        const val TAU_ZERO = 0.500   // медленный фильтр для калибровки нуля
        const val TAU_GYRO = 0.020
        const val TAU_ALPHA = 0.080
        const val MAX_GAP_S = 0.25   // пауза больше — считаем потоком заново (сон датчика, пауза активности)
        const val MAX_ALPHA = 200.0  // рад/с²
        val MAX_ZERO = STANDARD_GRAVITY * sin(Math.toRadians(40.0))
    }
}
