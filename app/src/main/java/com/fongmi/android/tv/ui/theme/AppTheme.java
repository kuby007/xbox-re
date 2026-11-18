package com.fongmi.android.tv.ui.theme;

import java.util.ArrayList;
import java.util.List;

/**
 * 全局主题（整机皮肤）总表。
 *
 * <p>全局主题：0 默认·原版、1 霜白·浮雕、2 玻璃·紧凑、3 Muse。
 * 用户确认：玻璃紧凑以原详情页/站点切换皮肤 UiSkin id=3 为蓝本细调，
 * 不再保留「琉璃·晨雾」「玻璃·深潜」「霓虹·极夜」三套；
 * Muse 为 2026-11-18 按用户要求新增的第四套（Muse App 暖纸观感），id 只增不改。
 *
 * <p>主题链在编译期由 Theme_Global_Frost / Theme_Global_GlassCompact 静态提供
 * （parent="Theme.App" 完整链）；本类只负责运行时按角色取色，供 ThemeStyler 兜底。
 * {@link #DEFAULT} 是原版，0 表示不改任何东西，老用户不动设置就是原样。
 */
public final class AppTheme {

    public static final int DEFAULT = 0;

    /** 入场动效：无。 */
    public static final int ENTER_NONE = 0;
    /** 入场动效：淡入 + 轻微上浮。 */
    public static final int ENTER_RISE = 1;
    /** 入场动效：淡入 + 从 0.96 缩放回来（浮雕质感）。 */
    public static final int ENTER_SCALE = 2;
    /** 入场动效：逐个错峰上浮（霓虹那套）。 */
    public static final int ENTER_STAGGER = 3;

    public final int id;
    public final String label;
    public final String hint;
    /** 明色主题：状态栏图标要转成深色。 */
    public final boolean light;

    // ---- 页面 ----
    public final int bgTop, bgBottom, glow, glowSecondary;

    // ---- 面（卡片 / 弹窗 / 宫格 / 面板）----
    public final int surface, surfaceAlt, surfaceStrong;
    public final int strokeOuter, strokeInner, strokeShade;
    public final int shadow, scrim;

    // ---- 文字 ----
    public final int title, body, sub, hintText, accent, accentSecondary, onAccent, divider;

    // ---- 输入框 ----
    public final int inputBg, inputStroke, inputHint;

    // ---- 按钮 ----
    public final int btnPrimary1, btnPrimary2, btnPrimaryText;
    public final int btnSecondBg, btnSecondStroke, btnSecondText;

    // ---- 筛选 chip / 标签 ----
    public final int chipBg, chipStroke, chipText, chipActiveBg, chipActiveText;

    // ---- 弹窗 ----
    public final int dialogBg, dialogStroke;

    // ---- 尺寸（dp）----
    public final int cornerCard, cornerBtn, cornerChip, cornerInput;
    public final int elevCard, elevBtn;
    public final float strokeDp;

    // ---- 动效 ----
    public final int enter;
    public final float pressScale, focusScale;

