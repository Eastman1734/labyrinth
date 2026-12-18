package labyrinth.core

import kotlin.math.*
import kotlin.test.*

class TiltInputTest {
    private val g = STANDARD_GRAVITY
    private val dtNs = 10_000_000L // 100 Гц

    /** Скармливает один и тот же вектор акселерометра n раз; возвращает последнее время. */
    private fun feedAcc(t: TiltInput, x: Double, y: Double, z: Double, n: Int, t0: Long = dtNs): Long {
        var ts = t0
        repeat(n) { t.onAccelerometer(x, y, z, ts); ts += dtNs }
        return ts
    }

    private fun tiltedAcc(rollDeg: Double, pitchDeg: Double): Triple<Double, Double, Double> {
        // «вверх» в осях устройства: правая сторона вниз на roll ⇒ x<0; верхний край вниз на pitch ⇒ y<0
        val x = -g * sin(Math.toRadians(rollDeg))
        val y = -g * sin(Math.toRadians(pitchDeg))
        val z = sqrt(max(0.0, g * g - x * x - y * y))
        return Triple(x, y, z)
    }

    @Test fun flatWatchGivesZero() {
        val t = TiltInput(); feedAcc(t, 0.0, 0.0, g, 50)
        assertEquals(0.0, t.gx, 1e-9); assertEquals(0.0, t.gy, 1e-9)
    }

    @Test fun rightSideDownRollsRight_topEdgeDownRollsUp() {
        val t = TiltInput()
        val (x, y, z) = tiltedAcc(20.0, 0.0)
        feedAcc(t, x, y, z, 100)
        assertEquals(g * sin(Math.toRadians(20.0)), t.gx, 1e-6); assertEquals(0.0, t.gy, 1e-9)
        val u = TiltInput()
        val (x2, y2, z2) = tiltedAcc(0.0, 15.0)
        feedAcc(u, x2, y2, z2, 100)
        assertEquals(0.0, u.gx, 1e-9); assertTrue(u.gy > 0, "верхний край вниз ⇒ шарик к верху экрана, gy=${u.gy}")
    }

    @Test fun displayRotation180FlipsBothAxes() {
        val t = TiltInput(); t.setDisplayRotation(2)
        val (x, y, z) = tiltedAcc(20.0, 10.0)
        feedAcc(t, x, y, z, 100)
        assertEquals(-g * sin(Math.toRadians(20.0)), t.gx, 1e-6)
        assertEquals(-g * sin(Math.toRadians(10.0)), t.gy, 1e-6)
    }

    @Test fun displayRotation90And270Mapping() {
        val a = TiltInput(); a.setDisplayRotation(1); feedAcc(a, -3.0, 0.0, g, 100)   // датчик: x<0 (правый край вниз), экран повёрнут на 90°
        assertEquals(0.0, a.gx, 1e-9); assertEquals(-3.0, a.gy, 1e-9)                 // X'=Y, Y'=−X: эффективный вектор (+3, 0) устройства ложится на ось y экрана со знаком «−»
        val b = TiltInput(); b.setDisplayRotation(3); feedAcc(b, -3.0, 0.0, g, 100)
        assertEquals(0.0, b.gx, 1e-9); assertEquals(3.0, b.gy, 1e-9)
    }

    @Test fun lowPassStepResponseMatchesTimeConstant() {
        val t = TiltInput(); feedAcc(t, 0.0, 0.0, g, 10)
        // скачок: x датчика −5 (gx → +5). Через τ=20 мс (2 отсчёта по 10 мс) должно быть 1−e⁻¹ ≈ 63.2%
        var ts = 11L * dtNs
        repeat(2) { t.onAccelerometer(-5.0, 0.0, g, ts); ts += dtNs }
        assertEquals(5.0 * (1 - exp(-1.0)), t.gx, 0.01)
        repeat(100) { t.onAccelerometer(-5.0, 0.0, g, ts); ts += dtNs }
        assertEquals(5.0, t.gx, 1e-3)
    }

    @Test fun calmModeIgnoresShakeLiveModeFollowsIt() {
        val live = TiltInput(TiltMode.LIVE); val calm = TiltInput(TiltMode.CALM)
        var ts = dtNs
        var liveMin = Double.MAX_VALUE; var liveMax = -Double.MAX_VALUE
        var calmMin = Double.MAX_VALUE; var calmMax = -Double.MAX_VALUE
        repeat(300) { i ->
            val shake = if (i % 2 == 0) 8.0 else -8.0                       // рывки руки ±8 м/с² на частоте 50 Гц
            live.onAccelerometer(shake, 0.0, g, ts); calm.onAccelerometer(shake, 0.0, g, ts)
            live.onGravity(-2.0, 0.0, g, ts); calm.onGravity(-2.0, 0.0, g, ts)   // реальный наклон: gx = +2
            if (i >= 250) {
                liveMin = min(liveMin, live.gx); liveMax = max(liveMax, live.gx)
                calmMin = min(calmMin, calm.gx); calmMax = max(calmMax, calm.gx)
            }
            ts += dtNs
        }
        // CALM: ровно по гравитации, рывки не видны
        assertEquals(2.0, calmMin, 1e-6); assertEquals(2.0, calmMax, 1e-6)
        // LIVE: идёт за акселерометром, поэтому «дёргается» (размах заметно больше нуля) и не равен гравитации
        assertTrue(liveMax - liveMin > 2.0, "LIVE должен реагировать на рывки, размах=${liveMax - liveMin}")
        assertTrue(calm.gravitySensorSeen)
    }

