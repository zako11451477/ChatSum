package com.workbuddy.chatsum;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** 原生组件小工厂，统一 Material You 风格。 */
class Ui {

    static int dp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    static TextView text(Context c, String s, float sp, int color) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        return t;
    }

    static TextView title(Context c, String s, int color) {
        TextView t = text(c, s, 17, color);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return t;
    }

    /** 大圆角卡片容器 */
    static LinearLayout card(Context c, int bgColor) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(c, 20);
        l.setPadding(pad, pad, pad, pad);
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(bgColor);
        gd.setCornerRadius(dp(c, 24));
        l.setBackground(gd);
        return l;
    }

    static LinearLayout.LayoutParams margins(int left, int top, int right, int bottom) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(left, top, right, bottom);
        return lp;
    }

    /** 全圆角按钮，带原生水波纹 */
    static Button button(Context c, String label, int bg, int fg, int ripple) {
        Button b = new Button(c);
        b.setText(label);
        b.setTextSize(16);
        b.setTextColor(fg);
        b.setAllCaps(false);
        b.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        b.setPadding(dp(c, 16), 0, dp(c, 16), 0);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setStateListAnimator(null);
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(bg);
        gd.setCornerRadius(dp(c, 100));
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(ripple), gd, null));
        return b;
    }

    /** 圆角输入框 */
    static EditText input(Context c, String hint, int bg, int fg, int hintColor) {
        EditText e = new EditText(c);
        e.setHint(hint);
        e.setTextSize(15);
        e.setTextColor(fg);
        e.setHintTextColor(hintColor);
        e.setSingleLine(true);
        e.setInputType(InputType.TYPE_CLASS_TEXT);
        int ph = dp(c, 14), pv = dp(c, 12);
        e.setPadding(ph, pv, ph, pv);
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(bg);
        gd.setCornerRadius(dp(c, 14));
        e.setBackground(gd);
        return e;
    }

    static LinearLayout row(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    /** 有壁纸时把内容叠在图片上，并加一层遮罩保证文字可读。 */
    static View withWallpaper(Context c, View content, int resId, int bg, boolean night) {
        return withWallpaper(c, content, resId == 0 ? null : c.getResources().getDrawable(resId),
                bg, night);
    }

    static View withWallpaper(Context c, View content, Drawable image, int bg, boolean night) {
        if (image == null) return content;
        FrameLayout frame = new FrameLayout(c);
        ImageView iv = new ImageView(c);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        iv.setImageDrawable(image);
        frame.addView(iv, new FrameLayout.LayoutParams(-1, -1));
        View scrim = new View(c);
        scrim.setBackgroundColor(Theme.withAlpha(bg, night ? 0xB8 : 0x86));
        frame.addView(scrim, new FrameLayout.LayoutParams(-1, -1));
        frame.addView(content, new FrameLayout.LayoutParams(-1, -1));
        return frame;
    }

    static TextView label(Context c, String s, int color) {
        TextView t = text(c, s, 13, color);
        t.setPadding(0, dp(c, 14), 0, dp(c, 6));
        return t;
    }

    /**
     * 横屏或平板上的内容宽度：限到 760dp 并居中，避免一行拉得太长；
     * 手机竖屏保持满宽，不做任何改变。
     */
    static int contentWidth(Context c) {
        android.util.DisplayMetrics dm = c.getResources().getDisplayMetrics();
        int sw = dm.widthPixels;
        boolean wide = c.getResources().getConfiguration().orientation
                == android.content.res.Configuration.ORIENTATION_LANDSCAPE
                || (dm.density > 0 && dm.widthPixels / dm.density >= 600);
        return wide ? Math.min(sw, dp(c, 760)) : sw;
    }

    /** 横屏/平板把内容居中限宽；竖屏手机等于原样返回。 */
    static View shell(Context c, View content, int bg, boolean hasWallpaper) {
        if (contentWidth(c) >= c.getResources().getDisplayMetrics().widthPixels) return content;
        FrameLayout frame = new FrameLayout(c);
        frame.setBackgroundColor(hasWallpaper ? 0x00000000 : bg);
        frame.addView(content, new FrameLayout.LayoutParams(
                contentWidth(c), -1, Gravity.TOP | Gravity.CENTER_HORIZONTAL));
        return frame;
    }
}
