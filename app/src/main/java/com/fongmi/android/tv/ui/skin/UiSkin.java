package com.fongmi.android.tv.ui.skin;

import java.util.ArrayList;
import java.util.List;

/**
 * 界面风格（皮肤）总表：一套风格同时定义「详情页」与「站点切换」两部分的表现，
 * 配色、圆角、密度、动效同源，切一次两边一起变，不会出现详情页奶油色、站点弹窗还是
 * 深灰这种割裂感。
 *
 * <p>10 套风格分两支：
 * 1~5 在原有详情页与站点列表上做排版、字号、动效、焦点与底色优化；
 * 6~10 参考用户给的示意图重新做版式（海报位、卡片墙、区间选择）。
 */
public final class UiSkin {

    public static final int POSTER_NONE = 0;
    public static final int POSTER_LEFT = 1;
    public static final int POSTER_HERO = 2;
    public static final int POSTER_LEFT_LARGE = 3;

    public static final int ANIM_NONE = 0;
    public static final int ANIM_FADE = 1;
    public static final int ANIM_RISE = 2;
    public static final int ANIM_SCALE = 3;
    public static final int ANIM_STAGGER = 4;

    /** 站点切换：居中悬浮卡片（缩放淡入）。 */
    public static final int SITE_CENTER = 0;
    /** 站点切换：底部抽屉，标准上滑。 */
    public static final int SITE_SHEET = 1;
    /** 站点切换：底部抽屉，上滑带一点回弹，列表逐项淡入。 */
    public static final int SITE_SHEET_POP = 2;
    /** 站点切换：全高底部面板，上滑后搜索栏吸顶。 */
    public static final int SITE_SHEET_FULL = 3;
    /** 站点切换：右侧抽屉，横向滑入。 */
    public static final int SITE_SIDE = 4;
    /** 站点切换：底部半屏（约五成八高），列表垂直居中，留白更多。 */
    public static final int SITE_SHEET_HALF = 5;
    /** 站点切换：全屏单列列表，行高紧凑，适合站点很多时快速扫。 */
    public static final int SITE_LIST_FULL = 6;
    /** 站点切换：居中大卡片 + 三列方形磁贴，横屏也有份量。 */
    public static final int SITE_GRID_TILE = 7;
    /** 站点切换：左侧抽屉，横向滑入。 */
    public static final int SITE_SIDE_LEFT = 8;
    /** 站点切换：悬浮底部卡片，左右留边、四角圆润。 */
    public static final int SITE_BOTTOM_CARD = 9;

    /** 十种风格各自一种版式，互不重复（前五种取自原分支，后五种按示意图重做）。 */
    private static final int[] SITE_MODES = {
            SITE_SHEET, SITE_CENTER, SITE_SHEET_POP, SITE_SHEET_FULL, SITE_SIDE,
            SITE_SHEET_HALF, SITE_LIST_FULL, SITE_GRID_TILE, SITE_SIDE_LEFT, SITE_BOTTOM_CARD};

    public final int id;
    public final String label;
    public final String hint;

    /** 浅色底风格：正文与次要文字要改成深色，链接色、状态栏也跟着换。 */
    public final boolean light;

    // ---- 详情页 ----
    public final int pageTop, pageBottom;
    public final int titleColor, subColor, descColor;
    public final int accent;
    public final int chipBg, chipStroke, chipText, chipActiveBg, chipActiveText;
    public final int tileBg, tileStroke, tileText, tileActiveBg, tileActiveText;
    public final int titleSize, subSize, descSize, chipSize, tileSize;
    public final int tileHeight, tileCorner, chipHeight, chipCorner, padH, gap;
    public final int span, posterMode, posterW, posterH, anim;

    // ---- 站点切换 ----
    public final int sitePanel, sitePanelStroke;
    public final int siteItemBg, siteItemStroke, siteItemText;
    public final int siteActiveBg, siteActiveText, siteRipple;
    public final int siteCorner, siteHeight, siteSize, siteColumn;
    public final boolean siteUseRipple;
    /** 站点切换弹层版式，见 SITE_* 常量。 */
    public final int siteMode;

