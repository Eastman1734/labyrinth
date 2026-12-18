package labyrinth.core

import kotlin.math.*

const val STANDARD_GRAVITY = 9.80665 // м/с²

/**
 * Параметры физики. Единицы: пиксели и секунды; ускорения на входе — в м/с² (как отдаёт датчик).
 * [pxPerMeter] задаёт «воображаемый физический размер» лабиринта (по умолчанию 90 мм — как у игрушки на фото):
 * это главная ручка скорости игры. Чем больше пикселей на метр, тем быстрее шарик бежит по экрану.
 */
data class PhysicsConfig(
    val ballRadius: Double,
    val pxPerMeter: Double,
    /** Сплошной шар, катящийся без проскальзывания: a = 5/7·g_∥. 1.0 — скользящая шайба. */
    val rollFactor: Double = 5.0 / 7.0,
    /** Коэффициент восстановления при ударе о стенку. */
    val restitution: Double = 0.35,
    /**
     * Базовый порог (px/с): ниже него нормальная скорость сближения со стенкой — не удар, отскока нет.
     * К нему добавляется динамическая часть — скорость, которую за один подшаг набирает шарик от силы тяжести/псевдосил
     * и от кривизны дуговой стенки; иначе покоящийся контакт принимался бы за серию ударов (дребезг, завышенное трение).
     */
    val restitutionThreshold: Double = 40.0,
    /** Кулоновское трение о стенку (касательный импульс ≤ μ·нормального). Шарик «липнет» к стенке при наклоне в пределах atan(μ) от нормали. */
    val wallFriction: Double = 0.05,
    /**
     * «Тяжесть»: множитель g (и сопротивления качению, оно пропорционально g). Угол наклона, при котором шарик трогается,
     * не меняется, а вся динамика становится быстрее и резче — как у игрушки меньшего размера.
     */
    val gravityScale: Double = 1.0,
    /** Сопротивление качению (безразмерный коэффициент, замедление = μ·g·rollFactor). Задаёт порог «шарик не покатится при малом наклоне». */
    val rollingResistance: Double = 0.012,
    /** Линейное затухание, 1/с (воздух и мелкие потери). */
    val linearDrag: Double = 0.2,
    val maxSpeed: Double = 3000.0,
    /** Ограничение входного ускорения (м/с²): защита от выбросов датчика. */
    val maxInputAccel: Double = 40.0,
    /** Множитель псевдосил вращающейся системы (центробежная, Эйлерова, Кориолис). 1.0 — физически точно. */
    val gyroGain: Double = 1.0,
    /** Максимальное перемещение за подшаг, доля от (радиус шарика + полутолщина стенки). <0.5 исключает туннелирование. */
    val maxSubstepFraction: Double = 0.4,
    /** Максимальная длина подшага, с. Результат не зависит от частоты кадров: кадр 1/60 с просто даёт 4 подшага. */
    val maxSubstepSeconds: Double = 1.0 / 240,
) {
    companion object {
        fun forMaze(maze: Maze, ballRadius: Double, physicalDiameterM: Double = 0.09): PhysicsConfig =
            PhysicsConfig(ballRadius = ballRadius, pxPerMeter = 2 * maze.outerEdgeRadius / physicalDiameterM)
    }
}

/**
 * Шарик в лабиринте. Система координат ядра: x вправо, y вверх, начало в центре (как у датчиков).
 *
 * Вход [step]: (gx, gy) — внутриплоскостная составляющая «эффективной гравитации» g − a_устройства в м/с²,
 * в осях устройства. Для датчиков Android это −(ax, ay) акселерометра (или (gx, gy) TYPE_GRAVITY).
 * Наклон часов правой стороной вниз даёт gx > 0, и шарик катится вправо.
 * omegaZ/alphaZ — угловая скорость (рад/с) и ускорение вокруг нормали к экрану, против часовой — положительно
 * (как гироскоп Android). Из них считаются псевдосилы вращающейся системы.
 *
 * Модель: полунеявный Эйлер с адаптивным разбиением шага (подшаг ≤ maxSubstepSeconds), точные столкновения
 * с дугами и отрезками, не выделяет память в step(). [config] можно менять на лету (настройка «ощущения»),
 * кроме ballRadius — он фиксируется при создании.
 */
