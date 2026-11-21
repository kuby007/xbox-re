package com.fongmi.android.tv.ui.dialog;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.api.CatSource;
import com.fongmi.android.tv.databinding.AdapterInterfaceEntryBinding;
import com.fongmi.android.tv.databinding.DialogInterfaceCardBinding;
import com.fongmi.android.tv.ui.theme.ThemeEngine;
import com.fongmi.android.tv.utils.LocalScriptSource;
import com.fongmi.android.tv.utils.Notify;
import com.fongmi.android.tv.utils.ResUtil;
import com.fongmi.android.tv.utils.localize.InterfaceRegistry;
import com.fongmi.android.tv.utils.localize.LocalizeEngine;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 接口管理卡（统一管理卡的卡1）：已注册接口的单列名册。
 * 来源行（本地包 / 在线接口 / 本地脚本→卡3）+ 分类行（全部 / 脚本 / 本地包 /
 * 影视源 / 猫源 / 未本地）+ 全图标工具行（全选 / 上移 / 隐藏 / 中钮 / 显示 /
 * 下移 / 反选；中钮在「未本地」分类下是加入本地，其余是永久删除）。
 * 显 / 隐即上线 / 下线；排序即时写回名册（可见即可得）；种类按来源实时判定
 * （脚本文件夹 = LocalScriptSource 的 store 地址，猫源 = CatSource.isBundle），
 * 本地 / 未本地按本地化包与地址形态实时判定，不落额外状态。
 * 永久删除 = 名册注销 + Config 真删除 + 工作状态清理 + 本地化包一并删除（带确认）。
 */
public final class InterfaceManageCardFragment extends Fragment {

    private static final String SRC_LOCAL = "local";
    private static final String SRC_ONLINE = "online";
    private static final String[] CATS = {"all", "script", "local", "vod", "cat", "unloc"};

    private DialogInterfaceCardBinding binding;
    private final List<InterfaceRegistry.Entry> entries = new ArrayList<>();
    private final List<InterfaceRegistry.Entry> display = new ArrayList<>();
    private final Set<String> selected = new LinkedHashSet<>();
    private Map<String, LocalizeEngine.PackageInfo> packages = new HashMap<>();
    private final List<MaterialButton> sourceChips = new ArrayList<>();
    private final List<MaterialButton> catChips = new ArrayList<>();
    private String source = SRC_ONLINE;
    private String cat = "all";
    private EntryAdapter adapter;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        binding = DialogInterfaceCardBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        adapter = new EntryAdapter();
        binding.list.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.list.setItemAnimator(null);
        binding.list.setAdapter(adapter);
        buildChips();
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
        Set<String> alive = new LinkedHashSet<>();
        for (InterfaceRegistry.Entry e : entries) alive.add(e.url);
        selected.retainAll(alive);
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

    private boolean sourceVisible(InterfaceRegistry.Entry e) {
        return SRC_LOCAL.equals(source) ? isLocal(e) : !LocalizeEngine.isLocalUrl(e.url);
    }

    private boolean catVisible(InterfaceRegistry.Entry e) {
        switch (cat) {
            case "script":
                return isScript(e);
            case "local":
                return isLocal(e);
            case "vod":
                return !isScript(e) && !isCat(e);
            case "cat":
                return isCat(e);
            case "unloc":
                return !isLocal(e);
            default:
                return true;
        }
    }

    private void render() {
        if (binding == null) return;
        display.clear();
        for (InterfaceRegistry.Entry e : entries) if (sourceVisible(e) && catVisible(e)) display.add(e);
        adapter.notifyDataSetChanged();
        binding.empty.setVisibility(display.isEmpty() ? View.VISIBLE : View.GONE);
        binding.list.setVisibility(display.isEmpty() ? View.GONE : View.VISIBLE);
        boolean toLocal = "unloc".equals(cat);
        binding.toolMid.setImageResource(toLocal ? R.drawable.ic_git_cloud_download : R.drawable.ic_action_delete);
        binding.toolMid.setContentDescription(getString(toLocal ? R.string.um_add_local : R.string.um_delete));
        for (int i = 0; i < sourceChips.size(); i++) applyChip(sourceChips.get(i), i == 0 ? SRC_LOCAL.equals(source) : SRC_ONLINE.equals(source));
        for (int i = 0; i < catChips.size(); i++) applyChip(catChips.get(i), CATS[i].equals(cat));
    }

    // ---------------------------------------------------------------- 顶部两行 chips

