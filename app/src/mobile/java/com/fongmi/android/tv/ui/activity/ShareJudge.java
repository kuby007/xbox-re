package com.fongmi.android.tv.ui.activity;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;

/**
 * 分享总门的嗅探判型（纯逻辑、零 Android 依赖，harness 可单机验）：
 * json 与 zip 在分发前先判型，判据全部对齐仓内现行口径，不新发明规则——
 * 点播接口＝顶层带 sites（VodConfig 解析口径）；海阔规则＝col_type＋find_rule
 * 或 ￥home_rule￥ 包装（HkRuleManager.parseRuleText 口径）；书源＝
 * bookSourceUrl（TxtFileJudge 口径）；猫源包＝根部 index.js＋index.config.js
 * （CatSource/NodeBundle 发布约定）；海阔归档＝hkpkg/hkzip/hiker 条目、
 * 备份结构（rules.zip／rule_template.json，BackupUtil 口径）或内嵌规则 json。
 * 多重命中按 接口＞小程序＞书源、猫源＞小程序＞脚本 的固定优先序裁定；
 * 都不中回 UNKNOWN，交给调用方弹窗让用户选，不许猜。
 */
public final class ShareJudge {

    public enum JsonKind {VOD_CONFIG, HK_RULE, BOOK_SOURCE, UNKNOWN}

    public enum ZipKind {CAT, HK, SCRIPTS, BOOK, UNKNOWN}

    private ShareJudge() {
    }

    /**
     * json 判型：只看头部样本（特征字段都是纯 ASCII，ISO-8859-1 字节级映射
     * 后扫，不受编码影响，与 TxtFileJudge 同法）。样本建议 ≥64KB：sites 与
     * col_type 都在文档前部，书源数组首项的 bookSourceUrl 也在首项内。
     */
    public static JsonKind judgeJson(byte[] sample) {
        if (sample == null || sample.length == 0) return JsonKind.UNKNOWN;
        String head = new String(sample, StandardCharsets.ISO_8859_1);
        String trimmed = head.trim();
        if (!trimmed.startsWith("{") && !trimmed.startsWith("[")) return JsonKind.UNKNOWN;
        if (head.contains("￥home_rule") || head.contains("\"home_rule\"")) return JsonKind.HK_RULE;
        if (head.contains("\"sites\"")) return JsonKind.VOD_CONFIG;
        if (head.contains("col_type") && head.contains("find_rule")) return JsonKind.HK_RULE;
        if (head.contains("bookSourceUrl")) return JsonKind.BOOK_SOURCE;
        return JsonKind.UNKNOWN;
    }

    /**
     * zip 判型：只看条目名清单＋可选的内嵌 json 头样本（调用方把根部 .json
     * 条目的头部喂进来判海阔规则；没有传空表）。
     */
    public static ZipKind judgeZip(List<String> entryNames, List<byte[]> jsonHeads) {
        if (entryNames == null || entryNames.isEmpty()) return ZipKind.UNKNOWN;
        boolean hasIndexJs = false;
        boolean hasIndexConfig = false;
        boolean hasHkMarker = false;
        boolean hasScripts = false;
        int files = 0;
        int images = 0;
        for (String raw : entryNames) {
            if (raw == null) continue;
            String name = raw.replace('\\', '/');
            String lower = name.toLowerCase(Locale.ROOT);
            String base = lower.substring(lower.lastIndexOf('/') + 1);
            if (base.isEmpty()) continue;
            files++;
            // 猫源标记只认根部（发布约定 index.js 与 index.config.js 同在包根）
            if (!name.contains("/")) {
                if ("index.js".equals(base)) hasIndexJs = true;
                if ("index.config.js".equals(base)) hasIndexConfig = true;
            }
            if (base.endsWith(".hkpkg") || base.endsWith(".hkzip") || base.endsWith(".hiker")
                    || "rules.zip".equals(base) || "rule_template.json".equals(base)) {
                hasHkMarker = true;
            }
            if (base.endsWith(".py") || base.endsWith(".js") || base.endsWith(".html")) {
                hasScripts = true;
            }
            if (base.endsWith(".jpg") || base.endsWith(".jpeg") || base.endsWith(".png")
                    || base.endsWith(".webp") || base.endsWith(".gif") || base.endsWith(".bmp")) {
                images++;
            }
        }
        if (hasIndexJs && hasIndexConfig) return ZipKind.CAT;
        if (hasHkMarker) return ZipKind.HK;
        if (jsonHeads != null) {
            for (byte[] head : jsonHeads) {
                if (judgeJson(head) == JsonKind.HK_RULE) return ZipKind.HK;
            }
        }
        if (hasScripts) return ZipKind.SCRIPTS;
        // 漫画包（cbz 本质）：条目以图片为主 → 本地书链
        if (files > 0 && images * 2 > files) return ZipKind.BOOK;
        return ZipKind.UNKNOWN;
    }

    /** 海阔口令标记（txt/文本分发预检用）：明文口令包装或裸规则特征 */
    public static boolean looksLikeHkRuleText(byte[] sample) {
        if (sample == null || sample.length == 0) return false;
        String head = new String(sample, StandardCharsets.ISO_8859_1);
        return head.contains("￥home_rule") || head.contains("home_rule_v2")
                || (head.contains("col_type") && head.contains("find_rule"));
    }
}
