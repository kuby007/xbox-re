package com.fongmi.android.tv.ui.dialog;

import android.content.ClipData;
import android.content.ClipDescription;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.text.Editable;
import android.text.TextUtils;
import android.view.DragEvent;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;

import androidx.annotation.NonNull;
import androidx.appcompat.widget.LinearLayoutCompat;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewbinding.ViewBinding;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.R;
import com.github.catvod.utils.Json;
import com.github.catvod.utils.Task;
import com.google.gson.JsonObject;
import com.fongmi.android.tv.api.config.VodConfig;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.databinding.DialogSiteBinding;
import com.fongmi.android.tv.impl.Callback;
import com.fongmi.android.tv.impl.SiteListener;
import com.fongmi.android.tv.setting.Setting;
import com.fongmi.android.tv.setting.SiteBlockSetting;
import com.fongmi.android.tv.setting.SiteGroupOrderStore;
import com.fongmi.android.tv.ui.adapter.SiteAdapter;
import com.fongmi.android.tv.ui.custom.CustomTextListener;
import com.fongmi.android.tv.ui.custom.SpaceItemDecoration;
import com.fongmi.android.tv.utils.AdaptiveLayout;
import com.fongmi.android.tv.utils.LocalScriptSource;
import com.fongmi.android.tv.utils.NameCleaner;
import com.fongmi.android.tv.utils.Notify;
import com.fongmi.android.tv.utils.ResUtil;
import com.fongmi.android.tv.utils.Util;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.ArrayList;
import java.util.List;

public class SiteDialog extends BaseAlertDialog implements SiteAdapter.OnClickListener {

    private DialogSiteBinding binding;
    private SiteListener listener;
    private SiteAdapter adapter;
    private ItemTouchHelper sortTouchHelper;
    private SpaceItemDecoration itemDecoration;
    private List<String> groups;
    private String selectedGroup = "";
    private boolean search;
    private boolean range;
    private boolean change;
    private boolean block;
    private int columnCount = 2;
    private int baseColumn = 2;
    private View draggedGroupView;

    public static SiteDialog create() {
        return new SiteDialog();
    }

    public SiteDialog search() {
        search = true;
        return this;
    }

    /** 搜索范围弹窗 = 选定搜索的选择弹窗：筛选框 + 全选/反选。 */
    public SiteDialog range() {
        range = true;
        search = true;
        return this;
    }

    public SiteDialog change() {
        change = true;
        return this;
    }

    public void show(Fragment fragment) {
        show(fragment.getChildFragmentManager(), null);
        if (fragment instanceof SiteListener) listener = (SiteListener) fragment;
    }

    @Override
    protected ViewBinding getBinding() {
        return binding = DialogSiteBinding.inflate(getLayoutInflater());
    }

    @Override
    protected MaterialAlertDialogBuilder getBuilder() {
        return new MaterialAlertDialogBuilder(requireActivity(), com.fongmi.android.tv.ui.theme.ThemeEngine.dialogOverlayRes()).setView(getBinding().getRoot());
    }

    @Override
    protected void initView() {
        adapter = new SiteAdapter(this);
        // 编辑钮默认隐藏（P-35，用户定版）：弹窗打开即闭眼，搜索/换源钮不显示、站名全宽；
        // 眼睛手动点开才进管理态。三个带眼睛的弹窗（站点/订阅/直播源）口径一致。
        binding.block.setImageResource(R.drawable.ic_site_hidden);
        groups = getGroups();
        binding.recycler.setAdapter(adapter);
        adapter.search(search).change(change);
        baseColumn = Setting.getSiteColumn();
        setColumnCount(resolveColumnCount(baseColumn));
        setGroupView();
        filter();
        binding.recycler.setItemAnimator(null);
        binding.recycler.setHasFixedSize(true);
        attachSortTouchHelper();
        // 范围弹窗显示全选/反选；隐藏与范围无关的两个图标，给筛选框腾出宽度。
        binding.selectAll.setVisibility(range ? View.VISIBLE : View.GONE);
        binding.invert.setVisibility(range ? View.VISIBLE : View.GONE);
        // 仅当当前接口是脚本文件夹时，搜索框后才出现编辑 / 刷新按钮
        boolean script = LocalScriptSource.isStoreUrl(VodConfig.getUrl());
        binding.edit.setVisibility(script ? View.VISIBLE : View.GONE);
        binding.refresh.setVisibility(script ? View.VISIBLE : View.GONE);
        // 切站列表：把当前站点滚到可见区前端；范围弹窗保持列表顶部。
        binding.recycler.post(() -> binding.recycler.scrollToPosition(search ? 0 : adapter.getSelectedPosition()));
    }

