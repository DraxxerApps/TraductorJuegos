package com.draxxer.lectorpantalla

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import kotlin.math.abs

/**
 * Burbuja flotante encima de los juegos + panel con el texto leído.
 * Toque corto: leer ahora. Pulsación larga: activar/parar lectura automática.
 * Se puede arrastrar a cualquier sitio.
 */
class Overlay(
    private val ctx: Context,
    private val onTap: () -> Unit,
    private val onLongPress: () -> Unit,
) {
    private val wm = ctx.getSystemService(WindowManager::class.java)
    private fun dp(v: Int) = (v * ctx.resources.displayMetrics.density).toInt()

    @Suppress("DEPRECATION")
    private val type =
        if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else WindowManager.LayoutParams.TYPE_PHONE

    private val aqua = Color.parseColor("#63F0D1")
    private val amber = Color.parseColor("#F2B84B")
    private val bubbleBg = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(aqua)
        setStroke(dp(2), Color.WHITE)
    }

    private val bubble = TextView(ctx).apply {
        text = "Aa"
        textSize = 16f
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(Color.parseColor("#06241D"))
        gravity = Gravity.CENTER
        background = bubbleBg
        alpha = 0.85f
    }

    private val bubbleParams = WindowManager.LayoutParams(
        dp(56), dp(56), type,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
        PixelFormat.TRANSLUCENT
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        x = dp(12); y = dp(200)
    }

    private val panelText = TextView(ctx).apply {
        textSize = 15f
        setTextColor(Color.WHITE)
        setTextIsSelectable(false)
        setPadding(dp(14), dp(12), dp(14), dp(12))
    }

    private val header = TextView(ctx).apply {
        textSize = 13f
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(aqua)
        setPadding(dp(14), dp(10), dp(14), 0)
        visibility = View.GONE
    }

    private var mainText = ""
    private var originalText: String? = null
    private var showingOriginal = false

    private val toggleBtn = Button(ctx).apply {
        text = "Original"
        visibility = View.GONE
        setOnClickListener {
            showingOriginal = !showingOriginal
            panelText.text = if (showingOriginal) originalText else mainText
            text = if (showingOriginal) "Traducción" else "Original"
        }
    }

    private val panel = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        background = GradientDrawable().apply {
            cornerRadius = dp(16).toFloat()
            setColor(Color.parseColor("#E60C1D19"))
            setStroke(dp(1), aqua)
        }
        addView(header)
        addView(ScrollView(ctx).apply { addView(panelText) },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(170)))
        val row = LinearLayout(ctx).apply { gravity = Gravity.END }
        row.addView(toggleBtn)
        row.addView(Button(ctx).apply {
            text = "Copiar"
            setOnClickListener {
                val cm = ctx.getSystemService(ClipboardManager::class.java)
                cm.setPrimaryClip(ClipData.newPlainText("texto", panelText.text.toString()))
                Toast.makeText(ctx, "Texto copiado", Toast.LENGTH_SHORT).show()
            }
        })
        row.addView(Button(ctx).apply {
            text = "Cerrar"
            setOnClickListener { hidePanel() }
        })
        addView(row)
    }

    private val panelParams = WindowManager.LayoutParams(
        WindowManager.LayoutParams.MATCH_PARENT,
        WindowManager.LayoutParams.WRAP_CONTENT, type,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
        PixelFormat.TRANSLUCENT
    ).apply {
        gravity = Gravity.BOTTOM
        y = dp(24)
        horizontalMargin = 0.03f
    }

    private var panelShown = false

    init {
        attachDrag()
        wm.addView(bubble, bubbleParams)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachDrag() {
        var startX = 0; var startY = 0
        var touchX = 0f; var touchY = 0f
        var downTime = 0L
        var moved = false
        bubble.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    startX = bubbleParams.x; startY = bubbleParams.y
                    touchX = e.rawX; touchY = e.rawY
                    downTime = System.currentTimeMillis(); moved = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - touchX; val dy = e.rawY - touchY
                    if (abs(dx) > dp(8) || abs(dy) > dp(8)) moved = true
                    if (moved) {
                        bubbleParams.x = startX + dx.toInt()
                        bubbleParams.y = startY + dy.toInt()
                        wm.updateViewLayout(bubble, bubbleParams)
                    }
                }
                MotionEvent.ACTION_UP -> if (!moved) {
                    if (System.currentTimeMillis() - downTime > 500) onLongPress() else onTap()
                }
            }
            true
        }
    }

    /** Mensaje simple (avisos, errores). */
    fun showText(text: String) = showResult(text, null, null)

    /** Resultado: texto principal (traducción), original opcional y cabecera con el idioma. */
    fun showResult(text: String, original: String?, title: String?) {
        mainText = text
        originalText = original
        showingOriginal = false
        panelText.text = text
        header.text = title ?: ""
        header.visibility = if (title.isNullOrEmpty()) View.GONE else View.VISIBLE
        toggleBtn.text = "Original"
        toggleBtn.visibility = if (original != null) View.VISIBLE else View.GONE
        if (!panelShown) {
            wm.addView(panel, panelParams)
            panelShown = true
        }
    }

    fun hidePanel() {
        if (panelShown) {
            wm.removeView(panel)
            panelShown = false
        }
    }

    /** Se esconde un instante para no leerse a sí misma en la captura. */
    fun hideForCapture() {
        bubble.visibility = View.INVISIBLE
        panel.visibility = View.INVISIBLE
    }

    fun restoreAfterCapture() {
        bubble.visibility = View.VISIBLE
        panel.visibility = View.VISIBLE
    }

    fun setAuto(on: Boolean) {
        bubble.text = if (on) "▶" else "Aa"
        bubbleBg.setColor(if (on) amber else aqua)
    }

    fun remove() {
        runCatching { wm.removeView(bubble) }
        hidePanel()
    }
}
