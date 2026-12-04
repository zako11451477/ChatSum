package com.jiehua.app;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;
import android.view.animation.OvershootInterpolator;

/**
 * Material 3 的圆形勾选标记。
 *
 * <p>系统 CheckBox 在深色主题下会自己变灰、勾选状态是一块方形色块，
 * 和这套配色放在一起很突兀。这里画标准 M3 样式：未选是细圆环，
 * 选中是实心圆 + 白色对勾，切换时带一点回弹。
 */
class CheckDot extends View {

    private boolean checked;
    private float anim;
    private int color = 0xFF6C4EB8;
    private int ring = 0x66000000;
    private int checkColor = 0xFFFFFFFF;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mark = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();

    CheckDot(Context c) {
        super(c);
        float d = c.getResources().getDisplayMetrics().density;
        fill.setStyle(Paint.Style.FILL);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(1.8f * d);
        mark.setStyle(Paint.Style.STROKE);
        mark.setStrokeWidth(2.2f * d);
        mark.setStrokeCap(Paint.Cap.ROUND);
        mark.setStrokeJoin(Paint.Join.ROUND);
        setClickable(false);
    }

    void setColors(int checkedColor, int ringColor, int onChecked) {
        color = checkedColor;
        ring = ringColor;
        checkColor = onChecked;
        invalidate();
    }

    void setChecked(boolean v) {
        setChecked(v, true);
    }

    void setChecked(boolean v, boolean animate) {
        if (v == checked) return;
        checked = v;
        if (!animate || !isShown()) {
            anim = v ? 1f : 0f;
            invalidate();
            return;
        }
        ValueAnimator a = ValueAnimator.ofFloat(anim, v ? 1f : 0f);
        a.setDuration(v ? 260 : 160);
        a.setInterpolator(v ? new OvershootInterpolator(1.6f) : null);
        a.addUpdateListener(x -> {
            anim = (float) x.getAnimatedValue();
            invalidate();
        });
        a.start();
    }

    boolean isChecked() {
        return checked;
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int d = Math.round(26 * getResources().getDisplayMetrics().density);
        setMeasuredDimension(resolveSize(d, widthSpec), resolveSize(d, heightSpec));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float d = getResources().getDisplayMetrics().density;
        float cx = getWidth() / 2f;
        float cy = getHeight() / 2f;
        float r = 10.5f * d;
        float a = Math.max(0f, Math.min(1f, anim));

        if (a <= 0.01f) {
            stroke.setColor(ring);
            canvas.drawCircle(cx, cy, r - stroke.getStrokeWidth() / 2f, stroke);
            return;
        }

        fill.setColor(color);
        fill.setAlpha((int) (255 * Math.min(1f, a)));
        canvas.drawCircle(cx, cy, r * Math.min(1f, a), fill);

        if (a > 0.35f) {
            // 对勾随进度描出来，避免「一坨白点突然出现」
            float t = (a - 0.35f) / 0.65f;
            mark.setColor(checkColor);
            mark.setAlpha((int) (255 * Math.min(1f, t * 1.4f)));
            path.reset();
            // 三个点在圆内：(cx-4.4, cy+0.4) → (cx-1.4, cy+3.2) → (cx+4.6, cy-3.0)
            float sx = cx - 4.4f * d, sy = cy + 0.4f * d;
            float midX = cx - 1.4f * d, midY = cy + 3.2f * d;
            float endX = cx + 4.6f * d, endY = cy - 3.0f * d;
            path.moveTo(sx, sy);
            // 2.18.1 修复：原来写成 sx + (midX + 4.6d) * t，midX 本身已含 cx，
            // 等于把圆心又加了一遍，t=1 时勾尖跑到圆外，看起来像一根斜刺。
            path.lineTo(sx + (midX - sx) * t, sy + (midY - sy) * t);
            if (t > 0.5f) {
                float t2 = (t - 0.5f) * 2f;
                path.lineTo(midX + (endX - midX) * t2, midY + (endY - midY) * t2);
            }
            canvas.drawPath(path, mark);
        }
    }
}
