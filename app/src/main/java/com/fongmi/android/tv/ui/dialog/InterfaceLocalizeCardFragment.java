package com.fongmi.android.tv.ui.dialog;

import android.app.Activity;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.LayoutInflater;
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

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.databinding.AdapterInterfaceItemBinding;
import com.fongmi.android.tv.databinding.DialogInterfaceCodeBinding;
import com.fongmi.android.tv.databinding.DialogInterfaceManageBinding;
import com.fongmi.android.tv.databinding.DialogInterfacePathBinding;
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
 * 接口 chip；行3 地址；行4 分类 chips；行5 工具行与行6 左右双列（左工作区、
 * 右回收站）整体同脚本管理。spider/sites/lives 解析结果在两区之间管理，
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
    private Map<String, LocalizeEngine.PackageInfo> packages = new HashMap<>();
    private ItemAdapter workAdapter;
    private ItemAdapter recAdapter;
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
        workAdapter = new ItemAdapter(true);
        recAdapter = new ItemAdapter(false);
        binding.workRecycler.setAdapter(workAdapter);
        binding.recRecycler.setAdapter(recAdapter);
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

    /** 工具行照脚本管理代码构建：左 全/工作区/反 · 中 ↑⇄↓ · 右 全/回收站/反。 */
    private void buildToolbar() {
        addText(binding.actionLeft, getString(R.string.iface_all), v -> selectVisible(true, true), 0);
        addLabel(binding.actionLeft, R.string.script_work_label, 0);
        addText(binding.actionLeft, getString(R.string.iface_invert), v -> selectVisible(true, false), 0);
        addIcon(binding.actionCenter, R.drawable.ic_player_button_up, v -> reorder(true), 0);
        addIcon(binding.actionCenter, R.drawable.ic_script_swap, v -> swap(), 6);
        addIcon(binding.actionCenter, R.drawable.ic_player_button_down, v -> reorder(false), 6);
        addText(binding.actionRight, getString(R.string.iface_all), v -> selectVisible(false, true), 0);
        addLabel(binding.actionRight, R.string.script_bin_label, 0);
        addText(binding.actionRight, getString(R.string.iface_invert), v -> selectVisible(false, false), 0);
    }

    /** 图标按钮：固定 24dp，与文字按钮同尺寸；gapDp 由调用方给定（照脚本管理）。 */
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

    /** 「全」「反」纯文字按钮：14sp、固定 24dp（照脚本管理）。 */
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
    }

    /** 添加已注册接口：弹窗列出名册，选中即成为本卡的管理对象（显示在后面的当前接口 chip 上）。 */
    private void showRegisteredPicker() {
        if (entries.isEmpty()) {
            Notify.show(R.string.um_add_please);
            return;
        }
        List<String> names = new ArrayList<>();
        for (InterfaceRegistry.Entry e : entries) names.add(e.name);
        androidx.appcompat.app.AlertDialog picker = new MaterialAlertDialogBuilder(requireActivity(), ThemeEngine.dialogOverlayRes())
                .setTitle(R.string.um_add_registered)
                .setItems(names.toArray(new CharSequence[0]), (d, w) -> setFocus(entries.get(w)))
                .create();
        picker.show();
        LightDialog.apply(picker);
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
        reconcile();
        renderAll();
        if (parsed == null) {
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
    }

    /** 工作状态与最新解析结果对账：已知次序保留，新条目进工作区尾，消失条目剔除。 */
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
        // 本地包同脚本口径：工作区/回收站划分与编辑即时写回包内 JSON（黑名单进 sites_bac/lives_bac）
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

    /** 把当前工作区/回收站划分与编辑态写回本地包 JSON 本身；其他顶层参数原文保留。 */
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
    }

    /** 左右双列同时渲染：左列工作区、右列回收站（同脚本管理），空区就是空列。 */
    private void renderGrid() {
        workAdapter.submit(visibleFrags(true));
        recAdapter.submit(visibleFrags(false));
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

    /** 只在各自区、当前分类可见序列内挪一格；两区同时各挪各的。 */
    private void reorder(boolean up) {
        reorderZone(workIds, selWork, up);
        reorderZone(recIds, selRec, up);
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
        DialogInterfacePathBinding path = DialogInterfacePathBinding.inflate(getLayoutInflater());
        path.path.setText(LocalizeSetting.getPath());
        path.liveSnapshot.setChecked(LocalizeSetting.isLiveSnapshot());
        path.warmAll.setChecked(LocalizeSetting.isWarmAll());
        final int[] mode = {LocalizeSetting.getRefreshMode()};
        final Runnable[] renderMode = new Runnable[1];
        renderMode[0] = () -> {
            path.modeRow.removeAllViews();
            String[] labels = {getString(R.string.iface_mode_overwrite), getString(R.string.iface_mode_save_as)};
            for (int i = 0; i < labels.length; i++) {
                final int m = i;
                MaterialButton chip = makeChip(labels[i], mode[0] == i, false);
                chip.setOnClickListener(v -> {
                    mode[0] = m;
                    renderMode[0].run();
                });
                path.modeRow.addView(chip);
            }
        };
        renderMode[0].run();
        androidx.appcompat.app.AlertDialog dialog = new MaterialAlertDialogBuilder(requireActivity(), ThemeEngine.dialogOverlayRes())
                .setView(path.getRoot())
                .create();
        path.negative.setOnClickListener(v -> dialog.dismiss());
        path.positive.setOnClickListener(v -> {
            LocalizeSetting.setPath(path.path.getText() == null ? "" : path.path.getText().toString());
            LocalizeSetting.setRefreshMode(mode[0]);
            LocalizeSetting.setLiveSnapshot(path.liveSnapshot.isChecked());
            LocalizeSetting.setWarmAll(path.warmAll.isChecked());
            packages = LocalizeEngine.scanPackages();
            renderDetail();
            dialog.dismiss();
            // 设置与执行放一起：保存设置后立即按当前工作区/回收站划分执行本地化
            runLocalize();
        });
        dialog.show();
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
     * 转回收站或转工作区 / 分享站点（复制条目代码）/ 删除站点（仅本地接口，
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

    /** 加载站点：回收站先转回工作区 → 切当前接口到本接口 → setHome + 待开标记 → 关卡回首页补开数据。 */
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

        private final boolean work;
        private List<InterfaceParser.Frag> items = new ArrayList<>();

        ItemAdapter(boolean work) {
            this.work = work;
        }

        void submit(List<InterfaceParser.Frag> list) {
            items = list;
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new Holder(AdapterInterfaceItemBinding.inflate(getLayoutInflater(), parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull Holder holder, int position) {
            InterfaceParser.Frag frag = items.get(position);
            String suffix = "[" + tagOf(frag) + "]";
            holder.binding.name.setText(frag.label.endsWith(suffix) ? frag.label : frag.label + " " + suffix);
            Set<String> sel = work ? selWork : selRec;
            holder.binding.getRoot().setSelected(sel.contains(frag.id));
            holder.binding.getRoot().setOnClickListener(v -> {
                if (sel.contains(frag.id)) sel.remove(frag.id);
                else sel.add(frag.id);
                notifyItemChanged(holder.getBindingAdapterPosition());
            });
            holder.binding.getRoot().setOnLongClickListener(v -> {
                showSiteMenu(frag);
                return true;
            });
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        final class Holder extends RecyclerView.ViewHolder {
            final AdapterInterfaceItemBinding binding;

            Holder(AdapterInterfaceItemBinding binding) {
                super(binding.getRoot());
                this.binding = binding;
            }
        }
    }
}
