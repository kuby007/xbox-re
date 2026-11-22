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
 * 首页按钮定制配置（主存）：三区域有序列表，独立 SP "home_buttons"。
 * <p>
 * 二轮改版模型：显隐不再是独立维度，**位置即显隐**——按钮在顶部显示区/底部导航
 * 即显示，在顶部隐藏区（⋮ 子菜单）即隐藏态。定制界面是一条连续列表，排序只靠
 * 上移/下移，移动贯穿三区：移出区域边界即变更区域归属（move() 在扁平列表上操作）。
 * 模型只保存 15 个可动按钮：history/keep/refresh/proxy/ext/cache/sync/push_apk/
 * push_play/enhance/script/hiker/lab/iface/grid。固定按钮不进模型：search 隐含顶部显示区首位，
 * vod/live 隐含底部导航头部，setting 隐含底部导航尾部（渲染层拼装）。
 * <p>
 * 硬约束在 move() 边界拦截：顶部显示区可动数 ≤ MAX_TOP_SHOW（搜索恒在首位）；
 * 底部导航只收 BOTTOM_ALLOWED（其余下移跨界被挡），且拼装总数（固定点播/直播/
 * 设置 3 项 + 可动）不得超过 MAX_BOTTOM_ITEMS——BottomNavigationView 的硬上限
 * 是 6，超限时 HomeActivity 重建导航会抛 IllegalArgumentException；旧版本存下的
 * 超限配置在加载时自愈（超出可动从底区末尾移入顶部隐藏区）。点播/直播/设置不在
 * 模型里，天然不可移动。实验室「显示入口」以本类为主存：开 ⇔ lab 不在顶部隐藏区，
 * 关 ⇔ lab 在顶部隐藏区；LabConfig.getNavEntry()/setNavEntry() 委托到
 * isLabShown()/setLabShown()，persist 时同步镜像回 lab 原 SP 键。
 * <p>
 * 迁移：① 首次运行（无 init 标记）按出厂默认布局生成，hiker/lab 若在旧开关
 * （HkConfig hk_nav_entry / LabConfig nav_entry 原始 SP 值）中已存为关，则直接
 * 进顶部隐藏区，不把用户已关掉的入口重新打开。② 旧模型（init 已有但无 model_v2
 * 标记）一次性迁移：三区列表保留，旧 hidden 集里的项一律迁入顶部隐藏区末尾
 * （按其原区域顺序），其余按原区域，随后删 hidden 键。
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
    public static final String IFACE = "iface";
    public static final String GRID = "grid";

    public static final int AREA_TOP_SHOW = 0;
    public static final int AREA_TOP_HIDE = 1;
    public static final int AREA_BOTTOM = 2;

    /** 顶部显示区可动按钮上限（另加固定 search 共 5 个）。 */
    public static final int MAX_TOP_SHOW = 4;

    /** 底部导航拼装总数上限（BottomNavigationView 硬上限，超限抛异常崩溃）。 */
    public static final int MAX_BOTTOM_ITEMS = 6;

    /** 底部固定项数（vod/live/setting，渲染层拼装、不进模型；直播按业务显隐只会让实际渲染更少）。 */
    private static final int BOTTOM_FIXED_COUNT = 3;

    /** 底部区可动按钮上限 = 拼装上限 − 固定项。容量按拼装列表条数计。 */
    public static final int MAX_BOTTOM_MOVABLE = MAX_BOTTOM_ITEMS - BOTTOM_FIXED_COUNT;

    /** move() 结果：成功 / 已到列表尽头 / 顶部显示区满员被挡 / 禁入底部导航被挡 / 底部导航满员被挡。 */
    public enum MoveResult {
        OK, EDGE, TOP_FULL, BOTTOM_FORBIDDEN, BOTTOM_FULL
    }

    private static final String PREF = "home_buttons";
    private static final String KEY_INIT = "init";
    private static final String KEY_MODEL_V2 = "model_v2";
    private static final String KEY_TOP_SHOW = "top_show";
    private static final String KEY_TOP_HIDE = "top_hide";
    private static final String KEY_BOTTOM = "bottom";
    private static final String KEY_HIDDEN = "hidden";
    private static final String KEY_LAB_LAST_AREA = "lab_last_area";
    private static final String KEY_IFACE_PLACED = "iface_placed";

    /** 全部可动按钮（校验/计数用）。 */
    public static final List<String> ALL = Arrays.asList(
            HISTORY, KEEP, REFRESH, PROXY, EXT, CACHE, SYNC, PUSH_APK, PUSH_PLAY, ENHANCE, SCRIPT, HIKER, LAB, IFACE, GRID);

    /** 允许进入底部导航的可动按钮；其余一律禁止移入。 */
    private static final Set<String> BOTTOM_ALLOWED = new HashSet<>(Arrays.asList(HISTORY, KEEP, CACHE, HIKER, LAB));

    /** 出厂默认布局（2026-11-21 用户定版）：顶显 代理/脚本/缓存/接口管理，底导 小程序/收藏/历史，余者进 ⋮ 区。 */
    private static final List<String> DEFAULT_TOP_SHOW = Arrays.asList(PROXY, SCRIPT, CACHE, IFACE);
    private static final List<String> DEFAULT_TOP_HIDE = Arrays.asList(REFRESH, EXT, SYNC, ENHANCE, PUSH_APK, PUSH_PLAY, LAB, GRID);
    private static final List<String> DEFAULT_BOTTOM = Arrays.asList(HIKER, KEEP, HISTORY);

    private static List<String> sTopShow;
    private static List<String> sTopHide;
    private static List<String> sBottom;
    private static boolean sLoaded;
    private static int sRevision;

    private HomeButtonSetting() {
    }

    private static SharedPreferences sp() {
        return App.get().getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    /** 外部整表替换（如备份恢复写回 SP）后调用：丢弃内存缓存，下次读取按新值重载。 */
    public static synchronized void reload() {
        sLoaded = false;
        sRevision++;
    }

    private static synchronized void ensure() {
        if (sLoaded) return;
        SharedPreferences sp = sp();
        if (!sp.getBoolean(KEY_INIT, false)) {
            sTopShow = new ArrayList<>(DEFAULT_TOP_SHOW);
            sTopHide = new ArrayList<>(DEFAULT_TOP_HIDE);
            sBottom = new ArrayList<>(DEFAULT_BOTTOM);
            // 迁移：读已存值初始化，已关掉的入口直接进顶部隐藏区（默认无存值时两开关均为开）。
            if (!HkConfig.get().getNavEntry()) moveToAreaInternal(HIKER, AREA_TOP_HIDE);
            if (!LabConfig.get().peekNavEntry()) moveToAreaInternal(LAB, AREA_TOP_HIDE);
            persist();
        } else if (!sp.getBoolean(KEY_MODEL_V2, false)) {
            // 旧模型一次性迁移：hidden 集里的项迁入顶部隐藏区，其余按原区域。
            sTopShow = sanitize(parse(sp.getString(KEY_TOP_SHOW, "")), AREA_TOP_SHOW);
            sTopHide = sanitize(parse(sp.getString(KEY_TOP_HIDE, "")), AREA_TOP_HIDE);
            sBottom = sanitize(parse(sp.getString(KEY_BOTTOM, "")), AREA_BOTTOM);
            Set<String> hidden = new HashSet<>(parse(sp.getString(KEY_HIDDEN, "")));
            hidden.retainAll(ALL);
            List<String> migrants = new ArrayList<>();
            for (String id : sTopShow) if (hidden.contains(id)) migrants.add(id);
            for (String id : sBottom) if (hidden.contains(id)) migrants.add(id);
            sTopShow.removeAll(migrants);
            sBottom.removeAll(migrants);
            for (String id : migrants) if (!sTopHide.contains(id)) sTopHide.add(id);
            for (String id : ALL) if (areaOfInternal(id) < 0) sTopHide.add(id);
            persist();
        } else {
            sTopShow = sanitize(parse(sp.getString(KEY_TOP_SHOW, "")), AREA_TOP_SHOW);
            sTopHide = sanitize(parse(sp.getString(KEY_TOP_HIDE, "")), AREA_TOP_HIDE);
            sBottom = sanitize(parse(sp.getString(KEY_BOTTOM, "")), AREA_BOTTOM);
            // 兜底：任何可动按钮若不在任何区域（异常数据），补回顶部隐藏区末尾。
            for (String id : ALL) if (areaOfInternal(id) < 0) sTopHide.add(id);
        }
        // 新按钮「接口管理」一次性安置（仅首个带它的版本跑一次）：顶部显示区有缓存
        // 且未满 → 插到缓存之后（用户定版位置）；否则落顶部隐藏区末尾。之后任由用户自定。
        if (!sp.getBoolean(KEY_IFACE_PLACED, false)) {
            int area = areaOfInternal(IFACE);
            if (area == AREA_TOP_HIDE || area < 0) {
                sTopHide.remove(IFACE);
                int cacheIdx = sTopShow.indexOf(CACHE);
                if (cacheIdx >= 0 && sTopShow.size() < MAX_TOP_SHOW) sTopShow.add(cacheIdx + 1, IFACE);
                else sTopHide.add(IFACE);
            }
            sp().edit().putBoolean(KEY_IFACE_PLACED, true).apply();
            persist();
        }
        // 存量自愈：旧版本（无底区容量约束）存下的超限配置会让首页拼装超 6 崩溃，加载时修复并回存。
        if (healBottomOverflow()) persist();
        sLoaded = true;
    }

    /**
     * 底区超限自愈：可动数超过 MAX_BOTTOM_MOVABLE 时，把超出部分（底区末尾段、保序）
     * 移入顶部隐藏区末尾。返回是否发生了修复。
     */
    private static boolean healBottomOverflow() {
        boolean healed = false;
        while (sBottom.size() > MAX_BOTTOM_MOVABLE) {
            sTopHide.add(sBottom.remove(MAX_BOTTOM_MOVABLE));
            healed = true;
        }
        return healed;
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
                .putBoolean(KEY_MODEL_V2, true)
                .putString(KEY_TOP_SHOW, TextUtils.join(",", sTopShow))
                .putString(KEY_TOP_HIDE, TextUtils.join(",", sTopHide))
                .putString(KEY_BOTTOM, TextUtils.join(",", sBottom))
                .remove(KEY_HIDDEN)
                .apply();
        sRevision++;
        // 实验室镜像：lab 的原 SP 键只作迁移数据源，状态变化时同步写回保持一致。
        // 显隐值在这里直接算好传入，避免镜像方法回调本类造成 ensure() 自递归。
        LabConfig.get().mirrorNavEntry(areaOfInternal(LAB) == AREA_TOP_SHOW || areaOfInternal(LAB) == AREA_BOTTOM);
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

    /** 无约束的区域间移动（仅迁移初始化用）：从原区域摘下、追加到目标区域末尾。 */
    private static void moveToAreaInternal(String id, int area) {
        int from = areaOfInternal(id);
        if (from < 0 || from == area) return;
        listFor(from).remove(id);
        listFor(area).add(id);
    }

    /** 某区域的有序可动按钮列表（副本）。 */
    public static synchronized List<String> getList(int area) {
        ensure();
        return new ArrayList<>(listFor(area));
    }

    /**
     * 某区域实际要渲染的按钮：新模型下区域列表即渲染列表
     * （顶部显示区→工具栏、顶部隐藏区→⋮ 子菜单、底部区→底部导航；
     * 缓存总开关等业务门由渲染层再过滤）。
     */
    public static synchronized List<String> getVisibleList(int area) {
        ensure();
        return new ArrayList<>(listFor(area));
    }

    public static synchronized int getArea(String id) {
        ensure();
        return areaOfInternal(id);
    }

    /** 是否处于显示态：不在顶部隐藏区即显示（lab/hiker 的入口开关即读此语义）。 */
    public static synchronized boolean isVisible(String id) {
        ensure();
        int area = areaOfInternal(id);
        return area == AREA_TOP_SHOW || area == AREA_BOTTOM;
    }

    /** 扁平列表（顶显 + ⋮区 + 底导拼接），定制界面按此渲染一条连续列表。 */
    public static synchronized List<String> flatList() {
        ensure();
        List<String> flat = new ArrayList<>(sTopShow);
        flat.addAll(sTopHide);
        flat.addAll(sBottom);
        return flat;
    }

    /**
     * 上移/下移一位（offset 的符号定方向），移出区域边界即变更区域归属。
     * 边界约束：跨入顶部显示区时满员 → TOP_FULL；跨入底部导航时不在允许集
     * → BOTTOM_FORBIDDEN、拼装将超上限 → BOTTOM_FULL；已到整表尽头 → EDGE。
     * 被挡时数据不变，界面层据结果提示。
     * <p>
     * 实现按区域列表操作（旧实现是扁平列表交换：跨区靠与相邻区边界项交换，
     * 目标区为空时没有交换伙伴、位置索引越界被判 EDGE——底区两个按钮都被移走后
     * 任何按钮都下移不回来；相邻区为空时还会跳区）。新实现：区内与邻项交换；
     * 跨区时目标区非空则落在目标区边界项内侧（与旧交换的落点逐案等价、边界项
     * 保留原区），目标区为空则退化为边界平移（扁平次序不变、只改归属）。
     */
    public static synchronized MoveResult move(String id, int offset) {
        ensure();
        if (!ALL.contains(id) || offset == 0) return MoveResult.EDGE;
        int fromArea = areaOfInternal(id);
        if (fromArea < 0) return MoveResult.EDGE;
        int dir = offset > 0 ? 1 : -1;
        List<String> from = listFor(fromArea);
        int index = from.indexOf(id);
        int swap = index + dir;
        if (swap >= 0 && swap < from.size()) {
            from.set(index, from.get(swap));
            from.set(swap, id);
            if (LAB.equals(id) && fromArea != AREA_TOP_HIDE) {
                sp().edit().putInt(KEY_LAB_LAST_AREA, fromArea).apply();
            }
            persist();
            return MoveResult.OK;
        }
        int toArea = fromArea + dir;
        if (toArea < AREA_TOP_SHOW || toArea > AREA_BOTTOM) return MoveResult.EDGE;
        if (toArea == AREA_TOP_SHOW && sTopShow.size() >= MAX_TOP_SHOW) return MoveResult.TOP_FULL;
        if (toArea == AREA_BOTTOM) {
            if (!BOTTOM_ALLOWED.contains(id)) return MoveResult.BOTTOM_FORBIDDEN;
            if (sBottom.size() >= MAX_BOTTOM_MOVABLE) return MoveResult.BOTTOM_FULL;
        }
        List<String> to = listFor(toArea);
        from.remove(index);
        if (to.isEmpty()) {
            to.add(id);
        } else if (dir > 0) {
            to.add(1, id);
        } else {
            to.add(to.size() - 1, id);
        }
        if (LAB.equals(id)) {
            // lab 的「上次所在显示区」：落在显示区记落点，被拖进 ⋮ 区记来源，供开关拨开时恢复
            if (toArea != AREA_TOP_HIDE) sp().edit().putInt(KEY_LAB_LAST_AREA, toArea).apply();
            else if (fromArea != AREA_TOP_HIDE) sp().edit().putInt(KEY_LAB_LAST_AREA, fromArea).apply();
        }
        persist();
        return MoveResult.OK;
    }

    /** 实验室显示状态（主存）：不在顶部隐藏区即为开。 */
    public static synchronized boolean isLabShown() {
        ensure();
        return areaOfInternal(LAB) != AREA_TOP_HIDE && areaOfInternal(LAB) >= 0;
    }

    /**
     * 实验室显隐切换（位置即显隐）：关 → 把 lab 挪进顶部隐藏区（原区域记入
     * lab_last_area）；开 → 挪回上次所在显示区（从未记录时回底部导航；
     * 目标为顶部显示区但满员时退回底部导航）。
     */
    public static synchronized void setLabShown(boolean shown) {
        ensure();
        if (shown == isLabShown()) return;
        if (!shown) {
            int from = areaOfInternal(LAB);
            if (from != AREA_TOP_HIDE && from >= 0) sp().edit().putInt(KEY_LAB_LAST_AREA, from).apply();
            moveToAreaInternal(LAB, AREA_TOP_HIDE);
        } else {
            int target = sp().getInt(KEY_LAB_LAST_AREA, AREA_BOTTOM);
            if (target != AREA_TOP_SHOW && target != AREA_BOTTOM) target = AREA_BOTTOM;
            if (target == AREA_TOP_SHOW && sTopShow.size() >= MAX_TOP_SHOW) target = AREA_BOTTOM;
            if (target == AREA_BOTTOM && sBottom.size() >= MAX_BOTTOM_MOVABLE) target = AREA_TOP_SHOW;
            // 两显示区皆满：保持隐藏，防底导拼装超上限崩溃（常规路径不可达的兜底）
            if (target == AREA_TOP_SHOW && sTopShow.size() >= MAX_TOP_SHOW) return;
            moveToAreaInternal(LAB, target);
        }
        persist();
    }

    /** 恢复出厂默认布局（全部可动按钮回到默认区域）。 */
    public static synchronized void reset() {
        ensure();
        sTopShow = new ArrayList<>(DEFAULT_TOP_SHOW);
        sTopHide = new ArrayList<>(DEFAULT_TOP_HIDE);
        sBottom = new ArrayList<>(DEFAULT_BOTTOM);
        sp().edit().remove(KEY_LAB_LAST_AREA).apply();
        persist();
    }

    /** 当前处于显示态的可动按钮数（定制界面 summary 用）：顶显 + 底导。 */
    public static synchronized int getVisibleCount() {
        ensure();
        return sTopShow.size() + sBottom.size();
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
