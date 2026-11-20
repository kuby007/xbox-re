package com.fongmi.android.tv.api.loader;

import com.fongmi.android.tv.App;
import com.fongmi.quickjs.crawler.DrpySpider;
import com.fongmi.quickjs.crawler.Loader;
import com.fongmi.quickjs.crawler.WvSpider;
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
                // Channel dispatch (mutually exclusive, order fixed):
                // 1) api named as the drpy2 engine -> DrpySpider (no fetch;
                //    remote engines always run the bundled pinned engine)
                // 2) new-generation content (imports the "catvod" SDK)
                // 3) wv host-style content (with .wv suffix fallback)
                // 4) drpy content (engine fingerprint or bare rule)
                // 5) legacy channel
                Spider spider = DrpySpider.isEngineApi(api) ? loader.drpySpider(api, BaseLoader.get().dex(jar))
                        : isNewGen(api) ? ngSpider(api, jar)
                        : isLegacyModule(api) ? loader.spider(api, BaseLoader.get().dex(jar))
                        : isWv(api) ? loader.wvSpider(api)
                        : isDrpyContent(api) ? loader.drpySpider(api, BaseLoader.get().dex(jar))
                        : loader.spider(api, BaseLoader.get().dex(jar));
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

    // Legacy-format sources are ES modules whose default export (or
    // __jsEvalReturn) carries the spider object; the template adds
    // __JS_SPIDER__ itself, so the marker never appears in source text.
    // Such a module must never be claimed by the wv/drpy content sniffs
    // below (a stray `var rule =` or route-like pattern inside a legacy
    // module would otherwise reroute a working legacy source).
    private boolean isLegacyModule(String api) {
        try {
            String content = Module.get().fetch(api);
            return content != null && (content.contains("export default") || content.contains("__jsEvalReturn"));
        } catch (Throwable e) {
            return false;
        }
    }

    private boolean isWv(String api) {
        try {
            String content = Module.get().fetch(api);
            if (content != null && !content.isEmpty()) return WvSpider.isWvSource(content);
        } catch (Throwable ignored) {
        }
        return api != null && api.contains(".wv");
    }

    private boolean isDrpyContent(String api) {
        try {
            String content = Module.get().fetch(api);
            if (content == null || content.isEmpty()) return false;
            return DrpySpider.isEngineContent(content) || DrpySpider.isBareRule(content);
        } catch (Throwable e) {
            // Content unreachable: fail the load (SpiderNull, retried next
            // time) instead of silently misrouting to the legacy channel.
            SpiderDebug.log("jsloader", "fetch for engine detect failed api=%s error=%s", api, e.getMessage());
            throw new IllegalStateException("engine detect fetch failed api=" + api, e);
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
