package com.fongmi.android.tv.utils.localize;

import com.fongmi.android.tv.App;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * 接口管理 / 本地化的文件落点：名册与工作状态都放在 App 私有 files 目录，
 * 只有本地化产物包落在用户可见的保存路径（见 LocalizeSetting）。
 */
public final class LocalizeFiles {

    private LocalizeFiles() {
    }

    public static File registryFile() {
        return new File(App.get().getFilesDir(), "interface_registry.json");
    }

    public static File workDir() {
        File dir = new File(App.get().getFilesDir(), "interface_work");
        if (!dir.exists()) dir.mkdirs();
        return dir;
    }

    public static File workFile(String url) {
        return new File(workDir(), md5(url == null ? "" : url) + ".json");
    }

    public static String md5(String text) {
        try {
            byte[] digest = MessageDigest.getInstance("MD5").digest(text.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                sb.append(Character.forDigit((b >> 4) & 0xF, 16));
                sb.append(Character.forDigit(b & 0xF, 16));
            }
            return sb.toString();
        } catch (Exception e) {
            return Integer.toHexString(text.hashCode());
        }
    }

    public static String read(File file) {
        if (file == null || !file.exists()) return "";
        try (FileInputStream in = new FileInputStream(file)) {
            byte[] data = new byte[(int) file.length()];
            int off = 0;
            while (off < data.length) {
                int n = in.read(data, off, data.length - off);
                if (n < 0) break;
                off += n;
            }
            return new String(data, 0, off, StandardCharsets.UTF_8);
        } catch (IOException e) {
            return "";
        }
    }

    /** 先写临时文件再改名，避免半截文件被下一次读取当成有效数据。 */
    public static boolean write(File file, String content) {
        if (file == null) return false;
        File parent = file.getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();
        File tmp = new File(parent, file.getName() + ".tmp");
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            out.write((content == null ? "" : content).getBytes(StandardCharsets.UTF_8));
            out.flush();
        } catch (IOException e) {
            return false;
        }
        if (file.exists() && !file.delete()) return false;
        return tmp.renameTo(file);
    }

    /**
     * Android 内置 org.json 序列化会把每个 '/' 写成 '\/'（合法 JSON、解析无异，但用户可见的生成文件与代码视图里满是反斜杠）。
     * 本方法按转义单元逐个扫描、只把 '\/' 还原为 '/'，其余转义（双反斜杠、引号、unicode 转义等）整段原样保留——解析语义逐字不变：
     * 数据里真实的「反斜杠+斜杠」序列化为 '\\/'，会被当作 '\\' 单元 + '/' 处理、回读仍是原文，不会丢字。
     */
    public static String unescapeSlashes(String text) {
        if (text == null || text.indexOf('\\') < 0) return text;
        StringBuilder out = new StringBuilder(text.length());
        int i = 0;
        while (i < text.length()) {
            char c = text.charAt(i);
            if (c != '\\' || i + 1 >= text.length()) {
                out.append(c);
                i++;
                continue;
            }
            char next = text.charAt(i + 1);
            if (next == '/') {
                out.append('/');
                i += 2;
            } else if (next == 'u' && i + 5 < text.length()) {
                out.append(text, i, i + 6);
                i += 6;
            } else {
                out.append(text, i, i + 2);
                i += 2;
            }
        }
        return out.toString();
    }
}
