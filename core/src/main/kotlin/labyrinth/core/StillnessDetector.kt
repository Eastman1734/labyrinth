package labyrinth.core

import kotlin.math.hypot

/**
 * «Часы держат неподвижно»: вектор наклона остаётся в пределах [tolerance] (м/с²) от опорного не менее [windowS] секунд.
 * Нужен для автонуля в начале уровня: нейтральным принимается то положение, в котором игрок реально держит руку.
 */
class StillnessDetector(private val tolerance: Double = 0.15, private val windowS: Double = 0.6) {
    private var refX = 0.0
    private var refY = 0.0
    private var stillFor = 0.0
    private var primed = false

    fun update(dt: Double, gx: Double, gy: Double): Boolean {
        if (!primed || hypot(gx - refX, gy - refY) > tolerance) {
            refX = gx; refY = gy; stillFor = 0.0; primed = true
        } else {
            stillFor += dt
        }
        return stillFor >= windowS
    }

    fun reset() { primed = false; stillFor = 0.0 }
}
