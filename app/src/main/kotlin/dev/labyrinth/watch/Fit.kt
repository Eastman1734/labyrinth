package dev.labyrinth.watch

import android.graphics.Canvas
import android.graphics.Paint
import labyrinth.core.RoundText

/**
 * Единственный способ рисовать текст в приложении: кегль подбирается под хорду круглого экрана в той точке,
 * где стоит строка (правило и тесты — в ядре, [RoundText]). Так текст не может выйти за край экрана.
 */
internal object Fit {
    class Result(val size: Float, val width: Float, val fits: Boolean)

    /** Подбирает кегль для строки по центру экрана по горизонтали; ничего не рисует. [cy] — центр круга по вертикали. */
    fun measure(p: Paint, text: String, baseline: Float, cy: Float, radius: Float, maxSize: Float, minSize: Float, margin: Float, extra: Float = 0f): Result {
        val f = RoundText.fit(radius.toDouble(), (baseline - cy).toDouble(), maxSize.toDouble(), minSize.toDouble(), margin.toDouble(), extra.toDouble()) { s ->
            p.textSize = s.toFloat(); p.measureText(text).toDouble()
        }
        p.textSize = f.size.toFloat()
        return Result(f.size.toFloat(), p.measureText(text), f.fits)
    }

    /**
     * Рисует [text] по центру ([cx]) с базовой линией [baseline]. Если строка лежит у самой кромки круга и не помещается
     * даже минимальным кеглем — не рисуется вовсе (её всё равно не видно). Возвращает результат подбора.
     */
    fun center(c: Canvas, p: Paint, text: String, cx: Float, baseline: Float, cy: Float, radius: Float,
               maxSize: Float, minSize: Float, margin: Float, extra: Float = 0f): Result {
        val r = measure(p, text, baseline, cy, radius, maxSize, minSize, margin, extra)
        if (r.fits) c.drawText(text, cx, baseline, p)
        return r
    }
}
