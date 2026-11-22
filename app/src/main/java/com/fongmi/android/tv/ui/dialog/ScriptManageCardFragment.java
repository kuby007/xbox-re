package com.fongmi.android.tv.ui.dialog;

import android.app.Activity;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.Pair;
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
import androidx.core.content.FileProvider;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewbinding.ViewBinding;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.R;
import com.fongmi.android.tv.api.config.VodConfig;
import com.fongmi.android.tv.bean.Config;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.databinding.AdapterBulletCellBinding;
import com.fongmi.android.tv.databinding.DialogScriptManageBinding;
import com.fongmi.android.tv.databinding.DialogImportProgressBinding;
import com.fongmi.android.tv.databinding.DialogInterfaceCodeBinding;
import com.fongmi.android.tv.databinding.DialogScriptUrlBinding;
import com.fongmi.android.tv.impl.Callback;
import com.fongmi.android.tv.ui.custom.CustomRecyclerView;
import com.fongmi.android.tv.ui.theme.ThemeEngine;
import com.fongmi.android.tv.utils.FileChooser;
import com.fongmi.android.tv.utils.LocalScriptSource;
import com.fongmi.android.tv.utils.Notify;
import com.fongmi.android.tv.utils.ResUtil;
import com.fongmi.android.tv.utils.ScriptImport;
import com.fongmi.android.tv.utils.Task;
import com.fongmi.android.tv.utils.localize.LocalizeFiles;
import com.github.catvod.net.OkHttp;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import okhttp3.Response;

/**
 * 脚本管理卡（统一管理卡的卡3）：外观与按钮风格参照「登录态学习窗口」，两栏站点
 * 交换参照 AVBox xbox 的 SiteManagePage。支持多个脚本文件夹、分类筛选、上下栏
 * 全选/反选、上移/下移、位置互换、在线 html 录入与编辑（名称 / url / 代理）。
 *
 * 所有改动即时写回目录下「脚本扫描.json」，脚本文件本身一个字节不动。
 * 原 ScriptManageDialog 的内容整体搬入，窗口与关闭收尾由 UnifiedManageDialog 宿主负责。
 */
public final class ScriptManageCardFragment extends Fragment {

    private DialogScriptManageBinding binding;
    private String currentDir = "";
    private String filter = "all";
    private boolean dirty;
    private List<JSONObject> sites = new ArrayList<>();
    private List<JSONObject> bac = new ArrayList<>();
    private final Set<String> keepSel = new LinkedHashSet<>();
    private final Set<String> bacSel = new LinkedHashSet<>();
    private final List<MaterialButton> filterChips = new ArrayList<>();
    private final String[] filters = {"all", "py", "js", "html", "url"};
    private ItemAdapter adapter;
    private boolean zoneWork = true;
    private MaterialButton zoneWorkBtn;
    private MaterialButton zoneBinBtn;
    private MaterialButton upBtn;
    private MaterialButton downBtn;
    private MaterialButton delBtn;
    private MaterialButton dropBtn;
    private String focusKey;

