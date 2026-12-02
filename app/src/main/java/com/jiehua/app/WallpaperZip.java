package com.jiehua.app;

import android.content.Context;
import android.net.Uri;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * 壁纸包：应用不内置任何图片，用户自行把 ZIP 放进手机后从这里导入。
 * 解压到私有目录，再由用户在列表里挑一张应用。
 */
class WallpaperZip {

    static final int MAX_ENTRIES = 40;               // 条目数上限，防目录炸弹
    static final long MAX_ENTRY = 12L * 1024 * 1024; // 单张 12MB
    static final long MAX_TOTAL = 60L * 1024 * 1024; // 解压总量 60MB

    /** 最近一次导入被跳过的图片数（单张超大 / 写入超限）。 */
    static int lastSkipped = 0;
    /** 最近一次导入是否撞到条目数或总量上限，后面的图没能导入。 */
    static boolean lastCapped = false;

    static File dir(Context c) {
        return new File(new File(c.getFilesDir(), "wall"), "pkg");
    }

    /**
     * 解压 ZIP 中的图片，返回文件列表（可能为空）。异常交给调用方提示。
     *
     * 推荐结构（也兼容平铺的旧包）：
     * JieHua-wallpapers-xxx.zip
     *   └─ JieHua-wallpapers/wallpapers/1wallpapers.jpg, 2wallpapers.jpg …
     * 结构内的图片按文件名前的数字排序，方便一次导入多张后按预期顺序切换。
     */
    static List<File> importZip(Context c, Uri uri) throws IOException {
        File dir = dir(c);
        clearDir(dir);
        lastSkipped = 0;
        lastCapped = false;
        if (!dir.exists() && !dir.mkdirs()) throw new IOException(L.t("无法创建壁纸目录"));

        List<File> raw = new ArrayList<>();
        List<String> names = new ArrayList<>();
        InputStream in = c.getContentResolver().openInputStream(uri);
        if (in == null) throw new IOException(L.t("无法读取这个文件"));
        ZipInputStream zin = new ZipInputStream(new BufferedInputStream(in));
        long total = 0;
        int seen = 0;
        boolean full = false;
        try {
            ZipEntry e;
            while (!full && (e = zin.getNextEntry()) != null) {
                if (e.isDirectory()) continue;
                if (++seen > MAX_ENTRIES) {
                    lastCapped = true;
                    break;
                }

                String name = e.getName();
                String base = name.substring(name.lastIndexOf('/') + 1);
                if (base.startsWith(".")) continue;       // ._xxx / 隐藏文件
                if (name.startsWith("__MACOSX")) continue;
                String ext = extOf(base);
                if (ext == null) continue;                // 非图片直接跳过
                if (e.getSize() > MAX_ENTRY) {            // 已知大文件不解
                    lastSkipped++;
                    continue;
                }

                File dest = new File(dir, String.format("raw_%03d", raw.size() + 1) + ext);
                long written = 0;
                boolean ok = true;
                FileOutputStream fos = new FileOutputStream(dest);
                try {
                    byte[] buf = new byte[16384];
                    int n;
                    while ((n = zin.read(buf)) != -1) {
                        written += n;
                        total += n;
                        if (written > MAX_ENTRY || total > MAX_TOTAL) {
                            ok = false;
                            full = total > MAX_TOTAL;
                            if (full) lastCapped = true;
                            break;
                        }
                        fos.write(buf, 0, n);
                    }
                } finally {
                    fos.close();
                }
                if (!ok || written == 0) {
                    dest.delete();
                    if (!ok && !full) lastSkipped++;
                } else {
                    raw.add(dest);
                    names.add(name);
                }
            }
        } finally {
            try {
                zin.close();
            } catch (IOException ignored) {
            }
        }
        return reorder(dir, raw, names);
    }

    /** 结构化的图片（…/wallpapers/1wallpapers.jpg）优先，并按序号排列；否则按解压顺序。 */
    private static List<File> reorder(File dir, List<File> raw, List<String> names) {
        boolean structured = false;
        for (String n : names) {
            if (isStructured(n)) {
                structured = true;
                break;
            }
        }

        List<Integer> keep = new ArrayList<>();
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < raw.size(); i++) {
            if (structured && !isStructured(names.get(i))) continue;
            keep.add(i);
            order.add(i);
        }
        if (structured) {
            order.sort((a, b) -> Integer.compare(numberOf(names.get(a)), numberOf(names.get(b))));
        }

