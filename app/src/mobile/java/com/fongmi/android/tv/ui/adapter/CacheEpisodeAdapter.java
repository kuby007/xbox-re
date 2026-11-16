package com.fongmi.android.tv.ui.adapter;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.fongmi.android.tv.cache.CacheState;
import com.fongmi.android.tv.cache.CacheStore;
import com.fongmi.android.tv.databinding.AdapterCacheEpisodeBinding;

import java.util.ArrayList;
import java.util.List;

/** 缓存详情页选集行：成品文件与任务状态合并成一行（仿详情页选集的简洁行元素）。 */
public class CacheEpisodeAdapter extends RecyclerView.Adapter<CacheEpisodeAdapter.ViewHolder> {

    public static final class Row {
        public CacheState state;
        public CacheStore.EpisodeFile file;
        /** 已看位置（毫秒，读 History.position），0=未看过。 */
        public long watchedMs;

        public String name() {
            if (file != null) return file.displayName;
            return state == null ? "" : state.episodeName;
        }

        public boolean playable() {
            return file != null;
        }
    }

    private final OnClickListener listener;
    private final List<Row> mItems = new ArrayList<>();

    public CacheEpisodeAdapter(OnClickListener listener) {
        this.listener = listener;
    }

    public interface OnClickListener {

        void onItemClick(Row row);

        void onItemDelete(Row row);

        String statusText(Row row);

        /** 进度百分比（0-100），-1=不显示进度条。 */
        int progressOf(Row row);
    }

    public void setItems(List<Row> items) {
        mItems.clear();
        mItems.addAll(items);
        notifyDataSetChanged();
    }

    @Override
    public int getItemCount() {
        return mItems.size();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new ViewHolder(AdapterCacheEpisodeBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        Row row = mItems.get(position);
        holder.binding.name.setText(row.name());
        holder.binding.status.setText(listener.statusText(row));
        int progress = listener.progressOf(row);
        holder.binding.progressRow.setVisibility(progress >= 0 ? View.VISIBLE : View.GONE);
        if (progress >= 0) {
            holder.binding.progress.setProgress(progress);
            holder.binding.percent.setText(progress + "%");
        }
        holder.binding.getRoot().setOnClickListener(view -> listener.onItemClick(row));
        holder.binding.getRoot().setOnLongClickListener(view -> {
            listener.onItemDelete(row);
            return true;
        });
    }

    public static class ViewHolder extends RecyclerView.ViewHolder {

        private final AdapterCacheEpisodeBinding binding;

        ViewHolder(@NonNull AdapterCacheEpisodeBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }
}
