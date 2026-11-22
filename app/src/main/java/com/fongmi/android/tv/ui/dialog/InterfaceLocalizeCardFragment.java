package com.fongmi.android.tv.ui.dialog;

import android.app.Activity;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.TextView;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.AppCompatImageView;
import androidx.appcompat.widget.LinearLayoutCompat;
import androidx.core.content.ContextCompat;
import androidx.core.widget.ImageViewCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewbinding.ViewBinding;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.databinding.AdapterBulletCellBinding;
import com.fongmi.android.tv.databinding.DialogInterfaceCodeBinding;
import com.fongmi.android.tv.databinding.DialogInterfaceManageBinding;
import com.fongmi.android.tv.databinding.DialogInterfacePathBinding;
import com.fongmi.android.tv.ui.custom.CustomRecyclerView;
import com.fongmi.android.tv.ui.theme.ThemeEngine;
import com.fongmi.android.tv.utils.FileChooser;
import com.fongmi.android.tv.utils.LocalScriptSource;
import com.fongmi.android.tv.utils.Notify;
import com.fongmi.android.tv.utils.ResUtil;
import com.fongmi.android.tv.utils.localize.InterfaceParser;
import com.fongmi.android.tv.utils.localize.InterfaceRegistry;
import com.fongmi.android.tv.utils.localize.InterfaceWorkState;
import com.fongmi.android.tv.utils.localize.LocalizeEngine;
import com.fongmi.android.tv.utils.localize.LocalizeFiles;
import com.fongmi.android.tv.setting.Setting;
import com.fongmi.android.tv.ui.custom.SpaceItemDecoration;
import com.fongmi.android.tv.utils.localize.LocalizeSetting;
import com.fongmi.android.tv.api.config.VodConfig;
import com.fongmi.android.tv.bean.Config;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.impl.Callback;
import com.github.catvod.utils.Task;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 站点管理卡（统一管理卡的卡3）：只管一个接口——行1 标题 + 本地化/切换本地化
 * + 关闭；行2 +新增本地包 / +新增在线接口（仅单仓）/ 添加已注册接口 / 当前管理
 * 接口 chip；行3 地址；行4 分类 chips；行5 工具行与行6 左右双列（左启用区、
 * 右停用区）整体同脚本管理。spider/sites/lives 解析结果在两区之间管理，
 * 本地化以分区结果为准（产物带 sites_bac/lives_bac）。在线接口的工作状态
 * 只存会话内存（InterfaceWorkState 口径），本地包即时写回包内 JSON。
 */
public final class InterfaceLocalizeCardFragment extends Fragment {

    private DialogInterfaceManageBinding binding;
    private final List<InterfaceRegistry.Entry> entries = new ArrayList<>();
    private final Map<String, InterfaceParser.Parsed> parsedCache = new HashMap<>();
    private InterfaceRegistry.Entry focus;
    /** 候选队列（接口地址）：宿主队列 + 本会话手动添加，点名即焦点。 */
    private final List<String> candUrls = new ArrayList<>();
    private Set<String> beforeAddUrls;
    private InterfaceParser.Parsed parsed;
    private InterfaceWorkState workState;
    /** 本会话内被即时改写过的本地包地址（关卡时若正被使用则重载生效）。 */
    private String rewrittenPackageUrl;
    private final List<String> workIds = new ArrayList<>();
    private final List<String> recIds = new ArrayList<>();
    private final Set<String> selWork = new LinkedHashSet<>();
    private final Set<String> selRec = new LinkedHashSet<>();
    private String cat = "全部";
    private boolean loadingFocus;
    private boolean loadFailed;
    /** 隐藏期间被推迟的焦点加载（P-40）：只记待加载，进卡可见时才真正抓取解析。 */
    private boolean pendingLoad;
    private Map<String, LocalizeEngine.PackageInfo> packages = new HashMap<>();
    private ItemAdapter adapter;
    private boolean zoneWork = true;
    private MaterialButton zoneWorkBtn;
    private MaterialButton zoneBinBtn;
    private MaterialButton upBtn;
    private MaterialButton downBtn;
    private MaterialButton delBtn;
    private MaterialButton dropBtn;
    private String focusFragId;
    private MaterialButton managedChip;

