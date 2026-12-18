package dev.labyrinth.watch

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.util.Log
import android.view.Choreographer
import android.view.GestureDetector
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.FrameLayout
import labyrinth.core.BallWorld
import labyrinth.core.ActivityGate
import labyrinth.core.DifficultyPalette
import labyrinth.core.dim
import labyrinth.core.HapticPolicy
import labyrinth.core.LevelCatalog
import labyrinth.core.LevelDef
import labyrinth.core.MenuLayout
import labyrinth.core.Maze
import labyrinth.core.MazeGenerator
import labyrinth.core.Parallax
import labyrinth.core.PhysicsConfig
import labyrinth.core.I18n
import labyrinth.core.Lang
import labyrinth.core.S
import labyrinth.core.StillnessDetector
import labyrinth.core.TiltInput
import labyrinth.core.TiltMode
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Игровой экран: лабиринт из слоёв-текстур с параллаксом от наклона, шарик, физика ядра.
 *
 * Слои снизу вверх: пол с лункой → тень шарика → шарик → [SLICES] срезов стенок от основания к верху. Все слои — внутри
 * контейнера [scene]; смена уровня — «монета»: контейнер переворачивается вокруг вертикальной оси (rotationY 0→90°),
 * на ребре (невидим) подменяется лабиринт, и он доворачивается с другой стороны (−90°→0°) с лёгким подбросом.
 * Цвет стенок задаёт сложность уровня: холодный серо-голубой → зелёный → жёлтый → красный.
 */
class GameView(context: Context, private val prefs: Prefs) : FrameLayout(context), Choreographer.FrameCallback {

    enum class Transition { NONE, FLIP, FLIP_IN }
    private enum class State { IDLE, FLIPPING, WAIT_ZERO, PLAYING, WON }

    /** Что показать в итоге прохождения: подпись над временем и признак рекорда (подсвечивается). */
    class WinResult(val record: Boolean, val caption: String)

    /** Вызывается при прохождении: уровень и время (мс); корень приложения записывает результат и возвращает подпись. */
    var onWin: ((LevelDef, Int) -> WinResult)? = null

    /** Язык интерфейса (баннеры игры); меняется на лету. */
    var i18n: I18n = I18n(Lang.EN)
    var onTapPause: (() -> Unit)? = null

    var level: LevelDef = LevelCatalog.byIndex(0); private set

    // ---- модель -------------------------------------------------------------------------------------------
    private val tilt = TiltInput(TiltMode.LIVE)
    private val probe = PerfProbe()
    private val hub = SensorHub(context, tilt, probe)
    private val gate = ActivityGate()
    private val parallax = Parallax()
    private val stillness = StillnessDetector()
    private val haptics = Haptics(context)
    private val policy = HapticPolicy()

    private var cfg = PhysicsConfig(ballRadius = 6.0, pxPerMeter = 2.0 * LevelCatalog.DESIGN_RADIUS / 0.09)
    private var parallaxGain = 1.8
    private var autoZero = true
    private var vibroOn = true
    private var debug = false
    private var idleGateOn = true
    private var wallBrightness = 1.0
    private var activeSlices = SLICES
    private var framePosted = false

    private var maze: Maze? = null
    private var world: BallWorld? = null
    private var ballR = 6.0
    private var wallH = 14.0
    private var scale = 1f
    private var wallTop = 0xFFBCD3E3.toInt()
    private var wallBase = 0xFF2B3C4B.toInt()

    private var state = State.IDLE
    private var stateSinceNs = 0L
    private var levelTimeS = 0.0
    private var moved = false

    private var pendingLevel: LevelDef? = null
    private var pendingTransition = Transition.NONE
    private var flipAnim: ValueAnimator? = null

    // ---- слои ---------------------------------------------------------------------------------------------
    private val scene = FrameLayout(context)
    private val floorView = LayerView(context) { c, cx, cy -> paintFloor(c, cx, cy) }
    private val shadowView = LayerView(context) { c, cx, cy -> paintShadow(c, cx, cy) }
    private val ballView = LayerView(context) { c, cx, cy -> paintBall(c, cx, cy) }
    private val sliceViews = Array(SLICES) { k -> LayerView(context) { c, cx, cy -> paintWalls(c, cx, cy, k) } }
    private val hudView = HudView(context)

