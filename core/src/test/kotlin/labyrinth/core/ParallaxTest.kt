package labyrinth.core

import kotlin.math.*
import kotlin.test.*

class ParallaxTest {
    private val g = STANDARD_GRAVITY

    private fun settle(p: Parallax, tx: Double, ty: Double, seconds: Double = 2.0, dt: Double = 1.0 / 60) {
        repeat((seconds / dt).toInt()) { p.update(dt, tx, ty) }
    }

    @Test fun restAtZeroTiltMeansNoShift() {
        val p = Parallax(); settle(p, 0.0, 0.0)
        assertEquals(0.0, p.shiftX(12.0, 1.8), 1e-12); assertEquals(0.0, p.shiftY(12.0, 1.8), 1e-12)
    }

    @Test fun wallTopsLeanDownhillAndScaleWithHeight() {
        // правая сторона вниз (gx > 0): верх стенки уезжает вправо; верхний край вниз (gy > 0): вверх по экрану
        val p = Parallax(); settle(p, g * sin(Math.toRadians(20.0)), g * sin(Math.toRadians(10.0)))
        val dx6 = p.shiftX(6.0, 1.0); val dx12 = p.shiftX(12.0, 1.0)
        assertTrue(dx6 > 0 && p.shiftY(6.0, 1.0) > 0)
        assertEquals(2.0, dx12 / dx6, 1e-9)                                   // выше — больше сдвиг
        assertEquals(12.0 * sin(Math.toRadians(20.0)), dx12, 1e-3)            // h·sinθ при gain=1
        assertEquals(12.0 * sin(Math.toRadians(10.0)), p.shiftY(12.0, 1.0), 1e-3)
        assertEquals(0.0, p.shiftX(0.0, 5.0), 0.0)                            // пол не двигается
    }

    @Test fun gainScalesLinearly() {
        val p = Parallax(); settle(p, 3.0, -2.0)
        assertEquals(3.0, p.shiftX(10.0, 1.5) / p.shiftX(10.0, 0.5), 1e-9)
        assertTrue(p.shiftY(10.0, 1.0) < 0)
    }

    @Test fun steepTiltIsClamped() {
        val p = Parallax(); settle(p, 100.0, 0.0)
        assertEquals(0.5, p.sx, 1e-6)   // умолчание: ≈30°
    }

    @Test fun criticallyDampedNoOvershootAndSettlesFast() {
        val p = Parallax(omega = 18.0)
        var maxS = 0.0
        var t99 = -1.0
        val target = 0.3
        for (i in 1..120) {
            p.update(1.0 / 60, g * target, 0.0)
            maxS = max(maxS, p.sx)
            if (t99 < 0 && p.sx >= 0.99 * target) t99 = i / 60.0
        }
        assertTrue(maxS <= target + 1e-9, "перерегулирование: $maxS")
        assertTrue(t99 in 0.1..0.4, "99% за $t99 с")        // ≈ 6.64/ω ≈ 0.37 с для 99% критически демпфированной
    }

    @Test fun exactStepIsFrameRateIndependent() {
        fun run(dt: Double): Double {
            val p = Parallax(); var t = 0.0
            // наклон меняется ступенями по времени, а не по кадрам
            while (t < 1.0 - 1e-9) { val tiltTarget = if (t < 0.4) 4.0 else -2.0; p.update(dt, tiltTarget, 0.0); t += dt }
            return p.sx
        }
        val ref = run(1.0 / 960)
        for (dt in listOf(1.0 / 240, 1.0 / 120, 1.0 / 60)) assertEquals(ref, run(dt), 2e-3, "dt=$dt")
    }

    @Test fun settleDetectionStopsFramesWhenTiltStops() {
        val p = Parallax(); val tx = 2.5
        var frames = 0
        while (!p.isSettled(tx, 0.0) && frames < 1000) { p.update(1.0 / 60, tx, 0.0); frames++ }
        assertTrue(frames in 30..120, "успокоение за $frames кадров")
        assertEquals(tx / g, p.sx, 3e-4)
        // и снова просыпается при смене наклона
        assertFalse(p.isSettled(-2.5, 0.0))
    }

    @Test fun resetClearsState() {
        val p = Parallax(); settle(p, 5.0, 5.0); p.reset()
        assertEquals(0.0, p.sx, 0.0); assertEquals(0.0, p.sy, 0.0)
    }
}

