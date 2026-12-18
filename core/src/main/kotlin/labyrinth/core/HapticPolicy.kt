package labyrinth.core

/**
 * Когда и насколько вибрировать при ударе шарика о стенку. Принцип — минимум: только сильные удары, самый слабый
 * отклик, который вообще чувствуется, пауза между импульсами (иначе скольжение вдоль стенки «жужжит»).
 *
 * Возвращает амплитуду 1…255 для одного короткого импульса или 0 — не вибрировать.
 * Сила 1…5 сдвигает диапазон амплитуд; в пределах порога…[MAX_SPEED] амплитуда растёт с силой удара.
 */
class HapticPolicy(
    var thresholdPxS: Double = 700.0,
    var strength: Int = 2,
    var cooldownMs: Long = 110,
) {
    private var lastPulseMs = Long.MIN_VALUE / 2

    fun onImpact(nowMs: Long, impactSpeed: Double): Int {
        if (impactSpeed < thresholdPxS) return 0
        if (nowMs - lastPulseMs < cooldownMs) return 0
        lastPulseMs = nowMs
        val s = strength.coerceIn(1, 5) - 1
        val t = ((impactSpeed - thresholdPxS) / (MAX_SPEED - thresholdPxS).coerceAtLeast(1.0)).coerceIn(0.0, 1.0)
        return (MIN_AMP[s] + (MAX_AMP[s] - MIN_AMP[s]) * t).toInt()
    }

    fun reset() { lastPulseMs = Long.MIN_VALUE / 2 }

    companion object {
        /** Скорость удара, при которой амплитуда достигает максимума своего диапазона (px/с). */
        const val MAX_SPEED = 2000.0
        /** Длительность импульса, мс: короче — часто вообще не ощущается на линейных моторах часов. */
        const val PULSE_MS = 10L
        private val MIN_AMP = intArrayOf(20, 30, 45, 65, 90)
        private val MAX_AMP = intArrayOf(45, 70, 100, 140, 200)
    }
}
