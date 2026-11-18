package com.fongmi.android.tv.ui.theme;

import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Build;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebView;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.cardview.widget.CardView;
import androidx.core.widget.CompoundButtonCompat;
import androidx.core.widget.TextViewCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.fongmi.android.tv.R;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.tabs.TabLayout;
import com.google.android.material.textfield.TextInputLayout;
import com.google.android.material.appbar.MaterialToolbar;

/**
 * 全局主题落到每个控件上的规则。
 *
 * <p>刻意做成「按角色的启发式」而不是「按 id 逐个改」：
 * 这个工程有 200 多个布局，逐个改 id 等于永远改不完、还会漏；
 * 这里按「控件类型 + 现有背景/文字的明暗」反推角色（页面 / 卡片 / 行 / chip / 按钮 / 输入框），
 * 一层层刷下去，新加的页面自动跟着主题走。
 *
 * <p>三条不碰的红线，保证不破坏原功能与内容：
 * <ol>
 *   <li>海报、封面、视频、网页（ImageView 的图、SurfaceView、WebView）一律不动；</li>
 *   <li>压在视频/图片上的字（带阴影的文字）不动，否则会糊成一片；</li>
 *   <li>只换颜色与背景，不碰 padding 之外的任何布局参数，不碰任何点击/焦点监听器。</li>
 * </ol>
 */
public final class ThemeStyler {

    private ThemeStyler() {
    }

    private static int dp(float value) {
        return (int) (value * android.content.res.Resources.getSystem().getDisplayMetrics().density + 0.5f);
    }

    public static void styleTree(View root, AppTheme theme) {
        if (root == null || theme == null || theme.isDefault()) return;
        styleTree(root, theme, 0);
    }

