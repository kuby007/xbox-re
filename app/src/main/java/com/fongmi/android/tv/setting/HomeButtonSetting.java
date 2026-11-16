package com.fongmi.android.tv.setting;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.api.hk.HkConfig;
import com.fongmi.android.tv.lab.LabConfig;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 首页按钮定制配置（主存）：三区域有序列表 + 显隐集合，独立 SP "home_buttons"。
 * <p>
 * 模型只保存 13 个可动按钮：history/keep/refresh/proxy/ext/cache/sync/push_apk/
 * push_play/enhance/script/hiker/lab。固定按钮不进模型：search 隐含顶部显示区首位，
 * vod/live 隐含底部导航头部，setting 隐含底部导航尾部（渲染层拼装）。
 * 显隐与区域分离：隐藏只是 visible=false，按钮仍留在原区域列表里保住位置。
 * <p>
 * 迁移：首次运行（无 init 标记）按出厂默认布局生成，但 hiker/lab 若在旧开关
 * （HkConfig hk_nav_entry / LabConfig nav_entry 原始 SP 值）中已存为关，则
 * 仍进底部导航列表但 visible=false，不把用户已关掉的入口重新打开。
 * <p>
 * 实验室「显示入口」以本类为主存：LabConfig.getNavEntry()/setNavEntry() 委托到
 * isLabShown()/setLabShown()，并把结果镜像写回 lab 的原 SP 键（仅作迁移数据源）。
 */
public final class HomeButtonSetting {

    public static final String HISTORY = "history";
    public static final String KEEP = "keep";
    public static final String REFRESH = "refresh";
    public static final String PROXY = "proxy";
    public static final String EXT = "ext";
    public static final String CACHE = "cache";
    public static final String SYNC = "sync";
    public static final String PUSH_APK = "push_apk";
    public static final String PUSH_PLAY = "push_play";
    public static final String ENHANCE = "enhance";
    public static final String SCRIPT = "script";
    public static final String HIKER = "hiker";
    public static final String LAB = "lab";

    public static final int AREA_TOP_SHOW = 0;
    public static final int AREA_TOP_HIDE = 1;
    public static final int AREA_BOTTOM = 2;

    /** 顶部显示区可动按钮上限（另加固定 search 共 4 个）。 */
    public static final int MAX_TOP_SHOW = 3;

    private static final String PREF = "home_buttons";
    private static final String KEY_INIT = "init";
    private static final String KEY_TOP_SHOW = "top_show";
    private static final String KEY_TOP_HIDE = "top_hide";
    private static final String KEY_BOTTOM = "bottom";
    private static final String KEY_HIDDEN = "hidden";

    /** 全部可动按钮（校验/计数用）。 */
    public static final List<String> ALL = Arrays.asList(
            HISTORY, KEEP, REFRESH, PROXY, EXT, CACHE, SYNC, PUSH_APK, PUSH_PLAY, ENHANCE, SCRIPT, HIKER, LAB);

    /** 允许进入底部导航的可动按钮；其余一律禁止移入。 */
    private static final Set<String> BOTTOM_ALLOWED = new HashSet<>(Arrays.asList(HISTORY, KEEP, CACHE, HIKER, LAB));

    private static final List<String> DEFAULT_TOP_SHOW = Arrays.asList(HISTORY, KEEP, REFRESH);
    private static final List<String> DEFAULT_TOP_HIDE = Arrays.asList(PROXY, EXT, CACHE, SYNC, PUSH_APK, PUSH_PLAY, ENHANCE, SCRIPT);
    private static final List<String> DEFAULT_BOTTOM = Arrays.asList(HIKER, LAB);

    private static List<String> sTopShow;
    private static List<String> sTopHide;
    private static List<String> sBottom;
    private static Set<String> sHidden;
    private static boolean sLoaded;
    private static int sRevision;

    private HomeButtonSetting() {
    }

