package com.fongmi.android.tv.ui.base;

import android.graphics.drawable.Drawable;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.bean.Episode;
import com.fongmi.android.tv.utils.ResUtil;

public abstract class BaseEpisodeHolder extends RecyclerView.ViewHolder {

    public BaseEpisodeHolder(@NonNull View itemView) {
        super(itemView);
    }

    public abstract void initView(Episode item);

    /**
     * 本地缓存详情页的集状态圆点：复用实验室状态点 drawable（shape_lab_status_dot_idle，
     * 8dp 椭圆现成元素）作底形，按状态 setTint 改色——绿=已完成、黄=未完成/下载中、红=失败；
     * 无标记时清掉 compound drawable（防回收复用残留）。
     */
    protected void applyCacheDot(TextView text, Episode item) {
        int dot = item.getCacheDot();
        if (dot == Episode.CACHE_DOT_NONE) {
            text.setCompoundDrawablesRelative(null, null, null, null);
            return;
        }
        Drawable drawable = ContextCompat.getDrawable(text.getContext(), R.drawable.shape_lab_status_dot_idle);
        if (drawable == null) return;
        int color = dot == Episode.CACHE_DOT_DONE ? 0xFF4CAF50 : dot == Episode.CACHE_DOT_FAILED ? 0xFFF44336 : 0xFFFFC107;
        drawable = drawable.mutate();
        drawable.setTint(color);
        int size = ResUtil.dp2px(8);
        drawable.setBounds(0, 0, size, size);
        text.setCompoundDrawablesRelative(drawable, null, null, null);
        text.setCompoundDrawablePadding(ResUtil.dp2px(6));
    }
}
