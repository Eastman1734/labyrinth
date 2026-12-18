package labyrinth.core

import kotlin.test.*

class SuperModeTest {
    @Test fun levelsAreDeterministicAndDifferByNumberAndRun() {
        assertEquals(SuperMode.level(777L, 5), SuperMode.level(777L, 5))
        val seeds = (1..40).map { SuperMode.level(777L, it).seed }.toSet()
        assertTrue(seeds.size >= 39, "seed уровней повторяются: ${seeds.size}/40")
        assertTrue(SuperMode.level(1L, 3).seed != SuperMode.level(2L, 3).seed, "разные забеги — разные лабиринты")
    }

    @Test fun alwaysTheHardestTierAndRed() {
        for (n in 1..20) {
            val d = SuperMode.level(31L, n)
            assertTrue(d.isSuper); assertEquals(10, d.rings); assertEquals(1.0, d.difficulty, 0.0); assertEquals("∞$n", d.label)
            assertEquals(SuperMode.RINGS, d.spec().rings); assertTrue(d.bias in 1.5..3.5)
            assertTrue(DifficultyPalette.red(DifficultyPalette.wallTop(d.difficulty)) > 200)
        }
    }

    @Test fun mazesAreAsHardAsTheHardestCampaignLevels() {
        val lens = (1..30).map { MazeGenerator.generate(SuperMode.level(12345L, it).spec()).solution.size }
        val campaignHardest = LevelCatalog.levels.filter { it.tier == 5 }.map { MazeGenerator.generate(it.spec()).solution.size }
        assertTrue(lens.min() >= 150, "слишком короткий путь у ${lens.min()}")
        assertTrue(lens.average() >= campaignHardest.average(), "среднее ${lens.average()} против ${campaignHardest.average()} у 6-й ступени кампании")
    }

    @Test fun everyGeneratedMazeIsValid() {
        for (n in 1..25) {
            val m = MazeGenerator.generate(SuperMode.level(5L, n).spec())
            assertEquals(m.topology.cellCount - 1, m.openNext.count { it } + m.openIn.count { it }, "уровень $n не остов")
            assertTrue(m.distFromCenter.all { it >= 0 })
        }
    }

    @Test fun autopilotSolvesSuperLevelsWithGameSettings() {
        val failures = ArrayList<String>()
        for (n in listOf(1, 2, 3, 7, 12, 25)) {
            val def = SuperMode.level(2026L, n); val maze = MazeGenerator.generate(def.spec())
            val cfg = PhysicsConfig(ballRadius = def.spec().ballRadiusPx, pxPerMeter = 2.0 * maze.outerEdgeRadius / 0.09, gravityScale = 1.6)
            val w = BallWorld(maze, cfg); val pilot = PathFollower(maze, cfg); val g = DoubleArray(2)
            var t = 0.0
            while (t < 400.0 && !w.reachedGoal) { pilot.control(w.x, w.y, w.vx, w.vy, g); w.step(1.0 / 60, g[0], g[1]); t += 1.0 / 60 }
            if (!w.reachedGoal) failures.add("∞$n не пройден за 400 с")
        }
        assertTrue(failures.isEmpty(), failures.joinToString())
    }

    @Test fun campaignLevelsAreUnaffectedByTheNewFields() {
        val d = LevelCatalog.levels[7]
        assertFalse(d.isSuper); assertEquals(3.0, d.bias, 0.0); assertEquals(d.label, "2-3")
        assertEquals(d.index / 29.0, d.difficulty, 1e-12)
    }
}