        List<File> out = new ArrayList<>();
        int seq = 1;
        for (int i : order) {
            File src = raw.get(i);
            File dest = new File(dir, String.format("w%03d", seq) + extOf(src.getName()));
            if (!src.renameTo(dest)) dest = src;
            out.add(dest);
            seq++;
        }
        // 结构化包里多余的平铺图片一并删掉，避免出现在列表里
        for (int i = 0; i < raw.size(); i++) {
            if (!keep.contains(i) || !order.contains(i)) {
                File f = raw.get(i);
                if (f.exists()) f.delete();
            }
        }
        return out;
    }

    /** 只认 …/wallpapers/1wallpapers.jpg 这种带序号的结构；包根直接放图也接受。 */
    private static boolean isStructured(String entry) {
        String lower = entry.toLowerCase(java.util.Locale.ROOT).replace('\\', '/');
        String base = lower.substring(lower.lastIndexOf('/') + 1);
        if (!base.matches("^\\d+wallpapers?\\.(jpg|jpeg|png|webp)$")) return false;
        // "wallpapers/1wallpapers.jpg" 开头没有斜杠，补一个再判断，避免漏掉包根目录
        return !lower.contains("/") || ("/" + lower).contains("/wallpapers/");
    }

    private static int numberOf(String entry) {
        String lower = entry.toLowerCase(java.util.Locale.ROOT);
        String base = lower.substring(lower.lastIndexOf('/') + 1);
        int i = 0;
        while (i < base.length() && Character.isDigit(base.charAt(i))) i++;
        if (i == 0) return 9999;
        try {
            return Integer.parseInt(base.substring(0, i));
        } catch (Exception e) {
            return 9999;
        }
    }

    /** 把选中的一张复制成当前壁纸；文件名带时间戳，换图后主界面能检测到变化。 */
    static File activate(Context c, File src) throws IOException {
        File wall = new File(c.getFilesDir(), "wall");
        if (!wall.exists() && !wall.mkdirs()) throw new IOException(L.t("无法创建壁纸目录"));
        File dest = new File(wall, "active_" + System.currentTimeMillis() + ".img");
        InputStream in = new java.io.FileInputStream(src);
        FileOutputStream out = new FileOutputStream(dest);
        try {
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
        } finally {
            in.close();
            out.close();
        }
        // 旧的当前壁纸一并回收，只留最新一张
        File[] fs = wall.listFiles();
        if (fs != null) {
            for (File f : fs) {
                if (f.isFile() && f.getName().startsWith("active_")
                        && !f.getName().equals(dest.getName())) {
                    f.delete();
                }
            }
        }
        return dest;
    }

    static void clearDir(File dir) {
        File[] fs = dir.listFiles();
        if (fs == null) return;
        for (File f : fs) {
            if (f.isDirectory()) clearDir(f);
            else f.delete();
        }
    }

    /** 解除导入：删掉壁纸包解出的所有图片，并回收当前壁纸副本。返回删掉的张数。 */
    static int clearImports(Context c) {
        File dir = dir(c);
        int n = 0;
        File[] fs = dir.listFiles();
        if (fs != null) {
            for (File f : fs) {
                if (f.isFile() && extOf(f.getName()) != null && f.delete()) n++;
            }
        }
        // 当前壁纸是从包里复制出来的副本，一并清掉，避免留下孤儿文件
        File wall = new File(c.getFilesDir(), "wall");
        File[] actives = wall.listFiles();
        if (actives != null) {
            for (File f : actives) {
                if (f.isFile() && f.getName().startsWith("active_")) f.delete();
            }
        }
        return n;
    }

    static String extOf(String name) {
        int i = name.lastIndexOf('.');
        if (i < 0) return null;
        String e = name.substring(i).toLowerCase();
        if (e.equals(".jpg") || e.equals(".jpeg")) return ".jpg";
        if (e.equals(".png")) return ".png";
        if (e.equals(".webp")) return ".webp";
        return null;
    }
}
