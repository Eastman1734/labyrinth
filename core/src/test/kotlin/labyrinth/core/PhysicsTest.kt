package labyrinth.core

import kotlin.math.*
import kotlin.test.*

class PhysicsTest {
    private val arena = Maze.arena(radiusPx = 500.0, wallThicknessPx = 4.0)
    private fun cfg(
        e: Double = 0.35, mu: Double = 0.15, rr: Double = 0.0, drag: Double = 0.0,
        ppm: Double = 5000.0, roll: Double = 5.0 / 7.0,
    ) = PhysicsConfig(ballRadius = 6.0, pxPerMeter = ppm, rollFactor = roll, restitution = e,
        wallFriction = mu, rollingResistance = rr, linearDrag = drag)

    @Test fun restsWithoutInput() {
        val w = BallWorld(arena, cfg()); w.reset(10.0, 5.0)
        repeat(480) { w.step(1.0 / 240, 0.0, 0.0) }
        assertEquals(10.0, w.x, 1e-12); assertEquals(5.0, w.y, 1e-12)
    }

    @Test fun constantTiltMatchesAnalyticRollingAcceleration() {
        // a = (5/7)·g·pxPerMeter; x(t) = x0 + a t²/2 (без трения и затухания)
        val w = BallWorld(arena, cfg()); w.reset(-300.0, 0.0)
        val g = 0.5
        val a = 5.0 / 7.0 * g * 5000.0
        val dt = 1.0 / 1000
        repeat(500) { w.step(dt, g, 0.0) }
        val expected = -300.0 + 0.5 * a * 0.5 * 0.5
        assertEquals(expected, w.x, 1.0, "x=${w.x} ожидалось $expected")
        assertEquals(0.0, w.y, 1e-9)
        assertEquals(a * 0.5, w.vx, 1.0)
    }

    @Test fun slidingPuckFactorIsOne() {
        val w = BallWorld(arena, cfg(roll = 1.0)); w.reset(0.0, 0.0)
        repeat(100) { w.step(1.0 / 1000, 0.0, 1.0) }
        assertEquals(1.0 * 5000.0 * 0.1, w.vy, 1.0)
    }

    @Test fun normalImpactUsesRestitution() {
        // малая арена (R=100): удар о стенку в точке (R − rc, 0) нормально, потери только на (1 − e)
        val small = Maze.arena(radiusPx = 100.0, wallThicknessPx = 4.0)
        val w = BallWorld(small, cfg(e = 0.5, mu = 0.0)); w.reset(0.0, 0.0, vx = 500.0)
        var impact = 0.0
        repeat(100) { w.step(1.0 / 240, 0.0, 0.0); impact = max(impact, w.lastImpactSpeed) }   // ≈0.42 с, удар около 0.18 с
        assertEquals(500.0, impact, 1.0, "скорость удара")
        assertEquals(-250.0, w.vx, 2.0, "после отскока vx=${w.vx}")
        assertEquals(0.0, w.vy, 1e-6)
    }

    @Test fun impactSpeedIsReportedWithinOneStep() {
        val w = BallWorld(arena, cfg(e = 0.5)); w.reset(480.0, 0.0, vx = 300.0)   // до стенки ≈6 px
        w.step(0.05, 0.0, 0.0)
        assertEquals(300.0, w.lastImpactSpeed, 1.0)
    }

    @Test fun lowSpeedContactDoesNotBounce() {
        val w = BallWorld(arena, cfg(e = 0.9, mu = 0.0)); w.reset(0.0, 0.0, vx = 30.0) // ниже порога отскока
        val rEdge = arena.outerWallRadius - w.contactRadius
        repeat(30 * 240) { w.step(1.0 / 240, 0.0, 0.0) }
        // долетел до стенки, остановился, не отскочил
        assertTrue(w.x > rEdge - 0.01 && w.vx.absoluteValue < 1e-9, "x=${w.x} vx=${w.vx}")
    }

