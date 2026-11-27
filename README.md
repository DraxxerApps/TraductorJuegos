# Lector de pantalla (Android)

App que se queda en segundo plano y lee el texto de la pantalla de tus juegos con OCR (ML Kit de Google). El reconocimiento se hace en el propio móvil, sin internet.

## Qué hace

- Muestra una **burbuja flotante** encima de cualquier juego. Puedes arrastrarla.
  - **Toque corto:** lee la pantalla en ese momento.
  - **Pulsación larga:** activa o para el **modo automático**. La burbuja se pone naranja y lee cada X segundos. Solo te avisa cuando el texto cambia.
- El texto aparece en un **panel** abajo, con botones para **Copiar** y **Cerrar**.
- Guarda todo en un **historial** con fecha y hora, que puedes ver, copiar o borrar desde la app.
- **Traducción en su sitio** (modo por defecto). Cada texto del juego se tapa con un recuadro oscuro semitransparente que lleva su traducción, en la misma posición y con un tamaño de letra parecido. Si hay varios textos, cada uno lleva la suya.
  - Mientras se ven las traducciones, la burbuja muestra **✕**. Tócala para quitarlas.
  - Los recuadros no bloquean el juego: los toques pasan a través.
  - En modo automático, las traducciones se actualizan solas cuando cambia el texto.
  - Si prefieres el cuadro de abajo, desactiva "Traducción encima de cada texto" en la app.
- **Traduce al español desde el idioma que elijas** en el desplegable "Idioma del juego". Por defecto está en inglés.
  - Al elegir un idioma se descargan su diccionario y el de español (unos 30 MB cada uno, necesita internet). Después traduce sin conexión.
  - La app muestra si está "✓ Listo para traducir". El botón "Borrar los que no uso" libera el espacio de los idiomas que no necesitas.
  - La traducción se puede desactivar en la app.
- Opción de **leer en voz alta** en español (lee la traducción).
- Funciona en vertical y en horizontal.

## Cómo instalarla

1. Instala **Android Studio**, que es gratis.
2. Descomprime esta carpeta y ábrela con *File → Open*. La primera vez descarga lo necesario y tarda unos minutos.
3. En el móvil, activa las **Opciones de desarrollador** y la **Depuración USB**. Para activarlas, ve a *Ajustes → Información del teléfono* y toca 7 veces en *Número de compilación*.
4. Conecta el móvil por USB y pulsa ▶ **Run** en Android Studio.

## Primer uso

1. Abre la app y pulsa **Iniciar lector**.
2. Te pedirá, en este orden:
   - **Mostrar sobre otras apps**: actívalo para "Lector de pantalla" y vuelve a la app.
   - **Notificaciones**: acepta.
   - **Captura de pantalla**: elige *Pantalla completa* y acepta.
3. Abre tu juego y toca la burbuja.

Para pararla, usa el botón **Detener** de la notificación o el de la app.

## Notas

- Android pide el permiso de captura cada vez que inicias el lector. Es una medida de seguridad del sistema y no se puede saltar.
- La burbuja y el panel se esconden ¼ de segundo al leer, para que la app no se lea a sí misma.
- El OCR lee alfabeto latino (español, inglés…). No lee japonés, chino ni coreano.
- Algunos juegos bloquean las capturas de pantalla. En esos juegos la imagen sale negra y no se puede leer nada.
- Requiere Android 8.0 o superior.

## Archivos

- `MainActivity.kt`: pantalla principal, con los permisos, los ajustes y el historial.
- `ScreenReaderService.kt`: el servicio en segundo plano, que hace la captura, el OCR y la voz.
- `Overlay.kt`: la burbuja flotante y el panel de texto.
- `Prefs.kt`: los ajustes y el historial guardado.
