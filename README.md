# Volumen L/R — app para Android

Sube o baja el lado **izquierdo (L)** y el **derecho (R)** de tus audífonos por separado,
para todo el audio del teléfono (música, YouTube, Spotify, videos...).
Sirve para compensar el lado izquierdo cuando suena más bajo.

## Qué hace

- Dos controles, uno por lado, de −20 dB a +15 dB (0 = sin cambio).
- Botón **Probar** en cada lado: suena un tono solo por ese lado, para comparar.
- Sigue funcionando con la app cerrada. En la notificación tienes **L −**, **L +** y **Apagar**,
  para corregir rápido cuando el izquierdo se baja.
- Recuerda tu ajuste.

## Cómo funciona en tu Android 8.1 (y sus límites)

Android 8.1 no trae una opción oficial para que una app cambie cada lado por separado.
La app usa dos efectos de audio que vienen dentro del propio Android:

1. Un **balance** interno, que baja un lado sin tocar el otro.
2. Un **refuerzo de volumen**, que sube todo.

Para **subir el izquierdo**, la app sube todo un poco y baja el derecho en la misma
medida, así que el resultado es el izquierdo más fuerte y el derecho igual que antes.
En Android 9 o más nuevo usa otro efecto que ajusta cada lado directamente.

Cosas a saber:

- **Las llamadas telefónicas no pasan por este ajuste.** Es una regla de Android.
- El balance interno lo traen la mayoría de teléfonos, pero algunos fabricantes lo quitan.
  Si es tu caso, la app lo dice en pantalla ("No se pudo activar en este teléfono").
- Si tienes otra app ecualizadora activa, puede quitarle el control. Apágala para probar.
- Si subes mucho el lado débil con el volumen del teléfono al máximo, el sonido se puede
  comprimir. Mejor baja un poco el volumen del teléfono y sube el lado débil.
- No necesita root ni permisos especiales por cable (adb). Solo pide mostrar una notificación.

## Cómo instalarla

No pude generar el archivo instalable (APK) desde aquí, así que hay que compilarlo una vez.
Elige una de estas dos opciones.

### Opción A: con una computadora (Windows, Mac o Linux)

1. Instala **Android Studio** desde la página oficial de Android (developer.android.com/studio).
2. Descomprime `android-volumen-lr.zip`.
3. En Android Studio: **File > Open** y elige la carpeta `android-volumen-lr`.
   La primera vez descarga cosas y tarda varios minutos. Si ofrece actualizar el
   "Android Gradle Plugin", puedes aceptar.
4. En el teléfono, activa la depuración USB:
   - **Ajustes > Sistema > Información del teléfono**, toca 7 veces **Número de compilación**.
   - Vuelve a **Ajustes > Sistema > Opciones de desarrollador** y activa **Depuración por USB**.
5. Conecta el teléfono por cable, acepta el aviso que aparece en el teléfono y pulsa el
   botón verde **▶ Run** en Android Studio. La app se instala y se abre.

Si prefieres el archivo para pasarlo al teléfono: en el menú **Build**, usa la opción para generar el APK (se llama **Build APK(s)** o **Generate APKs**, según la versión).
Queda en `app/build/outputs/apk/debug/app-debug.apk`. Cópialo al teléfono, ábrelo y permite
"Instalar apps desconocidas" para la app con la que lo abras.

### Opción B: sin instalar nada en la computadora (con GitHub)

1. Crea una cuenta gratis en github.com y un repositorio nuevo (puede ser privado).
2. Sube todos los archivos de la carpeta `android-volumen-lr` (botón **Add file > Upload files**).
3. Si la carpeta `.github` no se subió (a veces el navegador la oculta): **Add file > Create new file**,
   nombre `.github/workflows/build-apk.yml`, y pega el contenido de ese archivo.
4. Ve a la pestaña **Actions**, elige **Compilar APK** y pulsa **Run workflow**.
5. Cuando termine (unos minutos), entra a la ejecución y descarga **VolumenLR-apk**.
   Dentro está `app-debug.apk`: pásalo al teléfono e instálalo.

## Cómo usarla

1. Abre **Volumen L/R** y activa el interruptor de arriba. Acepta el permiso de notificaciones si lo pide.
2. Ponte los audífonos. Toca **Probar** en el izquierdo y luego en el derecho.
3. Sube el izquierdo con **+** hasta que los dos tonos suenen igual de fuerte.
4. Pon música para confirmar. Ya puedes cerrar la app.

Si al subir L se oye más fuerte el lado **derecho**, marca **Invertir lados** en Opciones.

## Archivos del proyecto (por si quieres cambiar algo)

- `app/src/main/java/com/volumenlr/app/MainActivity.kt`: la pantalla.
- `app/src/main/java/com/volumenlr/app/BalanceService.kt`: el servicio que mantiene el ajuste y la notificación.
- `app/src/main/java/com/volumenlr/app/ChannelGain.kt`: el ajuste de audio por lado (Android 8 y Android 9+).
- `app/src/main/java/com/volumenlr/app/TestTone.kt`: los tonos de prueba.
- `app/src/main/java/com/volumenlr/app/Prefs.kt`: el rango (−20 a +15 dB) y los ajustes guardados.
