package com.nice.mm.runtime.host.terminate;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

/** Small vector icon: an outlined circle surrounding N; no bitmap or view retention. */
public final class CircledNDrawable extends Drawable {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path letter = new Path();
    private final int intrinsicSize;

    public CircledNDrawable(float density) {
        intrinsicSize = Math.max(1, Math.round(24 * density));
        paint.setColor(Color.WHITE);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.8f);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        letter.moveTo(8.5f, 16);
        letter.lineTo(8.5f, 8);
        letter.lineTo(15.5f, 16);
        letter.lineTo(15.5f, 8);
    }

    @Override public void draw(Canvas canvas) {
        Rect bounds = getBounds();
        float scale = Math.min(bounds.width(), bounds.height()) / 24f;
        if (scale <= 0) return;
        int save = canvas.save();
        try {
            canvas.translate(bounds.exactCenterX() - 12 * scale, bounds.exactCenterY() - 12 * scale);
            canvas.scale(scale, scale);
            canvas.drawCircle(12, 12, 9, paint);
            canvas.drawPath(letter, paint);
        } finally { canvas.restoreToCount(save); }
    }

    @Override public int getIntrinsicWidth() { return intrinsicSize; }
    @Override public int getIntrinsicHeight() { return intrinsicSize; }
    @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); invalidateSelf(); }
    @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); invalidateSelf(); }
    @SuppressWarnings("deprecation")
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
