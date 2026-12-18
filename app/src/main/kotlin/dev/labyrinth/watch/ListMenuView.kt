package dev.labyrinth.watch

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import labyrinth.core.MenuLayout
import labyrinth.core.RoundText
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Универсальный прокручиваемый список для всех экранов-меню (главное, уровни, настройки, пауза).
 *  • ROW — строка с подписью, необязательной второй строкой и цветной точкой; тап — [Item.onTap];
 *  • STEPPER — параметр: «‹ значение ›», тап по левой трети — −1, по правой — +1, по центру — [Item.onTap];
 *  • HEADER — подзаголовок группы.
 * Прокрутка — вертикальное перетаскивание. Тексты второй строки вычисляются при каждой отрисовке — значения всегда свежие.
 */
class ListMenuView(context: Context) : View(context) {
    enum class Kind { HEADER, ROW, STEPPER }

    class Item(
        val kind: Kind,
        val label: String,
        val sub: (() -> String)? = null,
        val accent: Int? = null,
        val onTap: (() -> Unit)? = null,
        val onStep: ((Int) -> Unit)? = null,
    )

    private var title = ""
    private var items: List<Item> = emptyList()
    private var scrollY = 0f
    private var startScroll = 0f
    private var downX = 0f
    private var downY = 0f
    private var dragging = false
    private val slop = ViewConfiguration.get(context).scaledTouchSlop