    private val floorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF0E141A.toInt() }
    private val holePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF050709.toInt() }
    private val holeRing = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = 0xFFA8741C.toInt() }
    private val wallPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val rect = RectF()

    // ---- жизненный цикл -----------------------------------------------------------------------------------
    private var running = false
    private var lastFrameNs = 0L
    private var lastLogNs = 0L

    init {
        setBackgroundColor(Color.BLACK)
        for (v in listOf(floorView, shadowView, ballView)) scene.addView(v)
        for (v in sliceViews) scene.addView(v)
        addView(scene, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(hudView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        applySettings()
    }

    /** Перечитать настройки из [Prefs] (вызывается при изменении в меню). */
    fun applySettings() {
        cfg = cfg.copy(gravityScale = prefs.gravity, wallFriction = prefs.wallFriction, restitution = prefs.restitution, rollingResistance = prefs.rolling)
        world?.config = cfg
        parallaxGain = prefs.parallax
        autoZero = prefs.autoZero
        vibroOn = prefs.vibro
        debug = prefs.debug
        idleGateOn = prefs.idleGate
        val ecoChanged = hub.eco != prefs.sensorEco
        hub.eco = prefs.sensorEco
        if (ecoChanged && running) { hub.stop(); hub.start() }
        val bright = prefs.wallBrightness
        val slices = prefs.layers.coerceIn(2, SLICES)
        if (bright != wallBrightness || slices != activeSlices) {
            wallBrightness = bright; activeSlices = slices
            for ((k, v) in sliceViews.withIndex()) { v.visibility = if (k < activeSlices) VISIBLE else GONE; if (k < activeSlices) v.invalidate() }
        }
        gate.reset()
        policy.thresholdPxS = prefs.vibroThreshold
        policy.strength = prefs.vibroStrength
        tilt.mode = if (prefs.calm && hub.hasGravity) TiltMode.CALM else TiltMode.LIVE
        hudView.invalidate()
        ensureFrames()
    }

    fun start() {
        if (running) return
        running = true
        lastFrameNs = 0L
        gate.reset()
        probe.reset(System.nanoTime())
        hub.onSample = { onSensorSample() }
        hub.start()
        ensureFrames()
    }

    fun stop() {
        running = false
        hub.stop()
        hub.onSample = null
        probe.setIdle(false, System.nanoTime())
        Choreographer.getInstance().removeFrameCallback(this)
        framePosted = false
    }

    /** Запросить следующий кадр, если цикл не идёт (не дублируя запросы). */
    private fun ensureFrames() {
        if (!running) return
        hub.exitIdle()                                   // вернуть все датчики (если были в простое)
        if (framePosted) return
        framePosted = true
        lastFrameNs = 0L
        probe.setIdle(false, System.nanoTime())
        Choreographer.getInstance().postFrameCallback(this)
    }

    /** Хвост строки PERF: что именно измерялось (чтобы замер сам хранил настройки варианта). */
    private fun perfTag() = "lvl=${level.label} mode=${tilt.mode} eco=${if (prefs.sensorEco) 1 else 0} gate=${if (idleGateOn) 1 else 0} bright=${"%.1f".format(java.util.Locale.US, wallBrightness)} layers=$activeSlices"

    /** Слушатель датчиков: в простое кадры остановлены, а датчики идут — отсюда цикл кадров просыпается. */
    private fun onSensorSample() {
        val now = System.nanoTime()
        if (gate.idle && gate.shouldWake(tilt.omegaZ, tilt.accGx, tilt.accGy)) ensureFrames()
        probe.maybeLog(now, perfTag())
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        scale = min(w, h) / 480f           // расчёт ведётся под экран 480×480 (Galaxy Watch Ultra)
        hudView.unit = min(w, h) / 480f
        scene.cameraDistance = 8f * max(w, h)   // умеренная перспектива при перевороте
        pendingLevel?.let { val tr = pendingTransition; pendingLevel = null; showLevel(it, tr) }
        if (maze != null) applyLevelGeometry()
    }

    // ---- уровни -------------------------------------------------------------------------------------------
    fun showLevel(def: LevelDef, transition: Transition) {
        if (width == 0) { pendingLevel = def; pendingTransition = transition; return }
        gate.reset(); ensureFrames()
        flipAnim?.cancel()
        when (transition) {
            Transition.NONE -> { loadLevel(def); beginLevel() }
            Transition.FLIP -> flip(def, full = true)
            Transition.FLIP_IN -> flip(def, full = false)
        }
    }

    /** Заново тот же уровень (из паузы). */
    fun restart() = showLevel(level, Transition.NONE)

    private fun loadLevel(def: LevelDef) {
        level = def
        val spec = def.spec()
        val m = MazeGenerator.generate(spec)
        maze = m
        ballR = spec.ballRadiusPx
        wallH = WALL_HEIGHT_IN_RINGS * spec.ringWidthPx
        wallTop = DifficultyPalette.wallTop(def.difficulty)
        wallBase = DifficultyPalette.wallBase(def.difficulty)
        cfg = cfg.copy(ballRadius = ballR, pxPerMeter = 2.0 * m.outerEdgeRadius / 0.09)
        world = BallWorld(m, cfg)
        applyLevelGeometry()
        Log.i(TAG, "LEVEL ${def.label} rings=${def.rings} seed=${def.seed} d=%.2f".format(def.difficulty))
    }

    /** После загрузки: ждём, пока часы замрут (автонуль), либо сразу играем. */
    private fun beginLevel() {
        levelTimeS = 0.0; moved = false
        stillness.reset()
        policy.reset()
        stateSinceNs = System.nanoTime()
        state = if (autoZero) State.WAIT_ZERO else State.PLAYING
        flash(i18n.t(S.LEVEL_BANNER, level.label), 1_300)
    }

    private fun flip(def: LevelDef, full: Boolean) {
        state = State.FLIPPING
        var swapped = false
        flipAnim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = if (full) 780L else 420L
            interpolator = AccelerateDecelerateInterpolator()
            addUpdateListener { va ->
                val p = va.animatedValue as Float
                if (full) {
                    if (p < 0.5f) scene.rotationY = 180f * p
                    else { if (!swapped) { swapped = true; loadLevel(def) }; scene.rotationY = 180f * p - 180f }
                    val lift = sin(PI * p).toFloat()                       // подброс: монета вверх и крупнее, потом обратно
                    scene.scaleX = 1f + 0.10f * lift; scene.scaleY = scene.scaleX
                    scene.translationY = -0.05f * height * lift
                } else {
                    if (!swapped) { swapped = true; loadLevel(def) }
                    scene.rotationY = -90f * (1f - p)
                    val lift = sin(PI * p).toFloat()
                    scene.scaleX = 1f + 0.06f * lift; scene.scaleY = scene.scaleX
                }
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(a: Animator) {
                    scene.rotationY = 0f; scene.scaleX = 1f; scene.scaleY = 1f; scene.translationY = 0f
                    if (state == State.FLIPPING) { if (!swapped) loadLevel(def); beginLevel() }
                }
            })
            start()
        }
    }

    private fun applyLevelGeometry() {
        val ballPx = ceil(2 * ballR * scale).toInt() + 6
        ballView.layoutParams = LayoutParams(ballPx, ballPx, Gravity.CENTER)
        val shadowPx = ceil(4 * ballR * scale).toInt() + 6
        shadowView.layoutParams = LayoutParams(shadowPx, shadowPx, Gravity.CENTER)
        floorView.invalidate(); ballView.invalidate(); shadowView.invalidate()
        for (v in sliceViews) v.invalidate()
        scene.requestLayout()
        applyTransforms()
    }

    // ---- кадр ---------------------------------------------------------------------------------------------
    override fun doFrame(frameTimeNanos: Long) {
        framePosted = false
        if (!running) return
        probe.frame()
        val dt = if (lastFrameNs == 0L) 1.0 / 60 else ((frameTimeNanos - lastFrameNs) * 1e-9).coerceIn(1e-3, 0.05)
        lastFrameNs = frameTimeNanos

        tilt.setDisplayRotation(display?.rotation ?: 0)
        parallax.update(dt, tilt.viewGx, tilt.viewGy)
        stepGame(dt)
        applyTransforms()

        if (debug) hudView.invalidate()
        probe.maybeLog(System.nanoTime(), perfTag())

        // Остановка кадров в покое: ничего не меняется — перерисовывать нечего. Диагностика (она рисует каждый кадр) отключает остановку.
        if (idleGateOn && !debug && (state == State.PLAYING || state == State.WON)) {
            val w = world
            val speed = if (w != null) hypot(w.vx, w.vy) else 0.0
            if (gate.onFrame(dt, speed, parallax.isSettled(tilt.viewGx, tilt.viewGy), tilt.omegaZ, tilt.gx, tilt.gy, tilt.accGx, tilt.accGy)) {
                probe.setIdle(true, System.nanoTime())
                hub.enterIdle()                          // в простое — один акселерометр
                return                                   // следующий кадр не запрашиваем: разбудит слушатель датчиков
            }
        } else gate.reset()

        if (frameTimeNanos - lastLogNs > 1_000_000_000L) {
            lastLogNs = frameTimeNanos
            Log.i(TAG, "lvl=${level.label} mode=${tilt.mode} gx=%.2f gy=%.2f vgx=%.2f vgy=%.2f wz=%.2f rot=%d state=$state".format(
                tilt.gx, tilt.gy, tilt.viewGx, tilt.viewGy, tilt.omegaZ, display?.rotation ?: -1))
        }
        framePosted = true
        Choreographer.getInstance().postFrameCallback(this)
    }

    private fun stepGame(dt: Double) {
        val w = world ?: return
        val now = System.nanoTime()
        when (state) {
            State.WAIT_ZERO -> {
                // шарик стоит, пока игрок устраивает руку; когда часы замерли — этот наклон становится нейтральным
                val still = stillness.update(dt, tilt.viewGx, tilt.viewGy)
                if (still && tilt.calibrateZero()) { flash(i18n.t(S.ZERO_SET), 800); state = State.PLAYING }
                else if (now - stateSinceNs > ZERO_TIMEOUT_NS) state = State.PLAYING
                else if (!hudView.hasBanner()) flash(i18n.t(S.HOLD_STILL), 700)
            }
            State.PLAYING -> {
                w.step(dt, tilt.gx, tilt.gy, tilt.omegaZ, tilt.alphaZ)
                probe.step()
                if (!moved && hypot(w.vx, w.vy) > 5.0) moved = true
                if (moved) levelTimeS += dt
                if (vibroOn) {
                    val amp = policy.onImpact(now / 1_000_000L, w.lastImpactSpeed)
                    if (amp > 0) haptics.pulse(amp)
                }
                if (w.reachedGoal) {
                    state = State.WON
                    val ms = (levelTimeS * 1000).toInt().coerceAtLeast(1)
                    val res = onWin?.invoke(level, ms) ?: WinResult(false, i18n.t(S.DONE))
                    if (vibroOn) performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                    hudView.showBanner(i18n.time(ms), 2_000, caption = res.caption, highlight = res.record)
                }
            }
            else -> {}
        }
    }

    /** Сдвиги слоёв: только матрица композитинга, ни один слой не перерисовывается. */
    private fun applyTransforms() {
        val w = world ?: return
        val s = scale.toDouble()
        for (k in 0 until activeSlices) {
            val h = wallH * (k + 1) / activeSlices * s
            sliceViews[k].translationX = parallax.shiftX(h, parallaxGain).toFloat()
            sliceViews[k].translationY = (-parallax.shiftY(h, parallaxGain)).toFloat()
        }
        val hb = ballR * s
        ballView.translationX = (w.x * s + parallax.shiftX(hb, parallaxGain)).toFloat()
        ballView.translationY = (-w.y * s - parallax.shiftY(hb, parallaxGain)).toFloat()
        shadowView.translationX = (w.x * s + 0.35 * hb).toFloat()      // тень на полу: без параллакса, свет сверху-слева
        shadowView.translationY = (-w.y * s + 0.45 * hb).toFloat()
    }

    // ---- рисование слоёв (один раз на уровень) ------------------------------------------------------------
    private fun paintFloor(c: Canvas, cx: Float, cy: Float) {
        val m = maze ?: return
        c.drawCircle(cx, cy, (m.outerEdgeRadius * scale).toFloat(), floorPaint)
        c.drawCircle(cx, cy, (m.goalRadius * scale).toFloat(), holePaint)
        holeRing.strokeWidth = 1.5f * scale
        c.drawCircle(cx, cy, (m.goalRadius * scale).toFloat(), holeRing)
    }

    private fun paintWalls(c: Canvas, cx: Float, cy: Float, k: Int) {
        val m = maze ?: return
        wallPaint.color = DifficultyPalette.dim(DifficultyPalette.lerp(wallBase, wallTop, (k + 1.0) / activeSlices), wallBrightness)
        wallPaint.strokeWidth = (m.wallThickness * scale).toFloat()
        val s = scale.toDouble()
        for (a in m.arcs) {
            val r = (a.radius * s).toFloat()
            if (a.isFull) c.drawCircle(cx, cy, r, wallPaint)
            else {
                rect.set(cx - r, cy - r, cx + r, cy + r)          // ось y экрана вниз ⇒ угол и направление обхода меняют знак
                path.reset()
                path.arcTo(rect, -Math.toDegrees(a.startAngle).toFloat(), -Math.toDegrees(a.sweep).toFloat(), true)
                c.drawPath(path, wallPaint)
            }
        }
        for (rw in m.radials) c.drawLine(cx + (rw.sx * s).toFloat(), cy - (rw.sy * s).toFloat(), cx + (rw.ex * s).toFloat(), cy - (rw.ey * s).toFloat(), wallPaint)
    }

    private fun paintBall(c: Canvas, cx: Float, cy: Float) {
        val r = (ballR * scale).toFloat()
        bodyPaint.shader = RadialGradient(cx - 0.3f * r, cy - 0.35f * r, 1.35f * r,
            intArrayOf(0xFFFFE2C4.toInt(), 0xFFFF7A1A.toInt(), 0xFF7A3000.toInt()), floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
        c.drawCircle(cx, cy, r, bodyPaint)
        bodyPaint.shader = null
    }

    private fun paintShadow(c: Canvas, cx: Float, cy: Float) {
        val r = (ballR * scale * 1.5).toFloat()
        bodyPaint.shader = RadialGradient(cx, cy, r, intArrayOf(0xAA000000.toInt(), 0x00000000), floatArrayOf(0.35f, 1f), Shader.TileMode.CLAMP)
        c.drawCircle(cx, cy, r, bodyPaint)
        bodyPaint.shader = null
    }

    // ---- жесты --------------------------------------------------------------------------------------------
    private fun flash(msg: String, ms: Long = 1_500) = hudView.showBanner(msg, ms)

    private val gestures = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent) = true
        override fun onSingleTapUp(e: MotionEvent): Boolean {
            if (state == State.PLAYING || state == State.WAIT_ZERO) onTapPause?.invoke()
            return true
        }
        override fun onLongPress(e: MotionEvent) {
            if (state != State.PLAYING && state != State.WAIT_ZERO) return
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            flash(if (tilt.calibrateZero()) i18n.t(S.ZERO_SET) else i18n.t(S.TOO_STEEP), 1_000)
            gate.reset(); ensureFrames()
        }
    })

    override fun onTouchEvent(event: MotionEvent): Boolean { gestures.onTouchEvent(event); return true }

    // ---- баннеры и диагностика: рисуется только по необходимости; весь текст — через Fit (хорда круглого экрана) ----
    private inner class HudView(context: Context) : View(context) {
        var unit = 1f
        private var banner = ""
        private var caption: String? = null
        private var highlight = false
        private var bannerUntilNs = 0L
        private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textAlign = Paint.Align.CENTER }
        private val captionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xCCFFFFFF.toInt(); textAlign = Paint.Align.CENTER }
        private val back = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xC0000000.toInt() }
        private val pill = RectF()

        init { isClickable = false }

        fun hasBanner() = System.nanoTime() < bannerUntilNs
        fun showBanner(msg: String, ms: Long, caption: String? = null, highlight: Boolean = false) {
            banner = msg; this.caption = caption; this.highlight = highlight
            bannerUntilNs = System.nanoTime() + ms * 1_000_000L
            invalidate()
            postInvalidateDelayed(ms + 40)          // слой не перерисовывается сам: стираем баннер по таймеру
        }

        override fun onDraw(c: Canvas) {
            val u = unit
            val cx = width / 2f; val cy = height / 2f; val r = min(width, height) / 2f
            val m = MenuLayout.EDGE_MARGIN.toFloat() * u
            if (debug) drawDebug(c, cx, cy, r, u, m)
            if (!hasBanner()) return

            val cap = caption
            if (cap == null) {
                val base = cy + 128f * u
                val f = Fit.measure(text, banner, base, cy, r, 36f * u, 18f * u, m, 48f * u)
                if (!f.fits) return
                pill.set(cx - f.width / 2f - 20f * u, base - 0.80f * f.size - 10f * u, cx + f.width / 2f + 20f * u, base + 0.24f * f.size + 10f * u)
                c.drawRoundRect(pill, 14f * u, 14f * u, back)
                c.drawText(banner, cx, base, text)
            } else {
                // две строки: мелкая подпись и крупное время; обе подбираются по хорде в своей точке
                val baseCap = cy + 92f * u; val baseMain = cy + 150f * u
                captionPaint.color = if (highlight) 0xFFFFD54F.toInt() else 0xCCFFFFFF.toInt()
                val fc = Fit.measure(captionPaint, cap, baseCap, cy, r, 28f * u, 16f * u, m, 48f * u)
                val fm = Fit.measure(text, banner, baseMain, cy, r, 54f * u, 24f * u, m, 48f * u)
                if (!fc.fits || !fm.fits) return
                val w = max(fc.width, fm.width)
                pill.set(cx - w / 2f - 20f * u, baseCap - 0.80f * fc.size - 10f * u, cx + w / 2f + 20f * u, baseMain + 0.24f * fm.size + 10f * u)
                c.drawRoundRect(pill, 16f * u, 16f * u, back)
                c.drawText(cap, cx, baseCap, captionPaint)
                c.drawText(banner, cx, baseMain, text)
            }
        }

        private fun drawDebug(c: Canvas, cx: Float, cy: Float, r: Float, u: Float, m: Float) {
            val td = Math.toDegrees(asin((hypot(tilt.gx, tilt.gy) / 9.80665).coerceIn(0.0, 1.0)))
            val sensors = (if (hub.hasAccelerometer) "A" else "-") + (if (hub.hasGravity) "G" else "-") + (if (hub.hasGyroscope) "Y" else "-")
            val l1 = "${tilt.mode} rot=${display?.rotation ?: -1} [$sensors] ${level.label}"
            val l2 = "gx %+.2f gy %+.2f  %.1f°".format(tilt.gx, tilt.gy, td)
            val b1 = cy - 34f * u; val b2 = cy + 4f * u
            val f1 = Fit.measure(text, l1, b1, cy, r, 26f * u, 14f * u, m, 40f * u)
            val f2 = Fit.measure(text, l2, b2, cy, r, 26f * u, 14f * u, m, 40f * u)
            val w = max(f1.width, f2.width)
            pill.set(cx - w / 2f - 16f * u, b1 - 0.80f * f1.size - 8f * u, cx + w / 2f + 16f * u, b2 + 0.24f * f2.size + 8f * u)
            c.drawRoundRect(pill, 12f * u, 12f * u, back)
            Fit.center(c, text, l1, cx, b1, cy, r, 26f * u, 14f * u, m, 40f * u)
            Fit.center(c, text, l2, cx, b2, cy, r, 26f * u, 14f * u, m, 40f * u)
        }
    }

    private companion object {
        const val TAG = "Labyrinth"
        const val WALL_HEIGHT_IN_RINGS = 0.55
        const val SLICES = 4
        const val ZERO_TIMEOUT_NS = 3_000_000_000L
    }
}
