package com.fongmi.android.tv.ui.adapter;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.cache.CacheStore;
import com.fongmi.android.tv.databinding.AdapterVodBinding;
import com.fongmi.android.tv.utils.ImgUtil;

import java.util.ArrayList;
import java.util.List;

/** 缓存页剧卡片（复用收藏页的 adapter_vod 元素与删除模式交互）。 */
public class CacheAdapter extends RecyclerView.Adapter<CacheAdapter.ViewHolder> {

    private final OnClickListener listener;
    private final List<CacheStore.Drama> mItems = new ArrayList<>();
    private int width, height;
    private boolean delete;

    public CacheAdapter(OnClickListener listener) {
        this.listener = listener;
    }

    public interface OnClickListener {

        void onItemClick(CacheStore.Drama item);

        void onItemDelete(CacheStore.Drama item);

        boolean onLongClick();
    }

    public void setSize(int[] size) {
        this.width = size[0];
        this.height = size[1];
    }

    public boolean isDelete() {
        return delete;
    }

    public void setDelete(boolean delete) {
        this.delete = delete;
        notifyItemRangeChanged(0, getItemCount());
    }

    public void setItems(List<CacheStore.Drama> items) {
        mItems.clear();
        mItems.addAll(items);
        notifyDataSetChanged();
    }

    public void remove(CacheStore.Drama item) {
        int index = mItems.indexOf(item);
        if (index >= 0) {
            mItems.remove(index);
            notifyItemRemoved(index);
        }
        if (mItems.isEmpty()) setDelete(false);
    }

    @Override
    public int getItemCount() {
        return mItems.size();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ViewHolder holder = new ViewHolder(AdapterVodBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
        holder.binding.getRoot().getLayoutParams().width = width;
        holder.binding.image.getLayoutParams().height = height;
        com.fongmi.android.tv.Product.applyGridMargins(holder.binding.getRoot());
        com.fongmi.android.tv.Product.applyGridCorners(holder.binding.image, true);
        holder.binding.name.setBackgroundResource(com.fongmi.android.tv.Product.gridNameBgRes());
        return holder;
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        CacheStore.Drama item = mItems.get(position);
        com.fongmi.android.tv.Product.applyGridLabel(holder.binding.site, 12, 4);
        com.fongmi.android.tv.Product.applyGridLabel(holder.binding.historyProgress, 12, 4);
        com.fongmi.android.tv.Product.applyGridLabel(holder.binding.remark, 12, 4);
        com.fongmi.android.tv.Product.applyGridName(holder.binding.name);
        holder.binding.name.setText(item.title());
        // 宫格三处文字照历史页规格统一（P-57）：顶部站点角标（无站点名不显空角标）、海报底部上行=进度（已缓M集）、下行=备注位（共N集）
        String siteName = item.meta.getOrDefault("siteName", "");
        holder.binding.site.setVisibility(siteName.isEmpty() ? View.GONE : View.VISIBLE);
        holder.binding.site.setText(siteName);
        android.content.Context context = holder.binding.getRoot().getContext();
        holder.binding.historyProgress.setVisibility(View.VISIBLE);
        holder.binding.historyProgress.setText(context.getString(R.string.cache_grid_done, item.doneCount));
        holder.binding.remark.setVisibility(View.VISIBLE);
        holder.binding.remark.setText(context.getString(R.string.cache_grid_total, item.totalCount));
        holder.binding.progress.setVisibility(View.GONE);
        holder.binding.delete.setVisibility(!delete ? View.GONE : View.VISIBLE);
        if (item.coverFile().exists()) ImgUtil.load(item.title(), "file://" + item.coverFile().getAbsolutePath(), holder.binding.image);
        else ImgUtil.load(item.title(), item.pic(), holder.binding.image);
        holder.binding.getRoot().setOnLongClickListener(view -> listener.onLongClick());
        holder.binding.getRoot().setOnClickListener(view -> {
            if (isDelete()) listener.onItemDelete(item);
            else listener.onItemClick(item);
        });
    }

    public static class ViewHolder extends RecyclerView.ViewHolder {

        private final AdapterVodBinding binding;

        ViewHolder(@NonNull AdapterVodBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }
}
