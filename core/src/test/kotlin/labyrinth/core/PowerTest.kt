package labyrinth.core

import kotlin.math.*
import kotlin.test.*

class ActivityGateTest {
    private val dt = 1.0 / 60

    private fun frame(g: ActivityGate, speed: Double = 0.0, settled: Boolean = true, omega: Double = 0.0,
                      gx: Double = 1.0, gy: Double = 0.0, ax: Double = 1.0, ay: Double = 0.0) =
        g.onFrame(dt, speed, settled, omega, gx, gy, ax, ay)

    @Test fun neverIdleWhileTheBallMoves() {
        val g = ActivityGate()
        repeat(600) { assertFalse(frame(g, speed = 40.0)) }
    }

    @Test fun idleAfterAboutOneSecondOfStillness() {
        val g = ActivityGate(idleAfterS = 1.0)
        var frames = 0
        while (!frame(g) && frames < 1000) frames++
        assertTrue(frames in 58..66, "простой наступил через $frames кадров")
        assertTrue(g.idle)
    }

    @Test fun smallNoiseDoesNotPreventIdleOrWake() {
        val g = ActivityGate()
        val rng = SplitMix64(3)
        var frames = 0
        while (!frame(g, gx = 1.0 + rng.nextDouble(-0.04, 0.04), gy = rng.nextDouble(-0.04, 0.04)) && frames < 1000) frames++
        assertTrue(g.idle, "шум датчика ±0.04 м/с² не должен мешать простою")
        repeat(500) { assertFalse(g.shouldWake(0.0, 1.0 + rng.nextDouble(-0.04, 0.04), rng.nextDouble(-0.04, 0.04))) }
        assertTrue(g.idle)
    }

    @Test fun accelerometerChangeBeyondToleranceWakesAndNeedsAnotherSecondToIdle() {
        val g = ActivityGate(); repeat(90) { frame(g) }
        assertTrue(g.idle)
        assertFalse(g.shouldWake(0.0, 1.05, 0.0))                           // в допуске
        assertTrue(g.shouldWake(0.0, 1.20, 0.0))                            // 0.2 м/с² — разбудить
        assertFalse(g.idle)
        var frames = 0
        while (!frame(g, gx = 1.20, ax = 1.20) && frames < 1000) frames++
        assertTrue(frames in 58..66, "после пробуждения новый простой через $frames кадров")
    }

    @Test fun rotationWakesIfTheGyroIsOn() {
        val a = ActivityGate(); repeat(90) { frame(a) }
        assertTrue(a.shouldWake(0.5, 1.0, 0.0), "вращение")
    }

    @Test fun wakeIsDrivenByTheAccelerometerVectorEvenInCalmModeWhereTheInputIsFrozen() {
        // В простое гравитационный датчик выключен: «вход физики» (gx) в режиме CALM не обновляется, а акселерометр — живой.
        val g = ActivityGate(); repeat(90) { frame(g, gx = 2.0, gy = 0.0, ax = 2.0, ay = 0.0) }
        assertTrue(g.idle)
        assertTrue(g.shouldWake(0.0, 2.0 + 0.4, 0.0), "движение руки видно по акселерометру")
    }

    @Test fun slowDriftNeverReachesIdleAndUnsettledParallaxBlocksIt() {
        val g = ActivityGate()
        for (i in 0 until 600) assertFalse(frame(g, gx = 1.0 + i * 0.01 * dt * 20))        // дрейф 0.2 м/с² за секунду
        val p = ActivityGate()
        repeat(600) { assertFalse(frame(p, settled = false)) }
    }

    @Test fun wakeDoesNothingWhileAwake() {
        val g = ActivityGate(); assertFalse(g.shouldWake(5.0, 9.0, 9.0))
    }

