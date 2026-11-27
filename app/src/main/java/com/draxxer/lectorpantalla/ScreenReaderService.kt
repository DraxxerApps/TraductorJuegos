package com.draxxer.lectorpantalla

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.util.DisplayMetrics
import android.view.WindowManager
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.IntentCompat
import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.languageid.LanguageIdentificationOptions
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.Locale

/**
 * Servicio en segundo plano: mantiene la captura de pantalla (con permiso del usuario),
 * lee el texto con ML Kit y lo muestra en la burbuja flotante.
 */
class ScreenReaderService : Service(), TextToSpeech.OnInitListener {

    companion object {
        const val EXTRA_CODE = "code"
        const val EXTRA_DATA = "data"
        const val ACTION_STOP = "com.draxxer.lectorpantalla.STOP"
        private const val CHANNEL = "lector"
        private const val NOTIF_ID = 1
        @Volatile var running = false
    }

    private var projection: MediaProjection? = null
    private var display: VirtualDisplay? = null
    private var reader: ImageReader? = null
    private var lastImage: Image? = null
    private val lock = Any()
    private var curW = 0
    private var curH = 0

    private lateinit var bgThread: HandlerThread
    private lateinit var bg: Handler
    private val main = Handler(Looper.getMainLooper())

    private var overlay: Overlay? = null
    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    private var tts: TextToSpeech? = null
    private var ttsReady = false

    private var auto = false
    private var busy = false
    private var lastText = ""

    private val autoTick = object : Runnable {
        override fun run() {
            if (!auto) return
            capture(manual = false)
            main.postDelayed(this, Prefs.interval(this@ScreenReaderService) * 1000L)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (running) return START_NOT_STICKY

        // 1) Primero la notificación en primer plano (obligatorio antes de capturar).
        ServiceCompat.startForeground(
            this, NOTIF_ID, buildNotification(),
            if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION else 0
        )

        val code = intent?.getIntExtra(EXTRA_CODE, 0) ?: 0
        val data = intent?.let { IntentCompat.getParcelableExtra(it, EXTRA_DATA, Intent::class.java) }
        if (data == null) {
            stopSelf()
            return START_NOT_STICKY
        }

        bgThread = HandlerThread("captura").also { it.start() }
        bg = Handler(bgThread.looper)

        // 2) Permiso de captura que el usuario aceptó en la pantalla principal.
        val mpm = getSystemService(MediaProjectionManager::class.java)
        val proj = mpm.getMediaProjection(code, data)
        projection = proj
        proj.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() { main.post { stopSelf() } }
        }, main)

        startDisplay(proj)

