package com.fongmi.android.tv.utils.localize;

import android.text.TextUtils;

import com.fongmi.android.tv.App;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 单个接口的编辑工作状态：工作区 / 回收站的条目次序，以及逐条目改过的代码文本。
 * 本地化一律以这份编辑结果为准；在线接口本身的次序与内容不受影响。
 *
 * 持久化口径（UM 可见即可得）：本地数据（file:/绝对路径，我们自己拥有的数据）
 * 按接口地址落盘；在线接口的数据可变、前端编辑仅服务于本地化，工作状态只存
 * 会话内存（SESSION），不落盘、不跨会话恢复——本地化时把当次编辑写进产物 JSON。
 *
 * 条目 id 约定：spider 固定为 "spider"；站点为 "site:&lt;key&gt;"；直播为 "live:&lt;name&gt;"。
 */
public final class InterfaceWorkState {

    /** 在线接口的会话内工作状态（key = 接口地址）。 */
    private static final Map<String, InterfaceWorkState> SESSION = new LinkedHashMap<>();

    public List<String> work = new ArrayList<>();
    public List<String> rec = new ArrayList<>();
    public Map<String, String> edits = new LinkedHashMap<>();
    public boolean initialized;

    private static boolean persistent(String url) {
        return LocalizeEngine.isLocalUrl(url);
    }

    public static String spiderId() {
        return "spider";
    }

    public static String siteId(String key) {
        return "site:" + (key == null ? "" : key);
    }

    public static String liveId(String name) {
        return "live:" + (name == null ? "" : name);
    }

    public static InterfaceWorkState load(String url) {
        if (!persistent(url)) {
            InterfaceWorkState state = SESSION.get(url);
            if (state == null) {
                state = new InterfaceWorkState();
                SESSION.put(url, state);
            }
            return state;
        }
        String json = LocalizeFiles.read(LocalizeFiles.workFile(url));
        if (!TextUtils.isEmpty(json)) {
            try {
                InterfaceWorkState state = App.gson().fromJson(json, InterfaceWorkState.class);
                if (state != null) {
                    if (state.work == null) state.work = new ArrayList<>();
                    if (state.rec == null) state.rec = new ArrayList<>();
                    if (state.edits == null) state.edits = new LinkedHashMap<>();
                    return state;
                }
            } catch (Exception ignored) {
            }
        }
        return new InterfaceWorkState();
    }

    public void save(String url) {
        if (!persistent(url)) {
            SESSION.put(url, this);
            return;
        }
        LocalizeFiles.write(LocalizeFiles.workFile(url), App.gson().toJson(this));
    }

    public static void delete(String url) {
        SESSION.remove(url);
        File file = LocalizeFiles.workFile(url);
        if (file.exists()) file.delete();
    }

    public boolean inRec(String id) {
        return rec.contains(id);
    }

    /** 只保留仍然存在的条目（接口内容变更后清理已消失条目的状态与编辑）。 */
    public void retainOnly(Set<String> liveIds) {
        work.removeIf(id -> !liveIds.contains(id));
        rec.removeIf(id -> !liveIds.contains(id));
        edits.keySet().removeIf(id -> !liveIds.contains(id));
    }
}