    private val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFD54F.toInt(); textAlign = Paint.Align.CENTER; isFakeBoldText = true }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textAlign = Paint.Align.CENTER }
    private val dimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x99FFFFFF.toInt(); textAlign = Paint.Align.CENTER }
    private val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFD54F.toInt(); textAlign = Paint.Align.CENTER }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val linePaint = Paint().apply { color = 0x22FFFFFF }
    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val arcRect = android.graphics.RectF()

    init { setBackgroundColor(Color.BLACK); isClickable = true }

    /** [keepScroll] — оставить положение прокрутки (например, при смене языка в настройках). */
    fun setContent(title: String, items: List<Item>, scrollToIndex: Int = 0, keepScroll: Boolean = false) {
        this.title = title
        this.items = items
        if (keepScroll) { scrollY = scrollY.coerceIn(0f, maxScroll()) }
        else { scrollY = 0f; post { scrollToItem(scrollToIndex) } }
        invalidate()
    }

    fun refresh() = invalidate()

    // ---- геометрия (макет — в ядре: MenuLayout, общий с проверкой текста на круглом экране) --------------------
    private val unit get() = min(width, height) / 480f
    private val radius get() = min(width, height) / 2f
    private val margin get() = MenuLayout.EDGE_MARGIN.toFloat() * unit
    private fun kindOf(i: Item) = when (i.kind) { Kind.HEADER -> MenuLayout.Kind.HEADER; Kind.ROW -> MenuLayout.Kind.ROW; Kind.STEPPER -> MenuLayout.Kind.STEPPER }
    private fun rowH(i: Item) = unit * MenuLayout.rowHeight(kindOf(i), i.sub != null && i.kind == Kind.ROW).toFloat()
    private val listTop get() = height * MenuLayout.LIST_TOP_FRAC.toFloat()
    private val listBottom get() = height * MenuLayout.LIST_BOTTOM_FRAC.toFloat()
    private fun contentHeight() = items.sumOf { rowH(it).toDouble() }.toFloat()
    private fun scrollable() = contentHeight() > (listBottom - listTop) + 1f
    private fun maxScroll() = if (scrollable()) contentHeight() - (listBottom - listTop) + height * 0.06f else 0f

    private fun scrollToItem(index: Int) {
        if (index <= 0 || items.isEmpty() || height == 0) { scrollY = 0f; invalidate(); return }
        var y = 0f
        for (k in 0 until index.coerceAtMost(items.size - 1)) y += rowH(items[k])
        scrollY = (y - (listBottom - listTop) / 2f + rowH(items[index.coerceAtMost(items.size - 1)]) / 2f).coerceIn(0f, maxScroll())
        invalidate()
    }

    // ---- рисование -----------------------------------------------------------------------------------------------
    override fun onDraw(c: Canvas) {
        val u = unit
        val cx = width / 2f
        val cy = height / 2f
        val r = radius

        Fit.center(c, titlePaint, title, cx, height * MenuLayout.TITLE_BASELINE_FRAC.toFloat(), cy, r,
            MenuLayout.TITLE_MAX.toFloat() * u, MenuLayout.TITLE_MIN.toFloat() * u, margin)
        val lineY = height * (MenuLayout.TITLE_BASELINE_FRAC.toFloat() + 0.03f)
        val lineHalf = min(120f * u, RoundText.halfChord((r - margin).toDouble(), (lineY - cy).toDouble()).toFloat())
        c.drawRect(cx - lineHalf, lineY, cx + lineHalf, lineY + 2f * u, linePaint)

        c.save()
        c.clipRect(0f, listTop, width.toFloat(), listBottom)
        var y = listTop - scrollY
        for (it in items) {
            val h = rowH(it)
            if (y + h >= listTop && y <= listBottom) drawItem(c, it, y + h / 2f, cx, cy, r, u)
            y += h
        }
        c.restore()
        drawScrollArc(c, cx, cy, r, u)
    }

    /** Индикатор прокрутки — дуга вдоль правой кромки экрана (на круглом экране прямая полоска вылезла бы за край). */
    private fun drawScrollArc(c: Canvas, cx: Float, cy: Float, r: Float, u: Float) {
        val range = maxScroll()
        if (range <= 0f) return
        val ar = r - 7f * u
        arcRect.set(cx - ar, cy - ar, cx + ar, cy + ar)
        arcPaint.strokeWidth = 4f * u
        arcPaint.color = 0x22FFFFFF
        c.drawArc(arcRect, -32f, 64f, false, arcPaint)
        val visibleFrac = ((listBottom - listTop) / (contentHeight() + height * 0.06f)).coerceIn(0.1f, 1f)
        val thumb = 64f * visibleFrac
        val start = -32f + (64f - thumb) * (scrollY / range)
        arcPaint.color = 0x99FFFFFF.toInt()
        c.drawArc(arcRect, start, thumb, false, arcPaint)
    }

    private fun drawItem(c: Canvas, it: Item, mid: Float, cx: Float, cy: Float, r: Float, u: Float) {
        val hasSub = it.sub != null && it.kind == Kind.ROW
        val subText = if (hasSub) it.sub?.invoke() else null
        for (line in MenuLayout.lines(kindOf(it), hasSub)) {
            val baseline = mid + line.baselineOffset.toFloat() * u
            val maxS = line.maxSize.toFloat() * u
            val minS = line.minSize.toFloat() * u
            // у кромок списка строки плавно гаснут (если список вообще прокручивается), а не обрезаются посреди букв
            fade = if (!scrollable()) 1f else min(
                ((baseline - RoundText.ASCENT.toFloat() * maxS - listTop) / (MenuLayout.FADE_ZONE.toFloat() * u)).coerceIn(0f, 1f),
                ((listBottom - baseline - RoundText.DESCENT.toFloat() * maxS) / (MenuLayout.FADE_ZONE.toFloat() * u)).coerceIn(0f, 1f))
            if (fade < 0.04f) continue
            applyFade(fade)
            when (line.role) {
                MenuLayout.Role.HEADER -> Fit.center(c, dimPaint, it.label.uppercase(), cx, baseline, cy, r, maxS, minS, margin)
                MenuLayout.Role.ROW_LABEL -> {
                    val extra = if (it.accent != null) MenuLayout.DOT_EXTRA.toFloat() * u else 0f
                    val res = Fit.center(c, textPaint, it.label, cx, baseline, cy, r, maxS, minS, margin, extra)
                    if (it.accent != null && res.fits) {
                        dotPaint.color = it.accent
                        c.drawCircle(cx - res.width / 2f - 24f * u, baseline - 0.33f * res.size, 11f * u, dotPaint)
                    }
                }
                MenuLayout.Role.ROW_SUB -> Fit.center(c, dimPaint, subText ?: "", cx, baseline, cy, r, maxS, minS, margin)
                MenuLayout.Role.STEP_LABEL -> Fit.center(c, dimPaint, it.label, cx, baseline, cy, r, maxS, minS, margin)
                MenuLayout.Role.STEP_VALUE -> {
                    val value = it.sub?.invoke() ?: ""
                    // под значением остаётся место для стрелок «‹ ›» по краям хорды
                    val res = Fit.center(c, valuePaint, value, cx, baseline, cy, r, maxS, minS, margin, 150f * u)
                    val arrowDx = (RoundText.halfChord((r - margin).toDouble(), (baseline - cy).toDouble()).toFloat() - 30f * u).coerceIn(70f * u, 0.30f * width)
                    textPaint.textSize = 54f * u
                    c.drawText("‹", cx - arrowDx, baseline, textPaint); c.drawText("›", cx + arrowDx, baseline, textPaint)
                }
            }
            applyFade(1f)
        }
    }

    // ---- затухание: базовая прозрачность кистей запоминается один раз ----------------------------------------------
    private var fade = 1f
    private val baseAlpha = IntArray(4)
    private fun applyFade(f: Float) {
        val paints = arrayOf(textPaint, dimPaint, valuePaint, dotPaint)
        if (baseAlpha[0] == 0) { baseAlpha[0] = 255; baseAlpha[1] = 0x99; baseAlpha[2] = 255; baseAlpha[3] = 255 }
        for (i in paints.indices) paints[i].alpha = (baseAlpha[i] * f).toInt().coerceIn(0, 255)
    }

    // ---- касания ---------------------------------------------------------------------------------------------------
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downX = e.x; downY = e.y; startScroll = scrollY; dragging = false }
            MotionEvent.ACTION_MOVE -> {
                val dy = e.y - downY
                if (!dragging && abs(dy) > slop) dragging = true
                if (dragging) { scrollY = (startScroll - dy).coerceIn(0f, maxScroll()); invalidate() }
            }
            MotionEvent.ACTION_UP -> if (!dragging) tapAt(e.x, e.y)
        }
        return true
    }

    private fun tapAt(x: Float, y: Float) {
        if (y < listTop || y > listBottom) return
        var top = listTop - scrollY
        for (it in items) {
            val h = rowH(it)
            if (y >= top && y < top + h) {
                when (it.kind) {
                    Kind.HEADER -> {}
                    Kind.ROW -> it.onTap?.invoke()
                    Kind.STEPPER -> when {
                        x < width * 0.36f -> it.onStep?.invoke(-1)
                        x > width * 0.64f -> it.onStep?.invoke(+1)
                        else -> it.onTap?.invoke()
                    }
                }
                invalidate()
                return
            }
            top += h
        }
    }
}