    @Test fun neverGainsEnergyWithoutInput() {
        val rng = SplitMix64(99)
        repeat(20) {
            val w = BallWorld(arena, cfg(e = 0.35, mu = 0.2, drag = 0.0))
            w.reset(rng.nextDouble(-200.0, 200.0), rng.nextDouble(-200.0, 200.0),
                rng.nextDouble(-1500.0, 1500.0), rng.nextDouble(-1500.0, 1500.0))
            var prev = hypot(w.vx, w.vy)
            repeat(2400) {
                w.step(1.0 / 240, 0.0, 0.0)
                val s = hypot(w.vx, w.vy)
                assertTrue(s <= prev + 1e-6, "скорость выросла $prev → $s")
                prev = s
            }
        }
    }

    @Test fun pressedAgainstWallItRestsWithoutJitterOrPenetration() {
        val w = BallWorld(arena, cfg(rr = 0.012)); w.reset(0.0, 0.0)
        val rEdge = arena.outerWallRadius - w.contactRadius
        repeat(5 * 240) { w.step(1.0 / 240, 3.0, 0.0) }
        val x0 = w.x
        var maxDev = 0.0
        repeat(240) { w.step(1.0 / 240, 3.0, 0.0); maxDev = max(maxDev, abs(w.x - x0)) }
        assertTrue(hypot(w.x, w.y) <= rEdge + 1e-6, "вдавлен в стенку: ρ=${hypot(w.x, w.y)} > $rEdge")
        assertTrue(maxDev < 1e-3, "дребезг у стенки $maxDev px")
        assertTrue(Oracle.minGap(arena, w.x, w.y, 6.0) > -1e-6)
    }

    @Test fun smallTiltBelowRollingResistanceKeepsBallStill() {
        // порог: (5/7)·g·sinθ < μ_rr·g·(5/7)  ⇒  g_∥ < μ_rr·g
        val w = BallWorld(arena, cfg(rr = 0.012)); w.reset(0.0, 0.0)
        val below = 0.012 * STANDARD_GRAVITY * 0.8
        repeat(480) { w.step(1.0 / 240, below, 0.0) }
        assertEquals(0.0, w.x, 1e-9)
        val above = 0.012 * STANDARD_GRAVITY * 1.5
        repeat(480) { w.step(1.0 / 240, above, 0.0) }
        assertTrue(w.x > 1.0, "выше порога шарик должен покатиться, x=${w.x}")
    }

    @Test fun centrifugalAndCoriolisSigns() {
        val k = 5.0 / 7.0
        // центробежная: покоящийся шарик во вращающейся системе уходит от центра
        val a = BallWorld(arena, cfg()); a.reset(100.0, 0.0)
        a.step(1e-4, 0.0, 0.0, omegaZ = 2.0)
        assertEquals(k * 4.0 * 100.0 * 1e-4, a.vx, 1e-9)
        assertEquals(0.0, a.vy, 1e-9)
        // Кориолис: система вращается против часовой, шарик летит вдоль +x → отклоняется к −y (вправо по ходу)
        val b = BallWorld(arena, cfg()); b.reset(0.0, 0.0, vx = 100.0)
        b.step(1e-4, 0.0, 0.0, omegaZ = 2.0)
        assertEquals(-k * 2 * 2.0 * 100.0 * 1e-4, b.vy, 1e-6)
        // Эйлерова: угловое ускорение α>0 толкает шарик на (+y) при x>0: −α×r = α(y, −x)·… → ay = −α·x
        val c = BallWorld(arena, cfg()); c.reset(100.0, 0.0)
        c.step(1e-4, 0.0, 0.0, alphaZ = 10.0)
        assertEquals(-k * 10.0 * 100.0 * 1e-4, c.vy, 1e-9)
    }

    @Test fun inputIsClampedAgainstSensorGlitches() {
        val w = BallWorld(arena, cfg()); w.reset(0.0, 0.0)
        w.step(1e-3, 1e6, 0.0)
        val expected = 5.0 / 7.0 * 40.0 * 5000.0 * 1e-3
        assertEquals(expected, w.vx, 1e-6)
    }