class BallWorld(val maze: Maze, var config: PhysicsConfig) {
    var x: Double = maze.startX; private set
    var y: Double = maze.startY; private set
    var vx: Double = 0.0; private set
    var vy: Double = 0.0; private set

    /** Максимальная нормальная скорость настоящего удара о стенку за последний [step], px/с (для хаптики/звука); прижатие не считается. */
    var lastImpactSpeed: Double = 0.0; private set
    /** Шарик в лунке (центр ближе goalRadius к центру) после последнего [step]. */
    var reachedGoal: Boolean = false; private set

    /** Вызывается после каждого подшага (для тестов-инвариантов). В игре не задавать. */
    var substepListener: (() -> Unit)? = null

    /** Радиус касания шарика со стенкой по осевой линии: радиус шарика + полутолщина стенки. */
    val contactRadius: Double = config.ballRadius + maze.wallThickness / 2

    // порог «это удар, а не прижатие» на текущем подшаге: restBase + restCurv / радиус_кривизны_стенки
    private var restBase = 0.0
    private var restCurv = 0.0

    init {
        require(contactRadius < maze.ringWidth) { "Шарик не помещается в кольцо" }
    }

    fun reset(x: Double = maze.startX, y: Double = maze.startY, vx: Double = 0.0, vy: Double = 0.0) {
        this.x = x; this.y = y; this.vx = vx; this.vy = vy
        lastImpactSpeed = 0.0
        reachedGoal = false
    }

    fun step(dt: Double, gx: Double, gy: Double, omegaZ: Double = 0.0, alphaZ: Double = 0.0) {
        require(dt > 0.0)
        val c = config
        var ix = gx
        var iy = gy
        val mag = hypot(ix, iy)
        if (mag > c.maxInputAccel) { val f = c.maxInputAccel / mag; ix *= f; iy *= f }

        val gs = c.gravityScale
        val ax0 = c.rollFactor * ix * c.pxPerMeter * gs
        val ay0 = c.rollFactor * iy * c.pxPerMeter * gs
        val rrDecel = c.rollingResistance * STANDARD_GRAVITY * c.pxPerMeter * c.rollFactor * gs
        val gyro = c.rollFactor * c.gyroGain
        val rotating = omegaZ != 0.0 || alphaZ != 0.0
        val maxStep = c.maxSubstepFraction * contactRadius

        lastImpactSpeed = 0.0
        var remaining = dt
        while (remaining > 1e-12) {
            val speed = hypot(vx, vy)
            var h = min(remaining, c.maxSubstepSeconds)
            if (speed * h > maxStep) h = maxStep / speed

            var ax = ax0
            var ay = ay0
            if (rotating) {
                // Псевдосилы во вращающейся системе (система устройства):
                // a = −2Ω×v − Ω×(Ω×r) − dΩ/dt×r при Ω = ω·ẑ
                ax += gyro * (2 * omegaZ * vy + omegaZ * omegaZ * x + alphaZ * y)
                ay += gyro * (-2 * omegaZ * vx + omegaZ * omegaZ * y - alphaZ * x)
            }
            // динамический порог удара: сколько нормальной скорости шарик «набирает» за подшаг и без всякого удара
            restBase = c.restitutionThreshold + 2.0 * h * hypot(ax, ay)
            restCurv = 2.0 * h * speed * speed

            vx += ax * h
            vy += ay * h

            // Сопротивление качению (кулоновское) — даёт «шарик стоит при малом наклоне»
            var sp = hypot(vx, vy)
            if (sp > 0.0) {
                val dv = rrDecel * h
                if (dv >= sp) { vx = 0.0; vy = 0.0 } else { val f = (sp - dv) / sp; vx *= f; vy *= f }
            }
            val drag = exp(-c.linearDrag * h)
            vx *= drag; vy *= drag
            sp = hypot(vx, vy)
            if (sp > c.maxSpeed) { val f = c.maxSpeed / sp; vx *= f; vy *= f }

            x += vx * h
            y += vy * h
            resolveContacts()
            substepListener?.invoke()
            remaining -= h
        }
        reachedGoal = maze.goalRadius > 0.0 && hypot(x, y) < maze.goalRadius
    }

