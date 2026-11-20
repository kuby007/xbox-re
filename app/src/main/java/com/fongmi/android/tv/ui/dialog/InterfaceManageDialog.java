package com.fongmi.android.tv.ui.dialog;

import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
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
import com.fongmi.android.tv.utils.Notify;
import com.fongmi.android.tv.utils.ResUtil;
import com.fongmi.android.tv.utils.localize.InterfaceParser;
import com.fongmi.android.tv.utils.localize.InterfaceRegistry;
import com.fongmi.android.tv.utils.localize.InterfaceWorkState;
import com.fongmi.android.tv.utils.localize.LocalizeEngine;
import com.fongmi.android.tv.utils.localize.LocalizeSetting;
import com.github.catvod.utils.Task;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 接口管理：脚本管理同框架的单屏界面。接口分上线 / 下线两层（长按切换），
 * 点名加载为焦点接口；下方按 spider/sites/lives 解析结果管理工作区与回收站，
 * 操作即时落盘，本地化以编辑结果为准。
 */
public final class InterfaceManageDialog extends BaseAlertDialog {

    private DialogInterfaceManageBinding binding;
    private Runnable callback;
    private final List<InterfaceRegistry.Entry> entries = new ArrayList<>();
    private final Map<String, InterfaceParser.Parsed> parsedCache = new HashMap<>();
    private InterfaceRegistry.Entry focus;
    private InterfaceParser.Parsed parsed;
    private InterfaceWorkState workState;
    private final List<String> workIds = new ArrayList<>();
    private final List<String> recIds = new ArrayList<>();
    private final Set<String> selWork = new LinkedHashSet<>();
    private final Set<String> selRec = new LinkedHashSet<>();
    private String cat = "全部";
    private boolean zoneWork = true;
    private boolean loadingFocus;
    private boolean loadFailed;
    private Map<String, LocalizeEngine.PackageInfo> packages = new HashMap<>();
    private ItemAdapter adapter;

    public static void show(FragmentActivity activity, Runnable callback) {
        for (Fragment f : activity.getSupportFragmentManager().getFragments())
            if (f instanceof InterfaceManageDialog && f.isAdded() && !f.isRemoving()) return;
        InterfaceManageDialog dialog = new InterfaceManageDialog();
        dialog.callback = callback;
        dialog.show(activity.getSupportFragmentManager(), "InterfaceManageDialog");
    }

    @Override
    protected ViewBinding getBinding() {
        return binding = DialogInterfaceManageBinding.inflate(getLayoutInflater());
    }