    private void attachSortTouchHelper() {
        sortTouchHelper = new ItemTouchHelper(new ItemTouchHelper.SimpleCallback(ItemTouchHelper.UP | ItemTouchHelper.DOWN | ItemTouchHelper.LEFT | ItemTouchHelper.RIGHT, 0) {
            @Override
            public boolean isLongPressDragEnabled() {
                return false;
            }

            @Override
            public boolean isItemViewSwipeEnabled() {
                return false;
            }

            @Override
            public boolean onMove(@NonNull RecyclerView recyclerView, @NonNull RecyclerView.ViewHolder source, @NonNull RecyclerView.ViewHolder target) {
                return adapter.drag(source.getBindingAdapterPosition(), target.getBindingAdapterPosition());
            }

            @Override
            public void onSwiped(@NonNull RecyclerView.ViewHolder viewHolder, int direction) {
            }
        });
        sortTouchHelper.attachToRecyclerView(binding.recycler);
    }

    @Override
    protected void initEvent() {
        binding.keyword.setOnEditorActionListener((textView, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) Util.hideKeyboard(binding.keyword);
            return false;
        });
        binding.keyword.addTextChangedListener(new CustomTextListener() {
            @Override
            public void afterTextChanged(Editable s) {
                filter();
                binding.recycler.scrollToPosition(0);
            }
        });
        binding.block.setOnClickListener(this::onBlockToggle);
        binding.search.setOnClickListener(this::onColumnToggle);
        binding.selectAll.setOnClickListener(v -> { if (adapter != null) adapter.selectAll(); });
        binding.invert.setOnClickListener(v -> { if (adapter != null) adapter.invert(); });
        binding.refresh.setOnClickListener(v -> refreshSiteList());
        binding.edit.setOnClickListener(v -> onEditScript());
    }

    /** 关闭切站弹窗并打开脚本管理卡：当前接口是脚本文件夹接口时，定位到它的文件夹。 */
    private void onEditScript() {
        final FragmentActivity activity = requireActivity();
        String current = VodConfig.getUrl();
        String dir = LocalScriptSource.isStoreUrl(current) ? LocalScriptSource.dirOfUrl(current) : null;
        dismiss();
        App.post(() -> UnifiedManageDialog.show(activity, UnifiedManageDialog.CARD_SCRIPT, null, dir, null), 100);
    }

    /** 刷新按钮（仅脚本接口可见）：重扫脚本文件夹 → 只换 VodConfig 的站点列表数据 → 本弹窗列表重排；
     *  不走 VodConfig.load——那会清爬虫并连带首页宫格重取（用户口径：只要刷新列表数据）。弹窗不关。 */
    private void refreshSiteList() {
        String url = VodConfig.getUrl();
        if (!LocalScriptSource.isStoreUrl(url)) return;
        String dir = LocalScriptSource.dirOfUrl(url);
        binding.refresh.setEnabled(false);
        Task.execute(() -> {
            List<Site> sites = null;
            try {
                JsonObject object = Json.parse(LocalScriptSource.buildJson(dir)).getAsJsonObject();
                String spider = Json.safeString(object, "spider");
                sites = Json.safeListElement(object, "sites").stream().map(e -> Site.objectFrom(e, spider)).distinct().collect(java.util.stream.Collectors.toCollection(ArrayList::new));
            } catch (Throwable ignored) {
            }
            List<Site> result = sites;
            App.post(() -> {
                if (binding == null) return;
                binding.refresh.setEnabled(true);
                if (result == null) return;
                VodConfig.get().refreshSites(result);
                groups = getGroups();
                setGroupView();
                adapter.refresh();
                binding.recycler.scrollToPosition(adapter.getSelectedPosition());
                Notify.show(R.string.script_reloaded);
            });
        });
    }

    private void onBlockToggle(View view) {
        Util.hideKeyboard(binding.keyword);
        block = !block;
        binding.block.setSelected(block);
        // 眼睛与行内钮显隐同向（P-21 口径）：睁眼=管理态（搜索/换源钮显示 + 被屏蔽站入列 + 长按切屏蔽），
        // 闭眼=纯切站态（钮隐藏、站名全宽、被屏蔽站不入列）。钮显隐由 adapter.chrome 决定（P-35 解耦）。
        binding.block.setImageResource(block ? R.drawable.ic_site_visible : R.drawable.ic_site_hidden);
        adapter.block(block);
        adapter.chrome(block);
        groups = getGroups();
        setGroupView();
        filter();
        binding.recycler.scrollToPosition(0);
    }

    private void onColumnToggle(View view) {
        Util.hideKeyboard(binding.keyword);
        baseColumn = baseColumn == 1 ? 2 : 1;
        Setting.putSiteColumn(baseColumn);
        setColumnCount(resolveColumnCount(baseColumn));
    }

    /** 弹窗实际宽度（dp）：底部上弹片全宽，与 configureWindow 口径一致，供列数分档。 */
    private int dialogWidthDp() {
        float density = requireContext().getResources().getDisplayMetrics().density;
        return Math.round(ResUtil.getScreenWidth(requireContext()) / density);
    }

    /** 单列设置恒为 1 列；多列设置按弹窗宽度分档：常规 2 列、宽屏 3 列。 */
    private int resolveColumnCount(int base) {
        return base == 1 ? 1 : AdaptiveLayout.siteSpan(dialogWidthDp());
    }

    private void setColumnCount(int count) {
        columnCount = Math.max(1, Math.min(3, count));
        if (itemDecoration != null) binding.recycler.removeItemDecoration(itemDecoration);
        itemDecoration = new SpaceItemDecoration(columnCount, 8);
        binding.recycler.addItemDecoration(itemDecoration);
        binding.recycler.setLayoutManager(columnCount == 1 ? new LinearLayoutManager(requireContext()) : new GridLayoutManager(requireContext(), columnCount));
        binding.search.setImageResource(columnCount == 1 ? R.drawable.ic_site_double_column : R.drawable.ic_site_single_column);
        if (adapter != null) adapter.column(columnCount);
    }

    private List<String> getGroups() {
        return SiteGroupOrderStore.sortGroups(new ArrayList<>(Site.getGroups(SiteBlockSetting.filter(VodConfig.get().getSites(), block))));
    }

    private void setGroupView() {
        if (!TextUtils.isEmpty(selectedGroup) && !groups.contains(selectedGroup)) selectedGroup = "";
        binding.groupScroll.setVisibility(View.VISIBLE);
        binding.groupList.removeAllViews();
        // 第一个按钮固定为「全部」；所有站点列表弹窗实例都经过这里。
        binding.groupList.addView(getGroupView(""));
        for (String group : groups) binding.groupList.addView(getGroupView(group));
        updateGroupView();
    }

    private MaterialButton getGroupView(String group) {
        boolean all = TextUtils.isEmpty(group);
        MaterialButton button = new MaterialButton(requireContext(), null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
        LinearLayoutCompat.LayoutParams params = new LinearLayoutCompat.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.setMarginEnd(ResUtil.dp2px(6));
        button.setLayoutParams(params);
        button.setText(all ? getString(R.string.site_group_all) : NameCleaner.cleanGroup(group));
        button.setTag(group);
        button.setTextSize(13);
        button.setCornerRadius(ResUtil.dp2px(16));
        button.setSingleLine(true);
        button.setAllCaps(false);
        button.setMinWidth(0);
        button.setMinHeight(0);
        button.setMinimumWidth(0);
        button.setMinimumHeight(0);
        button.setInsetTop(0);
        button.setInsetBottom(0);
        button.setPadding(ResUtil.dp2px(10), ResUtil.dp2px(4), ResUtil.dp2px(10), ResUtil.dp2px(4));
        button.setTextColor(ContextCompat.getColorStateList(requireContext(), R.color.dialog_outlined_button_text));
        button.setBackgroundTintList(ContextCompat.getColorStateList(requireContext(), R.color.dialog_outlined_button_bg));
        button.setStrokeColor(ContextCompat.getColorStateList(requireContext(), R.color.dialog_outlined_button_stroke));
        button.setOnClickListener(v -> onGroupClick(group, button));
        button.setOnDragListener(groupDragListener);
        if (!all) button.setOnLongClickListener(v -> startGroupDrag(button, group));
        return button;
    }

    /** 分类按钮长按拖动调序：拖到目标按钮位置即换位，松手后按当前行顺序持久化。 */
    private boolean startGroupDrag(View view, String group) {
        Util.hideKeyboard(binding.keyword);
        draggedGroupView = view;
        view.setAlpha(0.55f);
        view.startDragAndDrop(ClipData.newPlainText("site_group", group), new View.DragShadowBuilder(view), null, 0);
        return true;
    }

    private final View.OnDragListener groupDragListener = (view, event) -> {
        switch (event.getAction()) {
            case DragEvent.ACTION_DRAG_STARTED:
                return event.getClipDescription() != null && event.getClipDescription().hasMimeType(ClipDescription.MIMETYPE_TEXT_PLAIN);
            case DragEvent.ACTION_DRAG_ENTERED: {
                View dragged = draggedGroupView;
                if (dragged == null || dragged == view) return true;
                ViewGroup parent = binding.groupList;
                int from = parent.indexOfChild(dragged);
                int to = parent.indexOfChild((View) view);
                if (from < 0 || to < 1) return true; // 第 0 个是固定的「全部」，不参与换位
                parent.removeView(dragged);
                parent.addView(dragged, to);
                return true;
            }
            case DragEvent.ACTION_DRAG_ENDED: {
                if (draggedGroupView != null) {
                    draggedGroupView.setAlpha(1f);
                    draggedGroupView = null;
                    saveGroupOrder();
                }
                return true;
            }
            default:
                return true;
        }
    };

    private void saveGroupOrder() {
        List<String> order = new ArrayList<>();
        for (int i = 0; i < binding.groupList.getChildCount(); i++) {
            Object tag = binding.groupList.getChildAt(i).getTag();
            if (tag != null && !tag.toString().isEmpty()) order.add(tag.toString());
        }
        SiteGroupOrderStore.save(order);
    }

    private void onGroupClick(String group, View view) {
        selectedGroup = group.equals(selectedGroup) ? "" : group;
        updateGroupView();
        filter();
        binding.recycler.scrollToPosition(0);
        if (!TextUtils.isEmpty(selectedGroup)) centerGroup(view);
    }

    private void updateGroupView() {
        for (int i = 0; i < binding.groupList.getChildCount(); i++) {
            View view = binding.groupList.getChildAt(i);
            Object tag = view.getTag();
            boolean selected = tag != null && TextUtils.equals(tag.toString(), selectedGroup);
            view.setSelected(selected);
            view.setAlpha(TextUtils.isEmpty(selectedGroup) || selected ? 1.0f : 0.5f);
            if (view instanceof MaterialButton) ((MaterialButton) view).setTypeface(null, selected ? Typeface.BOLD : Typeface.NORMAL);
        }
    }

    private void centerGroup(View view) {
        binding.groupScroll.post(() -> binding.groupScroll.smoothScrollTo(Math.max(0, view.getLeft() + view.getWidth() / 2 - binding.groupScroll.getWidth() / 2), 0));
    }

    private void filter() {
        adapter.filter(selectedGroup, binding.keyword.getText().toString());
    }

    @Override
    public void onTextClick(Site item) {
        // 两种眼睛状态下单击都切换站点（用户定版）：闭眼（block）态不再是点行切换屏蔽。
        if (listener != null) listener.setSite(item);
        dismiss();
    }

    @Override
    public void onSearchClick(int position, Site item) {
        item.setSearchable(!item.isSearchable()).save();
        adapter.notifyItemChanged(position);
    }

    @Override
    public void onChangeClick(int position, Site item) {
        item.setChangeable(!item.isChangeable()).save();
        adapter.notifyItemChanged(position);
    }

    @Override
    public boolean onTextLongClick(SiteAdapter.ViewHolder holder) {
        int position = holder.getBindingAdapterPosition();
        if (position == RecyclerView.NO_POSITION) return false;
        if (block) {
            // 屏蔽/解除屏蔽改长按（单击已让给切换站点）：这是全应用唯一的屏蔽切换入口，不能丢。
            SiteBlockSetting.toggle(adapter.getItems().get(position));
            filter();
            return true;
        }
        if (sortTouchHelper == null) return false;
        Util.hideKeyboard(binding.keyword);
        sortTouchHelper.startDrag(holder);
        return true;
    }

    @Override
    public boolean onSearchLongClick(Site item) {
        boolean result = !item.isSearchable();
        adapter.getItems().forEach(site -> site.setSearchable(result).save());
        adapter.notifyItemRangeChanged(0, adapter.getItemCount());
        return true;
    }

    @Override
    public boolean onChangeLongClick(Site item) {
        boolean result = !item.isChangeable();
        adapter.getItems().forEach(site -> site.setChangeable(result).save());
        adapter.notifyItemRangeChanged(0, adapter.getItemCount());
        return true;
    }

    @Override
    public void onStart() {
        super.onStart();
        if (adapter.getItemCount() == 0 && SiteBlockSetting.filter(VodConfig.get().getSites(), true).isEmpty()) dismiss();
        else configureWindow();
    }

    private void configureWindow() {
        if (getDialog() == null || getDialog().getWindow() == null) return;
        Window window = getDialog().getWindow();
        WindowManager.LayoutParams params = window.getAttributes();
        // 底部上弹片（用户定版）：全宽、屏高 2/3、贴底，与统一管理卡同高；列表吃满剩余高度，
        // 筛选/搜索时弹窗不再忽大忽小。
        params.width = ResUtil.getScreenWidth(requireContext());
        params.height = (int) (ResUtil.getScreenHeight(requireContext()) * 2f / 3f);
        params.gravity = Gravity.BOTTOM;
        params.windowAnimations = R.style.UmSheetAnimation;
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.clearFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM);
        window.getDecorView().setPadding(0, 0, 0, 0);
        window.setAttributes(params);
        window.setLayout(params.width, params.height);
        if (binding != null) {
            ViewGroup.LayoutParams lp = binding.getRoot().getLayoutParams();
            if (lp == null) lp = new ViewGroup.LayoutParams(params.width, params.height);
            lp.width = params.width;
            lp.height = params.height;
            binding.getRoot().setLayoutParams(lp);
        }
    }
}
