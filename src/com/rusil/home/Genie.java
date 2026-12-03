package com.rusil.home;

import android.content.Context;
import android.graphics.*;
import android.view.View;

// "Reverse genie": the tile's picture stretches out of the dock into a full-screen window.
// Rows far from the tile lead, rows near it lag, so the sides bend like a genie curve.
class Genie extends View {
    private static final int MW = 12, MH = 20;
    private final float[] mesh = new float[(MW + 1) * (MH + 1) * 2];
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private Bitmap bmp; private RectF from, to; private float t;

    Genie(Context c) { super(c); }

    void start(Bitmap b, RectF f, RectF dst) { bmp = b; from = f; to = dst; t = 0; invalidate(); }
    void setProgress(float p) { t = p; invalidate(); }

    private static float ease(float x) { x = Math.max(0, Math.min(1, x)); return x * x * x * (x * (x * 6 - 15) + 10); }

    @Override protected void onDraw(Canvas c) {
        if (bmp == null) return;
        final float lag = 0.45f;
        int k = 0;
        for (int j = 0; j <= MH; j++) {
            float v = j / (float) MH;
            // the tile sits below the target, so bottom rows (v=1) lag behind the top
            float p = ease((t - v * lag) / (1 - lag));
            float l = from.left + (to.left - from.left) * p;
            float r = from.right + (to.right - from.right) * p;
            float y = (from.top + v * from.height()) + ((to.top + v * to.height()) - (from.top + v * from.height())) * p;
            for (int i = 0; i <= MW; i++) {
                float u = i / (float) MW;
                mesh[k++] = l + (r - l) * u;
                mesh[k++] = y;
            }
        }
        paint.setAlpha((int) (255 * Math.min(1, t * 4)));
        c.drawBitmapMesh(bmp, MW, MH, mesh, 0, null, 0, paint);
    }
}