    @Override
    protected MaterialAlertDialogBuilder getBuilder() {
        return new MaterialAlertDialogBuilder(requireActivity(), ThemeEngine.dialogOverlayRes())
                .setView(getBinding().getRoot());
    }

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
        configureWindow(getDialog());
    }

    @Override
    public void onDestroyView() {
        persist();
        super.onDestroyView();
    }

    @Override
    protected void initView() {
        adapter = new ItemAdapter();
        binding.grid.setAdapter(adapter);
        // 间距照脚本管理口径走 Decoration（格子本身不带 margin）：列间 8dp、行间 8dp、外侧齐平
        binding.grid.addItemDecoration(new RecyclerView.ItemDecoration() {
            @Override
            public void getItemOffsets(@NonNull Rect outRect, @NonNull View view, @NonNull RecyclerView parent, @NonNull RecyclerView.State state) {
                int gap = ResUtil.dp2px(4);
                int span = parent.getChildAdapterPosition(view) % 2;
                outRect.left = span == 0 ? 0 : gap;
                outRect.right = span == 0 ? gap : 0;
                outRect.bottom = ResUtil.dp2px(8);
            }
        });
        entries.addAll(InterfaceRegistry.load());
        packages = LocalizeEngine.scanPackages();
        if (!entries.isEmpty()) setFocus(entries.get(0));
        else renderAll();
    }

    @Override
    protected void initEvent() {
        binding.pathBtn.setOnClickListener(v -> showPath());
        binding.addBtn.setOnClickListener(v -> InterfaceAddDialog.show(requireActivity(), this::reloadEntries));
        binding.detailBtn.setOnClickListener(v -> onDetailAction());
        binding.urlText.setOnClickListener(v -> {
            if (focus != null) copy(focus.url, R.string.iface_copy_url);
        });
        binding.zoneWork.setOnClickListener(v -> {
            zoneWork = true;
            renderGrid();
            renderZones();
        });
        binding.zoneRec.setOnClickListener(v -> {
            zoneWork = false;
            renderGrid();
            renderZones();
        });
        binding.allWork.setOnClickListener(v -> selectVisible(true, true));
        binding.invWork.setOnClickListener(v -> selectVisible(true, false));
        binding.allRec.setOnClickListener(v -> selectVisible(false, true));
        binding.invRec.setOnClickListener(v -> selectVisible(false, false));
        binding.moveUp.setOnClickListener(v -> reorder(true));
        binding.moveDown.setOnClickListener(v -> reorder(false));
        binding.swap.setOnClickListener(v -> swap());
        binding.batchBtn.setOnClickListener(v -> InterfaceBatchDialog.show(requireActivity(), () -> {
            packages = LocalizeEngine.scanPackages();
            renderDetail();
        }));
        binding.negative.setOnClickListener(v -> dismiss());
        binding.positive.setOnClickListener(v -> {
            persist();
            if (callback != null) callback.run();
            dismiss();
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

    private void setFocus(InterfaceRegistry.Entry entry) {
        persist();
        focus = entry;
        cat = "全部";
        zoneWork = true;
        selWork.clear();
        selRec.clear();
        workState = InterfaceWorkState.load(entry.url);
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
            for (InterfaceParser.Frag frag : parsed.frags) workIds.add(frag.id);
            return;
        }
        for (String id : workState.work) if (parsed.frag(id) != null) workIds.add(id);
        for (String id : workState.rec) if (parsed.frag(id) != null) recIds.add(id);
        Set<String> known = new LinkedHashSet<>(workIds);
        known.addAll(recIds);
        for (InterfaceParser.Frag frag : parsed.frags) if (!known.contains(frag.id)) workIds.add(frag.id);
    }

    private void persist() {
        if (focus == null || workState == null || parsed == null) return;
        workState.work = new ArrayList<>(workIds);
        workState.rec = new ArrayList<>(recIds);
        workState.initialized = true;
        workState.save(focus.url);
    }

    // ---------------------------------------------------------------- 渲染

    private void renderAll() {
        renderLayers();
        renderDetail();
        renderCats();
        renderZones();
        renderGrid();
    }

    private void renderLayers() {
        binding.onlineList.removeAllViews();
        binding.offlineList.removeAllViews();
        for (InterfaceRegistry.Entry entry : entries) {
            MaterialButton chip = makeChip(entry.name, entry == focus, false);
            chip.setOnClickListener(v -> setFocus(entry));
            chip.setOnLongClickListener(v -> {
                toggleOnline(entry);
                return true;
            });
            (entry.reg ? binding.onlineList : binding.offlineList).addView(chip);
        }
    }

    private void toggleOnline(InterfaceRegistry.Entry entry) {
        InterfaceRegistry.setOnline(entry, !entry.reg);
        Notify.show(entry.name + " " + getString(entry.reg ? R.string.iface_online_done : R.string.iface_offline_done));
        renderLayers();
    }

    private void renderDetail() {
        if (focus == null) {
            binding.detailBtn.setText(R.string.iface_localize);
            binding.urlText.setText("");
            return;
        }
        LocalizeEngine.PackageInfo info = packages.get(focus.url);
        boolean local = LocalizeEngine.isLocalUrl(focus.url);
        binding.detailBtn.setText(info != null || local ? R.string.iface_localized_path : R.string.iface_localize);
        binding.urlText.setText(focus.url);
    }

    private void onDetailAction() {
        if (focus == null) return;
        LocalizeEngine.PackageInfo info = packages.get(focus.url);
        if (info != null && info.jsonFile != null) copy(info.jsonFile.getAbsolutePath(), R.string.iface_copy_path);
        else if (LocalizeEngine.isLocalUrl(focus.url)) copy(focus.url, R.string.iface_copy_path);
        else runLocalize();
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
            chip.setOnClickListener(v -> {
                cat = c;
                renderCats();
                renderGrid();
            });
            binding.catsList.addView(chip);
        }
    }

    private void renderZones() {
        styleZone(binding.zoneWork, zoneWork);
        styleZone(binding.zoneRec, !zoneWork);
    }

    private void styleZone(View view, boolean active) {
        com.google.android.material.textview.MaterialTextView text = (com.google.android.material.textview.MaterialTextView) view;
        text.setTextColor(ContextCompat.getColor(requireContext(), active ? R.color.dialog_text_button : R.color.sync_device_subtext));
        text.setTypeface(null, active ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
    }

    private void renderGrid() {
        List<InterfaceParser.Frag> visible = visibleFrags(zoneWork);
        adapter.submit(visible);
        if (loadingFocus) {
            binding.emptyText.setText(R.string.iface_loading);
            binding.emptyText.setVisibility(View.VISIBLE);
        } else if (loadFailed) {
            binding.emptyText.setText(R.string.iface_load_failed);
            binding.emptyText.setVisibility(View.VISIBLE);
        } else if (visible.isEmpty()) {
            binding.emptyText.setText(zoneWork ? R.string.iface_empty_cat : R.string.iface_empty_recycle);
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

    // ---------------------------------------------------------------- 路径设置

    private void showPath() {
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
            Notify.show(R.string.iface_saved);
            dialog.dismiss();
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

    private final class ItemAdapter extends RecyclerView.Adapter<ItemAdapter.Holder> {

        private List<InterfaceParser.Frag> items = new ArrayList<>();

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
            Set<String> sel = zoneWork ? selWork : selRec;
            holder.binding.getRoot().setSelected(sel.contains(frag.id));
            holder.binding.getRoot().setOnClickListener(v -> {
                if (sel.contains(frag.id)) sel.remove(frag.id);
                else sel.add(frag.id);
                notifyItemChanged(holder.getBindingAdapterPosition());
            });
            holder.binding.getRoot().setOnLongClickListener(v -> {
                openCode(frag);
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
