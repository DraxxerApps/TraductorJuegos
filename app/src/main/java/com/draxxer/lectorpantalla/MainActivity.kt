package com.draxxer.lectorpantalla

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat

class MainActivity : ComponentActivity() {

    private lateinit var status: TextView
    private lateinit var history: TextView
    private lateinit var intervalBtn: Button

    private val projectionLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
            val data = r.data
            if (r.resultCode == RESULT_OK && data != null) {
                val i = Intent(this, ScreenReaderService::class.java)
                    .putExtra(ScreenReaderService.EXTRA_CODE, r.resultCode)
                    .putExtra(ScreenReaderService.EXTRA_DATA, data)
                ContextCompat.startForegroundService(this, i)
                toast("Listo. Abre tu juego y toca la burbuja.")
                status.postDelayed({ refresh() }, 500)
            } else {
                toast("Sin permiso de captura no puedo leer la pantalla.")
            }
        }

    private val notifLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { startFlow() }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(48), dp(20), dp(24))
            setBackgroundColor(Color.parseColor("#0C1D19"))
        }
        root.addView(TextView(this).apply {
            text = "Lector de pantalla"
            textSize = 26f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor("#E7C27A"))
        })
        status = TextView(this).apply {
            textSize = 15f
            setTextColor(Color.parseColor("#9DBDB2"))
            setPadding(0, dp(6), 0, dp(14))
        }
        root.addView(status)

        root.addView(button("Iniciar lector") { startFlow() })
        root.addView(button("Detener lector") {
            startService(Intent(this, ScreenReaderService::class.java).setAction(ScreenReaderService.ACTION_STOP))
            status.postDelayed({ refresh() }, 400)
        })

        root.addView(Switch(this).apply {
            text = "Traducir al español"
            textSize = 16f
            setTextColor(Color.WHITE)
            isChecked = Prefs.translate(this@MainActivity)
            setPadding(0, dp(14), 0, dp(2))
            setOnCheckedChangeListener { _, on -> Prefs.setTranslate(this@MainActivity, on) }
        })
        root.addView(TextView(this).apply {
            text = "Detecta el idioma solo. La primera vez que aparece un idioma nuevo descarga su diccionario (unos 30 MB, necesita internet); después traduce sin conexión."
            textSize = 13f
            setTextColor(Color.parseColor("#9DBDB2"))
        })

        root.addView(Switch(this).apply {
            text = "Traducción encima de cada texto"
            textSize = 16f
            setTextColor(Color.WHITE)
            isChecked = Prefs.overText(this@MainActivity)
            setPadding(0, dp(14), 0, dp(2))
            setOnCheckedChangeListener { _, on -> Prefs.setOverText(this@MainActivity, on) }
        })
        root.addView(TextView(this).apply {
            text = "Activado: cada traducción aparece en su sitio sobre el juego (toca la burbuja ✕ para quitarlas). Desactivado: todo sale en el cuadro de abajo."
            textSize = 13f
            setTextColor(Color.parseColor("#9DBDB2"))
        })

        root.addView(Switch(this).apply {
            text = "Leer en voz alta"
            textSize = 16f
            setTextColor(Color.WHITE)
            isChecked = Prefs.speak(this@MainActivity)
            setPadding(0, dp(14), 0, dp(6))
            setOnCheckedChangeListener { _, on -> Prefs.setSpeak(this@MainActivity, on) }
        })

        intervalBtn = button("") {
            val cur = Prefs.interval(this)
            val idx = Prefs.INTERVALS.indexOf(cur)
            val next = Prefs.INTERVALS[(idx + 1) % Prefs.INTERVALS.size]
            Prefs.setInterval(this, next)
            updateInterval()
        }
        root.addView(intervalBtn)
        updateInterval()

        root.addView(TextView(this).apply {
            text = "Historial"
            textSize = 20f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor("#E7C27A"))
            setPadding(0, dp(18), 0, dp(6))
        })
        val row = LinearLayout(this)
        row.addView(button("Copiar todo") {
            val cm = getSystemService(ClipboardManager::class.java)
            cm.setPrimaryClip(ClipData.newPlainText("historial", HistoryStore.read(this)))
            toast("Historial copiado")
        })
        row.addView(button("Borrar") { HistoryStore.clear(this); refresh() })
        root.addView(row)

        history = TextView(this).apply {
            textSize = 14f
            setTextColor(Color.parseColor("#E6F2EC"))
            setTextIsSelectable(true)
            setPadding(0, dp(8), 0, 0)
        }
        root.addView(history)

        setContentView(ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#0C1D19"))
            addView(root)
        })
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        status.text = if (ScreenReaderService.running)
            "Activo. Toca la burbuja para leer; mantenla pulsada para el modo automático."
        else "Parado. Pulsa Iniciar y acepta los permisos."
        val h = HistoryStore.read(this)
        history.text = if (h.isBlank()) "Aún no hay textos leídos." else
            // Lo más reciente arriba
            h.trim().split("\n\n").reversed().joinToString("\n\n")
    }

    private fun updateInterval() {
        intervalBtn.text = "Modo automático: cada ${Prefs.interval(this)} s (tocar para cambiar)"
    }

    /** Pide los permisos en orden: superposición, notificaciones y captura. */
    private fun startFlow() {
        if (ScreenReaderService.running) {
            toast("El lector ya está activo.")
            return
        }
        if (!Settings.canDrawOverlays(this)) {
            toast("Activa \"Mostrar sobre otras apps\" y vuelve aquí.")
            startActivity(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
            )
            return
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            return
        }
        val mpm = getSystemService(MediaProjectionManager::class.java)
        projectionLauncher.launch(mpm.createScreenCaptureIntent())
    }

    private fun button(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label
        isAllCaps = false
        setOnClickListener { onClick() }
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
}
