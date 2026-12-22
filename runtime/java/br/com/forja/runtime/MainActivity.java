package br.com.forja.runtime;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.net.Uri;
import android.nfc.NdefMessage;
import android.nfc.NdefRecord;
import android.nfc.NfcAdapter;
import android.nfc.Tag;
import android.nfc.tech.Ndef;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.GeolocationPermissions;
import android.webkit.JavascriptInterface;
import android.webkit.PermissionRequest;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Runtime dos apps gerados pela Forja de APK.
 *
 * O conteúdo local é servido numa origem https própria (https://forja.local),
 * igual ao Capacitor: fetch(), módulos ES, WebGL/GLB e localStorage funcionam
 * como num site de verdade. Servir de file:///android_asset quebrava o fetch
 * de arquivos locais — era por isso que apps gerados abriam e não funcionavam.
 */
public class MainActivity extends Activity {

    static final String LOCAL_HOST = "forja.local";

    private JSONObject config;
    private WebView webView;
    private FrameLayout frame;
    private View splash;
    private View errorView;
    private TextView errorText;
    private View progressBar;
    private LinearLayout drawer;
    private ValueCallback<Uri[]> fileCallback;
    private PermissionRequest pendingWebPermission;
    private GeolocationPermissions.Callback pendingGeoCallback;
    private String pendingGeoOrigin;
    private long splashUntil;
    private long lastBackPress;
    private float stepCount = -1;
    private SensorManager sensorManager;
    private SensorEventListener stepListener;

    private String startUrl = "";
    private String entry = "index.html";

    private boolean safeMode;
    private int rendererRestarts;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        try {
            config = ReminderReceiver.readConfig(this);
            startUrl = config.optString("startUrl", "");
            entry = config.optString("entry", "index.html");
            safeMode = getSharedPreferences("forja", MODE_PRIVATE)
                    .getBoolean("safeMode", false);
            buildUi(savedInstanceState);
        } catch (Throwable error) {
            // Nunca sair mudo: mostra a causa e oferece o modo seguro.
            showCrashScreen(error);
        }
    }

    private void buildUi(Bundle savedInstanceState) {
        if (!safeMode && config.optBoolean("keepAwake", false)) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(backgroundColor());

        if (!safeMode && config.optBoolean("adEnabled", false)
                && "top".equals(config.optString("adPosition", "bottom"))) {
            safeRun(() -> root.addView(adBanner()));
        }

        frame = new FrameLayout(this);
        frame.setBackgroundColor(backgroundColor());
        // O WebView nasce depois do primeiro frame: assim a abertura do
        // sistema sai na hora e, com a abertura desativada, o app abre
        // direto no fundo dele, sem tela com ícone/logo.

        if (!safeMode && config.optBoolean("progressBar", true)) {
            progressBar = new View(this);
            progressBar.setBackgroundColor(parseColor(
                    config.optString("themeColor", "#5B3DF5"), 0xFF5B3DF5));
            FrameLayout.LayoutParams progressParams = new FrameLayout.LayoutParams(0, dp(3));
            progressParams.gravity = Gravity.TOP;
            frame.addView(progressBar, progressParams);
        }

        buildErrorView();
        if (!safeMode) {
            safeRun(this::buildDrawer);
            safeRun(this::buildPurchaseButton);
            if (config.optBoolean("splash", true)) {
                safeRun(() -> {
                    splash = buildSplash();
                    frame.addView(splash, matchParent());
                    splashUntil = System.currentTimeMillis()
                            + config.optLong("splashMs", 1200);
                });
            }
        }
        root.addView(frame, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        if (!safeMode && "bottom".equals(config.optString("menuType", "none"))) {
            safeRun(() -> root.addView(bottomMenu()));
        }
        if (!safeMode && config.optBoolean("adEnabled", false)
                && !"top".equals(config.optString("adPosition", "bottom"))) {
            safeRun(() -> root.addView(adBanner()));
        }
        setContentView(root);
        if (!safeMode) safeRun(this::applyWindowStyle);
        root.post(() -> initWebView(savedInstanceState));
    }

    private void initWebView(Bundle savedInstanceState) {
        if (isFinishing() || isDestroyed() || webView != null) return;
        try {
            webView = new WebView(this);
            webView.setBackgroundColor(backgroundColor());
            if (safeMode) webView.setLayerType(View.LAYER_TYPE_SOFTWARE, null);
            frame.addView(webView, 0, matchParent());
            setupWebView();
        } catch (Throwable error) {
            showCrashScreen(error);
            return;
        }
        if (!safeMode) {
            safeRun(() -> ReminderReceiver.schedule(this, config));
            safeRun(this::askPermissionsOnFirstOpen);
            safeRun(this::startStepSensor);
        }
        boolean restored = false;
        if (savedInstanceState != null) {
            try {
                restored = webView.restoreState(savedInstanceState) != null;
            } catch (Throwable ignored) {
                restored = false;
            }
        }
        if (restored) hideSplashSoon();
        else loadStart();
    }

    /** Recurso opcional nunca derruba o app: se falhar, segue sem ele. */
    private void safeRun(Runnable action) {
        try {
            action.run();
        } catch (Throwable ignored) {
        }
    }

    private void showCrashScreen(Throwable error) {
        try {
            LinearLayout layout = new LinearLayout(this);
            layout.setOrientation(LinearLayout.VERTICAL);
            layout.setGravity(Gravity.CENTER);
            layout.setBackgroundColor(0xFFF4F1FF);
            layout.setPadding(dp(28), dp(28), dp(28), dp(28));

            TextView title = new TextView(this);
            title.setText("Ops, o app tropeçou ao abrir");
            title.setTextColor(0xFF17122B);
            title.setTextSize(21);
            title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            title.setGravity(Gravity.CENTER);
            layout.addView(title);

            String detail = error.getClass().getSimpleName() + ": " + error.getMessage();
            TextView message = new TextView(this);
            message.setText(detail + "\n\nToque em \"Abrir em modo seguro\" para entrar "
                    + "sem os recursos extras. Se continuar, mande um print desta tela.");
            message.setTextColor(0xFF6B6580);
            message.setTextSize(15);
            message.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams messageParams = wrapContent();
            messageParams.topMargin = dp(12);
            layout.addView(message, messageParams);

            Button safeButton = new Button(this);
            safeButton.setText("Abrir em modo seguro");
            safeButton.setOnClickListener(v -> {
                getSharedPreferences("forja", MODE_PRIVATE)
                        .edit().putBoolean("safeMode", true).apply();
                recreate();
            });
            LinearLayout.LayoutParams buttonParams = wrapContent();
            buttonParams.topMargin = dp(22);
            layout.addView(safeButton, buttonParams);

            Button retryButton = new Button(this);
            retryButton.setText("Tentar de novo");
            retryButton.setOnClickListener(v -> recreate());
            LinearLayout.LayoutParams retryParams = wrapContent();
            retryParams.topMargin = dp(10);
            layout.addView(retryButton, retryParams);

            setContentView(layout);
        } catch (Throwable ignored) {
            finish();
        }
    }

    // ---------- janela / tela ----------

    private int backgroundColor() {
        boolean dark = isDarkMode();
        String hex = dark && config.optBoolean("darkBackground", false)
                ? config.optString("darkBgColor", "#17122B")
                : config.optString("backgroundColor", "#FFFFFF");
        return parseColor(hex, Color.WHITE);
    }

    private boolean isDarkMode() {
        String mode = config.optString("darkMode", "off");
        if ("on".equals(mode)) return true;
        if ("auto".equals(mode)) {
            int uiMode = getResources().getConfiguration().uiMode
                    & Configuration.UI_MODE_NIGHT_MASK;
            return uiMode == Configuration.UI_MODE_NIGHT_YES;
        }
        return false;
    }

    private void applyWindowStyle() {
        int theme = parseColor(config.optString("themeColor", "#5B3DF5"), 0xFF5B3DF5);
        int status = parseColor(config.optString("statusBarColor", ""), theme);
        int nav = parseColor(config.optString("navBarColor", ""), backgroundColor());
        getWindow().setStatusBarColor(withOpacity(status, config.optInt("statusOpacity", 100)));
        getWindow().setNavigationBarColor(withOpacity(nav, config.optInt("navOpacity", 100)));
        applyBarIcons(status, config.optString("statusIcons", "auto"), true);
        applyBarIcons(nav, config.optString("navIcons", "auto"), false);

        if (Build.VERSION.SDK_INT >= 28 && config.optBoolean("cutout", true)) {
            WindowManager.LayoutParams attrs = getWindow().getAttributes();
            attrs.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            getWindow().setAttributes(attrs);
        }
        if (config.optBoolean("fullscreen", false)) {
            hideBars(true, true);
        } else if (config.optBoolean("hideStatusBar", false)) {
            hideBars(true, false);
        }
    }

    private int withOpacity(int color, int opacityPercent) {
        int alpha = Math.round(255f * Math.max(0, Math.min(100, opacityPercent)) / 100f);
        return Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color));
    }

    private void applyBarIcons(int barColor, String style, boolean statusBar) {
        boolean darkIcons;
        if ("dark".equals(style)) darkIcons = true;
        else if ("light".equals(style)) darkIcons = false;
        else {
            double luminance = (0.299 * Color.red(barColor) + 0.587 * Color.green(barColor)
                    + 0.114 * Color.blue(barColor)) / 255.0;
            darkIcons = luminance > 0.6;
        }
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController controller = getWindow().getInsetsController();
            if (controller != null) {
                int appearance = statusBar
                        ? WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                        : WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                controller.setSystemBarsAppearance(darkIcons ? appearance : 0, appearance);
            }
        } else if (Build.VERSION.SDK_INT >= 23 && statusBar) {
            int visibility = getWindow().getDecorView().getSystemUiVisibility();
            if (darkIcons) visibility |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            else visibility &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            getWindow().getDecorView().setSystemUiVisibility(visibility);
        }
    }

    private void hideBars(boolean status, boolean nav) {
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
            WindowInsetsController controller = getWindow().getInsetsController();
            if (controller != null) {
                int types = 0;
                if (status) types |= WindowInsets.Type.statusBars();
                if (nav) types |= WindowInsets.Type.navigationBars();
                controller.hide(types);
                controller.setSystemBarsBehavior(
                        WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }
        } else {
            int flags = View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    | View.SYSTEM_UI_FLAG_LAYOUT_STABLE;
            if (status) flags |= View.SYSTEM_UI_FLAG_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN;
            if (nav) flags |= View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
            getWindow().getDecorView().setSystemUiVisibility(flags);
        }
    }

    // ---------- WebView ----------

    private void setupWebView() {
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        safeRun(() -> settings.setDatabaseEnabled(true));
        settings.setAllowFileAccess(true);
        settings.setAllowContentAccess(true);
        safeRun(() -> settings.setAllowFileAccessFromFileURLs(true));
        safeRun(() -> settings.setAllowUniversalAccessFromFileURLs(true));
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setLoadWithOverviewMode(true);
        settings.setUseWideViewPort(true);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
        safeRun(() -> settings.setGeolocationEnabled(true));
        settings.setTextZoom(Math.max(50, Math.min(200, config.optInt("textZoom", 100))));
        String cache = config.optString("cacheMode", "normal");
        settings.setCacheMode("no".equals(cache) ? WebSettings.LOAD_NO_CACHE
                : "cacheElse".equals(cache) ? WebSettings.LOAD_CACHE_ELSE_NETWORK
                : WebSettings.LOAD_DEFAULT);
        if (Build.VERSION.SDK_INT >= 26) {
            safeRun(() -> settings.setSafeBrowsingEnabled(false));
        }
        if (config.optBoolean("zoom", true)) {
            settings.setSupportZoom(true);
            settings.setBuiltInZoomControls(true);
            settings.setDisplayZoomControls(false);
        } else {
            settings.setSupportZoom(false);
        }
        if (!safeMode && Build.VERSION.SDK_INT >= 29) {
            safeRun(() -> settings.setForceDark(isDarkMode()
                    ? WebSettings.FORCE_DARK_ON : WebSettings.FORCE_DARK_OFF));
        }
        if (!safeMode && Build.VERSION.SDK_INT >= 33) {
            safeRun(() -> settings.setAlgorithmicDarkeningAllowed(isDarkMode()));
        }
        String userAgent = config.optString("userAgent", "");
        if (!userAgent.isEmpty()) {
            settings.setUserAgentString(userAgent);
        } else if (config.optBoolean("desktop", false)) {
            settings.setUserAgentString("Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 "
                    + "(KHTML, like Gecko) Chrome/126.0 Safari/537.36");
        }
        if (config.optBoolean("hideScrollbar", false)) {
            webView.setVerticalScrollBarEnabled(false);
            webView.setHorizontalScrollBarEnabled(false);
        }
        safeRun(() -> {
            CookieManager.getInstance().setAcceptCookie(true);
            CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true);
        });

        if (!safeMode && config.optBoolean("injectBridge", true)) {
            safeRun(() -> {
                Bridge bridge = new Bridge();
                webView.addJavascriptInterface(bridge, "Forja");
                webView.addJavascriptInterface(bridge, "FreeApp");
            });
        }

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view,
                                                              WebResourceRequest request) {
                try {
                    Uri uri = request.getUrl();
                    if (LOCAL_HOST.equals(uri.getHost())) {
                        return serveLocalAsset(uri.getPath());
                    }
                } catch (Throwable ignored) {
                    return notFound(String.valueOf(request.getUrl()));
                }
                return null;
            }

            @Override
            public boolean onRenderProcessGone(WebView view,
                                               android.webkit.RenderProcessGoneDetail detail) {
                // Sem isto, o Android mata o app quando o processo do WebView
                // cai (ex.: jogo pesado estourando a memória do renderer).
                runOnUiThread(() -> recoverFromRendererCrash());
                return true;
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                String scheme = uri.getScheme() == null ? "" : uri.getScheme();
                if (LOCAL_HOST.equals(uri.getHost()) || scheme.equals("about")
                        || scheme.equals("data") || scheme.equals("blob")
                        || scheme.equals("file")) {
                    return false;
                }
                if (isBlocked(uri.getHost())) {
                    toast("Domínio bloqueado: " + uri.getHost());
                    return true;
                }
                if (scheme.equals("http") || scheme.equals("https")) {
                    if ("browser".equals(config.optString("externalMode", "browser"))
                            && startUrl.startsWith("http") && request.isForMainFrame()) {
                        String startHost = Uri.parse(startUrl).getHost();
                        if (startHost != null && !startHost.equals(uri.getHost())) {
                            openExternal(uri);
                            return true;
                        }
                    }
                    return false;
                }
                openExternal(uri);
                return true;
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                hideSplashSoon();
                updateProgress(0);
                injectCustomCode();
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest request,
                                        WebResourceError error) {
                if (request.isForMainFrame()) {
                    hideSplashNow();
                    if (config.optBoolean("offlinePage", true)) {
                        showError("Não consegui abrir o conteúdo.\n\n"
                                + error.getDescription() + " (código " + error.getErrorCode()
                                + ")\n" + request.getUrl()
                                + "\n\nConfira a internet e tente de novo.");
                    } else {
                        toast("Erro ao carregar: " + error.getDescription());
                    }
                }
            }
        });

        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int progress) {
                updateProgress(progress >= 100 ? 0 : progress);
            }

            @Override
            public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback,
                                             FileChooserParams params) {
                if (fileCallback != null) fileCallback.onReceiveValue(null);
                fileCallback = callback;
                try {
                    Intent intent = params.createIntent();
                    intent.addCategory(Intent.CATEGORY_OPENABLE);
                    startActivityForResult(intent, 41);
                } catch (Exception e) {
                    fileCallback = null;
                    return false;
                }
                return true;
            }

            @Override
            public void onPermissionRequest(PermissionRequest request) {
                List<String> needed = new ArrayList<>();
                for (String resource : request.getResources()) {
                    if (PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(resource)
                            && !granted(Manifest.permission.CAMERA)) {
                        needed.add(Manifest.permission.CAMERA);
                    }
                    if (PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(resource)
                            && !granted(Manifest.permission.RECORD_AUDIO)) {
                        needed.add(Manifest.permission.RECORD_AUDIO);
                    }
                }
                if (needed.isEmpty()) {
                    request.grant(request.getResources());
                } else {
                    pendingWebPermission = request;
                    requestPermissions(needed.toArray(new String[0]), 42);
                }
            }

            @Override
            public void onGeolocationPermissionsShowPrompt(
                    String origin, GeolocationPermissions.Callback callback) {
                if (granted(Manifest.permission.ACCESS_FINE_LOCATION)
                        || granted(Manifest.permission.ACCESS_COARSE_LOCATION)) {
                    callback.invoke(origin, true, false);
                } else {
                    pendingGeoCallback = callback;
                    pendingGeoOrigin = origin;
                    requestPermissions(new String[]{
                            Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION}, 43);
                }
            }
        });

        webView.setDownloadListener((url, agent, disposition, mime, length) ->
                openExternal(Uri.parse(url)));
        if (!safeMode) safeRun(this::setupTouchGestures);
    }

    private void updateProgress(int percent) {
        if (progressBar == null) return;
        int width = percent <= 0 ? 0
                : Math.round(frame.getWidth() * percent / 100f);
        FrameLayout.LayoutParams params =
                (FrameLayout.LayoutParams) progressBar.getLayoutParams();
        params.width = width;
        progressBar.setLayoutParams(params);
        progressBar.bringToFront();
    }

    private void setupTouchGestures() {
        final float[] startX = {0};
        final float[] startY = {0};
        webView.setOnTouchListener((view, event) -> {
            if (event.getAction() == MotionEvent.ACTION_DOWN) {
                startX[0] = event.getX();
                startY[0] = event.getY();
            } else if (event.getAction() == MotionEvent.ACTION_UP) {
                float dx = event.getX() - startX[0];
                float dy = event.getY() - startY[0];
                if (config.optBoolean("pullRefresh", true)
                        && webView.getScrollY() == 0 && dy > dp(110)
                        && Math.abs(dy) > Math.abs(dx) * 1.5f) {
                    toast("Atualizando...");
                    webView.reload();
                } else if (config.optBoolean("edgeSwipe", false)) {
                    if (startX[0] < dp(28) && dx > dp(90) && webView.canGoBack()) {
                        webView.goBack();
                    } else if (startX[0] > view.getWidth() - dp(28)
                            && dx < -dp(90) && webView.canGoForward()) {
                        webView.goForward();
                    }
                }
            }
            return false;
        });
    }

    private boolean isBlocked(String host) {
        if (host == null) return false;
        String blocked = config.optString("blockedDomains", "");
        for (String domain : blocked.split("[,\\n]")) {
            String clean = domain.trim().toLowerCase(Locale.US);
            if (!clean.isEmpty() && (host.equals(clean) || host.endsWith("." + clean))) {
                return true;
            }
        }
        return false;
    }

    private void injectCustomCode() {
        if (safeMode) return;
        String css = config.optString("customCss", "");
        String js = config.optString("customJs", "");
        if (!css.isEmpty()) {
            webView.evaluateJavascript(
                    "(function(){var s=document.createElement('style');"
                            + "s.textContent=" + JSONObject.quote(css) + ";"
                            + "document.head.appendChild(s)})()", null);
        }
        if (!js.isEmpty()) {
            webView.evaluateJavascript(js, null);
        }
    }

    private void loadStart() {
        if (errorView != null) errorView.setVisibility(View.GONE);
        try {
            loadStartInternal();
        } catch (Throwable error) {
            showCrashScreen(error);
        }
    }

    private void loadStartInternal() {
        if (startUrl.startsWith("http://") || startUrl.startsWith("https://")) {
            webView.loadUrl(startUrl);
        } else {
            StringBuilder path = new StringBuilder();
            for (String segment : entry.split("/")) {
                if (path.length() > 0) path.append('/');
                path.append(Uri.encode(segment));
            }
            webView.loadUrl("https://" + LOCAL_HOST + "/" + path);
        }
    }

    /** Serve assets/www na origem https://forja.local (fetch e módulos funcionam). */
    private WebResourceResponse serveLocalAsset(String path) {
        String clean = path == null ? "" : Uri.decode(path);
        if (clean.startsWith("/")) clean = clean.substring(1);
        if (clean.isEmpty() || clean.endsWith("/")) clean += "index.html";
        if (clean.contains("..")) return notFound(path);
        try {
            InputStream in = getAssets().open("www/" + clean);
            Map<String, String> headers = new HashMap<>();
            headers.put("Access-Control-Allow-Origin", "*");
            headers.put("Cache-Control", "no-cache");
            return new WebResourceResponse(mimeOf(clean), "UTF-8", 200, "OK", headers, in);
        } catch (Exception e) {
            // Rota de SPA: sem extensão, devolve a página inicial.
            if (!clean.contains(".")) {
                try {
                    InputStream in = getAssets().open("www/" + entry);
                    Map<String, String> headers = new HashMap<>();
                    headers.put("Access-Control-Allow-Origin", "*");
                    return new WebResourceResponse(
                            "text/html", "UTF-8", 200, "OK", headers, in);
                } catch (Exception ignored) {
                }
            }
            return notFound(path);
        }
    }

    private WebResourceResponse notFound(String path) {
        String body = "Arquivo não encontrado no app: " + path;
        return new WebResourceResponse("text/plain", "UTF-8", 404, "Not Found",
                new HashMap<>(), new ByteArrayInputStream(body.getBytes(StandardCharsets.UTF_8)));
    }

    private String mimeOf(String path) {
        String lower = path.toLowerCase(Locale.US);
        if (lower.endsWith(".html") || lower.endsWith(".htm")) return "text/html";
        if (lower.endsWith(".css")) return "text/css";
        if (lower.endsWith(".js") || lower.endsWith(".mjs")) return "text/javascript";
        if (lower.endsWith(".json")) return "application/json";
        if (lower.endsWith(".png")) return "image/png";
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) return "image/jpeg";
        if (lower.endsWith(".gif")) return "image/gif";
        if (lower.endsWith(".svg")) return "image/svg+xml";
        if (lower.endsWith(".webp")) return "image/webp";
        if (lower.endsWith(".ico")) return "image/x-icon";
        if (lower.endsWith(".woff2")) return "font/woff2";
        if (lower.endsWith(".woff")) return "font/woff";
        if (lower.endsWith(".ttf")) return "font/ttf";
        if (lower.endsWith(".otf")) return "font/otf";
        if (lower.endsWith(".mp4")) return "video/mp4";
        if (lower.endsWith(".webm")) return "video/webm";
        if (lower.endsWith(".mp3")) return "audio/mpeg";
        if (lower.endsWith(".wav")) return "audio/wav";
        if (lower.endsWith(".ogg")) return "audio/ogg";
        if (lower.endsWith(".wasm")) return "application/wasm";
        if (lower.endsWith(".glb")) return "model/gltf-binary";
        if (lower.endsWith(".gltf")) return "model/gltf+json";
        if (lower.endsWith(".xml")) return "application/xml";
        if (lower.endsWith(".txt")) return "text/plain";
        if (lower.endsWith(".pdf")) return "application/pdf";
        return "application/octet-stream";
    }

    // ---------- splash, erro, menus, banner ----------

    private View buildSplash() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setGravity(Gravity.CENTER);
        layout.setBackgroundColor(parseColor(
                config.optString("splashColor", "#5B3DF5"), 0xFF5B3DF5));
        layout.setPadding(dp(32), dp(32), dp(32), dp(32));

        try (InputStream in = getAssets().open("forja/splash.png")) {
            Bitmap bitmap = BitmapFactory.decodeStream(in);
            if (bitmap != null) {
                ImageView image = new ImageView(this);
                image.setImageBitmap(bitmap);
                image.setAdjustViewBounds(true);
                layout.addView(image, new LinearLayout.LayoutParams(dp(150), dp(150)));
            }
        } catch (Exception ignored) {
            TextView initials = new TextView(this);
            initials.setText(initialsOf(config.optString("appName", "App")));
            initials.setTextColor(Color.WHITE);
            initials.setTextSize(44);
            initials.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            initials.setGravity(Gravity.CENTER);
            layout.addView(initials);
        }

        if (config.optBoolean("splashShowName", true)) {
            TextView title = new TextView(this);
            title.setText(config.optString("splashText",
                    config.optString("appName", "Meu App")));
            title.setTextColor(Color.WHITE);
            title.setTextSize(22);
            title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            title.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams params = wrapContent();
            params.topMargin = dp(14);
            layout.addView(title, params);
            String author = config.optString("author", "");
            if (!author.isEmpty()) {
                TextView authorView = new TextView(this);
                authorView.setText(author);
                authorView.setTextColor(0xE6FFFFFF);
                authorView.setTextSize(14);
                authorView.setGravity(Gravity.CENTER);
                LinearLayout.LayoutParams authorParams = wrapContent();
                authorParams.topMargin = dp(4);
                layout.addView(authorView, authorParams);
            }
        }
        ProgressBar progress = new ProgressBar(this);
        if (progress.getIndeterminateDrawable() != null) {
            progress.getIndeterminateDrawable().setTint(Color.WHITE);
        }
        LinearLayout.LayoutParams progressParams =
                new LinearLayout.LayoutParams(dp(42), dp(42));
        progressParams.topMargin = dp(26);
        layout.addView(progress, progressParams);
        return layout;
    }

    private void buildErrorView() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setGravity(Gravity.CENTER);
        layout.setBackgroundColor(backgroundColor());
        layout.setPadding(dp(28), dp(28), dp(28), dp(28));
        layout.setVisibility(View.GONE);

        TextView title = new TextView(this);
        title.setText("Ops, algo travou");
        title.setTextColor(isDarkMode() ? Color.WHITE : 0xFF17122B);
        title.setTextSize(22);
        title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        title.setGravity(Gravity.CENTER);
        layout.addView(title);

        errorText = new TextView(this);
        errorText.setTextColor(isDarkMode() ? 0xFFCFC8E8 : 0xFF6B6580);
        errorText.setTextSize(15);
        errorText.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams textParams = wrapContent();
        textParams.topMargin = dp(12);
        layout.addView(errorText, textParams);

        Button retry = new Button(this);
        retry.setText("Tentar de novo");
        retry.setOnClickListener(v -> loadStart());
        LinearLayout.LayoutParams buttonParams = wrapContent();
        buttonParams.topMargin = dp(22);
        layout.addView(retry, buttonParams);

        if (!safeMode) {
            Button safeButton = new Button(this);
            safeButton.setText("Abrir em modo seguro");
            safeButton.setOnClickListener(v -> {
                getSharedPreferences("forja", MODE_PRIVATE)
                        .edit().putBoolean("safeMode", true).apply();
                recreate();
            });
            LinearLayout.LayoutParams safeParams = wrapContent();
            safeParams.topMargin = dp(10);
            layout.addView(safeButton, safeParams);
        }

        errorView = layout;
        frame.addView(errorView, matchParent());
    }

    private List<String[]> menuItems() {
        List<String[]> items = new ArrayList<>();
        String raw = config.optString("menuItems", "");
        for (String line : raw.split("\\n")) {
            String[] parts = line.split("\\|", 2);
            if (parts.length == 2 && !parts[0].trim().isEmpty()) {
                items.add(new String[]{parts[0].trim(), parts[1].trim()});
                if (items.size() >= 5) break;
            }
        }
        return items;
    }

    private void openMenuTarget(String target) {
        if ("#home".equals(target)) loadStart();
        else if ("#reload".equals(target)) { if (webView != null) webView.reload(); }
        else if ("#back".equals(target)) {
            if (webView.canGoBack()) webView.goBack();
        } else if (target.startsWith("http")) {
            webView.loadUrl(target);
        } else {
            webView.loadUrl("https://" + LOCAL_HOST + "/" + target.replaceFirst("^/", ""));
        }
    }

    private View bottomMenu() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setBackgroundColor(parseColor(config.optString("navBarColor", ""),
                backgroundColor()));
        bar.setPadding(dp(6), dp(6), dp(6), dp(8));
        bar.setElevation(dp(6));
        List<String[]> items = menuItems();
        if (items.isEmpty()) {
            items.add(new String[]{"Início", "#home"});
            items.add(new String[]{"Recarregar", "#reload"});
        }
        for (String[] item : items) {
            TextView cell = new TextView(this);
            cell.setText(item[0]);
            cell.setTextSize(13);
            cell.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            cell.setTextColor(isDarkMode() ? Color.WHITE : 0xFF17122B);
            cell.setGravity(Gravity.CENTER);
            cell.setPadding(dp(4), dp(10), dp(4), dp(10));
            cell.setOnClickListener(v -> openMenuTarget(item[1]));
            bar.addView(cell, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        }
        return bar;
    }

    private void buildDrawer() {
        if (!"drawer".equals(config.optString("menuType", "none"))) return;
        Button hamburger = new Button(this);
        hamburger.setText("☰");
        hamburger.setTextSize(18);
        hamburger.setTextColor(Color.WHITE);
        android.graphics.drawable.GradientDrawable bg =
                new android.graphics.drawable.GradientDrawable();
        bg.setColor(parseColor(config.optString("themeColor", "#5B3DF5"), 0xFF5B3DF5));
        bg.setCornerRadius(dp(14));
        hamburger.setBackground(bg);
        FrameLayout.LayoutParams hamburgerParams =
                new FrameLayout.LayoutParams(dp(48), dp(48));
        hamburgerParams.gravity = Gravity.TOP | Gravity.START;
        hamburgerParams.setMargins(dp(12), dp(12), 0, 0);
        frame.addView(hamburger, hamburgerParams);

        drawer = new LinearLayout(this);
        drawer.setOrientation(LinearLayout.VERTICAL);
        drawer.setBackgroundColor(backgroundColor());
        drawer.setPadding(dp(20), dp(24), dp(20), dp(20));
        drawer.setVisibility(View.GONE);
        drawer.setElevation(dp(10));
        TextView title = new TextView(this);
        title.setText(config.optString("appName", "Menu"));
        title.setTextSize(20);
        title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        title.setTextColor(isDarkMode() ? Color.WHITE : 0xFF17122B);
        drawer.addView(title);
        List<String[]> items = menuItems();
        if (items.isEmpty()) {
            items.add(new String[]{"Início", "#home"});
            items.add(new String[]{"Recarregar", "#reload"});
        }
        for (String[] item : items) {
            TextView cell = new TextView(this);
            cell.setText(item[0]);
            cell.setTextSize(16);
            cell.setTextColor(isDarkMode() ? Color.WHITE : 0xFF17122B);
            cell.setPadding(0, dp(14), 0, dp(14));
            cell.setOnClickListener(v -> {
                drawer.setVisibility(View.GONE);
                openMenuTarget(item[1]);
            });
            drawer.addView(cell);
        }
        FrameLayout.LayoutParams drawerParams =
                new FrameLayout.LayoutParams(dp(260), ViewGroup.LayoutParams.MATCH_PARENT);
        drawerParams.gravity = Gravity.START;
        frame.addView(drawer, drawerParams);
        hamburger.setOnClickListener(v -> {
            drawer.setVisibility(drawer.getVisibility() == View.VISIBLE
                    ? View.GONE : View.VISIBLE);
            drawer.bringToFront();
        });
    }

    private View adBanner() {
        TextView banner = new TextView(this);
        banner.setText(config.optString("adText", "Anúncio"));
        banner.setTextSize(14);
        banner.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        banner.setTextColor(Color.WHITE);
        banner.setGravity(Gravity.CENTER);
        banner.setBackgroundColor(parseColor(
                config.optString("themeColor", "#5B3DF5"), 0xFF5B3DF5));
        banner.setPadding(dp(12), dp(12), dp(12), dp(12));
        String url = config.optString("adUrl", "");
        if (!url.isEmpty()) banner.setOnClickListener(v -> openExternal(Uri.parse(url)));
        return banner;
    }

    private void buildPurchaseButton() {
        if (!config.optBoolean("purchaseEnabled", false)) return;
        Button button = new Button(this);
        button.setText(config.optString("purchaseLabel", "Comprar"));
        button.setTextColor(Color.WHITE);
        button.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        android.graphics.drawable.GradientDrawable bg =
                new android.graphics.drawable.GradientDrawable();
        bg.setColor(0xFF00B8A9);
        bg.setCornerRadius(dp(24));
        button.setBackground(bg);
        button.setPadding(dp(20), dp(12), dp(20), dp(12));
        String url = config.optString("purchaseUrl", "");
        button.setOnClickListener(v -> {
            if (!url.isEmpty()) openExternal(Uri.parse(url));
        });
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.gravity = Gravity.BOTTOM | Gravity.END;
        params.setMargins(0, 0, dp(16), dp(16));
        frame.addView(button, params);
    }

    private void showError(String message) {
        errorText.setText(message);
        errorView.setVisibility(View.VISIBLE);
        errorView.bringToFront();
    }

    private void hideSplashSoon() {
        if (splash == null) return;
        long wait = Math.max(0, splashUntil - System.currentTimeMillis());
        new Handler(Looper.getMainLooper()).postDelayed(this::hideSplashNow, wait);
    }

    private void hideSplashNow() {
        if (splash != null && splash.getParent() != null) {
            frame.removeView(splash);
            splash = null;
        }
    }

    // ---------- permissões ----------

    private boolean granted(String permission) {
        return checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED;
    }

    private void askPermissionsOnFirstOpen() {
        if (!config.optBoolean("askFirstOpen", false)) return;
        android.content.SharedPreferences prefs =
                getSharedPreferences("forja", MODE_PRIVATE);
        if (prefs.getBoolean("askedPermissions", false)) return;
        prefs.edit().putBoolean("askedPermissions", true).apply();
        JSONArray array = config.optJSONArray("runtimePermissions");
        if (array == null) return;
        List<String> missing = new ArrayList<>();
        for (int i = 0; i < array.length(); i++) {
            String permission = array.optString(i);
            if (!permission.isEmpty() && !granted(permission)) missing.add(permission);
        }
        if (!missing.isEmpty()) {
            requestPermissions(missing.toArray(new String[0]), 44);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions,
                                           int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == 42 && pendingWebPermission != null) {
            boolean allGranted = true;
            for (int result : grantResults) {
                if (result != PackageManager.PERMISSION_GRANTED) allGranted = false;
            }
            if (allGranted) pendingWebPermission.grant(pendingWebPermission.getResources());
            else pendingWebPermission.deny();
            pendingWebPermission = null;
        }
        if (requestCode == 43 && pendingGeoCallback != null) {
            boolean locationGranted = granted(Manifest.permission.ACCESS_FINE_LOCATION)
                    || granted(Manifest.permission.ACCESS_COARSE_LOCATION);
            pendingGeoCallback.invoke(pendingGeoOrigin, locationGranted, false);
            pendingGeoCallback = null;
        }
    }

    // ---------- ponte JavaScript (window.Forja / window.FreeApp) ----------

    public class Bridge {
        @JavascriptInterface
        public void notify(String title, String body) {
            ReminderReceiver.showNotification(MainActivity.this, title, body);
        }

        @JavascriptInterface
        public void vibrate(int milliseconds) {
            runOnUiThread(() -> vibrateDevice(Math.max(1, Math.min(5000, milliseconds))));
        }

        @JavascriptInterface
        public void toast(String message) {
            runOnUiThread(() -> MainActivity.this.toast(message));
        }

        @JavascriptInterface
        public void share(String text) {
            runOnUiThread(() -> {
                Intent intent = new Intent(Intent.ACTION_SEND);
                intent.setType("text/plain");
                intent.putExtra(Intent.EXTRA_TEXT, text);
                startActivity(Intent.createChooser(intent, "Compartilhar"));
            });
        }

        @JavascriptInterface
        public void openExternal(String url) {
            runOnUiThread(() -> MainActivity.this.openExternal(Uri.parse(url)));
        }

        @JavascriptInterface
        public void keepAwake(boolean awake) {
            runOnUiThread(() -> {
                if (awake) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            });
        }

        @JavascriptInterface
        public float getSteps() {
            return stepCount;
        }

        @JavascriptInterface
        public String version() {
            return "Forja de APK runtime 2.0.1";
        }

        @JavascriptInterface
        public void biometric() {
            runOnUiThread(MainActivity.this::authenticateBiometric);
        }
    }

    private void vibrateDevice(int milliseconds) {
        try {
            Vibrator vibrator;
            if (Build.VERSION.SDK_INT >= 31) {
                android.os.VibratorManager manager = (android.os.VibratorManager)
                        getSystemService(VIBRATOR_MANAGER_SERVICE);
                vibrator = manager == null ? null : manager.getDefaultVibrator();
            } else {
                vibrator = (Vibrator) getSystemService(VIBRATOR_SERVICE);
            }
            if (vibrator != null) {
                vibrator.vibrate(VibrationEffect.createOneShot(
                        milliseconds, VibrationEffect.DEFAULT_AMPLITUDE));
            }
        } catch (Exception ignored) {
        }
    }

    private void authenticateBiometric() {
        if (Build.VERSION.SDK_INT < 28) {
            jsEvent("forja-biometric", "indisponivel");
            return;
        }
        try {
            android.hardware.biometrics.BiometricPrompt prompt =
                    new android.hardware.biometrics.BiometricPrompt.Builder(this)
                            .setTitle(config.optString("appName", "Confirmar identidade"))
                            .setNegativeButton("Cancelar", getMainExecutor(),
                                    (dialog, which) -> jsEvent("forja-biometric", "cancelado"))
                            .build();
            prompt.authenticate(new android.os.CancellationSignal(), getMainExecutor(),
                    new android.hardware.biometrics.BiometricPrompt.AuthenticationCallback() {
                        @Override
                        public void onAuthenticationSucceeded(
                                android.hardware.biometrics.BiometricPrompt
                                        .AuthenticationResult result) {
                            jsEvent("forja-biometric", "ok");
                        }

                        @Override
                        public void onAuthenticationError(int errorCode, CharSequence message) {
                            jsEvent("forja-biometric", "erro: " + message);
                        }
                    });
        } catch (Exception e) {
            jsEvent("forja-biometric", "erro: " + e.getMessage());
        }
    }

    private void jsEvent(String name, String detail) {
        runOnUiThread(() -> webView.evaluateJavascript(
                "window.dispatchEvent(new CustomEvent(" + JSONObject.quote(name)
                        + ",{detail:" + JSONObject.quote(detail) + "}))", null));
    }

    private void startStepSensor() {
        if (!granted(Manifest.permission.ACTIVITY_RECOGNITION)) return;
        sensorManager = (SensorManager) getSystemService(SENSOR_SERVICE);
        if (sensorManager == null) return;
        Sensor sensor = sensorManager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER);
        if (sensor == null) return;
        stepListener = new SensorEventListener() {
            @Override
            public void onSensorChanged(SensorEvent event) {
                if (event.values.length > 0) stepCount = event.values[0];
            }

            @Override
            public void onAccuracyChanged(Sensor sensor, int accuracy) {
            }
        };
        sensorManager.registerListener(stepListener, sensor, SensorManager.SENSOR_DELAY_NORMAL);
    }

    private void enableNfc() {
        if (!granted(Manifest.permission.NFC)) return;
        NfcAdapter adapter = NfcAdapter.getDefaultAdapter(this);
        if (adapter == null) return;
        try {
            adapter.enableReaderMode(this, tag -> {
                String text = readNdefText(tag);
                jsEvent("forja-nfc", text);
                runOnUiThread(() -> toast("Tag NFC: " + text));
            }, NfcAdapter.FLAG_READER_NFC_A | NfcAdapter.FLAG_READER_NFC_B
                    | NfcAdapter.FLAG_READER_NFC_F | NfcAdapter.FLAG_READER_NFC_V
                    | NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK, null);
        } catch (Exception ignored) {
        }
    }

    private String readNdefText(Tag tag) {
        try {
            Ndef ndef = Ndef.get(tag);
            if (ndef == null) return tag.getId() == null ? "tag" : bytesToHex(tag.getId());
            ndef.connect();
            NdefMessage message = ndef.getNdefMessage();
            ndef.close();
            if (message == null) return "tag vazia";
            StringBuilder out = new StringBuilder();
            for (NdefRecord record : message.getRecords()) {
                byte[] payload = record.getPayload();
                if (record.getTnf() == NdefRecord.TNF_WELL_KNOWN
                        && java.util.Arrays.equals(record.getType(), NdefRecord.RTD_TEXT)
                        && payload.length > 0) {
                    int languageLength = payload[0] & 0x3F;
                    out.append(new String(payload, 1 + languageLength,
                            payload.length - 1 - languageLength, StandardCharsets.UTF_8));
                } else if (record.getTnf() == NdefRecord.TNF_WELL_KNOWN
                        && java.util.Arrays.equals(record.getType(), NdefRecord.RTD_URI)) {
                    out.append(new String(payload, 1, payload.length - 1,
                            StandardCharsets.UTF_8));
                } else {
                    out.append(new String(payload, StandardCharsets.UTF_8));
                }
                out.append(' ');
            }
            return out.toString().trim();
        } catch (Exception e) {
            return "tag NFC";
        }
    }

    private String bytesToHex(byte[] bytes) {
        StringBuilder out = new StringBuilder();
        for (byte b : bytes) out.append(String.format("%02X", b));
        return out.toString();
    }

    // ---------- ciclo de vida ----------

    private void openExternal(Uri uri) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, uri));
        } catch (Exception ignored) {
            toast("Nenhum app no aparelho abre este link");
        }
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == 41 && fileCallback != null) {
            Uri[] result = null;
            if (resultCode == RESULT_OK && data != null) {
                if (data.getClipData() != null) {
                    int count = data.getClipData().getItemCount();
                    result = new Uri[count];
                    for (int i = 0; i < count; i++) {
                        result[i] = data.getClipData().getItemAt(i).getUri();
                    }
                } else if (data.getData() != null) {
                    result = new Uri[]{data.getData()};
                }
            }
            fileCallback.onReceiveValue(result);
            fileCallback = null;
        }
    }

    @Override
    public void onBackPressed() {
        if (drawer != null && drawer.getVisibility() == View.VISIBLE) {
            drawer.setVisibility(View.GONE);
            return;
        }
        if (webView != null && webView.canGoBack()) {
            webView.goBack();
            return;
        }
        if (config.optBoolean("backTwice", true)) {
            long now = System.currentTimeMillis();
            if (now - lastBackPress > 2000) {
                lastBackPress = now;
                toast("Pressione Voltar de novo para sair");
                return;
            }
        }
        super.onBackPressed();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        if (webView != null) webView.saveState(outState);
    }

    @Override
    protected void onPause() {
        if (webView != null) safeRun(() -> webView.onPause());
        NfcAdapter adapter = NfcAdapter.getDefaultAdapter(this);
        if (adapter != null) {
            try {
                adapter.disableReaderMode(this);
            } catch (Exception ignored) {
            }
        }
        super.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (webView != null) safeRun(() -> webView.onResume());
        if (!safeMode) safeRun(this::enableNfc);
    }

    private void recoverFromRendererCrash() {
        rendererRestarts++;
        hideSplashNow();
        if (rendererRestarts > 3) {
            showCrashScreen(new RuntimeException(
                    "O conteúdo é pesado demais para a memória do aparelho "
                            + "(o processo do WebView caiu " + rendererRestarts + " vezes)"));
            return;
        }
        toast("Recuperando o app...");
        try {
            if (webView != null) {
                if (webView.getParent() instanceof ViewGroup) {
                    ((ViewGroup) webView.getParent()).removeView(webView);
                }
                webView.destroy();
            }
            webView = new WebView(this);
            webView.setBackgroundColor(backgroundColor());
            if (rendererRestarts >= 2) {
                webView.setLayerType(View.LAYER_TYPE_SOFTWARE, null);
            }
            frame.addView(webView, 0, matchParent());
            setupWebView();
            loadStart();
        } catch (Throwable error) {
            showCrashScreen(error);
        }
    }

    @Override
    protected void onDestroy() {
        if (sensorManager != null && stepListener != null) {
            sensorManager.unregisterListener(stepListener);
        }
        if (webView != null) {
            try {
                if (webView.getParent() instanceof ViewGroup) {
                    ((ViewGroup) webView.getParent()).removeView(webView);
                }
                webView.destroy();
            } catch (Throwable ignored) {
            }
            webView = null;
        }
        super.onDestroy();
    }

    private FrameLayout.LayoutParams matchParent() {
        return new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
    }

    private LinearLayout.LayoutParams wrapContent() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private static String initialsOf(String name) {
        StringBuilder out = new StringBuilder();
        for (String part : name.trim().split("\\s+")) {
            if (!part.isEmpty() && out.length() < 2) {
                out.append(Character.toUpperCase(part.charAt(0)));
            }
        }
        return out.length() == 0 ? "A" : out.toString();
    }

    private static int parseColor(String hex, int fallback) {
        try {
            if (hex == null || hex.trim().isEmpty()) return fallback;
            return Color.parseColor(hex.trim());
        } catch (Exception e) {
            return fallback;
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
