package labyrinth.core

import kotlin.math.*

const val TWO_PI: Double = 2.0 * PI

/**
 * Дуговая стенка: осевая линия — дуга радиуса [radius] от [startAngle] на [sweep] радиан (против часовой),
 * толщина задаётся в Maze. Концы скруглены (капсула). Соседние закрытые ячейки одной границы слиты в одну дугу —
 * «швов» между коллинеарными кусками нет, фантомных столкновений на стыках не бывает.
 */
data class ArcWall(val boundary: Int, val radius: Double, val startAngle: Double, val sweep: Double) {
    val isFull: Boolean get() = sweep >= TWO_PI - 1e-9
    val sx: Double = radius * cos(startAngle)
    val sy: Double = radius * sin(startAngle)
    val ex: Double = radius * cos(startAngle + sweep)
    val ey: Double = radius * sin(startAngle + sweep)
}

/** Радиальная стенка: отрезок на луче [angle] от [innerRadius] до [outerRadius] (по осевой линии), концы скруглены. */
data class RadialWall(val ring: Int, val angle: Double, val innerRadius: Double, val outerRadius: Double) {
    val ux: Double = cos(angle)
    val uy: Double = sin(angle)
    val sx: Double = innerRadius * ux
    val sy: Double = innerRadius * uy
    val ex: Double = outerRadius * ux
    val ey: Double = outerRadius * uy
    val length: Double = outerRadius - innerRadius
}

/**
 * Готовый лабиринт: граф проходов + стенки-примитивы + старт/цель.
 * [openNext] [id] — проход между ячейкой id и следующим сектором того же кольца;
 * [openIn] [id] — проход между ячейкой id и её внутренним соседом (родителем).
 */
