package dev.labyrinth.watch

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
import android.view.View
import labyrinth.core.MenuLayout
import kotlin.math.min

/** Заставка: логотип плавно проявляется на чёрном. Единственная растровая деталь проекта (ASCII-эмблема из присланной картинки). */
class LogoView(context: Context) : View(context) {
    private var bmp: Bitmap? = BitmapFactory.decodeResource(resources, R.drawable.logo)
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val hintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textAlign = Paint.Align.CENTER }
    private val dst = RectF()
    /** Подсказка внизу (локализуется снаружи). */
    var hint: String = ""
    private var startMs = 0L

    init { setBackgroundColor(Color.BLACK); isClickable = true }

    fun start() { startMs = SystemClock.uptimeMillis(); postInvalidateOnAnimation() }

    /** Заставка прошла — растр (1.4 МБ) больше не нужен. */
    fun release() { bmp?.recycle(); bmp = null }

    override fun onDraw(c: Canvas) {
        val bmp = bmp ?: return
        val t = (SystemClock.uptimeMillis() - startMs) / 1000f
        val u = min(width, height).toFloat()
        val w = u * 0.92f
        val h = w * bmp.height / bmp.width
        dst.set((width - w) / 2f, (height - h) / 2f - u * 0.02f, (width + w) / 2f, (height + h) / 2f - u * 0.02f)
        paint.alpha = (255 * (t / 0.8f).coerceIn(0f, 1f)).toInt()
        c.drawBitmap(bmp, null, dst, paint)
        if (t > 1.4f) {
            hintPaint.alpha = (110 + 90 * kotlin.math.sin((t - 1.4f) * 3.2f)).toInt().coerceIn(0, 255)
            Fit.center(c, hintPaint, hint, width / 2f, height * 0.82f, height / 2f, u / 2f,
                u * 0.045f, u * 0.030f, MenuLayout.EDGE_MARGIN.toFloat() * u / 480f)
        }
        if (visibility == VISIBLE) postInvalidateOnAnimation()
    }
}
