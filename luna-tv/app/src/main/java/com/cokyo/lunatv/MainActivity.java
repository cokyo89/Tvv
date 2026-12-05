package com.cokyo.lunatv;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.Bundle;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.PermissionRequest;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.Toast;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class MainActivity extends Activity {

    private static final String LUNA_URL = "https://luna.amazon.es/";
    private static final String PREFS = "lunatv";
    private static final String PREF_DESKTOP = "desktop_mode";
    private static final long BACK_WINDOW_MS = 2500;

    private FrameLayout root;
    private WebView webView;
    private View customView;
    private WebChromeClient.CustomViewCallback customViewCallback;

    private long lastBackPress = 0;
    private boolean backLongPressHandled = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                | WindowManager.LayoutParams.FLAG_FULLSCREEN);

        root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);

        webView = new WebView(this);
        webView.setBackgroundColor(Color.BLACK);
        webView.setFocusable(true);
        webView.setFocusableInTouchMode(true);
        root.addView(webView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(root);
        hideSystemUi();

        CookieManager cookies = CookieManager.getInstance();
        cookies.setAcceptCookie(true);
        cookies.setAcceptThirdPartyCookies(webView, true);

        WebSettings s = webView.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        s.setSupportZoom(false);
        s.setBuiltInZoomControls(false);
        s.setJavaScriptCanOpenWindowsAutomatically(true);
        s.setSupportMultipleWindows(false);
        applyUserAgent();

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                String scheme = request.getUrl().getScheme();
                // Todo lo que sea web se queda dentro de la app; enlaces raros (intent://, market://) se ignoran
                return !("http".equals(scheme) || "https".equals(scheme));
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                if (request.isForMainFrame()) {
                    showErrorPage(String.valueOf(error.getDescription()));
                }
            }
        });

        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onPermissionRequest(final PermissionRequest request) {
                runOnUiThread(() -> request.grant(request.getResources()));
            }

            @Override
            public void onShowCustomView(View view, CustomViewCallback callback) {
                if (customView != null) {
                    callback.onCustomViewHidden();
                    return;
                }
                customView = view;
                customViewCallback = callback;
                root.addView(view, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                view.requestFocus();
                hideSystemUi();
            }

            @Override
            public void onHideCustomView() {
                exitCustomView();
            }
        });

        if (savedInstanceState != null) {
            webView.restoreState(savedInstanceState);
        } else {
            webView.loadUrl(LUNA_URL);
        }
        webView.requestFocus();
    }

    // ---------- Modo escritorio / móvil ----------

    private boolean isDesktopMode() {
        return getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean(PREF_DESKTOP, true);
    }

    private void applyUserAgent() {
        String def = WebSettings.getDefaultUserAgent(this);
        String chrome = "Chrome/131.0.0.0";
        Matcher m = Pattern.compile("Chrome/[0-9.]+").matcher(def);
        if (m.find()) chrome = m.group();

        String ua;
        if (isDesktopMode()) {
            ua = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) "
                    + chrome + " Safari/537.36";
        } else {
            // Quita las marcas de WebView para parecer Chrome de Android
            ua = def.replace("; wv", "").replace("Version/4.0 ", "");
        }
        webView.getSettings().setUserAgentString(ua);
    }

    private void toggleMode() {
        boolean desktop = !isDesktopMode();
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(PREF_DESKTOP, desktop).apply();
        applyUserAgent();
        webView.loadUrl(LUNA_URL);
        Toast.makeText(this, desktop ? "Modo ordenador" : "Modo móvil", Toast.LENGTH_SHORT).show();
    }

    private void showMenu() {
        String modeLabel = isDesktopMode() ? "Cambiar a modo móvil" : "Cambiar a modo ordenador";
        String[] items = {"Recargar", "Ir al inicio de Luna", modeLabel, "Salir"};
        new AlertDialog.Builder(this)
                .setTitle("Luna TV")
                .setItems(items, (d, which) -> {
                    if (which == 0) webView.reload();
                    else if (which == 1) webView.loadUrl(LUNA_URL);
                    else if (which == 2) toggleMode();
                    else finish();
                })
                .show();
    }

    // ---------- Teclas: mando de la tele y mando de juegos ----------

    private static boolean isFromGamepad(KeyEvent e) {
        int src = e.getSource();
        return (src & InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD
                || (src & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK;
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        int code = e.getKeyCode();

        // Botones del mando de juegos: todo va a la web y no dejamos que Android
        // convierta el botón B en "Atrás" (eso te sacaría de la partida).
        if (KeyEvent.isGamepadButton(code) || (isFromGamepad(e) && code == KeyEvent.KEYCODE_BACK)) {
            super.dispatchKeyEvent(e);
            return true;
        }

        if (code == KeyEvent.KEYCODE_MENU) {
            if (e.getAction() == KeyEvent.ACTION_UP) showMenu();
            return true;
        }

        if (code == KeyEvent.KEYCODE_BACK) {
            if (e.getAction() == KeyEvent.ACTION_DOWN) {
                if ((e.getFlags() & KeyEvent.FLAG_LONG_PRESS) != 0 && !backLongPressHandled) {
                    backLongPressHandled = true;
                    showMenu();
                }
                return true;
            }
            if (e.getAction() == KeyEvent.ACTION_UP) {
                if (backLongPressHandled) {
                    backLongPressHandled = false;
                    return true;
                }
                handleBackPress();
            }
            return true;
        }

        return super.dispatchKeyEvent(e);
    }

    private void handleBackPress() {
        if (customView != null) {
            exitCustomView();
            return;
        }
        long now = System.currentTimeMillis();
        if (now - lastBackPress < BACK_WINDOW_MS) {
            lastBackPress = 0;
            if (webView.canGoBack()) webView.goBack();
            else finish();
        } else {
            lastBackPress = now;
            Toast.makeText(this,
                    webView.canGoBack()
                            ? "Pulsa Atrás otra vez para volver (mantén pulsado para el menú)"
                            : "Pulsa Atrás otra vez para salir (mantén pulsado para el menú)",
                    Toast.LENGTH_SHORT).show();
        }
    }

    // ---------- Utilidades ----------

    private void exitCustomView() {
        if (customView == null) return;
        root.removeView(customView);
        customView = null;
        if (customViewCallback != null) customViewCallback.onCustomViewHidden();
        customViewCallback = null;
        webView.requestFocus();
        hideSystemUi();
    }

    private void showErrorPage(String detail) {
        String html = "<html><body style='background:#1a0b3a;color:#fff;font-family:sans-serif;"
                + "display:flex;flex-direction:column;align-items:center;justify-content:center;height:100vh;margin:0'>"
                + "<h1>No se pudo cargar Luna</h1><p style='opacity:.7'>" + escape(detail) + "</p>"
                + "<button autofocus onclick=\"location.href='" + LUNA_URL + "'\" "
                + "style='font-size:28px;padding:16px 40px;border-radius:12px;border:0;background:#ffd678'>"
                + "Reintentar</button></body></html>";
        webView.loadDataWithBaseURL(LUNA_URL, html, "text/html", "UTF-8", null);
    }

    private static String escape(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    @SuppressWarnings("deprecation")
    private void hideSystemUi() {
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                        | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) hideSystemUi();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        webView.saveState(outState);
    }

    @Override
    protected void onResume() {
        super.onResume();
        webView.onResume();
    }

    @Override
    protected void onPause() {
        CookieManager.getInstance().flush();
        webView.onPause();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (webView != null) {
            root.removeView(webView);
            webView.destroy();
        }
        super.onDestroy();
    }
}
