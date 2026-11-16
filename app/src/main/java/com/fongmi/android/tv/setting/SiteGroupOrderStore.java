package com.fongmi.android.tv.setting;

import android.text.TextUtils;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.api.config.VodConfig;
import com.fongmi.android.tv.utils.OrderMerge;
import com.github.catvod.utils.Prefers;
import com.google.gson.reflect.TypeToken;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.List;

/**
 * 站点选择弹窗里分类（分组）行的自定义顺序，按配置（cid）分别保存。
 * 合并规则与站点顺序一致（OrderMerge）：已存顺序优先、新分类追加末尾、已删分类自动剔除。
 * 只影响选择器内的显示顺序，不改配置数据本身。
 */
public class SiteGroupOrderStore {

    private static final String KEY_PREFIX = "site_dialog_group_order_";
    private static final Type TYPE = new TypeToken<List<String>>() {}.getType();

    public static List<String> sortGroups(List<String> groups) {
        if (groups == null || groups.size() < 2) return groups;
        List<String> saved = load();
        if (saved.isEmpty()) return groups;
        return OrderMerge.merge(saved, groups);
    }

    public static void save(List<String> groups) {
        if (groups == null) return;
        List<String> names = new ArrayList<>();
        for (String group : groups) {
            if (TextUtils.isEmpty(group)) continue;
            names.add(group);
        }
        Prefers.put(key(), App.gson().toJson(names));
    }

    private static List<String> load() {
        try {
            List<String> names = App.gson().fromJson(Prefers.getString(key(), "[]"), TYPE);
            return names == null ? new ArrayList<>() : names;
        } catch (Throwable e) {
            return new ArrayList<>();
        }
    }

    private static String key() {
        return KEY_PREFIX + VodConfig.getCid();
    }
}
