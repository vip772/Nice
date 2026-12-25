package com.nice.mm.runtime.platform;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.SweepGradient;
import android.view.animation.AnimationUtils;

/** UI thread only. One brush and scratch path per owner. The contour is in content-local pixels. */
final class RecallMotion {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix rotation = new Matrix();
    private final Path path = new Path();
    private final SweepGradient gradient;
    private final int style, period, width;
    private long frame = Long.MIN_VALUE;
    private float phase;
    private final float[] offsets;

    RecallMotion(int style, String colors, int period, int width) {
        this.style = style;
        offsets = style == 1 ? new float[192] : null;
        this.period = period;
        this.width = width;
        String[] stops = colors.split(",");
        int first = Color.parseColor(stops[0]);
        gradient = new SweepGradient(0, 0, new int[]{first, Color.parseColor(stops[1]),
                Color.parseColor(stops[2]), first}, null);
        paint.setShader(gradient);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
    }

    /** Scalar geometry per visible row. Mirroring the second half also closes the top-left seam. */
    static final class Track {
        private float halfWidth, halfHeight, horizontal, vertical, radius, corner, half, length;
        private float density, stroke, x, y;
        private int w, h;

        boolean fit(int w, int h, float density, int dp) {
            float stroke = dp * density;
            if (this.w == w && this.h == h && this.density == density && this.stroke == stroke) return length > 0;
            this.w = w; this.h = h; this.density = density; this.stroke = stroke;
            halfWidth = (w - stroke) * .5f;
            halfHeight = (h - stroke) * .5f;
            radius = Math.min(12 * density, Math.min(halfWidth, halfHeight));
            if (radius <= 0) { length = 0; return false; }
            horizontal = 2 * (halfWidth - radius);
            vertical = 2 * (halfHeight - radius);
            corner = radius * (float) (Math.PI / 2);
            half = horizontal + vertical + 2 * corner;
            length = 2 * half;
            return true;
        }

        // Clockwise arc length, including a normal displacement for the lightning filament.
        void point(float distance, float offset) {
            float d = distance % length;
            if (d < 0) d += length;
            boolean mirror = d >= half;
            if (mirror) d -= half;
            if (d < horizontal) {
                x = d - horizontal * .5f; y = -halfHeight - offset;
            } else if (d < horizontal + corner) {
                double angle = (d - horizontal) / radius;
                x = horizontal * .5f + (radius + offset) * (float) Math.sin(angle);
                y = -vertical * .5f - (radius + offset) * (float) Math.cos(angle);
            } else if (d < horizontal + corner + vertical) {
                x = halfWidth + offset; y = d - horizontal - corner - vertical * .5f;
            } else {
                double angle = (d - horizontal - corner - vertical) / radius;
                x = horizontal * .5f + (radius + offset) * (float) Math.cos(angle);
                y = vertical * .5f + (radius + offset) * (float) Math.sin(angle);
            }
            if (mirror) { x = -x; y = -y; }
        }
    }

    boolean draw(Canvas canvas, Track t, int w, int h, float density, float left, float top) {
        if (!t.fit(w, h, density, width)) return false;
        long now = AnimationUtils.currentAnimationTimeMillis();
        if (frame != now) {
            frame = now;
            phase = (now % period) / (float) period;
            rotation.setRotate(360 * phase);
            gradient.setLocalMatrix(rotation);
            if (offsets != null) prepareLightning(now);
        }
        int saved = canvas.save();
        try {
            canvas.translate(left + w * .5f, top + h * .5f);
            paint.setStyle(Paint.Style.STROKE);
            switch (style) {
                case 1 -> lightning(canvas, t);
                case 2 -> orbit(canvas, t);
                default -> light(canvas, t);
            }
        } finally { canvas.restoreToCount(saved); }
        return true;
    }

    private void stroke(Canvas canvas, float width, int alpha) {
        paint.setStrokeWidth(width);
        paint.setAlpha(alpha);
        canvas.drawPath(path, paint);
    }

    private void arc(Track t, float start, float span, int count) {
        t.point(start, 0);
        path.moveTo(t.x, t.y);
        for (int i = 1; i <= count; i++) {
            t.point(start + span * i / count, 0);
            path.lineTo(t.x, t.y);
        }
    }

    private void light(Canvas canvas, Track t) {
        // Three flowing ribbons. Batch equal-opacity sections into the same draw call.
        float pitch = t.length / 3;
        float span = pitch * .72f;
        for (int layer = 0; layer < 5; layer++) {
            float strength = (layer + 1) * .2f;
            float part = span * .2f;
            int samples = Math.min(16, Math.max(2, (int) (part / (2 * t.density))));
            path.rewind();
            for (int i = 0; i < 3; i++) {
                float head = phase * t.length + i * pitch;
                arc(t, head - (5 - layer) * part, part, samples);
            }
            stroke(canvas, t.stroke * 1.85f, (int) (32 * strength));
            stroke(canvas, t.stroke * (.55f + .45f * strength), (int) (245 * strength));
        }
    }

    // Advance two waves by recurrence once per frame, shared by all visible rows.
    private void prepareLightning(long now) {
        double a = now / (double) Math.max(24, period / 32);
        double x = Math.cos(a), y = Math.sin(a), u = Math.cos(-1.6 * a), v = Math.sin(-1.6 * a);
        final double c = Math.cos(2.39), s = Math.sin(2.39), p = Math.cos(5.71), q = Math.sin(5.71);
        for (int i = 0; i < offsets.length; i++) {
            offsets[i] = (float) (.68 * y + .32 * v);
            double nx = x * c - y * s, nu = u * p - v * q;
            y = x * s + y * c; x = nx;
            v = u * q + v * p; u = nu;
        }
    }

    private void lightning(Canvas canvas, Track t) {
        int samples = Math.max(48, Math.min(192, (int) (t.length / (5 * t.density))));
        float amplitude = Math.min(t.radius * .45f, 2.2f * t.density);
        path.rewind();
        for (int i = 0; i < samples; i++) {
            // Continuous displacement rather than re-randomising the entire border every frame.
            t.point(t.length * i / samples, amplitude * offsets[i]);
            if (i == 0) path.moveTo(t.x, t.y); else path.lineTo(t.x, t.y);
        }
        path.close();
        stroke(canvas, t.stroke * 2.1f, 28);
        stroke(canvas, t.stroke, 100);
        stroke(canvas, Math.max(1, t.stroke * .44f), 242);
    }

    private void orbit(Canvas canvas, Track t) {
        float head = phase * t.length;
        float step = t.length * .006f;
        // Connected tapered sections, not discrete beads on long cards.
        for (int i = 24; i > 0; i--) {
            float strength = (25 - i) / 24f;
            path.rewind();
            arc(t, head - step * i, step, 3);
            stroke(canvas, (.3f * t.density + t.stroke * strength), (int) (235 * strength * strength));
        }
        t.point(head, 0);
        float r = t.stroke * .5f + t.density;
        paint.setStyle(Paint.Style.FILL);
        paint.setAlpha(44); canvas.drawCircle(t.x, t.y, r * 1.6f, paint);
        paint.setAlpha(255); canvas.drawCircle(t.x, t.y, r, paint);
    }
}