    private AppTheme(Builder b) {
        this.id = b.id;
        this.label = b.label;
        this.hint = b.hint;
        this.light = b.light;
        this.bgTop = b.bgTop;
        this.bgBottom = b.bgBottom;
        this.glow = b.glow;
        this.glowSecondary = b.glowSecondary;
        this.surface = b.surface;
        this.surfaceAlt = b.surfaceAlt;
        this.surfaceStrong = b.surfaceStrong;
        this.strokeOuter = b.strokeOuter;
        this.strokeInner = b.strokeInner;
        this.strokeShade = b.strokeShade;
        this.shadow = b.shadow;
        this.scrim = b.scrim;
        this.title = b.title;
        this.body = b.body;
        this.sub = b.sub;
        this.hintText = b.hintText;
        this.accent = b.accent;
        this.accentSecondary = b.accentSecondary;
        this.onAccent = b.onAccent;
        this.divider = b.divider;
        this.inputBg = b.inputBg;
        this.inputStroke = b.inputStroke;
        this.inputHint = b.inputHint;
        this.btnPrimary1 = b.btnPrimary1;
        this.btnPrimary2 = b.btnPrimary2;
        this.btnPrimaryText = b.btnPrimaryText;
        this.btnSecondBg = b.btnSecondBg;
        this.btnSecondStroke = b.btnSecondStroke;
        this.btnSecondText = b.btnSecondText;
        this.chipBg = b.chipBg;
        this.chipStroke = b.chipStroke;
        this.chipText = b.chipText;
        this.chipActiveBg = b.chipActiveBg;
        this.chipActiveText = b.chipActiveText;
        this.dialogBg = b.dialogBg;
        this.dialogStroke = b.dialogStroke;
        this.cornerCard = b.cornerCard;
        this.cornerBtn = b.cornerBtn;
        this.cornerChip = b.cornerChip;
        this.cornerInput = b.cornerInput;
        this.elevCard = b.elevCard;
        this.elevBtn = b.elevBtn;
        this.strokeDp = b.strokeDp;
        this.enter = b.enter;
        this.pressScale = b.pressScale;
        this.focusScale = b.focusScale;
    }

    public boolean isDefault() {
        return id == DEFAULT;
    }

    public static final List<AppTheme> ALL = build();

    public static int count() {
        return ALL.size();
    }

    public static AppTheme of(int id) {
        for (AppTheme theme : ALL) if (theme.id == id) return theme;
        return ALL.get(0);
    }

    public static String[] labels() {
        String[] out = new String[ALL.size()];
        for (int i = 0; i < ALL.size(); i++) out[i] = ALL.get(i).label;
        return out;
    }

    public static String[] hints() {
        String[] out = new String[ALL.size()];
        for (int i = 0; i < ALL.size(); i++) out[i] = ALL.get(i).hint;
        return out;
    }

