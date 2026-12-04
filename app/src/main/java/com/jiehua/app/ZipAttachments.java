package com.jiehua.app;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Locale;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * 从压缩包里按文件名把附件本体检出来。
 *
 * <p>单独放一个类、只依赖 java.io：解析对话时为了省内存只读 .json，附件条目是被跳过的；
 * 导出时再回来扫一遍，命中的才解，避免为了几个文件把整包摊开。
 *
 * <p>不认识 Android API，所以能在普通 JVM 里直接跑测试。
 */
class ZipAttachments {

    /** 单个附件上限，和 JSON 解析用的是同一个数量级，防解压炸弹。 */
    static final long MAX_FILE_BYTES = 64L * 1024 * 1024;
    /** 一次导出的总上限。 */
    static final long MAX_TOTAL_BYTES = 512L * 1024 * 1024;
    /** 一次导出的文件数上限，避免几万个小文件把目录刷爆。 */
    static final int MAX_FILES = 200;

    /**
     * @param in          压缩包流，方法内部会关掉
     * @param wantedLower 小写文件名集合，按 basename 比对（包内可能带任意层级目录）
     * @param dir         解到哪个目录，不存在会自动创建
     * @return 真正解出来的条目全路径；包里没有本体的不会出现在结果里
     */
    static ArrayList<String> extract(InputStream in, Set<String> wantedLower, File dir) throws Exception {
        ArrayList<String> done = new ArrayList<>();
        if (in == null || wantedLower == null || wantedLower.isEmpty() || dir == null) {
            if (in != null) in.close();
            return done;
        }
        if (!dir.exists() && !dir.mkdirs()) {
            in.close();
            return done;
        }

        ZipInputStream zis = new ZipInputStream(in);
        byte[] buf = new byte[16384];
        long budget = MAX_TOTAL_BYTES;
        try {
            ZipEntry e;
            while ((e = zis.getNextEntry()) != null) {
                if (e.isDirectory()) continue;
                String path = e.getName();
                String base = path.substring(path.lastIndexOf('/') + 1);
                if (base.isEmpty()) continue;
                if (!wantedLower.contains(base.toLowerCase(Locale.ROOT))) continue;
                if (done.size() >= MAX_FILES || budget <= 0) break;
                if (e.getSize() > MAX_FILE_BYTES) continue;

                // 同名条目直接覆盖：同一个文件被多轮引用时内容一样，没必要存两份
                File out = new File(dir, base);
                long total = 0;
                boolean tooBig = false;
                FileOutputStream fos = new FileOutputStream(out);
                try {
                    int n;
                    while ((n = zis.read(buf)) != -1) {
                        total += n;
                        if (total > MAX_FILE_BYTES) {
                            tooBig = true;
                            break;
                        }
                        fos.write(buf, 0, n);
                    }
                } finally {
                    fos.close();
                }
                if (tooBig) {
                    out.delete();
                    continue;
                }
                budget -= total;
                done.add(path);
            }
        } finally {
            zis.close();
        }
        return done;
    }
}