    @Test fun modeSwitchReinitialisesWithoutJump() {
        val t = TiltInput(TiltMode.LIVE)
        var ts = dtNs
        repeat(100) { t.onAccelerometer(-4.0, 0.0, g, ts); t.onGravity(-4.0, 0.0, g, ts); ts += dtNs }
        t.mode = TiltMode.CALM
        t.onGravity(-4.0, 0.0, g, ts)
        assertEquals(4.0, t.gx, 1e-9)
    }

    @Test fun calibrationMakesCurrentTiltNeutral() {
        val t = TiltInput()
        val (x, y, z) = tiltedAcc(10.0, 8.0)
        var ts = feedAcc(t, x, y, z, 300)           // 3 с — медленный фильтр сошёлся
        assertTrue(t.calibrateZero())
        assertEquals(0.0, t.gx, 1e-9); assertEquals(0.0, t.gy, 1e-9)
        ts = feedAcc(t, x, y, z, 50, ts)
        assertEquals(0.0, t.gx, 1e-3)
        // дополнительные 5° вправо относительно нуля
        val (x2, y2, z2) = tiltedAcc(15.0, 8.0)
        feedAcc(t, x2, y2, z2, 100, ts)
        assertEquals(g * (sin(Math.toRadians(15.0)) - sin(Math.toRadians(10.0))), t.gx, 1e-3)
        t.resetZero()
        assertEquals(g * sin(Math.toRadians(15.0)), t.gx, 1e-3)
    }

    @Test fun calibrationRefusesSteepTiltAndBeforeAnyData() {
        val fresh = TiltInput(); assertFalse(fresh.calibrateZero())
        val t = TiltInput(); val (x, y, z) = tiltedAcc(55.0, 0.0)
        feedAcc(t, x, y, z, 300)
        assertFalse(t.calibrateZero(), "часы почти вертикально — нуль принимать нельзя")
        assertEquals(0.0, t.zeroX, 0.0)
    }

    @Test fun angularAccelerationFollowsGyroRamp() {
        val t = TiltInput()
        var ts = dtNs
        for (i in 0 until 300) { t.onGyroscope(0.0, 0.0, 10.0 * i * 0.01, ts); ts += dtNs }   // ω = 10·t ⇒ α = 10
        assertEquals(10.0, t.alphaZ, 0.5)
        assertEquals(10.0 * 299 * 0.01, t.omegaZ, 0.5)
    }

    @Test fun gyroSignIsPassedThroughForCounterclockwise() {
        val t = TiltInput(); var ts = dtNs
        repeat(100) { t.onGyroscope(0.0, 0.0, 3.0, ts); ts += dtNs }
        assertEquals(3.0, t.omegaZ, 1e-6); assertEquals(0.0, t.alphaZ, 1e-6)
    }

    @Test fun timestampGapReinitialisesFilter() {
        val t = TiltInput(); feedAcc(t, -2.0, 0.0, g, 100)
        t.onAccelerometer(-6.0, 0.0, g, 100L * dtNs + 5_000_000_000L)   // пауза 5 с
        assertEquals(6.0, t.gx, 1e-9)
    }

    @Test fun endToEnd_rightSideDownMovesBallRightAndLeftSideDownMovesItLeft() {
        val arena = Maze.arena(300.0, 4.0)
        val cfg = PhysicsConfig(ballRadius = 6.0, pxPerMeter = 5000.0)
        for (sign in listOf(+1.0, -1.0)) {
            val t = TiltInput(); val w = BallWorld(arena, cfg); w.reset(0.0, 0.0)
            val (x, y, z) = tiltedAcc(12.0 * sign, 0.0)
            var ts = dtNs
            repeat(240) { t.onAccelerometer(x, y, z, ts); ts += dtNs; w.step(1.0 / 100, t.gx, t.gy, t.omegaZ, t.alphaZ) }
            assertTrue(w.x * sign > 20.0, "sign=$sign x=${w.x}")
            assertEquals(0.0, w.y, 1e-6)
        }
    }
}
