package com.fongmi.android.tv.ui.skin;

import com.fongmi.android.tv.setting.Setting;

/**
 * 皮肤运行时：全局只读当前风格，避免每次 bind 都去读一遍偏好设置。
 *
 * <p>详情页风格与站点切换风格各自独立存储、各自缓存：
 * 站点切换未单独选择时（{@code -1}）跟随详情页风格，选过就按自己的来。
 * 改风格时调 {@link #invalidate()}，下次取用自动重读。
 */
public final class SkinRuntime {

    private static int cachedId = Integer.MIN_VALUE;
    private static UiSkin cached = UiSkin.ALL.get(0);
    private static int cachedSiteId = Integer.MIN_VALUE;
    private static UiSkin cachedSite = UiSkin.ALL.get(0);

    private SkinRuntime() {
    }

    /** 详情页风格。 */
    public static UiSkin skin() {
        int id = Setting.getUiSkin();
        if (id != cachedId) {
            cachedId = id;
            cached = UiSkin.of(id);
        }
        return cached;
    }

    /** 站点切换风格：未单独选择时跟随详情页。 */
    public static UiSkin siteSkin() {
        int raw = Setting.getSiteSkin();
        int id = raw == Setting.FOLLOW_SKIN ? Setting.getUiSkin() : raw;
        if (id != cachedSiteId) {
            cachedSiteId = id;
            cachedSite = UiSkin.of(id);
        }
        return cachedSite;
    }

    /** 站点切换是否跟随详情页风格。 */
    public static boolean siteFollowsDetail() {
        return Setting.getSiteSkin() == Setting.FOLLOW_SKIN;
    }

    public static void invalidate() {
        cachedId = Integer.MIN_VALUE;
        cachedSiteId = Integer.MIN_VALUE;
    }

    /** 选详情页风格；站点风格没单独选时自动跟随。 */
    public static void select(int id) {
        Setting.putUiSkin(id);
        invalidate();
    }

    /** 单独选站点切换风格；传 {@link Setting#FOLLOW_SKIN} 回到跟随详情。 */
    public static void selectSite(int id) {
        Setting.putSiteSkin(id);
        invalidate();
    }
}
