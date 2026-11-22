package com.fongmi.android.tv.ui.dialog;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.graphics.Rect;
import android.view.View;
import android.widget.TextView;
import android.view.ViewGroup;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.AppCompatImageView;
import androidx.appcompat.widget.LinearLayoutCompat;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.RecyclerView;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.R;
import com.fongmi.android.tv.api.CatSource;
import com.fongmi.android.tv.api.config.VodConfig;
import com.fongmi.android.tv.bean.Config;
import com.fongmi.android.tv.databinding.AdapterBulletCellBinding;
import com.fongmi.android.tv.databinding.DialogInterfaceCardBinding;
import com.fongmi.android.tv.databinding.DialogInterfaceCodeBinding;
import com.fongmi.android.tv.impl.Callback;
import com.fongmi.android.tv.ui.theme.ThemeEngine;
import com.fongmi.android.tv.utils.FileChooser;
import com.fongmi.android.tv.utils.LocalScriptSource;
import com.fongmi.android.tv.utils.Notify;
import com.fongmi.android.tv.utils.ResUtil;
import com.fongmi.android.tv.utils.localize.InterfaceParser;
import com.fongmi.android.tv.utils.localize.InterfaceRegistry;
import com.fongmi.android.tv.utils.localize.LocalizeEngine;
import com.fongmi.android.tv.utils.localize.LocalizeFiles;
import com.github.catvod.utils.Task;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 接口管理卡（统一管理卡卡1）：布局与操作全套照原版脚本管理——标题行（标题 /
 * 批量本地化 / 关闭）、来源动作行、地址行、分类行、工具行、左右双列。
 * 双列即两区：左列启用区 = 上线（在 Config 名册），右列停用区 = 下线（仅名册
 * 保留）；工具行 全/反 按列选择、↑↓ 在各列可见序列内一步交换（次序即时写回
 * 名册）、⇄ 两列所选互换分区。排序与分区都落名册（可见即可得）。
 * 来源行是添加动作：+本地包选本地 json 登记（名称 = 文件名）、+在线接口走添加
 * 弹窗（单仓/多仓/猫源）、+本地脚本跳脚本管理卡。分类是过滤：全部 / 脚本 /
 * 本地源 / 影视源 / 猫源，种类按来源实时判定、本地源按本地化包与地址形态判定。
 * 单击条目 = 设焦点（地址行同步 + 焦点经宿主带给其它卡）并弹菜单：站点管理
 * （脚本类跳脚本卡、猫源不出、其余跳站点管理卡）/ 设为当前 / 分享接口（复制
 * 地址）/ 删除接口（真注销 + 删本地化包，删当前接口先切换）/ 转停用区或启用区
 * / 查看代码（整份配置：本地文件可编辑保存，在线只看）。
 */
public final class InterfaceManageCardFragment extends Fragment {

    private static final String[] CATS = {"all", "script", "local", "vod", "cat"};

    private DialogInterfaceCardBinding binding;
    private final List<InterfaceRegistry.Entry> entries = new ArrayList<>();
    private final Set<String> keepSel = new LinkedHashSet<>();
    private final Set<String> bacSel = new LinkedHashSet<>();
    private final List<MaterialButton> catChips = new ArrayList<>();
    private Map<String, LocalizeEngine.PackageInfo> packages = new HashMap<>();
    private final Map<String, LocalizeEngine.PackageInfo> packagesByFile = new HashMap<>();
    private String cat = "all";
    private String focusUrl;
    private NameAdapter adapter;
    private boolean zoneWork = true;
    private MaterialButton zoneWorkBtn;
    private MaterialButton zoneBinBtn;
    private MaterialButton upBtn;
    private MaterialButton downBtn;
    private MaterialButton delBtn;
    private MaterialButton dropBtn;

