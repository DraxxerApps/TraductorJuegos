package com.draxxer.lectorpantalla

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.view.View
import kotlin.math.max
import kotlin.math.min

/**
 * Capa transparente a pantalla completa que dibuja cada traducción
 * encima de su texto original, con un recuadro oscuro semitransparente.
 * No recibe toques: el juego sigue funcionando debajo.
 */
class TranslationLayer(ctx: Context) : View(ctx) {

    /** rect: posición del texto original en la pantalla (píxeles reales). */
    data class Item(val rect: Rect, val text: String, val lines: Int)

    private var items: List<Item> = emptyList()
    private val loc = IntArray(2)
    private val density = ctx.resources.displayMetrics.density
    private val scaled = ctx.resources.displayMetrics.scaledDensity
    private fun dp(v: Float) = v * density

    private val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(225, 8, 18, 16) }
    private val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1f)
        color = Color.argb(170, 99, 240, 209)
    }
    private val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        typeface = Typeface.DEFAULT_BOLD
    }

    fun setItems(list: List<Item>) {
        items = list
        invalidate()
    }

    fun isEmpty() = items.isEmpty()

    private fun layout(text: String, width: Int, size: Float): StaticLayout {
        tp.textSize = size
        return StaticLayout.Builder.obtain(text, 0, text.length, tp, max(width, 1))
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setIncludePad(false)
            .setLineSpacing(0f, 1f)
            .build()
    }

    override fun onDraw(canvas: Canvas) {
        // Las posiciones vienen en coordenadas de pantalla; se ajustan a esta vista.
        getLocationOnScreen(loc)
        val pad = dp(4f).toInt()
        val minSize = 10f * scaled
        val maxSize = 26f * scaled

        for (it in items) {
            val r = Rect(it.rect)
            r.offset(-loc[0], -loc[1])

            // Ancho: el del texto original, con un mínimo para que quepa algo legible.
            val boxW = min(max(r.width() + 2 * pad, dp(72f).toInt()), width)
            val textW = boxW - 2 * pad

            // Tamaño de letra parecido al original y se reduce hasta que quepa en su alto.
            var size = (r.height().toFloat() / it.lines * 0.78f).coerceIn(minSize, maxSize)
            var sl = layout(it.text, textW, size)
            while (sl.height > r.height() && size > minSize) {
                size = max(minSize, size * 0.9f)
                sl = layout(it.text, textW, size)
            }

            // Si aun así no cabe, el recuadro crece hacia abajo.
            val boxH = max(r.height(), sl.height) + 2 * pad
            var left = r.left - pad
            var top = r.top - pad
            left = left.coerceIn(0, max(0, width - boxW))
            top = top.coerceIn(0, max(0, height - boxH))

            val box = RectF(left.toFloat(), top.toFloat(), (left + boxW).toFloat(), (top + boxH).toFloat())
            canvas.drawRoundRect(box, dp(6f), dp(6f), bg)
            canvas.drawRoundRect(box, dp(6f), dp(6f), border)

            canvas.save()
            canvas.translate(box.left + pad, box.top + pad + (boxH - 2 * pad - sl.height) / 2f)
            sl.draw(canvas)
            canvas.restore()
        }
    }
}
