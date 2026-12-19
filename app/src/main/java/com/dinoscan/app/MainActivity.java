package com.dinoscan.app;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ContentValues;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.Base64;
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

import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import org.json.JSONArray;
import org.json.JSONException;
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
        webView.addJavascriptInterface(new AndroidOcr(), "AndroidOcr");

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
            picker.setType("image/*");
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
        finishFileResult(result);
    }

    private void finishFileResult(Uri[] uris) {
        if (fileCallback != null) {
            fileCallback.onReceiveValue(uris);
            fileCallback = null;
        }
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

    public class AndroidOcr {
        @JavascriptInterface
        public boolean recognize(String base64, String requestId) {
            final Bitmap bitmap;
            try {
                byte[] bytes = Base64.decode(base64, Base64.DEFAULT);
                bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
                if (bitmap == null) return false;
            } catch (IllegalArgumentException e) {
                return false;
            }

            final TextRecognizer recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
            recognizer.process(InputImage.fromBitmap(bitmap, 0))
                    .addOnSuccessListener(result -> {
                        JSONArray lines = new JSONArray();
                        for (Text.TextBlock block : result.getTextBlocks()) {
                            for (Text.Line line : block.getLines()) {
                                android.graphics.Rect bounds = line.getBoundingBox();
                                if (bounds == null || line.getText().trim().isEmpty()) continue;
                                JSONObject item = new JSONObject();
                                try {
                                    item.put("text", line.getText());
                                    item.put("x", bounds.left);
                                    item.put("y", bounds.top);
                                    item.put("w", bounds.width());
                                    item.put("h", bounds.height());
                                    lines.put(item);
                                } catch (JSONException e) {
                                    deliverOcrResult(requestId, "ERROR:" + e.getMessage());
                                    return;
                                }
                            }
                        }
                        deliverOcrResult(requestId, lines.toString());
                    })
                    .addOnFailureListener(error -> deliverOcrResult(requestId, "ERROR:" + error.getMessage()))
                    .addOnCompleteListener(task -> {
                        recognizer.close();
                        bitmap.recycle();
                    });
            return true;
        }
    }

    private void deliverOcrResult(String requestId, String result) {
        String callback = "window.onDinoOcr&&window.onDinoOcr("
                + JSONObject.quote(requestId) + "," + JSONObject.quote(result) + ")";
        runOnUiThread(() -> {
            if (webView != null) webView.evaluateJavascript(callback, null);
        });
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
            webView.removeJavascriptInterface("AndroidOcr");
            webView.destroy();
            webView = null;
        }
        super.onDestroy();
    }
}