        overlay = Overlay(this, onTap = { onBubbleTap() }, onLongPress = { toggleAuto() })
        tts = TextToSpeech(this, this)
        running = true
        return START_NOT_STICKY
    }

    // ---------- Captura ----------

    private fun screenSize(): Triple<Int, Int, Int> {
        val wm = getSystemService(WindowManager::class.java)
        val dpi = resources.displayMetrics.densityDpi
        return if (Build.VERSION.SDK_INT >= 30) {
            val b = wm.currentWindowMetrics.bounds
            Triple(b.width(), b.height(), dpi)
        } else {
            val m = DisplayMetrics()
            @Suppress("DEPRECATION") wm.defaultDisplay.getRealMetrics(m)
            Triple(m.widthPixels, m.heightPixels, dpi)
        }
    }

    private fun newReader(w: Int, h: Int): ImageReader {
        val r = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 3)
        r.setOnImageAvailableListener({ rd ->
            val img = try { rd.acquireLatestImage() } catch (e: IllegalStateException) { null }
                ?: return@setOnImageAvailableListener
            synchronized(lock) {
                lastImage?.close()
                lastImage = img
            }
        }, bg)
        curW = w; curH = h
        return r
    }

    private fun startDisplay(proj: MediaProjection) {
        val (w, h, dpi) = screenSize()
        val r = newReader(w, h)
        reader = r
        display = proj.createVirtualDisplay(
            "lector", w, h, dpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            r.surface, null, bg
        )
    }

    /** Si el juego gira a horizontal, ajusta el tamaño de la captura. */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val vd = display ?: return
        val (w, h, dpi) = screenSize()
        if (w == curW && h == curH) return
        overlay?.clearBoxes()
        lastText = ""
        val old = reader
        synchronized(lock) { lastImage?.close(); lastImage = null }
        val r = newReader(w, h)
        reader = r
        vd.resize(w, h, dpi)
        vd.surface = r.surface
        old?.close()
    }

    private fun Image.toBitmap(): Bitmap {
        val plane = planes[0]
        val pixelStride = plane.pixelStride
        val rowStride = plane.rowStride
        val padded = Bitmap.createBitmap(rowStride / pixelStride, height, Bitmap.Config.ARGB_8888)
        plane.buffer.rewind()
        padded.copyPixelsFromBuffer(plane.buffer)
        if (padded.width == width) return padded
        val exact = Bitmap.createBitmap(padded, 0, 0, width, height)
        padded.recycle()
        return exact
    }

    private fun capture(manual: Boolean) {
        if (busy) return
        busy = true
        overlay?.hideForCapture()
        // Damos un momento para que la burbuja desaparezca de la imagen.
        main.postDelayed({
            val bmp = synchronized(lock) { lastImage?.let { runCatching { it.toBitmap() }.getOrNull() } }
            overlay?.restoreAfterCapture()
            if (bmp == null) {
                busy = false
                if (manual) overlay?.showText("Aún no hay imagen de la pantalla. Prueba otra vez.")
                return@postDelayed
            }
            recognizer.process(InputImage.fromBitmap(bmp, 0))
                .addOnSuccessListener { res ->
                    // Cada bloque de texto por separado, con su posición en pantalla.
                    // Se unen las líneas de cada bloque para traducir frases completas.
                    val blocks = res.textBlocks.mapNotNull { b ->
                        val box = b.boundingBox ?: return@mapNotNull null
                        val t = b.lines.joinToString(" ") { it.text.trim() }.trim()
                        if (t.length < 2) null else Block(Rect(box), t, b.lines.size.coerceAtLeast(1))
                    }
                    handleBlocks(blocks, manual)
                }
                .addOnFailureListener { if (manual) overlay?.showText("No he podido leer la pantalla.") }
                .addOnCompleteListener { bmp.recycle(); busy = false }
        }, 250)
    }

    /** Un trozo de texto detectado: dónde está, qué pone y cuántas líneas ocupa. */
    data class Block(val rect: Rect, val text: String, val lines: Int)

    /** Resultado de un bloque: traducción (o null si no hacía falta) e idioma detectado. */
    private data class Result(val block: Block, val translated: String?, val lang: String?)

    private fun normalize(s: String) = s.replace(Regex("\\s+"), " ").trim()

    private fun handleBlocks(blocks: List<Block>, manual: Boolean) {
        val joined = blocks.joinToString("\n") { it.text }
        if (blocks.isEmpty()) {
            if (!manual) {
                // En automático, si ya no hay texto, se quitan las traducciones viejas.
                if (lastText.isNotEmpty()) { lastText = ""; overlay?.clearBoxes() }
            } else overlay?.showText("No he encontrado texto en la pantalla.")
            return
        }
        // En modo automático solo actúa cuando el texto cambia.
        if (!manual && normalize(joined) == normalize(lastText)) return
        lastText = joined

        if (!Prefs.translate(this)) {
            deliver(blocks.map { Result(it, null, null) })
            return
        }
        val results = arrayOfNulls<Result>(blocks.size)
        var pending = blocks.size
        blocks.forEachIndexed { i, b ->
            translateOne(b.text) { translated, lang ->
                results[i] = Result(b, translated, lang)
                pending--
                if (pending == 0) deliver(results.filterNotNull())
            }
        }
    }

    // ---------- Idioma y traducción ----------

    private val langId = LanguageIdentification.getClient(
        LanguageIdentificationOptions.Builder().setConfidenceThreshold(0.4f).build()
    )
    private val translators = HashMap<String, Translator>()
    private val readyModels = HashSet<String>()
    /** Descargas en curso: todos los textos del mismo idioma esperan a la misma. */
    private val downloads = HashMap<String, Task<Void>>()

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_LONG).show()

    /**
     * Se asegura de que el idioma está descargado, una sola vez por idioma.
     * Para traducir hacen falta dos diccionarios: el del idioma original y el español.
     */
    private fun ensureModel(src: String, name: String, tr: Translator): Task<Void> {
        if (src in readyModels) return Tasks.forResult<Void>(null)
        downloads[src]?.let { return it }

        var noticed = false
        val notice = Runnable {
            noticed = true
            overlay?.setDownloading(true)
            toast("Descargando $name y español para traducir (solo la primera vez, puede tardar 1-2 minutos)…")
        }
        val slow = Runnable {
            toast("La descarga de $name sigue en marcha. Comprueba tu conexión; con Wi-Fi va mejor.")
        }
        main.postDelayed(notice, 800)
        main.postDelayed(slow, 60_000)

        val task = tr.downloadModelIfNeeded(DownloadConditions.Builder().build())
            .addOnSuccessListener {
                readyModels.add(src)
                if (noticed) toast("$name listo. Ya puedes traducir.")
            }
            .addOnFailureListener { e ->
                toast("No se pudo descargar $name: ${e.message ?: e.javaClass.simpleName}")
            }
            .addOnCompleteListener {
                main.removeCallbacks(notice)
                main.removeCallbacks(slow)
                downloads.remove(src)
                overlay?.setDownloading(downloads.isNotEmpty())
            }
        downloads[src] = task
        return task
    }

    private fun langName(code: String): String =
        Locale.forLanguageTag(code).getDisplayLanguage(Locale("es", "ES"))
            .replaceFirstChar { it.uppercase() }.ifEmpty { code }

    /** Detecta el idioma de un texto y lo traduce al español. Siempre llama a [done] una vez. */
    private fun translateOne(text: String, done: (String?, String?) -> Unit) {
        langId.identifyLanguage(text)
            .addOnSuccessListener { code ->
                if (code == "und" || code == "es" || code.startsWith("es-")) {
                    done(null, if (code == "und") null else "es"); return@addOnSuccessListener
                }
                val src = TranslateLanguage.fromLanguageTag(code)
                if (src == null) { done(null, code); return@addOnSuccessListener }
                val tr = translators.getOrPut(src) {
                    Translation.getClient(
                        TranslatorOptions.Builder()
                            .setSourceLanguage(src)
                            .setTargetLanguage(TranslateLanguage.SPANISH)
                            .build()
                    )
                }
                val name = langName(code)
                ensureModel(src, name, tr)
                    .addOnSuccessListener {
                        tr.translate(text)
                            .addOnSuccessListener { out -> done(out, code) }
                            .addOnFailureListener { e ->
                                toast("Error al traducir: ${e.message ?: e.javaClass.simpleName}")
                                done(null, code)
                            }
                    }
                    .addOnFailureListener { done(null, code) }
            }
            .addOnFailureListener { done(null, null) }
    }

    private fun deliver(results: List<Result>) {
        val shown = results.joinToString("\n") { it.translated ?: it.block.text }
        val original = results.joinToString("\n") { it.block.text }
        val translatedAny = results.any { it.translated != null }
        // Idioma principal: el que más bloques tiene.
        val mainLang = results.mapNotNull { it.lang }.groupingBy { it }.eachCount()
            .maxByOrNull { it.value }?.key
        val title = when {
            !Prefs.translate(this) -> null
            mainLang == null -> "Idioma no detectado"
            mainLang == "es" -> "Español"
            translatedAny -> "${langName(mainLang)} → Español"
            else -> "${langName(mainLang)}: no se puede traducir"
        }

        HistoryStore.add(this, buildString {
            if (title != null) append("[$title]\n")
            append(shown)
            if (translatedAny) append("\n— Original —\n").append(original)
        })

        if (Prefs.overText(this)) {
            // Cada traducción encima de su texto original.
            overlay?.showBoxes(results.map {
                TranslationLayer.Item(it.block.rect, it.translated ?: it.block.text, it.block.lines)
            })
        } else {
            overlay?.showResult(shown, if (translatedAny) original else null, title)
        }

        if (Prefs.speak(this) && ttsReady) {
            tts?.speak(shown, TextToSpeech.QUEUE_FLUSH, null, "lectura")
        }
    }

    /** Toque en la burbuja: si hay traducciones encima del juego, las quita; si no, traduce. */
    private fun onBubbleTap() {
        val o = overlay ?: return
        if (!auto && o.hasBoxes()) o.clearBoxes() else capture(manual = true)
    }

    private fun toggleAuto() {
        auto = !auto
        overlay?.setAuto(auto)
        main.removeCallbacks(autoTick)
        if (auto) main.post(autoTick)
    }

    // ---------- Voz ----------

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts?.language = Locale("es", "ES")
            ttsReady = true
        }
    }

    // ---------- Notificación ----------

    private fun buildNotification(): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, "Lector de pantalla", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val stop = PendingIntent.getService(
            this, 1,
            Intent(this, ScreenReaderService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val open = PendingIntent.getActivity(
            this, 2, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setContentTitle("Lector de pantalla activo")
            .setContentText("Toca la burbuja para leer. Mantén pulsado para modo automático.")
            .setContentIntent(open)
            .addAction(0, "Detener", stop)
            .setOngoing(true)
            .build()
    }

    override fun onDestroy() {
        running = false
        auto = false
        main.removeCallbacksAndMessages(null)
        overlay?.remove()
        display?.release()
        reader?.close()
        synchronized(lock) { lastImage?.close(); lastImage = null }
        projection?.stop()
        tts?.shutdown()
        recognizer.close()
        langId.close()
        translators.values.forEach { it.close() }
        translators.clear()
        if (::bgThread.isInitialized) bgThread.quitSafely()
        super.onDestroy()
    }
}
