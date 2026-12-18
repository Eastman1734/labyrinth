package dev.labyrinth.watch

import android.content.Context
import android.graphics.Canvas
import android.view.View

/**
 * Слой сцены: рисуется ОДИН раз в аппаратную текстуру (LAYER_TYPE_HARDWARE), дальше его только сдвигают через
 * translationX/Y — это меняет лишь матрицу композитинга, содержимое не перерисовывается и не перезаписывается.
 * Перерисовка — только явным invalidate() при смене лабиринта.
 * Геометрия остаётся векторной: текстура строится на родной сетке экрана (1:1), без масштабирования растра.
 */
internal class LayerView(context: Context, private val painter: (Canvas, Float, Float) -> Unit) : View(context) {
    init {
        setLayerType(LAYER_TYPE_HARDWARE, null)
        isClickable = false
    }

    override fun onDraw(canvas: Canvas) = painter(canvas, width / 2f, height / 2f)
}