    private static SharedPreferences sp() {
        return App.get().getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    private static synchronized void ensure() {
        if (sLoaded) return;
        SharedPreferences sp = sp();
        if (!sp.getBoolean(KEY_INIT, false)) {
            sTopShow = new ArrayList<>(DEFAULT_TOP_SHOW);
            sTopHide = new ArrayList<>(DEFAULT_TOP_HIDE);
            sBottom = new ArrayList<>(DEFAULT_BOTTOM);
            sHidden = new HashSet<>();
            // 迁移：读已存值初始化，已关掉的入口保持隐藏（默认无存值时两开关均为开）。
            if (!HkConfig.get().getNavEntry()) sHidden.add(HIKER);
            if (!LabConfig.get().peekNavEntry()) sHidden.add(LAB);
            persist();
        } else {
            sTopShow = sanitize(parse(sp.getString(KEY_TOP_SHOW, "")), AREA_TOP_SHOW);
            sTopHide = sanitize(parse(sp.getString(KEY_TOP_HIDE, "")), AREA_TOP_HIDE);
            sBottom = sanitize(parse(sp.getString(KEY_BOTTOM, "")), AREA_BOTTOM);
            sHidden = new HashSet<>(parse(sp.getString(KEY_HIDDEN, "")));
            sHidden.retainAll(ALL);
            // 兜底：任何可动按钮若不在任何区域（旧数据/异常），补回顶部隐藏区末尾。
            for (String id : ALL) if (areaOfInternal(id) < 0) sTopHide.add(id);
        }
        sLoaded = true;
    }

    private static List<String> parse(String value) {
        List<String> list = new ArrayList<>();
        if (TextUtils.isEmpty(value)) return list;
        for (String part : value.split(",")) {
            String id = part.trim();
            if (!id.isEmpty()) list.add(id);
        }
        return list;
    }

    /** 去掉未知 id、重复项与不合规项（底导只留允许集、顶显截断到上限）。 */
    private static List<String> sanitize(List<String> raw, int area) {
        List<String> list = new ArrayList<>();
        for (String id : raw) {
            if (!ALL.contains(id) || list.contains(id)) continue;
            if (area == AREA_BOTTOM && !BOTTOM_ALLOWED.contains(id)) continue;
            if (area == AREA_TOP_SHOW && list.size() >= MAX_TOP_SHOW) continue;
            list.add(id);
        }
        return list;
    }

    private static void persist() {
        sp().edit()
                .putBoolean(KEY_INIT, true)
                .putString(KEY_TOP_SHOW, TextUtils.join(",", sTopShow))
                .putString(KEY_TOP_HIDE, TextUtils.join(",", sTopHide))
                .putString(KEY_BOTTOM, TextUtils.join(",", sBottom))
                .putString(KEY_HIDDEN, TextUtils.join(",", sHidden))
                .apply();
        sRevision++;
    }

    private static List<String> listFor(int area) {
        switch (area) {
            case AREA_TOP_SHOW:
                return sTopShow;
            case AREA_BOTTOM:
                return sBottom;
            default:
                return sTopHide;
        }
    }

    private static int areaOfInternal(String id) {
        if (sTopShow.contains(id)) return AREA_TOP_SHOW;
        if (sTopHide.contains(id)) return AREA_TOP_HIDE;
        if (sBottom.contains(id)) return AREA_BOTTOM;
        return -1;
    }

    /** 某区域的有序可动按钮列表（副本，含隐藏项）。 */
    public static synchronized List<String> getList(int area) {
        ensure();
        return new ArrayList<>(listFor(area));
    }

    /** 某区域实际要渲染的按钮：过滤隐藏项（缓存总开关等业务门由渲染层再过滤）。 */
    public static synchronized List<String> getVisibleList(int area) {
        ensure();
        List<String> list = new ArrayList<>();
        for (String id : listFor(area)) if (!sHidden.contains(id)) list.add(id);
        return list;
    }

    public static synchronized int getArea(String id) {
        ensure();
        return areaOfInternal(id);
    }

    public static synchronized boolean isVisible(String id) {
        ensure();
        return areaOfInternal(id) >= 0 && !sHidden.contains(id);
    }

    public static synchronized void setVisible(String id, boolean visible) {
        ensure();
        if (!ALL.contains(id)) return;
        if (visible) sHidden.remove(id);
        else sHidden.add(id);
        persist();
    }

    /** 区域内上下移动；已到边界返回 false。 */
    public static synchronized boolean moveWithin(String id, int offset) {
        ensure();
        List<String> list = listFor(areaOfInternal(id));
        int index = list.indexOf(id);
        int target = index + offset;
        if (index < 0 || target < 0 || target >= list.size()) return false;
        list.remove(index);
        list.add(target, id);
        persist();
        return true;
    }

    /**
     * 跨区域移动（追加到目标区域末尾）。硬约束在此拦截：
     * 底部导航只收 BOTTOM_ALLOWED；顶部显示区可动数不得超过 MAX_TOP_SHOW。
     */
    public static synchronized boolean moveToArea(String id, int area) {
        ensure();
        if (!ALL.contains(id)) return false;
        int from = areaOfInternal(id);
        if (from < 0 || from == area) return false;
        if (area == AREA_BOTTOM && !BOTTOM_ALLOWED.contains(id)) return false;
        if (area == AREA_TOP_SHOW && sTopShow.size() >= MAX_TOP_SHOW) return false;
        listFor(from).remove(id);
        listFor(area).add(id);
        persist();
        return true;
    }

    public static boolean canMoveToArea(String id, int area) {
        if (area == AREA_BOTTOM && !BOTTOM_ALLOWED.contains(id)) return false;
        synchronized (HomeButtonSetting.class) {
            ensure();
            if (area == AREA_TOP_SHOW && areaOfInternal(id) != AREA_TOP_SHOW && sTopShow.size() >= MAX_TOP_SHOW) return false;
        }
        return true;
    }

    /** 实验室显示状态（主存）：在任一区域且未隐藏。 */
    public static synchronized boolean isLabShown() {
        ensure();
        return areaOfInternal(LAB) >= 0 && !sHidden.contains(LAB);
    }

    /** 实验室显隐切换：只改显隐，区域/位置不变。 */
    public static synchronized void setLabShown(boolean shown) {
        setVisible(LAB, shown);
    }

    /** 恢复出厂默认布局（全部可动按钮回到默认区域且可见，不再读旧开关）。 */
    public static synchronized void reset() {
        ensure();
        sTopShow = new ArrayList<>(DEFAULT_TOP_SHOW);
        sTopHide = new ArrayList<>(DEFAULT_TOP_HIDE);
        sBottom = new ArrayList<>(DEFAULT_BOTTOM);
        sHidden = new HashSet<>();
        persist();
    }

    /** 当前已显示的可动按钮数（定制界面 summary 用）。 */
    public static synchronized int getVisibleCount() {
        ensure();
        int count = 0;
        for (String id : ALL) if (!sHidden.contains(id)) count++;
        return count;
    }

    public static synchronized int getTotalCount() {
        return ALL.size();
    }

    /** 配置版本号：每次变更 +1，首页 onResume 据此决定是否重建导航/工具栏。 */
    public static synchronized int revision() {
        ensure();
        return sRevision;
    }
}