    private void buildChips() {
        String[] srcLabels = {getString(R.string.um_source_local), getString(R.string.um_source_online)};
        for (int i = 0; i < srcLabels.length; i++) {
            MaterialButton chip = makeChip(srcLabels[i], false);
            String value = i == 0 ? SRC_LOCAL : SRC_ONLINE;
            chip.setOnClickListener(v -> {
                source = value;
                render();
            });
            sourceChips.add(chip);
            binding.sourceRow.addView(chip);
        }
        MaterialButton jump = makeChip(getString(R.string.um_source_script), false);
        jump.setCheckable(false);
        jump.setOnClickListener(v -> {
            UnifiedManageDialog shell = UnifiedManageDialog.find(requireActivity());
            if (shell != null) shell.switchTo(UnifiedManageDialog.CARD_SCRIPT);
        });
        binding.sourceRow.addView(jump);
        String[] labels = {getString(R.string.script_all), getString(R.string.um_cat_script),
                getString(R.string.um_source_local), getString(R.string.um_cat_vod),
                getString(R.string.um_cat_cat), getString(R.string.um_cat_unlocalized)};
        for (int i = 0; i < CATS.length; i++) {
            MaterialButton chip = makeChip(labels[i], false);
            String value = CATS[i];
            chip.setOnClickListener(v -> {
                cat = value;
                render();
            });
            catChips.add(chip);
            binding.catRow.addView(chip);
        }
    }

    /** chip 样式照脚本管理口径：OutlinedButton + dialog_toggle 色表，代码内建。 */
    private MaterialButton makeChip(String text, boolean selected) {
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
        view.setPadding(ResUtil.dp2px(6), ResUtil.dp2px(7), ResUtil.dp2px(6), ResUtil.dp2px(7));
        view.setCheckable(true);
        view.setTextColor(ContextCompat.getColorStateList(requireContext(), R.color.dialog_toggle_button_text));
        view.setBackgroundTintList(ContextCompat.getColorStateList(requireContext(), R.color.dialog_toggle_button_bg));
        view.setStrokeColor(ContextCompat.getColorStateList(requireContext(), R.color.dialog_outlined_button_stroke));
        applyChip(view, selected);
        androidx.appcompat.widget.LinearLayoutCompat.LayoutParams lp = new androidx.appcompat.widget.LinearLayoutCompat.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginStart(ResUtil.dp2px(4));
        view.setLayoutParams(lp);
        return view;
    }

    private void applyChip(MaterialButton view, boolean selected) {
        view.setChecked(selected);
    }

    // ---------------------------------------------------------------- 工具行

    private void initEvent() {
        binding.toolAll.setOnClickListener(v -> {
            for (InterfaceRegistry.Entry e : display) selected.add(e.url);
            adapter.notifyDataSetChanged();
        });
        binding.toolInv.setOnClickListener(v -> {
            Set<String> next = new LinkedHashSet<>();
            for (InterfaceRegistry.Entry e : display) if (!selected.contains(e.url)) next.add(e.url);
            selected.retainAll(urlsOf(entries));
            selected.removeAll(urlsOf(display));
            selected.addAll(next);
            adapter.notifyDataSetChanged();
        });
        binding.toolUp.setOnClickListener(v -> reorder(true));
        binding.toolDown.setOnClickListener(v -> reorder(false));
        binding.toolHide.setOnClickListener(v -> setSelectedOnline(false));
        binding.toolShow.setOnClickListener(v -> setSelectedOnline(true));
        binding.toolMid.setOnClickListener(v -> {
            if ("unloc".equals(cat)) enqueueSelected();
            else confirmDelete(new ArrayList<>(selectedEntries()));
        });
    }

    private Set<String> urlsOf(List<InterfaceRegistry.Entry> list) {
        Set<String> out = new LinkedHashSet<>();
        for (InterfaceRegistry.Entry e : list) out.add(e.url);
        return out;
    }

    private List<InterfaceRegistry.Entry> selectedEntries() {
        List<InterfaceRegistry.Entry> out = new ArrayList<>();
        for (InterfaceRegistry.Entry e : display) if (selected.contains(e.url)) out.add(e);
        return out;
    }

    /** 排序在显示序列内一步交换，整表次序即时写回名册（注册即排序）。 */
    private void reorder(boolean up) {
        List<InterfaceRegistry.Entry> seq = new ArrayList<>(display);
        boolean moved = false;
        if (up) {
            for (int i = 1; i < seq.size(); i++) {
                if (selected.contains(seq.get(i).url) && !selected.contains(seq.get(i - 1).url)) {
                    swapInEntries(seq.get(i), seq.get(i - 1));
                    InterfaceRegistry.Entry t = seq.get(i);
                    seq.set(i, seq.get(i - 1));
                    seq.set(i - 1, t);
                    moved = true;
                }
            }
        } else {
            for (int i = seq.size() - 2; i >= 0; i--) {
                if (selected.contains(seq.get(i).url) && !selected.contains(seq.get(i + 1).url)) {
                    swapInEntries(seq.get(i), seq.get(i + 1));
                    InterfaceRegistry.Entry t = seq.get(i);
                    seq.set(i, seq.get(i + 1));
                    seq.set(i + 1, t);
                    moved = true;
                }
            }
        }
        if (moved) {
            InterfaceRegistry.saveOrder(entries);
            render();
        }
    }