    private static void styleTree(View view, AppTheme theme, int depth) {
        if (view == null) return;
        style(view, theme, depth);
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            int count = group.getChildCount();
            for (int i = 0; i < count; i++) styleTree(group.getChildAt(i), theme, depth + 1);
        }
    }

    /** 单个控件：先判类型，再按角色上色。 */
    public static void style(View view, AppTheme theme, int depth) {
        if (view == null || theme == null || theme.isDefault()) return;
        Object tag = view.getTag(R.id.tag_theme_skin);
        if (tag instanceof Integer && (Integer) tag == theme.id) return;
        view.setTag(R.id.tag_theme_skin, theme.id);
        // 已静态化的控件（布局/代码用主题 attr 自带状态样式）整体跳过：
        // 再接管会把它的 ColorStateList 压成单色、把状态背景换成共享缓存 drawable（搜索页 S3/S4 的根因）。
        if (Boolean.TRUE.equals(view.getTag(R.id.tag_theme_static))) return;

        try {
            if (view instanceof WebView) {
                // 播放插件 / 海阔页面都是 Web 渲染，一律不动
                return;
            }
            if (view instanceof com.google.android.material.chip.Chip) {
                chipWidget((com.google.android.material.chip.Chip) view, theme);
                return;
            }
            if (view instanceof com.google.android.material.floatingactionbutton.FloatingActionButton) {
                fab((com.google.android.material.floatingactionbutton.FloatingActionButton) view, theme);
                return;
            }
            if (view.getClass().getName().equals("com.google.android.material.slider.Slider")) {
                slider(view, theme);
                return;
            }
            if (view.getClass().getName().endsWith("LinearProgressIndicator")
                    || view.getClass().getName().endsWith("CircularProgressIndicator")) {
                indicator(view, theme);
                return;
            }
            if (view instanceof ImageButton) {
                icon((ImageButton) view, theme);
                dividerIfPlain(view, theme);
                return;
            }
            if (view.getClass() == View.class) {
                dividerIfPlain(view, theme);
                return;
            }
            if (skip(view)) return;
            if (view instanceof RecyclerView) {
                hookRecycler((RecyclerView) view, theme);
                container(view, theme, depth);
            } else if (view instanceof EditText) {
                input((EditText) view, theme);
            } else if (view instanceof MaterialButton) {
                materialButton((MaterialButton) view, theme);
            } else if (view instanceof Button) {
                button((Button) view, theme);
            } else if (view instanceof MaterialCardView) {
                materialCard((MaterialCardView) view, theme);
            } else if (view instanceof CardView) {
                card((CardView) view, theme);
            } else if (view instanceof BottomNavigationView) {
                navigation((BottomNavigationView) view, theme);
            } else if (view instanceof TabLayout) {
                tabs((TabLayout) view, theme);
            } else if (view instanceof TextInputLayout) {
                textInput((TextInputLayout) view, theme);
            } else if (view instanceof MaterialToolbar) {
                toolbar((MaterialToolbar) view, theme);
            } else if (view instanceof androidx.appcompat.widget.Toolbar) {
                toolbar((androidx.appcompat.widget.Toolbar) view, theme);
            } else if (view instanceof SeekBar) {
                seek((SeekBar) view, theme);
            } else if (view instanceof ProgressBar) {
                progress((ProgressBar) view, theme);
            } else if (view instanceof CompoundButton) {
                compound((CompoundButton) view, theme);
            } else if (view instanceof TextView) {
                text((TextView) view, theme, depth);
            } else if (view instanceof ImageView) {
                icon((ImageView) view, theme);
            } else if (view instanceof ViewGroup) {
                container(view, theme, depth);
            }
        } catch (Throwable ignored) {
            // 单个控件不适配就跳过，绝不让主题拖垮功能。
        }
    }

    /** 内容不受主题控制的东西，整体跳过。 */
    private static boolean skip(View view) {
        String name = view.getClass().getName();
        if (name.contains("PlayerView") || name.contains("SubtitleView") || name.contains("Danmaku")
                || name.contains("SurfaceView") || name.contains("TextureView")) return true;
        if (view instanceof android.view.SurfaceView) return true;
        if (view instanceof android.view.TextureView) return true;
        if (view instanceof android.widget.VideoView) return true;
        if (view instanceof android.widget.AdapterView) return false;
        return false;
    }

    // ------------------------------------------------------------------ 文字

    private static void text(TextView view, AppTheme theme, int depth) {
        if (view.getShadowRadius() > 0) return; // 压在画面上的字：不动
        boolean chip = isChip(view);
        if (chip) {
            Drawable bg = ThemePaint.chip(theme);
            ThemePaint.copyPadding(view.getBackground(), bg);
            view.setBackground(bg);
            view.setTextColor(ThemePaint.chipText(theme));
            view.setTag(R.id.tag_theme_text, theme.id);
            view.setElevation(dp(1));
            shadowColor(view, theme);
            ThemeMotion.attach(view, theme);
        } else {
            view.setTextColor(mapText(theme, view.getCurrentTextColor()));
        }
        if (view.getCompoundDrawableTintList() != null) {
            TextViewCompat.setCompoundDrawableTintList(view, ColorStateList.valueOf(theme.accent));
        }
        // 只有原本就带颜色/形状底的文字，才补描边（纯文字不加框，避免满屏方框）
        if (!chip) surfaceIfNeeded(view, theme, depth);
    }

    private static void surfaceIfNeeded(View view, AppTheme theme, int depth) {
        Drawable bg = view.getBackground();
        if (!needsSurface(bg)) return;
        int fill = ThemePaint.fillOf(bg);
        if (fill == 0 || Color.alpha(fill) < 12) return;
        if (isPageColor(fill) && isLarge(view)) {
            view.setBackground(null);
            return;
        }
        Drawable next = ThemePaint.surface(theme, theme.cornerChip + 2, theme.surface, theme.strokeOuter, theme.strokeDp, true);
        ThemePaint.copyPadding(bg, next);
        view.setBackground(next);
    }

    private static void icon(ImageView view, AppTheme theme) {
        if (view.getImageTintList() != null) view.setImageTintList(ColorStateList.valueOf(theme.accent));
    }

    /** 现成文字色 → 主题里的层级色：亮色当标题、半透明当次要、彩色保留强调。 */
    static int mapText(AppTheme theme, int color) {
        int a = Color.alpha(color);
        if (a < 140) return theme.sub;
        int r = Color.red(color), g = Color.green(color), b = Color.blue(color);
        int max = Math.max(r, Math.max(g, b));
        int min = Math.min(r, Math.min(g, b));
        float sat = max == 0 ? 0f : (max - min) / (float) max;
        if (sat > 0.32f && (max - min) > 36) return theme.accent;
        float lum = (0.299f * r + 0.587f * g + 0.114f * b) / 255f;
        if (lum >= 0.78f) return theme.title;
        if (lum >= 0.46f) return theme.body;
        if (lum >= 0.22f) return theme.sub;
        return theme.hintText;
    }

    // ------------------------------------------------------------------ 输入

    private static void input(EditText view, AppTheme theme) {
        Drawable bg = ThemePaint.input(theme);
        ThemePaint.copyPadding(view.getBackground(), bg);
        view.setBackground(bg);
        view.setTextColor(theme.title);
        view.setHintTextColor(theme.inputHint);
        view.setTag(R.id.tag_theme_text, theme.id);
    }

    // ------------------------------------------------------------------ 按钮

    private static void button(TextView view, AppTheme theme) {
        boolean primary = isPrimaryButton(view);
        Drawable bg = primary ? ThemePaint.buttonPrimary(theme) : ThemePaint.buttonSecondary(theme);
        ThemePaint.copyPadding(view.getBackground(), bg);
        view.setBackground(bg);
        view.setTextColor(primary ? ThemePaint.buttonPrimaryText(theme) : ThemePaint.buttonSecondaryText(theme));
        view.setTag(R.id.tag_theme_text, theme.id);
        if (view.getCompoundDrawableTintList() != null) {
            TextViewCompat.setCompoundDrawableTintList(view, ColorStateList.valueOf(primary ? theme.btnPrimaryText : theme.accent));
        }
        view.setElevation(dp(primary ? theme.elevBtn : 1));
        shadowColor(view, theme);
        ThemeMotion.attach(view, theme);
    }

    /** MaterialButton：走它自己的 tint / 圆角 / 描边接口，保持 Material 的形变与内边距。 */
    private static void materialButton(MaterialButton button, AppTheme theme) {
        boolean primary = isPrimaryButton(button);
        ColorStateList tint = button.getBackgroundTintList();
        if (!primary && tint != null) {
            int color = tint.getDefaultColor();
            if (Color.alpha(color) > 150) primary = true;
        }
        button.setBackgroundTintList(ColorStateList.valueOf(primary ? theme.btnPrimary1 : theme.btnSecondBg));
        button.setStrokeColor(ColorStateList.valueOf(primary ? theme.btnPrimary1 : theme.btnSecondStroke));
        button.setStrokeWidth(dp(primary ? 0 : 1));
        button.setCornerRadius(dp(theme.cornerBtn));
        button.setTextColor(primary ? ThemePaint.buttonPrimaryText(theme) : ThemePaint.buttonSecondaryText(theme));
        button.setRippleColor(ColorStateList.valueOf((primary ? theme.onAccent : theme.accent) & 0x00FFFFFF | 0x33000000));
        button.setElevation(dp(primary ? theme.elevBtn : 1));
        if (button.getIcon() != null) button.setIconTint(ColorStateList.valueOf(primary ? theme.btnPrimaryText : theme.accent));
        view(button, theme);
    }

    private static void view(View view, AppTheme theme) {
        shadowColor(view, theme);
        ThemeMotion.attach(view, theme);
    }

    private static boolean isPrimaryButton(TextView view) {
        String text = view.getText() == null ? "" : view.getText().toString().trim();
        if (TextUtils.isEmpty(text)) return false;
        int fill = ThemePaint.fillOf(view.getBackground());
        if (fill != 0 && Color.alpha(fill) > 150) return true;
        String name = resourceName(view);
        return name.contains("confirm") || name.contains("submit") || name.contains("positive") || name.contains("save");
    }

    private static String resourceName(View view) {
        try {
            if (view.getId() == View.NO_ID) return "";
            return view.getResources().getResourceEntryName(view.getId()).toLowerCase();
        } catch (Throwable ignored) {
            return "";
        }
    }

    /** Material Chip：底色 / 文字 / 描边 / 水波纹 / 勾选图标全部跟主题走。 */
    private static void chipWidget(com.google.android.material.chip.Chip chip, AppTheme theme) {
        ColorStateList bg = new ColorStateList(
                new int[][]{new int[]{android.R.attr.state_checked}, new int[]{android.R.attr.state_selected}, new int[]{}},
                new int[]{theme.chipActiveBg, theme.chipActiveBg, theme.chipBg});
        chip.setChipBackgroundColor(bg);
        chip.setTextColor(new ColorStateList(
                new int[][]{new int[]{android.R.attr.state_checked}, new int[]{android.R.attr.state_selected}, new int[]{}},
                new int[]{theme.chipActiveText, theme.chipActiveText, theme.chipText}));
        chip.setChipStrokeColor(ColorStateList.valueOf(theme.chipStroke));
        chip.setChipStrokeWidth(dp(1));
        chip.setRippleColor(ColorStateList.valueOf((theme.accent & 0x00FFFFFF) | 0x33000000));
        chip.setCheckedIconTint(ColorStateList.valueOf(theme.chipActiveText));
        chip.setCloseIconTint(ColorStateList.valueOf(theme.sub));
        if (chip.isCloseIconVisible() || chip.isCheckedIconVisible()) chip.setChipIconTint(ColorStateList.valueOf(theme.accent));
        ThemeMotion.attach(chip, theme);
    }

    /** 悬浮按钮：强调色底 + 反色图标。 */
    private static void fab(com.google.android.material.floatingactionbutton.FloatingActionButton fab, AppTheme theme) {
        fab.setBackgroundTintList(ColorStateList.valueOf(theme.accent));
        fab.setImageTintList(ColorStateList.valueOf(theme.onAccent));
        fab.setElevation(dp(theme.elevCard + 2));
        shadowColor(fab, theme);
        ThemeMotion.attach(fab, theme);
    }

    /** 滑块：反射调用，避免 material 版本差异导致编译不过。 */
    private static void slider(View view, AppTheme theme) {
        try {
            view.getClass().getMethod("setTrackActiveTintList", ColorStateList.class).invoke(view, ColorStateList.valueOf(theme.accent));
            view.getClass().getMethod("setThumbTintList", ColorStateList.class).invoke(view, ColorStateList.valueOf(theme.accent));
            view.getClass().getMethod("setTrackInactiveTintList", ColorStateList.class)
                    .invoke(view, ColorStateList.valueOf((theme.sub & 0x00FFFFFF) | 0x40000000));
        } catch (Throwable ignored) {
        }
    }

    /** 新版进度条（Linear / Circular）。 */
    private static void indicator(View view, AppTheme theme) {
        try {
            view.getClass().getMethod("setIndicatorColor", int[].class).invoke(view, (Object) new int[]{theme.accent});
            view.getClass().getMethod("setTrackColor", int.class).invoke(view, (theme.sub & 0x00FFFFFF) | 0x33000000);
        } catch (Throwable ignored) {
        }
    }

    /** 纯色小条 = 分隔线；别的地方不动。 */
    private static void dividerIfPlain(View view, AppTheme theme) {
        Drawable bg = view.getBackground();
        if (!(bg instanceof ColorDrawable)) return;
        int height = heightOf(view);
        if (height <= 0 || height > dp(3)) return;
        view.setBackgroundColor(theme.divider);
    }

    // ------------------------------------------------------------------ 卡片

    private static void materialCard(MaterialCardView view, AppTheme theme) {
        view.setCardBackgroundColor(theme.surface);
        view.setStrokeColor(theme.strokeOuter);
        view.setStrokeWidth(dp(theme.strokeDp));
        view.setRadius(dp(theme.cornerCard));
        view.setCardElevation(dp(theme.elevCard));
        shadowColor(view, theme);
        ThemeMotion.attach(view, theme);
    }

    private static void card(CardView view, AppTheme theme) {
        view.setCardBackgroundColor(theme.surface);
        view.setRadius(dp(theme.cornerCard));
        view.setCardElevation(dp(theme.elevCard));
        shadowColor(view, theme);
    }

    // ------------------------------------------------------------------ 组件

    private static void navigation(BottomNavigationView view, AppTheme theme) {
        view.setBackground(ThemePaint.bar(theme, true));
        view.setItemIconTintList(new ColorStateList(
                new int[][]{new int[]{android.R.attr.state_checked}, new int[]{}},
                new int[]{theme.accent, theme.sub}));
        view.setItemTextColor(new ColorStateList(
                new int[][]{new int[]{android.R.attr.state_checked}, new int[]{}},
                new int[]{theme.accent, theme.sub}));
        try {
            view.setItemActiveIndicatorColor(ColorStateList.valueOf((theme.accent & 0x00FFFFFF) | 0x26000000));
        } catch (Throwable ignored) {
        }
    }

    private static void tabs(TabLayout view, AppTheme theme) {
        view.setSelectedTabIndicatorColor(theme.accent);
        view.setTabTextColors(theme.sub, theme.accent);
        view.setBackgroundColor(Color.TRANSPARENT);
    }

    private static void textInput(TextInputLayout view, AppTheme theme) {
        view.setBoxStrokeColor(theme.inputStroke);
        view.setHintTextColor(ColorStateList.valueOf(theme.inputHint));
        try {
            view.setBoxBackgroundColor(theme.inputBg);
        } catch (Throwable ignored) {
        }
    }

    private static void toolbar(androidx.appcompat.widget.Toolbar view, AppTheme theme) {
        view.setTitleTextColor(theme.title);
        view.setSubtitleTextColor(theme.sub);
        android.graphics.drawable.Drawable navigation = view.getNavigationIcon();
        if (navigation != null) {
            navigation = navigation.mutate();
            androidx.core.graphics.drawable.DrawableCompat.setTint(navigation, theme.title);
            view.setNavigationIcon(navigation);
        }
        view.setBackgroundColor(Color.TRANSPARENT);
    }

    private static void seek(SeekBar view, AppTheme theme) {
        view.setProgressTintList(ColorStateList.valueOf(theme.accent));
        view.setThumbTintList(ColorStateList.valueOf(theme.accent));
        view.setProgressBackgroundTintList(ColorStateList.valueOf((theme.sub & 0x00FFFFFF) | 0x40000000));
    }

    private static void progress(ProgressBar view, AppTheme theme) {
        view.setIndeterminateTintList(ColorStateList.valueOf(theme.accent));
        view.setProgressTintList(ColorStateList.valueOf(theme.accent));
    }

    private static void compound(CompoundButton view, AppTheme theme) {
        CompoundButtonCompat.setButtonTintList(view, new ColorStateList(
                new int[][]{new int[]{android.R.attr.state_checked}, new int[]{}},
                new int[]{theme.accent, (theme.sub & 0x00FFFFFF) | 0xB3000000}));
        if (view.getShadowRadius() == 0) view.setTextColor(mapText(theme, view.getCurrentTextColor()));
    }

    // ------------------------------------------------------------------ 容器

    private static void container(View view, AppTheme theme, int depth) {
        Drawable bg = view.getBackground();
        if (!needsSurface(bg)) return;
        int fill = ThemePaint.fillOf(bg);
        if (fill == 0 || Color.alpha(fill) < 12) return;

        if (isPageColor(fill) && isLarge(view)) {
            view.setBackground(null);
            return;
        }

        boolean cardLike = isCardLike(view, bg);
        int corner = cardLike ? theme.cornerCard : theme.cornerChip;
        int fillColor = cardLike ? theme.surface : theme.surfaceAlt;
        float strokeDp = cardLike ? theme.strokeDp : 1f;
        Drawable next = ThemePaint.surface(theme, corner, fillColor, theme.strokeOuter, strokeDp, true);
        ThemePaint.copyPadding(bg, next);
        if (view.isClickable()) next = ThemePaint.ripple(theme, next);
        view.setBackground(next);
        if (cardLike) {
            view.setElevation(dp(theme.elevCard));
            shadowColor(view, theme);
            ThemeMotion.attach(view, theme);
        }
    }

    private static boolean isCardLike(View view, Drawable bg) {
        int height = heightOf(view);
        if (height >= dp(72)) return true;
        if (view instanceof androidx.recyclerview.widget.RecyclerView) return false;
        if (view instanceof android.widget.ScrollView) return false;
        if (view instanceof android.widget.HorizontalScrollView) return false;
        if (bg instanceof RippleDrawable && view.isClickable() && height > 0 && height <= dp(64)) return height >= dp(56);
        return height > dp(56);
    }

    /** 大块（整页底、通栏面板）才允许把底让给主题页渐变；小卡片保留自己的面。 */
    private static boolean isLarge(View view) {
        if (heightOf(view) >= dp(160)) return true;
        ViewGroup.LayoutParams params = view.getLayoutParams();
        if (params == null) return false;
        return params.width == ViewGroup.LayoutParams.MATCH_PARENT && params.height == ViewGroup.LayoutParams.MATCH_PARENT;
    }

    private static int heightOf(View view) {
        int height = view.getHeight();
        if (height > 0) return height;
        ViewGroup.LayoutParams params = view.getLayoutParams();
        if (params != null && params.height > 0) return params.height;
        return 0;
    }

    /** 需要重上色的底：纯色、渐变、状态列表、水波纹；图片底和自定义绘制一律放过。 */
    private static boolean needsSurface(Drawable bg) {
        return bg instanceof ColorDrawable || bg instanceof GradientDrawable
                || bg instanceof StateListDrawable || bg instanceof RippleDrawable
                || bg instanceof android.graphics.drawable.LayerDrawable
                || bg instanceof android.graphics.drawable.InsetDrawable;
    }

    /** 原底色是不是「整页底色」——是就让它透出全页渐变，别糊成一块灰。 */
    private static boolean isPageColor(int color) {
        if (Color.alpha(color) < 230) return false;
        float lum = (0.299f * Color.red(color) + 0.587f * Color.green(color) + 0.114f * Color.blue(color)) / 255f;
        return lum < 0.09f || lum > 0.94f;
    }

    private static boolean isChip(View view) {
        if (!(view instanceof TextView)) return false;
        if (view instanceof EditText) return false;
        if (view instanceof Button) return false;
        if (view instanceof TextView && ((TextView) view).getShadowRadius() > 0) return false;
        if (!view.isClickable() && !view.isFocusable()) return false;
        int height = heightOf(view);
        if (height <= 0 && view instanceof TextView) height = ((TextView) view).getMinHeight();
        if (height <= 0 || height > dp(42)) return false;
        return needsSurface(view.getBackground());
    }

    private static void shadowColor(View view, AppTheme theme) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                view.setOutlineSpotShadowColor(theme.shadow);
                view.setOutlineAmbientShadowColor(theme.shadow);
            } catch (Throwable ignored) {
            }
        }
    }

    /** 清掉主题标记（递归），让复用回来的列表项能重新上色。 */
    private static void resetTags(View view) {
        if (view == null) return;
        view.setTag(R.id.tag_theme_skin, null);
        view.setTag(R.id.tag_theme_text, null);
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) resetTags(group.getChildAt(i));
        }
    }

    // ------------------------------------------------------------------ 列表

    private static void hookRecycler(RecyclerView recycler, AppTheme theme) {
        if (recycler.getTag(R.id.tag_theme_recycler) != null) return;
        recycler.setTag(R.id.tag_theme_recycler, theme.id);
        recycler.addOnChildAttachStateChangeListener(new RecyclerView.OnChildAttachStateChangeListener() {
            @Override
            public void onChildViewAttachedToWindow(View view) {
                AppTheme current = ThemeRuntime.theme();
                if (current.isDefault()) return;
                styleTree(view, current, 2);
                ThemeMotion.enterItem(view, current);
            }

            @Override
            public void onChildViewDetachedFromWindow(View view) {
                resetTags(view);
            }
        });
    }
}
