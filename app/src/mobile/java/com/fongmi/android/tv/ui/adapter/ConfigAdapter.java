package com.fongmi.android.tv.ui.adapter;

import android.text.TextUtils;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.bean.Config;
import com.fongmi.android.tv.databinding.AdapterConfigBinding;

import java.util.List;
import com.fongmi.android.tv.utils.LocalScriptSource;

public class ConfigAdapter extends RecyclerView.Adapter<ConfigAdapter.ViewHolder> {

    private final OnClickListener listener;
    private List<Config> mItems;
    private boolean readOnly;
    private boolean chrome;
    private int column = 2;
    private int listType;
    private String currentUrl;

    public ConfigAdapter(OnClickListener listener) {
        this.listener = listener;
    }

    public interface OnClickListener {

        void onTextClick(Config item);

        void onDeleteClick(Config item);

        void onEditClick(Config item);
    }

    public ConfigAdapter readOnly(boolean readOnly) {
        this.readOnly = readOnly;
        return this;
    }

    /** 编辑/删除钮显隐（弹窗眼睛钮控制，默认隐藏）：隐藏时列表只做切换，行内无管理钮。 */
    public ConfigAdapter chrome(boolean chrome) {
        if (this.chrome == chrome) return this;
        this.chrome = chrome;
        notifyDataSetChanged();
        return this;
    }

    /** 列数（1/2，与站点切换共用 site_column 设置）：单列时全部行走左列形态、文字靠左。 */
    public ConfigAdapter column(int column) {
        int value = Math.max(1, Math.min(2, column));
        if (this.column == value) return this;
        this.column = value;
        notifyDataSetChanged();
        return this;
    }

    public ConfigAdapter addAll(int type) {
        return addAll(type, null);
    }

    public ConfigAdapter addAll(int type, Config current) {
        listType = type;
        mItems = Config.getAll(type);
        currentUrl = current == null ? null : current.getUrl();
        // 点播/直播（用户定版 8b）：当前订阅入列并高亮，不再剔除；壁纸维持旧口径——可编辑列表不含当前项。
        if (!readOnly && listType == 2 && !TextUtils.isEmpty(currentUrl)) mItems.removeIf(item -> TextUtils.equals(item.getUrl(), currentUrl));
        return this;
    }

    public int getCurrentPosition() {
        if (TextUtils.isEmpty(currentUrl)) return -1;
        for (int i = 0; i < mItems.size(); i++) if (currentUrl.equals(mItems.get(i).getUrl())) return i;
        return -1;
    }

    public int remove(Config item) {
        int position = mItems.indexOf(item);
        if (position == -1) return -1;
        item.delete();
        mItems.remove(position);
        notifyItemRemoved(position);
        return getItemCount();
    }

    @Override
    public int getItemCount() {
        return mItems.size();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new ViewHolder(AdapterConfigBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        Config item = mItems.get(position);
        // 子弹头格：右列镜像；当前接口靠 activated 高亮底标识（圆环已按用户定版取消）；
        // 删除（每行都有）入圆弧区，管理入竖边端。文字左列靠左、右列靠右。
        boolean right = column > 1 && position % 2 == 1;
        View root = holder.binding.getRoot();
        // 单列 = 全胶囊（两端半圆，用户定版）；双列才是半胶囊对
        root.setBackgroundResource(column == 1 ? R.drawable.selector_bullet_cell_full : right ? R.drawable.selector_bullet_cell_right : R.drawable.selector_bullet_cell_left);
        root.setLayoutDirection(right ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        boolean isCurrent = !TextUtils.isEmpty(currentUrl) && currentUrl.equals(item.getUrl());
        root.setSelected(isCurrent);
        root.setActivated(isCurrent);
        root.setOnClickListener(v -> listener.onTextClick(item));
        // 绝对 LEFT/RIGHT：纯数字名会继承 RTL 镜像方向翻转 END（见 SiteAdapter 注），对齐须与内容无关
        holder.binding.text.setGravity(right ? Gravity.RIGHT : Gravity.LEFT);
        holder.binding.text.setText(item.getDisplayName());
        holder.binding.text.setOnClickListener(v -> listener.onTextClick(item));
        // 编辑/删除钮受弹窗眼睛钮总控（默认隐藏）；删除另受 readOnly 限制。
        holder.binding.delete.setVisibility(chrome && !readOnly ? View.VISIBLE : View.GONE);
        holder.binding.delete.setOnClickListener(v -> listener.onDeleteClick(item));
        // 管理入口：点播列表全量显示（点击按接口种类落到对应管理卡并定位该接口）；
        // 直播/壁纸列表沿用旧口径——只有脚本文件夹接口才显示；
        // 眼睛钮关时整钮 GONE（不占位），开时不合资格的行 INVISIBLE 占位保文字对齐。
        holder.binding.edit.setVisibility(!chrome ? View.GONE : listType == 0 || LocalScriptSource.isStoreUrl(item.getUrl()) ? View.VISIBLE : View.INVISIBLE);
        holder.binding.edit.setOnClickListener(v -> listener.onEditClick(item));
    }

    public class ViewHolder extends RecyclerView.ViewHolder {

        private final AdapterConfigBinding binding;

        ViewHolder(@NonNull AdapterConfigBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }
}