    @Test fun goalIsDetectedOnlyInsideTheHole() {
        val m = MazeGenerator.generate(MazeSpec.proportional(8, 3))
        val spec = MazeSpec.proportional(8, 3)
        val w = BallWorld(m, PhysicsConfig.forMaze(m, spec.ballRadiusPx))
        w.step(1e-3, 0.0, 0.0); assertFalse(w.reachedGoal)
        w.reset(0.0, 0.0); w.step(1e-3, 0.0, 0.0); assertTrue(w.reachedGoal)
        w.reset(m.goalRadius * 1.2, 0.0); w.step(1e-3, 0.0, 0.0); assertFalse(w.reachedGoal)
    }

    // ---- «липкость» у круглой стенки, прижатие, тяжесть, частота кадров ---------------------------------

    private val bigArena = Maze.arena(radiusPx = 237.0, wallThicknessPx = 4.0)
    private fun feel(mu: Double = 0.05, gs: Double = 1.0) = PhysicsConfig(
        ballRadius = 16.59, pxPerMeter = 2 * 237.0 / 0.09, wallFriction = mu, gravityScale = gs)

    /** Ведём наклон по кругу (30°/с, наклон 25°); возвращаем среднее отставание шарика по углу, градусы. */
    private fun wallLagDeg(cfg: PhysicsConfig, dt: Double): Double {
        val w = BallWorld(bigArena, cfg)
        val g = STANDARD_GRAVITY * sin(Math.toRadians(25.0))
        val omega = Math.toRadians(30.0)
        var sum = 0.0; var n = 0
        for (i in 0 until (14.0 / dt).toInt()) {
            val t = i * dt; val a = omega * t
            w.step(dt, g * cos(a), g * sin(a))
            if (t > 3.0) {
                var d = Math.toDegrees(a - atan2(w.y, w.x)); d = ((d % 360) + 540) % 360 - 180
                sum += d; n++
            }
        }
        return sum / n
    }

    @Test fun ballFollowsTiltAroundTheWallWithinTheFrictionCone() {
        // Теория конуса трения: шарик отстаёт от направления наклона на ≈ atan(μ); сопротивление качению добавляет до ~2.5°
        for (mu in listOf(0.02, 0.05, 0.15)) {
            val lag = wallLagDeg(feel(mu), 1.0 / 60)
            val theory = Math.toDegrees(atan(mu))
            assertTrue(lag >= theory - 0.3 && lag <= theory + 2.5, "μ=$mu: отставание ${"%.2f".format(lag)}° вне [${"%.1f".format(theory)}; ${"%.1f".format(theory + 2.5)}]")
        }
        val a = wallLagDeg(feel(0.02), 1.0 / 60); val b = wallLagDeg(feel(0.05), 1.0 / 60); val c = wallLagDeg(feel(0.15), 1.0 / 60)
        assertTrue(a < b && b < c, "липкость должна расти с μ: $a $b $c")
        // умолчание не «липнет»: отставание заметно меньше, чем при прежнем μ=0.15
        assertTrue(b < 0.6 * c, "μ=0.05 должно давать отставание заметно меньше, чем μ=0.15: $b vs $c")
    }

    @Test fun wallLagDoesNotDependOnFrameRate() {
        val l60 = wallLagDeg(feel(0.05), 1.0 / 60)
        val l120 = wallLagDeg(feel(0.05), 1.0 / 120)
        val l240 = wallLagDeg(feel(0.05), 1.0 / 240)
        assertTrue(abs(l60 - l240) < 0.6 && abs(l120 - l240) < 0.6, "отставание зависит от dt: 60Гц=$l60 120Гц=$l120 240Гц=$l240")
    }

