package com.dinoscan.app;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ContentValues;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.Base64;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.pdf.PdfRenderer;
import android.os.ParcelFileDescriptor;
import android.view.WindowInsets;
import android.webkit.JavascriptInterface;
import android.webkit.PermissionRequest;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

import androidx.core.content.FileProvider;
import androidx.webkit.WebViewAssetLoader;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

import org.json.JSONArray;
import org.json.JSONObject;

public class MainActivity extends Activity {
    private static final String APP_HOST = "appassets.androidplatform.net";
    private static final int FILE_REQUEST = 4102;
    private static final int CAMERA_PERMISSION = 4103;
    private static final int CAPTURE_PERMISSION = 4104;
    private static final int STORAGE_PERMISSION = 4105;

    private WebView webView;
    private ValueCallback<Uri[]> fileCallback;
    private Uri cameraOutput;
    private PermissionRequest pendingWebPermission;
    private WebChromeClient.FileChooserParams pendingCaptureParams;
    private boolean pendingPdfImport;
    private byte[] pendingBytes;
    private String pendingName;
    private String pendingType;

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);
        webView = new WebView(this);
        webView.setBackgroundColor(0xFF0B1411);
        setContentView(webView);

        // En Android 15 la app se dibuja bajo las barras del sistema: dejamos ese espacio libre.
        webView.setOnApplyWindowInsetsListener((v, insets) -> {
            v.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                    insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            return insets.consumeSystemWindowInsets();
        });

        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(true);
        settings.setMediaPlaybackRequiresUserGesture(true);
        webView.addJavascriptInterface(new AndroidSaver(), "AndroidSaver");

        // La interfaz se sirve desde https://appassets.androidplatform.net (contexto seguro),
        // que es lo que exige Android para abrir la cámara en vivo con getUserMedia.
        final WebViewAssetLoader loader = new WebViewAssetLoader.Builder()
                .addPathHandler("/assets/", new WebViewAssetLoader.AssetsPathHandler(this))
                .build();
        webView.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                return loader.shouldInterceptRequest(request.getUrl());
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return !APP_HOST.equals(request.getUrl().getHost());
            }
        });

        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onPermissionRequest(final PermissionRequest request) {
                runOnUiThread(() -> {
                    boolean fromApp = APP_HOST.equals(request.getOrigin().getHost());
                    boolean wantsCamera = false;
                    for (String resource : request.getResources()) {
                        if (PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(resource)) wantsCamera = true;
                    }
                    if (!fromApp || !wantsCamera) {
                        request.deny();
                        return;
                    }
                    if (Build.VERSION.SDK_INT < 23
                            || checkSelfPermission(android.Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                        request.grant(new String[]{PermissionRequest.RESOURCE_VIDEO_CAPTURE});
                    } else {
                        pendingWebPermission = request;
                        requestPermissions(new String[]{android.Manifest.permission.CAMERA}, CAMERA_PERMISSION);
                    }
                });
            }

            @Override
            public void onPermissionRequestCanceled(PermissionRequest request) {
                if (pendingWebPermission == request) pendingWebPermission = null;
            }

            @Override
            public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback, FileChooserParams params) {
                if (fileCallback != null) fileCallback.onReceiveValue(null);
                fileCallback = callback;
                launchPicker(params);
                return true;
            }
        });
        webView.loadUrl("https://" + APP_HOST + "/assets/index.html");
    }

    /** Elige entre cámara (si el campo pide "capture") y galería. */
    private void launchPicker(WebChromeClient.FileChooserParams params) {
        boolean capture = params != null && params.isCaptureEnabled();
        if (capture && Build.VERSION.SDK_INT >= 23
                && checkSelfPermission(android.Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            // Sin este permiso, abrir la cámara del sistema falla porque la app declara CAMERA.
            pendingCaptureParams = params;
            requestPermissions(new String[]{android.Manifest.permission.CAMERA}, CAPTURE_PERMISSION);
            return;
        }
        launchPickerNow(params, capture);
    }

    private void launchPickerNow(WebChromeClient.FileChooserParams params, boolean capture) {
        cameraOutput = null;
        Intent intent;
        pendingPdfImport = false;
        if (capture) {
            try {
                File dir = new File(getCacheDir(), "camera");
                if (!dir.exists()) dir.mkdirs();
                File[] old = dir.listFiles();
                if (old != null) for (File f : old) f.delete();
                File photo = new File(dir, "DinoScan_" + System.currentTimeMillis() + ".jpg");
                cameraOutput = FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", photo);
                intent = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
                intent.putExtra(MediaStore.EXTRA_OUTPUT, cameraOutput);
                intent.setClipData(ClipData.newRawUri("", cameraOutput));
                intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            } catch (Exception e) {
                cameraOutput = null;
                finishFileResult(null);
                return;
            }
        } else {
            Intent picker = new Intent(Intent.ACTION_GET_CONTENT);
            picker.addCategory(Intent.CATEGORY_OPENABLE);
            boolean pdf = false;
            if (params != null) {
                    for (String accept : params.getAcceptTypes()) {
                        if ("application/pdf".equalsIgnoreCase(accept) || accept.toLowerCase().endsWith(".pdf")) {
                            pdf = true;
                            break;
                        }
                    }
            }
            pendingPdfImport = pdf;
            picker.setType(pdf ? "application/pdf" : "image/*");
            boolean multiple = params != null
                    && params.getMode() == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE;
            picker.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, multiple);
            intent = Intent.createChooser(picker, "Elegir imagen");
        }
        try {
            startActivityForResult(intent, FILE_REQUEST);
        } catch (ActivityNotFoundException e) {
            cameraOutput = null;
            finishFileResult(null);
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != FILE_REQUEST) return;
        Uri[] result = null;
        if (resultCode == RESULT_OK) {
            if (cameraOutput != null) {
                result = new Uri[]{cameraOutput};
            } else if (data != null && data.getClipData() != null) {
                int count = data.getClipData().getItemCount();
                result = new Uri[count];
                for (int i = 0; i < count; i++) result[i] = data.getClipData().getItemAt(i).getUri();
            } else if (data != null && data.getData() != null) {
                result = new Uri[]{data.getData()};
            }
        }
        cameraOutput = null;
        if (pendingPdfImport && result != null && result.length > 0) {
            Uri uri = result[0];
            pendingPdfImport = false;
            if (fileCallback != null) {
                fileCallback.onReceiveValue(null);
                fileCallback = null;
            }
            importPdfPages(uri);
            return;
        }
        pendingPdfImport = false;
        finishFileResult(result);
    }

    private void finishFileResult(Uri[] uris) {
        if (fileCallback != null) {
            fileCallback.onReceiveValue(uris);
            fileCallback = null;
        }
    }

    private void importPdfPages(Uri uri) {
        new Thread(() -> {
            File temp = null;
            try (InputStream input = getContentResolver().openInputStream(uri)) {
                if (input == null) throw new IOException("No se pudo abrir el PDF");
                temp = new File(getCacheDir(), "dinoscan-import-" + System.currentTimeMillis() + ".pdf");
                try (FileOutputStream output = new FileOutputStream(temp)) {
                    byte[] buffer = new byte[8192];
                    int read;
                    while ((read = input.read(buffer)) != -1) output.write(buffer, 0, read);
                }
                try (ParcelFileDescriptor descriptor = ParcelFileDescriptor.open(temp, ParcelFileDescriptor.MODE_READ_ONLY);
                     PdfRenderer renderer = new PdfRenderer(descriptor)) {
                    JSONObject response = new JSONObject();
                    response.put("name", pdfDisplayName(uri));
                    JSONArray pages = new JSONArray();
                    int count = Math.min(renderer.getPageCount(), 40);
                    for (int i = 0; i < count; i++) {
                        try (PdfRenderer.Page page = renderer.openPage(i)) {
                            float scale = Math.min(1f, 1600f / Math.max(page.getWidth(), page.getHeight()));
                            int width = Math.max(1, Math.round(page.getWidth() * scale));
                            int height = Math.max(1, Math.round(page.getHeight() * scale));
                            Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
                            Canvas canvas = new Canvas(bitmap);
                            canvas.drawColor(0xFFFFFFFF);
                            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                            ByteArrayOutputStream jpeg = new ByteArrayOutputStream();
                            bitmap.compress(Bitmap.CompressFormat.JPEG, 88, jpeg);
                            bitmap.recycle();
                            JSONObject item = new JSONObject();
                            item.put("data", "data:image/jpeg;base64," + Base64.encodeToString(jpeg.toByteArray(), Base64.NO_WRAP));
                            item.put("w", width);
                            item.put("h", height);
                            pages.put(item);
                        }
                    }
                    response.put("pages", pages);
                    if (renderer.getPageCount() > count) response.put("truncated", true);
                    final String json = response.toString();
                    runOnUiThread(() -> webView.evaluateJavascript("window.__dinoPdfImported(" + json + ")",
                        value -> { }));
                }
            } catch (Exception e) {
                runOnUiThread(() -> webView.evaluateJavascript(
                    "window.__dinoPdfImported({error:" + JSONObject.quote("No se pudo abrir el PDF.") + "})",
                    value -> { }));
            } finally {
                if (temp != null) temp.delete();
            }
        }).start();
    }

    private String pdfDisplayName(Uri uri) {
        String name = null;
        try (android.database.Cursor cursor = getContentResolver().query(
                uri, new String[]{android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) name = cursor.getString(0);
        } catch (Exception ignored) {}
        if (name == null || name.trim().isEmpty()) name = "Documento PDF";
        name = name.replaceAll("\\.[pP][dD][fF]$", "").trim();
        return name.isEmpty() ? "Documento PDF" : name;
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        boolean granted = grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED;
        if (requestCode == CAMERA_PERMISSION && pendingWebPermission != null) {
            PermissionRequest request = pendingWebPermission;
            pendingWebPermission = null;
            if (granted) request.grant(new String[]{PermissionRequest.RESOURCE_VIDEO_CAPTURE});
            else request.deny();
        } else if (requestCode == CAPTURE_PERMISSION) {
            WebChromeClient.FileChooserParams params = pendingCaptureParams;
            pendingCaptureParams = null;
            // Si no dio el permiso, se ofrece solo la galería.
            launchPickerNow(params, granted);
        } else if (requestCode == STORAGE_PERMISSION) {
            byte[] bytes = pendingBytes;
            String name = pendingName;
            String type = pendingType;
            pendingBytes = null;
            pendingName = null;
            pendingType = null;
            if (granted && bytes != null) {
                try {
                    writeLegacy(name, type, bytes);
                    toast("Guardado en Descargas/DinoScan");
                } catch (Exception e) {
                    toast("No se pudo guardar el archivo");
                }
            } else {
                toast("Sin permiso para guardar archivos");
            }
        }
    }

    private void toast(final String message) {
        runOnUiThread(() -> Toast.makeText(MainActivity.this, message, Toast.LENGTH_SHORT).show());
    }

    private String safeName(String name) {
        if (name == null || name.trim().isEmpty()) return "DinoScan_" + System.currentTimeMillis();
        return name.replaceAll("[\\\\/:*?\"<>|]", "_");
    }

    private String safeType(String mime) {
        return (mime == null || mime.isEmpty()) ? "application/octet-stream" : mime;
    }

    /** Guarda en Descargas/DinoScan. Devuelve true si el archivo quedó guardado o quedó pendiente del permiso. */
    private boolean writeDownload(String name, String mime, byte[] bytes) throws IOException {
        String type = safeType(mime);
        if (Build.VERSION.SDK_INT >= 29) return writeScoped(name, type, bytes);
        if (checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            pendingBytes = bytes;
            pendingName = name;
            pendingType = type;
            runOnUiThread(() -> requestPermissions(
                    new String[]{android.Manifest.permission.WRITE_EXTERNAL_STORAGE}, STORAGE_PERMISSION));
            return true;
        }
        return writeLegacy(name, type, bytes);
    }

    private boolean writeScoped(String name, String type, byte[] bytes) throws IOException {
        ContentValues values = new ContentValues();
        values.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
        values.put(MediaStore.MediaColumns.MIME_TYPE, type);
        values.put(MediaStore.MediaColumns.RELATIVE_PATH, "Download/DinoScan");
        Uri uri = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
        if (uri == null) return false;
        try (OutputStream out = getContentResolver().openOutputStream(uri)) {
            if (out == null) return false;
            out.write(bytes);
            out.flush();
        }
        return true;
    }

    private boolean writeLegacy(String name, String type, byte[] bytes) throws IOException {
        File dir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "DinoScan");
        if (!dir.exists() && !dir.mkdirs()) return false;
        File file = new File(dir, name);
        int n = 1;
        int dot = name.lastIndexOf('.');
        String base = dot > 0 ? name.substring(0, dot) : name;
        String ext = dot > 0 ? name.substring(dot) : "";
        while (file.exists()) file = new File(dir, base + " (" + (n++) + ")" + ext);
        try (FileOutputStream out = new FileOutputStream(file)) {
            out.write(bytes);
            out.flush();
        }
        MediaScannerConnection.scanFile(this, new String[]{file.getAbsolutePath()}, new String[]{type}, null);
        return true;
    }

    public class AndroidSaver {
        @JavascriptInterface
        public boolean save(String filename, String mime, String base64) {
            try {
                byte[] bytes = Base64.decode(base64, Base64.DEFAULT);
                return writeDownload(safeName(filename), mime, bytes);
            } catch (Exception e) {
                return false;
            }
        }

        @JavascriptInterface
        public boolean share(String filename, String mime, String base64) {
            try {
                byte[] bytes = Base64.decode(base64, Base64.DEFAULT);
                File dir = new File(getCacheDir(), "shared");
                if (!dir.exists()) dir.mkdirs();
                File[] old = dir.listFiles();
                if (old != null) for (File f : old) f.delete();
                File file = new File(dir, safeName(filename));
                try (FileOutputStream out = new FileOutputStream(file)) {
                    out.write(bytes);
                    out.flush();
                }
                final Uri uri = FileProvider.getUriForFile(MainActivity.this, getPackageName() + ".fileprovider", file);
                final Intent send = new Intent(Intent.ACTION_SEND);
                send.setType(safeType(mime));
                send.putExtra(Intent.EXTRA_STREAM, uri);
                send.setClipData(ClipData.newRawUri("", uri));
                send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                runOnUiThread(() -> startActivity(Intent.createChooser(send, "Compartir con")));
                return true;
            } catch (Exception e) {
                return false;
            }
        }
    }

    @Override
    public void onBackPressed() {
        if (webView == null) {
            finish();
            return;
        }
        webView.evaluateJavascript("(function(){return window.dinoBack?window.dinoBack():'home'})()", value -> {
            if (value == null || !value.contains("handled")) finish();
        });
    }

    @Override
    protected void onDestroy() {
        if (webView != null) {
            webView.removeJavascriptInterface("AndroidSaver");
            webView.destroy();
            webView = null;
        }
        super.onDestroy();
    }
}
