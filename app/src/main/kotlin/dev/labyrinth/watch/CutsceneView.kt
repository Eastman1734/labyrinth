package dev.labyrinth.watch

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.Choreographer
import android.view.MotionEvent
import android.view.View
import labyrinth.core.Cutscene
import labyrinth.core.I18n
import labyrinth.core.Lang
import labyrinth.core.MenuLayout
import labyrinth.core.S
import kotlin.math.min

/**
 * Финальный мультик: кадры строит чистая функция ядра [Cutscene.render] на сетке 96×96, здесь они растягиваются до экрана
 * БЕЗ сглаживания (крупные чёткие пиксели), 12 кадров в секунду. Поверх — подписи (локализованные, через [Fit]).
 * Время идёт по часам, поэтому музыка (та же длина — 20 с) и картинка не расходятся. Касание: во время мультика
 * перематывает к финальному экрану, на финальном — закрывает [onFinished].
 */
class CutsceneView(context: Context) : View(context), Choreographer.FrameCallback {
    var i18n: I18n = I18n(Lang.EN)
    var onFinished: (() -> Unit)? = null

    private val pixels = IntArray(Cutscene.W * Cutscene.H)
    private val bitmap = Bitmap.createBitmap(Cutscene.W, Cutscene.H, Bitmap.Config.ARGB_8888)
    private val bmpPaint = Paint().apply { isFilterBitmap = false; isAntiAlias = false; isDither = false }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textAlign = Paint.Align.CENTER; isFakeBoldText = true }
    private val sub = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFD54F.toInt(); textAlign = Paint.Align.CENTER }
    private val hintP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xCCFFFFFF.toInt(); textAlign = Paint.Align.CENTER }
    private val back = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xB0000000.toInt() }
    private val dst = RectF()
    private val pill = RectF()

    private var running = false
    private var startNs = 0L
    private var skipToEnd = false
    private var lastIdx = -1
    private var finishedCalled = false

    init { setBackgroundColor(Color.BLACK); isClickable = true }

    fun start() {
        running = true; skipToEnd = false; lastIdx = -1; finishedCalled = false
        startNs = System.nanoTime()
        Choreographer.getInstance().postFrameCallback(this)
    }

    fun stop() { running = false; Choreographer.getInstance().removeFrameCallback(this) }

    private fun elapsed(): Double = if (skipToEnd) Cutscene.DURATION_S + 0.5 else (System.nanoTime() - startNs) / 1e9

    override fun doFrame(frameTimeNanos: Long) {
        if (!running) return
        val t = elapsed()
        val idx = (t * FPS).toInt()
        if (idx != lastIdx) {
            lastIdx = idx
            Cutscene.render(min(t, Cutscene.DURATION_S), pixels)
            bitmap.setPixels(pixels, 0, Cutscene.W, 0, 0, Cutscene.W, Cutscene.H)
            invalidate()
        }
        Choreographer.getInstance().postFrameCallback(this)
    }

    override fun onDraw(c: Canvas) {
        val side = min(width, height).toFloat()
        dst.set((width - side) / 2f, (height - side) / 2f, (width + side) / 2f, (height + side) / 2f)
        c.drawBitmap(bitmap, null, dst, bmpPaint)

        val u = side / 480f; val cx = width / 2f; val cy = height / 2f; val r = side / 2f
        val m = MenuLayout.EDGE_MARGIN.toFloat() * u
        val t = elapsed()
        if (t >= 15.6 && t < Cutscene.DURATION_S) {                                  // подпись перед финалом
            pillText(c, i18n.t(S.END_TITLE), cx, cy - 118f * u, cy, r, 38f * u, 20f * u, m, text)
        } else if (t >= Cutscene.DURATION_S) {                                       // финальный экран
            pillText(c, i18n.t(S.END_THE_END), cx, cy - 138f * u, cy, r, 64f * u, 30f * u, m, text)
            pillText(c, i18n.t(S.END_TRY_SUPER), cx, cy - 78f * u, cy, r, 32f * u, 18f * u, m, sub)
            Fit.center(c, hintP, i18n.t(S.END_TAP), cx, cy + 176f * u, cy, r, 24f * u, 14f * u, m)
        }
    }

    private fun pillText(c: Canvas, s: String, cx: Float, base: Float, cy: Float, r: Float, maxS: Float, minS: Float, m: Float, p: Paint) {
        val f = Fit.measure(p, s, base, cy, r, maxS, minS, m, 40f * (r / 240f))
        if (!f.fits) return
        val u = r / 240f
        pill.set(cx - f.width / 2f - 16f * u, base - 0.80f * f.size - 8f * u, cx + f.width / 2f + 16f * u, base + 0.24f * f.size + 8f * u)
        c.drawRoundRect(pill, 14f * u, 14f * u, back)
        c.drawText(s, cx, base, p)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_UP) {
            if (elapsed() >= Cutscene.DURATION_S) { if (!finishedCalled) { finishedCalled = true; onFinished?.invoke() } }
            else { skipToEnd = true; lastIdx = -1 }
        }
        return true
    }

    private companion object { const val FPS = 12.0 }
}