    private static List<AppTheme> build() {
        List<AppTheme> list = new ArrayList<>();

        // 0：原版。所有字段都不参与绘制，留着只是为了 of() 能拿到一个安全对象。
        list.add(new Builder(DEFAULT, "默认 · 原版", "不动原版配色，功能与观感跟以前完全一致")
                .light(false)
                .page(0xFF101418, 0xFF171C22, 0x00000000)
                .surface(0x1AFFFFFF, 0x0FFFFFFF, 0x26FFFFFF)
                .stroke(0x33FFFFFF, 0x1AFFFFFF, 0x00000000)
                .shadow(0x00000000, 0x99000000)
                .text(0xFFFFFFFF, 0xFFE0E0E0, 0xFF9AA3AD, 0xFF808080, 0xFF8FB8FF, 0xFFC08BFF, 0xFF0A1A33, 0x1FFFFFFF)
                .input(0x1AFFFFFF, 0x33FFFFFF, 0xFF808080)
                .btn(0xFF3A6FD4, 0xFF2B55A8, 0xFFFFFFFF, 0x1AFFFFFF, 0x33FFFFFF, 0xFFE0E0E0)
                .chip(0x1AFFFFFF, 0x33FFFFFF, 0xFFE0E0E0, 0xFF8FB8FF, 0xFF0A1A33)
                .dialog(0xFF161B21, 0x33FFFFFF)
                .metric(16, 12, 12, 12, 6, 3, 1f)
                .motion(ENTER_NONE, 1f, 1f)
                .build());

        // 1：明色 · 霜白浮雕
        list.add(new Builder(1, "霜白 · 浮雕", "冷白浮雕质感，墨绿点缀，上下双向阴影把控件「托」起来")
                .light(true)
                .page(0xFFF0F3F7, 0xFFE0E6EE, 0x55FFFFFF)
                .glowSecondary(0x33D8E4F0)
                .surface(0xF7FAFDFF, 0xF0F4F8FD, 0xFFFDFEFF)
                .stroke(0x40A6B6C6, 0xE6FFFFFF, 0x18758496)
                .shadow(0x338598AC, 0x5C0C141C)
                .text(0xFF1A242B, 0xFF333F48, 0xFF525F69, 0xFF66737D, 0xFF2A7361, 0xFF3F7F6E, 0xFFFFFFFF, 0x1A6E7F8C)
                .input(0xF2F7FBFF, 0x6BB4C4D2, 0xFF6B7885)
                .btn(0xFF2C7A67, 0xFF1F5A4C, 0xFFFFFFFF, 0xF0F5FAFF, 0x8A9CACBE, 0xFF2A3740)
                .chip(0xF2F6FAFF, 0x5CB4C4D2, 0xFF37434C, 0xFF2A7361, 0xFFFFFFFF)
                .dialog(0xFAFBFDFF, 0x4D9FB2C2)
                .metric(22, 16, 14, 14, 7, 4, 1f)
                .motion(ENTER_SCALE, 0.975f, 1.025f)
                .build());

        // 2：暗色 · 玻璃·紧凑（原 UiSkin id=3 蓝本，细调：填色胶囊、去硬编码色、紧凑度量）
        list.add(new Builder(2, "玻璃 · 紧凑", "冷蓝雾面，五列小格，一屏看全集")
                .light(false)
                .page(0xFF101418, 0xFF171C22, 0x1A8FB8FF)
                .glowSecondary(0x0F8FB8FF)
                .surface(0x1AFFFFFF, 0x12FFFFFF, 0x24FFFFFF)
                .stroke(0x2E8FB8FF, 0x1AFFFFFF, 0x33000810)
                .shadow(0x66000000, 0x99020810)
                .text(0xFFF2F6FF, 0xFFDCE6F5, 0xFF9FAAB8, 0xFF8FA0B2, 0xFF8FB8FF, 0xFF8FB8FF, 0xFF0A1A33, 0x1A8FB8FF)
                .input(0x14FFFFFF, 0x2E8FB8FF, 0xFF8FA0B2)
                .btn(0xFF8FB8FF, 0xFF6E9BE0, 0xFF0A1A33, 0x1AFFFFFF, 0x2E8FB8FF, 0xFFDCE6F5)
                .chip(0x1AFFFFFF, 0x2E8FB8FF, 0xFFDCE6F5, 0xFF8FB8FF, 0xFF0A1A33)
                .dialog(0xF2161B21, 0x2E8FB8FF)
                .metric(18, 14, 12, 12, 6, 3, 1f)
                .motion(ENTER_SCALE, 0.98f, 1.02f)
                .build());

        // 3：明色 · Muse（暖纸：纸面底 #F7F3EC、暖墨字、陶土橙 #B4552D 点缀；
        // 大圆角 + 淡入上浮的慢动效，弹窗全不透明——吸取 S7 重影教训）
        list.add(new Builder(3, "Muse", "暖纸底色、暖墨字、陶土橙点缀，Muse App 同款观感")
                .light(true)
                .page(0xFFFBF8F3, 0xFFF3EEE6, 0x55FFFFFF)
                .glowSecondary(0x33E8DCC8)
                .surface(0xFFFEFEFE, 0xFFF7F2EA, 0xFFFFFFFF)
                .stroke(0x4DD8CDBE, 0xE6FFFFFF, 0x14705A45)
                .shadow(0x33A08B74, 0x5C241A12)
                .text(0xFF211A15, 0xFF38302A, 0xFF6E6259, 0xFF7D6E60, 0xFFB4552D, 0xFFC4662F, 0xFFFFFFFF, 0x1AD8CDBE)
                .input(0xFFFDFBF8, 0x6BC9BBA9, 0xFF7D6E60)
                .btn(0xFFB4552D, 0xFFA34A24, 0xFFFFFFFF, 0xFFF5F0E8, 0x8AC9BBA9, 0xFF38302A)
                .chip(0xFFF5F0E8, 0x5CC9BBA9, 0xFF4A4038, 0xFFB4552D, 0xFFFFFFFF)
                .dialog(0xFFFEFEFE, 0x4DC9BBA9)
                .metric(24, 18, 16, 16, 6, 3, 1f)
                .motion(ENTER_RISE, 0.98f, 1.02f)
                .build());

        return list;
    }

