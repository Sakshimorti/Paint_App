package com.example.simplepaintapp;

import android.graphics.BlurMaskFilter;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;

/**
 * Factory class for different brush paint behaviors.
 */
public class BrushManager {

    public enum BrushType {
        NORMAL,
        NEON,
        SPRAY
    }

    public Paint createStrokePaint(int color, float width) {
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(color);
        paint.setStrokeWidth(width);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setStrokeCap(Paint.Cap.ROUND);
        return paint;
    }

    public Paint createNeonCorePaint(int color, float width) {
        return createStrokePaint(color, Math.max(1f, width * 0.55f));
    }

    public Paint createNeonGlowPaint(int color, float width) {
        Paint paint = createStrokePaint(color, width * 1.75f);
        paint.setAlpha(90);
        paint.setMaskFilter(new BlurMaskFilter(width, BlurMaskFilter.Blur.NORMAL));
        return paint;
    }

    public Paint createSprayPaint(int color, float width) {
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        paint.setStrokeWidth(Math.max(1f, width / 6f));
        return paint;
    }

    public Paint createEraserPaint(float width) {
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(width);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.CLEAR));
        return paint;
    }
}
