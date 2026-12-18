package labyrinth.core

import kotlin.math.abs
import kotlin.math.hypot

/**
 * Когда можно остановить цикл кадров: на экране ничего не меняется, и значит, перерисовывать нечего.
 *
 * «Покой» = шарик стоит (скорость ≈ 0), параллакс успокоился, вращения нет и вектор наклона держится постоянным
 * (в пределах [inputTolerance] от опорного значения) не менее [idleAfterS] секунд. Критерий — именно неподвижность,
 * а не «наклон меньше порога»: шарик, прижатый наклоном к стенке, тоже стоит, и пропуск кадров ему не мешает.
 *
 * Пробуждение — из слушателя датчиков ([shouldWake]): наклон ушёл от опорного больше чем на [inputTolerance],
 * появилось вращение или сместился «зрительный» наклон (параллакс). Пока кадры остановлены, физика не считается:
 * это точно, потому что при постоянном входе неподвижный шарик остаётся неподвижным (проверено тестом).
 */
class ActivityGate(
    private val idleAfterS: Double = 1.0,
    private val inputTolerance: Double = 0.10,   // м/с² ≈ 0.6° наклона
    private val omegaLimit: Double = 0.25,       // рад/с
) {
    var idle: Boolean = false; private set
    private var quietFor = 0.0
    private var refGx = 0.0
    private var refGy = 0.0
    private var refAx = 0.0
    private var refAy = 0.0
    private var primed = false

    /**
     * Вызывается каждый кадр. [gx], [gy] — вход физики (по режиму LIVE/CALM); [accGx], [accGy] — то же только по
     * акселерометру: в простое остаётся включён лишь он, и будить цикл можно только по нему.
     * Возвращает true, если цикл кадров пора остановить.
     */
    fun onFrame(dt: Double, ballSpeedPxS: Double, parallaxSettled: Boolean, omegaZ: Double,
                gx: Double, gy: Double, accGx: Double, accGy: Double): Boolean {
        if (idle) return true
        val still = ballSpeedPxS < 1.0 && parallaxSettled && abs(omegaZ) < omegaLimit
        val steady = primed && hypot(gx - refGx, gy - refGy) <= inputTolerance
        if (still && steady) quietFor += dt
        else {
            quietFor = 0.0
            refGx = gx; refGy = gy; primed = true                 // новый опорный наклон — отсчёт покоя заново
        }
        if (quietFor >= idleAfterS) { idle = true; refAx = accGx; refAy = accGy }
        return idle
    }

    /**
     * Вызывается из слушателя датчиков, пока кадры остановлены. true — разбудить цикл кадров.
     * В простое включён только акселерометр, поэтому условие одно: его вектор ушёл от опорного больше чем на допуск.
     * ([omegaZ] учитывается, если гироскоп всё-таки включён; в простое он выключен и равен 0.)
     */
    fun shouldWake(omegaZ: Double, accGx: Double, accGy: Double): Boolean {
        if (!idle) return false
        val wake = hypot(accGx - refAx, accGy - refAy) > inputTolerance || abs(omegaZ) >= omegaLimit
        if (wake) reset()
        return wake
    }

    fun reset() { idle = false; quietFor = 0.0; primed = false }
}

/** Профили частоты датчиков (мкс). Пакетная доставка совмещает пробуждения процессора с кадрами. */
object SensorProfile {
    /** Прежнее поведение: 100 Гц без пакетов. */
    const val FULL_PERIOD_US = 10_000
    const val FULL_BATCH_US = 0
    /** Экономия: 50 Гц, события копятся в сенсорном хабе и приходят пачкой не реже раза в кадр. */
    const val ECO_PERIOD_US = 20_000
    const val ECO_BATCH_US = 16_000
    /** Простой (кадры остановлены): только акселерометр, 50 Гц, без пакетов — для пробуждения. Гироскоп и гравитация выключены. */
    const val IDLE_PERIOD_US = 20_000
}
