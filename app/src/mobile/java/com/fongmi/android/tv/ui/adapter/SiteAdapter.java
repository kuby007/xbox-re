package com.fongmi.android.tv.ui.adapter;

import android.content.res.ColorStateList;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.api.config.VodConfig;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.databinding.AdapterSiteBinding;
import com.fongmi.android.tv.setting.Setting;
import com.fongmi.android.tv.setting.SiteHealthStore;
import com.fongmi.android.tv.setting.SiteBlockSetting;
import com.fongmi.android.tv.setting.SiteOrderStore;
import com.fongmi.android.tv.utils.NameCleaner;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class SiteAdapter extends RecyclerView.Adapter<SiteAdapter.ViewHolder> {

    private final OnClickListener listener;
    private final List<Site> mAllItems;
    private final List<Site> mItems;
    private String group;
    private String keyword = "";
    private boolean search;
    private boolean change;
    private boolean block;
    private boolean chrome;
    private int column = 1;

    public SiteAdapter(OnClickListener listener) {
        this.listener = listener;
        this.mAllItems = new ArrayList<>();
        this.mItems = new ArrayList<>();
        this.addAll();
    }

    public interface OnClickListener {

        void onTextClick(Site item);

        void onSearchClick(int position, Site item);

        void onChangeClick(int position, Site item);

        boolean onTextLongClick(ViewHolder holder);

        boolean onSearchLongClick(Site item);

        boolean onChangeLongClick(Site item);
    }

    public SiteAdapter search(boolean search) {
        this.search = search;
        return this;
    }

    public SiteAdapter change(boolean change) {
        this.change = change;
        return this;
    }

    public SiteAdapter block(boolean block) {
        if (this.block == block) return this;
        this.block = block;
        reload();
        return this;
    }

    /** 行内编辑钮（搜索/换源）显隐：与 block（屏蔽站入列/长按管理）解耦（P-35）——
     *  默认隐藏（站名全宽），眼睛手动开启后才显示。 */
    public SiteAdapter chrome(boolean chrome) {
        if (this.chrome == chrome) return this;
        this.chrome = chrome;
        notifyDataSetChanged();
        return this;
    }

    public void column(int column) {
        int value = Math.max(1, column);
        if (this.column == value) return;
        this.column = value;
        notifyDataSetChanged();
    }

    private void reload() {
        mAllItems.clear();
        addAll();
    }

    /** 刷新按钮：站点数据已在 VodConfig 侧更新，这里重拉列表并按当前分组/关键词重排。 */
    public void refresh() {
        reload();
    }

    private void addAll() {
        mAllItems.addAll(SiteBlockSetting.filter(VodConfig.get().getSites(), block));
        if (Setting.isSiteHealthDialogSort()) SiteHealthStore.sortSites(mAllItems);
        SiteOrderStore.sortSites(mAllItems);
        filter(group, keyword);
    }

    public List<Site> getItems() {
        return mItems;
    }

    /** 全选：仅作用于筛选后当前显示的站点（mItems）。 */
    public void selectAll() {
        for (Site site : mItems) site.setSearchable(true).save();
        notifyItemRangeChanged(0, getItemCount());
    }

    /** 反选：仅作用于筛选后当前显示的站点（mItems）。 */
    public void invert() {
        for (Site site : mItems) site.setSearchable(!site.isSearchable()).save();
        notifyItemRangeChanged(0, getItemCount());
    }

    public int getSelectedPosition() {
        for (int i = 0; i < mItems.size(); i++) if (mItems.get(i).isSelected()) return i;
        return 0;
    }

    public void filter(String keyword) {
        filter(group, keyword);
    }

    public void filter(String group, String keyword) {
        this.group = group;
        this.keyword = keyword;
        String text = keyword == null ? "" : keyword.trim().toLowerCase(Locale.ROOT);
        boolean searching = !TextUtils.isEmpty(text);
        mItems.clear();
        for (Site site : mAllItems) {
            String name = site.getName();
            String key = site.getKey();
            boolean matchGroup = searching || site.inGroup(group);
            boolean matchName = !TextUtils.isEmpty(name) && name.toLowerCase(Locale.ROOT).contains(text);
            boolean matchKey = !TextUtils.isEmpty(key) && key.toLowerCase(Locale.ROOT).contains(text);
            boolean matchKeyword = !searching || matchName || matchKey;
            if (matchGroup && matchKeyword) mItems.add(site);
        }
        notifyDataSetChanged();
    }

    public boolean drag(int from, int to) {
        if (from == RecyclerView.NO_POSITION || to == RecyclerView.NO_POSITION) return false;
        if (from < 0 || to < 0 || from >= mItems.size() || to >= mItems.size() || from == to) return false;
        Site moving = mItems.get(from);
        Site target = mItems.get(to);
        moveAllItem(moving, target, from < to);
        mItems.remove(from);
        mItems.add(to, moving);
        notifyItemMoved(from, to);
        SiteOrderStore.save(mAllItems);
        return true;
    }

    private void moveAllItem(Site moving, Site target, boolean afterTarget) {
        int oldIndex = mAllItems.indexOf(moving);
        int targetIndex = mAllItems.indexOf(target);
        if (oldIndex < 0 || targetIndex < 0 || oldIndex == targetIndex) return;
        mAllItems.remove(oldIndex);
        if (oldIndex < targetIndex) targetIndex--;
        int insertIndex = afterTarget ? targetIndex + 1 : targetIndex;
        mAllItems.add(Math.max(0, Math.min(insertIndex, mAllItems.size())), moving);
    }

    @Override
    public int getItemCount() {
        return mItems.size();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new ViewHolder(AdapterSiteBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        Site item = mItems.get(position);
        boolean blocked = SiteBlockSetting.isBlocked(item);
        boolean on = block || !search || change;
        // 子弹头格：按列位选背景（左列左圆右平 / 右列右圆左平 / 中列双平），右列整格镜像；
        // 圆环（根 selected）标当前站点，activated 底标当前站点/屏蔽态，健康点在圆弧区内，
        // 搜索/换源图标改在格内竖边端显示（不再限单列）。
        int span = Math.max(1, column);
        int col = position % span;
        boolean right = span > 1 && col == span - 1;
        boolean mid = span > 2 && col != 0 && !right;
        View root = holder.binding.getRoot();
        // 单列 = 全胶囊（两端半圆，用户定版）；双/三列才是半胶囊对
        root.setBackgroundResource(span == 1 ? R.drawable.selector_bullet_cell_full : mid ? R.drawable.selector_bullet_cell_mid : right ? R.drawable.selector_bullet_cell_right : R.drawable.selector_bullet_cell_left);
        root.setLayoutDirection(right ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        root.setSelected(!block && item.isSelected());
        root.setActivated(block ? blocked : item.isSelected());
        root.setEnabled(on);
        // 圆环彻底取消（用户定版）：当前站点靠 activated 高亮底 + 根 selected 态已足够标识，不再画环；
        // 健康点独立成点、垂直居中于圆头区。文字：左列靠左、右列靠右（中列居中）。
        holder.binding.ring.setVisibility(View.GONE);
        // 绝对 LEFT/RIGHT（不用 START/END）：纯数字名无强方向字符，会继承格子的 RTL 镜像方向
        // 把 END 翻到左边（真机实测 122/123 贴左、字母名贴右不一致）——绝对对齐与内容无关。
        holder.binding.text.setGravity(right ? Gravity.RIGHT : mid ? Gravity.CENTER : Gravity.LEFT);
        holder.binding.text.setText(NameCleaner.clean(item.getName()));
        holder.binding.health.setBackgroundTintList(ColorStateList.valueOf(SiteHealthStore.getColor(item)));
        holder.binding.text.setEnabled(on);
        holder.binding.text.setFocusable(on);
        holder.binding.text.setAlpha(block && blocked ? 0.55f : 1.0f);
        holder.binding.health.setAlpha(block && blocked ? 0.55f : 1.0f);
        holder.binding.search.setImageResource(getSearchIcon(item));
        holder.binding.change.setImageResource(getChangeIcon(item));
        holder.binding.search.setVisibility(chrome && search ? View.VISIBLE : View.GONE);
        holder.binding.change.setVisibility(chrome && change ? View.VISIBLE : View.GONE);
        holder.binding.text.setOnClickListener(v -> listener.onTextClick(item));
        root.setOnClickListener(v -> listener.onTextClick(item));
        holder.binding.search.setOnClickListener(v -> listener.onSearchClick(position, item));
        holder.binding.change.setOnClickListener(v -> listener.onChangeClick(position, item));
        holder.binding.text.setOnLongClickListener(v -> listener.onTextLongClick(holder));
        root.setOnLongClickListener(v -> listener.onTextLongClick(holder));
        holder.binding.search.setOnLongClickListener(v -> listener.onSearchLongClick(item));
        holder.binding.change.setOnLongClickListener(v -> listener.onChangeLongClick(item));
    }

    private int getSearchIcon(Site item) {
        return item.isSearchable() ? R.drawable.ic_site_search : R.drawable.ic_site_block;
    }

    private int getChangeIcon(Site item) {
        return item.isChangeable() ? R.drawable.ic_site_change : R.drawable.ic_site_block;
    }

    public class ViewHolder extends RecyclerView.ViewHolder {

        private final AdapterSiteBinding binding;

        ViewHolder(@NonNull AdapterSiteBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }
}
