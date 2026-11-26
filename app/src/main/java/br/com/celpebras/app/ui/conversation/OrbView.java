package br.com.celpebras.app.ui.conversation;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.View;
import androidx.core.content.ContextCompat;
import br.com.celpebras.app.R;

public final class OrbView extends View {
    private static final float[] BASE = {0.26f, 0.70f, 1.00f, 0.44f, 0.80f, 0.28f};
    private static final float[] PHASE = {0f, 1.3f, 2.4f, 3.1f, 4.2f, 5.0f};

    private final Paint orbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint haloPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float target;
    private float smoothed;

    public OrbView(Context context) {
        this(context, null);
    }

    public OrbView(Context context, AttributeSet attrs) {
        super(context, attrs);
        int orb = ContextCompat.getColor(context, R.color.orb);
        orbPaint.setColor(orb);
        haloPaint.setColor(orb);
        barPaint.setColor(ContextCompat.getColor(context, R.color.navy));
        barPaint.setStrokeCap(Paint.Cap.ROUND);
    }

    public void setLevel(float level) {
        target = Math.max(0f, Math.min(1f, level));
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        smoothed += (target - smoothed) * 0.35f;
        float cx = getWidth() / 2f;
        float cy = getHeight() / 2f;
        float radius = Math.min(cx, cy) * 0.86f;

        if (smoothed > 0.02f) {
            haloPaint.setAlpha((int) (90 * smoothed));
            canvas.drawCircle(cx, cy, radius * (1.0f + 0.14f * smoothed), haloPaint);
        }
        canvas.drawCircle(cx, cy, radius, orbPaint);

        float maxBar = radius * 0.72f;
        float gap = radius * 0.17f;
        barPaint.setStrokeWidth(Math.max(3f, radius * 0.035f));
        float t = SystemClock.uptimeMillis() / 140f;
        float startX = cx - gap * (BASE.length - 1) / 2f;
        for (int i = 0; i < BASE.length; i++) {
            float wave = 0.5f + 0.5f * (float) Math.sin(t + PHASE[i]);
            float scale = smoothed > 0.02f ? Math.min(1.25f, 0.45f + 1.1f * smoothed * (0.55f + 0.45f * wave)) : 1f;
            float half = maxBar * BASE[i] * scale / 2f;
            float x = startX + gap * i;
            canvas.drawLine(x, cy - half, x, cy + half, barPaint);
        }
        if (smoothed > 0.02f || Math.abs(target - smoothed) > 0.01f) postInvalidateOnAnimation();
    }
}
