package com.jiehua.app;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.RandomAccessFile;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * 分段总结的磁盘缓存。
 *
 * <p>以前只在内存里存，App 被系统回收（或用户划掉）之后「已完成 N 段」就没了，
 * 但界面还承诺「网络恢复后可续跑」。这里把它落到私有目录，重启后仍能接上。
 *
 * <p>只存已经拿到手的分段文本，不存任何 API Key 与设置；键里已经带了模型与参数指纹，
 * 换了模型或改了段数就不会误用旧进度。
 */
final class SegStore {

    private static final String FILE = "segcache.json";
    /** 最多保留多少个对话的进度，超出丢最旧的，避免长期使用把缓存撑大。 */
    private static final int MAX_CONVS = 40;
    /** 一周没动过的进度就没意义了，下次启动顺手清掉。 */
    private static final long TTL_MS = 7L * 24 * 3600 * 1000;

    private SegStore() {
    }

    /** 读出所有可用进度，顺手清掉过期项。 */
    static void load(Context c, Map<String, ArrayList<String>> out) {
        load(c.getFilesDir(), out);
    }

    static void put(Context c, String key, List<String> parts) {
        put(c.getFilesDir(), key, parts);
    }

    static void remove(Context c, String key) {
        remove(c.getFilesDir(), key);
    }

    /** 用户点「停止」时连磁盘一起清掉，保证下次是全新一轮。 */
    static void clear(Context c) {
        clear(c.getFilesDir());
    }

    // ---------------- 纯文件版本：不依赖 Context，方便单独验证 ----------------

    static void load(File dir, Map<String, ArrayList<String>> out) {
        synchronized (SegStore.class) {
            JSONObject root = read(dir);
            if (root == null) return;
            long now = System.currentTimeMillis();
            ArrayList<String> dead = new ArrayList<>();
            Iterator<String> it = root.keys();
            while (it.hasNext()) {
                String key = it.next();
                JSONObject o = root.optJSONObject(key);
                if (o == null) {
                    dead.add(key);
                    continue;
                }
                if (now - o.optLong("t", 0) > TTL_MS) {
                    dead.add(key);
                    continue;
                }
                JSONArray arr = o.optJSONArray("parts");
                if (arr == null || arr.length() == 0) {
                    dead.add(key);
                    continue;
                }
                ArrayList<String> parts = new ArrayList<>();
                for (int i = 0; i < arr.length(); i++) {
                    String s = arr.optString(i, "");
                    if (s != null && !s.trim().isEmpty()) parts.add(s);
                }
                if (parts.isEmpty()) {
                    dead.add(key);
                } else {
                    out.put(key, parts);
                }
            }
            if (!dead.isEmpty()) {
                for (String k : dead) root.remove(k);
                write(dir, root);
            }
        }
    }

    static void put(File dir, String key, List<String> parts) {
        if (key == null || parts == null || parts.isEmpty()) return;
        synchronized (SegStore.class) {
            JSONObject root = read(dir);
            if (root == null) root = new JSONObject();
            try {
                JSONObject o = new JSONObject();
                o.put("t", System.currentTimeMillis());
                JSONArray arr = new JSONArray();
                for (String s : parts) arr.put(s == null ? "" : s);
                o.put("parts", arr);
                root.put(key, o);
                if (root.length() > MAX_CONVS) trim(root);
            } catch (Exception ignored) {
                return;
            }
            write(dir, root);
        }
    }

    static void remove(File dir, String key) {
        if (key == null) return;
        synchronized (SegStore.class) {
            JSONObject root = read(dir);
            if (root == null || !root.has(key)) return;
            root.remove(key);
            write(dir, root);
        }
    }

    static void clear(File dir) {
        synchronized (SegStore.class) {
            File f = new File(dir, FILE);
            if (f.exists()) f.delete();
        }
    }

    /** 只留最新写过的 MAX_CONVS 个。 */
    private static void trim(JSONObject root) {
        ArrayList<String> keys = new ArrayList<>();
        Iterator<String> it = root.keys();
        while (it.hasNext()) keys.add(it.next());
        keys.sort((a, b) -> Long.compare(
                root.optJSONObject(a) == null ? 0 : root.optJSONObject(a).optLong("t", 0),
                root.optJSONObject(b) == null ? 0 : root.optJSONObject(b).optLong("t", 0)));
        for (int i = 0; i < keys.size() - MAX_CONVS; i++) root.remove(keys.get(i));
    }

    private static JSONObject read(File dir) {
        File f = new File(dir, FILE);
        if (!f.exists() || f.length() == 0) return null;
        try (java.io.FileInputStream in = new java.io.FileInputStream(f)) {
            // 不能按固定长度截断：40 个长对话的缓存可以到几 MB，截断后解析失败会把进度全丢掉
            java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int n;
            long total = 0;
            while ((n = in.read(buf)) != -1) {
                total += n;
                if (total > 64L * 1024 * 1024) return null; // 异常大的文件直接放弃
                bos.write(buf, 0, n);
            }
            return new JSONObject(new String(bos.toByteArray(), Charset.forName("UTF-8")));
        } catch (Throwable t) {
            return null;
        }
    }

    /** 先写临时文件再改名：写一半被杀掉也不会留下半个 JSON。 */
    private static void write(File dir, JSONObject root) {
        File dst = new File(dir, FILE);
        File tmp = new File(dir, FILE + ".tmp");
        try (FileOutputStream fos = new FileOutputStream(tmp)) {
            fos.write(root.toString().getBytes(Charset.forName("UTF-8")));
            fos.flush();
        } catch (Throwable t) {
            tmp.delete();
            return;
        }
        if (!tmp.renameTo(dst)) {
            // 某些文件系统不允许覆盖式 rename
            dst.delete();
            if (!tmp.renameTo(dst)) tmp.delete();
        }
    }
}