    private final ActivityResultLauncher<Intent> fileLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() != Activity.RESULT_OK || result.getData() == null
                        || result.getData().getData() == null) return;
                onLocalFilePicked(FileChooser.getPathFromUri(result.getData().getData()));
            });

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        binding = DialogInterfaceCardBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        adapter = new NameAdapter();
        binding.grid.setItemAnimator(null);
        binding.grid.setAdapter(adapter);
        binding.grid.addItemDecoration(new RecyclerView.ItemDecoration() {
            @Override
            public void getItemOffsets(@NonNull Rect outRect, @NonNull View view, @NonNull RecyclerView parent, @NonNull RecyclerView.State state) {
                int pos = parent.getChildAdapterPosition(view);
                if (pos < 0) return;
                outRect.left = pos % 2 == 0 ? 0 : dp(4);
                outRect.right = pos % 2 == 0 ? dp(4) : 0;
                outRect.top = pos < 2 ? 0 : dp(8);
            }
        });
        buildRows();
        initEvent();
        reload();
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden && binding != null) reload();
    }

    // ---------------------------------------------------------------- 数据与判定

    private void reload() {
        entries.clear();
        entries.addAll(InterfaceRegistry.load());
        packages = LocalizeEngine.scanPackages();
        packagesByFile.clear();
        for (LocalizeEngine.PackageInfo info : packages.values())
            if (info.jsonFile != null) packagesByFile.put(info.jsonFile.getAbsolutePath(), info);
        Set<String> alive = new LinkedHashSet<>();
        for (InterfaceRegistry.Entry e : entries) alive.add(e.url);
        keepSel.retainAll(alive);
        bacSel.retainAll(alive);
        if (focusUrl == null || !alive.contains(focusUrl)) {
            focusUrl = null;
            for (InterfaceRegistry.Entry e : entries) if (e.reg) {
                focusUrl = e.url;
                break;
            }
            if (focusUrl == null && !entries.isEmpty()) focusUrl = entries.get(0).url;
        }
        render();
    }

    private boolean isLocal(InterfaceRegistry.Entry e) {
        return LocalizeEngine.isLocalUrl(e.url) || packages.containsKey(e.url);
    }

    private boolean isScript(InterfaceRegistry.Entry e) {
        return LocalScriptSource.isStoreUrl(e.url);
    }

    private boolean isCat(InterfaceRegistry.Entry e) {
        return !isScript(e) && CatSource.isBundle(e.url);
    }

    private boolean catVisible(InterfaceRegistry.Entry e) {
        switch (cat) {
            case "script":
                return isScript(e);
            case "local":
                return isLocal(e);
            case "vod":
                // 影视源口径 = 在线影视接口：按地址判本地——本地包/本地文件条目只归「本地源」；
                // 远程接口本地化过仍是在线接口（同批量口径：远程已本地化仍是远程），照常进影视源，
                // 同时被「本地源」按已本地化归纳（分类是过滤不是分区，两边都出现是对的）
                return !LocalizeEngine.isLocalUrl(e.url) && !isScript(e) && !isCat(e);
            case "cat":
                return !LocalizeEngine.isLocalUrl(e.url) && isCat(e);
            default:
                return true;
        }
    }

    private List<InterfaceRegistry.Entry> zoneList(boolean keep) {
        List<InterfaceRegistry.Entry> out = new ArrayList<>();
        for (InterfaceRegistry.Entry e : entries) if (e.reg == keep && catVisible(e)) out.add(e);
        return out;
    }

    private InterfaceRegistry.Entry focusEntry() {
        for (InterfaceRegistry.Entry e : entries) if (e.url.equals(focusUrl)) return e;
        return null;
    }

    private InterfaceRegistry.Entry byUrl(String url) {
        for (InterfaceRegistry.Entry e : entries) if (e.url.equals(url)) return e;
        return null;
    }

    private void render() {
        if (binding == null) return;
        adapter.setItems(zoneList(zoneWork), zoneWork);
        renderZoneTabs();
        binding.grid.post(this::applyPad);
        InterfaceRegistry.Entry focus = focusEntry();
        binding.summary.setText(focus == null ? getString(R.string.um_empty) : LocalizeEngine.displayUrl(focus.url));
        for (int i = 0; i < catChips.size(); i++) applyChip(catChips.get(i), CATS[i].equals(cat));
        if (focusUrl != null) {
            UnifiedManageDialog shell = UnifiedManageDialog.find(requireActivity());
            if (shell != null) shell.setFocusUrl(focusUrl);
        }
    }

    // ---------------------------------------------------------------- 顶部行构建（照脚本管理）

    private void buildRows() {
        MaterialButton addLocal = makeChip(getString(R.string.um_add_local_pkg), false, false);
        addLocal.setCheckable(false);
        addLocal.setOnClickListener(v -> FileChooser.from(fileLauncher).show());
        binding.sourceRow.addView(addLocal);
        MaterialButton addOnline = makeChip(getString(R.string.um_add_online), false, false);
        addOnline.setCheckable(false);
        addOnline.setOnClickListener(v -> InterfaceAddDialog.show(requireActivity(), this::reload));
        binding.sourceRow.addView(addOnline);
        MaterialButton jumpScript = makeChip(getString(R.string.um_add_script), false, false);
        jumpScript.setCheckable(false);
        jumpScript.setOnClickListener(v -> {
            UnifiedManageDialog shell = UnifiedManageDialog.find(requireActivity());
            if (shell != null) shell.switchTo(UnifiedManageDialog.CARD_SCRIPT);
        });
        binding.sourceRow.addView(jumpScript);

        String[] labels = {getString(R.string.script_all), getString(R.string.um_cat_script),
                getString(R.string.um_cat_local), getString(R.string.um_cat_vod),
                getString(R.string.um_cat_cat)};
        for (int i = 0; i < CATS.length; i++) {
            MaterialButton chip = makeChip(labels[i], i == 0, true);
            String value = CATS[i];
            chip.setOnClickListener(v -> {
                cat = value;
                render();
            });
            chip.setTextSize(11);
            chip.setPadding(dp(3), dp(6), dp(3), dp(6));
            catChips.add(chip);
            binding.filterRow.addView(chip);
        }

        equalizeRow(binding.sourceRow);
        naturalRow(binding.filterRow);

        // 工具行（用户定版：一行七钮等权均分）：启用区｜全｜上移｜交换｜下移｜反｜停用区——间距统一、恒在屏内不变形
        // 文字钮照上方 chip 行样式（makeChip），图标钮同套色表加圆角；两端区切换钮以 checked 标当前区。
        zoneWorkBtn = makeChip(getString(R.string.um_load_work), zoneWork, false);
        zoneWorkBtn.setOnClickListener(v -> switchZone(true));
        binding.actionRow.addView(zoneWorkBtn);
        MaterialButton selectAllBtn = makeChip(getString(R.string.um_select_all), false, false);
        selectAllBtn.setCheckable(false);
        selectAllBtn.setOnClickListener(v -> onSelect(0));
        binding.actionRow.addView(selectAllBtn);
        upBtn = makeToolIcon(R.drawable.ic_player_button_up, v -> reorder(true), 0);
        binding.actionRow.addView(upBtn);
        // 删/弃只在停用区显示（P-36）：停用区里排序无意义，↑↓ 让位给批量删（真删）/弃（仅注销）
        delBtn = makeChip(getString(R.string.um_batch_del), false, false);
        delBtn.setCheckable(false);
        delBtn.setOnClickListener(v -> batchDeleteBin());
        binding.actionRow.addView(delBtn);
        binding.actionRow.addView(makeToolIcon(R.drawable.ic_script_swap, v -> swapZones(), 0));
        downBtn = makeToolIcon(R.drawable.ic_player_button_down, v -> reorder(false), 0);
        binding.actionRow.addView(downBtn);
        dropBtn = makeChip(getString(R.string.um_batch_drop), false, false);
        dropBtn.setCheckable(false);
        dropBtn.setOnClickListener(v -> batchDiscardBin());
        binding.actionRow.addView(dropBtn);
        MaterialButton invertBtn = makeChip(getString(R.string.um_invert_sel), false, false);
        invertBtn.setCheckable(false);
        invertBtn.setOnClickListener(v -> onSelect(1));
        binding.actionRow.addView(invertBtn);
        zoneBinBtn = makeChip(getString(R.string.um_enter_bin), !zoneWork, false);
        zoneBinBtn.setOnClickListener(v -> switchZone(false));
        binding.actionRow.addView(zoneBinBtn);
        equalizeRow(binding.actionRow);
    }

    /** 等权均分一行：每钮 0dp+weight=1、间距统一 6dp（首钮无左距）——任意屏宽恰好铺满，不溢出不变形。 */
