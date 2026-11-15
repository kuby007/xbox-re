package com.fongmi.android.tv.ui.activity;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.MenuItem;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.Toolbar;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.viewbinding.ViewBinding;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.api.SiteApi;
import com.fongmi.android.tv.cache.CacheConfig;
import com.fongmi.android.tv.cache.CacheEngine;
import com.fongmi.android.tv.cache.CacheState;
import com.fongmi.android.tv.cache.CacheStore;
import com.fongmi.android.tv.databinding.ActivityCacheDetailBinding;
import com.fongmi.android.tv.ui.adapter.CacheEpisodeAdapter;
import com.fongmi.android.tv.ui.base.BaseActivity;
import com.fongmi.android.tv.utils.FileUtil;
import com.fongmi.android.tv.utils.Notify;
import com.fongmi.android.tv.utils.Task;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 缓存剧的选集列表：点集以 file:// 走 VideoActivity 既有本地播放链（PUSH 入口），
 * 进度由 VideoActivity 写回现有 History；未完成集点按状态继续/暂停，长按删除单集。
 */
public class CacheDetailActivity extends BaseActivity implements CacheEpisodeAdapter.OnClickListener {

    private ActivityCacheDetailBinding mBinding;
    private CacheEpisodeAdapter mAdapter;
    private File mDramaDir;
    private String mTitle = "";
    private final CacheEngine.Listener mEngineListener = this::getEpisodes;

    public static void start(Activity activity, String dramaPath) {
        Intent intent = new Intent(activity, CacheDetailActivity.class);
        intent.putExtra("path", dramaPath);
        activity.startActivity(intent);
    }

    @Override
    protected ViewBinding getBinding() {
        return mBinding = ActivityCacheDetailBinding.inflate(getLayoutInflater());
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
        mDramaDir = new File(getIntent().getStringExtra("path") == null ? "" : getIntent().getStringExtra("path"));
        setSupportActionBar(mBinding.toolbar);
        mBinding.recycler.setLayoutManager(new LinearLayoutManager(this));
        mBinding.recycler.setAdapter(mAdapter = new CacheEpisodeAdapter(this));
        CacheEngine.get().addListener(mEngineListener);
        getEpisodes();
    }

    private void getEpisodes() {
        if (mAdapter == null || mDramaDir == null) return;
        Task.submit(() -> {
            CacheStore.Drama drama = CacheStore.scanDrama(mDramaDir);
            List<CacheState> states = CacheStore.loadStates(mDramaDir);
            List<CacheEpisodeAdapter.Row> rows = new ArrayList<>();
            Set<String> matched = new HashSet<>();
            for (CacheState state : states) {
                CacheEpisodeAdapter.Row row = new CacheEpisodeAdapter.Row();
                row.state = state;
                if (drama != null && state.relPath != null && !state.relPath.isEmpty()) {
                    for (CacheStore.EpisodeFile ep : drama.episodes) {
                        File target = new File(mDramaDir, state.relPath);
                        if (ep.target.equals(target)) {
                            row.file = ep;
                            matched.add(ep.target.getAbsolutePath());
                            break;
                        }
                    }
                }
                rows.add(row);
            }
            if (drama != null) {
                for (CacheStore.EpisodeFile ep : drama.episodes) {
                    if (matched.contains(ep.target.getAbsolutePath())) continue;
                    CacheEpisodeAdapter.Row row = new CacheEpisodeAdapter.Row();
                    row.file = ep;
                    rows.add(row);
                }
            }
            String title = drama == null ? mDramaDir.getName() : drama.title();
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                mTitle = title;
                mBinding.toolbar.setTitle(title);
                mAdapter.setItems(rows);
                mBinding.progressLayout.showContent(true, mAdapter.getItemCount());
            });
        });
    }

    @Override
    public String statusText(CacheEpisodeAdapter.Row row) {
        if (row.state == null) return FileUtil.byteCountToDisplaySize(row.file == null ? 0 : row.file.size);
        CacheState s = row.state;
        switch (s.status) {
            case CacheState.DOWNLOADING:
                return s.totalSegments > 0 ? getString(R.string.cache_downloading, s.doneSegments, s.totalSegments) : getString(R.string.cache_downloading_plain);
            case CacheState.QUEUED:
                return getString(R.string.cache_queued);
            case CacheState.PAUSED:
                return s.totalSegments > 0 ? getString(R.string.cache_paused) + " " + s.doneSegments + "/" + s.totalSegments : getString(R.string.cache_paused);
            case CacheState.FAILED:
                return getString(R.string.cache_failed) + (s.error.isEmpty() ? "" : ": " + s.error);
            default:
                return FileUtil.byteCountToDisplaySize(row.file == null ? s.totalBytes : row.file.size);
        }
    }

    @Override
    public void onItemClick(CacheEpisodeAdapter.Row row) {
        if (row.playable()) {
            String name = mTitle + " " + row.name();
            VideoActivity.start(this, SiteApi.PUSH, "file://" + row.file.playable.getAbsolutePath(), name);
        } else if (row.state != null) {
            if (row.state.isActive()) CacheEngine.get().pause(row.state.id());
            else if (CacheEngine.get().resume(row.state.id()) == CacheEngine.EnqueueResult.WIFI_BLOCKED) Notify.show(R.string.cache_wifi_blocked);
        }
    }

    @Override
    public void onItemDelete(CacheEpisodeAdapter.Row row) {
        new MaterialAlertDialogBuilder(this).setTitle(R.string.dialog_delete_record).setMessage(R.string.cache_delete_episode).setNegativeButton(R.string.dialog_negative, null).setPositiveButton(R.string.dialog_positive, (dialog, which) -> {
            if (row.state != null) CacheEngine.get().stopAndClean(row.state.id());
            Task.submit(() -> {
                CacheStore.deleteEpisode(mDramaDir, row.file, row.state);
                runOnUiThread(() -> {
                    if (!mDramaDir.exists()) finish();
                    else getEpisodes();
                });
            });
        }).show();
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        if (item.getItemId() == android.R.id.home) onBackInvoked();
        return super.onOptionsItemSelected(item);
    }

    @Override
    protected void onDestroy() {
        CacheEngine.get().removeListener(mEngineListener);
        super.onDestroy();
    }
}
