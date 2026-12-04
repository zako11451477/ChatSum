package com.jiehua.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.view.View;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.FileOutputStream;

@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34)
public class DotRenderTest {

    private Bitmap draw(Context ctx, boolean checked) {
        int px = 26 * 3; // 26dp @ xxhdpi
        CheckDot d = new CheckDot(ctx);
        d.setColors(0xFFC6B0FF, 0xFF6A6275, 0xFF2A1B4D);
        d.setChecked(checked, false);
        d.measure(View.MeasureSpec.makeMeasureSpec(px, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(px, View.MeasureSpec.EXACTLY));
        d.layout(0, 0, px, px);
        Bitmap b = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        c.drawColor(Color.rgb(32, 28, 38));
        d.draw(c);
        return b;
    }

    @Test
    public void shot() throws Exception {
        Context ctx = RuntimeEnvironment.getApplication();
        Bitmap on = draw(ctx, true);
        Bitmap off = draw(ctx, false);
        int px = on.getWidth();
        Bitmap out = Bitmap.createBitmap(px * 2 + 30, px + 20, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        c.drawColor(Color.rgb(32, 28, 38));
        c.drawBitmap(off, 10, 10, null);
        c.drawBitmap(on, px + 20, 10, null);
        Bitmap big = Bitmap.createScaledBitmap(out, out.getWidth() * 3, out.getHeight() * 3, true);
        try (FileOutputStream fos = new FileOutputStream("/tmp/dots.png")) {
            big.compress(Bitmap.CompressFormat.PNG, 100, fos);
        }
    }
}
