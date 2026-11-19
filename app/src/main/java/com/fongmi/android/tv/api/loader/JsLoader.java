package com.fongmi.android.tv.api.loader;

import com.fongmi.android.tv.App;
import com.fongmi.quickjs.crawler.Loader;
import com.fongmi.quickjs.utils.Module;
import com.github.catvod.crawler.Spider;
import com.github.catvod.crawler.SpiderDebug;
import com.github.catvod.crawler.SpiderNull;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

public class JsLoader {

    // New-generation (FongMi TV 5.8.5+) spiders are ES modules that import
    // the SDK from "catvod"; legacy spiders never do. Channel order in
    // getSpider: new-gen sniff first, then the legacy loader.
    private static final Pattern NEW_GEN = Pattern.compile("from\\s+[\"']catvod[\"']");

    private final ConcurrentHashMap<String, Spider> spiders;
    private final Loader loader;
    private volatile String recent;
    private volatile NgSession ng;

    public JsLoader() {
        spiders = new ConcurrentHashMap<>();
        loader = new Loader();
    }

    public void clear() {
        spiders.values().forEach(Spider::destroy);
        // The new-generation Spider releases its runtime from close(), not destroy().
        spiders.values().forEach(spider -> {
            if (spider instanceof com.fongmi.quickjs.ng.crawler.Spider) ((com.fongmi.quickjs.ng.crawler.Spider) spider).close();
        });
        Module.get().clear();
        if (ng != null) ng.module.clear();
        spiders.clear();
        recent = null;
    }

    public void setRecent(String recent) {
        this.recent = recent;
    }

    public Spider getSpider(String key, String api, String ext, String jar) {
        return spiders.computeIfAbsent(key, k -> {
            try {
                Spider spider = isNewGen(api) ? ngSpider(api, jar) : loader.spider(api, BaseLoader.get().dex(jar));
                spider.siteKey = key;
                spider.init(App.get(), ext);
                return spider;
            } catch (Throwable e) {
                SpiderDebug.log("JsLoader", "JS spider init failed: key=%s api=%s", key, api);
                SpiderDebug.log("JsLoader", e);
                e.printStackTrace();
                return new SpiderNull();
            }
        });
    }

    public Object[] proxy(Map<String, String> params) throws Exception {
        if (recent == null) return null;
        Spider spider = spiders.get(recent);
        return spider != null ? spider.proxy(params) : null;
    }

    private boolean isNewGen(String api) {
        try {
            String content = Module.get().fetch(api);
            return content != null && NEW_GEN.matcher(content).find();
        } catch (Throwable e) {
            return false;
        }
    }

    private Spider ngSpider(String api, String jar) {
        NgSession session = ngSession();
        return session.loader.spider(api, BaseLoader.get().dex(jar), JsHost.INSTANCE, session.module);
    }

    private NgSession ngSession() {
        NgSession session = ng;
        if (session == null) {
            synchronized (this) {
                session = ng;
                if (session == null) ng = session = new NgSession();
            }
        }
        return session;
    }

    // Lazily created so the bundled QuickJS runtime (.so) only loads when a
    // new-generation spider is actually used.
    private static final class NgSession {

        final com.fongmi.quickjs.ng.crawler.Loader loader;
        final com.fongmi.quickjs.ng.utils.Module module;

        NgSession() {
            loader = new com.fongmi.quickjs.ng.crawler.Loader();
            module = new com.fongmi.quickjs.ng.utils.Module();
        }
    }
}