    private UiSkin(Builder b) {
        this.id = b.id;
        this.label = b.label;
        this.hint = b.hint;
        this.light = b.light;
        this.pageTop = b.pageTop;
        this.pageBottom = b.pageBottom;
        this.titleColor = b.titleColor;
        this.subColor = b.subColor;
        this.descColor = b.descColor;
        this.accent = b.accent;
        this.chipBg = b.chipBg;
        this.chipStroke = b.chipStroke;
        this.chipText = b.chipText;
        this.chipActiveBg = b.chipActiveBg;
        this.chipActiveText = b.chipActiveText;
        this.tileBg = b.tileBg;
        this.tileStroke = b.tileStroke;
        this.tileText = b.tileText;
        this.tileActiveBg = b.tileActiveBg;
        this.tileActiveText = b.tileActiveText;
        this.titleSize = b.titleSize;
        this.subSize = b.subSize;
        this.descSize = b.descSize;
        this.chipSize = b.chipSize;
        this.tileSize = b.tileSize;
        this.tileHeight = b.tileHeight;
        this.tileCorner = b.tileCorner;
        this.chipHeight = b.chipHeight;
        this.chipCorner = b.chipCorner;
        this.padH = b.padH;
        this.gap = b.gap;
        this.span = b.span;
        this.posterMode = b.posterMode;
        this.posterW = b.posterW;
        this.posterH = b.posterH;
        this.anim = b.anim;
        this.sitePanel = b.sitePanel;
        this.sitePanelStroke = b.sitePanelStroke;
        this.siteItemBg = b.siteItemBg;
        this.siteItemStroke = b.siteItemStroke;
        this.siteItemText = b.siteItemText;
        this.siteActiveBg = b.siteActiveBg;
        this.siteActiveText = b.siteActiveText;
        this.siteRipple = b.siteRipple;
        this.siteCorner = b.siteCorner;
        this.siteHeight = b.siteHeight;
        this.siteSize = b.siteSize;
        this.siteColumn = b.siteColumn;
        this.siteUseRipple = b.siteUseRipple;
        this.siteMode = siteModeOf(b.id);
    }

    private static int siteModeOf(int id) {
        int index = id - 1;
        if (index < 0 || index >= SITE_MODES.length) return SITE_SHEET;
        return SITE_MODES[index];
    }

    public boolean isSheet() {
        return siteMode == SITE_SHEET || siteMode == SITE_SHEET_POP || siteMode == SITE_SHEET_FULL
                || siteMode == SITE_SHEET_HALF || siteMode == SITE_LIST_FULL || siteMode == SITE_BOTTOM_CARD;
    }

    /** 需要顶部握把的版式（从底部上来的那些）。 */
    public boolean hasHandle() {
        return isSheet() && siteMode != SITE_BOTTOM_CARD;
    }

    public static final List<UiSkin> ALL = build();

    public static int count() {
        return ALL.size();
    }

    public static UiSkin of(int id) {
        for (UiSkin skin : ALL) if (skin.id == id) return skin;
        return ALL.get(0);
    }

    public static String[] labels() {
        String[] out = new String[ALL.size()];
        for (int i = 0; i < ALL.size(); i++) out[i] = ALL.get(i).label;
        return out;
    }

    public boolean hasPoster() {
        return posterMode != POSTER_NONE;
    }