    private static final class Builder {

        private final int id;
        private final String label;
        private final String hint;

        private boolean light;
        private int bgTop, bgBottom, glow, glowSecondary;
        private int surface, surfaceAlt, surfaceStrong;
        private int strokeOuter, strokeInner, strokeShade;
        private int shadow, scrim;
        private int title, body, sub, hintText, accent, accentSecondary, onAccent, divider;
        private int inputBg, inputStroke, inputHint;
        private int btnPrimary1, btnPrimary2, btnPrimaryText;
        private int btnSecondBg, btnSecondStroke, btnSecondText;
        private int chipBg, chipStroke, chipText, chipActiveBg, chipActiveText;
        private int dialogBg, dialogStroke;
        private int cornerCard = 16, cornerBtn = 12, cornerChip = 12, cornerInput = 12;
        private int elevCard = 6, elevBtn = 3;
        private float strokeDp = 1f;
        private int enter = ENTER_RISE;
        private float pressScale = 0.98f, focusScale = 1.02f;

        Builder(int id, String label, String hint) {
            this.id = id;
            this.label = label;
            this.hint = hint;
        }

        Builder light(boolean value) {
            this.light = value;
            return this;
        }

        Builder page(int top, int bottom, int glow) {
            this.bgTop = top;
            this.bgBottom = bottom;
            this.glow = glow;
            return this;
        }

        Builder glowSecondary(int color) {
            this.glowSecondary = color;
            return this;
        }

        Builder surface(int base, int alt, int strong) {
            this.surface = base;
            this.surfaceAlt = alt;
            this.surfaceStrong = strong;
            return this;
        }

        Builder stroke(int outer, int inner, int shade) {
            this.strokeOuter = outer;
            this.strokeInner = inner;
            this.strokeShade = shade;
            return this;
        }

        Builder shadow(int shadow, int scrim) {
            this.shadow = shadow;
            this.scrim = scrim;
            return this;
        }

        Builder text(int title, int body, int sub, int hintText, int accent, int accentSecondary, int onAccent, int divider) {
            this.title = title;
            this.body = body;
            this.sub = sub;
            this.hintText = hintText;
            this.accent = accent;
            this.accentSecondary = accentSecondary;
            this.onAccent = onAccent;
            this.divider = divider;
            return this;
        }

        Builder input(int bg, int stroke, int hint) {
            this.inputBg = bg;
            this.inputStroke = stroke;
            this.inputHint = hint;
            return this;
        }

        Builder btn(int p1, int p2, int pText, int sBg, int sStroke, int sText) {
            this.btnPrimary1 = p1;
            this.btnPrimary2 = p2;
            this.btnPrimaryText = pText;
            this.btnSecondBg = sBg;
            this.btnSecondStroke = sStroke;
            this.btnSecondText = sText;
            return this;
        }

        Builder chip(int bg, int stroke, int text, int activeBg, int activeText) {
            this.chipBg = bg;
            this.chipStroke = stroke;
            this.chipText = text;
            this.chipActiveBg = activeBg;
            this.chipActiveText = activeText;
            return this;
        }

        Builder dialog(int bg, int stroke) {
            this.dialogBg = bg;
            this.dialogStroke = stroke;
            return this;
        }

        Builder metric(int card, int btn, int chip, int input, int elevCard, int elevBtn, float strokeDp) {
            this.cornerCard = card;
            this.cornerBtn = btn;
            this.cornerChip = chip;
            this.cornerInput = input;
            this.elevCard = elevCard;
            this.elevBtn = elevBtn;
            this.strokeDp = strokeDp;
            return this;
        }

        Builder motion(int enter, float pressScale, float focusScale) {
            this.enter = enter;
            this.pressScale = pressScale;
            this.focusScale = focusScale;
            return this;
        }

        AppTheme build() {
            return new AppTheme(this);
        }
    }
}
