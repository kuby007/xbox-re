package com.fongmi.android.tv.ui.activity;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Parcelable;
import android.text.TextUtils;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.api.config.VodConfig;
import com.fongmi.android.tv.bean.Config;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.db.AppDatabase;
import com.fongmi.android.tv.event.RefreshEvent;
import com.fongmi.android.tv.impl.Callback;
import com.fongmi.android.tv.legado.LegadoStore;
import com.fongmi.android.tv.localbook.LocalBook;
import com.fongmi.android.tv.localbook.LocalBookImporter;
import com.fongmi.android.tv.localbook.LocalBookSession;
import com.fongmi.android.tv.read.ReadingRouter;
import com.fongmi.android.tv.read.ReadingSession;
import com.fongmi.android.tv.ui.theme.ThemeEngine;
import com.fongmi.android.tv.utils.FileChooser;
import com.fongmi.android.tv.utils.ScriptImport;
import com.fongmi.android.tv.utils.Task;
import com.fongmi.android.tv.utils.ToastUtil;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * 文件分享/打开方式总门（清单三份申报的落点，全 app 唯一文件入口）：
 * 外部点开/分享进来的文件先在本类判型再分发，成功大多静默完成或直接
 * 打开内容；只有真失败（读不到／定不了型／没存进去）才 Toast 一句原因。
 * <p>
 * 脚本（py/js/html 单文件与 zip 脚本集合）：落 LocalScriptSource 脚本
 * 文件夹（分享重规划 S-2 口径，落盘核心在 utils/ScriptImport）：已登记
 * 文件夹 1 个直用、0 个建默认包根（Download/oktvpro/本地包，含 py/js/html
 * 子夹）并登记、多个弹窗选；落盘后切接口到该包的脚本扫描.json 配置并
 * 切站点到新脚本（集合多脚本只切接口）。内部 files/plugins 体系只剩
 * 插件管理页的手工导入在用，与本门两套并存（D1）。
 * <p>
 * json：先经 ShareJudge 判型——点播接口登记进点播历史并切换（只登记
 * 地址不下载内容）、海阔规则转交 HkPageActivity 现行导入链、书源走
 * importBookSource，嗅不出弹窗让用户选。zip：判型分脚本集合／海阔／
 * 猫源（落稳本地路径后按接口登记，NodeBundle 接 zip）／漫画包（转交
 * LocalBookOpenActivity）。hk 归档（hkzip/hkpkg/hiker/rar/7z）直接转交
 * 海阔链；epub 转交 LocalBookOpenActivity；SEND 纯文本（海阔口令等）
 * 显式转交 HkPageActivity——海阔页的清单申报已摘除，能力靠转交保留。
 * <p>
 * txt 一类（扩展名 .txt，或无/杂扩展名且脚本嗅探不中）走阅读分发
 * （TxtFileJudge 三分）：书源 JSON → LegadoStore.importText 现行链登记
 * （整包多源、同 bookSourceUrl 覆盖），导完打开书源列表（LegadoActivity）；
 * 小说正文 → LocalBookImporter.importUri 现行链落本地书存储（流式拷贝、
 * 上限与索引口径全随现行导入），直接打开阅读器（LocalBookSession＋
 * ReadingRouter，与 LocalBookOpenActivity 同路）。取舍钉死：扩展名是 .txt
 * 就只走阅读分发，不许 py/js 内容嗅探翻案抢走（py 被误命名 .txt 极少，
 * 真发生了它会按正文落成本地书，详见 txt 导入账）；但带海阔口令标记的
 * txt 先转交海阔链（ShareJudge.looksLikeHkRuleText 预检）。
 */
public class ImportActivity extends AppCompatActivity {

    /** 导入体积上限：脚本源常见几十~几百 KB，10MB 足够兜住胖源、又挡住误点的大文件 */
    private static final long MAX_BYTES = 10L * 1024 * 1024;

    /** txt 分发探头样本上限：判定只看头部，512KB 足够书源特征与章节行露头 */
    private static final int HEAD_BYTES = 512 * 1024;

    /** 书源文件上限：与书源现行文件导入同口径（LegadoActivity 选择器、LegadoStore.importFile 均 2MB） */
    private static final long SOURCE_MAX_BYTES = 2L * 1024 * 1024;

