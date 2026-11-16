package com.fongmi.android.tv.utils;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 已存顺序与当前列表的合并（纯逻辑）：
 * 已存顺序优先（且只保留当前仍存在的项，已删项自动剔除），
 * 当前列表中未被已存顺序覆盖的项按原相对次序追加在末尾（新项默认排末尾）。
 */
public final class OrderMerge {

    private OrderMerge() {
    }

    public static List<String> merge(List<String> saved, List<String> current) {
        List<String> result = new ArrayList<>();
        if (current == null || current.isEmpty()) return result;
        Set<String> present = new HashSet<>(current);
        Set<String> added = new HashSet<>();
        if (saved != null) {
            for (String key : saved) {
                if (key != null && present.contains(key) && added.add(key)) result.add(key);
            }
        }
        for (String key : current) {
            if (key != null && added.add(key)) result.add(key);
        }
        return result;
    }
}
