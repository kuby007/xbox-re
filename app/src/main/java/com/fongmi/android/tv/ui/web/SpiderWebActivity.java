package com.fongmi.android.tv.ui.web;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.bean.Web;

import java.util.function.Function;

// Web host for new-generation spiders (Host.openWeb): opens the page the
// spider asked for in a real WebView that shares the process CookieManager,
// so a login / verification page completed by the user lands its cookies
// where JsHost.getCookie can read them. When the options carry cookie
// watch groups (FongMi TV's Web bean), the pre-login cookie values are
// snapshotted and the activity closes itself once every watched key is
// present and changed - TV's login-flow semantics, reimplemented natively
// for this fork (TV's own WebActivity drags in its BaseActivity /
// BrowserWebView / Server stack, which this fork does not have).
public class SpiderWebActivity extends AppCompatActivity {

    private static final String EXTRA_JSON = "spider_web_options";
    private static final long WATCH_INTERVAL_MS = 1000;

    private static volatile String userAgent;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Function<String, String> cookieReader = url -> {
        String cookie = url == null ? null : CookieManager.getInstance().getCookie(url);
        return cookie == null ? "" : cookie;
    };
    private final Runnable watch = new Runnable() {
        @Override
        public void run() {
            if (webView == null || options == null) return;
            if (options.isComplete(webView.getUrl(), cookieReader)) {
                finish();
                return;
            }
            handler.postDelayed(this, WATCH_INTERVAL_MS);
        }
    };

    private WebView webView;
    private Web options;

    public static boolean openWeb(String json) {
        try {
            Web web = Web.objectFrom(json);
            Activity activity = App.activity();
            if (web == null || activity == null || activity.isFinishing()) return false;
            Intent intent = new Intent(activity, SpiderWebActivity.class).putExtra(EXTRA_JSON, json);
            App.post(() -> {
                try {
                    activity.startActivity(intent);
                } catch (Exception ignored) {
                }
            });
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    public static String getUserAgent() {
        String cached = userAgent;
        if (cached != null) return cached;
        try {
            String ua = WebSettings.getDefaultUserAgent(App.get());
            userAgent = ua == null ? "" : ua;
        } catch (Exception e) {
            userAgent = "";
        }
        return userAgent;
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        options = Web.objectFrom(getIntent().getStringExtra(EXTRA_JSON));
        if (options == null) {
            finish();
            return;
        }
        // Snapshot pre-login cookie values before the page can change them.
        options.snapshot(cookieReader);
        webView = new WebView(this);
        FrameLayout root = new FrameLayout(this);
        root.addView(webView, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(root);
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setLoadWithOverviewMode(true);
        settings.setUseWideViewPort(true);
        settings.setSupportZoom(true);
        settings.setBuiltInZoomControls(true);
        settings.setDisplayZoomControls(false);
        settings.setMediaPlaybackRequiresUserGesture(false);
        String ua = getUserAgent();
        if (!ua.isEmpty()) settings.setUserAgentString(ua);
        webView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                if (url != null && (url.startsWith("http://") || url.startsWith("https://"))) return false;
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
                } catch (Exception ignored) {
                }
                return true;
            }

            @Override
            public void onPageStarted(WebView view, String url, Bitmap favicon) {
                setTitle(url);
            }
        });
        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onReceivedTitle(WebView view, String title) {
                if (title != null && !title.isEmpty()) setTitle(title);
            }
        });
        webView.loadUrl(options.getUrl());
        if (options.hasCookies()) handler.postDelayed(watch, WATCH_INTERVAL_MS);
    }

    @Override
    public void onBackPressed() {
        if (webView != null && webView.canGoBack()) webView.goBack();
        else super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacks(watch);
        if (webView != null) {
            webView.stopLoading();
            webView.destroy();
            webView = null;
        }
        super.onDestroy();
    }
}
