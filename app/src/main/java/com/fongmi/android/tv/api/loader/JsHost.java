package com.fongmi.android.tv.api.loader;

import android.webkit.CookieManager;

import com.fongmi.android.tv.Constant;
import com.fongmi.android.tv.ui.web.SpiderWebActivity;
import com.fongmi.quickjs.host.Host;
import com.github.catvod.Runtime;

import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

// Host services for the new-generation (catvod class-style) JS engine.
// Mirrors FongMi TV's JsHost where this fork has an equivalent surface:
// the call timeout comes from Constant, cookies live in the WebView
// CookieManager, dialog routes to the App-registered SpiderDialog host
// through Runtime, and openWeb / getUserAgent are served by this fork's
// SpiderWebActivity.
final class JsHost implements Host {

    static final JsHost INSTANCE = new JsHost();

    private JsHost() {
    }

    @Override
    public long getCallTimeout() {
        return Constant.TIMEOUT_VOD;
    }

    @Override
    public CompletableFuture<String> dialog(String options) {
        return Runtime.dialog(options, null);
    }

    @Override
    public CompletableFuture<String> dialog(String options, Function<String, CompletableFuture<String>> callback) {
        return Runtime.dialog(options, callback);
    }

    @Override
    public boolean openWeb(String options) {
        return SpiderWebActivity.openWeb(options);
    }

    @Override
    public String getUserAgent() {
        return SpiderWebActivity.getUserAgent();
    }

    @Override
    public String getCookie(String url) {
        try {
            String cookie = CookieManager.getInstance().getCookie(url);
            return cookie == null ? "" : cookie;
        } catch (RuntimeException e) {
            return "";
        }
    }

    @Override
    public boolean setCookie(String url, String cookie) {
        try {
            CookieManager.getInstance().setCookie(url, cookie);
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }
}
