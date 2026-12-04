package com.jiehua.app;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Color;
import android.os.Build;

/** 配色：可选五套主题 / 跟随系统动态取色；开启壁纸时卡片自动半透明。 */
class P {
    int bg, textPrimary, textSecondary;
    int digitBg, digitText, funcBg, funcText, opBg, opText;
    int primary, onPrimary, ripple;
    /** 2.17 新增：描边、浅容器、第三色容器，用于卡片层次与渐变大卡片。 */
    int outline, surfaceVar, primaryContainer, onPrimaryContainer, tertiaryContainer;
    boolean night;
    int wallpaper; // 0 无 / 1 壁纸一 / 2 壁纸二

    static P obtain(Context c, Prefs prefs) {
        P p = new P();
        p.night = (c.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        p.wallpaper = prefs == null ? 0 : prefs.wallpaper;

        String key = prefs == null ? Theme.AUTO : prefs.theme;
        int[] pal = Theme.palette(key, p.night);

        if (pal != null) {
            p.bg = pal[0];
            p.digitBg = pal[1];
            p.textPrimary = pal[2];
            p.textSecondary = pal[3];
            p.primary = pal[4];
            p.onPrimary = pal[5];
            p.funcBg = pal[6];
            p.funcText = pal[7];
            p.opBg = pal[8];
            p.opText = pal[9];
            p.digitText = pal[2];
            p.ripple = p.night ? 0x33FFFFFF : 0x33000000;
        } else if (Build.VERSION.SDK_INT >= 31) {
            if (!p.night) {
                p.bg = c.getColor(android.R.color.system_neutral1_10);
                p.textPrimary = c.getColor(android.R.color.system_neutral1_900);
                p.textSecondary = c.getColor(android.R.color.system_neutral2_600);
                p.digitBg = c.getColor(android.R.color.system_neutral1_50);
                p.digitText = c.getColor(android.R.color.system_neutral1_900);
                p.funcBg = c.getColor(android.R.color.system_accent2_100);
                p.funcText = c.getColor(android.R.color.system_accent2_900);
                p.opBg = c.getColor(android.R.color.system_accent1_100);
                p.opText = c.getColor(android.R.color.system_accent1_900);
                p.primary = c.getColor(android.R.color.system_accent1_600);
                p.onPrimary = Color.WHITE;
            } else {
                p.bg = c.getColor(android.R.color.system_neutral1_900);
                p.textPrimary = c.getColor(android.R.color.system_neutral1_100);
                p.textSecondary = c.getColor(android.R.color.system_neutral2_200);
                p.digitBg = c.getColor(android.R.color.system_neutral1_800);
                p.digitText = c.getColor(android.R.color.system_neutral1_100);
                p.funcBg = c.getColor(android.R.color.system_accent2_700);
                p.funcText = c.getColor(android.R.color.system_accent2_100);
                p.opBg = c.getColor(android.R.color.system_accent1_700);
                p.opText = c.getColor(android.R.color.system_accent1_100);
                p.primary = c.getColor(android.R.color.system_accent1_200);
                p.onPrimary = c.getColor(android.R.color.system_accent1_800);
            }
            p.ripple = p.night ? 0x33FFFFFF : 0x33000000;
        } else {
            // 低版本且手动选了「跟随系统」时，回退到紫罗兰
            int[] fb = Theme.palette("violet", p.night);
            p.bg = fb[0];
            p.digitBg = fb[1];
            p.textPrimary = fb[2];
            p.textSecondary = fb[3];
            p.primary = fb[4];
            p.onPrimary = fb[5];
            p.funcBg = fb[6];
            p.funcText = fb[7];
            p.opBg = fb[8];
            p.opText = fb[9];
            p.digitText = fb[2];
            p.ripple = p.night ? 0x33FFFFFF : 0x33000000;
        }

        if (p.wallpaper > 0) {
            // 卡片几乎不透明：壁纸只当背景氛围，别把整套主题色染成一片灰紫。
            // 之前 0xE2 太透，深色壁纸上所有卡片和按钮都糊成一个色，看着像全禁用了。
            p.digitBg = Theme.withAlpha(p.digitBg, p.night ? 0xF6 : 0xF2);
            p.funcBg = Theme.withAlpha(p.funcBg, p.night ? 0xFB : 0xF8);
            p.opBg = Theme.withAlpha(p.opBg, p.night ? 0xFB : 0xF8);
        }

        // 层次色：不引入新调色板，全部从现有颜色推出来，五套主题与动态取色都成立
        // 描边比之前更实一点，卡片边界才看得出来（0.76 在深色下几乎和背景同色）
        p.outline = Theme.blend(p.textPrimary, p.bg, p.night ? 0.66f : 0.78f);
        p.surfaceVar = Theme.blend(p.textPrimary, p.bg, p.night ? 0.88f : 0.95f);
        p.primaryContainer = p.funcBg;
        p.onPrimaryContainer = p.funcText;
        // 渐变终点：深色下多掺一点主色，上传卡片才有从深到亮的层次
        p.tertiaryContainer = Theme.blend(p.primary, p.bg, p.night ? 0.42f : 0.80f);
        return p;
    }
}