    private void swapInEntries(InterfaceRegistry.Entry a, InterfaceRegistry.Entry b) {
        int ia = entries.indexOf(a);
        int ib = entries.indexOf(b);
        if (ia < 0 || ib < 0) return;
        entries.set(ia, b);
        entries.set(ib, a);
    }

    private void setSelectedOnline(boolean online) {
        boolean any = false;
        for (InterfaceRegistry.Entry e : selectedEntries()) {
            if (e.reg != online) {
                InterfaceRegistry.setOnline(e, online);
                any = true;
            }
        }
        if (any) reload();
    }

    private void enqueueSelected() {
        List<InterfaceRegistry.Entry> targets = selectedEntries();
        if (targets.isEmpty()) return;
        UnifiedManageDialog shell = UnifiedManageDialog.find(requireActivity());
        if (shell == null) return;
        List<String> urls = new ArrayList<>();
        for (InterfaceRegistry.Entry e : targets) urls.add(e.url);
        int before = shell.localizeQueue().size();
        shell.enqueueLocalize(urls);
        int added = shell.localizeQueue().size() - before;
        if (added > 0) Notify.show(getString(R.string.um_queued, added));
    }

    // ---------------------------------------------------------------- 永久删除

    private void confirmDelete(List<InterfaceRegistry.Entry> targets) {
        if (targets.isEmpty()) return;
        new MaterialAlertDialogBuilder(requireActivity(), ThemeEngine.dialogOverlayRes())
                .setTitle(R.string.um_delete)
                .setMessage(R.string.um_delete_confirm)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.um_delete, (d, w) -> deleteEntries(targets))
                .show();
    }

    private void deleteEntries(List<InterfaceRegistry.Entry> targets) {
        for (InterfaceRegistry.Entry e : targets) {
            LocalizeEngine.PackageInfo info = packages.get(e.url);
            if (info != null && info.dir != null) deleteTree(info.dir);
            InterfaceRegistry.remove(e);
            selected.remove(e.url);
        }
        Notify.show(getString(R.string.um_deleted, targets.size()));
        reload();
    }

    private static void deleteTree(File file) {
        if (file == null || !file.exists()) return;
        File[] children = file.listFiles();
        if (children != null) for (File child : children) deleteTree(child);
        file.delete();
    }

    private void copy(String text) {
        ClipboardManager cm = (ClipboardManager) requireContext().getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("url", text));
        Notify.show(R.string.iface_copy_url);
    }

    // ---------------------------------------------------------------- 列表

    private class EntryAdapter extends RecyclerView.Adapter<EntryAdapter.Holder> {

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new Holder(AdapterInterfaceEntryBinding.inflate(getLayoutInflater(), parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull Holder holder, int position) {
            InterfaceRegistry.Entry e = display.get(position);
            holder.binding.getRoot().setSelected(selected.contains(e.url));
            holder.binding.name.setText(e.name);
            holder.binding.url.setText(e.url);
            boolean local = isLocal(e);
            holder.binding.statusIcon.setImageResource(local ? R.drawable.ic_script_check : R.drawable.ic_git_cloud_download);
            holder.binding.statusIcon.setColorFilter(ContextCompat.getColor(requireContext(),
                    local ? R.color.status_ok : R.color.sync_device_subtext));
            holder.binding.eyeIcon.setAlpha(e.reg ? 1f : 0.35f);
            holder.binding.getRoot().setOnClickListener(v -> {
                if (!selected.remove(e.url)) selected.add(e.url);
                notifyItemChanged(position);
            });
            holder.binding.getRoot().setOnLongClickListener(v -> {
                copy(e.url);
                return true;
            });
            holder.binding.eyeIcon.setOnClickListener(v -> {
                InterfaceRegistry.setOnline(e, !e.reg);
                reload();
            });
            holder.binding.deleteIcon.setOnClickListener(v -> {
                List<InterfaceRegistry.Entry> one = new ArrayList<>();
                one.add(e);
                confirmDelete(one);
            });
        }

        @Override
        public int getItemCount() {
            return display.size();
        }

        class Holder extends RecyclerView.ViewHolder {
            final AdapterInterfaceEntryBinding binding;

            Holder(AdapterInterfaceEntryBinding binding) {
                super(binding.getRoot());
                this.binding = binding;
            }
        }
    }
}