    private static List<UiSkin> build() {
        List<UiSkin> list = new ArrayList<>();

        list.add(new Builder(0, "素雅 · 静默", "青灰低饱和，选集密排，干净不抢戏")
                .light(false)
                .page(0xFF0E1013, 0xFF14171C)
                .detailText(0xFFFFFFFF, 0xFF9AA3AD, 0xFFC3CAD2, 0xFF7FB8B0)
                .chip(0x12FFFFFF, 0x1FFFFFFF, 0xFFE4E8EC, 0xFF7FB8B0, 0xFF07231F)
                .tile(0x12FFFFFF, 0x1AFFFFFF, 0xFFDCE2E8, 0xFF7FB8B0, 0xFF07231F)
                .font(15, 13, 13, 12, 13)
                .metrics(32, 8, 30, 15, 16, 8)
                .layout(4, POSTER_NONE, 0, 0, ANIM_FADE)
                .site(0xFF16191D, 0x1FFFFFFF, 0x14FFFFFF, 0x26FFFFFF, 0xFFDDE2E8, 0xFF7FB8B0, 0xFF07231F, 0x33FFFFFF, 20, 40, 12, 2)
                .build());

        list.add(new Builder(1, "暗金 · 影院", "琥珀暗金，标题加粗，观影氛围更足")
                .light(false)
                .page(0xFF120F0A, 0xFF1C1710)
                .detailText(0xFFFFF4E2, 0xFFB9A98F, 0xFFE2D6C4, 0xFFD8A45C)
                .chip(0x14FFFFFF, 0x33D8A45C, 0xFFF0E4D2, 0xFFD8A45C, 0xFF2B1C07)
                .tile(0x14FFFFFF, 0x33D8A45C, 0xFFF0E4D2, 0xFFD8A45C, 0xFF2B1C07)
                .font(17, 14, 14, 12, 13)
                .metrics(34, 10, 30, 15, 16, 8)
                .layout(4, POSTER_NONE, 0, 0, ANIM_RISE)
                .site(0xFF1A1510, 0x33D8A45C, 0x14FFFFFF, 0x26D8A45C, 0xFFF0E4D2, 0xFFD8A45C, 0xFF2B1C07, 0x44D8A45C, 10, 46, 13, 1)
                .build());

        list.add(new Builder(2, "雾白 · 留白", "浅色大留白，三列大格，字清眼松")
                .light(true)
                .page(0xFFF6F7F9, 0xFFFFFFFF)
                .detailText(0xFF16191C, 0xFF6C757E, 0xFF3C444C, 0xFF2F6B5E)
                .chip(0xFFFFFFFF, 0x1A000000, 0xFF3C444C, 0xFF2F6B5E, 0xFFFFFFFF)
                .tile(0xFFFFFFFF, 0x14000000, 0xFF3C444C, 0xFF2F6B5E, 0xFFFFFFFF)
                .font(18, 14, 14, 13, 14)
                .metrics(40, 12, 32, 16, 20, 10)
                .layout(3, POSTER_NONE, 0, 0, ANIM_FADE)
                .site(0xFFFFFFFF, 0x14000000, 0xFFFFFFFF, 0x1A000000, 0xFF3C444C, 0xFF2F6B5E, 0xFFFFFFFF, 0x1A2F6B5E, 12, 38, 12, 3)
                .build());

        list.add(new Builder(3, "玻璃 · 紧凑", "冷蓝雾面，五列小格，一屏看全集")
                .light(false)
                .page(0xFF101418, 0xFF171C22)
                .detailText(0xFFF2F6FF, 0xFF9FAAB8, 0xFFCCD6E4, 0xFF8FB8FF)
                .chip(0x1AFFFFFF, 0x2E8FB8FF, 0xFFDCE6F5, 0xFF8FB8FF, 0xFF0A1A33)
                .tile(0x1AFFFFFF, 0x2E8FB8FF, 0xFFDCE6F5, 0xFF8FB8FF, 0xFF0A1A33)
                .font(15, 13, 13, 11, 11)
                .metrics(28, 6, 28, 14, 16, 6)
                .layout(5, POSTER_NONE, 0, 0, ANIM_SCALE)
                .site(0xFF161B21, 0x33FFFFFF, 0x1AFFFFFF, 0x338FB8FF, 0xFFDCE6F5, 0xFF8FB8FF, 0xFF0A1A33, 0x33FFFFFF, 18, 34, 11, 2)
                .build());

        list.add(new Builder(4, "霓虹 · 夜航", "深夜底色配青霓虹，逐个上浮入场")
                .light(false)
                .page(0xFF0A0D14, 0xFF101A28)
                .detailText(0xFFEAFBFF, 0xFF8FA6B8, 0xFFC8E4EC, 0xFF6EE7D0)
                .chip(0x0FFFFFFF, 0x556EE7D0, 0xFFC8F3EA, 0xFF6EE7D0, 0xFF04211C)
                .tile(0x0FFFFFFF, 0x556EE7D0, 0xFFC8F3EA, 0xFF6EE7D0, 0xFF04211C)
                .font(16, 13, 13, 12, 13)
                .metrics(34, 14, 30, 15, 16, 8)
                .layout(4, POSTER_NONE, 0, 0, ANIM_STAGGER)
                .site(0xFF0C1219, 0x556EE7D0, 0x14FFFFFF, 0x406EE7D0, 0xFFC8F3EA, 0xFF6EE7D0, 0xFF04211C, 0x556EE7D0, 14, 44, 12, 2)
                .build());

        list.add(new Builder(5, "翡翠 · 米白", "米白底配翡翠绿，胶囊筛选行 + 四列圆角宫格（示意图一）")
                .light(true)
                .page(0xFFF5F2E9, 0xFFFBF8F1)
                .detailText(0xFF24211C, 0xFF7C7469, 0xFF46413A, 0xFF2F6B5E)
                .chip(0xFFFFFFFF, 0x1A2F6B5E, 0xFF46413A, 0xFF2F6B5E, 0xFFFFFFFF)
                .tile(0xFFFFFFFF, 0x142F6B5E, 0xFF46413A, 0xFF2F6B5E, 0xFFFFFFFF)
                .font(17, 13, 13, 12, 13)
                .metrics(38, 10, 30, 15, 16, 8)
                .layout(4, POSTER_LEFT, 96, 132, ANIM_RISE)
                .site(0xFFF4EFE3, 0x1A8A5A18, 0xFFFFFFFF, 0x148A5A18, 0xFF4A443E, 0xFF8A5A18, 0xFFFFFFFF, 0x268A5A18, 14, 46, 13, 2)
                .build());

        list.add(new Builder(6, "奶油 · 晨光", "暖奶油底琥珀点缀，三列大格，留白从容")
                .light(true)
                .page(0xFFF7F1E6, 0xFFFFFCF6)
                .detailText(0xFF2B2620, 0xFF857B6C, 0xFF4F483E, 0xFFB4703C)
                .chip(0xFFFFF9F1, 0x1FB4703C, 0xFF4F483E, 0xFFB4703C, 0xFFFFFFFF)
                .tile(0xFFFFF9F1, 0x16B4703C, 0xFF4F483E, 0xFFB4703C, 0xFFFFFFFF)
                .font(18, 14, 14, 13, 14)
                .metrics(40, 12, 32, 16, 20, 10)
                .layout(3, POSTER_NONE, 0, 0, ANIM_STAGGER)
                .site(0xFFFAF4EA, 0x1FB4703C, 0xFFFFFDF8, 0x16B4703C, 0xFF4F483E, 0xFFB4703C, 0xFFFFFFFF, 0x1FB4703C, 16, 48, 13, 1)
                .build());

        list.add(new Builder(7, "竹青 · 纸感", "浅竹青纸面，深绿重点，四列密排节奏稳")
                .light(true)
                .page(0xFFEFF2EC, 0xFFF9FBF6)
                .detailText(0xFF1F2620, 0xFF6F7A70, 0xFF414A42, 0xFF3F6B4A)
                .chip(0xFFFDFFFB, 0x1F3F6B4A, 0xFF414A42, 0xFF3F6B4A, 0xFFFFFFFF)
                .tile(0xFFFDFFFB, 0x143F6B4A, 0xFF414A42, 0xFF3F6B4A, 0xFFFFFFFF)
                .font(16, 13, 13, 12, 12)
                .metrics(34, 8, 28, 14, 14, 7)
                .layout(4, POSTER_LEFT, 88, 122, ANIM_FADE)
                .site(0xFFF4F8F1, 0x1F3F6B4A, 0xFFFEFFFC, 0x143F6B4A, 0xFF414A42, 0xFF3F6B4A, 0xFFFFFFFF, 0x2E3F6B4A, 12, 44, 12, 2)
                .build());

        list.add(new Builder(8, "陶砂 · 暖石", "陶粉底陶红点缀，大海报配三列，适合长剧追更")
                .light(true)
                .page(0xFFF6EDE8, 0xFFFDF7F3)
                .detailText(0xFF2E2622, 0xFF8A766C, 0xFF514640, 0xFFB4553A)
                .chip(0xFFFFF9F5, 0x1FB4553A, 0xFF514640, 0xFFB4553A, 0xFFFFFFFF)
                .tile(0xFFFFF9F5, 0x16B4553A, 0xFF514640, 0xFFB4553A, 0xFFFFFFFF)
                .font(20, 15, 15, 13, 15)
                .metrics(46, 12, 34, 17, 18, 10)
                .layout(3, POSTER_LEFT_LARGE, 108, 148, ANIM_RISE)
                .site(0xFFFBF1EA, 0x1FB4553A, 0xFFFFFCF9, 0x16B4553A, 0xFF514640, 0xFFB4553A, 0xFFFFFFFF, 0x26B4553A, 14, 46, 14, 2)
                .build());

        list.add(new Builder(9, "青瓷 · 云雾", "淡青瓷底靛蓝重点，五列小格一屏看全，轻入场缩放")
                .light(true)
                .page(0xFFEDF3F5, 0xFFF9FCFD)
                .detailText(0xFF1D262B, 0xFF6C7B84, 0xFF3F4C55, 0xFF2F6F8F)
                .chip(0xFFFBFEFF, 0x1F2F6F8F, 0xFF3F4C55, 0xFF2F6F8F, 0xFFFFFFFF)
                .tile(0xFFFBFEFF, 0x142F6F8F, 0xFF3F4C55, 0xFF2F6F8F, 0xFFFFFFFF)
                .font(16, 12, 12, 11, 11)
                .metrics(26, 6, 26, 13, 14, 6)
                .layout(5, POSTER_LEFT, 84, 116, ANIM_SCALE)
                .site(0xFFF2F8FA, 0x1F2F6F8F, 0xFFFCFEFF, 0x142F6F8F, 0xFF3F4C55, 0xFF2F6F8F, 0xFFFFFFFF, 0x262F6F8F, 18, 40, 11, 3)
                .build());

        return list;
    }

