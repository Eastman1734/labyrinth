package labyrinth.core

import kotlin.math.*
import kotlin.test.*

/**
 * Главная проверка физики: случайные «злые» входы (наклоны до 60°, встряски до 40 м/с², вращение),
 * шарик никогда не должен пройти сквозь стенку или покинуть лабиринт.
 * Инварианты проверяются на КАЖДОМ подшаге (а не раз в кадр):
 *  1) переход между ячейками возможен только по открытому проходу;
 *  2) вдавленность в стенку (по независимому оракулу) не больше допуска;
 *  3) скорость конечна и ≤ maxSpeed.
 */
class FuzzTest {
    @Test fun ballNeverCrossesWallsUnderRandomAbuse() {
        // 240 Гц — как в моих прежних прогонах; 60 Гц — реальный шаг приложения на часах
        for (frameDt in listOf(1.0 / 240, 1.0 / 60)) fuzz(frameDt)
    }

    private fun fuzz(frameDt: Double) {
        var worstGap = Double.MAX_VALUE
        var substeps = 0L
        var hardImpacts = 0L      // удары быстрее порога отскока (не «прижатие» к стенке)
        var veryHard = 0L         // удары > 800 px/с — тот самый режим, где возможно туннелирование
        var maxSpeed = 0.0
        for (rings in listOf(4, 8, 10, 12)) for (seed in 1L..8L) {
            val spec = MazeSpec.proportional(rings, seed * 7919)
            val maze = MazeGenerator.generate(spec)
            val cfg = PhysicsConfig.forMaze(maze, spec.ballRadiusPx)
            val world = BallWorld(maze, cfg)
            val rng = SplitMix64(seed * 31 + rings)
            var prevCell = maze.cellAt(world.x, world.y)
            val label = "rings=$rings seed=$seed"

            world.substepListener = {
                substeps++
                assertTrue(world.x.isFinite() && world.y.isFinite() && world.vx.isFinite() && world.vy.isFinite(), "$label: NaN/Inf")
                assertTrue(hypot(world.vx, world.vy) <= cfg.maxSpeed * 1.001, "$label: скорость выше maxSpeed")
                val cell = maze.cellAt(world.x, world.y)
                if (!maze.connected(prevCell, cell)) {
                    fail("$label: шарик прошёл сквозь стенку: ячейка $prevCell → $cell в (${world.x}, ${world.y})")
                }
                prevCell = cell
                val gap = Oracle.minGap(maze, world.x, world.y, spec.ballRadiusPx)
                if (gap < worstGap) worstGap = gap
                assertTrue(gap > -0.25, "$label: вдавлен в стенку на ${-gap} px в (${world.x}, ${world.y})")
            }

            val dt = frameDt
            var t = 0.0
            var next = 0.0
            var gx = 0.0; var gy = 0.0; var om = 0.0; var al = 0.0
            while (t < 40.0) {
                if (t >= next) {
                    next = t + rng.nextDouble(0.05, 0.5)
                    val burst = rng.nextDouble() < 0.3
                    val mag = if (burst) rng.nextDouble(5.0, 40.0) else rng.nextDouble(0.0, STANDARD_GRAVITY * sin(PI / 3))
                    val ang = rng.nextDouble(0.0, TWO_PI)
                    gx = mag * cos(ang); gy = mag * sin(ang)
                    om = rng.nextDouble(-10.0, 10.0); al = rng.nextDouble(-60.0, 60.0)
                }
                world.step(dt, gx, gy, om, al)
                if (world.lastImpactSpeed > cfg.restitutionThreshold) hardImpacts++
                if (world.lastImpactSpeed > 800.0) veryHard++
                maxSpeed = max(maxSpeed, hypot(world.vx, world.vy))
                t += dt
            }
        }
        println("FUZZ dt=1/${Math.round(1 / frameDt)}: подшагов=$substeps, жёстких ударов=$hardImpacts, ударов >800 px/с=$veryHard, " +
            "макс. скорость=${"%.0f".format(maxSpeed)} px/с, худший зазор до стенки=${"%.5f".format(worstGap)} px")
        // защита от пустого теста: фаззинг обязан реально бить шарик о стенки на большой скорости
        assertTrue(veryHard > 100, "фаззинг не добрался до опасного режима: hard=$hardImpacts veryHard=$veryHard")
    }

    @Test fun ballStartsInsideAndOutsideIsImpossibleEvenFromExtremeSpeed() {
        val spec = MazeSpec.proportional(8, 11)
        val maze = MazeGenerator.generate(spec)
        val cfg = PhysicsConfig.forMaze(maze, spec.ballRadiusPx)
        val world = BallWorld(maze, cfg)
        // выстрел максимальной скоростью во все стороны из каждой ячейки
        val rng = SplitMix64(5)
        for (id in 0 until maze.topology.cellCount) for (k in 0 until 6) {
            val ang = rng.nextDouble(0.0, TWO_PI)
            world.reset(maze.cellCenterX(id), maze.cellCenterY(id), cfg.maxSpeed * cos(ang), cfg.maxSpeed * sin(ang))
            var prev = id
            world.substepListener = {
                val c = maze.cellAt(world.x, world.y)
                if (!maze.connected(prev, c)) fail("выстрел из ячейки $id под ${ang}: сквозь стенку $prev → $c")
                prev = c
            }
            repeat(120) { world.step(1.0 / 240, 0.0, 0.0) }
            assertTrue(hypot(world.x, world.y) < maze.outerEdgeRadius, "шарик вылетел за лабиринт")
        }
    }
}
