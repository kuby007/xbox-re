package com.fongmi.android.tv.ui.adapter;

import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.bean.Word;
import com.fongmi.android.tv.databinding.AdapterSearchHotWordBinding;

public class HotWordAdapter extends BaseDiffAdapter<Word.Data, HotWordAdapter.ViewHolder> {

    private final WordAdapter.OnClickListener listener;

    public HotWordAdapter(WordAdapter.OnClickListener listener) {
        this.listener = listener;
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        AdapterSearchHotWordBinding binding = AdapterSearchHotWordBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false);
        // 热榜 chip 已静态化（底走 selector_item 主题角色色、字走 ?attr/colorOnSurface）：
        // 打标记让 ThemeStyler 跳过，避免共享缓存 drawable 的 padding 串扰造成胶囊溢出/叠边（S4）。
        binding.text.setTag(R.id.tag_theme_static, Boolean.TRUE);
        return new ViewHolder(binding);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        Word.Data item = getItem(position);
        holder.binding.text.setText(item.getTitle());
        holder.binding.text.setOnClickListener(v -> listener.onItemClick(item.getTitle()));
    }

    public class ViewHolder extends RecyclerView.ViewHolder {

        private final AdapterSearchHotWordBinding binding;

        public ViewHolder(@NonNull AdapterSearchHotWordBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }
}
