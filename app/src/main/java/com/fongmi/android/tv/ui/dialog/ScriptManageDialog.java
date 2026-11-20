package com.fongmi.android.tv.ui.dialog;

import android.app.Activity;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.Pair;
import android.view.Gravity;
import android.view.View;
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
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewbinding.ViewBinding;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.R;
import com.fongmi.android.tv.api.config.VodConfig;
import com.fongmi.android.tv.bean.Config;
import com.fongmi.android.tv.databinding.AdapterScriptItemBinding;
import com.fongmi.android.tv.databinding.DialogScriptManageBinding;
import com.fongmi.android.tv.databinding.DialogImportProgressBinding;
import com.fongmi.android.tv.databinding.DialogScriptUrlBinding;
import com.fongmi.android.tv.impl.Callback;
import com.fongmi.android.tv.ui.custom.CustomRecyclerView;
import com.fongmi.android.tv.utils.FileChooser;
import com.fongmi.android.tv.utils.LocalScriptSource;
import com.fongmi.android.tv.utils.Notify;
import com.fongmi.android.tv.utils.ResUtil;
import com.fongmi.android.tv.utils.ScriptImport;
import com.fongmi.android.tv.utils.Task;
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
 * 脚本管理：外观与按钮风格参照「登录态学习窗口」，两栏站点交换参照 AVBox xbox 的
 * SiteManagePage。支持多个脚本文件夹、分类筛选、上下栏全选/反选、上移/下移、
 * 位置互换、在线 html 录入与编辑（名称 / url / 代理）。
 *
 * 所有改动即时写回目录下「脚本扫描.json」，脚本文件本身一个字节不动。
 */
public final class ScriptManageDialog extends BaseAlertDialog {

    private DialogScriptManageBinding binding;
    private Runnable callback;
    private String currentDir = "";
    private String filter = "all";
    private boolean dirty;
    private List<JSONObject> sites = new ArrayList<>();
    private List<JSONObject> bac = new ArrayList<>();
    private final Set<String> keepSel = new LinkedHashSet<>();
    private final Set<String> bacSel = new LinkedHashSet<>();
    private final List<MaterialButton> filterChips = new ArrayList<>();
    private final String[] filters = {"all", "py", "js", "html", "url"};
    private ItemAdapter keepAdapter;
    private ItemAdapter bacAdapter;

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

    public static void show(Fragment fragment) {
        show(fragment.requireActivity(), null);
    }

    public static void show(FragmentActivity activity, Runnable callback) {
        for (Fragment f : activity.getSupportFragmentManager().getFragments())
            if (f instanceof ScriptManageDialog && f.isAdded() && !f.isRemoving()) return;
        ScriptManageDialog dialog = new ScriptManageDialog();
        dialog.callback = callback;
        dialog.show(activity.getSupportFragmentManager(), "ScriptManageDialog");
    }

    @Override
    protected ViewBinding getBinding() {
        return binding = DialogScriptManageBinding.inflate(getLayoutInflater());
    }

    @Override
    protected MaterialAlertDialogBuilder getBuilder() {
        return new MaterialAlertDialogBuilder(requireActivity(), com.fongmi.android.tv.ui.theme.ThemeEngine.dialogOverlayRes())
                .setView(getBinding().getRoot());
    }

