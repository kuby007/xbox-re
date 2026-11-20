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
}
