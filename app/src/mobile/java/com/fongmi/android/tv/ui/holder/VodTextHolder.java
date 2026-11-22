package com.fongmi.android.tv.ui.holder;

import androidx.annotation.NonNull;

import com.fongmi.android.tv.bean.Vod;
import com.fongmi.android.tv.databinding.AdapterVodTextBinding;
import com.fongmi.android.tv.ui.adapter.VodAdapter;
import com.fongmi.android.tv.ui.base.BaseVodHolder;

/** 宫格模式五（文字列表）条目：无图，片名 + 备注/年份/站点一行小字（P-46）。 */
public class VodTextHolder extends BaseVodHolder {

    private final VodAdapter.OnClickListener listener;
    private final AdapterVodTextBinding binding;

    public VodTextHolder(@NonNull AdapterVodTextBinding binding, VodAdapter.OnClickListener listener) {
        super(binding.getRoot());
        this.binding = binding;
        this.listener = listener;
        com.fongmi.android.tv.Product.applyGridMargins(binding.getRoot());
    }

    @Override
    public void initView(Vod item) {
        binding.name.setText(item.getName());
        binding.remark.setText(item.getRemarks());
        binding.year.setText(item.getYear());
        binding.site.setText(item.getSiteName());
        binding.name.setVisibility(item.getNameVisible());
        binding.remark.setVisibility(item.getRemarkVisible());
        binding.year.setVisibility(item.getYearVisible());
        binding.site.setVisibility(item.getSiteVisible());
        binding.getRoot().setOnClickListener(v -> listener.onItemClick(item));
        binding.getRoot().setOnLongClickListener(v -> listener.onLongClick(item));
    }

    @Override
    public void unbind() {
    }
}
