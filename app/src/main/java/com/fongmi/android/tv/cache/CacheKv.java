package com.fongmi.android.tv.cache;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.LinkedHashMap;
import java.util.Map;

/** .meta 技术文件的 key=value 读写（纯逻辑，人可读、带转义）。 */
public final class CacheKv {

    private CacheKv() {
    }

    public static void write(File file, Map<String, String> map) throws IOException {
        if (file.getParentFile() != null) file.getParentFile().mkdirs();
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> e : map.entrySet()) {
            sb.append(escape(e.getKey())).append('=').append(escape(e.getValue() == null ? "" : e.getValue())).append('\n');
        }
        File tmp = new File(file.getParentFile(), file.getName() + ".tmp");
        Files.write(tmp.toPath(), sb.toString().getBytes(StandardCharsets.UTF_8));
        if (file.exists() && !file.delete()) throw new IOException("cannot replace " + file);
        if (!tmp.renameTo(file)) throw new IOException("cannot write " + file);
    }

    public static Map<String, String> read(File file) {
        Map<String, String> map = new LinkedHashMap<>();
        try {
            if (!file.exists()) return map;
            for (String line : Files.readAllLines(file.toPath(), StandardCharsets.UTF_8)) {
                int i = line.indexOf('=');
                if (i <= 0) continue;
                map.put(unescape(line.substring(0, i)), unescape(line.substring(i + 1)));
            }
        } catch (Exception ignored) {
        }
        return map;
    }

    private static String escape(String s) {
        return s.replace("\\", "\\\\").replace("\n", "\\n").replace("\r", "\\r").replace("=", "\\=");
    }

    private static String unescape(String s) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) {
                char n = s.charAt(++i);
                sb.append(n == 'n' ? '\n' : n == 'r' ? '\r' : n);
            } else sb.append(c);
        }
        return sb.toString();
    }
}
