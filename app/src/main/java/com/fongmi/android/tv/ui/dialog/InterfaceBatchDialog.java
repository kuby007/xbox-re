package com.fongmi.android.tv.ui.dialog;

import android.app.Dialog;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewbinding.ViewBinding;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.databinding.AdapterInterfaceCheckBinding;
import com.fongmi.android.tv.databinding.DialogInterfaceBatchBinding;
import com.fongmi.android.tv.ui.theme.ThemeEngine;
import com.fongmi.android.tv.utils.ResUtil;
import com.fongmi.android.tv.utils.localize.InterfaceRegistry;
import com.fongmi.android.tv.utils.localize.LocalizeEngine;
import com.github.catvod.utils.Task;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 批量本地化：列全部接口，勾选后按次序逐个本地化（各自按自己的编辑结果），
 * 带进度与暂停 / 继续 / 终止。
 */
public final class InterfaceBatchDialog extends BaseAlertDialog {

    private static final int WAIT = 0;
    private static final int LOCALIZED = 1;
    private static final int RUNNING = 2;
    private static final int DONE = 3;
    private static final int FAILED = 4;
    private static final int STOPPED = 5;

    private static final class Row {
        InterfaceRegistry.Entry entry;
        boolean checked;
        int status;
    }

    private DialogInterfaceBatchBinding binding;
    private Runnable callback;
    private final List<Row> rows = new ArrayList<>();
    private CheckAdapter adapter;
    private LocalizeEngine.Control control;
    private boolean running;
    private int doneCount;
    private int totalCount;

    public static void show(FragmentActivity activity, Runnable callback) {
        for (Fragment f : activity.getSupportFragmentManager().getFragments())
            if (f instanceof InterfaceBatchDialog && f.isAdded() && !f.isRemoving()) return;
        InterfaceBatchDialog dialog = new InterfaceBatchDialog();
        dialog.callback = callback;
        dialog.show(activity.getSupportFragmentManager(), "InterfaceBatchDialog");
    }

    @Override
    protected ViewBinding getBinding() {
        return binding = DialogInterfaceBatchBinding.inflate(getLayoutInflater());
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
        if (control != null) control.stopped = true;
        super.onDestroyView();
    }

    @Override
    protected void initView() {
        Map<String, LocalizeEngine.PackageInfo> packages = LocalizeEngine.scanPackages();
        for (InterfaceRegistry.Entry entry : InterfaceRegistry.load()) {
            // 批量只收远程接口：本地接口（本地包/本地文件/脚本文件夹）不进列表；
            // 远程接口已本地化的保留在列表里（状态标已本地化），用户可勾选重跑更新
            if (LocalizeEngine.isLocalUrl(entry.url)) continue;
            Row row = new Row();
            row.entry = entry;
            boolean localized = packages.containsKey(entry.url);
            row.status = localized ? LOCALIZED : WAIT;
            row.checked = entry.reg && !localized;
            rows.add(row);
        }
        adapter = new CheckAdapter();
        binding.list.setAdapter(adapter);
        renderButtons();
    }

    @Override
    protected void initEvent() {
        // 设置与站点管理卡的本地化设置共用同一弹窗、同一份全局值（LocalizeSetting），改哪边都互通
        binding.settingsBtn.setOnClickListener(v -> {
            if (!running) LocalizeSettingDialog.show(requireActivity(), R.string.iface_save, null);
        });
        binding.leftBtn.setOnClickListener(v -> {
            if (!running) {
                dismiss();
            } else if (control != null) {
                control.setPaused(!control.isPaused());
                renderButtons();
            }
        });
        binding.rightBtn.setOnClickListener(v -> {
            if (running) {
                if (control != null) control.stopped = true;
            } else {
                start();
            }
        });
    }

    private void start() {
        totalCount = 0;
        for (Row row : rows) if (row.checked) totalCount++;
        if (totalCount == 0) return;
        doneCount = 0;
        running = true;
        control = new LocalizeEngine.Control();
        for (Row row : rows) if (row.checked && row.status != LOCALIZED) row.status = WAIT;
        adapter.notifyDataSetChanged();
        binding.progress.setVisibility(View.VISIBLE);
        binding.progress.setMax(totalCount);
        binding.progress.setProgress(0);
        renderButtons();
        LocalizeEngine.Control c = control;
        Task.execute(() -> {
            for (Row row : rows) {
                if (!row.checked) continue;
                if (!c.await()) {
                    markStopped();
                    break;
                }
                row.status = RUNNING;
                post(() -> adapter.notifyDataSetChanged());
                LocalizeEngine.Result result = LocalizeEngine.runPristine(row.entry, c, null);
                row.status = c.stopped ? STOPPED : (result.success ? DONE : FAILED);
                doneCount++;
                post(() -> {
                    binding.progress.setProgress(doneCount);
                    adapter.notifyDataSetChanged();
                });
            }
            post(() -> {
                running = false;
                renderButtons();
                if (callback != null) callback.run();
            });
        });
    }

    private void markStopped() {
        for (Row row : rows) if (row.checked && (row.status == WAIT || row.status == RUNNING)) row.status = STOPPED;
        post(() -> adapter.notifyDataSetChanged());
    }

    private void renderButtons() {
        if (running) {
            binding.leftBtn.setText(control != null && control.isPaused() ? R.string.iface_resume : R.string.iface_pause);
            binding.rightBtn.setText(R.string.iface_stop);
        } else {
            binding.leftBtn.setText(R.string.dialog_negative);
            binding.rightBtn.setText(R.string.iface_start);
        }
    }

    private void post(Runnable runnable) {
        if (!isAdded() || getActivity() == null) return;
        requireActivity().runOnUiThread(() -> {
            if (isAdded()) runnable.run();
        });
    }

    private int statusText(int status) {
        switch (status) {
            case LOCALIZED:
                return R.string.iface_status_localized;
            case RUNNING:
                return R.string.iface_status_running;
            case DONE:
                return R.string.iface_status_done;
            case FAILED:
                return R.string.iface_status_failed;
            case STOPPED:
                return R.string.iface_status_stopped;
            default:
                return R.string.iface_status_wait;
        }
    }

    private final class CheckAdapter extends RecyclerView.Adapter<CheckAdapter.Holder> {

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new Holder(AdapterInterfaceCheckBinding.inflate(getLayoutInflater(), parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull Holder holder, int position) {
            Row row = rows.get(position);
            holder.binding.name.setText(row.entry.reg ? row.entry.name : row.entry.name + "（" + getString(R.string.iface_offline) + "）");
            holder.binding.sub.setVisibility(View.GONE);
            holder.binding.status.setText(statusText(row.status));
            holder.binding.check.setChecked(row.checked);
            holder.binding.getRoot().setOnClickListener(v -> {
                if (running) return;
                row.checked = !row.checked;
                notifyItemChanged(position);
            });
        }

        @Override
        public int getItemCount() {
            return rows.size();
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
