package com.jiehua.app;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.InputType;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * 原生组件小工厂，Material 3 Expressive 风格。
 *
 * <p>2.17 按 Android 16 的观感重做了一遍：卡片 28dp 圆角、按钮全圆角并带按压缩放、
 * 标题用更紧的字距、输入框 16dp 圆角。因为整包没有任何第三方 UI 库，
 * 这些改动只落在这里，主界面和设置页会一起变。
 */
class Ui {

    /** M3 Expressive 的圆角标尺：extraLarge = 28dp，extraLargeIncreased = 32dp。 */
    static final int R_CARD = 28;
    static final int R_HERO = 32;
    static final int R_INPUT = 16;

    static int dp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    static TextView text(Context c, String s, float sp, int color) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setIncludeFontPadding(false);
        return t;
    }

    /** 页面主标题：34sp，字距收紧，接近 Android 16 设置的观感。 */
    static TextView display(Context c, String s, int color) {
        TextView t = text(c, s, 32, color);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        t.setLetterSpacing(-0.02f);
        return t;
    }

    /** 区块标题：22sp。 */
    static TextView headline(Context c, String s, int color) {
        TextView t = text(c, s, 21, color);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        t.setLetterSpacing(-0.01f);
        return t;
    }

    static TextView title(Context c, String s, int color) {
        TextView t = text(c, s, 17, color);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return t;
    }

    /** 大圆角卡片容器 */
    static LinearLayout card(Context c, int bgColor) {
        return card(c, bgColor, 0);
    }

    /** 带 1px 描边的卡片：浅色主题下能把卡片和背景分开，深色下也有一层层次。 */
    static LinearLayout card(Context c, int bgColor, int outlineColor) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(c, 20);
        l.setPadding(pad, pad, pad, pad);
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(bgColor);
        gd.setCornerRadius(dp(c, R_CARD));
        if (outlineColor != 0) gd.setStroke(Math.max(1, dp(c, 1)), outlineColor);
        l.setBackground(gd);
        return l;
    }

    /** 强调卡片：主色到第三色的柔和渐变，用来放「上传」这种唯一的主操作。 */
    static LinearLayout hero(Context c, int from, int to) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(c, 22);
        l.setPadding(pad, pad, pad, pad);
        GradientDrawable gd = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR, new int[]{from, to});
        gd.setCornerRadius(dp(c, R_HERO));
        l.setBackground(gd);
        l.setClickable(true);
        return l;
    }

    static LinearLayout.LayoutParams margins(int left, int top, int right, int bottom) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(left, top, right, bottom);
        return lp;
    }

    /** 所有按钮共用的字体、内边距与按压手感。 */
    private static Button base(Context c, String label, int fg) {
        Button b = new Button(c);
        b.setText(label);
        b.setTextSize(16);
        b.setTextColor(fg);
        b.setAllCaps(false);
        b.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        b.setPadding(dp(c, 20), 0, dp(c, 20), 0);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setStateListAnimator(null);
        pressSpring(b);
        return b;
    }

    /** 主按钮：实心主色，整页只留一个（「开始总结」）。 */
    static Button button(Context c, String label, int bg, int fg, int ripple) {
        Button b = base(c, label, fg);
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(bg);
        gd.setCornerRadius(dp(c, 100));
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(ripple), gd, null));
        return b;
    }

    /**
     * 描边按钮：透明底 + 1px 描边，用于「高级设置」这类次级入口。
     * 之前用的是实心容器色，深色壁纸下和背景糊在一起，看着像禁用状态。
     */
    static Button outlined(Context c, String label, int stroke, int fg, int ripple) {
        Button b = base(c, label, fg);
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(0x00000000);
        gd.setCornerRadius(dp(c, 100));
        gd.setStroke(Math.max(1, dp(c, 1)), stroke);
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(ripple), gd, null));
        return b;
    }

    /** 文字按钮：只有文字和水波纹，用在顶栏这种不该抢主操作的地方。 */
    static Button textButton(Context c, String label, int fg, int ripple) {
        Button b = base(c, label, fg);
        b.setPadding(dp(c, 14), 0, dp(c, 14), 0);
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(0x00000000);
        gd.setCornerRadius(dp(c, 100));
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(ripple), gd, null));
        return b;
    }

    /**
     * 按下缩到 96%，抬手用回弹曲线弹回 100%。
     * 只改 scale，不影响点击判定（返回 false，事件继续下发）。
     */
    static void pressSpring(View v) {
        v.setOnTouchListener((view, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    view.animate().cancel();
                    view.animate().scaleX(0.96f).scaleY(0.96f)
                            .setDuration(110).start();
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    view.animate().cancel();
                    view.animate().scaleX(1f).scaleY(1f)
                            .setDuration(320)
                            .setInterpolator(new android.view.animation.OvershootInterpolator(2.4f))
                            .start();
                    break;
                default:
                    break;
            }
            return false;
        });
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
        e.setIncludeFontPadding(false);
        int ph = dp(c, 16), pv = dp(c, 14);
        e.setPadding(ph, pv, ph, pv);
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(bg);
        gd.setCornerRadius(dp(c, R_INPUT));
        e.setBackground(gd);
        return e;
    }

    static LinearLayout row(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    /** 小圆角标签（类似 M3 的 assist chip），用来显示一行状态信息。 */
    static TextView chip(Context c, String s, int bg, int fg) {
        TextView t = text(c, s, 12, fg);
        t.setPadding(dp(c, 12), dp(c, 7), dp(c, 12), dp(c, 7));
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(bg);
        gd.setCornerRadius(dp(c, 100));
        t.setBackground(gd);
        return t;
    }

    /** 细分隔线。 */
    static View divider(Context c, int color) {
        View v = new View(c);
        v.setBackgroundColor(color);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, Math.max(1, dp(c, 1)));
        lp.topMargin = dp(c, 10);
        lp.bottomMargin = dp(c, 10);
        v.setLayoutParams(lp);
        return v;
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
        // 遮罩压深一点，壁纸退到背景，卡片上的字才有足够对比
        scrim.setBackgroundColor(Theme.withAlpha(bg, night ? 0xCC : 0xA0));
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

    /**
     * 入场动画：淡入 + 轻微上移。列表很长时只给前几屏，避免滚动时反复播放。
     * 用 OVERSHOOT 的观感太跳，这里用减速曲线即可。
     */
    static void entrance(View v, long delay) {
        v.setAlpha(0f);
        v.setTranslationY(dp(v.getContext(), 10));
        v.animate().alpha(1f).translationY(0f)
                .setStartDelay(delay)
                .setDuration(320)
                .setInterpolator(new android.view.animation.DecelerateInterpolator(1.6f))
                .start();
    }

    /**
     * Android 15 起系统强制 edge-to-edge，setStatusBarColor 变成空操作。
     * 统一在 API 30+ 走 WindowInsetsController，低版本退回旧接口。
     */
    static void systemBars(android.app.Activity a, P p) {
        try {
            systemBarsInner(a, p);
        } catch (Throwable ignored) {
            // 系统栏样式失败（个别 ROM 的 Window 实现不按常理出牌）不该让整个界面打不开
        }
    }

    private static void systemBarsInner(android.app.Activity a, P p) {
        android.view.Window w = a.getWindow();
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            w.setDecorFitsSystemWindows(false);
            w.setStatusBarColor(android.graphics.Color.TRANSPARENT);
            w.setNavigationBarColor(android.graphics.Color.TRANSPARENT);
            android.view.WindowManager.LayoutParams lp = w.getAttributes();
            lp.layoutInDisplayCutoutMode =
                    android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            w.setAttributes(lp);
            // 2.18 修复启动闪退：onCreate 里 DecorView 还没创建，Window.getInsetsController()
            // 内部直接读 mDecor 会 NPE。先拿到（并创建）decor，再从 decor 取控制器。
            android.view.View decor = w.getDecorView();
            android.view.WindowInsetsController c =
                    decor == null ? null : decor.getWindowInsetsController();
            if (c != null) {
                int mask = android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                        | android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                c.setSystemBarsAppearance(p.night ? 0 : mask, mask);
            }
        } else {
            w.setStatusBarColor(p.bg);
            w.setNavigationBarColor(p.bg);
            if (!p.night) {
                int flags = 0;
                if (android.os.Build.VERSION.SDK_INT >= 23) flags |= 0x00002000;
                if (android.os.Build.VERSION.SDK_INT >= 26) flags |= 0x00000010;
                w.getDecorView().setSystemUiVisibility(flags);
            }
        }
    }

    /** 取系统栏 + 刘海的安全区高度：{top, bottom}。 */
    static int[] systemInsets(android.view.WindowInsets insets) {
        if (insets == null) return new int[]{0, 0};
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            android.graphics.Insets bars = insets.getInsets(
                    android.view.WindowInsets.Type.systemBars()
                            | android.view.WindowInsets.Type.displayCutout());
            return new int[]{bars.top, bars.bottom};
        }
        return new int[]{insets.getSystemWindowInsetTop(), insets.getSystemWindowInsetBottom()};
    }
}