class Maze(
    val topology: Topology,
    val ringWidth: Double,
    val wallThickness: Double,
    val openNext: BooleanArray,
    val openIn: BooleanArray,
    /** Шарик, центр которого ближе этого радиуса к центру лабиринта, «упал в лунку». 0 — цели нет. */
    val goalRadius: Double,
) {
    val ringCount: Int = topology.rings
    /** Радиус осевой линии внешней стенки. */
    val outerWallRadius: Double = (ringCount + 1) * ringWidth
    /** Радиус внешнего края лабиринта (должен влезать в экран). */
    val outerEdgeRadius: Double = outerWallRadius + wallThickness / 2

    val arcs: List<ArcWall>
    val radials: List<RadialWall>
    /** Широкая фаза: дуги по номеру границы (k = 1..ringCount+1), радиальные стенки по номеру кольца (0..ringCount). */
    val arcsByBoundary: Array<Array<ArcWall>>
    val radialsByRing: Array<Array<RadialWall>>

    /** Расстояние (в проходах) от центра до каждой ячейки; −1 — недостижима. */
    val distFromCenter: IntArray
    /** Старт: ячейка внешнего кольца, дальше всех от центра по дереву. */
    val startCell: Int
    /** Путь от старта к центру (включительно). */
    val solution: IntArray
    val startX: Double
    val startY: Double

    init {
        require(openNext.size == topology.cellCount && openIn.size == topology.cellCount)
        val sectors = topology.sectors
        val arcList = ArrayList<ArcWall>()
        val radialList = ArrayList<RadialWall>()
        for (ring in 1..ringCount) {
            val c = sectors[ring]
            val delta = TWO_PI / c
            val closed = BooleanArray(c) { j -> !openIn[topology.id(ring, j)] }
            mergeClosedRuns(arcList, ring, ring * ringWidth, closed, delta)
            for (j in 0 until c) {
                if (!openNext[topology.id(ring, j)]) {
                    radialList.add(RadialWall(ring, ((j + 1) % c) * delta, ring * ringWidth, (ring + 1) * ringWidth))
                }
            }
        }
        arcList.add(ArcWall(ringCount + 1, outerWallRadius, 0.0, TWO_PI))
        arcs = arcList
        radials = radialList
        arcsByBoundary = Array(ringCount + 2) { k -> arcList.filter { it.boundary == k }.toTypedArray() }
        radialsByRing = Array(ringCount + 1) { r -> radialList.filter { it.ring == r }.toTypedArray() }

        // BFS от центра по открытым проходам
        val n = topology.cellCount
        val dist = IntArray(n) { -1 }
        val parent = IntArray(n) { -1 }
        val queue = IntArray(n)
        var qh = 0; var qt = 0
        dist[0] = 0; queue[qt++] = 0
        while (qh < qt) {
            val cur = queue[qh++]
            for (nb in openNeighbors(cur)) if (dist[nb] < 0) {
                dist[nb] = dist[cur] + 1; parent[nb] = cur; queue[qt++] = nb
            }
        }
        distFromCenter = dist
        var best = 0
        if (ringCount >= 1) {
            var bestD = -1
            for (j in 0 until sectors[ringCount]) {
                val id = topology.id(ringCount, j)
                if (dist[id] > bestD) { bestD = dist[id]; best = id }
            }
        }
        startCell = best
        val path = ArrayList<Int>()
        var cur = best
        while (cur != -1) { path.add(cur); cur = parent[cur] }
        solution = path.toIntArray()
        startX = cellCenterX(best)
        startY = cellCenterY(best)
    }

    /** Ячейки, соединённые с [id] открытым проходом. */
    fun openNeighbors(id: Int): IntArray {
        val out = ArrayList<Int>(5)
        if (topology.ringOf(id) >= 1) {
            if (openNext[id]) out.add(topology.next(id))
            val p = topology.prev(id)
            if (openNext[p]) out.add(p)
            if (openIn[id]) out.add(topology.parent(id))
        }
        for (ch in topology.children(id)) if (openIn[ch]) out.add(ch)
        return out.toIntArray()
    }

    fun connected(a: Int, b: Int): Boolean = a == b || openNeighbors(a).contains(b)

    /** Ячейка, в которой лежит точка (за пределами внешнего кольца — внешняя ячейка). */
    fun cellAt(x: Double, y: Double): Int {
        val ring = min((hypot(x, y) / ringWidth).toInt(), ringCount)
        if (ring == 0) return 0
        var phi = atan2(y, x)
        if (phi < 0) phi += TWO_PI
        val c = topology.sectors[ring]
        return topology.id(ring, min((phi / TWO_PI * c).toInt(), c - 1))
    }

    fun cellCenterAngle(id: Int): Double {
        val r = topology.ringOf(id)
        return (topology.sectorOf(id) + 0.5) * TWO_PI / topology.sectors[r]
    }

    fun cellCenterX(id: Int): Double =
        if (topology.ringOf(id) == 0) 0.0 else (topology.ringOf(id) + 0.5) * ringWidth * cos(cellCenterAngle(id))

    fun cellCenterY(id: Int): Double =
        if (topology.ringOf(id) == 0) 0.0 else (topology.ringOf(id) + 0.5) * ringWidth * sin(cellCenterAngle(id))

    companion object {
        /** Пустая круглая арена (одна внешняя стенка, цели нет) — для тестов физики. [radiusPx] — радиус осевой линии. */
        fun arena(radiusPx: Double, wallThicknessPx: Double): Maze =
            Maze(Topology(intArrayOf(1)), radiusPx, wallThicknessPx, BooleanArray(1), BooleanArray(1), goalRadius = 0.0)
    }
}

/** Склеивает подряд идущие закрытые ячейки границы в максимальные дуги (с учётом перехода через 2π). */
private fun mergeClosedRuns(out: MutableList<ArcWall>, boundary: Int, radius: Double, closed: BooleanArray, delta: Double) {
    val c = closed.size
    val firstOpen = closed.indexOfFirst { !it }
    if (firstOpen < 0) { out.add(ArcWall(boundary, radius, 0.0, TWO_PI)); return }
    var runStart = 0
    var runLen = 0
    for (k in 1..c) {
        val j = (firstOpen + k) % c
        if (closed[j]) {
            if (runLen == 0) runStart = j
            runLen++
        } else if (runLen > 0) {
            out.add(ArcWall(boundary, radius, runStart * delta, runLen * delta))
            runLen = 0
        }
    }
}
