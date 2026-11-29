package com.workbuddy.chatsum;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Color;
import android.os.Build;

/** Material You 配色：Android 12+ 动态取色，低版本回退到内置基线紫。 */
class P {
    int bg, textPrimary, textSecondary;
    int digitBg, digitText, funcBg, funcText, opBg, opText;
    int primary, onPrimary, ripple;
    boolean night;

    static P obtain(Context c) {
        P p = new P();
        p.night = (c.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        p.bg = c.getColor(R.color.bg);
        p.textPrimary = c.getColor(R.color.text_primary);
        p.textSecondary = c.getColor(R.color.text_secondary);
        p.digitBg = c.getColor(R.color.digit_bg);
        p.digitText = c.getColor(R.color.digit_text);
        p.funcBg = c.getColor(R.color.func_bg);
        p.funcText = c.getColor(R.color.func_text);
        p.opBg = c.getColor(R.color.op_bg);
        p.opText = c.getColor(R.color.op_text);
        p.primary = c.getColor(R.color.primary);
        p.onPrimary = c.getColor(R.color.on_primary);
        p.ripple = c.getColor(R.color.ripple);

        if (Build.VERSION.SDK_INT >= 31) {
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
        }
        return p;
    }
}
