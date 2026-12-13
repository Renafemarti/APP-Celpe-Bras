package br.com.celpebras.app.ui.conversation;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.View;
import androidx.core.content.ContextCompat;
import br.com.celpebras.app.R;

public final class MicLevelView extends View {
    private static final int BARS = 28;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int activeColor;
    private final int idleColor;
    private float target;
    private float smoothed;
    private boolean muted;

    public MicLevelView(Context context) {
        this(context, null);
    }

    public MicLevelView(Context context, AttributeSet attrs) {
        super(context, attrs);
        activeColor = ContextCompat.getColor(context, R.color.progress_fill);
        idleColor = ContextCompat.getColor(context, R.color.stroke_blue);
        paint.setStrokeCap(Paint.Cap.ROUND);
    }

    public void setLevel(float level) {
        target = muted ? 0f : Math.max(0f, Math.min(1f, level));
        invalidate();
    }

    public void setMuted(boolean value) {
        muted = value;
        if (value) target = 0f;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        smoothed += (target - smoothed) * 0.4f;
        float w = getWidth();
        float h = getHeight();
        float cy = h / 2f;
        float slot = w / BARS;
        float stroke = Math.max(3f, slot * 0.5f);
        paint.setStrokeWidth(stroke);
        paint.setColor(smoothed > 0.03f ? activeColor : idleColor);

        float t = SystemClock.uptimeMillis() / 110f;
        float minHalf = stroke / 2f;
        float maxHalf = h / 2f - stroke / 2f;
        for (int i = 0; i < BARS; i++) {
            float wave = 0.5f + 0.5f * (float) Math.sin(t + i * 0.7f);
            float envelope = 0.55f + 0.45f * (float) Math.sin(i * Math.PI / (BARS - 1));
            float half = minHalf + (maxHalf - minHalf) * Math.min(1f, smoothed * 1.4f * envelope * (0.35f + 0.65f * wave));
            float x = slot * (i + 0.5f);
            canvas.drawLine(x, cy - half, x, cy + half, paint);
        }
        if (smoothed > 0.02f || Math.abs(target - smoothed) > 0.01f) postInvalidateOnAnimation();
    }
}