    private final ActivityResultLauncher<Intent> fileLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() != Activity.RESULT_OK || result.getData() == null
                        || result.getData().getData() == null) return;
                onLocalFilePicked(FileChooser.getPathFromUri(result.getData().getData()));
            });

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        binding = DialogInterfaceManageBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        initView();
        initEvent();
    }

    /** 壳关闭时统一收尾（原「确定」语义）：保存焦点接口的工作状态；本地包已即时改写时，若当前正用该包则重载生效（同脚本管理口径）。 */
    public void commitOnClose() {
        persist();
        if (rewrittenPackageUrl == null) return;
        try {
            String current = VodConfig.getUrl();
            File a = LocalizeEngine.localFile(current);
            File b = LocalizeEngine.localFile(rewrittenPackageUrl);
            if (a != null && b != null && a.getAbsolutePath().equals(b.getAbsolutePath())) {
                UnifiedManageDialog shell = UnifiedManageDialog.find(requireActivity());
                if (shell != null) shell.markHomeChanged();
                VodConfig.load(Config.find(current, 0), new Callback());
                Notify.show(R.string.iface_reloaded);
            }
        } catch (Exception ignored) {
        }
    }

    @Override
    public void onDestroyView() {
        persist();
        super.onDestroyView();
    }

    private void initView() {
        adapter = new ItemAdapter();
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
        buildToolbar();
        buildSourceRow();
        entries.addAll(InterfaceRegistry.load());
        packages = LocalizeEngine.scanPackages();
        seedCandidates();
        InterfaceRegistry.Entry first = null;
        UnifiedManageDialog shell = UnifiedManageDialog.find(requireActivity());
        if (shell != null && shell.focusUrl() != null) first = entryOf(shell.focusUrl());
        if (first == null) first = firstCandidate();
        if (first == null && !entries.isEmpty()) first = entries.get(0);
        if (first != null) setFocus(first);
        else renderAll();
    }

    /** 工具行照脚本管理代码构建：单区操作——全/反与 ↑↓ 作用于当前显示区，启用区/停用区是页签，⇄ 跨区交换。 */
    private void buildToolbar() {
        // 工具行（用户定版：一行七钮等权均分）：启用区｜全｜上移｜交换｜下移｜反｜停用区——间距统一、恒在屏内不变形
        zoneWorkBtn = makeChip(getString(R.string.um_load_work), zoneWork, false);
        zoneWorkBtn.setOnClickListener(v -> switchZone(true));
        binding.actionRow.addView(zoneWorkBtn);
        MaterialButton selectAllBtn = makeChip(getString(R.string.um_select_all), false, false);
        selectAllBtn.setCheckable(false);
        selectAllBtn.setOnClickListener(v -> selectVisible(zoneWork, true));
        binding.actionRow.addView(selectAllBtn);
        upBtn = makeToolIcon(R.drawable.ic_player_button_up, v -> reorder(true), 0);
        binding.actionRow.addView(upBtn);
        // 删/弃只在停用区且管理的是本地接口时显示（P-36）：与单个「删除站点」同口径（仅本地、spider 除外）
        delBtn = makeChip(getString(R.string.um_batch_del), false, false);
        delBtn.setCheckable(false);
        delBtn.setOnClickListener(v -> batchDeleteBin());
        binding.actionRow.addView(delBtn);
        binding.actionRow.addView(makeToolIcon(R.drawable.ic_script_swap, v -> swap(), 0));
        downBtn = makeToolIcon(R.drawable.ic_player_button_down, v -> reorder(false), 0);
        binding.actionRow.addView(downBtn);
        dropBtn = makeChip(getString(R.string.um_batch_drop), false, false);
        dropBtn.setCheckable(false);
        dropBtn.setOnClickListener(v -> batchDiscardBin());
        binding.actionRow.addView(dropBtn);
        MaterialButton invertBtn = makeChip(getString(R.string.um_invert_sel), false, false);
        invertBtn.setCheckable(false);
        invertBtn.setOnClickListener(v -> selectVisible(zoneWork, false));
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

    /** 区分页签：竖排（标签 + 2dp 下划线），点选切换当前显示区（口径同脚本管理卡）。 */
    /** 区切换（工具行两端文字钮）：切当前显示区；已在该区时只回正钮态（chip 自身会翻转 checked）。 */
    private void switchZone(boolean work) {
        if (zoneWork != work) {
            zoneWork = work;
            renderGrid();
        }
        renderZoneTabs();
    }

    private void renderZoneTabs() {
        if (zoneWorkBtn == null || zoneBinBtn == null) return;
        zoneWorkBtn.setChecked(zoneWork);
        zoneBinBtn.setChecked(!zoneWork);
        // 启用区看 ↑↓、停用区看 删/弃（P-36）；删/弃仅本地接口有（在线接口无本地 json 与文件可删）
        boolean local = focus != null && LocalizeEngine.isLocalUrl(focus.url);
        if (upBtn != null) upBtn.setVisibility(zoneWork ? View.VISIBLE : View.GONE);
        if (downBtn != null) downBtn.setVisibility(zoneWork ? View.VISIBLE : View.GONE);
        if (delBtn != null) delBtn.setVisibility(!zoneWork && local ? View.VISIBLE : View.GONE);
        if (dropBtn != null) dropBtn.setVisibility(!zoneWork && local ? View.VISIBLE : View.GONE);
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

    /** 图标按钮：固定 24dp，与文字按钮同尺寸；gapDp 由调用方给定（照脚本管理）。 */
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

    /** 行2 四段：+新增本地包（选 json 登记，名称 = 文件名）/ +新增在线接口（仅单仓，名称必填）/ 添加已注册接口（弹窗选名册）/ 当前管理接口 chip。 */
    private void buildSourceRow() {
        MaterialButton addLocal = makeChip(getString(R.string.um_add_local_pkg_new), false, false);
        addLocal.setCheckable(false);
        addLocal.setOnClickListener(v -> FileChooser.from(fileLauncher).show());
        binding.sourceRow.addView(addLocal);
        MaterialButton addOnline = makeChip(getString(R.string.um_add_online_new), false, false);
        addOnline.setCheckable(false);
        addOnline.setOnClickListener(v -> {
            beforeAddUrls = new LinkedHashSet<>();
            for (InterfaceRegistry.Entry e : entries) beforeAddUrls.add(e.url);
            InterfaceAddDialog.showSingle(requireActivity(), this::onAfterAdd);
        });
        binding.sourceRow.addView(addOnline);
        MaterialButton addRegistered = makeChip(getString(R.string.um_add_registered), false, false);
        addRegistered.setCheckable(false);
        addRegistered.setOnClickListener(v -> showRegisteredPicker());
        binding.sourceRow.addView(addRegistered);
        managedChip = makeChip(getString(R.string.um_add_please), false, false);
        managedChip.setCheckable(false);
        binding.sourceRow.addView(managedChip);
        // 来源行不走均分（P-34）：三个添加钮用自然宽（永不截断），当前接口名 chip 吃掉剩余宽度，
        // 名字超长时只在它自己格里省略——均分时「+在线接口」被截、接口名也只露半截。
        for (int i = 1; i < binding.sourceRow.getChildCount(); i++) {
            View child = binding.sourceRow.getChildAt(i);
            ViewGroup.LayoutParams raw = child.getLayoutParams();
            int height = raw != null ? raw.height : ViewGroup.LayoutParams.WRAP_CONTENT;
            boolean managed = child == managedChip;
            LinearLayoutCompat.LayoutParams lp = new LinearLayoutCompat.LayoutParams(managed ? 0 : ViewGroup.LayoutParams.WRAP_CONTENT, height, managed ? 1f : 0f);
            lp.setMarginStart(dp(6));
            child.setLayoutParams(lp);
        }
    }

    /** 添加已注册接口：弹窗列出名册，选中即成为本卡的管理对象（显示在后面的当前接口 chip 上）。 */
    /** 已注册接口选择：子弹头格子弹窗（纯名称单选，圆环标当前管理接口），点选即设为管理对象。 */
    /** 已订阅接口选择（参照订阅切换弹窗）：底部上弹片（全宽、屏高 2/3、贴底），标题行右侧单/双列切换钮，
     *  子弹头格子单选——双列半胶囊、单列全胶囊；列数与站点展示模式共用 site_column 设置约束。
     *  本弹窗没有编辑按钮，故不设显示隐藏钮。当前管理接口格 selected + activated 高亮。 */
    private void showRegisteredPicker() {
        if (entries.isEmpty()) {
            Notify.show(R.string.um_add_please);
            return;
        }
        final int[] span = {Setting.getSiteColumn() == 1 ? 1 : 2};
        LinearLayoutCompat root = new LinearLayoutCompat(requireActivity());
        root.setOrientation(LinearLayoutCompat.VERTICAL);
        root.setBackground(ContextCompat.getDrawable(requireActivity(), R.drawable.shape_shell_proxy_dialog));
        root.setPadding(dp(20), dp(16), dp(20), dp(16));
        LinearLayoutCompat titleRow = new LinearLayoutCompat(requireActivity());
        titleRow.setOrientation(LinearLayoutCompat.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(requireActivity());
        title.setText(R.string.um_registered_title);
        title.setTextSize(16);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        title.setTextColor(ThemeEngine.color(requireActivity(), com.google.android.material.R.attr.colorOnSurface, 0xFF000000));
        titleRow.addView(title, new LinearLayoutCompat.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        AppCompatImageView columnBtn = new AppCompatImageView(requireActivity());
        columnBtn.setImageResource(span[0] == 1 ? R.drawable.ic_site_double_column : R.drawable.ic_site_single_column);
        android.util.TypedValue ripple = new android.util.TypedValue();
        if (requireActivity().getTheme().resolveAttribute(androidx.appcompat.R.attr.selectableItemBackgroundBorderless, ripple, true))
            columnBtn.setBackgroundResource(ripple.resourceId);
        ImageViewCompat.setImageTintList(columnBtn, ContextCompat.getColorStateList(requireActivity(), R.color.dialog_outlined_button_text));
        titleRow.addView(columnBtn, new LinearLayoutCompat.LayoutParams(dp(24), dp(40)));
        root.addView(titleRow);
        CustomRecyclerView list = new CustomRecyclerView(requireActivity());
        list.setClipToPadding(false);
        list.setOverScrollMode(View.OVER_SCROLL_NEVER);
        androidx.recyclerview.widget.GridLayoutManager layoutManager = new androidx.recyclerview.widget.GridLayoutManager(requireActivity(), span[0]);
        list.setLayoutManager(layoutManager);
        final SpaceItemDecoration[] deco = {new SpaceItemDecoration(span[0], 8)};
        list.addItemDecoration(deco[0]);
        LinearLayoutCompat.LayoutParams listLp = new LinearLayoutCompat.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        listLp.topMargin = dp(12);
        root.addView(list, listLp);
        androidx.appcompat.app.AlertDialog picker = new MaterialAlertDialogBuilder(requireActivity(), ThemeEngine.dialogOverlayRes())
                .setView(root)
                .create();
        RecyclerView.Adapter<RecyclerView.ViewHolder> pickerAdapter = new RecyclerView.Adapter<RecyclerView.ViewHolder>() {
            @NonNull
            @Override
            public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
                AdapterBulletCellBinding cell = AdapterBulletCellBinding.inflate(getLayoutInflater(), parent, false);
                return new RecyclerView.ViewHolder(cell.getRoot()) {
                };
            }

            @Override
            public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
                AdapterBulletCellBinding cell = AdapterBulletCellBinding.bind(holder.itemView);
                InterfaceRegistry.Entry e = entries.get(position);
                // 双列半胶囊对、单列全胶囊（两端半圆）；文字口径同订阅切换：左列靠左、右列靠右
                boolean single = span[0] == 1;
                boolean right = !single && position % 2 == 1;
                cell.getRoot().setLayoutDirection(right ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
                cell.getRoot().setBackgroundResource(single ? R.drawable.selector_bullet_cell_full : right ? R.drawable.selector_bullet_cell_right : R.drawable.selector_bullet_cell_left);
                cell.getRoot().setSelected(focus != null && e.url.equals(focus.url));
                // 焦点处理与三卡格子一致：当前管理接口格 activated 高亮
                cell.getRoot().setActivated(focus != null && e.url.equals(focus.url));
                cell.name.setGravity(right ? Gravity.RIGHT : Gravity.LEFT);
                cell.name.setText(e.name);
                cell.getRoot().setOnClickListener(v -> {
                    picker.dismiss();
                    setFocus(e);
                });
            }

            @Override
            public int getItemCount() {
                return entries.size();
            }
        };
        list.setAdapter(pickerAdapter);
        columnBtn.setOnClickListener(v -> {
            span[0] = span[0] == 1 ? 2 : 1;
            Setting.putSiteColumn(span[0]);
            columnBtn.setImageResource(span[0] == 1 ? R.drawable.ic_site_double_column : R.drawable.ic_site_single_column);
            layoutManager.setSpanCount(span[0]);
            list.removeItemDecoration(deco[0]);
            deco[0] = new SpaceItemDecoration(span[0], 8);
            list.addItemDecoration(deco[0]);
            pickerAdapter.notifyDataSetChanged();
        });
        picker.show();
        // 底部上弹片窗口（同订阅切换 HistoryDialog）：全宽、屏高 2/3、贴底；根视图自带壳底，不走 LightDialog 的居中弹窗底
        Window window = picker.getWindow();
        if (window != null) {
            WindowManager.LayoutParams params = window.getAttributes();
            params.width = ResUtil.getScreenWidth(requireActivity());
            params.height = (int) (ResUtil.getScreenHeight(requireActivity()) * 2f / 3f);
            params.gravity = Gravity.BOTTOM;
            params.windowAnimations = R.style.UmSheetAnimation;
            window.setBackgroundDrawable(new ColorDrawable(android.graphics.Color.TRANSPARENT));
            window.getDecorView().setPadding(0, 0, 0, 0);
            window.setAttributes(params);
            window.setLayout(params.width, params.height);
            ViewGroup.LayoutParams lp = root.getLayoutParams();
            if (lp == null) lp = new ViewGroup.LayoutParams(params.width, params.height);
            lp.width = params.width;
            lp.height = params.height;
            root.setLayoutParams(lp);
        }
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (hidden || binding == null) return;
        // 从接口管理卡切回来：刷新名册与包索引，并接过卡1 传来的焦点
        entries.clear();
        entries.addAll(InterfaceRegistry.load());
        packages = LocalizeEngine.scanPackages();
        seedCandidates();
        adoptShellFocus();
        renderSourceRow();
        renderDetail();
        // 隐藏期间推迟的焦点加载，进卡这一刻才真正执行（P-40）；焦点已被 adoptShellFocus
        // 换掉时新焦点在 setFocus 里已直接加载，这里只补同焦点未加载的情况
        if (pendingLoad && focus != null && parsed == null && !loadingFocus) loadParsed(focus);
    }

    /** 卡1 传来的焦点优先：宿主焦点指向别的接口时，本卡管理对象跟着换。 */
    private void adoptShellFocus() {
        UnifiedManageDialog shell = UnifiedManageDialog.find(requireActivity());
        if (shell == null || shell.focusUrl() == null) return;
        if (focus != null && shell.focusUrl().equals(focus.url)) return;
        InterfaceRegistry.Entry e = entryOf(shell.focusUrl());
        if (e != null) setFocus(e);
    }

    /** 候选 = 宿主本地化队列（接口管理卡加入本地）+ 本会话 +URL 新增的接口。 */
    private void seedCandidates() {
        UnifiedManageDialog shell = UnifiedManageDialog.find(requireActivity());
        if (shell != null) for (String url : shell.localizeQueue())
            if (!candUrls.contains(url)) candUrls.add(url);
    }

    private InterfaceRegistry.Entry entryOf(String url) {
        for (InterfaceRegistry.Entry e : entries) if (e.url.equals(url)) return e;
        return null;
    }

    private InterfaceRegistry.Entry firstCandidate() {
        for (String url : candUrls) {
            InterfaceRegistry.Entry e = entryOf(url);
            if (e != null) return e;
        }
        return null;
    }

    private void initEvent() {
        binding.closeBtn.setOnClickListener(v -> {
            UnifiedManageDialog shell = UnifiedManageDialog.find(requireActivity());
            if (shell != null) shell.dismiss();
        });
        binding.localizeBtn.setOnClickListener(v -> {
            if (focus == null) return;
            if (packages.containsKey(focus.url)) switchToLocalized();
            else showLocalizeDialog();
        });
        binding.urlText.setOnClickListener(v -> {
            if (focus == null) return;
            copy(focus.url, R.string.iface_copy_url);
        });
    }

    // ---------------------------------------------------------------- 焦点与数据

    private void reloadEntries() {
        entries.clear();
        entries.addAll(InterfaceRegistry.load());
        packages = LocalizeEngine.scanPackages();
        if (focus == null && !entries.isEmpty()) setFocus(entries.get(0));
        else renderAll();
    }

    /** +URL 添加完成：把本次新增的接口并入候选队列并切为焦点。 */
    private void onAfterAdd() {
        reloadEntries();
        if (beforeAddUrls == null) return;
        InterfaceRegistry.Entry added = null;
        for (InterfaceRegistry.Entry e : entries) {
            if (!beforeAddUrls.contains(e.url)) {
                if (!candUrls.contains(e.url)) candUrls.add(e.url);
                if (added == null) added = e;
            }
        }
        beforeAddUrls = null;
        renderSourceRow();
        if (added != null) setFocus(added);
    }

    /** 切换本地化：管理对象换成已生成的本地包，之后全部按本地包逻辑（可编辑/可删/即时写回）。只换管理对象，不动 app 当前接口。 */
    private void switchToLocalized() {
        LocalizeEngine.PackageInfo info = packages.get(focus.url);
        if (info == null || info.jsonFile == null) return;
        String path = info.jsonFile.getAbsolutePath();
        InterfaceRegistry.Entry e = entryOf(path);
        if (e == null) {
            InterfaceRegistry.add(info.name, path);
            entries.clear();
            entries.addAll(InterfaceRegistry.load());
            e = entryOf(path);
        }
        if (e != null) setFocus(e);
    }

    /** +本地包：选本地 json 登记（名称 = 文件名）并设为管理对象。 */
    private void onLocalFilePicked(String path) {
        if (TextUtils.isEmpty(path) || !new File(path).exists()) {
            Notify.show(R.string.um_file_invalid);
            return;
        }
        String name = new File(path).getName();
        if (name.toLowerCase().endsWith(".json")) name = name.substring(0, name.length() - 5);
        InterfaceRegistry.Entry e = entryOf(path);
        if (e == null) {
            InterfaceRegistry.add(name, path);
            entries.clear();
            entries.addAll(InterfaceRegistry.load());
            e = entryOf(path);
        }
        if (e != null) {
            if (!candUrls.contains(e.url)) candUrls.add(e.url);
            setFocus(e);
        }
    }

    private void setFocus(InterfaceRegistry.Entry entry) {
        String prevUrl = focus == null ? null : focus.url;
        persist();
        focus = entry;
        cat = "全部";
        selWork.clear();
        selRec.clear();
        // 脚本文件夹接口不吃工作状态覆盖层：分区以脚本扫描.json 本身为准（与脚本卡同源），
        // 每次进入都按 store 现状对账，改动经 persist 直写回 store，不留影子状态
        workState = LocalScriptSource.isStoreUrl(entry.url) ? new InterfaceWorkState() : InterfaceWorkState.load(entry.url);
        parsed = parsedCache.get(entry.url);
        loadFailed = false;
        trimParsedCache(entry.url, prevUrl);
        reconcile();
        renderAll();
        if (parsed == null) {
            // 进入站点管理卡再加载（P-40）：本卡不可见时只记待加载，不抓取（在线接口要下整份
            // 配置）、不解析（整份解析结果占内存）；进卡时由 onHiddenChanged 补上。
            if (isHidden()) {
                pendingLoad = true;
                renderGrid();
            } else {
                loadParsed(entry);
            }
        }
    }

    /** 真正抓取+解析焦点接口（只在本卡可见时调用）。 */
    private void loadParsed(InterfaceRegistry.Entry entry) {
        pendingLoad = false;
        loadingFocus = true;
        renderGrid();
        Task.execute(() -> {
            try {
                InterfaceParser.Parsed p = InterfaceParser.parse(InterfaceParser.fetchText(entry.url));
                parsedCache.put(entry.url, p);
                post(() -> {
                    if (focus != entry) return;
                    loadingFocus = false;
                    parsed = p;
                    reconcile();
                    renderAll();
                });
            } catch (Exception e) {
                post(() -> {
                    if (focus != entry) return;
                    loadingFocus = false;
                    loadFailed = true;
                    renderGrid();
                });
            }
        });
    }

    /** 解析缓存只留当前与上一个焦点：整份配置的解析结果很占内存，旧焦点的不再囤积（P-40）。 */
    private void trimParsedCache(String keepUrl, String prevUrl) {
        for (String url : new ArrayList<>(parsedCache.keySet())) {
            if (!url.equals(keepUrl) && !url.equals(prevUrl)) parsedCache.remove(url);
        }
    }

    /** 工作状态与最新解析结果对账：已知次序保留，新条目进启用区尾，消失条目剔除。 */
    private void reconcile() {
        workIds.clear();
        recIds.clear();
        if (parsed == null || workState == null) return;
        if (!workState.initialized) {
            for (InterfaceParser.Frag frag : parsed.frags) {
                if (frag.bac) recIds.add(frag.id);
                else workIds.add(frag.id);
            }
            return;
        }
        for (String id : workState.work) if (parsed.frag(id) != null) workIds.add(id);
        for (String id : workState.rec) if (parsed.frag(id) != null) recIds.add(id);
        Set<String> known = new LinkedHashSet<>(workIds);
        known.addAll(recIds);
        for (InterfaceParser.Frag frag : parsed.frags) {
            if (known.contains(frag.id)) continue;
            if (frag.bac) recIds.add(frag.id);
            else workIds.add(frag.id);
        }
    }

    private void persist() {
        if (focus == null || workState == null || parsed == null) return;
        if (LocalScriptSource.isStoreUrl(focus.url)) {
            persistToStore();
            return;
        }
        workState.work = new ArrayList<>(workIds);
        workState.rec = new ArrayList<>(recIds);
        workState.initialized = true;
        workState.save(focus.url);
        // 本地包同脚本口径：启用区/停用区划分与编辑即时写回包内 JSON（黑名单进 sites_bac/lives_bac）
        if (LocalizeEngine.isPackageFile(focus.url) && rewritePackageInPlace()) rewrittenPackageUrl = focus.url;
    }

    /** 脚本文件夹接口的分区与编辑直写回脚本扫描.json（LocalScriptSource.save，与脚本卡同一份数据）。 */
    private void persistToStore() {
        String dir = LocalScriptSource.dirOfUrl(focus.url);
        if (dir.isEmpty()) return;
        List<JSONObject> sites = new ArrayList<>();
        List<JSONObject> bac = new ArrayList<>();
        for (String id : workIds) {
            InterfaceParser.Frag frag = parsed.frag(id);
            if (frag != null && InterfaceParser.KIND_SITE.equals(frag.kind)) sites.add(effJson(frag));
        }
        for (String id : recIds) {
            InterfaceParser.Frag frag = parsed.frag(id);
            if (frag != null && InterfaceParser.KIND_SITE.equals(frag.kind)) bac.add(effJson(frag));
        }
        LocalScriptSource.save(dir, sites, bac);
        // 正在用这个脚本包时，关卡按既有机制重载生效
        if (focus.url.equals(VodConfig.getUrl())) rewrittenPackageUrl = focus.url;
    }

    private JSONObject effJson(InterfaceParser.Frag frag) {
        String edit = workState == null ? null : workState.edits.get(frag.id);
        if (edit != null) {
            try {
                return new JSONObject(edit);
            } catch (Exception ignored) {
            }
        }
        return frag.json;
    }

    /** 把当前启用区/停用区划分与编辑态写回本地包 JSON 本身；其他顶层参数原文保留。 */
    private boolean rewritePackageInPlace() {
        try {
            File file = LocalizeEngine.localFile(focus.url);
            if (file == null) return false;
            JSONObject out = new JSONObject(parsed.text);
            String spiderEdit = workState.edits.get(InterfaceWorkState.spiderId());
            if (spiderEdit != null && !spiderEdit.trim().isEmpty()) out.put("spider", spiderEdit.trim());
            JSONArray sites = new JSONArray();
            JSONArray lives = new JSONArray();
            JSONArray bacSites = new JSONArray();
            JSONArray bacLives = new JSONArray();
            for (String id : workIds) {
                InterfaceParser.Frag frag = parsed.frag(id);
                if (frag == null) continue;
                if (InterfaceParser.KIND_SITE.equals(frag.kind)) sites.put(effJson(frag));
                else if (InterfaceParser.KIND_LIVE.equals(frag.kind)) lives.put(effJson(frag));
            }
            for (String id : recIds) {
                InterfaceParser.Frag frag = parsed.frag(id);
                if (frag == null) continue;
                if (InterfaceParser.KIND_SITE.equals(frag.kind)) bacSites.put(effJson(frag));
                else if (InterfaceParser.KIND_LIVE.equals(frag.kind)) bacLives.put(effJson(frag));
            }
            out.put("sites", sites);
            if (parsed.root.has("lives") || lives.length() > 0 || bacLives.length() > 0) out.put("lives", lives);
            if (bacSites.length() > 0) out.put("sites_bac", bacSites); else out.remove("sites_bac");
            if (bacLives.length() > 0) out.put("lives_bac", bacLives); else out.remove("lives_bac");
            LocalizeFiles.write(file, out.toString());
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    // ---------------------------------------------------------------- 渲染

    private void renderAll() {
        renderSourceRow();
        renderDetail();
        renderCats();
        renderGrid();
    }

    /** 行2 当前管理接口 chip：无管理对象时显示「请添加接口」。 */
    private void renderSourceRow() {
        if (managedChip == null) return;
        managedChip.setText(focus == null ? getString(R.string.um_add_please) : focus.name);
        managedChip.setChecked(focus != null);
    }

    /** 地址行显示管理接口地址；本地化钮仅在线接口出现：未本地化 = 本地化，已本地化 = 切换本地化。 */
    private void renderDetail() {
        binding.urlText.setText(focus == null ? "" : LocalizeEngine.displayUrl(focus.url));
        if (focus == null || LocalizeEngine.isLocalUrl(focus.url)) {
            binding.localizeBtn.setVisibility(View.GONE);
            return;
        }
        binding.localizeBtn.setVisibility(View.VISIBLE);
        binding.localizeBtn.setText(packages.containsKey(focus.url) ? R.string.um_switch_local : R.string.iface_localize);
    }

    private void renderCats() {
        binding.catsList.removeAllViews();
        if (parsed == null) return;
        List<String> cats = new ArrayList<>();
        cats.add("全部");
        for (InterfaceParser.Frag frag : parsed.frags)
            for (String c : frag.cats) if (!cats.contains(c)) cats.add(c);
        if (!cats.contains(cat)) cat = "全部";
        for (String c : cats) {
            MaterialButton chip = makeChip(c, c.equals(cat), false);
            // 分类 chips 与脚本管理/卡1 的过滤 chips 同规格（11sp + 紧凑内距），不走默认大号
            chip.setTextSize(11);
            chip.setPadding(dp(3), dp(6), dp(3), dp(6));
            chip.setOnClickListener(v -> {
                cat = c;
                renderCats();
                renderGrid();
            });
            binding.catsList.addView(chip);
        }
        naturalRow(binding.catsList);
    }

    /** 单区渲染：只提交当前显示区（启用区/停用区页签切换），空位格补足阵列。 */
    private void renderGrid() {
        adapter.submit(visibleFrags(zoneWork), zoneWork);
        renderZoneTabs();
        binding.grid.post(this::applyPad);
        if (loadingFocus) {
            binding.emptyText.setText(R.string.iface_loading);
            binding.emptyText.setVisibility(View.VISIBLE);
        } else if (loadFailed) {
            binding.emptyText.setText(R.string.iface_load_failed);
            binding.emptyText.setVisibility(View.VISIBLE);
        } else {
            binding.emptyText.setVisibility(View.GONE);
        }
    }

    private List<InterfaceParser.Frag> visibleFrags(boolean work) {
        List<InterfaceParser.Frag> out = new ArrayList<>();
        if (parsed == null) return out;
        for (String id : work ? workIds : recIds) {
            InterfaceParser.Frag frag = parsed.frag(id);
            if (frag == null) continue;
            if (!"全部".equals(cat) && !frag.cats.contains(cat)) continue;
            out.add(frag);
        }
        return out;
    }

    // ---------------------------------------------------------------- 工具行

    private void selectVisible(boolean work, boolean all) {
        Set<String> sel = work ? selWork : selRec;
        for (InterfaceParser.Frag frag : visibleFrags(work)) {
            if (all) sel.add(frag.id);
            else if (sel.contains(frag.id)) sel.remove(frag.id);
            else sel.add(frag.id);
        }
        renderGrid();
    }

    /** 两区选中项同时移到对面尾部，各自保持相对次序（与脚本管理 swap 同语义）。 */
    private void swap() {
        List<String> fromWork = new ArrayList<>();
        List<String> fromRec = new ArrayList<>();
        for (String id : workIds) if (selWork.contains(id)) fromWork.add(id);
        for (String id : recIds) if (selRec.contains(id)) fromRec.add(id);
        if (fromWork.isEmpty() && fromRec.isEmpty()) return;
        workIds.removeAll(fromWork);
        recIds.removeAll(fromRec);
        workIds.addAll(fromRec);
        recIds.addAll(fromWork);
        selWork.clear();
        selRec.clear();
        persist();
        renderGrid();
    }

    /** 只在当前显示区、当前分类可见序列内挪一格（单区口径，⇄ 仍跨区交换）。 */
    private void reorder(boolean up) {
        if (zoneWork) reorderZone(workIds, selWork, up);
        else reorderZone(recIds, selRec, up);
        persist();
        renderGrid();
    }

    private void reorderZone(List<String> ids, Set<String> sel, boolean up) {
        if (parsed == null || sel.isEmpty()) return;
        List<Integer> pos = new ArrayList<>();
        for (int i = 0; i < ids.size(); i++) {
            InterfaceParser.Frag frag = parsed.frag(ids.get(i));
            if (frag != null && ("全部".equals(cat) || frag.cats.contains(cat))) pos.add(i);
        }
        List<String> vis = new ArrayList<>();
        for (int p : pos) vis.add(ids.get(p));
        if (up) {
            for (int i = 1; i < vis.size(); i++)
                if (sel.contains(vis.get(i)) && !sel.contains(vis.get(i - 1))) {
                    String t = vis.get(i);
                    vis.set(i, vis.get(i - 1));
                    vis.set(i - 1, t);
                }
        } else {
            for (int i = vis.size() - 2; i >= 0; i--)
                if (sel.contains(vis.get(i)) && !sel.contains(vis.get(i + 1))) {
                    String t = vis.get(i);
                    vis.set(i, vis.get(i + 1));
                    vis.set(i + 1, t);
                }
        }
        for (int k = 0; k < pos.size(); k++) ids.set(pos.get(k), vis.get(k));
    }

    // ---------------------------------------------------------------- 本地化 / 复制

    private void runLocalize() {
        if (focus == null) return;
        persist();
        LocalizeEngine.Control control = new LocalizeEngine.Control();
        androidx.appcompat.app.AlertDialog progress = new MaterialAlertDialogBuilder(requireActivity(), ThemeEngine.dialogOverlayRes())
                .setTitle(R.string.iface_localize)
                .setMessage(R.string.iface_loading)
                .setNegativeButton(R.string.iface_stop, (d, w) -> control.stopped = true)
                .setCancelable(false)
                .create();
        progress.show();
        InterfaceRegistry.Entry target = focus;
        Task.execute(() -> {
            LocalizeEngine.Result result = LocalizeEngine.run(target, control, text -> post(() -> {
                if (progress.isShowing()) progress.setMessage(text);
            }));
            post(() -> {
                if (progress.isShowing()) progress.dismiss();
                packages = LocalizeEngine.scanPackages();
                renderSourceRow();
                renderDetail();
                Notify.show(result.message);
            });
        });
    }

    private void copy(String text, int toastRes) {
        ClipboardManager cm = (ClipboardManager) requireContext().getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("", text));
        Notify.show(toastRes);
    }

    // ---------------------------------------------------------------- 代码编辑

    private void openCode(InterfaceParser.Frag frag) {
        DialogInterfaceCodeBinding code = DialogInterfaceCodeBinding.inflate(getLayoutInflater());
        code.title.setText(frag.label + " · " + getString(R.string.iface_code));
        LightDialog.fitCodeArea(code.code);
        boolean spider = InterfaceParser.KIND_SPIDER.equals(frag.kind);
        String initial;
        String edit = workState == null ? null : workState.edits.get(frag.id);
        if (spider) {
            initial = edit != null ? edit : parsed.spiderRaw;
        } else {
            JSONObject json = frag.json;
            if (edit != null) {
                try {
                    json = new JSONObject(edit);
                } catch (Exception ignored) {
                }
            }
            try {
                initial = json == null ? "" : json.toString(2);
            } catch (Exception e) {
                initial = json == null ? "" : json.toString();
            }
        }
        code.code.setText(initial);
        // 在线接口只看（改动仅会话态、重拉即冲掉）；本地接口可编辑保存
        boolean editable = focus != null && LocalizeEngine.isLocalUrl(focus.url);
        code.code.setEnabled(editable);
        code.positive.setVisibility(editable ? View.VISIBLE : View.GONE);
        androidx.appcompat.app.AlertDialog dialog = new MaterialAlertDialogBuilder(requireActivity(), ThemeEngine.dialogOverlayRes())
                .setView(code.getRoot())
                .create();
        code.negative.setOnClickListener(v -> dialog.dismiss());
        code.positive.setOnClickListener(v -> {
            String text = code.code.getText() == null ? "" : code.code.getText().toString();
            if (spider) {
                if (TextUtils.isEmpty(text.trim())) {
                    Notify.show(R.string.iface_url_required);
                    return;
                }
                workState.edits.put(frag.id, text.trim());
            } else {
                try {
                    new JSONObject(text);
                } catch (Exception e) {
                    Notify.show(R.string.iface_code_invalid);
                    return;
                }
                workState.edits.put(frag.id, text);
            }
            persist();
            Notify.show(R.string.iface_saved);
            dialog.dismiss();
        });
        dialog.show();
    }

    // ---------------------------------------------------------------- 本地化设置 + 执行（同一个弹窗）

    private void showLocalizeDialog() {
        // 与批量本地化共用同一设置弹窗（LocalizeSettingDialog），值落在 LocalizeSetting 全局键、两边互通；
        // 设置与执行放一起：保存后立即按当前启用区/停用区划分执行本地化
        LocalizeSettingDialog.show(requireActivity(), R.string.um_execute_localize, () -> {
            packages = LocalizeEngine.scanPackages();
            renderDetail();
            runLocalize();
        });
    }

    // ---------------------------------------------------------------- 通用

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
        view.setChecked(selected);
        LinearLayoutCompat.LayoutParams lp = fill
                ? new LinearLayoutCompat.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                : new LinearLayoutCompat.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginStart(dp(4));
        view.setLayoutParams(lp);
        return view;
    }

    private int dp(int value) {
        return ResUtil.dp2px(value);
    }

    private void post(Runnable runnable) {
        if (!isAdded() || getActivity() == null) return;
        requireActivity().runOnUiThread(() -> {
            if (isAdded()) runnable.run();
        });
    }

    private String tagOf(InterfaceParser.Frag frag) {
        if (InterfaceParser.KIND_SPIDER.equals(frag.kind)) return "jar";
        if (InterfaceParser.KIND_LIVE.equals(frag.kind)) return "live";
        if (frag.cats.contains("JS")) return "js";
        if (frag.cats.contains("PY")) return "py";
        if (frag.cats.contains("CSP")) return "csp";
        if (frag.cats.contains("HTML")) return "html";
        return "cms";
    }

    // ---------------------------------------------------------------- 站点长按菜单

    /**
     * 单站点菜单：加载站点（仅站点条目）/ 查看代码（本地可编辑、在线只看）/
     * 转停用区或转启用区 / 分享站点（复制条目代码）/ 删除站点（仅本地接口，
     * spider 不出删除——它是包级引用不是条目）。在线接口没有拉黑：分区与查看
     * 都是会话态、只服务本地化，远程重拉即冲掉。
     */
    private void showSiteMenu(InterfaceParser.Frag frag) {
        boolean inWork = workIds.contains(frag.id);
        boolean local = focus != null && LocalizeEngine.isLocalUrl(focus.url);
        List<String> labels = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        if (InterfaceParser.KIND_SITE.equals(frag.kind)) {
            labels.add(getString(R.string.um_menu_load_site));
            actions.add(() -> loadSite(frag));
        }
        labels.add(getString(R.string.um_menu_code));
        actions.add(() -> openCode(frag));
        labels.add(getString(inWork ? R.string.um_menu_to_rec : R.string.um_menu_to_work));
        actions.add(() -> moveFragZone(frag));
        labels.add(getString(R.string.um_menu_share_site));
        actions.add(() -> shareFrag(frag));
        if (local && !InterfaceParser.KIND_SPIDER.equals(frag.kind)) {
            labels.add(getString(R.string.um_menu_delete_site));
            actions.add(() -> confirmDeleteFrag(frag));
        }
        androidx.appcompat.app.AlertDialog menu = new MaterialAlertDialogBuilder(requireActivity(), ThemeEngine.dialogOverlayRes())
                .setTitle(frag.label)
                .setItems(labels.toArray(new CharSequence[0]), (d, w) -> actions.get(w).run())
                .create();
        menu.show();
        LightDialog.apply(menu);
    }

    private void moveFragZone(InterfaceParser.Frag frag) {
        if (workIds.remove(frag.id)) recIds.add(frag.id);
        else if (recIds.remove(frag.id)) workIds.add(frag.id);
        selWork.remove(frag.id);
        selRec.remove(frag.id);
        persist();
        renderGrid();
    }

    /** 分享站点 = 复制这个条目的代码（spider 复制引用串，站点/直播复制条目 JSON）。 */
    private void shareFrag(InterfaceParser.Frag frag) {
        String text;
        if (InterfaceParser.KIND_SPIDER.equals(frag.kind)) {
            String edit = workState == null ? null : workState.edits.get(frag.id);
            text = edit != null ? edit : (parsed == null ? "" : parsed.spiderRaw);
        } else {
            JSONObject json = effJson(frag);
            try {
                text = json == null ? "" : json.toString(2);
            } catch (Exception e) {
                text = json == null ? "" : json.toString();
            }
        }
        copy(text, R.string.um_site_copied);
    }

    private void confirmDeleteFrag(InterfaceParser.Frag frag) {
        androidx.appcompat.app.AlertDialog dialog = new MaterialAlertDialogBuilder(requireActivity(), ThemeEngine.dialogOverlayRes())
                .setTitle(R.string.um_menu_delete_site)
                .setMessage(R.string.um_site_delete_confirm)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.um_menu_delete_site, (d, w) -> deleteFrag(frag))
                .create();
        dialog.show();
        LightDialog.apply(dialog);
    }

    /** 删除站点（仅本地接口）：工作状态剔除 + persist 写回包 JSON，再失效解析缓存重读包文件。 */
    private void deleteFrag(InterfaceParser.Frag frag) {
        workIds.remove(frag.id);
        recIds.remove(frag.id);
        selWork.remove(frag.id);
        selRec.remove(frag.id);
        if (workState != null) workState.edits.remove(frag.id);
        persist();
        if (focus != null) {
            parsedCache.remove(focus.url);
            InterfaceRegistry.Entry current = focus;
            focus = null;
            setFocus(current);
        }
    }

    // ---------------------------------------------------------------- 停用区批量 删 / 弃（P-36）

    private List<InterfaceParser.Frag> selectedBinFrags() {
        List<InterfaceParser.Frag> out = new ArrayList<>();
        if (parsed == null) return out;
        for (String id : recIds) {
            if (!selRec.contains(id)) continue;
            InterfaceParser.Frag frag = parsed.frag(id);
            // spider 是包级引用不是条目，与单个删除站点的口径一致：不进批量删/弃
            if (frag != null && !InterfaceParser.KIND_SPIDER.equals(frag.kind)) out.add(frag);
        }
        return out;
    }

    /** 弃：只删 json 中的条目代码，不动任何文件（与单个删除站点同口径，批量版）。 */
    private void batchDiscardBin() {
        List<InterfaceParser.Frag> targets = selectedBinFrags();
        if (targets.isEmpty()) {
            Notify.show(R.string.um_select_first);
            return;
        }
        androidx.appcompat.app.AlertDialog dialog = new MaterialAlertDialogBuilder(requireActivity(), ThemeEngine.dialogOverlayRes())
                .setTitle(R.string.um_discard)
                .setMessage(R.string.um_site_discard_confirm)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.um_batch_drop, (d, w) -> discardFrags(targets))
                .create();
        dialog.show();
        LightDialog.apply(dialog);
    }

    private void discardFrags(List<InterfaceParser.Frag> targets) {
        // 脚本文件夹接口：条目来自文件夹扫描，光删 json 会被下次扫描加回——先记 discard（P-36）
        if (focus != null && LocalScriptSource.isStoreUrl(focus.url)) {
            Set<String> keys = new LinkedHashSet<>();
            for (InterfaceParser.Frag frag : targets) if (frag.id.startsWith("site:")) keys.add(frag.id.substring(5));
            LocalScriptSource.addDiscards(LocalScriptSource.dirOfUrl(focus.url), keys);
        }
        removeFrags(targets);
        Notify.show(getString(R.string.um_sites_discarded, targets.size()));
    }

    /** 删：删条目代码 + 删代码引用的本地文件（仍被剩余条目引用的共享文件保留）。 */
    private void batchDeleteBin() {
        List<InterfaceParser.Frag> targets = selectedBinFrags();
        if (targets.isEmpty()) {
            Notify.show(R.string.um_select_first);
            return;
        }
        androidx.appcompat.app.AlertDialog dialog = new MaterialAlertDialogBuilder(requireActivity(), ThemeEngine.dialogOverlayRes())
                .setTitle(R.string.um_menu_delete_site)
                .setMessage(R.string.um_site_batch_delete_confirm)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.um_menu_delete_site, (d, w) -> deleteFragsWithFiles(targets))
                .create();
        dialog.show();
        LightDialog.apply(dialog);
    }

    private void deleteFragsWithFiles(List<InterfaceParser.Frag> targets) {
        Set<File> files = referencedFiles(targets);
        removeFrags(targets);
        for (File file : files) if (file.exists()) file.delete();
        Notify.show(getString(R.string.um_sites_deleted, targets.size()));
    }

    /** 批量剔除条目：工作状态移除 + persist 写回 + 失效解析缓存重读（与单个 deleteFrag 同流程）。 */
    private void removeFrags(List<InterfaceParser.Frag> targets) {
        for (InterfaceParser.Frag frag : targets) {
            workIds.remove(frag.id);
            recIds.remove(frag.id);
            selWork.remove(frag.id);
            selRec.remove(frag.id);
            if (workState != null) workState.edits.remove(frag.id);
        }
        persist();
        if (focus != null) {
            parsedCache.remove(focus.url);
            InterfaceRegistry.Entry current = focus;
            focus = null;
            setFocus(current);
        }
    }

    /** 条目代码引用的本地文件（api/ext/url 的相对或 file: 引用），限定在配置所在文件夹内；
     *  再扣掉仍被未选条目引用的文件——共享文件不误删。仅本地包/脚本文件夹有此概念。 */
    private Set<File> referencedFiles(List<InterfaceParser.Frag> targets) {
        Set<File> out = new LinkedHashSet<>();
        if (focus == null || parsed == null) return out;
        if (!LocalizeEngine.isPackageFile(focus.url) && !LocalScriptSource.isStoreUrl(focus.url)) return out;
        File config = LocalizeEngine.localFile(focus.url);
        File base = config == null ? null : config.getParentFile();
        if (base == null) return out;
        for (InterfaceParser.Frag frag : targets) collectRefs(frag, base, out);
        Set<File> keep = new LinkedHashSet<>();
        for (InterfaceParser.Frag frag : parsed.frags) if (!targets.contains(frag)) collectRefs(frag, base, keep);
        out.removeAll(keep);
        return out;
    }

    private void collectRefs(InterfaceParser.Frag frag, File base, Set<File> out) {
        JSONObject json = effJson(frag);
        if (json == null) return;
        addRef(json.optString("api"), base, out);
        addRef(json.optString("ext"), base, out);
        addRef(json.optString("url"), base, out);
    }

    private void addRef(String ref, File base, Set<File> out) {
        if (TextUtils.isEmpty(ref)) return;
        String value = ref.trim();
        File file = null;
        if (value.startsWith("./") || value.startsWith("../")) file = new File(base, value);
        else if (value.startsWith("file://")) file = new File(value.substring(7));
        else if (value.startsWith("/")) file = new File(value);
        if (file == null) return;
        try {
            File canonical = file.getCanonicalFile();
            if (canonical.getPath().startsWith(base.getCanonicalPath() + File.separator) && canonical.isFile()) out.add(canonical);
        } catch (Exception ignored) {
        }
    }

    /** 加载站点：停用区先转回启用区 → 切当前接口到本接口 → setHome + 待开标记 → 关卡回首页补开数据。 */
    private void loadSite(InterfaceParser.Frag frag) {
        if (focus == null) return;
        if (recIds.contains(frag.id)) {
            recIds.remove(frag.id);
            workIds.add(frag.id);
            persist();
            renderGrid();
        }
        String key = frag.id.startsWith("site:") ? frag.id.substring(5) : "";
        if (key.isEmpty()) {
            Notify.show(R.string.um_site_load_failed);
            return;
        }
        InterfaceRegistry.Entry target = focus;
        if (target.url.equals(VodConfig.getUrl())) {
            openSite(key);
            return;
        }
        if (!target.reg) InterfaceRegistry.setOnline(target, true);
        VodConfig.load(Config.find(target.url, target.name, 0), new Callback() {
            @Override
            public void success() {
                openSite(key);
            }

            @Override
            public void error(String msg) {
                Notify.show(R.string.um_site_load_failed);
            }
        });
    }

    private void openSite(String key) {
        Site site = VodConfig.get().getSite(key);
        if (site == null || TextUtils.isEmpty(site.getKey())) {
            Notify.show(R.string.um_site_load_failed);
            return;
        }
        VodConfig.get().setHome(site);
        VodConfig.get().markImportedHome(site.getKey());
        Notify.show(getString(R.string.um_switched, site.getName()));
        UnifiedManageDialog shell = UnifiedManageDialog.find(requireActivity());
        if (shell != null) shell.dismiss();
    }

    private final class ItemAdapter extends RecyclerView.Adapter<ItemAdapter.Holder> {

        private boolean work;
        private int pad;
        private List<InterfaceParser.Frag> items = new ArrayList<>();

        void submit(List<InterfaceParser.Frag> list, boolean workZone) {
            items = list;
            work = workZone;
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
            InterfaceParser.Frag frag = items.get(position);
            String suffix = "[" + tagOf(frag) + "]";
            b.getRoot().setBackgroundResource(right ? R.drawable.selector_bullet_cell_right : R.drawable.selector_bullet_cell_left);
            b.cap.setVisibility(View.VISIBLE);
            b.name.setVisibility(View.VISIBLE);
            b.name.setGravity(right ? Gravity.RIGHT : Gravity.LEFT);
            b.name.setText(frag.label.endsWith(suffix) ? frag.label : frag.label + " " + suffix);
            Set<String> sel = work ? selWork : selRec;
            b.getRoot().setSelected(sel.contains(frag.id));
            // 单击焦点（修改点8a，同卡1）：被点格 activated 高亮，与勾选态相互独立
            b.getRoot().setActivated(frag.id.equals(focusFragId));
            b.getRoot().setOnClickListener(v -> {
                focusFragId = frag.id;
                if (sel.contains(frag.id)) sel.remove(frag.id);
                else sel.add(frag.id);
                notifyDataSetChanged();
            });
            b.getRoot().setOnLongClickListener(v -> {
                showSiteMenu(frag);
                return true;
            });
        }

        @Override
        public int getItemCount() {
            return items.size() + pad;
        }

        final class Holder extends RecyclerView.ViewHolder {
            final AdapterBulletCellBinding binding;

            Holder(AdapterBulletCellBinding binding) {
                super(binding.getRoot());
                this.binding = binding;
            }
        }
    }
}
