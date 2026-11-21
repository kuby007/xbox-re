package com.fongmi.android.tv.ui.dialog;

import android.net.Uri;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.appcompat.widget.LinearLayoutCompat;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewbinding.ViewBinding;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.databinding.AdapterInterfaceCheckBinding;
import com.fongmi.android.tv.databinding.DialogInterfaceAddBinding;
import com.fongmi.android.tv.ui.theme.ThemeEngine;
import com.fongmi.android.tv.utils.Notify;
import com.fongmi.android.tv.utils.ResUtil;
import com.fongmi.android.tv.utils.localize.InterfaceParser;
import com.fongmi.android.tv.utils.localize.InterfaceRegistry;
import com.github.catvod.utils.Task;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * 添加接口：单仓 / 多仓都配名称 + URL 两框，单仓名称必填、多仓可不填；
 * 多仓拉取到 urls 后弹子接口勾选（全选 / 反选），只加载勾选的子接口。
 */
public final class InterfaceAddDialog extends BaseAlertDialog {

    private DialogInterfaceAddBinding binding;
    private Runnable callback;
    private boolean depot;
    private boolean singleOnly;

    public static void show(FragmentActivity activity, Runnable callback) {
        showInternal(activity, callback, false);
    }

    /** 站点管理卡专用：只许单仓（名称必填），不出单仓/多仓切换。 */
    public static void showSingle(FragmentActivity activity, Runnable callback) {
        showInternal(activity, callback, true);
    }

    private static void showInternal(FragmentActivity activity, Runnable callback, boolean single) {
        for (Fragment f : activity.getSupportFragmentManager().getFragments())
            if (f instanceof InterfaceAddDialog && f.isAdded() && !f.isRemoving()) return;
        InterfaceAddDialog dialog = new InterfaceAddDialog();
        dialog.callback = callback;
        dialog.singleOnly = single;
        dialog.setWidth(0.92f);
        dialog.show(activity.getSupportFragmentManager(), "InterfaceAddDialog");
    }

    @Override
    protected ViewBinding getBinding() {
        return binding = DialogInterfaceAddBinding.inflate(getLayoutInflater());
    }

    @Override
    protected MaterialAlertDialogBuilder getBuilder() {
        return new MaterialAlertDialogBuilder(requireActivity(), ThemeEngine.dialogOverlayRes())
                .setView(getBinding().getRoot());
    }

    @Override
    protected void initView() {
        renderMode();
    }

    @Override
    protected void initEvent() {
        binding.negative.setOnClickListener(v -> dismiss());
        binding.positive.setOnClickListener(v -> onAdd());
    }

    private void renderMode() {
        binding.modeRow.setVisibility(singleOnly ? android.view.View.GONE : android.view.View.VISIBLE);
        binding.modeRow.removeAllViews();
        String[] labels = {getString(R.string.iface_single), getString(R.string.iface_depot)};
        for (int i = 0; i < labels.length; i++) {
            final boolean isDepot = i == 1;
            MaterialButton chip = makeChip(labels[i], depot == isDepot);
            chip.setOnClickListener(v -> {
                depot = isDepot;
                renderMode();
            });
            binding.modeRow.addView(chip);
        }
    }

    private void onAdd() {
        String name = text(binding.name);
        String url = text(binding.url);
        if (TextUtils.isEmpty(url)) {
            Notify.show(R.string.iface_url_required);
            return;
        }
        if (!depot) {
            if (TextUtils.isEmpty(name)) {
                Notify.show(R.string.iface_name_required);
                return;
            }
            addOne(name, url);
            done();
            return;
        }
        binding.positive.setEnabled(false);
        Task.execute(() -> {
            List<String[]> children = new ArrayList<>();
            try {
                JSONObject root = new JSONObject(InterfaceParser.fetchText(url));
                JSONArray urls = root.optJSONArray("urls");
                if (urls != null) {
                    for (int i = 0; i < urls.length(); i++) {
                        JSONObject item = urls.optJSONObject(i);
                        if (item == null) continue;
                        String childUrl = item.optString("url", "");
                        if (TextUtils.isEmpty(childUrl)) continue;
                        children.add(new String[]{item.optString("name", ""), childUrl});
                    }
                }
            } catch (Exception ignored) {
            }
            post(() -> {
                binding.positive.setEnabled(true);
                if (children.isEmpty()) {
                    addOne(TextUtils.isEmpty(name) ? fallbackName(url) : name, url);
                    done();
                } else {
                    showDepotSelect(children);
                }
            });
        });
    }

