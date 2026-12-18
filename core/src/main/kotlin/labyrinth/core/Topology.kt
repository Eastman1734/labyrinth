package labyrinth.core

/**
 * Граф ячеек круглого лабиринта. Кольцо 0 — центральный диск (одна ячейка, цель).
 * Кольцо i ≥ 1 состоит из sectors[i] секторов; sectors[i] равно sectors[i-1] или удвоенному
 * (так внешняя ячейка опирается ровно на одну внутреннюю — «родителя»). Для кольца 1 родитель — центр.
 * Идентификатор ячейки: offset[ring] + индекс сектора (угол растёт против часовой).
 */
class Topology(val sectors: IntArray) {
    init {
        require(sectors.isNotEmpty() && sectors[0] == 1) { "sectors[0] must be 1 (center)" }
        for (i in 1 until sectors.size) {
            require(sectors[i] >= 3) { "ring $i has < 3 sectors" }
            if (i >= 2) require(sectors[i] == sectors[i - 1] || sectors[i] == 2 * sectors[i - 1]) {
                "ring $i: sector count must equal or double the previous ring"
            }
        }
    }

    val rings: Int = sectors.size - 1
    val offset = IntArray(sectors.size)
    val cellCount: Int
    private val cellRing: IntArray

    init {
        var o = 0
        for (r in sectors.indices) { offset[r] = o; o += sectors[r] }
        cellCount = o
        cellRing = IntArray(o)
        for (r in sectors.indices) for (j in 0 until sectors[r]) cellRing[offset[r] + j] = r
    }

    fun id(ring: Int, sector: Int): Int = offset[ring] + sector
    fun ringOf(id: Int): Int = cellRing[id]
    fun sectorOf(id: Int): Int = id - offset[cellRing[id]]

    /** Следующий сектор того же кольца (против часовой). Только для ring ≥ 1. */
    fun next(id: Int): Int {
        val r = cellRing[id]; val c = sectors[r]
        return offset[r] + (id - offset[r] + 1) % c
    }

    fun prev(id: Int): Int {
        val r = cellRing[id]; val c = sectors[r]
        return offset[r] + (id - offset[r] + c - 1) % c
    }

    /** Внутренний сосед: для кольца 1 — центр (0), для центра — −1. */
    fun parent(id: Int): Int {
        val r = cellRing[id]
        if (r == 0) return -1
        if (r == 1) return 0
        val j = id - offset[r]
        return if (sectors[r] == sectors[r - 1]) offset[r - 1] + j else offset[r - 1] + j / 2
    }

    fun children(id: Int): IntArray {
        val r = cellRing[id]
        if (r == rings) return EMPTY
        if (r == 0) return IntArray(sectors[1]) { offset[1] + it }
        val j = id - offset[r]
        return if (sectors[r + 1] == sectors[r]) intArrayOf(offset[r + 1] + j)
        else intArrayOf(offset[r + 1] + 2 * j, offset[r + 1] + 2 * j + 1)
    }

    /** Все геометрические соседи (независимо от стен). */
    fun neighbors(id: Int): IntArray {
        val r = cellRing[id]
        val ch = children(id)
        if (r == 0) return ch
        val out = IntArray(3 + ch.size)
        out[0] = prev(id); out[1] = next(id); out[2] = parent(id)
        for (k in ch.indices) out[3 + k] = ch[k]
        return out
    }

    private companion object { val EMPTY = IntArray(0) }
}
