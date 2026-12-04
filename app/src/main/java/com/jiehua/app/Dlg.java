package com.jiehua.app;

import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * 全应用统一的对话框。
 * 原生 AlertDialog 在不同系统版本上按钮顺序、圆角、间距都不一样，
 * 这里用自建布局固定一套：圆角 26dp、标题 17sp、正文 14sp、按钮右对齐文字按钮、
 * 危险操作用红色文字。所有弹窗都从这里出，观感才一致。
 */
final class Dlg {

    interface OnPick {
        void onPick(int index);
    }

    private Dlg() {
    }

    /** 只有「知道了」。 */
    static void alert(Context c, String title, String body) {
        show(c, title, body, null, L.t("知道了"), null, null, false);
    }

    /** 只有「知道了」，点完再做一件事（例如重建界面）。 */
    static void alert(Context c, String title, String body, Runnable onClose) {
        show(c, title, body, null, L.t("知道了"), onClose, null, false);
    }

    /** 取消 / 确认。 */
    static void confirm(Context c, String title, String body, String okText, Runnable onOk) {
        show(c, title, body, L.t("取消"), okText, onOk, null, false);
    }

    /**
     * 取消 / 确认，且取消时要做事。
     * 用于「开关先变成开、再问一句」的场景：点取消、点外部或按返回键都要把开关拨回去。
     */
    static void confirm(Context c, String title, String body, String okText,
                        Runnable onOk, Runnable onCancel) {
        show(c, title, body, L.t("取消"), okText, onOk, onCancel, false);
    }

    /** 会删数据、不可撤销的操作：确认按钮用红色。 */
    static void danger(Context c, String title, String body, String okText, Runnable onOk) {
        show(c, title, body, L.t("取消"), okText, onOk, null, true);
    }

