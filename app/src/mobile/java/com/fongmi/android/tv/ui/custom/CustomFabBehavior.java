package com.fongmi.android.tv.ui.custom;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.appcompat.widget.AppCompatImageButton;
import androidx.coordinatorlayout.widget.CoordinatorLayout;
import androidx.core.view.ViewCompat;

// P-78：三个悬浮钮由 FAB 换成与漏斗钮同款的 AppCompatImageButton（FAB 自带底板/阴影管线在浅色主题下留方块模糊印），滚动显隐逻辑与原 FAB.Behavior 版逐条一致，仅显隐改直接 setVisibility（少了 FAB 的缩放动画，终态相同）。
public class CustomFabBehavior extends CoordinatorLayout.Behavior<AppCompatImageButton> {

    public CustomFabBehavior() {
        super();
    }

    public CustomFabBehavior(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    public boolean onStartNestedScroll(@NonNull CoordinatorLayout coordinatorLayout, @NonNull AppCompatImageButton child, @NonNull View directTargetChild, @NonNull View target, int axes, int type) {
        return axes == ViewCompat.SCROLL_AXIS_VERTICAL || super.onStartNestedScroll(coordinatorLayout, child, directTargetChild, target, axes, type);
    }

    @Override
    public void onNestedScroll(@NonNull CoordinatorLayout coordinatorLayout, @NonNull AppCompatImageButton child, @NonNull View target, int dxConsumed, int dyConsumed, int dxUnconsumed, int dyUnconsumed, int type, @NonNull int[] consumed) {
        super.onNestedScroll(coordinatorLayout, child, target, dxConsumed, dyConsumed, dxUnconsumed, dyUnconsumed, type, consumed);
        if ("top".equals(child.getTag())) {
            if (dyConsumed > 0 && child.getVisibility() == View.INVISIBLE) {
                child.setVisibility(View.VISIBLE);
            } else if (dyConsumed < 0 && child.getVisibility() == View.VISIBLE) {
                child.setVisibility(View.INVISIBLE);
            }
        } else {
            if (dyConsumed > 0 && child.getVisibility() == View.VISIBLE) {
                child.setVisibility(View.INVISIBLE);
            } else if (dyConsumed < 0 && child.getVisibility() == View.INVISIBLE) {
                child.setVisibility(View.VISIBLE);
            }
        }
    }
}