    @Test fun pressingAgainstTheWallIsNotReportedAsImpact() {
        for (gs in listOf(1.0, 2.0, 3.0)) for (dt in listOf(1.0 / 60, 1.0 / 240)) {
            val w = BallWorld(bigArena, feel(gs = gs)); w.reset(0.0, 0.0)
            val g = STANDARD_GRAVITY * sin(Math.toRadians(30.0))
            var reported = 0
            val frames = (3.0 / dt).toInt()
            for (i in 0 until frames) {
                w.step(dt, g, 0.0)
                if (i > frames / 2 && w.lastImpactSpeed > 0.0) reported++
            }
            assertEquals(0, reported, "прижатие принято за удар: gs=$gs dt=$dt, кадров с «ударом»: $reported")
        }
    }

    @Test fun realImpactIsStillReportedAndBounces() {
        val w = BallWorld(bigArena, feel(gs = 2.0).copy(restitution = 0.5, wallFriction = 0.0, rollingResistance = 0.0, linearDrag = 0.0)); w.reset(0.0, 0.0, vx = 600.0)
        var impact = 0.0
        var frames = 0
        while (impact == 0.0 && frames < 120) { w.step(1.0 / 60, 0.0, 0.0); impact = w.lastImpactSpeed; frames++ }   // до первого удара
        assertEquals(600.0, impact, 6.0)
        assertTrue(w.vx < -250.0 && w.vx > -310.0, "после отскока vx=${w.vx}")
    }

    @Test fun gravityScaleScalesAccelerationButNotTheTiltThreshold() {
        fun vxAfter(gs: Double): Double {
            val w = BallWorld(bigArena, feel(gs = gs).copy(rollingResistance = 0.0, linearDrag = 0.0)); w.reset(0.0, 0.0)
            repeat(30) { w.step(1.0 / 240, 1.0, 0.0) }
            return w.vx
        }
        assertEquals(2.0, vxAfter(2.0) / vxAfter(1.0), 1e-9)
        assertEquals(1.5, vxAfter(1.5) / vxAfter(1.0), 1e-9)
        // порог страгивания (μ_кач·g) от gs не зависит
        for (gs in listOf(1.0, 2.5)) {
            val w = BallWorld(bigArena, feel(gs = gs).copy(rollingResistance = 0.012)); w.reset(0.0, 0.0)
            repeat(480) { w.step(1.0 / 240, 0.012 * STANDARD_GRAVITY * 0.8, 0.0) }
            assertEquals(0.0, w.x, 1e-9, "gs=$gs: ниже порога шарик не должен трогаться")
            repeat(480) { w.step(1.0 / 240, 0.012 * STANDARD_GRAVITY * 1.5, 0.0) }
            assertTrue(w.x > 1.0, "gs=$gs: выше порога шарик должен катиться")
        }
    }

    @Test fun resultsDoNotDependOnFrameRate() {
        // шарик катится к стенке и скользит вдоль неё; позиции на 2.5 с при 60/120/240 Гц почти совпадают
        fun finalPos(dt: Double): Pair<Double, Double> {
            val w = BallWorld(bigArena, feel(gs = 1.5)); w.reset(0.0, 0.0)
            val g = STANDARD_GRAVITY * sin(Math.toRadians(20.0))
            repeat((2.5 / dt).toInt()) { w.step(dt, g * cos(Math.toRadians(30.0)), g * sin(Math.toRadians(30.0))) }
            return Pair(w.x, w.y)
        }
        val ref = finalPos(1.0 / 240)
        for (dt in listOf(1.0 / 120, 1.0 / 60, 1.0 / 30)) {
            val p = finalPos(dt)
            assertTrue(hypot(p.first - ref.first, p.second - ref.second) < 1.5, "dt=$dt: ${p} против ${ref}")
        }
    }

    @Test fun configCanBeChangedAtRuntime() {
        val w = BallWorld(bigArena, feel(gs = 1.0).copy(rollingResistance = 0.0, linearDrag = 0.0)); w.reset(0.0, 0.0)
        w.step(0.01, 1.0, 0.0); val v1 = w.vx
        w.reset(0.0, 0.0)
        w.config = w.config.copy(gravityScale = 3.0)
        w.step(0.01, 1.0, 0.0)
        assertEquals(3.0, w.vx / v1, 1e-9)
    }
}
