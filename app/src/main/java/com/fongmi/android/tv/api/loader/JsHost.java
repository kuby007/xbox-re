package com.fongmi.android.tv.api.loader;

import android.webkit.CookieManager;

import com.fongmi.android.tv.Constant;
import com.fongmi.quickjs.host.Host;

// Host services for the new-generation (catvod class-style) JS engine.
// Mirrors FongMi TV's JsHost where this fork has an equivalent surface:
// the call timeout comes from Constant and cookies live in the WebView
// CookieManager. openWeb/dialog keep the Host defaults (no compatible
// App surface yet), as does getUserAgent.
final class JsHost implements Host {

    static final JsHost INSTANCE = new JsHost();

    private JsHost() {
    }

    @Override
    public long getCallTimeout() {
        return Constant.TIMEOUT_VOD;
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
