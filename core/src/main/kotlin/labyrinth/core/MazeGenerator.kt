package labyrinth.core

import kotlin.math.floor

/**
 * Генератор: случайный остов графа ячеек (поиск в глубину с возвратом, итеративный) →
 * совершенный лабиринт: между любыми двумя ячейками ровно один путь, недостижимых нет.
 * Вес тангенциальных шагов ([MazeSpec.tangentialBias]) даёт длинные кольцевые коридоры.
 * Центр — цель; старт — самая далёкая по дереву ячейка внешнего кольца.
 */
object MazeGenerator {

    fun sectorCounts(spec: MazeSpec): IntArray {
        val w = spec.ringWidthPx
        val minArc = spec.minArcPx
        val s = IntArray(spec.rings + 1)
        s[0] = 1
        s[1] = floor(TWO_PI * w / minArc).toInt()
        require(s[1] >= 3) { "Слишком крупный шарик/стенки для кольца 1 (секторов ${s[1]})" }
        for (i in 2..spec.rings) {
            val c = s[i - 1]
            val tooWide = TWO_PI * (i + 0.5) * w / c > spec.maxCellArcInRingWidths * w
            val canSplit = TWO_PI * i * w / (2 * c) >= minArc
            s[i] = if (tooWide && canSplit) 2 * c else c
        }
        return s
    }

    fun generate(spec: MazeSpec): Maze {
        val topo = Topology(sectorCounts(spec))
        val n = topo.cellCount
        val rng = SplitMix64(spec.seed)
        val visited = BooleanArray(n)
        val openNext = BooleanArray(n)
        val openIn = BooleanArray(n)

        val maxNb = maxOf(8, topo.sectors[1] + 1)
        val cand = IntArray(maxNb)
        val weight = DoubleArray(maxNb)
        val stack = IntArray(n)
        var sp = 0
        stack[sp++] = 0
        visited[0] = true

        while (sp > 0) {
            val cur = stack[sp - 1]
            var cnt = 0
            var total = 0.0
            for (nb in topo.neighbors(cur)) {
                if (visited[nb]) continue
                val wgt = if (topo.ringOf(nb) == topo.ringOf(cur)) spec.tangentialBias else 1.0
                cand[cnt] = nb; weight[cnt] = wgt; total += wgt; cnt++
            }
            if (cnt == 0) { sp--; continue }
            var pick = rng.nextDouble() * total
            var chosen = cnt - 1
            for (k in 0 until cnt) {
                pick -= weight[k]
                if (pick < 0.0) { chosen = k; break }
            }
            val nb = cand[chosen]
            carve(topo, openNext, openIn, cur, nb)
            visited[nb] = true
            stack[sp++] = nb
        }

        val w = spec.ringWidthPx
        return Maze(topo, w, spec.wallThicknessPx, openNext, openIn, goalRadius = 0.45 * w)
    }

    private fun carve(topo: Topology, openNext: BooleanArray, openIn: BooleanArray, a: Int, b: Int) {
        val ra = topo.ringOf(a)
        val rb = topo.ringOf(b)
        if (ra == rb) {
            if (topo.next(a) == b) openNext[a] = true else openNext[b] = true
        } else {
            openIn[if (rb > ra) b else a] = true
        }
    }
}
