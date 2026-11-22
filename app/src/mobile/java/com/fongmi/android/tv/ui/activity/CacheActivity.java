package com.fongmi.android.tv.ui.activity;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.Menu;
import android.view.MenuItem;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.Toolbar;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.viewbinding.ViewBinding;

import com.fongmi.android.tv.Product;
import com.fongmi.android.tv.R;
import com.fongmi.android.tv.cache.CacheConfig;
import com.fongmi.android.tv.cache.CacheEngine;
import com.fongmi.android.tv.cache.CacheState;
import com.fongmi.android.tv.cache.CacheStore;
import com.fongmi.android.tv.databinding.ActivityCacheBinding;
import com.fongmi.android.tv.ui.adapter.CacheAdapter;
import com.fongmi.android.tv.ui.base.BaseActivity;
import com.fongmi.android.tv.utils.Task;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * 缓存页（克隆收藏页骨架）：扫盘列剧，点剧进正常详情页（本地模式）观看；
 * 工具栏删除按钮旁有刷新按钮（与收藏/历史页同位同类），点击重新扫盘。
 * 管理以手机文件管理为主，app 内只做基础删除（整剧/清空，二次确认）。
 * 总开关关闭时入口守卫直接拦截。
 */
public class CacheActivity extends BaseActivity implements CacheAdapter.OnClickListener {

    private int appliedGap = -1;
    private int appliedText = -1;

    private ActivityCacheBinding mBinding;
    private CacheAdapter mAdapter;
    private final CacheEngine.Listener mEngineListener = this::getCache;

    public static void start(Activity activity) {
        activity.startActivity(new Intent(activity, CacheActivity.class));
    }

    @Override
    protected ViewBinding getBinding() {
        return mBinding = ActivityCacheBinding.inflate(getLayoutInflater());
    }

    @Override
    public void setSupportActionBar(@Nullable Toolbar toolbar) {
        super.setSupportActionBar(toolbar);
        getSupportActionBar().setDisplayHomeAsUpEnabled(true);
    }

    @Override
    protected void initView(Bundle savedInstanceState) {
        if (!CacheConfig.get().isEnabled()) {
            finish();
            return;
        }
        setSupportActionBar(mBinding.toolbar);
        mBinding.recycler.setHasFixedSize(true);
        Product.applyGridInsets(mBinding.recycler);
        mBinding.recycler.setLayoutManager(new GridLayoutManager(this, Product.getColumn(this)));
        mBinding.recycler.setAdapter(mAdapter = new CacheAdapter(this));
        mAdapter.setSize(Product.getSpec(this));
        appliedGap = com.fongmi.android.tv.setting.PlayerSetting.getGridGap();
        appliedText = com.fongmi.android.tv.setting.PlayerSetting.getGridText();
        CacheEngine.get().addListener(mEngineListener);
        getCache();
    }

    private void getCache() {
        if (mAdapter == null) return;
        Task.submit(() -> {
            List<CacheStore.Drama> items = new ArrayList<>();
            for (File root : CacheConfig.get().getRoots()) items.addAll(CacheStore.scan(root));
            for (CacheStore.Drama item : items) CacheStore.fillCounts(item);
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                mAdapter.setItems(items);
                mBinding.progressLayout.showContent(true, mAdapter.getItemCount());
            });
        });
    }

    @Override
    public void onItemClick(CacheStore.Drama item) {
        // 点剧进正常详情页（本地模式）：缓存范围内全部集装入选集，页内切集播本地文件
        VideoActivity.startCacheLocal(this, item.dir.getAbsolutePath(), item.title(), "");
    }

    @Override
    public void onItemDelete(CacheStore.Drama item) {
        new MaterialAlertDialogBuilder(this, com.fongmi.android.tv.ui.theme.ThemeEngine.dialogOverlayRes()).setTitle(R.string.dialog_delete_record).setMessage(R.string.cache_delete_drama).setNegativeButton(R.string.dialog_negative, null).setPositiveButton(R.string.dialog_positive, (dialog, which) -> {
            for (CacheState state : CacheStore.loadStates(item.dir)) CacheEngine.get().stopAndClean(state.id());
            Task.submit(() -> {
                CacheStore.deleteDrama(item.dir);
                runOnUiThread(() -> mAdapter.remove(item));
            });
        }).show();
    }

    @Override
    public boolean onLongClick() {
        mAdapter.setDelete(!mAdapter.isDelete());
        return true;
    }

    private void onClearAll() {
        if (mAdapter.getItemCount() == 0) return;
        new MaterialAlertDialogBuilder(this, com.fongmi.android.tv.ui.theme.ThemeEngine.dialogOverlayRes()).setTitle(R.string.dialog_delete_record).setMessage(R.string.cache_clear_msg).setNegativeButton(R.string.dialog_negative, null).setPositiveButton(R.string.dialog_positive, (dialog, which) -> {
            for (CacheState state : CacheEngine.get().snapshot()) if (!state.isDone()) CacheEngine.get().stopAndClean(state.id());
            Task.submit(() -> {
                for (File root : CacheConfig.get().getRoots()) {
                    for (File dir : CacheStore.listDramaDirs(root)) CacheStore.deleteDrama(dir);
                }
                runOnUiThread(() -> {
                    mAdapter.setDelete(false);
                    getCache();
                });
            });
        }).show();
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.menu_cache, menu);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        if (item.getItemId() == android.R.id.home) onBackInvoked();
        else if (item.getItemId() == R.id.refresh) getCache();
        else if (item.getItemId() == R.id.delete) {
            if (mAdapter.isDelete()) onClearAll();
            else if (mAdapter.getItemCount() > 0) mAdapter.setDelete(true);
        }
        return super.onOptionsItemSelected(item);
    }

    @Override
    protected void onBackInvoked() {
        if (mAdapter != null && mAdapter.isDelete()) mAdapter.setDelete(false);
        else super.onBackInvoked();
    }

    @Override
    protected void onDestroy() {
        CacheEngine.get().removeListener(mEngineListener);
        super.onDestroy();
    }
    @Override
    protected void onResume() {
        super.onResume();
        int gap = com.fongmi.android.tv.setting.PlayerSetting.getGridGap();
        int text = com.fongmi.android.tv.setting.PlayerSetting.getGridText();
        if (appliedGap != -1 && (gap != appliedGap || text != appliedText) && mAdapter != null) {
            appliedGap = gap;
            appliedText = text;
            mAdapter.setSize(Product.getSpec(this));
            Product.applyGridInsets(mBinding.recycler);
            mBinding.recycler.setAdapter(mAdapter);
        }
    }

}
