# DinoScan Android

Proyecto Android nativo inicial para envolver la interfaz DinoScan existente y habilitar funciones del dispositivo.

## Compilación

El workflow **Construir DinoScan APK** compila automáticamente con GitHub Actions. También puede ejecutarse manualmente desde Actions → Construir DinoScan APK → Run workflow. El APK de depuración aparece como artefacto `DinoScan-APK`.

## Funciones integradas en esta fase
- Interfaz web original pulida en WebView.
- Selección de imágenes desde galería y selección múltiple.
- Captura mediante aplicación de cámara del dispositivo cuando el selector solicita captura.
- Guardado de PDF/JPG en `Descargas/DinoScan` mediante MediaStore.
- Compartir archivos mediante el menú nativo de Android.

## Notas
- Esta es una nueva base Android, no una recuperación del proyecto fuente original.
- La cámara web en vivo usa `getUserMedia`; la captura nativa se ofrece como alternativa mediante el selector de archivos.
- La persistencia de documentos de la interfaz usa IndexedDB dentro del WebView. Exportá los documentos importantes.
- Android 10 (API 29) o superior es necesario para el guardado mediante MediaStore.
- Aún requiere prueba en dispositivo físico, especialmente cámara, selección múltiple, guardado y compartir.


## Identidad visual
- Icono DinoScan Premium: esqueleto de dinosaurio en marfil, fondo negro y elementos de escaneo cian.
- Incluye iconos launcher legacy y adaptive icons para Android 8.0+.