    private void showDepotSelect(List<String[]> children) {
        List<Boolean> checked = new ArrayList<>();
        for (int i = 0; i < children.size(); i++) checked.add(true);
        RecyclerView list = new RecyclerView(requireContext());
        list.setLayoutManager(new LinearLayoutManager(requireContext()));
        CheckAdapter adapter = new CheckAdapter(children, checked);
        list.setAdapter(adapter);
        LinearLayoutCompat box = new LinearLayoutCompat(requireContext());
        box.setOrientation(LinearLayoutCompat.VERTICAL);
        LinearLayoutCompat tools = new LinearLayoutCompat(requireContext());
        tools.setOrientation(LinearLayoutCompat.HORIZONTAL);
        MaterialButton all = makeToolButton(getString(R.string.iface_all));
        MaterialButton inv = makeToolButton(getString(R.string.iface_invert));
        all.setOnClickListener(v -> {
            for (int i = 0; i < checked.size(); i++) checked.set(i, true);
            adapter.notifyDataSetChanged();
        });
        inv.setOnClickListener(v -> {
            for (int i = 0; i < checked.size(); i++) checked.set(i, !checked.get(i));
            adapter.notifyDataSetChanged();
        });
        tools.addView(all);
        tools.addView(inv);
        box.addView(tools);
        box.addView(list);
        new MaterialAlertDialogBuilder(requireActivity(), ThemeEngine.dialogOverlayRes())
                .setTitle(R.string.iface_select_load)
                .setView(box)
                .setNegativeButton(R.string.dialog_negative, null)
                .setPositiveButton(R.string.iface_load_selected, (d, w) -> {
                    for (int i = 0; i < children.size(); i++) {
                        if (!checked.get(i)) continue;
                        String childName = children.get(i)[0];
                        addOne(TextUtils.isEmpty(childName) ? fallbackName(children.get(i)[1]) : childName, children.get(i)[1]);
                    }
                    done();
                })
                .show();
    }

    private void addOne(String name, String url) {
        InterfaceRegistry.Entry entry = InterfaceRegistry.add(name, url);
        if (entry != null) InterfaceRegistry.setOnline(entry, true);
    }

    private void done() {
        Notify.show(R.string.iface_added);
        if (callback != null) callback.run();
        dismiss();
    }

    private static String fallbackName(String url) {
        String name = InterfaceParser.fileName(url);
        int dot = name.lastIndexOf('.');
        if (dot > 0) name = name.substring(0, dot);
        if (TextUtils.isEmpty(name)) {
            try {
                name = Uri.parse(url).getHost();
            } catch (Exception ignored) {
            }
        }
        return TextUtils.isEmpty(name) ? url : name;
    }

    private static String text(com.google.android.material.textfield.TextInputEditText edit) {
        return edit.getText() == null ? "" : edit.getText().toString().trim();
    }

    private void post(Runnable runnable) {
        if (!isAdded() || getActivity() == null) return;
        requireActivity().runOnUiThread(() -> {
            if (isAdded()) runnable.run();
        });
    }

    private MaterialButton makeChip(String text, boolean selected) {
        MaterialButton view = new MaterialButton(requireContext(), null,
                com.google.android.material.R.attr.materialButtonOutlinedStyle);
        view.setText(text);
        view.setSingleLine(true);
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
        LinearLayoutCompat.LayoutParams lp = new LinearLayoutCompat.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginStart(dp(4));
        view.setLayoutParams(lp);
        return view;
    }

    private MaterialButton makeToolButton(String text) {
        MaterialButton view = new MaterialButton(requireContext(), null,
                com.google.android.material.R.attr.materialButtonOutlinedStyle);
        view.setText(text);
        view.setAllCaps(false);
        view.setMinWidth(0);
        view.setMinHeight(0);
        view.setMinimumWidth(0);
        view.setMinimumHeight(0);
        view.setInsetTop(0);
        view.setInsetBottom(0);
        view.setPadding(dp(10), dp(5), dp(10), dp(5));
        view.setTextColor(ContextCompat.getColorStateList(requireContext(), R.color.dialog_toggle_button_text));
        view.setBackgroundTintList(ContextCompat.getColorStateList(requireContext(), R.color.dialog_toggle_button_bg));
        view.setStrokeColor(ContextCompat.getColorStateList(requireContext(), R.color.dialog_outlined_button_stroke));
        LinearLayoutCompat.LayoutParams lp = new LinearLayoutCompat.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginStart(dp(8));
        lp.topMargin = dp(6);
        lp.bottomMargin = dp(6);
        view.setLayoutParams(lp);
        return view;
    }

    private int dp(int value) {
        return ResUtil.dp2px(value);
    }

    private final class CheckAdapter extends RecyclerView.Adapter<CheckAdapter.Holder> {

        private final List<String[]> items;
        private final List<Boolean> checked;

        CheckAdapter(List<String[]> items, List<Boolean> checked) {
            this.items = items;
            this.checked = checked;
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new Holder(AdapterInterfaceCheckBinding.inflate(getLayoutInflater(), parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull Holder holder, int position) {
            holder.binding.name.setText(items.get(position)[0]);
            holder.binding.sub.setText(items.get(position)[1]);
            holder.binding.sub.setVisibility(android.view.View.VISIBLE);
            holder.binding.status.setVisibility(android.view.View.GONE);
            holder.binding.check.setChecked(checked.get(position));
            holder.binding.getRoot().setOnClickListener(v -> {
                checked.set(position, !checked.get(position));
                notifyItemChanged(position);
            });
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        final class Holder extends RecyclerView.ViewHolder {
            final AdapterInterfaceCheckBinding binding;

            Holder(AdapterInterfaceCheckBinding binding) {
                super(binding.getRoot());
                this.binding = binding;
            }
        }
    }
}
