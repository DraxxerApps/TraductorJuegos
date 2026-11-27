package com.draxxer.lectorpantalla

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Ajustes sencillos guardados en el móvil. */
object Prefs {
    private const val NAME = "ajustes"
    val INTERVALS = intArrayOf(2, 3, 5, 10)

    fun speak(ctx: Context) = ctx.getSharedPreferences(NAME, 0).getBoolean("speak", false)
    fun setSpeak(ctx: Context, v: Boolean) =
        ctx.getSharedPreferences(NAME, 0).edit().putBoolean("speak", v).apply()

    fun translate(ctx: Context) = ctx.getSharedPreferences(NAME, 0).getBoolean("translate", true)
    fun setTranslate(ctx: Context, v: Boolean) =
        ctx.getSharedPreferences(NAME, 0).edit().putBoolean("translate", v).apply()

    /** true: traducción encima de cada texto. false: en el cuadro de abajo. */
    fun overText(ctx: Context) = ctx.getSharedPreferences(NAME, 0).getBoolean("overText", true)
    fun setOverText(ctx: Context, v: Boolean) =
        ctx.getSharedPreferences(NAME, 0).edit().putBoolean("overText", v).apply()

    /** Idioma del juego (código ML Kit, p. ej. "en"). Se traduce siempre al español. */
    fun sourceLang(ctx: Context) = ctx.getSharedPreferences(NAME, 0).getString("source", "en") ?: "en"
    fun setSourceLang(ctx: Context, v: String) =
        ctx.getSharedPreferences(NAME, 0).edit().putString("source", v).apply()

    fun interval(ctx: Context) = ctx.getSharedPreferences(NAME, 0).getInt("interval", 3)
    fun setInterval(ctx: Context, v: Int) =
        ctx.getSharedPreferences(NAME, 0).edit().putInt("interval", v).apply()
}

/** Historial de textos leídos, en un archivo de texto privado de la app. */
object HistoryStore {
    private const val FILE = "historial.txt"
    private const val MAX_BYTES = 500_000L
    private const val KEEP_BYTES = 300_000

    private fun file(ctx: Context) = File(ctx.filesDir, FILE)

    @Synchronized
    fun add(ctx: Context, text: String) {
        val f = file(ctx)
        val stamp = SimpleDateFormat("dd/MM HH:mm:ss", Locale("es", "ES")).format(Date())
        f.appendText("[$stamp]\n$text\n\n")
        if (f.length() > MAX_BYTES) {
            val all = f.readText()
            f.writeText(all.takeLast(KEEP_BYTES))
        }
    }

    @Synchronized
    fun read(ctx: Context): String = file(ctx).let { if (it.exists()) it.readText() else "" }

    @Synchronized
    fun clear(ctx: Context) { file(ctx).delete() }
}