    @Test fun skippingFramesInIdleDoesNotChangeTheBall_pressedAgainstTheWall() {
        // Эталон A считает физику каждый кадр; B пропускает кадры в простое и просыпается по входу. Результат должен совпасть.
        val arena = Maze.arena(radiusPx = 237.0, wallThicknessPx = 4.0)
        val cfg = PhysicsConfig(ballRadius = 16.59, pxPerMeter = 2 * 237.0 / 0.09, gravityScale = 1.6)
        val a = BallWorld(arena, cfg); val b = BallWorld(arena, cfg)
        a.reset(0.0, 0.0); b.reset(0.0, 0.0)
        val gate = ActivityGate(); val parallax = Parallax()
        val g = STANDARD_GRAVITY * sin(Math.toRadians(20.0))
        var skipped = 0
        val frames = 6 * 60
        for (k in 0 until frames) {
            val t = k * dt
            val gx = if (t < 4.0) g else 0.0
            val gy = if (t < 4.0) 0.0 else g
            a.step(dt, gx, gy)
            parallax.update(dt, gx, gy)
            if (gate.idle) {
                if (gate.shouldWake(0.0, gx, gy)) { b.step(dt, gx, gy) } else skipped++
            } else {
                b.step(dt, gx, gy)
                gate.onFrame(dt, hypot(b.vx, b.vy), parallax.isSettled(gx, gy), 0.0, gx, gy, gx, gy)
            }
        }
        assertTrue(skipped > 100, "пропущено только $skipped кадров — простой не наступил")
        assertEquals(a.x, b.x, 0.05, "x расходится"); assertEquals(a.y, b.y, 0.05, "y расходится")
        println("GATE: из $frames кадров физика пропущена в $skipped (${100 * skipped / frames}%), расхождение с эталоном ${"%.4f".format(hypot(a.x - b.x, a.y - b.y))} px")
    }
}

class DisplayPowerTest {
    @Test fun pixelCostBasics() {
        assertEquals(1.0, DisplayPower.pixelCost(0xFFFFFFFF.toInt()), 1e-9); assertEquals(0.0, DisplayPower.pixelCost(0xFF000000.toInt()), 1e-12)
        assertTrue(DisplayPower.pixelCost(0xFF0000FF.toInt()) > DisplayPower.pixelCost(0xFFFF0000.toInt()), "синий дороже красного")
        assertTrue(DisplayPower.pixelCost(0xFF808080.toInt()) < 0.25, "середина серого дешевле, чем кажется (гамма)")
    }

    @Test fun dimReducesCostMonotonically() {
        val c = 0xFFBCD3E3.toInt(); var prev = Double.MAX_VALUE
        for (f in listOf(1.0, 0.8, 0.6, 0.4, 0.2, 0.0)) { val v = DisplayPower.pixelCost(DifficultyPalette.dim(c, f)); assertTrue(v < prev || f == 1.0); prev = v }
        assertEquals(0xFF000000.toInt(), DifficultyPalette.dim(c, 0.0)); assertEquals(c, DifficultyPalette.dim(c, 1.0))
    }

    @Test fun mazeIndexBehaves() {
        val easy = LevelCatalog.byIndex(0); val hard = LevelCatalog.byIndex(29)
        val me = MazeGenerator.generate(easy.spec()); val mh = MazeGenerator.generate(hard.spec())
        val ie = DisplayPower.mazeIndex(me, DifficultyPalette.wallTop(easy.difficulty)); val ih = DisplayPower.mazeIndex(mh, DifficultyPalette.wallTop(hard.difficulty))
        assertTrue(ie in 0.0..1.0 && ih in 0.0..1.0)
        assertTrue(ih < ie, "красный сложный уровень должен быть дешевле для OLED, чем бледно-голубой лёгкий: $ih vs $ie")
        val dimmed = DisplayPower.mazeIndex(me, DifficultyPalette.dim(DifficultyPalette.wallTop(easy.difficulty), 0.6))
        assertTrue(dimmed < 0.5 * ie, "яркость 60% должна давать больше чем двукратную экономию: $dimmed vs $ie")
        val wallPct = DisplayPower.wallArea(me) / (PI * 240 * 240)
        assertTrue(wallPct in 0.05..0.40, "доля стен $wallPct")
    }

    @Test fun sensorProfilesAreSane() {
        assertTrue(SensorProfile.ECO_PERIOD_US >= 2 * SensorProfile.FULL_PERIOD_US)
        assertTrue(SensorProfile.ECO_BATCH_US in 1..20_000)
        assertTrue(SensorProfile.IDLE_PERIOD_US in SensorProfile.FULL_PERIOD_US..50_000, "в простое — не реже 20 Гц, чтобы пробуждение не запаздывало заметно")
    }
}
