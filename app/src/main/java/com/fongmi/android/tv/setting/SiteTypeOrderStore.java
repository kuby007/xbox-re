package com.fongmi.android.tv.setting;

import android.text.TextUtils;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.api.config.VodConfig;
import com.fongmi.android.tv.bean.Class;
import com.fongmi.android.tv.utils.OrderMerge;
import com.github.catvod.utils.Prefers;
import com.google.gson.reflect.TypeToken;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 首页分类标签的自定义顺序，按配置（cid）+ 站点（siteKey）分别保存。
 * 合并规则与站点 / 分组顺序一致（OrderMerge）：已存顺序优先、新分类追加末尾、已删分类自动剔除。
 * 只影响首页标签与 pager 的显示顺序，不改配置数据与站点返回的原始次序。
 * 合成「首页」标签（typeId=home）不入存、恒居首位。
 */
public class SiteTypeOrderStore {

    private static final String KEY_PREFIX = "site_type_order_";
    private static final String HOME_ID = "home";
    private static final Type TYPE = new TypeToken<List<String>>() {}.getType();

    /** 按已存顺序重排站点分类（纯映射：已存 id 优先，其余按原相对次序补齐）。 */
    public static List<Class> sort(String siteKey, List<Class> types) {
        if (types == null || types.size() < 2) return types;
        List<String> saved = load(siteKey);
        if (saved.isEmpty()) return types;
        List<String> current = new ArrayList<>();
        for (Class type : types) current.add(type == null ? null : type.getTypeId());
        List<String> merged = OrderMerge.merge(saved, current);
        List<Class> result = new ArrayList<>();
        Set<Class> used = new HashSet<>();
        for (String id : merged) {
            for (Class type : types) {
                if (type != null && !used.contains(type) && TextUtils.equals(id, type.getTypeId())) {
                    result.add(type);
                    used.add(type);
                    break;
                }
            }
        }
        for (Class type : types) if (type != null && !used.contains(type)) result.add(type);
        return result;
    }

    public static void save(String siteKey, List<Class> items) {
        if (items == null) return;
        List<String> ids = new ArrayList<>();
        for (Class item : items) {
            if (item == null || TextUtils.isEmpty(item.getTypeId())) continue;
            if (HOME_ID.equals(item.getTypeId())) continue;
            ids.add(item.getTypeId());
        }
        Prefers.put(key(siteKey), App.gson().toJson(ids));
    }

    private static List<String> load(String siteKey) {
        try {
            List<String> ids = App.gson().fromJson(Prefers.getString(key(siteKey), "[]"), TYPE);
            return ids == null ? new ArrayList<>() : ids;
        } catch (Throwable e) {
            return new ArrayList<>();
        }
    }

    private static String key(String siteKey) {
        return KEY_PREFIX + VodConfig.getCid() + "_" + (siteKey == null ? "" : siteKey);
    }
}