    /** 窗口参数在 show 之前定好，避免首帧居中后跳位（A 类 bug） */
    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        Dialog dialog = super.onCreateDialog(savedInstanceState);
        configureWindow(dialog);
        return dialog;
    }

    private void configureWindow(Dialog dialog) {
        if (dialog == null || dialog.getWindow() == null) return;
        Window window = dialog.getWindow();
        WindowManager.LayoutParams params = window.getAttributes();
        boolean land = ResUtil.isLand(requireContext());
        params.width = (int) (ResUtil.getScreenWidth(requireContext()) * 0.96f);
        params.height = (int) (ResUtil.getScreenHeight(requireContext()) * (land ? 0.96f : 0.90f));
        params.gravity = Gravity.CENTER;
        window.setBackgroundDrawable(new ColorDrawable(ContextCompat.getColor(requireContext(), R.color.transparent)));
        window.getDecorView().setPadding(0, 0, 0, 0);
        window.clearFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM);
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

    @Override
    public void onStart() {
        super.onStart();
        configureWindow(getDialog()); // 幂等兜底，同值不产生可见跳变
        applyColumnLayout();
    }

    @Override
    public void onConfigurationChanged(@NonNull android.content.res.Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        configureWindow(getDialog());
        applyColumnLayout();
    }

    /** 始终左右两列；横竖屏只由窗口尺寸与图标密度适配，不再切上下布局。 */
    private void applyColumnLayout() {
        if (binding == null) return;
        binding.columns.setOrientation(LinearLayoutCompat.HORIZONTAL);
        LinearLayoutCompat.LayoutParams cp =
                (LinearLayoutCompat.LayoutParams) binding.columns.getLayoutParams();
        cp.height = 0;
        cp.weight = 1f;
        binding.columns.setLayoutParams(cp);
        for (LinearLayoutCompat col : new LinearLayoutCompat[]{binding.keepColumn, binding.bacColumn}) {
            LinearLayoutCompat.LayoutParams lp = (LinearLayoutCompat.LayoutParams) col.getLayoutParams();
            lp.width = 0;
            lp.height = ViewGroup.LayoutParams.MATCH_PARENT;
            lp.weight = 1f;
            col.setLayoutParams(lp);
        }
        for (CustomRecyclerView rv : new CustomRecyclerView[]{binding.keepRecycler, binding.bacRecycler}) {
            LinearLayoutCompat.LayoutParams lp = (LinearLayoutCompat.LayoutParams) rv.getLayoutParams();
            lp.height = 0;
            lp.weight = 1f;
            rv.setLayoutParams(lp);
            rv.setMaxHeight(0);
        }
    }

    @Override
    protected void initView() {
        keepAdapter = new ItemAdapter(false);
        bacAdapter = new ItemAdapter(true);
        binding.keepRecycler.setItemAnimator(null);
        binding.bacRecycler.setItemAnimator(null);
        binding.keepRecycler.setAdapter(keepAdapter);
        binding.bacRecycler.setAdapter(bacAdapter);
        buildRows();
        applyColumnLayout();
        bindState();
    }

    @Override
    protected void initEvent() {
        binding.reset.setOnClickListener(v -> onTool(1));
        binding.refresh.setOnClickListener(v -> {
            if (TextUtils.isEmpty(currentDir)) return;
            dirty = true;
            Task.execute(() -> {
                LocalScriptSource.refresh(currentDir);
                App.post(this::bindState);
            });
        });
        binding.negative.setOnClickListener(v -> dismiss());
        binding.positive.setOnClickListener(v -> onPositive());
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

        // 第 5 行：固定 264dp 一行；「全」「反」分列栏名两侧，图标与文字同尺寸
        addText(binding.actionLeft, "全", v -> onSelect(0), 0);
        addLabel(binding.actionLeft, R.string.script_work_label, 2);
        addText(binding.actionLeft, "反", v -> onSelect(1), 2);
        addIcon(binding.actionCenter, R.drawable.ic_player_button_up, v -> onTool(3), 0);
        addIcon(binding.actionCenter, R.drawable.ic_script_swap, v -> onTool(2), 6);
        addIcon(binding.actionCenter, R.drawable.ic_player_button_down, v -> onTool(4), 6);
        addText(binding.actionRight, "全", v -> onSelect(2), 0);
        addLabel(binding.actionRight, R.string.script_bin_label, 2);
        addText(binding.actionRight, "反", v -> onSelect(3), 2);
    }

    /** 图标按钮：固定 24dp，与文字按钮同尺寸；gapDp 由调用方给定，不动态算。 */
    private void addIcon(LinearLayoutCompat row, int icon, View.OnClickListener click, int gapDp) {
        AppCompatImageView view = new AppCompatImageView(requireContext());
        view.setImageResource(icon);
        view.setScaleType(android.widget.ImageView.ScaleType.CENTER);
        view.setPadding(dp(3), dp(3), dp(3), dp(3));
        view.setFocusable(true);
        view.setColorFilter(ContextCompat.getColor(requireContext(), R.color.dialog_text_button));
        view.setOnClickListener(click);
        LinearLayoutCompat.LayoutParams lp = new LinearLayoutCompat.LayoutParams(dp(24), dp(24));
        lp.setMarginStart(dp(gapDp));
        row.addView(view, lp);
    }

    /** 「全」「反」纯文字按钮：14sp、固定 24dp，无任何文字提示。 */
    private void addText(LinearLayoutCompat row, String text, View.OnClickListener click, int gapDp) {
        android.widget.TextView view = new android.widget.TextView(requireContext());
        view.setText(text);
        view.setSingleLine(true);
        view.setGravity(Gravity.CENTER);
        view.setTextSize(14);
        view.setTextColor(ContextCompat.getColor(requireContext(), R.color.dialog_text_button));
        view.setFocusable(true);
        view.setOnClickListener(click);
        LinearLayoutCompat.LayoutParams lp = new LinearLayoutCompat.LayoutParams(dp(24), dp(24));
        lp.setMarginStart(dp(gapDp));
        row.addView(view, lp);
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
        keepAdapter.setItems(keep);
        bacAdapter.setItems(gone);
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
        if (!keepSel.isEmpty())
            LocalScriptSource.reorder(currentDir, keepSel, up, false, keysOf(visible(sites)));
        if (!bacSel.isEmpty())
            LocalScriptSource.reorder(currentDir, bacSel, up, true, keysOf(visible(bac)));
    }

    private void onSelect(int idx) {
        List<JSONObject> list = idx < 2 ? visible(sites) : visible(bac);
        Set<String> target = idx < 2 ? keepSel : bacSel;
        boolean invert = idx == 1 || idx == 3;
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
        keepAdapter.notifyDataSetChanged();
        bacAdapter.notifyDataSetChanged();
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
        Set<String> sel = inBac ? bacSel : keepSel;
        if (!sel.remove(key)) sel.add(key);
        keepAdapter.notifyDataSetChanged();
        bacAdapter.notifyDataSetChanged();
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

    private void onPositive() {
        boolean changed = dirty;
        dismiss();
        if (callback != null) callback.run();
        if (changed && LocalScriptSource.isStoreUrl(VodConfig.getUrl())) {
            VodConfig.load(VodConfig.get().getConfig(), new Callback() {
                @Override
                public void success() {
                    Notify.show(R.string.script_reloaded);
                }
            });
        }
    }

    /* ---------------- 两栏列表 ---------------- */

    private class ItemAdapter extends RecyclerView.Adapter<ItemAdapter.Holder> {

        private final boolean inBac;
        private List<JSONObject> items = new ArrayList<>();

        ItemAdapter(boolean inBac) {
            this.inBac = inBac;
        }

        void setItems(List<JSONObject> items) {
            this.items = items;
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new Holder(AdapterScriptItemBinding.inflate(getLayoutInflater(), parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull Holder holder, int position) {
            JSONObject item = items.get(position);
            String key = item.optString("key");
            boolean selected = (inBac ? bacSel : keepSel).contains(key);
            holder.binding.getRoot().setSelected(selected);
            holder.binding.name.setText(item.optString("name"));
            holder.binding.edit.setVisibility(LocalScriptSource.isEditable(item) ? View.VISIBLE : View.GONE);
            holder.binding.getRoot().setOnClickListener(v -> toggle(inBac, key));
            holder.binding.edit.setOnClickListener(v -> showUrlDialog(item));
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        class Holder extends RecyclerView.ViewHolder {
            final AdapterScriptItemBinding binding;

            Holder(AdapterScriptItemBinding binding) {
                super(binding.getRoot());
                this.binding = binding;
            }
        }
    }
}