    /** 接口/猫源文件复制兜底上限：分享拿不到真实路径时整文件复制进默认包根 */
    private static final long CONFIG_MAX_BYTES = 50L * 1024 * 1024;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Intent intent = getIntent();
        // SEND 纯文本（海阔口令、magnet 文本等）不是文件：显式转交海阔页现行文本路，
        // 总门只接文件流。海阔页清单里的 SEND 申报已摘除，这条转交是它唯一的入口。
        if (Intent.ACTION_SEND.equals(intent.getAction())
                && intent.getParcelableExtra(Intent.EXTRA_STREAM) == null
                && !TextUtils.isEmpty(intent.getStringExtra(Intent.EXTRA_TEXT))) {
            forwardTextToHk(intent);
            return;
        }
        Uri uri = resolveUri(intent);
        if (uri == null) {
            finish();
            return;
        }
        Task.execute(() -> doImport(uri));
    }

    /** VIEW 取 data；SEND 取 EXTRA_STREAM；其余一律不接 */
    private Uri resolveUri(Intent intent) {
        if (intent == null) return null;
        if (Intent.ACTION_VIEW.equals(intent.getAction())) return intent.getData();
        if (Intent.ACTION_SEND.equals(intent.getAction())) {
            Parcelable p = intent.getParcelableExtra(Intent.EXTRA_STREAM);
            if (p instanceof Uri) return (Uri) p;
        }
        return null;
    }

    private void doImport(Uri uri) {
        String displayName = queryDisplayName(uri);
        String ext = PluginFileJudge.extensionOf(PluginFileJudge.sanitize(displayName));
        if ("txt".equals(ext)) {
            // .txt 钉死走阅读分发，不许脚本嗅探翻案（取舍见类头注）
            doImportTxt(uri, displayName, null);
            return;
        }
        if ("json".equals(ext)) {
            doImportJson(uri, displayName);
            return;
        }
        if ("html".equals(ext)) {
            doImportHtml(uri, displayName);
            return;
        }
        if ("zip".equals(ext) || "hkzip".equals(ext) || "hkpkg".equals(ext)
                || "hiker".equals(ext) || "rar".equals(ext) || "7z".equals(ext)
                || (displayName != null && displayName.toLowerCase(Locale.ROOT).endsWith(".hiker..bin"))) {
            doImportArchive(uri, displayName, ext);
            return;
        }
        if ("epub".equals(ext)) {
            forwardToBook(uri);
            return;
        }
        if (ext == null || (!"py".equals(ext) && !"js".equals(ext) && !"wv".equals(ext))) {
            // 无/杂扩展名：先探头嗅脚本（标志专一、优先），嗅不出再按 txt 三分
            HeadSample head = readHead(uri);
            if (head == null) {
                fail("读不到这个文件");
                return;
            }
            if (head.bytes.length == 0) {
                fail("文件是空的");
                return;
            }
            if (PluginFileJudge.sniff(head.bytes) != PluginFileJudge.Kind.UNKNOWN) {
                doImportScript(uri, displayName);
                return;
            }
            doImportTxt(uri, displayName, head);
            return;
        }
        doImportScript(uri, displayName);
    }

    private void doImportScript(Uri uri, String displayName) {
        byte[] bytes;
        try {
            bytes = readAll(uri, MAX_BYTES);
        } catch (TooLargeException e) {
            fail("文件太大了，超过 10MB 没法导入");
            return;
        } catch (Exception e) {
            fail("读不到这个文件");
            return;
        }
        if (bytes == null || bytes.length == 0) {
            fail("文件是空的");
            return;
        }
        PluginFileJudge.Verdict verdict = PluginFileJudge.judge(displayName, bytes);
        if (verdict.kind == PluginFileJudge.Kind.UNKNOWN) {
            fail("认不出这是哪种脚本");
            return;
        }
        boolean py = verdict.kind == PluginFileJudge.Kind.PY;
        String targetName = verdict.targetName != null ? verdict.targetName
                : fallbackScriptName(bytes, py);
        // 脚本文件夹只扫 .py/.js/.html：.wv 落夹前归一成 .js（内部插件目录的 wv 口径不带过来）
        if (targetName.toLowerCase(Locale.ROOT).endsWith(".wv")) {
            targetName = targetName.substring(0, targetName.length() - 3) + ".js";
        }
        String kind = py ? "py" : "js";
        String rel = kind + "/" + targetName;
        pickScriptRoot(root -> {
            File dest = ScriptImport.landBytes(root, rel, bytes);
            if (dest == null) {
                fail("没存进去，导入失败");
                return;
            }
            switchToPackage(root, dest, true, null);
        });
    }

    /** 文件夹三档的回调（可能在后台线程触发，落盘动作直接在回调里做） */
    private interface RootPick {
        void onPick(File root);
    }

    /**
     * 脚本文件夹三档：已登记 1 个直用、0 个建默认包根并登记、多个弹窗选。
     * 0/1 档在当前（后台）线程直接回调；多档选完回后台线程回调。
     */
    private void pickScriptRoot(RootPick pick) {
        List<String> dirs = ScriptImport.roots();
        if (dirs.size() == 1) {
            pick.onPick(new File(dirs.get(0)));
            return;
        }
        if (dirs.isEmpty()) {
            Task.execute(() -> {
                File root = ScriptImport.ensureDefaultRoot();
                if (root == null) fail("没法创建默认脚本文件夹");
                else pick.onPick(root);
            });
            return;
        }
        CharSequence[] labels = new CharSequence[dirs.size()];
        for (int i = 0; i < dirs.size(); i++) labels[i] = new File(dirs.get(i)).getName();
        runOnUiThread(() -> {
            if (isFinishing()) return;
            new MaterialAlertDialogBuilder(this, ThemeEngine.dialogOverlayRes())
                    .setTitle("选择脚本文件夹")
                    .setItems(labels, (dialog, which) ->
                            Task.execute(() -> pick.onPick(new File(dirs.get(which)))))
                    .setNegativeButton(R.string.dialog_negative, (dialog, which) -> finish())
                    .setOnCancelListener(dialog -> finish())
                    .show();
        });
    }

    /**
     * 切到包接口并打开落盘脚本：登记/复用该包的点播配置 → VodConfig.load
     * （load 自带 refresh 重扫，新文件自动进站点列表）→ 找到站点 setHome。
     * openSite=false 时只切接口、留包的默认首页（集合多脚本口径，D7）。
     */
    private void switchToPackage(File root, File dest, boolean openSite, String doneToast) {
        runOnUiThread(() -> {
            try {
                Config config = ScriptImport.configFor(root);
                VodConfig.load(config, new Callback() {
                    @Override
                    public void success() {
                        if (openSite && dest != null) {
                            Site site = ScriptImport.findSite(dest);
                            if (site != null) VodConfig.get().setHome(site);
                        }
                        if (doneToast != null) ToastUtil.show(ImportActivity.this, doneToast, Toast.LENGTH_LONG);
                        RefreshEvent.home();
                        startActivity(new Intent(ImportActivity.this, HomeActivity.class));
                        finish();
                    }

                    @Override
                    public void error(String msg) {
                        fail("脚本已导入，但接口加载失败");
                    }
                });
            } catch (Throwable t) {
                fail("脚本已导入，但接口登记失败");
            }
        });
    }

    /**
     * 无名导入的落盘名：按内容定名（import_＋SHA-256 前 10 位 hex）——同一脚本
     * 经无名通道反复导入必落同一文件、同名覆盖原地生效，列表仍是一条；
     * 不再按时间戳每次生新文件堆重复条目（他 2026-10-31 亲令「同名直接覆盖」）。
     * 定名失败兜底退回时间戳命名，保导入不死。
     */
    private static String fallbackScriptName(byte[] bytes, boolean py) {
        String suffix = py ? ".py" : ".js";
        try {
            byte[] digest = java.security.MessageDigest.getInstance("SHA-256").digest(bytes);
            StringBuilder sb = new StringBuilder("import_");
            for (int i = 0; i < 5; i++) sb.append(String.format("%02x", digest[i] & 0xff));
            return sb.append(suffix).toString();
        } catch (Exception e) {
            return "import_" + System.currentTimeMillis() + suffix;
        }
    }

    // ---------- txt 分发（书源／正文／拒收） ----------

    /** 头样本：bytes 为文件头部（≤HEAD_BYTES）；wholeFile 表示样本即全文（流已到尾） */
    private static class HeadSample {
        final byte[] bytes;
        final boolean wholeFile;

        HeadSample(byte[] bytes, boolean wholeFile) {
            this.bytes = bytes;
            this.wholeFile = wholeFile;
        }
    }

    private void doImportTxt(Uri uri, String displayName, HeadSample preRead) {
        HeadSample head = preRead != null ? preRead : readHead(uri);
        if (head == null) {
            fail("读不到这个文件");
            return;
        }
        if (head.bytes.length == 0) {
            fail("文件是空的");
            return;
        }
        // 海阔口令/规则文本混进 .txt 分享时转交海阔链，不许被正文判定吞掉
        if (ShareJudge.looksLikeHkRuleText(head.bytes)) {
            forwardToHk(uri);
            return;
        }
        TxtFileJudge.Kind kind = TxtFileJudge.judge(head.bytes, head.wholeFile, querySize(uri));
        switch (kind) {
            case BOOK_SOURCE:
                importBookSource(uri);
                break;
            case NOVEL:
                importNovel(uri, displayName);
                break;
            default:
                fail("认不出这个文件是书源还是小说");
                break;
        }
    }

    /** 书源：现行导入链 LegadoStore.importText 登记（整包多源），导完打开书源列表；成功静默 */
    private void importBookSource(Uri uri) {
        byte[] bytes;
        try {
            bytes = readAll(uri, SOURCE_MAX_BYTES);
        } catch (TooLargeException e) {
            fail("书源文件太大了，超过 2MB 没法导入");
            return;
        } catch (Exception e) {
            fail("读不到这个文件");
            return;
        }
        try {
            // 最终裁定在导入器：逐项验 bookSourceUrl、坏项跳过、同 url 覆盖
            LegadoStore.importText(new String(bytes, StandardCharsets.UTF_8));
        } catch (Throwable t) {
            fail("书源没导进来，格式可能不对");
            return;
        }
        runOnUiThread(() -> {
            LegadoActivity.start(this);
            finish();
        });
    }

    /**
     * 正文：现行本地书链 LocalBookImporter.importUri 落盘＋建索引，直接开阅读器。
     * 文件名不以 .txt 结尾（探头嗅出的无扩展名正文）时先流式暂存成同名 .txt 再走同一条链，
     * 因为现行导入按文件名认格式；暂存文件在导入拷完后即删（导入是拷入私有目录，非引用原文件）。
     */
    private void importNovel(Uri uri, String displayName) {
        String name = PluginFileJudge.sanitize(displayName);
        boolean txtNamed = name != null && name.toLowerCase(Locale.ROOT).endsWith(".txt");
        File tmp = null;
        try {
            Uri target = uri;
            if (!txtNamed) {
                String base = "导入的小说";
                if (name != null) {
                    int dot = name.lastIndexOf('.');
                    base = dot > 0 ? name.substring(0, dot) : name;
                    if (base.isEmpty()) base = "导入的小说";
                }
                tmp = new File(getCacheDir(), base + ".txt");
                copyToFile(uri, tmp);
                target = Uri.fromFile(tmp);
            }
            LocalBookImporter.Result r = LocalBookImporter.importUri(getApplicationContext(), target);
            LocalBook book = r.book;
            String warn = r.warn;
            if (tmp != null) tmp.delete();
            runOnUiThread(() -> openNovel(book, warn));
        } catch (LocalBookImporter.ImportException e) {
            if (tmp != null) tmp.delete();
            fail(e.getMessage());
        } catch (Exception e) {
            if (tmp != null) tmp.delete();
            fail("这本书没导进来");
        }
    }

    /** 打开正文：与 LocalBookOpenActivity 同路（建会话→阅读器），导入侧的截断提示照现行口径出 */
    private void openNovel(LocalBook book, String warn) {
        if (book == null) {
            ToastUtil.show(this, "打不开这本书", Toast.LENGTH_LONG);
            finish();
            return;
        }
        if (warn != null && !warn.isEmpty()) {
            ToastUtil.show(this, warn, Toast.LENGTH_LONG);
        }
        ReadingSession s = LocalBookSession.build(book, 0);
        if (s != null) {
            if (s.kind == ReadingSession.Kind.COMIC) {
                ReadingRouter.openReadingWithStartPage(this, s, 0);
            } else {
                ReadingRouter.openReading(this, s);
            }
        } else {
            ToastUtil.show(this, "打不开这本书", Toast.LENGTH_LONG);
        }
        finish();
    }

    /** 只读头部样本（≤HEAD_BYTES），不整读大文件；打开流失败返回 null */
    private HeadSample readHead(Uri uri) {
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            if (in == null) return null;
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] chunk = new byte[8192];
            int len;
            while (buf.size() < HEAD_BYTES && (len = in.read(chunk, 0,
                    Math.min(chunk.length, HEAD_BYTES - buf.size()))) > 0) {
                buf.write(chunk, 0, len);
            }
            // 没填满样本上限就是流已到尾（样本即全文）；填满则不下整本结论
            return new HeadSample(buf.toByteArray(), buf.size() < HEAD_BYTES);
        } catch (Exception e) {
            return null;
        }
    }

    /** 流式暂存到文件（正文暂存用）；上限随本地书现行导入（2GB），超限抛 TooLargeException */
    private void copyToFile(Uri uri, File dest) throws Exception {
        try (InputStream in = getContentResolver().openInputStream(uri);
             OutputStream out = new FileOutputStream(dest)) {
            if (in == null) throw new IllegalStateException("openInputStream null");
            byte[] chunk = new byte[64 * 1024];
            int len;
            long total = 0;
            while ((len = in.read(chunk)) > 0) {
                total += len;
                if (total > 2L * 1024 * 1024 * 1024) throw new TooLargeException();
                out.write(chunk, 0, len);
            }
            if (total == 0) throw new IllegalStateException("empty");
        }
    }

    /** 文件总字节数：先问 SIZE 列，取不到 -1（判定侧以样本长度兜底） */
    private long querySize(Uri uri) {
        if ("content".equals(uri.getScheme())) {
            try (android.database.Cursor cursor = getContentResolver().query(uri, null, null, null, null)) {
                if (cursor != null && cursor.moveToFirst()) {
                    int idx = cursor.getColumnIndex(android.provider.OpenableColumns.SIZE);
                    if (idx >= 0 && !cursor.isNull(idx)) return cursor.getLong(idx);
                }
            } catch (Exception ignored) {
            }
        }
        return -1;
    }

    // ---------- 分享总门新分发（json／zip／html／转交） ----------

    /** json：先判型再分发；嗅不出让用户选，不猜 */
    private void doImportJson(Uri uri, String displayName) {
        HeadSample head = readHead(uri);
        if (head == null) {
            fail("读不到这个文件");
            return;
        }
        if (head.bytes.length == 0) {
            fail("文件是空的");
            return;
        }
        switch (ShareJudge.judgeJson(head.bytes)) {
            case VOD_CONFIG:
                registerConfig(uri, displayName);
                break;
            case HK_RULE:
                forwardToHk(uri);
                break;
            case BOOK_SOURCE:
                importBookSource(uri);
                break;
            default:
                askRoute(R.string.share_ask_json,
                        new int[]{R.string.share_import_config, R.string.share_import_hk, R.string.share_import_book},
                        new Runnable[]{
                                () -> registerConfig(uri, displayName),
                                () -> forwardToHk(uri),
                                () -> importBookSource(uri)});
                break;
        }
    }

    /** 归档：hk 专用格式直接转交；zip 先列条目判型，嗅不出让用户选 */
    private void doImportArchive(Uri uri, String displayName, String ext) {
        if (!"zip".equals(ext)) {
            forwardToHk(uri);
            return;
        }
        ZipScan scan = scanZip(uri);
        if (scan == null) {
            fail("读不到这个文件");
            return;
        }
        switch (ShareJudge.judgeZip(scan.names, scan.jsonHeads)) {
            case CAT:
                registerConfig(uri, displayName);
                break;
            case HK:
                forwardToHk(uri);
                break;
            case SCRIPTS:
                importScriptZip(uri);
                break;
            case BOOK:
                forwardToBook(uri);
                break;
            default:
                askRoute(R.string.share_ask_zip,
                        new int[]{R.string.share_import_script, R.string.share_import_hk, R.string.share_import_cat},
                        new Runnable[]{
                                () -> importScriptZip(uri),
                                () -> forwardToHk(uri),
                                () -> registerConfig(uri, displayName)});
                break;
        }
    }

    /** zip 扫描结果：全部条目名＋根部 json 条目的头部样本（判内嵌海阔规则用） */
    private static class ZipScan {
        final List<String> names = new ArrayList<>();
        final List<byte[]> jsonHeads = new ArrayList<>();
    }

    private ZipScan scanZip(Uri uri) {
        InputStream in;
        try {
            in = getContentResolver().openInputStream(uri);
        } catch (Exception e) {
            return null;
        }
        if (in == null) return null;
        ZipScan scan = new ZipScan();
        try (ZipInputStream zip = new ZipInputStream(in)) {
            ZipEntry entry;
            byte[] buf = new byte[8192];
            while ((entry = zip.getNextEntry()) != null) {
                String name = entry.getName();
                scan.names.add(name);
                if (scan.jsonHeads.size() < 3 && !name.contains("/")
                        && name.toLowerCase(Locale.ROOT).endsWith(".json")) {
                    ByteArrayOutputStream head = new ByteArrayOutputStream();
                    int len;
                    while (head.size() < 64 * 1024 && (len = zip.read(buf, 0,
                            Math.min(buf.length, 64 * 1024 - head.size()))) > 0) {
                        head.write(buf, 0, len);
                    }
                    scan.jsonHeads.add(head.toByteArray());
                }
            }
            return scan;
        } catch (Exception e) {
            return null;
        }
    }

    /** zip 里的一个脚本条目：落盘相对路径＋内容 */
    private static class ZipScript {
        final String rel;
        final byte[] bytes;

        ZipScript(String rel, byte[] bytes) {
            this.rel = rel;
            this.bytes = bytes;
        }
    }

    /** zip 脚本集合：先收齐 py/js/html 条目，再按文件夹三档落盘；单个切站点、多个只切接口（D7） */
    private void importScriptZip(Uri uri) {
        List<ZipScript> scripts = new ArrayList<>();
        InputStream in;
        try {
            in = getContentResolver().openInputStream(uri);
        } catch (Exception e) {
            in = null;
        }
        if (in == null) {
            fail("读不到这个文件");
            return;
        }
        try (ZipInputStream zip = new ZipInputStream(in)) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (entry.isDirectory()) continue;
                String name = entry.getName().replace('\\', '/');
                if (name.contains("__MACOSX")) continue;
                String base = name.substring(name.lastIndexOf('/') + 1);
                if (base.startsWith(".")) continue;
                String ext = PluginFileJudge.extensionOf(base);
                String kind;
                if ("py".equals(ext)) kind = "py";
                else if ("js".equals(ext) || "wv".equals(ext)) kind = "js";
                else if ("html".equals(ext)) kind = "html";
                else continue;
                String rel = zipTargetRel(name, kind);
                if (rel == null) continue;
                byte[] bytes = readEntry(zip);
                if (bytes == null || bytes.length == 0) continue;
                scripts.add(new ZipScript(rel, bytes));
                if (scripts.size() >= 200) break;
            }
        } catch (Exception ignored) {
        }
        if (scripts.isEmpty()) {
            fail("压缩包里没有可导入的脚本");
            return;
        }
        pickScriptRoot(root -> {
            File first = null;
            int landed = 0;
            for (ZipScript s : scripts) {
                File dest = ScriptImport.landBytes(root, s.rel, s.bytes);
                if (dest != null) {
                    landed++;
                    if (first == null) first = dest;
                }
            }
            if (landed == 0 || first == null) {
                fail("没存进去，导入失败");
                return;
            }
            boolean single = landed == 1;
            switchToPackage(root, first, single, single ? null : "已导入 " + landed + " 个脚本");
        });
    }

    /**
     * zip 条目落盘相对路径：已在 py/js/html 子夹里的保持内部结构，否则按类型
     * 归入对应子夹；基名归一（剥避让缀号、.wv→.js）。含 .. 段的条目拒绝（防穿出包根）。
     */
    private static String zipTargetRel(String entryName, String kind) {
        String name = entryName;
        while (name.startsWith("/")) name = name.substring(1);
        for (String seg : name.split("/")) if ("..".equals(seg)) return null;
        String base = name.substring(name.lastIndexOf('/') + 1);
        String canonical = PluginFileJudge.canonicalName(base);
        if (canonical != null) {
            if (canonical.toLowerCase(Locale.ROOT).endsWith(".wv")) {
                canonical = canonical.substring(0, canonical.length() - 3) + ".js";
            }
            name = name.substring(0, name.length() - base.length()) + canonical;
        }
        String first = name.contains("/") ? name.substring(0, name.indexOf('/')) : "";
        if ("py".equals(first) || "js".equals(first) || "html".equals(first)) return name;
        return kind + "/" + name;
    }

    /** 读当前 zip 条目全文（脚本上限 10MB，超限返回 null 跳过该条目） */
    private byte[] readEntry(ZipInputStream zip) throws Exception {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        byte[] chunk = new byte[8192];
        int len;
        while ((len = zip.read(chunk)) > 0) {
            if (buf.size() + len > MAX_BYTES) return null;
            buf.write(chunk, 0, len);
        }
        return buf.toByteArray();
    }

    /** html 脚本：按文件夹三档落进包内 html/ 子夹，切接口并打开 */
    private void doImportHtml(Uri uri, String displayName) {
        byte[] bytes;
        try {
            bytes = readAll(uri, MAX_BYTES);
        } catch (TooLargeException e) {
            fail("文件太大了，超过 10MB 没法导入");
            return;
        } catch (Exception e) {
            fail("读不到这个文件");
            return;
        }
        if (bytes == null || bytes.length == 0) {
            fail("文件是空的");
            return;
        }
        String name = PluginFileJudge.sanitize(displayName);
        if (name == null || !name.toLowerCase(Locale.ROOT).endsWith(".html")) {
            name = fallbackName(bytes, ".html");
        } else {
            name = PluginFileJudge.normalizeExtCase(name);
        }
        String rel = "html/" + name;
        pickScriptRoot(root -> {
            File dest = ScriptImport.landBytes(root, rel, bytes);
            if (dest == null) {
                fail("没存进去，导入失败");
                return;
            }
            switchToPackage(root, dest, true, null);
        });
    }

    /** 无名落盘名（html 用）：内容哈希定名，同脚本反复导入仍是一份 */
    private static String fallbackName(byte[] bytes, String suffix) {
        try {
            byte[] digest = java.security.MessageDigest.getInstance("SHA-256").digest(bytes);
            StringBuilder sb = new StringBuilder("import_");
            for (int i = 0; i < 5; i++) sb.append(String.format("%02x", digest[i] & 0xff));
            return sb.append(suffix).toString();
        } catch (Exception e) {
            return "import_" + System.currentTimeMillis() + suffix;
        }
    }

    /**
     * 接口登记（点播 json 与猫源 zip 共用）：只登记地址、绝不下载内容——
     * 能拿到真实本地路径就登记路径；拿不到（仅 content:// 临时授权）才把
     * 文件复制进默认包根、登记副本地址（D2）。登记后 VodConfig.load 切换。
     */
    private void registerConfig(Uri uri, String displayName) {
        String path = resolveStablePath(uri, displayName);
        if (path == null) {
            fail("读不到这个文件");
            return;
        }
        String name = configName(displayName);
        runOnUiThread(() -> {
            try {
                Config exists = AppDatabase.get().getConfigDao().find(path, 0);
                Config config = exists != null ? exists
                        : Config.create(0).url(path).name(name).update();
                VodConfig.load(config, new Callback() {
                    @Override
                    public void success() {
                        startActivity(new Intent(ImportActivity.this, HomeActivity.class));
                        finish();
                    }

                    @Override
                    public void error(String msg) {
                        fail("接口加载失败，请检查文件是否正确");
                    }
                });
            } catch (Throwable t) {
                fail("接口登记失败");
            }
        });
    }

    private String resolveStablePath(Uri uri, String displayName) {
        if ("file".equals(uri.getScheme())) return uri.getPath();
        String path = FileChooser.getPathFromUri(uri);
        if (path != null && new File(path).exists()) return path;
        try {
            byte[] bytes = readAll(uri, CONFIG_MAX_BYTES);
            if (bytes == null || bytes.length == 0) return null;
            String name = PluginFileJudge.sanitize(displayName);
            if (name == null) name = "imported.json";
            File dest = ScriptImport.landBytes(ScriptImport.defaultRoot(), name, bytes);
            return dest == null ? null : dest.getAbsolutePath();
        } catch (Exception e) {
            return null;
        }
    }

    private static String configName(String displayName) {
        String name = PluginFileJudge.sanitize(displayName);
        if (name == null) return "导入的接口";
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    /** 嗅不出时的选择弹窗：现有 Material 弹窗元素＋跟随主题的 dialog overlay */
    private void askRoute(int titleRes, int[] labelRes, Runnable[] actions) {
        CharSequence[] labels = new CharSequence[labelRes.length];
        for (int i = 0; i < labelRes.length; i++) labels[i] = getString(labelRes[i]);
        runOnUiThread(() -> {
            if (isFinishing()) return;
            new MaterialAlertDialogBuilder(this, ThemeEngine.dialogOverlayRes())
                    .setTitle(titleRes)
                    .setItems(labels, (dialog, which) -> Task.execute(actions[which]))
                    .setNegativeButton(R.string.dialog_negative, (dialog, which) -> finish())
                    .setOnCancelListener(dialog -> finish())
                    .show();
        });
    }

    /** 转交海阔页：显式 VIEW＋原 Uri，海阔页 onCreate 的现行分发全量承接 */
    private void forwardToHk(Uri uri) {
        runOnUiThread(() -> {
            try {
                Intent it = new Intent(Intent.ACTION_VIEW, uri);
                it.setClass(this, HkPageActivity.class);
                it.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                startActivity(it);
                finish();
            } catch (Exception e) {
                fail("无法打开此文件");
            }
        });
    }

    /** SEND 纯文本转交海阔页（口令/magnet 文本路与海阔页现行处理一致） */
    private void forwardTextToHk(Intent src) {
        try {
            Intent it = new Intent(this, HkPageActivity.class);
            it.setAction(Intent.ACTION_SEND);
            it.setType("text/plain");
            it.putExtra(Intent.EXTRA_TEXT, src.getStringExtra(Intent.EXTRA_TEXT));
            startActivity(it);
        } catch (Exception ignored) {
        }
        finish();
    }

    /** epub／漫画包 zip 转交本地书打开页（与海阔页现行 epub 支同路） */
    private void forwardToBook(Uri uri) {
        runOnUiThread(() -> {
            try {
                Intent it = new Intent(Intent.ACTION_VIEW, uri);
                it.setClass(this, com.fongmi.android.tv.localbook.LocalBookOpenActivity.class);
                it.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                startActivity(it);
                finish();
            } catch (Exception e) {
                fail("无法打开此文件");
            }
        });
    }

    /** 失败才出声：一句原因＋收尾。成功路径永不走这里 */
    private void fail(String reason) {
        runOnUiThread(() -> {
            ToastUtil.show(this, reason, Toast.LENGTH_LONG);
            finish();
        });
    }

    private static class TooLargeException extends Exception {
    }

    private byte[] readAll(Uri uri, long cap) throws Exception {
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            if (in == null) throw new IllegalStateException("openInputStream null");
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] chunk = new byte[8192];
            int len;
            while ((len = in.read(chunk)) > 0) {
                if (buf.size() + len > cap) throw new TooLargeException();
                buf.write(chunk, 0, len);
            }
            return buf.toByteArray();
        }
    }

    /** 文件名：先问 DISPLAY_NAME，没有再退 lastPathSegment（照 PluginActivity.getFileName 口径） */
    private String queryDisplayName(Uri uri) {
        String result = null;
        if ("content".equals(uri.getScheme())) {
            try (android.database.Cursor cursor = getContentResolver().query(uri, null, null, null, null)) {
                if (cursor != null && cursor.moveToFirst()) {
                    int idx = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME);
                    if (idx >= 0) result = cursor.getString(idx);
                }
            } catch (Exception ignored) {
            }
        }
        if (result == null) result = uri.getLastPathSegment();
        return result;
    }
}
