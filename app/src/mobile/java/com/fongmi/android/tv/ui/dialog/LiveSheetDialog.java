package com.fongmi.android.tv.ui.dialog;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewbinding.ViewBinding;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.api.config.LiveConfig;
import com.fongmi.android.tv.bean.Live;
import com.fongmi.android.tv.databinding.AdapterBulletCellBinding;
import com.fongmi.android.tv.databinding.DialogLiveSheetBinding;
import com.fongmi.android.tv.impl.LiveListener;
import com.fongmi.android.tv.setting.Setting;
import com.fongmi.android.tv.ui.custom.SpaceItemDecoration;
import com.fongmi.android.tv.ui.theme.ThemeEngine;
import com.fongmi.android.tv.utils.ResUtil;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.List;

/**
 * 直播源切换（设置页直播行小房子入口）：形态套用订阅切换弹窗（HistoryDialog）——
 * 底部上弹片（全宽、屏高 2/3）、标题行、眼睛钮、单/双列钮（共用 site_column）、子弹头格子列表。
 * 每行的 boot/pass 两钮照点播订阅的编辑/删除分布：放格子竖边端，由眼睛钮总控显隐（默认隐藏）。
 * 播放器内的 LiveDialog（玻璃抽屉/选源）是播放器上层，保持原样不动。
 */
public class LiveSheetDialog extends BaseAlertDialog {

    private DialogLiveSheetBinding binding;
    private LiveListener listener;
    private SheetAdapter adapter;
    private SpaceItemDecoration itemDecoration;
    private boolean chrome;
    private int columnCount = 2;

    public static LiveSheetDialog create() {
        return new LiveSheetDialog();
    }

    public void show(FragmentActivity activity) {
        show(activity.getSupportFragmentManager(), null);
    }

    public void show(Fragment fragment) {
        show(fragment.getChildFragmentManager(), null);
    }

    private boolean isFull() {
        return getParentFragment() == null;
    }

    @Override
    public void onAttach(@NonNull Context context) {
        super.onAttach(context);
        listener = isFull() ? (LiveListener) context : (LiveListener) getParentFragment();
    }

    @Override
    protected ViewBinding getBinding() {
        return binding = DialogLiveSheetBinding.inflate(getLayoutInflater());
    }

    @Override
    protected MaterialAlertDialogBuilder getBuilder() {
        return new MaterialAlertDialogBuilder(requireActivity(), ThemeEngine.dialogOverlayRes()).setView(getBinding().getRoot());
    }

    @Override
    protected void initView() {
        adapter = new SheetAdapter(LiveConfig.get().getLives());
        binding.recycler.setItemAnimator(null);
        binding.recycler.setHasFixedSize(false);
        binding.recycler.setAdapter(adapter);
        // 列数与站点/订阅切换共用 site_column 设置（默认双列，可调单列）；boot/pass 钮默认隐藏，眼睛钮总控。
        setColumnCount(Setting.getSiteColumn() == 1 ? 1 : 2);
        binding.chrome.setImageResource(R.drawable.ic_site_hidden);
        int home = LiveConfig.getHomeIndex();
        if (home > 0) binding.recycler.post(() -> binding.recycler.scrollToPosition(home));
    }

    @Override
    protected void initEvent() {
        binding.chrome.setOnClickListener(v -> {
            chrome = !chrome;
            binding.chrome.setImageResource(chrome ? R.drawable.ic_site_visible : R.drawable.ic_site_hidden);
            adapter.chrome(chrome);
        });
        binding.column.setOnClickListener(v -> {
            int next = columnCount == 1 ? 2 : 1;
            Setting.putSiteColumn(next);
            setColumnCount(next);
        });
    }

