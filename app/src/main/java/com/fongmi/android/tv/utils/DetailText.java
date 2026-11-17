package com.fongmi.android.tv.utils;

/**
 * 详情页文字合成的纯逻辑（无 Android 依赖，可 JVM 冒烟）。
 * 移植 webhtv 详情页版式时定版：年份/地区/类型整串并入简介正文、集名清洗名⇄原名切换。
 */
public final class DetailText {

    private DetailText() {
    }

    /**
     * 简介合并：other 串（年份+地区+类型）在前、简介原文在后，换行连接。
     * 任一为空时只返回另一串；都为空返回空串。
     */
    public static String mergeContent(String other, String content) {
        String o = other == null ? "" : other;
        String c = content == null ? "" : content;
        if (o.isEmpty()) return c;
        if (c.isEmpty()) return o;
        return o + "\n" + c;
    }

    /** 集名取值：cleaned 时过 NameCleaner，否则原样返回。 */
    public static String episodeName(String displayName, boolean cleaned) {
        return cleaned ? NameCleaner.clean(displayName) : displayName;
    }
}