    /** 单选列表。checked 传 -1 表示没有选中项。 */
    static void pick(Context c, String title, String sub, String[] items, int checked, OnPick cb) {
        P p = P.obtain(c, Prefs.load(c));
        Dialog d = new Dialog(c);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = shell(c, p);

        box.addView(heading(c, p, title, sub));

        ScrollView sv = new ScrollView(c);
        LinearLayout list = new LinearLayout(c);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, Ui.dp(c, 4), 0, 0);
        for (int i = 0; i < items.length; i++) {
            final int idx = i;
            LinearLayout row = new LinearLayout(c);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(Ui.dp(c, 12), Ui.dp(c, 13), Ui.dp(c, 12), Ui.dp(c, 13));
            row.setBackground(ripple(c, 0x00000000, p.ripple, 14));

            TextView t = Ui.text(c, items[i], 15, p.textPrimary);
            t.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1f));
            t.setLineSpacing(0, 1.2f);
            row.addView(t);

            if (i == checked) {
                TextView ok = Ui.text(c, "✓", 15, p.primary);
                ok.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
                row.addView(ok);
            }
            row.setOnClickListener(v -> {
                d.dismiss();
                cb.onPick(idx);
            });
            list.addView(row);
        }
        sv.addView(list);
        sv.setVerticalScrollBarEnabled(false);
        int maxList = Math.round(c.getResources().getDisplayMetrics().heightPixels * 0.52f);
        box.addView(sv, new LinearLayout.LayoutParams(-1, Math.min(maxList, Ui.dp(c, 360))));

        LinearLayout bar = buttonBar(c, p);
        bar.addView(flatButton(c, p, L.t("取消"), p.textSecondary, false, d::dismiss));
        box.addView(bar);

        d.setContentView(box, new ViewGroup.LayoutParams(-1, -2));
        showSized(c, d);
    }

    /** 自定义内容的对话框骨架，调用方自己往里塞控件后调用 {@link #showSized}。 */
    static LinearLayout shell(Context c, P p) {
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(c, 22);
        box.setPadding(pad, Ui.dp(c, 20), pad, Ui.dp(c, 12));
        GradientDrawable gd = new GradientDrawable();
        // 卡片必须不透明：启用壁纸后 digitBg 带 alpha，弹窗后面透出桌面会看不清字
        gd.setColor(0xFF000000 | (p.digitBg & 0x00FFFFFF));
        gd.setCornerRadius(Ui.dp(c, 28));
        box.setBackground(gd);
        return box;
    }

    /** 标题 + 可选副标题。 */
    static View heading(Context c, P p, String title, String sub) {
        LinearLayout head = new LinearLayout(c);
        head.setOrientation(LinearLayout.VERTICAL);
        if (title != null && !title.trim().isEmpty()) {
            TextView t = Ui.text(c, title, 19, p.textPrimary);
            t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            t.setLetterSpacing(-0.01f);
            t.setLineSpacing(0, 1.25f);
            head.addView(t);
        }
        if (sub != null && !sub.trim().isEmpty()) {
            TextView b = Ui.text(c, sub, 14, p.textSecondary);
            b.setLineSpacing(Ui.dp(c, 3), 1.35f);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = Ui.dp(c, title == null || title.trim().isEmpty() ? 0 : 10);
            head.addView(b, lp);
        }
        return head;
    }

    /** 底部按钮行（右对齐）。 */
    static LinearLayout buttonBar(Context c, P p) {
        LinearLayout bar = new LinearLayout(c);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = Ui.dp(c, 14);
        bar.setLayoutParams(lp);
        return bar;
    }

    /** 文字按钮：无底色，点击有水波纹。 */
    static TextView flatButton(Context c, P p, String label, int color, boolean bold, Runnable onClick) {
        TextView b = Ui.text(c, label, 15, color);
        if (bold) b.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        b.setPadding(Ui.dp(c, 14), Ui.dp(c, 10), Ui.dp(c, 14), Ui.dp(c, 10));
        b.setBackground(ripple(c, 0x00000000, p.ripple, 100));
        b.setClickable(true);
        Ui.pressSpring(b);
        b.setOnClickListener(v -> {
            if (onClick != null) onClick.run();
        });
        return b;
    }

    /** 危险色：深色模式用浅一点的粉红，保证对比度。 */
    static int dangerColor(boolean night) {
        return night ? 0xFFF2B8B5 : 0xFFB3261E;
    }

    /** 按屏幕宽度定宽，避免小屏铺满、大屏过窄。 */
    static void showSized(Context c, Dialog d) {
        d.show();
        Window w = d.getWindow();
        if (w == null) return;
        w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        int sw = c.getResources().getDisplayMetrics().widthPixels;
        int width = Math.min(sw - Ui.dp(c, 48), Ui.dp(c, 400));
        w.setLayout(width, WindowManager.LayoutParams.WRAP_CONTENT);
    }

    private static void show(Context c, String title, String body, String cancelText,
                             String okText, Runnable onOk, Runnable onCancel, boolean danger) {
        P p = P.obtain(c, Prefs.load(c));
        final Dialog d = new Dialog(c);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = shell(c, p);

        // 标题固定，正文单独滚动：声明类长文本在小屏 + 大字号下会把按钮顶出屏幕
        if (title != null && !title.trim().isEmpty()) {
            box.addView(heading(c, p, title, null));
        }
        if (body != null && !body.trim().isEmpty()) {
            TextView b = Ui.text(c, body, 14, p.textSecondary);
            b.setLineSpacing(Ui.dp(c, 3), 1.35f);
            MaxScrollView sv = new MaxScrollView(c);
            sv.setVerticalScrollBarEnabled(false);
            sv.addView(b);
            sv.setMaxHeight(Math.round(c.getResources().getDisplayMetrics().heightPixels * 0.56f));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = Ui.dp(c, title == null || title.trim().isEmpty() ? 0 : 10);
            box.addView(sv, lp);
        }

        // 点确认之后 cancel 就不该再跑一遍
        final boolean[] confirmed = {false};

        LinearLayout bar = buttonBar(c, p);
        if (cancelText != null) {
            bar.addView(flatButton(c, p, cancelText, p.textSecondary, false, () -> {
                d.dismiss();
                if (onCancel != null) onCancel.run();
            }));
        }
        bar.addView(flatButton(c, p, okText,
                danger ? dangerColor(p.night) : p.primary, true, () -> {
                    confirmed[0] = true;
                    d.dismiss();
                    if (onOk != null) onOk.run();
                }));
        box.addView(bar);

        // 返回键 / 点外面关掉弹窗，等同于点了取消，否则调用方的状态会停在「已确认」
        d.setCanceledOnTouchOutside(false);
        d.setOnCancelListener(x -> {
            if (!confirmed[0] && onCancel != null) onCancel.run();
        });

        // 正文很长时包一层滚动，按钮始终可见
        d.setContentView(box, new ViewGroup.LayoutParams(-1, -2));
        showSized(c, d);
    }

    private static RippleDrawable ripple(Context c, int bg, int rippleColor, int radiusDp) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(bg);
        gd.setCornerRadius(Ui.dp(c, radiusDp));
        return new RippleDrawable(ColorStateList.valueOf(rippleColor), gd, null);
    }

    /** 限制最大高度的滚动容器：内容短时按内容高度，超出才滚动。 */
    private static class MaxScrollView extends ScrollView {
        private int maxHeight;

        MaxScrollView(Context c) {
            super(c);
        }

        void setMaxHeight(int h) {
            maxHeight = h;
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec);
            if (maxHeight > 0 && getMeasuredHeight() > maxHeight) {
                setMeasuredDimension(getMeasuredWidth(), maxHeight);
            }
        }
    }
}
