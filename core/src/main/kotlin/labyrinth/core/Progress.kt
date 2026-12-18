package labyrinth.core

/**
 * Лучшие времена по уровням (мс). Хранится строкой «индекс:мс,индекс:мс» — её сохраняет SharedPreferences.
 * Разбор терпим к мусору: битые записи пропускаются, а не роняют приложение.
 */
class Progress private constructor(private val best: MutableMap<Int, Int>) {
    constructor() : this(HashMap())

    fun bestMs(level: Int): Int? = best[level]

    /** Записывает результат; true, если это новый рекорд (или первое прохождение). */
    fun record(level: Int, ms: Int): Boolean {
        require(level in 0 until LevelCatalog.COUNT && ms > 0)
        val old = best[level]
        if (old != null && old <= ms) return false
        best[level] = ms
        return true
    }

    fun completedCount(): Int = best.size

    /** Первый непройденный уровень, а если все пройдены — последний. */
    fun nextUnfinished(): Int = (0 until LevelCatalog.COUNT).firstOrNull { it !in best } ?: (LevelCatalog.COUNT - 1)

    fun serialize(): String = best.entries.sortedBy { it.key }.joinToString(",") { "${it.key}:${it.value}" }

    fun clear() = best.clear()

    companion object {
        fun parse(text: String?): Progress {
            val m = HashMap<Int, Int>()
            if (!text.isNullOrBlank()) for (part in text.split(',')) {
                val kv = part.split(':')
                if (kv.size != 2) continue
                val k = kv[0].trim().toIntOrNull() ?: continue
                val v = kv[1].trim().toIntOrNull() ?: continue
                if (k in 0 until LevelCatalog.COUNT && v > 0) m[k] = v
            }
            return Progress(m)
        }

        /** 12 345 мс → «12.3 с» (единица — [unit], по умолчанию «с»); от минуты — «1:15.0» без единицы. */
        fun formatTime(ms: Int, unit: String = "с"): String {
            val tenths = (ms + 50) / 100
            val s = tenths / 10; val t = tenths % 10
            val sep = if (unit.length == 1 && unit[0].code < 0x2E80) " " else ""        // «12.3 с», но «12.3秒»
            return if (s < 60) "$s.$t$sep$unit" else "${s / 60}:${(s % 60).toString().padStart(2, '0')}.$t"
        }
    }
}