    private final ActivityResultLauncher<Intent> folderLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() != Activity.RESULT_OK || result.getData() == null) return;
                Uri uri = result.getData().getData();
                if (uri == null) return;
                onFolderPicked(FileChooser.getPathFromUri(uri));
            });

    private final ActivityResultLauncher<Intent> scriptFileLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() != Activity.RESULT_OK || result.getData() == null) return;
                Uri uri = result.getData().getData();
                if (uri == null) return;
                importLocalFile(uri, false);
            });

    private final ActivityResultLauncher<Intent> zipFileLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() != Activity.RESULT_OK || result.getData() == null) return;
                Uri uri = result.getData().getData();
                if (uri == null) return;
                importLocalFile(uri, true);
            });

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        binding = DialogScriptManageBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        initView();
        initEvent();
    }

    /** 壳关闭时统一收尾（原「确定」语义）：改动过且当前接口是脚本文件夹接口时重载配置。 */
    public void commitOnClose() {
        if (dirty && LocalScriptSource.isStoreUrl(VodConfig.getUrl())) {
            UnifiedManageDialog shell = UnifiedManageDialog.find(requireActivity());
            if (shell != null) shell.markHomeChanged();
            VodConfig.load(VodConfig.get().getConfig(), new Callback() {
                @Override
                public void success() {
                    Notify.show(R.string.script_reloaded);
                }
            });
        }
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
        buildRows();
        adoptScriptFocus();
        bindState();
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden && binding != null) adoptScriptFocus();
    }

    /** 外部入口定位：宿主指定了脚本文件夹且已登记时，当前文件夹切到它。 */
    private void adoptScriptFocus() {
        UnifiedManageDialog shell = UnifiedManageDialog.find(requireActivity());
        if (shell == null || TextUtils.isEmpty(shell.scriptFocusDir())) return;
        String dir = shell.scriptFocusDir();
        if (dir.equals(currentDir) || !LocalScriptSource.dirs().contains(dir)) return;
        currentDir = dir;
        keepSel.clear();
        bacSel.clear();
        if (binding != null) bindState();
    }

    private void initEvent() {
        binding.close.setOnClickListener(v -> {
            UnifiedManageDialog shell = UnifiedManageDialog.find(requireActivity());
            if (shell != null) shell.dismiss();
        });
        binding.reset.setOnClickListener(v -> onTool(1));
        binding.refresh.setOnClickListener(v -> {
            if (TextUtils.isEmpty(currentDir)) return;
            dirty = true;
            Task.execute(() -> {
                LocalScriptSource.refresh(currentDir);
                App.post(this::bindState);
            });
        });
    }

    /* ---------------- 顶部若干行按钮 ---------------- */

    private void buildRows() {
        // 第 4 行：分类 + 在线html录入（外圈、分散对齐）
        String[] labels = {getString(R.string.script_all), "PY", "JS", "HTML", "URL"};
        for (int i = 0; i < filters.length; i++) {
            MaterialButton chip = makeChip(labels[i], i == 0, true);
            int idx = i;
            chip.setOnClickListener(v -> {
                filter = filters[idx];
                render();
            });
            chip.setTextSize(11);
            chip.setPadding(dp(3), dp(6), dp(3), dp(6));
            filterChips.add(chip);
            binding.filterRow.addView(chip);
        }
        MaterialButton add = makeChip(getString(R.string.script_add_url_chip), false, true);
        add.setTextSize(11);
        add.setPadding(dp(3), dp(6), dp(3), dp(6));
        add.setCheckable(false);
        add.setOnClickListener(v -> onTool(0));
        binding.filterRow.addView(add);
        // 「导入」紧跟 +url：远程/本地脚本与压缩包都落当前包（不问文件夹）
        MaterialButton imp = makeChip(getString(R.string.script_import_chip), false, true);
        imp.setTextSize(11);
        imp.setPadding(dp(3), dp(6), dp(3), dp(6));
        imp.setCheckable(false);
        imp.setOnClickListener(v -> showImportMenu());
        binding.filterRow.addView(imp);

        naturalRow(binding.filterRow);

        // 第 5 行：单区操作行——「全/反」与 ↑⇄↓ 都作用于当前显示区，启用区/停用区是页签
        // 工具行（用户定版：一行七钮等权均分）：启用区｜全｜上移｜交换｜下移｜反｜停用区——间距统一、恒在屏内不变形
        zoneWorkBtn = makeChip(getString(R.string.um_load_work), zoneWork, false);
        zoneWorkBtn.setOnClickListener(v -> switchZone(true));
        binding.actionRow.addView(zoneWorkBtn);
        MaterialButton selectAllBtn = makeChip(getString(R.string.um_select_all), false, false);
        selectAllBtn.setCheckable(false);
        selectAllBtn.setOnClickListener(v -> onSelect(0));
        binding.actionRow.addView(selectAllBtn);
        upBtn = makeToolIcon(R.drawable.ic_player_button_up, v -> onTool(3), 0);
        binding.actionRow.addView(upBtn);
        // 删/弃只在停用区显示（P-36）：停用区里排序无意义，↑↓ 让位给批量删（真删）/弃（仅删 json）
        delBtn = makeChip(getString(R.string.um_batch_del), false, false);
        delBtn.setCheckable(false);
        delBtn.setOnClickListener(v -> batchDeleteBin());
        binding.actionRow.addView(delBtn);
        binding.actionRow.addView(makeToolIcon(R.drawable.ic_script_swap, v -> onTool(2), 0));
        downBtn = makeToolIcon(R.drawable.ic_player_button_down, v -> onTool(4), 0);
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

    /** 区分页签：竖排（标签 + 2dp 下划线），点选切换当前显示区。 */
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

    /** 段标签：13sp、宽度自适应、不省略；左右段由 weight 撑满，文字完整显示。 */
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

    /** 按钮样式完全照 app 现成的 MaterialButton 写法（见 dialog_shell_proxy.xml /
     *  mobile SiteDialog.getGroupView）：OutlinedButton style + dialog_* 色表。
     *  选中态用现成的 dialog_toggle_button_bg / text（含 state_checked），
     *  不再自造 TextView、不再写死字号、不再用加粗硬凑对比度。 */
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
        applyChipStyle(view, selected);
        LinearLayoutCompat.LayoutParams lp = fill
                ? new LinearLayoutCompat.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                : new LinearLayoutCompat.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginStart(dp(4));
        view.setLayoutParams(lp);
        return view;
    }

    private void applyChipStyle(MaterialButton view, boolean selected) {
        view.setChecked(selected);
    }

    private int dp(int value) {
        return ResUtil.dp2px(value);
    }

    /* ---------------- 文件夹切换 ---------------- */

    private void renderDirs() {
        binding.dirList.removeAllViews();
        List<String> dirs = LocalScriptSource.dirs();
        Map<String, Integer> seen = new HashMap<>();
        for (String dir : dirs) {
            String name = new File(dir).getName();
            int n = seen.containsKey(name) ? seen.get(name) : 0;
            seen.put(name, n + 1);
            String label = n == 0 ? name : name + "|" + n;
            MaterialButton chip = makeChip(label, dir.equals(currentDir), false);
            chip.setEllipsize(TextUtils.TruncateAt.MIDDLE);
            chip.setMaxWidth(dp(180));
            chip.setOnClickListener(v -> {
                currentDir = dir;
                keepSel.clear();
                bacSel.clear();
                bindState();
            });
            binding.dirList.addView(chip);
        }
        MaterialButton add = makeChip("+ " + getString(R.string.script_add_folder), false, false);
        add.setOnClickListener(v -> FileChooser.from(folderLauncher).showDirectory());
        binding.dirList.addView(add);
        equalizeRow(binding.dirList);
    }

    private void onFolderPicked(String path) {
        if (TextUtils.isEmpty(path) || !new File(path).isDirectory()) return;
        if (!LocalScriptSource.addDir(path)) {
            Notify.show(R.string.script_folder_exists);
            return;
        }
        // 登记成点播接口，这样点播左上角接口列表里就能切换到这个文件夹的 json
        Config.create(0, LocalScriptSource.configUrl(path), new File(path).getName());
        int count = LocalScriptSource.scripts(path).size();
        Notify.show(getString(R.string.script_folder_added, count));
        currentDir = path;
        dirty = true;
        bindState();
    }

    /* ---------------- 数据绑定 ---------------- */

    private void bindState() {
        if (binding == null) return;
        List<String> dirs = LocalScriptSource.dirs();
        if (dirs.isEmpty()) currentDir = "";
        else if (TextUtils.isEmpty(currentDir) || !dirs.contains(currentDir)) currentDir = dirs.get(0);
        renderDirs();
        final String dir = currentDir;
        Task.execute(() -> {
            List<JSONObject> s = new ArrayList<>();
            List<JSONObject> b = new ArrayList<>();
            if (!TextUtils.isEmpty(dir)) {
                Pair<List<JSONObject>, List<JSONObject>> pair = LocalScriptSource.load(dir);
                s = pair.first;
                b = pair.second;
            }
            List<JSONObject> fs = s;
            List<JSONObject> fb = b;
            App.post(() -> {
                sites = fs;
                bac = fb;
                render();
            });
        });
    }

    private List<JSONObject> visible(List<JSONObject> list) {
        List<JSONObject> out = new ArrayList<>();
        for (JSONObject item : list) {
            if (!"all".equals(filter) && !filter.equals(LocalScriptSource.kindOf(item))) continue;
            try {
                out.add(new JSONObject(item.toString()));
            } catch (Exception ignored) {
                out.add(item);
            }
        }
        return out;
    }

    private Set<String> keysOf(List<JSONObject> list) {
        Set<String> out = new HashSet<>();
        for (JSONObject item : list) out.add(item.optString("key"));
        return out;
    }

    private void render() {
        if (binding == null) return;
        List<JSONObject> keep = visible(sites);
        List<JSONObject> gone = visible(bac);
        // 显示层双重保护：同名加 |N 序号、相同 url 只留第一个
        LocalScriptSource.dedupNames(keep, gone);
        LocalScriptSource.dedupUrls(keep, gone);
        binding.summary.setText(TextUtils.isEmpty(currentDir)
                ? getString(R.string.script_empty) : currentDir);
        adapter.setItems(zoneWork ? keep : gone, !zoneWork);
        renderZoneTabs();
        binding.grid.post(this::applyPad);
        for (int i = 0; i < filterChips.size(); i++)
            applyChipStyle(filterChips.get(i), filters[i].equals(filter));
    }

    /* ---------------- 操作 ---------------- */

    private void onTool(int idx) {
        if (TextUtils.isEmpty(currentDir)) return;
        switch (idx) {
            case 0:
                showUrlDialog(null);
                return;
            case 1:
                runOp(() -> LocalScriptSource.reset(currentDir));
                break;
            case 2:
                runOp(() -> {
                    if (LocalScriptSource.swap(currentDir, keepSel, bacSel)) {
                        keepSel.clear();
                        bacSel.clear();
                    }
                });
                break;
            case 3:
                runOp(() -> reorder(true));
                break;
            case 4:
                runOp(() -> reorder(false));
                break;
            default:
                break;
        }
    }

    private void reorder(boolean up) {
        // 单区模型：↑↓ 只作用于当前显示区（与卡1/卡3 同口径）；⇄ 仍跨区交换两区所选。
        if (zoneWork) {
            if (!keepSel.isEmpty())
                LocalScriptSource.reorder(currentDir, keepSel, up, false, keysOf(visible(sites)));
        } else {
            if (!bacSel.isEmpty())
                LocalScriptSource.reorder(currentDir, bacSel, up, true, keysOf(visible(bac)));
        }
    }

    private void onSelect(int idx) {
        List<JSONObject> list = zoneWork ? visible(sites) : visible(bac);
        Set<String> target = zoneWork ? keepSel : bacSel;
        boolean invert = idx == 1;
        Set<String> keys = keysOf(list);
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

    private void runOp(Runnable op) {
        Task.execute(() -> {
            op.run();
            App.post(() -> {
                dirty = true;
                bindState();
            });
        });
    }

    private void toggle(boolean inBac, String key) {
        focusKey = key;
        Set<String> sel = inBac ? bacSel : keepSel;
        if (!sel.remove(key)) sel.add(key);
        adapter.notifyDataSetChanged();
    }

    /* ---------------- 单脚本长按菜单（返工 R-3b） ----------------
     * 管理对象全是脚本，分两种形态、两套口径：
     * - 本地文件脚本（py/js/html）：分享 = 文件分享；删除 = 删文件 + 删注册；
     *   查看代码 = 文件本体可编辑保存。
     * - URL 脚本：没有文件——分享 = 复制 URL；删除 = 只删注册；查看代码不支持（不出菜单项）。
     * 两形态共有：编辑条目（store JSON 条目，key 不许改）、转停用区/转启用区、加载脚本。 */

    private void showScriptMenu(JSONObject item, boolean inBac) {
        if (TextUtils.isEmpty(currentDir)) return;
        boolean urlItem = "url".equals(LocalScriptSource.kindOf(item));
        File file = urlItem ? null : fileOf(item);
        List<String> labels = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        labels.add(getString(R.string.um_menu_share_script));
        actions.add(() -> shareScript(item, file));
        labels.add(getString(R.string.um_menu_edit_entry));
        actions.add(() -> editEntryJson(item, inBac));
        labels.add(getString(R.string.um_menu_delete));
        actions.add(() -> confirmDeleteScript(item, file));
        labels.add(getString(inBac ? R.string.um_menu_to_work : R.string.um_menu_to_rec));
        actions.add(() -> moveScriptZone(item, inBac));
        if (file != null) {
            labels.add(getString(R.string.um_menu_code));
            actions.add(() -> viewScriptCode(file));
        }
        labels.add(getString(R.string.um_menu_load_script));
        actions.add(() -> loadScript(item, inBac));
        androidx.appcompat.app.AlertDialog menu = new MaterialAlertDialogBuilder(requireActivity(), com.fongmi.android.tv.ui.theme.ThemeEngine.dialogOverlayRes())
                .setTitle(item.optString("name"))
                .setItems(labels.toArray(new CharSequence[0]), (d, w) -> actions.get(w).run())
                .create();
        menu.show();
        LightDialog.apply(menu);
    }

    /** 条目对应的本地文件：py/js 看 api、html 看 homePage（都是 file:// 绝对路径）；解析不到返回 null。 */
    private File fileOf(JSONObject item) {
        String api = item.optString("api");
        if (api.startsWith("file://")) {
            File file = new File(api.substring(7));
            if (file.exists()) return file;
        }
        String home = item.optString("homePage");
        if (home.startsWith("file://")) {
            File file = new File(home.substring(7));
            if (file.exists()) return file;
        }
        return null;
    }

    private void shareScript(JSONObject item, File file) {
        if (file != null) {
            try {
                Uri uri = FileProvider.getUriForFile(requireContext(),
                        requireContext().getPackageName() + ".provider", file);
                Intent intent = new Intent(Intent.ACTION_SEND);
                intent.setType("*/*");
                intent.putExtra(Intent.EXTRA_STREAM, uri);
                intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                startActivity(Intent.createChooser(intent, getString(R.string.um_menu_share_script)));
            } catch (Exception e) {
                Notify.show(R.string.um_share_failed);
            }
            return;
        }
        String url = item.optString("homePage");
        String suffix = "#" + LocalScriptSource.PROXY_KEY;
        if (url.endsWith(suffix)) url = url.substring(0, url.length() - suffix.length());
        if (TextUtils.isEmpty(url)) url = item.optString("api");
        ClipboardManager cm = (ClipboardManager) requireContext().getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("url", url));
        Notify.show(R.string.um_url_copied);
    }

    private void confirmDeleteScript(JSONObject item, File file) {
        androidx.appcompat.app.AlertDialog dialog = new MaterialAlertDialogBuilder(requireActivity(), com.fongmi.android.tv.ui.theme.ThemeEngine.dialogOverlayRes())
                .setTitle(R.string.um_menu_delete)
                .setMessage(R.string.um_script_delete_confirm)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.um_menu_delete, (d, w) -> deleteScript(item, file))
                .create();
        dialog.show();
        LightDialog.apply(dialog);
    }

    /** 真删除：文件脚本删文件后 refresh 让存储扫描剪枝；URL 脚本只删注册。两边停用区都不留。 */
    private void deleteScript(JSONObject item, File file) {
        final String dir = currentDir;
        final String key = item.optString("key");
        final boolean urlItem = "url".equals(LocalScriptSource.kindOf(item));
        Task.execute(() -> {
            if (file != null && file.exists()) file.delete();
            if (urlItem) LocalScriptSource.removeUrl(dir, key);
            else LocalScriptSource.refresh(dir);
            App.post(() -> {
                dirty = true;
                Notify.show(R.string.script_deleted);
                bindState();
            });
        });
    }

    // ---------------------------------------------------------------- 停用区批量 删 / 弃（P-36）

    private List<JSONObject> selectedBinItems() {
        List<JSONObject> out = new ArrayList<>();
        for (JSONObject item : bac) if (bacSel.contains(item.optString("key"))) out.add(item);
        return out;
    }

    /** 删：本地文件脚本删文件 + 删 json 条目；URL 脚本只删 json 条目。两边都不留。 */
    private void batchDeleteBin() {
        List<JSONObject> targets = selectedBinItems();
        if (targets.isEmpty()) {
            Notify.show(R.string.um_select_first);
            return;
        }
        androidx.appcompat.app.AlertDialog dialog = new MaterialAlertDialogBuilder(requireActivity(), com.fongmi.android.tv.ui.theme.ThemeEngine.dialogOverlayRes())
                .setTitle(R.string.um_menu_delete)
                .setMessage(R.string.um_script_delete_confirm)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.um_menu_delete, (d, w) -> {
                    final String dir = currentDir;
                    // 提示语先取好：后台完成时用户可能已关卡，detach 后 getString 会抛异常（P-41）
                    final String doneMsg = getString(R.string.um_scripts_deleted, targets.size());
                    Task.execute(() -> {
                        for (JSONObject item : targets) {
                            File file = fileOf(item);
                            if (file != null && file.exists()) file.delete();
                        }
                        LocalScriptSource.removeEntries(dir, keysOf(targets), false);
                        App.post(() -> {
                            if (!isAdded()) return;
                            dirty = true;
                            Notify.show(doneMsg);
                            bindState();
                        });
                    });
                })
                .create();
        dialog.show();
        LightDialog.apply(dialog);
    }

    /** 弃：只删 json 条目，不删任何文件；本地文件条目记入 discard，扫描不再加回（重置可恢复）。 */
    private void batchDiscardBin() {
        List<JSONObject> targets = selectedBinItems();
        if (targets.isEmpty()) {
            Notify.show(R.string.um_select_first);
            return;
        }
        androidx.appcompat.app.AlertDialog dialog = new MaterialAlertDialogBuilder(requireActivity(), com.fongmi.android.tv.ui.theme.ThemeEngine.dialogOverlayRes())
                .setTitle(R.string.um_discard)
                .setMessage(R.string.um_script_discard_confirm)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.um_batch_drop, (d, w) -> {
                    final String dir = currentDir;
                    final String doneMsg = getString(R.string.um_scripts_discarded, targets.size());
                    Task.execute(() -> {
                        LocalScriptSource.removeEntries(dir, keysOf(targets), true);
                        App.post(() -> {
                            if (!isAdded()) return;
                            dirty = true;
                            Notify.show(doneMsg);
                            bindState();
                        });
                    });
                })
                .create();
        dialog.show();
        LightDialog.apply(dialog);
    }

    private void moveScriptZone(JSONObject item, boolean inBac) {
        Set<String> one = new HashSet<>();
        one.add(item.optString("key"));
        Set<String> none = new HashSet<>();
        runOp(() -> LocalScriptSource.swap(currentDir, inBac ? none : one, inBac ? one : none));
    }

    /** 查看代码：脚本文件本体，编辑保存直接写回文件（上限 2MB，超了不开）。 */
    private void viewScriptCode(File file) {
        if (file.length() > 2L * 1024 * 1024) {
            Notify.show(R.string.um_file_too_large);
            return;
        }
        Task.execute(() -> {
            String text = LocalizeFiles.read(file);
            App.post(() -> {
                if (binding == null) return;
                DialogInterfaceCodeBinding code = DialogInterfaceCodeBinding.inflate(getLayoutInflater());
                code.title.setText(file.getName() + " · " + getString(R.string.iface_code));
                LightDialog.fitCodeArea(code.code);
                code.code.setText(text == null ? "" : text);
                androidx.appcompat.app.AlertDialog dialog = new MaterialAlertDialogBuilder(requireActivity(), com.fongmi.android.tv.ui.theme.ThemeEngine.dialogOverlayRes())
                        .setView(code.getRoot())
                        .create();
                code.negative.setOnClickListener(v -> dialog.dismiss());
                code.positive.setOnClickListener(v -> {
                    String content = code.code.getText() == null ? "" : code.code.getText().toString();
                    dialog.dismiss();
                    Task.execute(() -> {
                        boolean ok = LocalizeFiles.write(file, content);
                        App.post(() -> {
                            if (ok) {
                                dirty = true;
                                Notify.show(R.string.iface_saved);
                            } else {
                                Notify.show(R.string.um_save_failed);
                            }
                        });
                    });
                });
                dialog.show();
            });
        });
    }

    /** 编辑条目：改 store JSON 里这个脚本的条目（key 是条目身份，不许改）；存回后关卡重载生效。 */
    private void editEntryJson(JSONObject item, boolean inBac) {
        DialogInterfaceCodeBinding code = DialogInterfaceCodeBinding.inflate(getLayoutInflater());
        code.title.setText(item.optString("name") + " · " + getString(R.string.iface_code));
        LightDialog.fitCodeArea(code.code);
        String initial;
        try {
            initial = item.toString(2);
        } catch (Exception e) {
            initial = item.toString();
        }
        code.code.setText(initial);
        androidx.appcompat.app.AlertDialog dialog = new MaterialAlertDialogBuilder(requireActivity(), com.fongmi.android.tv.ui.theme.ThemeEngine.dialogOverlayRes())
                .setView(code.getRoot())
                .create();
        code.negative.setOnClickListener(v -> dialog.dismiss());
        code.positive.setOnClickListener(v -> {
            String text = code.code.getText() == null ? "" : code.code.getText().toString();
            JSONObject next;
            try {
                next = new JSONObject(text);
            } catch (Exception e) {
                Notify.show(R.string.iface_code_invalid);
                return;
            }
            String key = item.optString("key");
            if (!key.equals(next.optString("key"))) {
                Notify.show(R.string.iface_code_invalid);
                return;
            }
            List<JSONObject> list = inBac ? bac : sites;
            for (int i = 0; i < list.size(); i++) {
                if (key.equals(list.get(i).optString("key"))) {
                    list.set(i, next);
                    break;
                }
            }
            LocalScriptSource.save(currentDir, sites, bac);
            dirty = true;
            Notify.show(R.string.iface_saved);
            dialog.dismiss();
            bindState();
        });
        dialog.show();
    }

    /**
     * 加载脚本：把这个脚本变成正在用的站点——在停用区先转回启用区 → 切当前
     * 接口到该文件夹的 JSON 接口（未登记先登记）→ 在新接口里找到这个脚本站点
     * setHome + 登记待开标记 → 关卡回首页，首页自查待开补开数据。
     */
    private void loadScript(JSONObject item, boolean inBac) {
        if (TextUtils.isEmpty(currentDir)) return;
        final String dir = currentDir;
        final String key = item.optString("key");
        final File file = fileOf(item);
        Task.execute(() -> {
            if (inBac) {
                Set<String> one = new HashSet<>();
                one.add(key);
                LocalScriptSource.swap(dir, new HashSet<>(), one);
            }
            App.post(() -> switchToScriptSite(dir, key, file));
        });
    }

    private void switchToScriptSite(String dir, String key, File file) {
        Config config = ScriptImport.configFor(new File(dir));
        if (LocalScriptSource.configUrl(dir).equals(VodConfig.getUrl())) {
            finishLoadScript(key, file);
            return;
        }
        VodConfig.load(config, new Callback() {
            @Override
            public void success() {
                finishLoadScript(key, file);
            }

            @Override
            public void error(String msg) {
                Notify.show(R.string.um_script_load_failed);
            }
        });
    }

    private void finishLoadScript(String key, File file) {
        Site site = VodConfig.get().getSite(key);
        if ((site == null || TextUtils.isEmpty(site.getKey())) && file != null) site = ScriptImport.findSite(file);
        if (site == null || TextUtils.isEmpty(site.getKey())) {
            Notify.show(R.string.um_script_load_failed);
            return;
        }
        VodConfig.get().setHome(site);
        VodConfig.get().markImportedHome(site.getKey());
        dirty = false;
        Notify.show(getString(R.string.um_switched, site.getName()));
        UnifiedManageDialog shell = UnifiedManageDialog.find(requireActivity());
        if (shell != null) shell.dismiss();
    }

    /* ---------------- 远程 html URL ---------------- */

    private void showUrlDialog(@Nullable JSONObject editing) {
        if (TextUtils.isEmpty(currentDir)) return;
        DialogScriptUrlBinding b = DialogScriptUrlBinding.inflate(getLayoutInflater());
        b.title.setText(editing == null ? R.string.script_add_url : R.string.script_edit_url);
        if (editing != null) {
            String name = editing.optString("name");
            if (name.endsWith("[url]")) name = name.substring(0, name.length() - 5);
            b.name.setText(name);
            String url = editing.optString("homePage");
            b.url.setText(url);
            b.proxy.setChecked("proxy".equals(editing.optString("proxy"))
                    || url.endsWith("#" + LocalScriptSource.PROXY_KEY));
        }
        Dialog dialog = new MaterialAlertDialogBuilder(requireActivity(), com.fongmi.android.tv.ui.theme.ThemeEngine.dialogOverlayRes())
                .setView(b.getRoot()).create();
        if (dialog.getWindow() != null)
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(ContextCompat.getColor(requireContext(), R.color.transparent)));
        b.delete.setVisibility(editing == null ? View.GONE : View.VISIBLE);
        b.paste.setOnClickListener(v -> pasteInto(b.url));
        b.negative.setOnClickListener(v -> dialog.dismiss());
        b.delete.setOnClickListener(v -> {
            dialog.dismiss();
            final String deleteKey = editing == null ? "" : editing.optString("key");
            if (deleteKey.isEmpty()) return;
            Task.execute(() -> {
                LocalScriptSource.removeUrl(currentDir, deleteKey);
                App.post(() -> {
                    dirty = true;
                    Notify.show(R.string.script_deleted);
                    bindState();
                });
            });
        });
        b.positive.setOnClickListener(v -> {
            String name = b.name.getText().toString().trim();
            String url = b.url.getText().toString().trim();
            if (TextUtils.isEmpty(name)) {
                Notify.show(R.string.script_name_required);
                return;
            }
            if (url.isEmpty()) {
                Notify.show(R.string.script_url_required);
                return;
            }
            boolean proxy = b.proxy.isChecked();
            dialog.dismiss();
            String key = editing == null ? "" : editing.optString("key");
            Task.execute(() -> {
                boolean ok = editing == null
                        ? LocalScriptSource.addUrl(currentDir, name, url, proxy)
                        : LocalScriptSource.updateUrl(currentDir, key, name, url, proxy);
                App.post(() -> {
                    if (!ok) {
                        Notify.show(R.string.script_url_duplicate);
                        return;
                    }
                    dirty = true;
                    Notify.show(R.string.script_url_saved);
                    bindState();
                });
            });
        });
        dialog.show();
    }

    /* ---------------- 导入（落当前包，只认脚本） ---------------- */

    private static final int SCRIPT_CAP = 16 * 1024 * 1024;
    private static final int ZIP_CAP = 64 * 1024 * 1024;

    /** 粘贴按钮：把粘贴板文本填进给定输入框（不自动提交） */
    private void pasteInto(android.widget.EditText field) {
        ClipboardManager cm = (ClipboardManager) requireContext().getSystemService(Context.CLIPBOARD_SERVICE);
        ClipData clip = cm == null ? null : cm.getPrimaryClip();
        if (clip == null || clip.getItemCount() == 0) return;
        CharSequence text = clip.getItemAt(0).coerceToText(requireContext());
        if (TextUtils.isEmpty(text)) return;
        field.setText(text.toString().trim());
        field.setSelection(field.getText().length());
    }

    private void showImportMenu() {
        if (TextUtils.isEmpty(currentDir)) return;
        String[] items = {
                getString(R.string.script_import_remote_script),
                getString(R.string.script_import_local_script),
                getString(R.string.script_import_local_zip),
                getString(R.string.script_import_remote_zip)};
        androidx.appcompat.app.AlertDialog menu = new MaterialAlertDialogBuilder(requireActivity(), com.fongmi.android.tv.ui.theme.ThemeEngine.dialogOverlayRes())
                .setItems(items, (d, which) -> {
                    switch (which) {
                        case 0 -> showRemoteImportDialog(false);
                        case 1 -> FileChooser.from(scriptFileLauncher).show();
                        case 2 -> FileChooser.from(zipFileLauncher).show();
                        case 3 -> showRemoteImportDialog(true);
                    }
                }).create();
        menu.show();
        LightDialog.apply(menu);
    }

    /** 远程导入输入面：与 +url 共用 dialog_script_url，只用地址一栏（名称从地址取，代理不适用） */
    private void showRemoteImportDialog(boolean zip) {
        if (TextUtils.isEmpty(currentDir)) return;
        DialogScriptUrlBinding b = DialogScriptUrlBinding.inflate(getLayoutInflater());
        b.title.setText(zip ? R.string.script_import_remote_zip : R.string.script_import_remote_script);
        ((View) b.name.getParent()).setVisibility(View.GONE);
        b.proxy.setVisibility(View.GONE);
        b.delete.setVisibility(View.GONE);
        Dialog dialog = new MaterialAlertDialogBuilder(requireActivity(), com.fongmi.android.tv.ui.theme.ThemeEngine.dialogOverlayRes())
                .setView(b.getRoot()).create();
        if (dialog.getWindow() != null)
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(ContextCompat.getColor(requireContext(), R.color.transparent)));
        b.paste.setOnClickListener(v -> pasteInto(b.url));
        b.negative.setOnClickListener(v -> dialog.dismiss());
        b.positive.setOnClickListener(v -> {
            String url = b.url.getText().toString().trim();
            if (url.isEmpty()) {
                Notify.show(R.string.script_url_required);
                return;
            }
            Runnable start = () -> {
            dialog.dismiss();
            showImportProgress(R.string.script_import_stage_download);
            Task.execute(() -> {
                RemoteFile file = downloadRemote(url, zip ? ZIP_CAP : SCRIPT_CAP);
                if (file == null) {
                    hideImportProgress();
                    App.post(() -> Notify.show(R.string.script_import_download_failed));
                    return;
                }
                if (zip) setImportStage(R.string.script_import_stage_verify);
                int count = zip ? landZipBytes(file.bytes) : landScriptBytes(file.name, file.bytes);
                hideImportProgress();
                if (zip && count < 0) App.post(() -> Notify.show(R.string.script_import_rejected));
                else afterImport(count);
            });
            };
            if (url.toLowerCase(java.util.Locale.ROOT).startsWith("http://")) {
                // 明文下载可执行脚本：先明确警告，用户确认才继续
                new MaterialAlertDialogBuilder(requireActivity(), com.fongmi.android.tv.ui.theme.ThemeEngine.dialogOverlayRes())
                        .setMessage(R.string.script_import_http_warn)
                        .setPositiveButton(R.string.script_import_http_continue, (d, w) -> start.run())
                        .setNegativeButton(android.R.string.cancel, null)
                        .show();
            } else {
                start.run();
            }
        });
        dialog.show();
    }

    /* ---------------- 导入进度（与脚本弹窗同壳同主题：shape_shell_proxy_dialog + dialogOverlayRes，深浅主题自适应） ---------------- */

    private Dialog importProgress;
    private DialogImportProgressBinding importProgressBinding;

    private void showImportProgress(int stageRes) {
        if (android.os.Looper.myLooper() != android.os.Looper.getMainLooper()) {
            App.post(() -> showImportProgress(stageRes));
            return;
        }
        if (!isAdded()) return;
        dismissImportProgressNow();
        importProgressBinding = DialogImportProgressBinding.inflate(getLayoutInflater());
        importProgressBinding.stage.setText(stageRes);
        importProgress = new MaterialAlertDialogBuilder(requireActivity(), com.fongmi.android.tv.ui.theme.ThemeEngine.dialogOverlayRes())
                .setView(importProgressBinding.getRoot())
                .setCancelable(false)
                .create();
        if (importProgress.getWindow() != null)
            importProgress.getWindow().setBackgroundDrawable(new ColorDrawable(ContextCompat.getColor(requireContext(), R.color.transparent)));
        importProgress.show();
    }

    private void setImportStage(int stageRes) {
        App.post(() -> {
            if (importProgressBinding != null) importProgressBinding.stage.setText(stageRes);
        });
    }

    private void hideImportProgress() {
        App.post(this::dismissImportProgressNow);
    }

    private void dismissImportProgressNow() {
        if (importProgress != null && importProgress.isShowing()) importProgress.dismiss();
        importProgress = null;
        importProgressBinding = null;
    }

    @Override
    public void onDestroyView() {
        dismissImportProgressNow();
        super.onDestroyView();
    }

    private void importLocalFile(Uri uri, boolean zip) {
        if (TextUtils.isEmpty(currentDir)) return;
        String name = displayName(uri);
        showImportProgress(zip ? R.string.script_import_stage_read : R.string.script_import_stage_import);
        Task.execute(() -> {
            try (InputStream in = requireContext().getContentResolver().openInputStream(uri)) {
                if (in == null) throw new IOException("open failed");
                byte[] bytes = readAll(in, zip ? ZIP_CAP : SCRIPT_CAP);
                if (bytes == null) throw new IOException("too large");
                if (zip) setImportStage(R.string.script_import_stage_verify);
                int landed = zip ? landZipBytes(bytes) : landScriptBytes(name, bytes);
                hideImportProgress();
                if (zip && landed < 0) App.post(() -> Notify.show(R.string.script_import_rejected));
                else afterImport(landed);
            } catch (Exception e) {
                hideImportProgress();
                App.post(() -> Notify.show(R.string.script_import_failed));
            }
        });
    }

    private String displayName(Uri uri) {
        String name = null;
        try (android.database.Cursor c = requireContext().getContentResolver().query(uri, null, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int idx = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME);
                if (idx >= 0) name = c.getString(idx);
            }
        } catch (Exception ignored) {
        }
        if (TextUtils.isEmpty(name)) {
            // 只取 Uri 末段作兜底名，不再为了一个名字整文件复制到 cache（旧 getPathFromUri 行为）
            String seg = uri.getLastPathSegment();
            if (!TextUtils.isEmpty(seg)) {
                int slash = Math.max(seg.lastIndexOf('/'), seg.lastIndexOf('\\'));
                name = slash >= 0 ? seg.substring(slash + 1) : seg;
                try {
                    name = Uri.decode(name);
                } catch (Exception ignored) {
                }
            }
        }
        return name;
    }

    /** 单脚本落盘：按扩展名定型（py/js/html，.wv 归 js），基名走 ScriptImport 归一 */
    private int landScriptBytes(String displayName, byte[] bytes) {
        if (bytes == null || bytes.length == 0 || TextUtils.isEmpty(displayName)) return 0;
        String kind = ScriptImport.kindOfName(displayName);
        String base = displayName.substring(Math.max(displayName.lastIndexOf('/'), displayName.lastIndexOf('\\')) + 1);
        if (kind == null) {
            // 无扩展名/扩展名不可判：内容嗅探兜底，判出类型后补上扩展名再归一
            kind = ScriptImport.kindOfContent(bytes);
            if (kind == null) return 0;
            int dot = base.lastIndexOf('.');
            base = (dot > 0 ? base.substring(0, dot) : (base.isEmpty() ? "imported" : base)) + "." + kind;
        }
        String canonical = ScriptImport.canonicalScriptName(base);
        if (canonical.isEmpty()) return 0;
        File dest = ScriptImport.landBytes(new File(currentDir), kind + "/" + canonical, bytes);
        return dest == null ? 0 : 1;
    }

    /** 压缩包落盘：staging 全量校验后整体发布（ScriptImport.landScriptZip），整包拒绝返回 -1 */
    private int landZipBytes(byte[] zipBytes) {
        return ScriptImport.landScriptZip(new File(currentDir), zipBytes, SCRIPT_CAP);
    }

    /** 落盘后统一收尾：重扫当前包让列表立刻更新（dirty 让关窗时重载接口） */
    private void afterImport(int count) {
        if (count <= 0) {
            App.post(() -> Notify.show(R.string.script_import_none));
            return;
        }
        Task.execute(() -> {
            LocalScriptSource.refresh(currentDir);
            App.post(() -> {
                dirty = true;
                Notify.show(getString(R.string.script_imported_count, count));
                bindState();
            });
        });
    }

    private static class RemoteFile {
        byte[] bytes;
        String name;
    }

    /** 远程导入下载：文件名优先 Content-Disposition，其次重定向后的最终 URL，最后原始 URL */
    private static RemoteFile downloadRemote(String url, int cap) {
        try (Response res = OkHttp.newCall(ScriptImport.secureDownloadClient(), url, "script-import").execute()) {
            if (!res.isSuccessful() || res.body() == null) return null;
            byte[] bytes = readAll(res.body().byteStream(), cap);
            if (bytes == null) return null;
            RemoteFile file = new RemoteFile();
            file.bytes = bytes;
            file.name = fileNameFromDisposition(res.header("Content-Disposition"));
            if (TextUtils.isEmpty(file.name)) file.name = fileNameFromUrl(res.request().url().toString());
            if (TextUtils.isEmpty(file.name)) file.name = fileNameFromUrl(url);
            return file;
        } catch (Exception e) {
            return null;
        }
    }

    private static String fileNameFromDisposition(String disposition) {
        if (TextUtils.isEmpty(disposition)) return null;
        String name = null;
        for (String part : disposition.split(";")) {
            String p = part.trim();
            if (p.toLowerCase(java.util.Locale.ROOT).startsWith("filename*=")) {
                String v = p.substring("filename*=".length());
                int tick = v.indexOf("''");
                if (tick >= 0) v = v.substring(tick + 2);
                name = v;
                break;
            }
            if (p.toLowerCase(java.util.Locale.ROOT).startsWith("filename=")) {
                name = p.substring("filename=".length());
            }
        }
        if (name == null) return null;
        name = name.trim();
        if (name.length() >= 2 && name.startsWith("\"") && name.endsWith("\"")) name = name.substring(1, name.length() - 1);
        try {
            name = Uri.decode(name);
        } catch (Exception ignored) {
        }
        int slash = Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\'));
        if (slash >= 0) name = name.substring(slash + 1);
        return name.isEmpty() ? null : name;
    }

    /** 读满输入流；超过 cap 返回 null（不落半截文件） */
    private static byte[] readAll(InputStream in, int cap) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) != -1) {
            out.write(buf, 0, n);
            if (out.size() > cap) return null;
        }
        return out.toByteArray();
    }

    private static String fileNameFromUrl(String url) {
        String s = url;
        int cut = s.indexOf('#');
        if (cut >= 0) s = s.substring(0, cut);
        cut = s.indexOf('?');
        if (cut >= 0) s = s.substring(0, cut);
        int slash = s.lastIndexOf('/');
        String name = slash >= 0 ? s.substring(slash + 1) : s;
        if (name.isEmpty()) return null;
        try {
            name = Uri.decode(name);
        } catch (Exception ignored) {
        }
        return name.isEmpty() ? null : name;
    }

    /* ---------------- 两栏列表 ---------------- */

    private class ItemAdapter extends RecyclerView.Adapter<ItemAdapter.Holder> {

        private boolean inBac;
        private int pad;
        private List<JSONObject> items = new ArrayList<>();

        void setItems(List<JSONObject> items, boolean bac) {
            this.items = items;
            this.inBac = bac;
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
                b.edgeIcon1.setVisibility(View.GONE);
                return;
            }
            JSONObject item = items.get(position);
            String key = item.optString("key");
            boolean selected = (inBac ? bacSel : keepSel).contains(key);
            b.getRoot().setBackgroundResource(right ? R.drawable.selector_bullet_cell_right : R.drawable.selector_bullet_cell_left);
            b.getRoot().setSelected(selected);
            // 单击焦点（修改点8a，同卡1）：被点格 activated 高亮，与勾选态相互独立
            b.getRoot().setActivated(key.equals(focusKey));
            b.cap.setVisibility(View.VISIBLE);
            b.name.setVisibility(View.VISIBLE);
            b.name.setGravity(right ? Gravity.RIGHT : Gravity.LEFT);
            b.name.setText(item.optString("name"));
            b.edgeIcon1.setImageResource(R.drawable.ic_git_cloud_edit);
            b.edgeIcon1.setVisibility(LocalScriptSource.isEditable(item) ? View.VISIBLE : View.GONE);
            b.edgeIcon1.setOnClickListener(v -> showUrlDialog(item));
            b.getRoot().setOnClickListener(v -> toggle(inBac, key));
            b.getRoot().setOnLongClickListener(v -> {
                showScriptMenu(item, inBac);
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