/** 自然宽一行（P-38）：chips 按文字本宽排布、统一 6dp 间距，外层横向滚动——不压缩文字。 */
    private void naturalRow(LinearLayoutCompat row) {
        for (int i = 0; i < row.getChildCount(); i++) {
            View child = row.getChildAt(i);
            ViewGroup.LayoutParams raw = child.getLayoutParams();
            int height = raw != null ? raw.height : ViewGroup.LayoutParams.WRAP_CONTENT;
            LinearLayoutCompat.LayoutParams lp = new LinearLayoutCompat.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, height);
            lp.setMarginStart(i == 0 ? 0 : dp(6));
            child.setLayoutParams(lp);
        }
    }

    private void equalizeRow(LinearLayoutCompat row) {
        // 一行铺满 + 间距统一的前提下，宽度按内容比例分（P-34）：P-23 的等权均分把
        // 「启用区/停用区」这类长标签挤到只剩「工…/回…」、来源行「+在线接口」也被截。
        // 权重 = 文字长度（图标钮/无字钮 1.2，上限 8），长标签拿大份、短钮不浪费。
        for (int i = 0; i < row.getChildCount(); i++) {
            View child = row.getChildAt(i);
            ViewGroup.LayoutParams raw = child.getLayoutParams();
            int height = raw != null ? raw.height : ViewGroup.LayoutParams.WRAP_CONTENT;
            float weight = 1.2f;
            if (child instanceof android.widget.TextView) {
                CharSequence text = ((android.widget.TextView) child).getText();
                if (text != null && text.length() > 0) weight = Math.min(8f, Math.max(1.2f, text.length()));
                ((android.widget.TextView) child).setMaxWidth(Integer.MAX_VALUE);
            }
            child.setMinimumWidth(0);
            LinearLayoutCompat.LayoutParams lp = new LinearLayoutCompat.LayoutParams(0, height, weight);
            lp.setMarginStart(i == 0 ? 0 : dp(6));
            child.setLayoutParams(lp);
        }
    }

    private void initEvent() {
        binding.closeBtn.setOnClickListener(v -> {
            UnifiedManageDialog shell = UnifiedManageDialog.find(requireActivity());
            if (shell != null) shell.dismiss();
        });
        binding.batchBtn.setOnClickListener(v -> InterfaceBatchDialog.show(requireActivity(), this::reload));
    }

    /** 区切换（工具行两端文字钮）：切当前显示区；已在该区时只回正钮态（chip 自身会翻转 checked）。 */
    private void switchZone(boolean work) {
        if (zoneWork != work) {
            zoneWork = work;
            render();
        }
        renderZoneTabs();
    }

    private void renderZoneTabs() {
        if (zoneWorkBtn == null || zoneBinBtn == null) return;
        zoneWorkBtn.setChecked(zoneWork);
        zoneBinBtn.setChecked(!zoneWork);
        // 启用区看 ↑↓（排序有用）、停用区看 删/弃（P-36）：两组钮互斥显隐，⇄/全/反 不变
        if (upBtn != null) upBtn.setVisibility(zoneWork ? View.VISIBLE : View.GONE);
        if (downBtn != null) downBtn.setVisibility(zoneWork ? View.VISIBLE : View.GONE);
        if (delBtn != null) delBtn.setVisibility(zoneWork ? View.GONE : View.VISIBLE);
        if (dropBtn != null) dropBtn.setVisibility(zoneWork ? View.GONE : View.VISIBLE);
    }

    /** 圈钮：与文字钮同套 chip 色表（底/描边），30dp 圆角成圈，图标居中。 */
    private MaterialButton makeToolIcon(int iconRes, View.OnClickListener click, int gapDp) {
        MaterialButton view = new MaterialButton(requireContext(), null,
                com.google.android.material.R.attr.materialButtonOutlinedStyle);
        view.setIcon(ContextCompat.getDrawable(requireContext(), iconRes));
        view.setIconSize(dp(14));
        view.setIconPadding(0);
        // 图标居中（P-37）：默认 ICON_GRAVITY_START 会把无文字钮的图标贴在左边，
        // TEXT_START 让图标+文字成组居中，无文字时即图标本身居中
        view.setIconGravity(MaterialButton.ICON_GRAVITY_TEXT_START);
        view.setIconTint(ContextCompat.getColorStateList(requireContext(), R.color.dialog_text_button));
        view.setText("");
        view.setSingleLine(true);
        view.setMinWidth(0);
        view.setMinHeight(0);
        view.setMinimumWidth(0);
        view.setMinimumHeight(0);
        view.setInsetTop(0);
        view.setInsetBottom(0);
        view.setPadding(0, 0, 0, 0);
        view.setCornerRadius(dp(15));
        view.setBackgroundTintList(ContextCompat.getColorStateList(requireContext(), R.color.dialog_toggle_button_bg));
        view.setStrokeColor(ContextCompat.getColorStateList(requireContext(), R.color.dialog_outlined_button_stroke));
        view.setOnClickListener(click);
        LinearLayoutCompat.LayoutParams lp = new LinearLayoutCompat.LayoutParams(dp(30), dp(30));
        lp.setMarginStart(dp(gapDp));
        view.setLayoutParams(lp);
        return view;
    }

    /** 空位格填充：按格区高度补足虚线子弹头占位，空白区域保留格子阵列。 */
    private void applyPad() {
        if (binding == null || adapter == null) return;
        int h = binding.grid.getHeight();
        if (h <= 0) return;
        int rows = Math.max(1, (h + dp(8)) / dp(55));
        adapter.setPad(Math.max(0, rows * 2 - adapter.itemCount()));
    }

    /** 段标签：13sp、宽度自适应（照脚本管理）。 */
    private void addLabel(LinearLayoutCompat row, int text, int gapDp) {
        android.widget.TextView view = new android.widget.TextView(requireContext());
        view.setText(text);
        view.setSingleLine(true);
        view.setGravity(Gravity.CENTER);
        view.setTextSize(13);
        view.setTextColor(ContextCompat.getColor(requireContext(), R.color.dialog_outlined_button_text));
        LinearLayoutCompat.LayoutParams lp = new LinearLayoutCompat.LayoutParams(
                LinearLayoutCompat.LayoutParams.WRAP_CONTENT, dp(24));
        lp.setMarginStart(dp(gapDp));
        row.addView(view, lp);
    }

    /** chip 样式照脚本管理：OutlinedButton + dialog_toggle 色表。 */
    private MaterialButton makeChip(String text, boolean selected, boolean fill) {
        MaterialButton view = new MaterialButton(requireContext(), null,
                com.google.android.material.R.attr.materialButtonOutlinedStyle);
        view.setText(text);
        view.setSingleLine(true);
        view.setEllipsize(TextUtils.TruncateAt.END);
        view.setGravity(Gravity.CENTER);
        view.setAllCaps(false);
        view.setMinWidth(0);
        view.setMinHeight(0);
        view.setMinimumWidth(0);
        view.setMinimumHeight(0);
        view.setInsetTop(0);
        view.setInsetBottom(0);
        view.setPadding(dp(6), dp(7), dp(6), dp(7));
        view.setCheckable(true);
        view.setTextColor(ContextCompat.getColorStateList(requireContext(), R.color.dialog_toggle_button_text));
        view.setBackgroundTintList(ContextCompat.getColorStateList(requireContext(), R.color.dialog_toggle_button_bg));
        view.setStrokeColor(ContextCompat.getColorStateList(requireContext(), R.color.dialog_outlined_button_stroke));
        applyChip(view, selected);
        LinearLayoutCompat.LayoutParams lp = fill
                ? new LinearLayoutCompat.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                : new LinearLayoutCompat.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginStart(dp(4));
        view.setLayoutParams(lp);
        return view;
    }

    private void applyChip(MaterialButton view, boolean selected) {
        view.setChecked(selected);
    }

    private int dp(int value) {
        return ResUtil.dp2px(value);
    }

    // ---------------------------------------------------------------- 工具行操作

    private void onSelect(int idx) {
        List<InterfaceRegistry.Entry> list = zoneList(zoneWork);
        Set<String> target = zoneWork ? keepSel : bacSel;
        boolean invert = idx == 1;
        Set<String> keys = new LinkedHashSet<>();
        for (InterfaceRegistry.Entry e : list) keys.add(e.url);
        if (invert) {
            Set<String> next = new LinkedHashSet<>(keys);
            next.removeAll(target);
            target.clear();
            target.addAll(next);
        } else {
            target.clear();
            target.addAll(keys);
        }
        adapter.notifyDataSetChanged();
    }

    /** ⇄ 两列所选互换分区：整批一次读一次写、后台执行（InterfaceRegistry.swapOnline，P-37）——
     *  旧逐条 setOnline 在主线程做几十次整表读写，当前接口被下线时还反复整包加载，严重卡顿。 */
    private void swapZones() {
        if (keepSel.isEmpty() && bacSel.isEmpty()) return;
        final Set<String> toOnline = new LinkedHashSet<>(bacSel);
        final Set<String> toOffline = new LinkedHashSet<>(keepSel);
        keepSel.clear();
        bacSel.clear();
        Task.execute(() -> {
            InterfaceRegistry.swapOnline(toOnline, toOffline);
            App.post(() -> {
                if (isAdded()) reload();
            });
        });
    }

    /** ↑↓ 当前显示区所选在其可见序列内一步交换，整表次序即时写回名册。 */
    private void reorder(boolean up) {
        if (reorderZone(zoneWork, up)) {
            InterfaceRegistry.saveOrder(entries);
            render();
        }
    }

    private boolean reorderZone(boolean keep, boolean up) {
        List<InterfaceRegistry.Entry> seq = zoneList(keep);
        Set<String> sel = keep ? keepSel : bacSel;
        if (seq.size() < 2 || sel.isEmpty()) return false;
        boolean moved = false;
        if (up) {
            for (int i = 1; i < seq.size(); i++) {
                if (sel.contains(seq.get(i).url) && !sel.contains(seq.get(i - 1).url)) {
                    InterfaceRegistry.Entry t = seq.get(i);
                    seq.set(i, seq.get(i - 1));
                    seq.set(i - 1, t);
                    moved = true;
                }
            }
        } else {
            for (int i = seq.size() - 2; i >= 0; i--) {
                if (sel.contains(seq.get(i).url) && !sel.contains(seq.get(i + 1).url)) {
                    InterfaceRegistry.Entry t = seq.get(i);
                    seq.set(i, seq.get(i + 1));
                    seq.set(i + 1, t);
                    moved = true;
                }
            }
        }
        if (!moved) return false;
        Set<String> members = new LinkedHashSet<>();
        for (InterfaceRegistry.Entry e : zoneList(keep)) members.add(e.url);
        int p = 0;
        for (int i = 0; i < entries.size(); i++)
            if (members.contains(entries.get(i).url)) entries.set(i, seq.get(p++));
        return true;
    }

    // ---------------------------------------------------------------- 条目菜单

    /** 单击只做选择并同步地址行；菜单走长按（菜单里已有复制地址，不再占用长按）。 */
    private void onItemClick(InterfaceRegistry.Entry e) {
        focusUrl = e.url;
        Set<String> sel = e.reg ? keepSel : bacSel;
        if (!sel.remove(e.url)) sel.add(e.url);
        render();
    }

    private void showEntryMenu(InterfaceRegistry.Entry e) {
        List<String> labels = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        UnifiedManageDialog shell = UnifiedManageDialog.find(requireActivity());
        if (!isCat(e)) {
            labels.add(getString(R.string.um_menu_sites));
            actions.add(() -> {
                if (shell == null) return;
                shell.setFocusUrl(e.url);
                // 脚本类接口：落站点管理卡的同时给脚本卡也写好文件夹定位，两卡同时就位
                if (isScript(e)) shell.setScriptFocusDir(LocalScriptSource.dirOfUrl(e.url));
                shell.switchTo(UnifiedManageDialog.CARD_LOCALIZE);
            });
        }
        if (!e.url.equals(VodConfig.getUrl())) {
            labels.add(getString(R.string.um_menu_current));
            actions.add(() -> setCurrent(e));
        }
        labels.add(getString(R.string.um_menu_share));
        actions.add(() -> copy(e.url));
        labels.add(getString(R.string.um_menu_delete));
        actions.add(() -> {
            List<InterfaceRegistry.Entry> one = new ArrayList<>();
            one.add(e);
            confirmDelete(one);
        });
        labels.add(getString(e.reg ? R.string.um_menu_to_rec : R.string.um_menu_to_work));
        actions.add(() -> {
            InterfaceRegistry.setOnline(e, !e.reg);
            reload();
        });
        labels.add(getString(R.string.um_menu_code));
        actions.add(() -> openConfigCode(e));
        androidx.appcompat.app.AlertDialog menu = new MaterialAlertDialogBuilder(requireActivity(), ThemeEngine.dialogOverlayRes())
                .setTitle(e.name)
                .setItems(labels.toArray(new CharSequence[0]), (d, which) -> actions.get(which).run())
                .create();
        menu.show();
        LightDialog.apply(menu);
    }

    /** 设为当前：上线（如在停用区）+ 加载该接口 + 关卡回首页。 */
    private void setCurrent(InterfaceRegistry.Entry e) {
        if (!e.reg) InterfaceRegistry.setOnline(e, true);
        VodConfig.load(Config.find(e.url, e.name, 0), new Callback());
        Notify.show(getString(R.string.um_switched, e.name));
        UnifiedManageDialog shell = UnifiedManageDialog.find(requireActivity());
        if (shell != null) shell.dismiss();
    }

    // ---------------------------------------------------------------- 删除接口（真注销）

    private void confirmDelete(List<InterfaceRegistry.Entry> targets) {
        if (targets.isEmpty()) return;
        androidx.appcompat.app.AlertDialog dialog = new MaterialAlertDialogBuilder(requireActivity(), ThemeEngine.dialogOverlayRes())
                .setTitle(R.string.um_delete)
                .setMessage(R.string.um_delete_confirm)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.um_delete, (d, w) -> deleteEntries(targets))
                .create();
        dialog.show();
        LightDialog.apply(dialog);
    }

    /** 目标里含当前接口时先切到下一个不在目标内的上线接口，避免当前指向悬空（删/弃共用）。 */
    private void switchAwayIfCurrent(List<InterfaceRegistry.Entry> targets) {
        String current = VodConfig.getUrl();
        boolean hit = false;
        for (InterfaceRegistry.Entry e : targets) if (e.url.equals(current)) { hit = true; break; }
        if (!hit) return;
        for (InterfaceRegistry.Entry next : entries) {
            if (next.reg && !targets.contains(next)) {
                VodConfig.load(Config.find(next.url, next.name, 0), new Callback());
                break;
            }
        }
    }

    private void deleteEntries(List<InterfaceRegistry.Entry> targets) {
        // 整批后台执行 + 名册一次读一次写（removeAll，P-37）：几十个条目逐条删同样会卡
        // 提示语先取好：后台完成时用户可能已关卡，detach 后 getString 会抛异常（P-41）
        final String doneMsg = getString(R.string.um_deleted, targets.size());
        Task.execute(() -> {
        switchAwayIfCurrent(targets);
        for (InterfaceRegistry.Entry e : targets) {
            // 真删本地文件：有本地化包删整包（按源地址或按包内 json 路径反查）；接口本身是
            // 本地 json 文件的删该文件；脚本仓地址是合成地址、不动脚本扫描.json（P-36 补齐）
            LocalizeEngine.PackageInfo info = packages.get(e.url);
            File local = LocalizeEngine.localFile(e.url);
            if (info == null && local != null) info = packagesByFile.get(local.getAbsolutePath());
            if (info != null && info.dir != null) deleteTree(info.dir);
            else if (local != null && local.isFile() && !LocalScriptSource.isStoreUrl(e.url)) local.delete();
        }
        InterfaceRegistry.removeAll(targets);
        App.post(() -> {
            if (!isAdded()) return;
            for (InterfaceRegistry.Entry e : targets) {
                keepSel.remove(e.url);
                bacSel.remove(e.url);
                if (e.url.equals(focusUrl)) focusUrl = null;
            }
            Notify.show(doneMsg);
            reload();
        });
        });
    }

    // ---------------------------------------------------------------- 停用区批量 删 / 弃（P-36）

    private List<InterfaceRegistry.Entry> selectedEntries(Set<String> sel) {
        List<InterfaceRegistry.Entry> out = new ArrayList<>();
        for (InterfaceRegistry.Entry e : entries) if (sel.contains(e.url)) out.add(e);
        return out;
    }

    private void batchDeleteBin() {
        List<InterfaceRegistry.Entry> targets = selectedEntries(bacSel);
        if (targets.isEmpty()) {
            Notify.show(R.string.um_select_first);
            return;
        }
        confirmDelete(targets);
    }

    private void batchDiscardBin() {
        List<InterfaceRegistry.Entry> targets = selectedEntries(bacSel);
        if (targets.isEmpty()) {
            Notify.show(R.string.um_select_first);
            return;
        }
        confirmDiscard(targets);
    }

    /** 弃：只注销注册，不删除任何文件（本地化包、本地 json 原样保留，之后可重新添加）。 */
    private void confirmDiscard(List<InterfaceRegistry.Entry> targets) {
        if (targets.isEmpty()) return;
        androidx.appcompat.app.AlertDialog dialog = new MaterialAlertDialogBuilder(requireActivity(), ThemeEngine.dialogOverlayRes())
                .setTitle(R.string.um_discard)
                .setMessage(R.string.um_discard_confirm)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.um_batch_drop, (d, w) -> discardEntries(targets))
                .create();
        dialog.show();
        LightDialog.apply(dialog);
    }

    private void discardEntries(List<InterfaceRegistry.Entry> targets) {
        final String doneMsg = getString(R.string.um_discarded, targets.size());
        Task.execute(() -> {
            switchAwayIfCurrent(targets);
            InterfaceRegistry.removeAll(targets);
            App.post(() -> {
                if (!isAdded()) return;
                for (InterfaceRegistry.Entry e : targets) {
                    keepSel.remove(e.url);
                    bacSel.remove(e.url);
                    if (e.url.equals(focusUrl)) focusUrl = null;
                }
                Notify.show(doneMsg);
                reload();
            });
        });
    }

    private static void deleteTree(File file) {
        if (file == null || !file.exists()) return;
        File[] children = file.listFiles();
        if (children != null) for (File child : children) deleteTree(child);
        file.delete();
    }

    // ---------------------------------------------------------------- 查看代码（整份配置）

    /** 本地文件可编辑保存；在线接口拉取远程原文只看（改了也会被源更新覆盖）。 */
    private void openConfigCode(InterfaceRegistry.Entry e) {
        File file = LocalizeEngine.localFile(e.url);
        boolean editable = file != null && file.exists();
        Task.execute(() -> {
            String text;
            try {
                text = editable ? LocalizeFiles.read(file) : InterfaceParser.fetchText(e.url);
            } catch (Exception ex) {
                App.post(() -> Notify.show(R.string.um_code_load_failed));
                return;
            }
            String content = text == null ? "" : text;
            App.post(() -> {
                if (binding != null) showConfigCode(e, file, content, editable);
            });
        });
    }

    private void showConfigCode(InterfaceRegistry.Entry e, File file, String text, boolean editable) {
        DialogInterfaceCodeBinding code = DialogInterfaceCodeBinding.inflate(getLayoutInflater());
        code.title.setText(e.name + " · " + getString(R.string.iface_code));
        LightDialog.fitCodeArea(code.code);
        // 整份配置多为单行紧凑 JSON：能解析就先格式化再显示（保存写回格式化文本，语义不变）
        String pretty = text;
        try {
            pretty = new JSONObject(text).toString(2);
        } catch (Exception ignored) {
        }
        code.code.setText(pretty);
        code.code.setEnabled(editable);
        code.positive.setVisibility(editable ? View.VISIBLE : View.GONE);
        androidx.appcompat.app.AlertDialog dialog = new MaterialAlertDialogBuilder(requireActivity(), ThemeEngine.dialogOverlayRes())
                .setView(code.getRoot())
                .create();
        code.negative.setOnClickListener(v -> dialog.dismiss());
        code.positive.setOnClickListener(v -> {
            String content = code.code.getText() == null ? "" : code.code.getText().toString();
            try {
                new JSONObject(content);
            } catch (Exception ex) {
                Notify.show(R.string.iface_code_invalid);
                return;
            }
            LocalizeFiles.write(file, content);
            dialog.dismiss();
            if (e.url.equals(VodConfig.getUrl())) {
                UnifiedManageDialog shell = UnifiedManageDialog.find(requireActivity());
                if (shell != null) shell.markHomeChanged();
                VodConfig.load(Config.find(e.url, 0), new Callback());
                Notify.show(R.string.iface_reloaded);
            } else {
                Notify.show(R.string.iface_saved);
            }
        });
        dialog.show();
    }

    // ---------------------------------------------------------------- 添加本地包

    private void onLocalFilePicked(String path) {
        if (TextUtils.isEmpty(path) || !new File(path).exists()) {
            Notify.show(R.string.um_file_invalid);
            return;
        }
        String name = new File(path).getName();
        if (name.toLowerCase().endsWith(".json")) name = name.substring(0, name.length() - 5);
        InterfaceRegistry.Entry e = InterfaceRegistry.find(path);
        if (e == null) e = InterfaceRegistry.add(name, path);
        if (e != null && !e.reg) InterfaceRegistry.setOnline(e, true);
        focusUrl = path;
        Notify.show(getString(R.string.um_added, name));
        reload();
    }

    private void copy(String text) {
        ClipboardManager cm = (ClipboardManager) requireContext().getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("url", text));
        Notify.show(R.string.um_share_copied);
    }

    // ---------------------------------------------------------------- 列表

    private class NameAdapter extends RecyclerView.Adapter<NameAdapter.Holder> {

        private boolean keep;
        private int pad;
        private List<InterfaceRegistry.Entry> items = new ArrayList<>();

        void setItems(List<InterfaceRegistry.Entry> list, boolean keepZone) {
            items = list;
            keep = keepZone;
            notifyDataSetChanged();
        }

        void setPad(int pad) {
            if (this.pad == pad) return;
            this.pad = pad;
            notifyDataSetChanged();
        }

        int itemCount() {
            return items.size();
        }

        @Override
        public int getItemViewType(int position) {
            return position < items.size() ? 0 : 1;
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new Holder(AdapterBulletCellBinding.inflate(getLayoutInflater(), parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull Holder holder, int position) {
            AdapterBulletCellBinding b = holder.binding;
            boolean right = position % 2 == 1;
            b.getRoot().setLayoutDirection(right ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
            if (getItemViewType(position) == 1) {
                b.getRoot().setBackgroundResource(right ? R.drawable.shape_bullet_cell_empty_right : R.drawable.shape_bullet_cell_empty_left);
                b.getRoot().setSelected(false);
                b.getRoot().setActivated(false);
                b.getRoot().setOnClickListener(null);
                b.getRoot().setOnLongClickListener(null);
                b.cap.setVisibility(View.GONE);
                b.name.setVisibility(View.GONE);
                return;
            }
            InterfaceRegistry.Entry e = items.get(position);
            b.getRoot().setBackgroundResource(right ? R.drawable.selector_bullet_cell_right : R.drawable.selector_bullet_cell_left);
            b.getRoot().setSelected((keep ? keepSel : bacSel).contains(e.url));
            b.getRoot().setActivated(e.url.equals(focusUrl));
            b.cap.setVisibility(View.VISIBLE);
            b.name.setVisibility(View.VISIBLE);
            b.name.setGravity(right ? Gravity.RIGHT : Gravity.LEFT);
            b.name.setText(e.name);
            b.getRoot().setOnClickListener(v -> onItemClick(e));
            b.getRoot().setOnLongClickListener(v -> {
                focusUrl = e.url;
                render();
                showEntryMenu(e);
                return true;
            });
        }

        @Override
        public int getItemCount() {
            return items.size() + pad;
        }

        class Holder extends RecyclerView.ViewHolder {
            final AdapterBulletCellBinding binding;

            Holder(AdapterBulletCellBinding binding) {
                super(binding.getRoot());
                this.binding = binding;
            }
        }
    }
}