    /** 字段多，用链式分组构造，避免几十个位置参数写错顺序。 */
    private static final class Builder {

        private final int id;
        private final String label;
        private final String hint;

        private boolean light;
        private int pageTop, pageBottom;
        private int titleColor, subColor, descColor, accent;
        private int chipBg, chipStroke, chipText, chipActiveBg, chipActiveText;
        private int tileBg, tileStroke, tileText, tileActiveBg, tileActiveText;
        private int titleSize = 16, subSize = 13, descSize = 13, chipSize = 12, tileSize = 13;
        private int tileHeight = 34, tileCorner = 8, chipHeight = 30, chipCorner = 15, padH = 16, gap = 8;
        private int span = 4, posterMode = POSTER_NONE, posterW = 0, posterH = 0, anim = ANIM_FADE;

        private int sitePanel, sitePanelStroke, siteItemBg, siteItemStroke, siteItemText;
        private int siteActiveBg, siteActiveText, siteRipple;
        private int siteCorner = 20, siteHeight = 40, siteSize = 12, siteColumn = 2;
        private boolean siteUseRipple = true;

        Builder(int id, String label, String hint) {
            this.id = id;
            this.label = label;
            this.hint = hint;
        }

        Builder light(boolean value) {
            this.light = value;
            return this;
        }

