package labyrinth.core

import kotlin.math.exp
import kotlin.math.abs

/**
 * Параллакс «2.5D»: при наклоне часов верх стенки (он выше пола) смещается относительно основания.
 *
 * Геометрия: смотрим на часы сверху, не поворачиваясь вместе с ними. Поверхность с нормалью, наклонённой на угол θ
 * в сторону «вниз по склону», выносит точку на высоте h над полом на h·tanθ ≈ h·sinθ по плоскости экрана — в ту же сторону,
 * куда катится шарик. sinθ = (эффективная гравитация в плоскости) / g, то есть тот же сигнал, что и у физики
 * (на часах — TYPE_GRAVITY, это гироскоп, слитый с акселерометром; сырой гироскоп даёт только скорость поворота и «уплывает»).
 *
 * Сглаживание — критически демпфированная пружина с точным решением на шаг: результат не зависит от частоты кадров,
 * перерегулирования нет, а когда наклон перестал меняться, система приходит в покой ([isSettled]) — кадры можно не рисовать.
 *
 * Оси как у ядра: x вправо, y ВВЕРХ.
 */
class Parallax(
    /** Частота пружины, рад/с: чем больше, тем резвее; ≈ 4.6/ω секунд до 99% (при 18 — около 0.26 с). */
    private val omega: Double = 18.0,
    /** Ограничение sinθ (≈30°): при крутых наклонах слои не разъезжаются дальше разумного. */
    private val maxSin: Double = 0.5,
) {
    /** Сглаженные sinθ по осям (положительное x — наклон вправо вниз). */
    var sx: Double = 0.0; private set
    var sy: Double = 0.0; private set
    private var vx = 0.0
    private var vy = 0.0

    /** tiltX, tiltY — эффективная гравитация в плоскости, м/с² (после нуля), как у [TiltInput.viewGx]/[TiltInput.viewGy]. */
    fun update(dt: Double, tiltX: Double, tiltY: Double) {
        require(dt > 0.0)
        val tx = (tiltX / STANDARD_GRAVITY).coerceIn(-maxSin, maxSin)
        val ty = (tiltY / STANDARD_GRAVITY).coerceIn(-maxSin, maxSin)
        val k = exp(-omega * dt)

        val ex = sx - tx
        val bx = vx + omega * ex
        sx = tx + (ex + bx * dt) * k
        vx = (vx - omega * bx * dt) * k

        val ey = sy - ty
        val by = vy + omega * ey
        sy = ty + (ey + by * dt) * k
        vy = (vy - omega * by * dt) * k
    }

    /** Смещение (в пикселях) точки на высоте [heightPx] над полом: dx вправо, dy ВВЕРХ (физические оси). */
    fun shiftX(heightPx: Double, gain: Double): Double = heightPx * gain * sx
    fun shiftY(heightPx: Double, gain: Double): Double = heightPx * gain * sy

    /** Пружина успокоилась: новые кадры для параллакса не нужны, пока наклон не изменится. */
    fun isSettled(tiltX: Double, tiltY: Double): Boolean {
        val tx = (tiltX / STANDARD_GRAVITY).coerceIn(-maxSin, maxSin)
        val ty = (tiltY / STANDARD_GRAVITY).coerceIn(-maxSin, maxSin)
        return abs(sx - tx) < 2e-4 && abs(sy - ty) < 2e-4 && abs(vx) < 2e-3 && abs(vy) < 2e-3
    }

    fun reset() { sx = 0.0; sy = 0.0; vx = 0.0; vy = 0.0 }
}
