package com.rusil.home;

import android.content.Context;
import android.graphics.*;
import android.view.View;

// Boot animation: aurora fades in, a gradient ring traces a rounded-square mark,
// an "R" monogram draws itself and fills, a glow pulses, the mark slides left and
// "Rusil TV" rises in letter by letter, then a shine sweeps across the mark.
public class BootView extends View {
    float t;   // seconds into the animation
    private final float d;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix m = new Matrix();
    private RadialGradient aurA, aurB, glow;
    private final int[] PAL = {0x40FFFFFF, 0xFFFFFFFF, 0x80E8E8F0, 0x30FFFFFF, 0x40FFFFFF};
    private static final String WORD = "Rusil TV";

    public BootView(Context c) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
        tp.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
    }

    private static float clamp(float x) { return x < 0 ? 0 : x > 1 ? 1 : x; }
    private static float out(float x) { x = clamp(x); return 1 - (1 - x) * (1 - x) * (1 - x); }
    private static float io(float x) { x = clamp(x); return x < .5f ? 4 * x * x * x : 1 - (float) Math.pow(-2 * x + 2, 3) / 2; }
    private float seg(float a, float b) { return clamp((t - a) / (b - a)); }

    @Override protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        float cx = w / 2f, cy = h / 2f;
        c.drawColor(Color.BLACK);

        // aurora
        if (aurA == null) {
            aurA = new RadialGradient(0, 0, h * 0.95f, 0x4D23304A, 0x0023304A, Shader.TileMode.CLAMP);
            aurB = new RadialGradient(0, 0, h * 0.8f, 0x1FC8B08A, 0x00C8B08A, Shader.TileMode.CLAMP);
            glow = new RadialGradient(0, 0, 1, new int[]{0x40FFFFFF, 0x12C8D0E0, 0x00000000}, new float[]{0, .45f, 1}, Shader.TileMode.CLAMP);
        }
        float fade = out(seg(0, 0.9f)) * (1 - seg(4.0f, 4.6f));
        p.setStyle(Paint.Style.FILL); p.setAlpha(255);
        m.setTranslate(cx - w * 0.22f + (float) Math.sin(t * 0.7) * w * 0.05f, cy + h * 0.1f);
        aurA.setLocalMatrix(m); p.setShader(aurA); p.setAlpha((int) (255 * fade)); c.drawRect(0, 0, w, h, p);
        m.setTranslate(cx + w * 0.25f - (float) Math.sin(t * 0.6) * w * 0.05f, cy - h * 0.15f);
        aurB.setLocalMatrix(m); p.setShader(aurB); c.drawRect(0, 0, w, h, p);
        p.setShader(null); p.setAlpha(255);

        // layout
        float S = 92 * d, gap = 26 * d;
        tp.setTextSize(60 * d);
        float tw = tp.measureText(WORD);
        float total = S + gap + tw;
        float slide = io(seg(2.0f, 2.9f));
        float mx = (cx - S / 2) + ((cx - total / 2) - (cx - S / 2)) * slide;   // mark left
        float my = cy - S / 2;
        float exit = io(seg(4.0f, 4.6f));
        c.save();
        c.scale(1 + 0.05f * exit, 1 + 0.05f * exit, cx, cy);
        int gA = (int) (255 * (1 - exit));
        float intro = out(seg(0.2f, 0.8f));
        c.save();
        float ms = 0.86f + 0.14f * intro;
        c.scale(ms, ms, mx + S / 2, my + S / 2);

        // glow
        float pulse = (float) Math.sin(Math.PI * seg(1.6f, 2.8f));
        float glowA = Math.max(pulse, 0.35f * seg(1.6f, 2.2f));
        if (glowA > 0.01f) {
            m.setScale(S * 1.9f, S * 1.9f); m.postTranslate(mx + S / 2, my + S / 2);
            glow.setLocalMatrix(m); p.setShader(glow); p.setAlpha((int) (gA * glowA));
            c.drawCircle(mx + S / 2, my + S / 2, S * 1.9f, p); p.setShader(null);
        }

        RectF rr = new RectF(mx, my, mx + S, my + S);
        float R = S * 0.28f;
        // glass fill
        float fill = out(seg(1.2f, 1.9f));
        if (fill > 0) {
            p.setShader(new LinearGradient(0, my, 0, my + S, 0xFF2A2A2E, 0xFF0A0A0C, Shader.TileMode.CLAMP));
            p.setAlpha((int) (gA * fill)); c.drawRoundRect(rr, R, R, p); p.setShader(null);
        }
        // ring trace
        float ring = io(seg(0.3f, 1.5f));
        if (ring > 0) {
            Path rp = new Path(); rp.addRoundRect(rr, R, R, Path.Direction.CW);
            PathMeasure pm = new PathMeasure(rp, false);
            Path dst = new Path(); pm.getSegment(0, pm.getLength() * ring, dst, true);
            SweepGradient sg = new SweepGradient(mx + S / 2, my + S / 2, PAL, null);
            m.setRotate(t * 90, mx + S / 2, my + S / 2); sg.setLocalMatrix(m);
            p.setShader(sg); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2.2f * d); p.setAlpha(gA);
            p.setStrokeCap(Paint.Cap.ROUND);
            c.drawPath(dst, p); p.setShader(null); p.setStyle(Paint.Style.FILL);
            if (ring < 1) {
                float[] pos = new float[2]; pm.getPosTan(pm.getLength() * ring, pos, null);
                m.setScale(14 * d, 14 * d); m.postTranslate(pos[0], pos[1]);
                glow.setLocalMatrix(m); p.setShader(glow); p.setAlpha(255);
                c.drawCircle(pos[0], pos[1], 14 * d, p); p.setShader(null);
                p.setColor(Color.WHITE); p.setAlpha(gA); c.drawCircle(pos[0], pos[1], 2.2f * d, p);
            }
        }
        // "R" monogram: trace then fill
        Paint rp2 = new Paint(Paint.ANTI_ALIAS_FLAG);
        rp2.setTypeface(Typeface.create("sans-serif", Typeface.BOLD)); rp2.setTextSize(S * 0.6f);
        Path glyph = new Path(); Rect gb = new Rect();
        rp2.getTextBounds("R", 0, 1, gb);
        rp2.getTextPath("R", 0, 1, mx + S / 2 - gb.exactCenterX(), my + S / 2 - gb.exactCenterY(), glyph);
        float tr = io(seg(0.9f, 1.8f));
        if (tr > 0) {
            PathMeasure gm = new PathMeasure(glyph, false);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.6f * d); p.setColor(Color.WHITE); p.setAlpha((int) (gA * (1 - seg(1.9f, 2.3f))));
            do { Path g = new Path(); gm.getSegment(0, gm.getLength() * tr, g, true); c.drawPath(g, p); } while (gm.nextContour());
            p.setStyle(Paint.Style.FILL);
        }
        float gf = out(seg(1.7f, 2.3f));
        if (gf > 0) {
            p.setShader(new LinearGradient(0, my + S * 0.2f, 0, my + S * 0.8f, 0xFFFFFFFF, 0xFFC9C9D6, Shader.TileMode.CLAMP));
            p.setAlpha((int) (gA * gf)); c.drawPath(glyph, p); p.setShader(null);
        }
        // shine across the mark
        float sh = seg(3.0f, 3.7f);
        if (sh > 0 && sh < 1) {
            c.save();
            Path clip = new Path(); clip.addRoundRect(rr, R, R, Path.Direction.CW); c.clipPath(clip);
            float sx = mx - S + sh * S * 3;
            p.setShader(new LinearGradient(sx - S * 0.3f, 0, sx + S * 0.3f, 0, new int[]{0x00FFFFFF, 0x55FFFFFF, 0x00FFFFFF}, null, Shader.TileMode.CLAMP));
            c.rotate(20, mx + S / 2, my + S / 2);
            p.setAlpha(gA); c.drawRect(mx - S, my - S, mx + S * 2, my + S * 2, p); p.setShader(null);
            c.restore();
        }
        c.restore();

        // wordmark: letters fade in while the tracking tightens, "TV" in a lighter weight
        float trk = 1 - io(seg(2.3f, 3.4f));
        float x = mx + S + gap;
        Paint.FontMetrics fm = tp.getFontMetrics();
        float base = cy - (fm.ascent + fm.descent) / 2;
        Typeface med = Typeface.create("sans-serif-medium", Typeface.NORMAL), lite = Typeface.create("sans-serif-light", Typeface.NORMAL);
        float sw = seg(3.2f, 4.0f);
        LinearGradient sweep = new LinearGradient(mx + (S + gap + tw) * (sw * 1.6f - 0.3f) - 60 * d, 0, mx + (S + gap + tw) * (sw * 1.6f - 0.3f) + 60 * d, 0,
            new int[]{0xFFC9C9D1, 0xFFFFFFFF, 0xFFC9C9D1}, null, Shader.TileMode.CLAMP);
        for (int i = 0; i < WORD.length(); i++) {
            String ch = WORD.substring(i, i + 1);
            float a = out(seg(2.3f + i * 0.06f, 3.0f + i * 0.06f));
            tp.setTypeface(i >= 6 ? lite : med);
            if (a > 0 && !ch.equals(" ")) {
                tp.setShader(sw > 0 && sw < 1 ? sweep : null);
                tp.setColor(0xFFC9C9D1 | 0xFF000000);
                if (tp.getShader() == null) tp.setColor(i >= 6 ? 0xFFB8B8C2 : 0xFFF2F2F5);
                tp.setAlpha((int) (gA * a));
                c.drawText(ch, x + trk * 14 * d * i, base + (1 - a) * 8 * d, tp);
            }
            x += tp.measureText(ch);
        }
        tp.setTypeface(med);
        tp.setShader(null);
        c.restore();
    }
}