        Builder page(int top, int bottom) {
            this.pageTop = top;
            this.pageBottom = bottom;
            return this;
        }

        Builder detailText(int title, int sub, int desc, int accent) {
            this.titleColor = title;
            this.subColor = sub;
            this.descColor = desc;
            this.accent = accent;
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

        Builder tile(int bg, int stroke, int text, int activeBg, int activeText) {
            this.tileBg = bg;
            this.tileStroke = stroke;
            this.tileText = text;
            this.tileActiveBg = activeBg;
            this.tileActiveText = activeText;
            return this;
        }

        Builder font(int title, int sub, int desc, int chip, int tile) {
            this.titleSize = title;
            this.subSize = sub;
            this.descSize = desc;
            this.chipSize = chip;
            this.tileSize = tile;
            return this;
        }

        Builder metrics(int tileHeight, int tileCorner, int chipHeight, int chipCorner, int padH, int gap) {
            this.tileHeight = tileHeight;
            this.tileCorner = tileCorner;
            this.chipHeight = chipHeight;
            this.chipCorner = chipCorner;
            this.padH = padH;
            this.gap = gap;
            return this;
        }

        Builder layout(int span, int posterMode, int posterW, int posterH, int anim) {
            this.span = span;
            this.posterMode = posterMode;
            this.posterW = posterW;
            this.posterH = posterH;
            this.anim = anim;
            return this;
        }

        Builder site(int panel, int panelStroke, int itemBg, int itemStroke, int itemText,
                     int activeBg, int activeText, int ripple, int corner, int height, int size, int column) {
            this.sitePanel = panel;
            this.sitePanelStroke = panelStroke;
            this.siteItemBg = itemBg;
            this.siteItemStroke = itemStroke;
            this.siteItemText = itemText;
            this.siteActiveBg = activeBg;
            this.siteActiveText = activeText;
            this.siteRipple = ripple;
            this.siteCorner = corner;
            this.siteHeight = height;
            this.siteSize = size;
            this.siteColumn = column;
            return this;
        }

        UiSkin build() {
            return new UiSkin(this);
        }
    }
}