class StillnessDetectorTest {
    @Test fun becomesStillAfterWindowAndResetsOnMotion() {
        val d = StillnessDetector(tolerance = 0.15, windowS = 0.6)
        var still = false
        repeat(30) { still = d.update(1.0 / 60, 1.0, 0.5) }                        // 0.5 с — рано
        assertFalse(still)
        repeat(10) { still = d.update(1.0 / 60, 1.02, 0.49) }                      // шум в пределах допуска; всего 0.67 с
        assertTrue(still)
        still = d.update(1.0 / 60, 2.0, 0.5)                                       // рывок — счёт заново
        assertFalse(still)
    }

    @Test fun slowDriftBeyondToleranceIsNotStill() {
        val d = StillnessDetector(tolerance = 0.15, windowS = 0.6)
        var still = false
        for (i in 0 until 120) still = d.update(1.0 / 60, i * 0.01, 0.0)           // 0.6 м/с² за 2 с — дрейфует
        assertFalse(still, "медленный дрейф не должен считаться покоем")
    }
}

class TiltViewOutputTest {
    private val g = STANDARD_GRAVITY
    private val dtNs = 10_000_000L

    @Test fun viewTiltFollowsGravitySensorNotTheShake() {
        for (mode in TiltMode.values()) {
            val t = TiltInput(mode); var ts = dtNs
            var vMin = Double.MAX_VALUE; var vMax = -Double.MAX_VALUE
            repeat(400) { i ->
                val shake = if (i % 2 == 0) 8.0 else -8.0
                t.onAccelerometer(shake - 2.0, 0.0, g, ts)      // рывки вокруг наклона gx=+2
                t.onGravity(-2.0, 0.0, g, ts)
                if (i >= 300) { vMin = min(vMin, t.viewGx); vMax = max(vMax, t.viewGx) }
                ts += dtNs
            }
            assertEquals(2.0, vMin, 1e-3, "mode=$mode"); assertEquals(2.0, vMax, 1e-3, "mode=$mode")
        }
    }

    @Test fun withoutGravitySensorViewUsesHeavilySmoothedAccelerometer() {
        val t = TiltInput(TiltMode.LIVE); var ts = dtNs
        var vMin = Double.MAX_VALUE; var vMax = -Double.MAX_VALUE
        repeat(400) { i ->
            val shake = if (i % 2 == 0) 8.0 else -8.0
            t.onAccelerometer(-2.0 + shake, 0.0, g, ts)          // гравитационного датчика нет вовсе
            if (i >= 300) { vMin = min(vMin, t.viewGx); vMax = max(vMax, t.viewGx) }
            ts += dtNs
        }
        assertTrue(!t.gravitySensorSeen)
        assertTrue(vMax - vMin < 0.8, "для зрения рывки должны гаситься сильнее, размах ${vMax - vMin}")
        assertEquals(2.0, (vMax + vMin) / 2, 0.3)
    }

    @Test fun viewSharesTheZeroWithPhysics() {
        val t = TiltInput(); var ts = dtNs                                // как в приложении: идут оба потока
        repeat(300) { t.onAccelerometer(-1.5, 0.0, g, ts); t.onGravity(-1.5, 0.0, g, ts); ts += dtNs }   // gx = +1.5
        assertEquals(1.5, t.viewGx, 1e-3)
        assertTrue(t.calibrateZero())
        assertEquals(0.0, t.viewGx, 1e-3); assertEquals(0.0, t.gx, 1e-3)
        repeat(300) { t.onAccelerometer(-3.5, 0.0, g, ts); t.onGravity(-3.5, 0.0, g, ts); ts += dtNs }
        assertEquals(2.0, t.viewGx, 1e-2); assertEquals(2.0, t.gx, 1e-2)
    }

    @Test fun accelerometerOnlyVectorWorksWithoutGravityAndGyro() {
        val t = TiltInput(TiltMode.CALM); var ts = dtNs
        repeat(300) { t.onAccelerometer(-2.0, 0.0, g, ts); t.onGravity(-2.0, 0.0, g, ts); ts += dtNs }
        assertEquals(2.0, t.accGx, 1e-2)
        // гравитационный датчик «выключили» (нет событий), акселерометр дальше шлёт новый наклон
        repeat(300) { t.onAccelerometer(-3.0, 0.0, g, ts); ts += dtNs }
        assertEquals(3.0, t.accGx, 1e-2, "акселерометрный вектор следует за рукой")
        assertEquals(2.0, t.gx, 1e-2, "режим CALM без гравитационного датчика «заморожен» — поэтому будить нужно по accGx")
    }
}