    // ---- столкновения ----------------------------------------------------------------------

    private fun resolveContacts() {
        val w = maze.ringWidth
        for (pass in 0 until MAX_PASSES) {
            var touched = false
            val rho = hypot(x, y)
            val i0 = min((rho / w).toInt(), maze.ringCount)
            val cosPhi: Double
            val sinPhi: Double
            if (rho > 1e-9) { cosPhi = x / rho; sinPhi = y / rho } else { cosPhi = 1.0; sinPhi = 0.0 }
            var phi = atan2(y, x)
            if (phi < 0) phi += TWO_PI

            for (k in i0..min(i0 + 1, maze.ringCount + 1)) {
                for (a in maze.arcsByBoundary[k]) if (contactArc(a, phi, cosPhi, sinPhi)) touched = true
            }
            for (r in max(0, i0 - 1)..min(maze.ringCount, i0 + 1)) {
                for (rw in maze.radialsByRing[r]) if (contactSegment(rw)) touched = true
            }
            if (!touched) break
        }
    }

    private fun contactArc(a: ArcWall, phi: Double, cosPhi: Double, sinPhi: Double): Boolean {
        var inSpan = a.isFull
        if (!inSpan) {
            var d = phi - a.startAngle
            if (d < 0) d += TWO_PI
            inSpan = d <= a.sweep
        }
        val cx: Double
        val cy: Double
        if (inSpan) {
            cx = a.radius * cosPhi; cy = a.radius * sinPhi
        } else {
            val d1 = sq(x - a.sx) + sq(y - a.sy)
            val d2 = sq(x - a.ex) + sq(y - a.ey)
            if (d1 <= d2) { cx = a.sx; cy = a.sy } else { cx = a.ex; cy = a.ey }
        }
        return resolve(cx, cy, cosPhi, sinPhi, a.radius)
    }

    private fun contactSegment(rw: RadialWall): Boolean {
        val t = ((x - rw.sx) * rw.ux + (y - rw.sy) * rw.uy).coerceIn(0.0, rw.length)
        val cx = rw.sx + t * rw.ux
        val cy = rw.sy + t * rw.uy
        // запасная нормаль (центр шарика ровно на осевой линии): перпендикуляр к стенке, в сторону шарика
        val side = (x - rw.sx) * (-rw.uy) + (y - rw.sy) * rw.ux
        val s = if (side >= 0.0) 1.0 else -1.0
        return resolve(cx, cy, -rw.uy * s, rw.ux * s, 0.0)
    }

    /** Выталкивает шарик из капсулы стенки (ближайшая точка осевой линии cx,cy) и применяет импульс удара. */
    private fun resolve(cx: Double, cy: Double, fallbackNx: Double, fallbackNy: Double, curvatureRadius: Double): Boolean {
        val rc = contactRadius
        val dx = x - cx
        val dy = y - cy
        val d2 = dx * dx + dy * dy
        if (d2 >= rc * rc) return false
        val d = sqrt(d2)
        val nx: Double
        val ny: Double
        if (d > 1e-9) { nx = dx / d; ny = dy / d } else { nx = fallbackNx; ny = fallbackNy }

        val pen = rc - d
        x += nx * pen
        y += ny * pen

        val vn = vx * nx + vy * ny
        if (vn < 0.0) {
            val thr = if (curvatureRadius > 0.0) restBase + restCurv / curvatureRadius else restBase
            val isImpact = -vn > thr
            val e = if (isImpact) config.restitution else 0.0
            if (isImpact && -vn > lastImpactSpeed) lastImpactSpeed = -vn
            vx -= (1.0 + e) * vn * nx
            vy -= (1.0 + e) * vn * ny
            // трение о стенку: касательный импульс ограничен μ·(нормальный импульс)
            val tx = -ny
            val ty = nx
            val vt = vx * tx + vy * ty
            val maxDv = config.wallFriction * (1.0 + e) * (-vn)
            val dvt = if (abs(vt) <= maxDv) -vt else -sign(vt) * maxDv
            vx += dvt * tx
            vy += dvt * ty
        }
        return true
    }

    private fun sq(v: Double) = v * v

    private companion object { const val MAX_PASSES = 6 }
}
