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
import com.fongmi.android.tv.bean.History;
import com.fongmi.android.tv.cache.CacheConfig;
import com.fongmi.android.tv.cache.CacheEngine;
import com.fongmi.android.tv.cache.CacheProgress;
import com.fongmi.android.tv.cache.CacheState;
import com.fongmi.android.tv.cache.CacheStore;
import com.fongmi.android.tv.databinding.ActivityCacheDetailBinding;
import com.fongmi.android.tv.ui.adapter.CacheEpisodeAdapter;
import com.fongmi.android.tv.ui.base.BaseActivity;
import com.fongmi.android.tv.App;
import com.fongmi.android.tv.utils.FileUtil;
import com.fongmi.android.tv.utils.Notify;
import com.fongmi.android.tv.utils.Task;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 缓存剧的选集管理页：每集实时状态（完成/大小、缓存中/速度+进度条+百分比、
 * 已暂停/排队中/失败、已看 mm:ss）。单击口径（与本地详情页定稿协调）：
 * 已完成集 → 进正常详情页（本地模式）播放入口；未完成集 → 暂停/恢复切换；
 * 长按删除单集。引擎进度回调高频，列表刷新节流到 1 秒（速度采样同节拍，不抖）。
 */
public class CacheDetailActivity extends BaseActivity implements CacheEpisodeAdapter.OnClickListener {

    private static final long REFRESH_THROTTLE_MS = 1000;

    private ActivityCacheDetailBinding mBinding;
    private CacheEpisodeAdapter mAdapter;
    private File mDramaDir;
    private String mTitle = "";
    private long mLastLoad;
    private boolean mLoadPending;
    private final CacheEngine.Listener mEngineListener = this::onEngineChanged;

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

    /** 引擎回调节流：1 秒内多次回调只补刷一次，避免逐分片扫盘与速度数字抖动。 */
    private void onEngineChanged() {
        long now = System.currentTimeMillis();
        if (now - mLastLoad >= REFRESH_THROTTLE_MS) {
            getEpisodes();
        } else if (!mLoadPending) {
            mLoadPending = true;
            App.post(() -> {
                mLoadPending = false;
                getEpisodes();
            }, REFRESH_THROTTLE_MS);
        }
    }

    private void getEpisodes() {
        if (mAdapter == null || mDramaDir == null) return;
        mLastLoad = System.currentTimeMillis();
        Task.submit(() -> {
            CacheStore.Drama drama = CacheStore.scanDrama(mDramaDir);
            List<CacheState> states = CacheStore.loadStates(mDramaDir);
            String title = drama == null ? mDramaDir.getName() : drama.title();
            Map<String, Long> watched = watchedPositions(title);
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
                Long pos = watched.get(state.episodeUrl);
                if (pos == null && row.file != null) pos = watched.get("file://" + row.file.playable.getAbsolutePath());
                row.watchedMs = pos == null ? 0 : pos;
                rows.add(row);
            }
            if (drama != null) {
                for (CacheStore.EpisodeFile ep : drama.episodes) {
                    if (matched.contains(ep.target.getAbsolutePath())) continue;
                    CacheEpisodeAdapter.Row row = new CacheEpisodeAdapter.Row();
                    row.file = ep;
                    Long pos = watched.get("file://" + ep.playable.getAbsolutePath());
                    row.watchedMs = pos == null ? 0 : pos;
                    rows.add(row);
                }
            }
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                mTitle = title;
                mBinding.toolbar.setTitle(title);
                mAdapter.setItems(rows);
                mBinding.progressLayout.showContent(true, mAdapter.getItemCount());
            });
        });
    }

    /** 已看位置：History 按剧名取行，以 episodeUrl 对集（在线原址或本地 file:// 地址都认）。 */
    private Map<String, Long> watchedPositions(String title) {
        Map<String, Long> map = new HashMap<>();
        try {
            for (History history : History.findByName(title)) {
                if (history.getPosition() > 0 && !history.getEpisodeUrl().isEmpty()) {
                    map.merge(history.getEpisodeUrl(), history.getPosition(), Math::max);
                }
            }
        } catch (Exception ignored) {
        }
        return map;
    }

    @Override
    public String statusText(CacheEpisodeAdapter.Row row) {
        String base;
        if (row.state == null) {
            base = getString(R.string.cache_done_size, FileUtil.byteCountToDisplaySize(row.file == null ? 0 : row.file.size));
        } else {
            CacheState s = row.state;
            switch (s.status) {
                case CacheState.DOWNLOADING:
                    base = getString(R.string.cache_downloading_speed, CacheProgress.speedLabel(CacheEngine.get().speedOf(s.id())));
                    break;
                case CacheState.QUEUED:
                    base = getString(R.string.cache_queued);
                    break;
                case CacheState.PAUSED:
                    base = getString(R.string.cache_paused);
                    break;
                case CacheState.FAILED:
                    base = getString(R.string.cache_failed) + (s.error.isEmpty() ? "" : ": " + s.error);
                    break;
                default:
                    base = getString(R.string.cache_done_size, FileUtil.byteCountToDisplaySize(row.file == null ? s.totalBytes : row.file.size));
            }
        }
        if (row.watchedMs > 0) base += " · " + getString(R.string.cache_watched, CacheProgress.positionLabel(row.watchedMs));
        return base;
    }

    @Override
    public int progressOf(CacheEpisodeAdapter.Row row) {
        if (row.state == null) return -1;
        if (!CacheState.DOWNLOADING.equals(row.state.status) && !CacheState.PAUSED.equals(row.state.status)) return -1;
        return CacheProgress.percent(row.state, CacheEngine.get().liveBytesOf(row.state.id()));
    }

    @Override
    public void onItemClick(CacheEpisodeAdapter.Row row) {
        if (row.playable()) {
            // 已完成集：进正常详情页（本地模式）在页内切集播本地文件
            String selKey = row.state != null ? "f" + row.state.flagIndex + "e" + row.state.episodeIndex : row.file.playable.getAbsolutePath();
            VideoActivity.startCacheLocal(this, mDramaDir.getAbsolutePath(), mTitle, selKey);
        } else if (row.state != null) {
            if (row.state.isDone()) {
                Notify.show(R.string.cache_file_missing);
            } else if (row.state.isActive()) {
                CacheEngine.get().pause(row.state.id());
            } else if (CacheEngine.get().resume(row.state.id()) == CacheEngine.EnqueueResult.WIFI_BLOCKED) {
                Notify.show(R.string.cache_wifi_blocked);
            }
        }
    }

    @Override
    public void onItemDelete(CacheEpisodeAdapter.Row row) {
        new MaterialAlertDialogBuilder(this, com.fongmi.android.tv.ui.theme.ThemeEngine.dialogOverlayRes()).setTitle(R.string.dialog_delete_record).setMessage(R.string.cache_delete_episode).setNegativeButton(R.string.dialog_negative, null).setPositiveButton(R.string.dialog_positive, (dialog, which) -> {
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
