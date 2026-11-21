package com.fongmi.android.tv.utils.localize;

import android.net.Uri;
import android.text.TextUtils;

import com.fongmi.android.tv.utils.UrlUtil;
import com.github.catvod.net.OkHttp;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 接口 JSON 的工作区解析：只有 spider / sites / lives 三个参数进入工作区，
 * 其余参数（parses/rules/headers/proxy 等）不建模，产物里原文透传。
 * 片段分类与脚本管理的类型口径一致：结构名用 JSON 键名，类型用 PY/JS/CSP/HTML。
 */
public final class InterfaceParser {

    public static final String KIND_SPIDER = "spider";
    public static final String KIND_SITE = "site";
    public static final String KIND_LIVE = "live";

    public static final class Frag {
        public String id;
        public String kind;
        public String label;
        public List<String> cats = new ArrayList<>();
        public JSONObject json;
        public int index;
        /** 来自 sites_bac / lives_bac（黑名单口径同脚本管理：保留数据、不进生效配置）。 */
        public boolean bac;
    }

    public static final class Parsed {
        public String text;
        public JSONObject root;
        public String spiderRaw = "";
        public final List<Frag> frags = new ArrayList<>();
        public final Map<String, Frag> byId = new LinkedHashMap<>();

        public Frag frag(String id) {
            return byId.get(id);
        }
    }

    private InterfaceParser() {
    }

    public static String fetchText(String url) throws Exception {
        String target = url;
        if (LocalizeEngine.isLocalUrl(url)) {
            // 本地文件直读磁盘（管理侧取数口径，与 LocalScriptSource/LocalizeFiles 一致）：
            // localFile 已按 Path.local 锚定存储根，文件存在就直读；裸路径/file: 形式都覆盖。
            // 注册与显示的地址保持原样不动。
            File file = LocalizeEngine.localFile(url);
            if (file != null && file.isFile()) {
                String local = LocalizeFiles.read(file);
                if (!TextUtils.isEmpty(local)) return local;
            }
            if (file != null) target = "file://" + file.getAbsolutePath();
        }
        String text = OkHttp.string(UrlUtil.convert(target));
        if (TextUtils.isEmpty(text)) throw new IllegalStateException("empty response: " + url);
        return text;
    }

    public static Parsed parse(String text) throws Exception {
        Parsed parsed = new Parsed();
        parsed.text = text;
        parsed.root = new JSONObject(text);
        parsed.spiderRaw = parsed.root.optString("spider", "");
        if (!TextUtils.isEmpty(parsed.spiderRaw)) {
            Frag frag = new Frag();
            frag.id = InterfaceWorkState.spiderId();
            frag.kind = KIND_SPIDER;
            frag.label = fileName(splitMd5(parsed.spiderRaw)[0]);
            if (TextUtils.isEmpty(frag.label)) frag.label = "spider";
            frag.cats.add(KIND_SPIDER);
            frag.index = -1;
            add(parsed, frag);
        }
        addSites(parsed, parsed.root.optJSONArray("sites"), false);
        addLives(parsed, parsed.root.optJSONArray("lives"), false);
        addSites(parsed, parsed.root.optJSONArray("sites_bac"), true);
        addLives(parsed, parsed.root.optJSONArray("lives_bac"), true);
        return parsed;
    }

    private static void addSites(Parsed parsed, JSONArray sites, boolean bac) {
        if (sites == null) return;
        for (int i = 0; i < sites.length(); i++) {
            JSONObject site = sites.optJSONObject(i);
            if (site == null || site.length() == 0) continue;
            Frag frag = new Frag();
            frag.kind = KIND_SITE;
            frag.json = site;
            frag.index = i;
            frag.bac = bac;
            frag.id = InterfaceWorkState.siteId(site.optString("key", ""));
            frag.label = site.optString("name", "");
            if (TextUtils.isEmpty(frag.label)) frag.label = site.optString("key", "");
            frag.cats.add("sites");
            String engine = engineOf(site);
            if (!TextUtils.isEmpty(engine)) frag.cats.add(engine);
            add(parsed, frag);
        }
    }

    private static void addLives(Parsed parsed, JSONArray lives, boolean bac) {
        if (lives == null) return;
        for (int i = 0; i < lives.length(); i++) {
            JSONObject live = lives.optJSONObject(i);
            if (live == null || live.length() == 0) continue;
            Frag frag = new Frag();
            frag.kind = KIND_LIVE;
            frag.json = live;
            frag.index = i;
            frag.bac = bac;
            frag.id = InterfaceWorkState.liveId(live.optString("name", ""));
            frag.label = live.optString("name", "");
            if (TextUtils.isEmpty(frag.label)) frag.label = fileName(live.optString("url", ""));
            frag.cats.add("lives");
            add(parsed, frag);
        }
    }

    private static void add(Parsed parsed, Frag frag) {
        if (parsed.byId.containsKey(frag.id)) return;
        parsed.frags.add(frag);
        parsed.byId.put(frag.id, frag);
    }

    /** 站点引擎分类：只看 api 标记与 homePage，与 App 自身的分流口径一致。 */
    public static String engineOf(JSONObject site) {
        String api = site.optString("api", "");
        if (api.startsWith("csp_")) return "CSP";
        if (api.contains(".js")) return "JS";
        if (api.contains(".py")) return "PY";
        if (!TextUtils.isEmpty(site.optString("homePage", ""))
                || !TextUtils.isEmpty(site.optString("home_page", ""))
                || !TextUtils.isEmpty(site.optString("webHome", ""))
                || !TextUtils.isEmpty(site.optString("web_home", ""))) return "HTML";
        return "";
    }

    /** 拆分 "url;md5;hash" 形式的引用，返回 [url, md5OrNull]。 */
    public static String[] splitMd5(String ref) {
        if (ref == null) return new String[]{"", null};
        int idx = ref.indexOf(";md5;");
        if (idx < 0) return new String[]{ref, null};
        String md5 = ref.substring(idx + 5).trim();
        return new String[]{ref.substring(0, idx), TextUtils.isEmpty(md5) ? null : md5};
    }

    /** 引用地址的文件名段（去掉 ;md5; 后缀、查询串与片段），解码后返回，可为空串。 */
    public static String fileName(String url) {
        if (TextUtils.isEmpty(url)) return "";
        String name = splitMd5(url)[0];
        int cut = name.length();
        int q = name.indexOf('?');
        if (q >= 0) cut = Math.min(cut, q);
        int h = name.indexOf('#');
        if (h >= 0) cut = Math.min(cut, h);
        name = name.substring(0, cut);
        int slash = name.lastIndexOf('/');
        if (slash >= 0) name = name.substring(slash + 1);
        try {
            name = Uri.decode(name);
        } catch (Exception ignored) {
        }
        return name == null ? "" : name.trim();
    }
}
