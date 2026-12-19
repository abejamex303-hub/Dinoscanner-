# DinoScan Android (v2.0)

Escáner de documentos para Android. Envuelve la interfaz web de DinoScan (`app/src/main/assets/index.html`) en una app nativa.

## Compilar
El workflow **Construir DinoScan APK** compila con GitHub Actions al subir cambios, o a mano desde Actions → Construir DinoScan APK → Run workflow. El APK aparece como artefacto `DinoScan-APK`.
La app se firma siempre con la misma llave (`app/dinoscan.p12`), así que cada APK nuevo se instala **encima** del anterior sin perder los documentos.
> Si ya tenías instalada una versión firmada con otra llave, desinstalala una sola vez antes de instalar esta.

## Qué cambió en la 2.0

### Errores corregidos
- **No compilaba**: `MainActivity` usaba `FileChooserParams` sin importarlo.
- **La cámara en vivo nunca abría**: la página se cargaba como `file://`, que no es un contexto seguro. Ahora se sirve por `https://appassets.androidplatform.net` con `WebViewAssetLoader`.
- **El botón Atrás no dejaba salir** de la app. Ahora retrocede por las pantallas y sale desde el inicio.
- **Se cerraba en Android 6 a 9** al guardar (usaba `MediaStore.Downloads`, que existe desde Android 10). Ahora hay una vía para versiones viejas.
- **Android 15**: el encabezado quedaba tapado por la barra de estado. Se respetan los márgenes del sistema.
- **Cámara del sistema**: se pide el permiso antes de abrirla (sin eso fallaba) y ya no deja fotos vacías en la galería.
- **Compartir** ya no llena Descargas de copias; usa un archivo temporal.
- **Memoria**: las fotos completas ya no se cargan todas al abrir la app (solo miniaturas), así que aguanta muchos documentos.
- La cámara se vuelve a abrir sola al volver a la app, y se corrigieron restos de código ajenos (`<title>` fuera de `<head>`, etc.).

### Mejoras al estilo CamScanner
- Ícono propio de la app.
- Filtros renovados: **Jurásico mágico** (misma curva que Gris fósil pero con color), **Aclarar**, **B/N suave**, **Blanco y negro** (con limpieza de motitas) y **Color vivo** (aplana sombras sin blanquear fotos). **Gris fósil** queda igual.
- Control de **Contraste** además del de Brillo.
- **Lupa** al mover las esquinas del recorte.
- **Modo lote**: sigue abriendo la cámara después de guardar cada página.
- **Flash** (si el celular lo permite).
- Más resolución: hasta 2600 px de entrada y 2200 px de salida, JPEG al 90 %.
- PDF en **A4, Carta o tamaño de la foto**, con la hoja horizontal automática.
- Por página: **girar**, **ver en grande**, subir, bajar y borrar.
- **Descargar JPG** guarda todas las páginas de una vez.
- **Editar página** permite agregar texto y firmas escaneadas, moverlas y cambiar su tamaño; las anotaciones se incluyen al descargar o compartir el PDF.
- **Firmas reutilizables**: las imágenes escaneadas se procesan con fondo transparente y se guardan en la app.
- **Importar PDF**: convierte las primeras 40 páginas del archivo en páginas editables dentro de DinoScan.

## Pendiente (requiere pruebas en un celular real)
- OCR (texto buscable), marca de agua, PDF con contraseña y copia de seguridad en la nube.
- Probar en dispositivo físico: cámara en vivo, flash, selección múltiple, guardado y compartir.
