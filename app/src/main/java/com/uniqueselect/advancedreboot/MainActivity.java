package com.uniqueselect.advancedreboot;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.Toast;

import org.json.JSONObject;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    private static final String REPO_URL = "https://github.com/uniqueselect/Advanced-Reboot";

    private FrameLayout rootContainer;
    private WebView webView;
    private boolean pageReady;
    private volatile boolean modalOpen;
    private final ExecutorService rootExecutor = Executors.newSingleThreadExecutor();
    private final RebootBridge bridge = new RebootBridge();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        int bgColor = Color.rgb(12, 15, 20);
        setBars(bgColor);
        getWindow().setBackgroundDrawable(new ColorDrawable(bgColor));

        rootContainer = new FrameLayout(this);
        rootContainer.setBackgroundColor(bgColor);

        webView = new WebView(this);
        webView.setBackgroundColor(bgColor);
        webView.setOverScrollMode(View.OVER_SCROLL_NEVER);
        rootContainer.addView(webView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
        setContentView(rootContainer);

        applySystemBarInsets();

        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(true);
        settings.setAllowContentAccess(true);
        settings.setDatabaseEnabled(true);
        settings.setUseWideViewPort(true);
        settings.setLoadWithOverviewMode(true);
        settings.setSupportZoom(false);
        settings.setBuiltInZoomControls(false);

        webView.addJavascriptInterface(bridge, "AndroidReboot");
        webView.setWebChromeClient(new WebChromeClient());
        webView.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                pageReady = true;
                String theme = RebootStore.getThemeColor(MainActivity.this);
                String initialData = bridge.getInitialState();
                String js = "if(window.nativeReady) nativeReady("
                        + JSONObject.quote(theme) + ","
                        + initialData + ");";
                webView.evaluateJavascript(js, null);
                triggerProbe();
            }
        });

        webView.loadUrl("file:///android_asset/webroot/index.html");
    }

    private void triggerProbe() {
        rootExecutor.execute(new Runnable() {
            @Override
            public void run() {
                final JSONObject probe = RootShell.getInstance().probeEnvironment();
                notifyJs("if(window.onProbeResult) onProbeResult(" + probe.toString() + ");");
            }
        });
    }

    private void notifyJs(final String script) {
        if (!pageReady || webView == null) return;
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (webView != null) {
                    webView.evaluateJavascript(script, null);
                }
            }
        });
    }

    private void applySystemBarInsets() {
        if (Build.VERSION.SDK_INT >= 20) {
            rootContainer.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
                @Override
                public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                    int left = 0, top = 0, right = 0, bottom = 0;
                    if (Build.VERSION.SDK_INT >= 30) {
                        android.graphics.Insets bars = insets.getInsets(
                                WindowInsets.Type.systemBars() | WindowInsets.Type.ime());
                        left = bars.left;
                        top = bars.top;
                        right = bars.right;
                        bottom = bars.bottom;
                    } else {
                        left = insets.getSystemWindowInsetLeft();
                        top = insets.getSystemWindowInsetTop();
                        right = insets.getSystemWindowInsetRight();
                        bottom = insets.getSystemWindowInsetBottom();
                    }
                    v.setPadding(left, top, right, bottom);
                    return insets;
                }
            });
            rootContainer.requestApplyInsets();
        }
    }

    private void setBars(int bgColor) {
        if (Build.VERSION.SDK_INT >= 21) {
            try {
                Window window = getWindow();
                window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
                window.setStatusBarColor(bgColor);
                window.setNavigationBarColor(bgColor);
            } catch (Exception ignored) {}
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (pageReady) {
            triggerProbe();
        }
    }

    @Override
    public void onBackPressed() {
        if (modalOpen && pageReady && webView != null) {
            webView.evaluateJavascript("if(window.closeTopModal) closeTopModal();", null);
            return;
        }
        super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        rootExecutor.shutdownNow();
        RootShell.getInstance().close();
        if (webView != null) {
            webView.removeJavascriptInterface("AndroidReboot");
            webView.destroy();
            webView = null;
        }
        super.onDestroy();
    }

    public final class RebootBridge {
        @JavascriptInterface
        public String getInitialState() {
            JSONObject obj = new JSONObject();
            try {
                obj.put("settings", RebootStore.getSettings(MainActivity.this));
                obj.put("deviceName", RootShell.formatDeviceName());
                obj.put("androidVersion", Build.VERSION.RELEASE == null ? "?" : Build.VERSION.RELEASE);
                obj.put("apiLevel", Build.VERSION.SDK_INT);
                obj.put("uptime", RootShell.formatUptime());
                obj.put("userspaceSupported", Build.VERSION.SDK_INT >= 30);
            } catch (Exception ignored) {}
            return obj.toString();
        }

        @JavascriptInterface
        public void probeDevice() {
            triggerProbe();
        }

        @JavascriptInterface
        public void runPowerAction(final String actionId, final boolean syncBeforeReboot) {
            rootExecutor.execute(new Runnable() {
                @Override
                public void run() {
                    final JSONObject res = RootShell.getInstance().executePowerAction(actionId, syncBeforeReboot);
                    notifyJs("if(window.onActionResult) onActionResult(" + res.toString() + ");");
                }
            });
        }

        @JavascriptInterface
        public void saveSettings(String jsonStr) {
            RebootStore.saveSettings(MainActivity.this, jsonStr);
        }

        @JavascriptInterface
        public String getThemeColor() {
            return RebootStore.getThemeColor(MainActivity.this);
        }

        @JavascriptInterface
        public void saveThemeColor(String hex) {
            RebootStore.saveThemeColor(MainActivity.this, hex);
        }

        @JavascriptInterface
        public void copyText(String text) {
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("Advanced Reboot", text == null ? "" : text));
            }
        }

        @JavascriptInterface
        public void setModalOpen(boolean open) {
            modalOpen = open;
        }

        @JavascriptInterface
        public void openRepository() {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    try {
                        startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(REPO_URL)));
                    } catch (Exception ignored) {
                        Toast.makeText(MainActivity.this, "No browser available.", Toast.LENGTH_SHORT).show();
                    }
                }
            });
        }
    }
}
