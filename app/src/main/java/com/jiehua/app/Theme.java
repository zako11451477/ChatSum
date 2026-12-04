package com.jiehua.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.util.DisplayMetrics;

import java.io.File;

/** 五套手调主题色 + 跟随系统动态取色 + 壁纸资源。 */
class Theme {

    static final String AUTO = "auto";

    /** 与设置页色块顺序一致。 */
    static final String[] KEYS = {AUTO, "violet", "ocean", "forest", "sunset", "sakura"};
    static final String[] NAMES = {"跟随系统", "紫罗兰", "深海", "森绿", "落日", "樱粉"};

    /** 色块预览用的代表色（浅色主题的主色）。 */
    static int swatch(String key, boolean night) {
        int[] p = palette(key, night);
        return p == null ? 0xFF6C4EB8 : p[4];
    }

    /** 当前壁纸：来自应用私有目录的图片文件；无壁纸返回 null。 */
    static Drawable wallpaperDrawable(Context c, Prefs p) {
        if (p.wallpaper == 0) return null;
        Bitmap bmp = decodeWallpaper(c, p.wallPath);
        return bmp == null ? null : new BitmapDrawable(c.getResources(), bmp);
    }

    /** 取一张小缩略图（列表用），避免整张大图进内存。 */
    static Bitmap thumb(String path, int sizePx) {
        if (path == null || path.trim().isEmpty()) return null;
        BitmapFactory.Options probe = new BitmapFactory.Options();
        probe.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(path, probe);
        if (probe.outWidth <= 0 || probe.outHeight <= 0) return null;
        int sample = 1;
        while (probe.outWidth / (sample * 2) >= sizePx
                && probe.outHeight / (sample * 2) >= sizePx) {
            sample *= 2;
        }
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = sample;
        try {
            return BitmapFactory.decodeFile(path, opts);
        } catch (Throwable t) {
            return null;
        }
    }

    /** 按屏幕尺寸采样解码，避免大图直接进内存导致 OOM。 */
    private static Bitmap decodeWallpaper(Context c, String path) {
        if (path == null || path.trim().isEmpty()) return null;
        File f = new File(path);
        if (!f.exists() || f.length() == 0) return null;

        BitmapFactory.Options probe = new BitmapFactory.Options();
        probe.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(path, probe);
        if (probe.outWidth <= 0 || probe.outHeight <= 0) return null;

        DisplayMetrics dm = c.getResources().getDisplayMetrics();
        int sample = 1;
        while (probe.outWidth / (sample * 2) >= dm.widthPixels
                && probe.outHeight / (sample * 2) >= dm.heightPixels) {
            sample *= 2;
        }
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = sample;
        try {
            return BitmapFactory.decodeFile(path, opts);
        } catch (Throwable t) {
            return null;
        }
    }

    /**
     * 返回 [bg, card, textPrimary, textSecondary, primary, onPrimary, funcBg, funcText, opBg, opText]。
     * auto 返回 null，由 P 走系统动态取色。
     */
    static int[] palette(String key, boolean night) {
        if (key == null || AUTO.equals(key)) return null;
        switch (key) {
            case "violet":
                return night
                        ? new int[]{0xFF141218, 0xFF201C26, 0xFFE8E3F0, 0xFFA9A2B8,
                        0xFFC6B0FF, 0xFF2A1B4D, 0xFF3A3054, 0xFFDDD2F7, 0xFF4C3E70, 0xFFE9E2FB}
                        : new int[]{0xFFF7F5FB, 0xFFFFFFFF, 0xFF1B1B1F, 0xFF5D5B66,
                        0xFF6C4EB8, 0xFFFFFFFF, 0xFFE7DEFB, 0xFF3B2A66, 0xFFD9CDF9, 0xFF2E1F52};
            case "ocean":
                return night
                        ? new int[]{0xFF0F1417, 0xFF182226, 0xFFE3EDF2, 0xFFA0B2BA,
                        0xFF7FD0EC, 0xFF00323F, 0xFF1E3A45, 0xFFC6E9F5, 0xFF26505F, 0xFFD6F0F8}
                        : new int[]{0xFFF4F8FA, 0xFFFFFFFF, 0xFF10181C, 0xFF4C5B62,
                        0xFF12708C, 0xFFFFFFFF, 0xFFD5EBF4, 0xFF0B4557, 0xFFBFE0EE, 0xFF07323F};
            case "forest":
                return night
                        ? new int[]{0xFF10150F, 0xFF18211A, 0xFFE4EDE2, 0xFFA2B2A4,
                        0xFF8FD9A4, 0xFF00391A, 0xFF22402C, 0xFFCDEBD6, 0xFF2C5438, 0xFFDBF2E1}
                        : new int[]{0xFFF4F9F4, 0xFFFFFFFF, 0xFF131A14, 0xFF4E5B50,
                        0xFF2E6B45, 0xFFFFFFFF, 0xFFD8EDDC, 0xFF1B4529, 0xFFC3E2CA, 0xFF12331D};
            case "sunset":
                return night
                        ? new int[]{0xFF171210, 0xFF221A15, 0xFFF2E6DF, 0xFFBBA79B,
                        0xFFFFB086, 0xFF4F1E05, 0xFF3D2A1E, 0xFFF7DCC9, 0xFF553927, 0xFFFBE7DA}
                        : new int[]{0xFFFDF6F2, 0xFFFFFFFF, 0xFF20140E, 0xFF6B5449,
                        0xFFA94E22, 0xFFFFFFFF, 0xFFFBE3D4, 0xFF6B3014, 0xFFF8D1B7, 0xFF4F2009};
            case "sakura":
                return night
                        ? new int[]{0xFF171114, 0xFF221A1E, 0xFFF2E4E9, 0xFFBBA3AC,
                        0xFFFFA8C4, 0xFF4D0F24, 0xFF3D222C, 0xFFF7D2DF, 0xFF55303C, 0xFFFBE0E8}
                        : new int[]{0xFFFDF5F7, 0xFFFFFFFF, 0xFF1F1418, 0xFF6B5258,
                        0xFFA83E62, 0xFFFFFFFF, 0xFFFADCE6, 0xFF6B2038, 0xFFF7C6D7, 0xFF4E1626};
            default:
                return null;
        }
    }

    /** 设置页显示的主题名，用于当前状态文案。 */
    static String name(String key) {
        for (int i = 0; i < KEYS.length; i++) {
            if (KEYS[i].equals(key)) return L.t(NAMES[i]);
        }
        return L.t(NAMES[0]);
    }

    static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | (alpha << 24);
    }

    /** 线性混色：f=0 取 a，f=1 取 b。用来从主色/文字色推出描边与容器色。 */
    static int blend(int a, int b, float f) {
        float t = Math.max(0f, Math.min(1f, f));
        int ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF;
        int br = (b >> 16) & 0xFF, bgc = (b >> 8) & 0xFF, bb = b & 0xFF;
        int r = Math.round(ar + (br - ar) * t);
        int g = Math.round(ag + (bgc - ag) * t);
        int bl = Math.round(ab + (bb - ab) * t);
        return 0xFF000000 | (r << 16) | (g << 8) | bl;
    }
}