    private void setColumnCount(int count) {
        columnCount = Math.max(1, Math.min(2, count));
        if (itemDecoration != null) binding.recycler.removeItemDecoration(itemDecoration);
        itemDecoration = new SpaceItemDecoration(columnCount, 8);
        binding.recycler.addItemDecoration(itemDecoration);
        binding.recycler.setLayoutManager(new GridLayoutManager(requireContext(), columnCount));
        binding.column.setImageResource(columnCount == 1 ? R.drawable.ic_site_double_column : R.drawable.ic_site_single_column);
        if (adapter != null) adapter.column(columnCount);
    }

    @Override
    public void onStart() {
        super.onStart();
        if (adapter.getItemCount() == 0) dismiss();
        else configureWindow();
    }

    private void configureWindow() {
        if (getDialog() == null || getDialog().getWindow() == null) return;
        Window window = getDialog().getWindow();
        WindowManager.LayoutParams params = window.getAttributes();
        // 底部上弹片（用户定版）：全宽、屏高 2/3、贴底，与订阅切换/统一管理卡同高。
        params.width = ResUtil.getScreenWidth(requireContext());
        params.height = (int) (ResUtil.getScreenHeight(requireContext()) * 2f / 3f);
        params.gravity = Gravity.BOTTOM;
        params.windowAnimations = R.style.UmSheetAnimation;
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.getDecorView().setPadding(0, 0, 0, 0);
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

    private final class SheetAdapter extends RecyclerView.Adapter<SheetAdapter.Holder> {

        private final List<Live> items;
        private boolean chrome;
        private int column = 2;

        SheetAdapter(List<Live> items) {
            this.items = items;
        }

        void chrome(boolean chrome) {
            this.chrome = chrome;
            notifyDataSetChanged();
        }

        void column(int column) {
            this.column = column;
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new Holder(AdapterBulletCellBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull Holder holder, int position) {
            Live item = items.get(position);
            AdapterBulletCellBinding cell = holder.binding;
            // 子弹头口径同订阅切换：双列半胶囊对、单列全胶囊；左列靠左、右列靠右（绝对 Gravity）
            boolean single = column == 1;
            boolean right = !single && position % 2 == 1;
            cell.getRoot().setLayoutDirection(right ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
            cell.getRoot().setBackgroundResource(single ? R.drawable.selector_bullet_cell_full : right ? R.drawable.selector_bullet_cell_right : R.drawable.selector_bullet_cell_left);
            cell.ring.setVisibility(View.GONE);
            cell.dot.setVisibility(View.GONE);
            cell.capIcon.setVisibility(View.GONE);
            cell.getRoot().setActivated(item.isSelected());
            cell.name.setGravity(right ? Gravity.RIGHT : Gravity.LEFT);
            cell.name.setText(item.getName());
            // boot/pass 两钮照点播订阅的编辑/删除分布：竖边端、眼睛钮总控（睁眼才显示）
            cell.edgeIcon1.setImageResource(item.getBootIcon());
            cell.edgeIcon1.setVisibility(chrome ? View.VISIBLE : View.GONE);
            cell.edgeIcon2.setImageResource(item.getPassIcon());
            cell.edgeIcon2.setVisibility(chrome ? View.VISIBLE : View.GONE);
            cell.getRoot().setOnClickListener(v -> {
                if (listener != null) listener.setLive(item);
                dismiss();
            });
            cell.edgeIcon1.setOnClickListener(v -> {
                item.boot(!item.isBoot()).save();
                notifyItemChanged(position);
            });
            cell.edgeIcon2.setOnClickListener(v -> {
                item.pass(!item.isPass()).save();
                notifyItemChanged(position);
            });
            cell.edgeIcon1.setOnLongClickListener(v -> {
                boolean result = !item.isBoot();
                LiveConfig.get().getLives().forEach(live -> live.boot(result).save());
                notifyDataSetChanged();
                return true;
            });
            cell.edgeIcon2.setOnLongClickListener(v -> {
                boolean result = !item.isPass();
                LiveConfig.get().getLives().forEach(live -> live.pass(result).save());
                notifyDataSetChanged();
                return true;
            });
        }

        @Override
        public int getItemCount() {
            return items.size();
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
