package com.jiehua.app;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.Interpolator;
import android.view.animation.LinearInterpolator;
import android.view.animation.PathInterpolator;

/**
 * Material 3 Expressive 的波浪线性进度条。
 *
 * <p>系统自带的 horizontal ProgressBar 是 Android 4 的观感：直角、细、无动效。
 * 这里自己画一条粗圆头的波浪进度，进度推进时用弹簧曲线过渡，静止时也有缓慢流动，
 * 用来表达「还在干活」。高度固定，宽度吃满父容器。
 *
 * <p>对外暴露 setMax / setProgress，和 ProgressBar 的用法保持一致，替换成本为零。
 */
class WaveProgress extends View {

    private int max = 100;
    private float shown = 0f;
    private int color = 0xFF6C4EB8;
    private int trackColor = 0x336C4EB8;

    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint wavePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path wave = new Path();
    private final Path clip = new Path();
    private final RectF rect = new RectF();

    private ValueAnimator valueAnim;
    private ValueAnimator phaseAnim;
    private float phase = 0f;

    private static final Interpolator EASE =
            new PathInterpolator(0.2f, 0f, 0f, 1f);

    WaveProgress(Context c) {
        this(c, null);
    }

    WaveProgress(Context c, AttributeSet attrs) {
        super(c, attrs);
        float d = c.getResources().getDisplayMetrics().density;
        wavePaint.setStyle(Paint.Style.STROKE);
        wavePaint.setStrokeWidth(7f * d);
        wavePaint.setStrokeCap(Paint.Cap.ROUND);
        wavePaint.setStrokeJoin(Paint.Join.ROUND);
        trackPaint.setStyle(Paint.Style.FILL);
        dotPaint.setStyle(Paint.Style.FILL);
        setMinimumHeight(Math.round(16 * d));
    }

    void setColors(int fg, int bgTrack) {
        color = fg;
        trackColor = bgTrack;
        wavePaint.setColor(color);
        trackPaint.setColor(trackColor);
        dotPaint.setColor(color);
        invalidate();
    }

    void setMax(int m) {
        max = Math.max(1, m);
        if (shown > max) shown = max;
        invalidate();
    }

    void setProgress(int p) {
        setProgress(p, true);
    }

    void setProgress(int p, boolean animate) {
        final float target = Math.max(0, Math.min(max, p));
        if (valueAnim != null) valueAnim.cancel();
        if (!animate) {
            shown = target;
            invalidate();
            return;
        }
        valueAnim = ValueAnimator.ofFloat(shown, target);
        valueAnim.setDuration(460);
        valueAnim.setInterpolator(EASE);
        valueAnim.addUpdateListener(a -> {
            shown = (float) a.getAnimatedValue();
            invalidate();
        });
        valueAnim.start();
        ensurePhase();
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int w = MeasureSpec.getSize(widthSpec);
        if (MeasureSpec.getMode(widthSpec) == MeasureSpec.UNSPECIFIED) {
            w = Math.round(200 * getResources().getDisplayMetrics().density);
        }
        int h = Math.round(16 * getResources().getDisplayMetrics().density);
        setMeasuredDimension(w, resolveSize(h, heightSpec));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float d = getResources().getDisplayMetrics().density;
        float w = getWidth();
        float h = getHeight();
        float cy = h / 2f;
        float trackH = 9f * d;
        float radius = trackH / 2f;

        // 轨道
        rect.set(0, cy - radius, w, cy + radius);
        canvas.drawRoundRect(rect, radius, radius, trackPaint);

        if (shown <= 0f) {
            // 空了也要有个起点，否则整条看起来像禁用
            canvas.drawCircle(radius + 1f, cy, 2.5f * d, dotPaint);
            ensurePhase();
            return;
        }

        float pw = Math.max(trackH, w * (shown / max));
        float amp = 1.8f * d;
        float waveLen = 22f * d;

        wave.reset();
        boolean first = true;
        for (float x = -waveLen; x <= pw + waveLen; x += 2f) {
            float y = cy + (float) Math.sin((x / waveLen) * Math.PI * 2 + phase) * amp;
            if (first) {
                wave.moveTo(x, y);
                first = false;
            } else {
                wave.lineTo(x, y);
            }
        }
        clip.reset();
        rect.set(0, 0, pw, h);
        clip.addRoundRect(rect, h / 2f, h / 2f, Path.Direction.CW);
        canvas.save();
        canvas.clipPath(clip);
        canvas.drawPath(wave, wavePaint);
        canvas.restore();

        // 末端停止点（M3 的 stop indicator）
        canvas.drawCircle(pw, cy, 3.2f * d, dotPaint);
        ensurePhase();
    }

    /** 只在真的显示出来的时候流动，不可见就停掉，别白烧电。 */
    private void ensurePhase() {
        if (!isShown()) {
            stopPhase();
            return;
        }
        if (phaseAnim != null && phaseAnim.isRunning()) return;
        phaseAnim = ValueAnimator.ofFloat(0f, (float) (Math.PI * 2));
        phaseAnim.setDuration(1600);
        phaseAnim.setRepeatCount(ValueAnimator.INFINITE);
        phaseAnim.setInterpolator(new LinearInterpolator());
        phaseAnim.addUpdateListener(a -> {
            phase = (float) a.getAnimatedValue();
            invalidate();
        });
        phaseAnim.start();
    }

    private void stopPhase() {
        if (phaseAnim != null) {
            phaseAnim.cancel();
            phaseAnim = null;
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (shown > 0) ensurePhase();
    }

    @Override
    protected void onDetachedFromWindow() {
        stopPhase();
        if (valueAnim != null) valueAnim.cancel();
        super.onDetachedFromWindow();
    }
}
