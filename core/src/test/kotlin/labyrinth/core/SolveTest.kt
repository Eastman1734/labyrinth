package labyrinth.core

import kotlin.math.*
import kotlin.test.*

/**
 * Автопилот ведёт шарик по решению лабиринта, управляя ТОЛЬКО наклоном (gx, gy) — как игрок.
 * Если автопилот проходит все лабиринты, физика не заклинивает на поворотах и в тупиках, а проходы проходимы.
 */
class PathFollower(private val maze: Maze, private val cfg: PhysicsConfig) {
    private val pts: List<DoubleArray> = buildWaypoints()
    private var idx = 0

    private fun buildWaypoints(): List<DoubleArray> {
        val w = maze.ringWidth
        val t = maze.topology
        val sol = maze.solution
        val list = ArrayList<DoubleArray>()
        fun addLine(x1: Double, y1: Double) {
            val last = list.last()
            val n = max(1, ceil(hypot(x1 - last[0], y1 - last[1]) / 4.0).toInt())
            val x0 = last[0]; val y0 = last[1]
            for (k in 1..n) list.add(doubleArrayOf(x0 + (x1 - x0) * k / n, y0 + (y1 - y0) * k / n))
        }
        list.add(doubleArrayOf(maze.cellCenterX(sol[0]), maze.cellCenterY(sol[0])))
        for (i in 0 until sol.size - 1) {
            val a = sol[i]; val b = sol[i + 1]
            val ra = t.ringOf(a); val rb = t.ringOf(b)
            if (ra == rb) {
                val rad = (ra + 0.5) * w
                val angA = maze.cellCenterAngle(a)
                var d = maze.cellCenterAngle(b) - angA
                while (d > PI) d -= TWO_PI
                while (d < -PI) d += TWO_PI
                val n = max(1, ceil(abs(d) * rad / 4.0).toInt())
                for (k in 1..n) { val ang = angA + d * k / n; list.add(doubleArrayOf(rad * cos(ang), rad * sin(ang))) }
            } else {
                val child = if (rb > ra) b else a
                val br = max(ra, rb) * w
                val ang = maze.cellCenterAngle(child)
                addLine(br * cos(ang), br * sin(ang))
                addLine(maze.cellCenterX(b), maze.cellCenterY(b))
            }
        }
        return list
    }

    /** Возвращает (gx, gy) в м/с²: ПД-регулятор на упреждающую точку пути. */
    fun control(x: Double, y: Double, vx: Double, vy: Double, out: DoubleArray) {
        var best = idx
        var bestD = Double.MAX_VALUE
        for (k in idx..min(idx + 10, pts.size - 1)) {
            val d = hypot(x - pts[k][0], y - pts[k][1])
            if (d < bestD) { bestD = d; best = k }
        }
        idx = best
        val tgt = pts[min(idx + LOOK, pts.size - 1)]
        val ax = KP * (tgt[0] - x) - KD * vx
        val ay = KP * (tgt[1] - y) - KD * vy
        var gx = ax / (cfg.rollFactor * cfg.pxPerMeter * cfg.gravityScale)
        var gy = ay / (cfg.rollFactor * cfg.pxPerMeter * cfg.gravityScale)
        val m = hypot(gx, gy)
        val maxTilt = STANDARD_GRAVITY * sin(Math.toRadians(30.0))
        if (m > maxTilt) { gx *= maxTilt / m; gy *= maxTilt / m }
        out[0] = gx; out[1] = gy
    }

    private companion object { const val LOOK = 3; const val KP = 400.0; const val KD = 40.0 }
}

class SolveTest {
    @Test fun autopilotSolvesEveryMazeByTiltOnly() = solveAll(1.0 / 240, listOf(5, 8, 10), 20)

    /** То же, но с реальным шагом приложения на часах: управление и физика раз в кадр 1/60 с. */
    @Test fun autopilotSolvesAtTheWatchFrameRate() = solveAll(1.0 / 60, listOf(6, 8, 10), 10)

    private fun solveAll(dt: Double, ringsList: List<Int>, seeds: Int) {
        var worst = 0.0
        var total = 0.0
        var runs = 0
        val failures = ArrayList<String>()
        for (rings in ringsList) for (seed in 1L..seeds.toLong()) {
            val spec = MazeSpec.proportional(rings, seed * 6151)
            val maze = MazeGenerator.generate(spec)
            val cfg = PhysicsConfig.forMaze(maze, spec.ballRadiusPx)
            val world = BallWorld(maze, cfg)
            val pilot = PathFollower(maze, cfg)
            val g = DoubleArray(2)
            var t = 0.0
            while (t < 180.0 && !world.reachedGoal) {
                pilot.control(world.x, world.y, world.vx, world.vy, g)
                world.step(dt, g[0], g[1])
                t += dt
            }
            if (!world.reachedGoal) failures.add("rings=$rings seed=${seed * 6151}: не дошёл за 180 с, ячейка ${maze.cellAt(world.x, world.y)}")
            else { worst = max(worst, t); total += t; runs++ }
        }
        println("SOLVE dt=1/${Math.round(1 / dt)}: решено $runs, среднее время ${"%.1f".format(total / max(1, runs))} с, худшее ${"%.1f".format(worst)} с")
        assertTrue(failures.isEmpty(), failures.joinToString("\n"))
    }

    /** Все 30 уровней каталога проходимы наклоном в тех же настройках, что и в игре (тяжесть 1.6, 60 Гц). */
    @Test fun autopilotSolvesEveryCatalogLevelWithGameSettings() {
        val failures = ArrayList<String>()
        var worst = 0.0
        for (def in LevelCatalog.levels) {
            val maze = MazeGenerator.generate(def.spec())
            val cfg = PhysicsConfig(ballRadius = def.spec().ballRadiusPx, pxPerMeter = 2.0 * maze.outerEdgeRadius / 0.09, gravityScale = 1.6)
            val world = BallWorld(maze, cfg)
            val pilot = PathFollower(maze, cfg)
            val g = DoubleArray(2)
            var t = 0.0
            while (t < 300.0 && !world.reachedGoal) {
                pilot.control(world.x, world.y, world.vx, world.vy, g)
                world.step(1.0 / 60, g[0], g[1]); t += 1.0 / 60
            }
            if (!world.reachedGoal) failures.add("уровень ${def.label}: не дошёл за 300 с") else worst = max(worst, t)
        }
        println("CATALOG SOLVE: проходимы ${LevelCatalog.COUNT - failures.size} из ${LevelCatalog.COUNT}, худшее время автопилота ${"%.0f".format(worst)} с")
        assertTrue(failures.isEmpty(), failures.joinToString("\n"))
    }
}
