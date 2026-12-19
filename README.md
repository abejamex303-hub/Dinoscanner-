# 🦖 DinoScan

Escáner de documentos para Android, con un toque de dinosaurios.

> Escaneá tus papeles antes de que se extingan.

**Versión 1.1 (APK de prueba).** La compilación del APK, la cámara y las descargas en Android están pendientes de prueba.

## Funciones

- Captura con la cámara dentro de la app.
- Importación de una o varias imágenes.
- Recorte de 4 esquinas con corrección de perspectiva.
- Giro de la foto antes de recortar.
- Filtros: Original, Jurásico mágico, Gris fósil y Blanco y negro.
- Documentos de varias páginas, que se pueden ordenar y borrar.
- Nombre, búsqueda y borrado de documentos.
- Exportación a PDF, o a JPG de a una página, en `Descargas/DinoScan`.

No incluye reconocimiento de texto (OCR), firma ni sincronización en la nube.

## Requisitos

- Android 10 o posterior.
- Permiso de cámara para sacar fotos desde la app.

## Cómo crear el APK con GitHub

1. Subí todos los archivos del proyecto a tu repositorio, incluida la carpeta `.github`.
2. Abrí la pestaña **Actions** y entrá en **Construir DinoScan APK**.
3. Si no hay una ejecución, tocá **Run workflow**.
4. Cuando termine con la marca verde, abrí la ejecución.
5. En **Artifacts**, descargá **DinoScan-APK**.
6. Extraé el ZIP. Adentro está `app-debug.apk`.

## Instalación

1. Pasá `app-debug.apk` a tu celular y abrilo.
2. Si Android lo pide, permití instalar desde esa fuente. Después podés desactivar ese permiso.
3. Abrí DinoScan.

## Cómo usarla

1. Tocá **📷 Cámara DinoScan** y permití el uso de la cámara. También podés tocar **Elegir de galería**.
2. Tocá **🦖 Capturar** si usás la cámara.
3. Ajustá las 4 esquinas y tocá **Recortar**.
4. Elegí un filtro y tocá **Guardar página**.
5. Para sumar páginas, usá **+ Foto** o **+ Galería**.
6. Tocá **Descargar PDF** o **Descargar JPG**.

## Privacidad y datos

El código de DinoScan no envía tus documentos a ningún servidor propio ni a GitHub. La app los guarda en su almacenamiento del celular. La copia de seguridad de Android está habilitada, así que según los ajustes de tu celular los datos de la app podrían incluirse en ella.

Si desinstalás la app o borrás sus datos, podés perder los documentos. Descargá antes los PDF importantes.

Es una compilación de prueba. Para instalar una versión compilada más adelante, puede que tengas que desinstalar la anterior.

## Solución de problemas

| Problema | Qué hacer |
|---|---|
| La cámara no abre | Revisá **Ajustes > Apps > DinoScan > Permisos > Cámara** (los nombres pueden variar según el celular) y cerrá otras apps que la estén usando. |
| No aparece **Construir DinoScan APK** | Comprobá que exista el archivo `.github/workflows/android.yml`. |
| La compilación termina con una cruz roja | Abrí la ejecución y revisá el paso que falló. |

## Estructura del proyecto

| Archivo | Para qué sirve |
|---|---|
| `app/src/main/assets/index.html` | Pantallas y funciones del escáner |
| `app/src/main/assets/icon.png` | Imagen original del ícono |
| `app/src/main/java/com/dinoscan/app/MainActivity.java` | Cámara, selección de imágenes y descargas |
| `app/src/main/AndroidManifest.xml` | Permisos y configuración |
| `app/src/main/res/drawable/icon.xml` | Ícono |
| `app/build.gradle` | Versión y configuración de compilación |
| `build.gradle` y `settings.gradle` | Configuración raíz de Gradle |
| `.github/workflows/android.yml` | Creación del APK en GitHub |
