package com.fongmi.android.tv.ui.dialog;

import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewbinding.ViewBinding;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.databinding.AdapterBatchCellBinding;
import com.fongmi.android.tv.databinding.DialogInterfaceBatchBinding;
import com.fongmi.android.tv.setting.Setting;
import com.fongmi.android.tv.ui.custom.SpaceItemDecoration;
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
 * 带进度与暂停 / 继续 / 终止。列表形态与已订阅选择器一致（底部上弹片 + 子弹头格子 +
 * 单/双列共用 site_column）；勾选/状态/按钮与执行逻辑为批量自有。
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
    private int span;
    private GridLayoutManager layoutManager;
    private SpaceItemDecoration decoration;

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
        // 底部上弹片（与已订阅选择器/订阅切换一致）：全宽、屏高 2/3、贴底
        params.width = ResUtil.getScreenWidth(requireContext());
        params.height = (int) (ResUtil.getScreenHeight(requireContext()) * 2f / 3f);
        params.gravity = Gravity.BOTTOM;
        params.windowAnimations = R.style.UmSheetAnimation;
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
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
        // 列表形态同已订阅选择器：子弹头格子网格，列数共用 site_column
        span = Setting.getSiteColumn() == 1 ? 1 : 2;
        layoutManager = new GridLayoutManager(requireContext(), span);
        binding.list.setLayoutManager(layoutManager);
        decoration = new SpaceItemDecoration(span, 8);
        binding.list.addItemDecoration(decoration);
        binding.list.setAdapter(adapter);
        binding.columnBtn.setImageResource(span == 1 ? R.drawable.ic_site_double_column : R.drawable.ic_site_single_column);
        renderButtons();
    }

    @Override
    protected void initEvent() {
        // 设置与站点管理卡的本地化设置共用同一弹窗、同一份全局值（LocalizeSetting），改哪边都互通
        binding.settingsBtn.setOnClickListener(v -> {
            if (!running) LocalizeSettingDialog.show(requireActivity(), R.string.iface_save, null);
        });
        // 列钮同已订阅选择器：单/双列切换并写回共用的 site_column
        binding.columnBtn.setOnClickListener(v -> {
            span = span == 1 ? 2 : 1;
            Setting.putSiteColumn(span);
            binding.columnBtn.setImageResource(span == 1 ? R.drawable.ic_site_double_column : R.drawable.ic_site_single_column);
            layoutManager.setSpanCount(span);
            binding.list.removeItemDecoration(decoration);
            decoration = new SpaceItemDecoration(span, 8);
            binding.list.addItemDecoration(decoration);
            adapter.notifyDataSetChanged();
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
            return new Holder(AdapterBatchCellBinding.inflate(getLayoutInflater(), parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull Holder holder, int position) {
            Row row = rows.get(position);
            // 子弹头口径同已订阅选择器：双列半胶囊对、单列全胶囊；左列靠左、右列靠右（绝对 Gravity）
            boolean single = span == 1;
            boolean right = !single && position % 2 == 1;
            holder.binding.getRoot().setLayoutDirection(right ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
            holder.binding.getRoot().setBackgroundResource(single ? R.drawable.selector_bullet_cell_full : right ? R.drawable.selector_bullet_cell_right : R.drawable.selector_bullet_cell_left);
            // 勾选为批量自有语义：圆头端勾选标记 + activated 高亮底
            holder.binding.capIcon.setImageResource(R.drawable.ic_script_check);
            holder.binding.capIcon.setVisibility(row.checked ? View.VISIBLE : View.GONE);
            holder.binding.getRoot().setActivated(row.checked);
            holder.binding.name.setGravity(right ? Gravity.RIGHT : Gravity.LEFT);
            holder.binding.name.setText(row.entry.reg ? row.entry.name : row.entry.name + "（" + getString(R.string.iface_offline) + "）");
            holder.binding.status.setText(statusText(row.status));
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
            final AdapterBatchCellBinding binding;

            Holder(AdapterBatchCellBinding binding) {
                super(binding.getRoot());
                this.binding = binding;
            }
        }
    }
}
