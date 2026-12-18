package labyrinth.core

import kotlin.math.*
import kotlin.test.*

class MazeTest {
    private fun make(rings: Int, seed: Long) = MazeGenerator.generate(MazeSpec.proportional(rings, seed))

    @Test fun sameSeedGivesIdenticalMaze() {
        val a = make(8, 42); val b = make(8, 42)
        assertEquals(a.arcs, b.arcs)
        assertEquals(a.radials, b.radials)
        assertTrue(a.openNext.contentEquals(b.openNext) && a.openIn.contentEquals(b.openIn))
        assertEquals(a.startCell, b.startCell)
        assertTrue(a.solution.contentEquals(b.solution))
    }

    @Test fun differentSeedsGiveDifferentMazes() {
        val seen = HashSet<List<Boolean>>()
        for (s in 1L..50L) { val m = make(8, s); seen.add(m.openNext.toList() + m.openIn.toList()) }
        assertTrue(seen.size >= 49, "слишком много совпадений между seed: ${seen.size}/50")
    }

    @Test fun isPerfectMaze_spanningTree_everythingReachable() {
        for (rings in 1..14) for (seed in 1L..40L) {
            val m = make(rings, seed * 104729)
            val edges = m.openNext.count { it } + m.openIn.count { it }
            assertEquals(m.topology.cellCount - 1, edges, "rings=$rings seed=$seed: не остов (рёбер $edges)")
            assertTrue(m.distFromCenter.all { it >= 0 }, "rings=$rings seed=$seed: есть недостижимые ячейки")
        }
    }

    @Test fun startIsOnOuterRingAndFarthestFromCenter() {
        for (rings in 2..12) for (seed in 1L..20L) {
            val m = make(rings, seed)
            val t = m.topology
            assertEquals(rings, t.ringOf(m.startCell))
            val maxOuter = (0 until t.sectors[rings]).maxOf { m.distFromCenter[t.id(rings, it)] }
            assertEquals(maxOuter, m.distFromCenter[m.startCell])
        }
    }

    @Test fun solutionPathIsValid() {
        for (rings in 1..12) for (seed in 1L..20L) {
            val m = make(rings, seed)
            assertEquals(m.startCell, m.solution.first())
            assertEquals(0, m.solution.last())
            for (i in 0 until m.solution.size - 1) {
                assertTrue(m.connected(m.solution[i], m.solution[i + 1]), "разрыв в решении rings=$rings seed=$seed")
            }
            assertEquals(m.distFromCenter[m.startCell] + 1, m.solution.size)
        }
    }

    @Test fun passagesAreWideEnoughForTheBall() {
        for (rings in 1..14) {
            val spec = MazeSpec.proportional(rings, 1)
            val d = 2 * spec.ballRadiusPx
            val s = MazeGenerator.sectorCounts(spec)
            val w = spec.ringWidthPx
            assertTrue(spec.corridorWidthPx >= spec.minClearance * d - 1e-9, "rings=$rings радиальный проход уже запаса")
            for (i in 1..rings) {
                // свободная ширина ячейки по внутренней границе (самое узкое место ячейки)
                val clear = TWO_PI * i * w / s[i] - spec.wallThicknessPx
                assertTrue(clear >= spec.minClearance * d - 1e-9, "rings=$rings ring=$i тангенциальный проход ${"%.2f".format(clear)} < ${spec.minClearance}×шарик")
            }
            // внешний радиус влезает в экран
            val m = MazeGenerator.generate(spec)
            assertEquals(spec.outerRadiusPx, m.outerEdgeRadius, 1e-9)
        }
    }

    @Test fun wallsMatchPassages_noMissingNoExtra() {
        for (rings in listOf(1, 3, 8, 12)) for (seed in 1L..30L) {
            val m = make(rings, seed); val t = m.topology
            // 1) радиальные стенки ⇔ закрытые проходы «next»
            val expectedRadials = (1..rings).sumOf { r -> (0 until t.sectors[r]).count { !m.openNext[t.id(r, it)] } }
            assertEquals(expectedRadials, m.radials.size)
            // 2) дуги: середина внутренней границы каждой ячейки закрыта ⇔ нет прохода
            for (r in 1..rings) for (j in 0 until t.sectors[r]) {
                val ang = (j + 0.5) * TWO_PI / t.sectors[r]
                val covered = m.arcs.any { a ->
                    a.boundary == r && (a.isFull || (((ang - a.startAngle) % TWO_PI + TWO_PI) % TWO_PI) <= a.sweep)
                }
                assertEquals(!m.openIn[t.id(r, j)], covered, "rings=$rings seed=$seed ячейка ($r,$j): стенка не соответствует проходу")
            }
            // 3) внешняя стенка — полный круг
            assertTrue(m.arcs.any { it.boundary == rings + 1 && it.isFull })
        }
    }

    @Test fun cellAtAndCenterAreConsistent() {
        val m = make(8, 5)
        for (id in 0 until m.topology.cellCount) {
            assertEquals(id, m.cellAt(m.cellCenterX(id), m.cellCenterY(id)))
        }
    }

    @Test fun printSampleStats() {
        for (rings in listOf(6, 8, 10)) {
            val spec = MazeSpec.proportional(rings, 2026)
            val m = MazeGenerator.generate(spec)
            println("rings=$rings w=${"%.1f".format(spec.ringWidthPx)}px t=${"%.1f".format(spec.wallThicknessPx)} " +
                "ball r=${"%.1f".format(spec.ballRadiusPx)} sectors=${m.topology.sectors.toList()} " +
                "cells=${m.topology.cellCount} arcs=${m.arcs.size} radials=${m.radials.size} solution=${m.solution.size} cells")
        }
    }
}
