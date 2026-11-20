package com.fongmi.android.tv.utils;

import android.content.Intent;
import android.net.Uri;
import android.os.StatFs;
import android.text.TextUtils;

import androidx.core.content.FileProvider;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.R;
import com.fongmi.android.tv.impl.Callback;
import com.github.catvod.utils.Path;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.net.URLConnection;
import java.text.DecimalFormat;
import java.util.Enumeration;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

public class FileUtil {

    public static File getWall(int index) {
        return Path.files("wallpaper_" + index);
    }

    public static File getWallCache() {
        return Path.files("wallpaper_cache");
    }

    public static void openFile(File file) {
        Intent intent = new Intent(Intent.ACTION_VIEW);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        intent.setDataAndType(getShareUri(file), FileUtil.getMimeType(file.getName()));
        App.get().startActivity(intent);
    }

    public static void gzipCompress(File target) {
        byte[] buffer = new byte[16384];
        try (FileInputStream is = new FileInputStream(target); GZIPOutputStream os = new GZIPOutputStream(new FileOutputStream(target.getAbsolutePath() + ".gz"))) {
            int read;
            while ((read = is.read(buffer)) > 0) os.write(buffer, 0, read);
        } catch (IOException e) {
            e.printStackTrace();
        } finally {
            Path.clear(target);
        }
    }

    public static void gzipDecompress(File target, File path) {
        byte[] buffer = new byte[16384];
        try (GZIPInputStream is = new GZIPInputStream(new BufferedInputStream(new FileInputStream(target))); BufferedOutputStream os = new BufferedOutputStream(new FileOutputStream(path))) {
            int read;
            while ((read = is.read(buffer)) != -1) os.write(buffer, 0, read);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private static final int ZIP_MAX_ENTRIES = 1000;
    private static final long ZIP_MAX_ENTRY_BYTES = 64L * 1024 * 1024;
    private static final long ZIP_MAX_TOTAL_BYTES = 256L * 1024 * 1024;

    /** 解压到目标目录：条目必须落在目录内（防 Zip Slip），超限/越界/损坏整包失败并返回 false。 */
    public static boolean zipDecompress(File target, File path) {
        try (ZipFile zip = new ZipFile(target)) {
            String root = path.getCanonicalPath() + File.separator;
            Enumeration<?> entries = zip.entries();
            long total = 0;
            int count = 0;
            byte[] buffer = new byte[8192];
            while (entries.hasMoreElements()) {
                ZipEntry entry = (ZipEntry) entries.nextElement();
                if (++count > ZIP_MAX_ENTRIES) return false;
                File out = new File(path, entry.getName());
                if (!out.getCanonicalPath().startsWith(root)) return false;
                if (entry.isDirectory()) {
                    out.mkdirs();
                    continue;
                }
                File parent = out.getParentFile();
                if (parent != null && !parent.exists()) parent.mkdirs();
                long written = 0;
                try (InputStream in = new BufferedInputStream(zip.getInputStream(entry));
                     OutputStream os = new BufferedOutputStream(new FileOutputStream(out))) {
                    int n;
                    while ((n = in.read(buffer)) != -1) {
                        written += n;
                        total += n;
                        if (written > ZIP_MAX_ENTRY_BYTES || total > ZIP_MAX_TOTAL_BYTES) return false;
                        os.write(buffer, 0, n);
                    }
                }
            }
            return true;
        } catch (Exception e) {
            e.printStackTrace();
            return false;
        }
    }

    public static void clearCache(Callback callback) {
        Task.execute(() -> {
            Path.clear(Path.cache());
            App.post(callback::success);
        });
    }

    public static void getCacheSize(Callback callback) {
        Task.execute(() -> {
            String usage = byteCountToDisplaySize(getDirectorySize(Path.cache()));
            App.post(() -> callback.success(usage));
        });
    }

    public static long getDirectorySize(File dir) {
        long size = 0;
        if (dir == null) return 0;
        if (dir.isDirectory()) {
            for (File file : Path.list(dir)) {
                long child = getDirectorySize(file);
                if (size > Long.MAX_VALUE - child) return Long.MAX_VALUE;
                size += child;
            }
        }
        else size = dir.length();
        return size;
    }

    public static long getAvailableStorageSpace(File file) {
        return getStorageSpace(file).availableBytes();
    }

    public static StorageSpace getStorageSpace(File file) {
        try {
            File target = existingPath(file);
            if (target == null) return StorageSpace.unavailable();
            StatFs stat = new StatFs(target.getAbsolutePath());
            return StorageSpace.of(stat.getAvailableBytes(), stat.getTotalBytes());
        } catch (Exception e) {
            return StorageSpace.unavailable();
        }
    }

    private static File existingPath(File file) {
        File target = file;
        while (target != null && !target.exists()) target = target.getParentFile();
        return target;
    }

    public record StorageSpace(boolean available, long availableBytes, long totalBytes) {

        public static StorageSpace of(long availableBytes, long totalBytes) {
            boolean valid = availableBytes >= 0 && totalBytes > 0 && availableBytes <= totalBytes;
            return valid ? new StorageSpace(true, availableBytes, totalBytes) : unavailable();
        }

        public static StorageSpace unavailable() {
            return new StorageSpace(false, 0, 0);
        }
    }

    public static Uri getShareUri(String path) {
        return getShareUri(new File(path.replace("file://", "")));
    }

    public static Uri getShareUri(File file) {
        return FileProvider.getUriForFile(App.get(), App.get().getPackageName() + ".provider", file);
    }

    private static String getMimeType(String fileName) {
        String mimeType = URLConnection.guessContentTypeFromName(fileName);
        return TextUtils.isEmpty(mimeType) ? "*/*" : mimeType;
    }

    public static String byteCountToDisplaySize(long size) {
        if (size <= 0) return ResUtil.getString(R.string.none);
        String[] units = new String[]{"bytes", "KB", "MB", "GB", "TB"};
        int digitGroups = (int) (Math.log10(size) / Math.log10(1024));
        return new DecimalFormat("#,##0.#").format(size / Math.pow(1024, digitGroups)) + " " + units[digitGroups];
    }
}
