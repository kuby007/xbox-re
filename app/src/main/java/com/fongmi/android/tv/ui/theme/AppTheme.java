package com.fongmi.android.tv.ui.theme;

import java.util.ArrayList;
import java.util.List;

/**
 * 全局主题（整机皮肤）总表。
 *
 * <p>与 {@code UiSkin}（详情页 / 站点切换的版式风格）是两层东西：
 * UiSkin 决定「某一页怎么排」，AppTheme 决定「整个 app 长什么颜色、什么质感」——
 * 页面底色、卡片、按钮、输入框、筛选 chip、弹窗、宫格、分隔线、文字层级全在这一套里，
 * 换一次全 app 统一换，不会出现「首页浅色、设置页还是黑的」这种割裂。
 *
 * <p>四套新主题共用一套「立体半透」绘制语言：
 * 半透明面 + 一条半透明外描边 + 顶部高光 + 底部内阴影 + 柔和外投影，
 * 明色两套（琉璃·晨雾 / 霜白·浮雕），暗色两套（玻璃·深潜 / 霓虹·极夜）。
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

        // 1：明色 · 琉璃晨雾
        list.add(new Builder(1, "琉璃 · 晨雾", "明色雾面玻璃，晨光蓝调，五层立体半透，通透不刺眼")
                .light(true)
                .page(0xFFF3F7FD, 0xFFE3EBF7, 0x3887B6FF)
                .glowSecondary(0x22A8C8FF)
                .surface(0xF2FFFFFF, 0xEBFFFFFF, 0xFFFFFFFF)
                .stroke(0x5987A8D0, 0xCCFFFFFF, 0x14708FB8)
                .shadow(0x2E7C9CC4, 0x660A1424)
                .text(0xFF18222E, 0xFF333F4B, 0xFF57636F, 0xFF6B7784, 0xFF3568CF, 0xFF6F4FD8, 0xFFFFFFFF, 0x1F5C7BA0)
                .input(0xB3FFFFFF, 0x6B8FB4DC, 0xFF6E7A88)
                .btn(0xFF3568CF, 0xFF2A52A8, 0xFFFFFFFF, 0xB3FFFFFF, 0x6693B6DE, 0xFF233040)
                .chip(0x8CFFFFFF, 0x559FBCE0, 0xFF37444F, 0xFF2F63C8, 0xFFFFFFFF)
                .dialog(0xF7FFFFFF, 0x4D9FBADE)
                .metric(18, 14, 12, 12, 6, 3, 1f)
                .motion(ENTER_RISE, 0.98f, 1.02f)
                .build());

        // 2：明色 · 霜白浮雕
        list.add(new Builder(2, "霜白 · 浮雕", "冷白浮雕质感，墨绿点缀，上下双向阴影把控件「托」起来")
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

        // 3：暗色 · 玻璃深潜
        list.add(new Builder(3, "玻璃 · 深潜", "深潜冷蓝玻璃，冰蓝描边，多层叠影，比原版玻璃更沉更稳")
                .light(false)
                .page(0xFF0A0F16, 0xFF15202E, 0x2E5A9BFF)
                .glowSecondary(0x1A6EC8FF)
                .surface(0x1AFFFFFF, 0x12FFFFFF, 0x24FFFFFF)
                .stroke(0x4D8FBCF0, 0x38FFFFFF, 0x33000810)
                .shadow(0x66000000, 0x99020810)
                .text(0xFFF2F7FF, 0xFFCBD8E8, 0xFF93A4BA, 0xFF6D7F95, 0xFF7FB2FF, 0xFF9D8BFF, 0xFF0A1726, 0x1A5A87B8)
                .input(0x14FFFFFF, 0x408FBCF0, 0xFF6D7F95)
                .btn(0xFF86BAFF, 0xFF5A90E8, 0xFF06121F, 0x1AFFFFFF, 0x408FBCF0, 0xFFD6E2F2)
                .chip(0x14FFFFFF, 0x408FBCF0, 0xFFD6E2F2, 0xFF7FB2FF, 0xFF0A1726)
                .dialog(0xF20C141D, 0x408FBCF0)
                .metric(16, 13, 11, 12, 8, 3, 1f)
                .motion(ENTER_RISE, 0.98f, 1.02f)
                .build());

        // 4：暗色 · 霓虹极夜
        list.add(new Builder(4, "霓虹 · 极夜", "近黑极夜底，青霓虹描边带紫调辉光，错峰上浮，前卫但不闹")
                .light(false)
                .page(0xFF06080E, 0xFF0D1520, 0x3D6EE7D0)
                .glowSecondary(0x22C08BFF)
                .surface(0x10FFFFFF, 0x14FFFFFF, 0x1FFFFFFF)
                .stroke(0x556EE7D0, 0x33A8FFF0, 0x40000408)
                .shadow(0x80000000, 0xCC03060A)
                .text(0xFFEAFBFF, 0xFFC2E2EA, 0xFF88A4B0, 0xFF63808C, 0xFF6EE7D0, 0xFFC08BFF, 0xFF04211C, 0x266EE7D0)
                .input(0x12FFFFFF, 0x556EE7D0, 0xFF63808C)
                .btn(0xFF6EE7D0, 0xFF43C9B6, 0xFF04211C, 0x14FFFFFF, 0x556EE7D0, 0xFFC8F3EA)
                .chip(0x12FFFFFF, 0x556EE7D0, 0xFFC8F3EA, 0xFF6EE7D0, 0xFF04211C)
                .dialog(0xF80A1017, 0x556EE7D0)
                .metric(18, 14, 12, 12, 8, 4, 1f)
                .motion(ENTER_STAGGER, 0.975f, 1.03f)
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
