package br.com.celpebras.app.ui.feedback;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.view.View;
import androidx.core.content.ContextCompat;
import androidx.core.content.res.ResourcesCompat;
import br.com.celpebras.app.R;
import br.com.celpebras.app.util.Formatters;

/** Medidor em semicírculo (0 a 5) com o valor no centro e uma marca na meta. */
public final class GaugeView extends View {
    private static final float MAX = 5f;
    private static final float DEFAULT_WIDTH_DP = 76f;

    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tickPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF arc = new RectF();

    private Double value;
    private float goal = 4f;

    public GaugeView(Context context) {
        this(context, null);
    }

    public GaugeView(Context context, AttributeSet attrs) {
        super(context, attrs);
        trackPaint.setStyle(Paint.Style.STROKE);
        trackPaint.setColor(ContextCompat.getColor(context, R.color.gauge_track));
        fillPaint.setStyle(Paint.Style.STROKE);
        fillPaint.setColor(ContextCompat.getColor(context, R.color.gauge_blue));
        tickPaint.setStyle(Paint.Style.STROKE);
        tickPaint.setStrokeCap(Paint.Cap.BUTT);
        tickPaint.setColor(ContextCompat.getColor(context, R.color.navy));
        textPaint.setColor(ContextCompat.getColor(context, R.color.navy));
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setTextSkewX(-0.18f);
        Typeface face = null;
        try {
            face = ResourcesCompat.getFont(context, R.font.abril_fatface);
        } catch (RuntimeException ignored) {
            // cai no serifado padrão
        }
        textPaint.setTypeface(face != null ? face : Typeface.SERIF);
    }

    /** {@code value} nulo = critério sem nota (só o trilho aparece). */
    public void setValues(Double value, double goal) {
        this.value = value;
        this.goal = (float) goal;
        invalidate();
    }

    private float strokeFor(float width) {
        return width * 0.16f;
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int mode = MeasureSpec.getMode(widthMeasureSpec);
        int size = MeasureSpec.getSize(widthMeasureSpec);
        int width = mode == MeasureSpec.UNSPECIFIED
                ? Math.round(DEFAULT_WIDTH_DP * getResources().getDisplayMetrics().density)
                : size;
        float stroke = strokeFor(width);
        float pad = stroke * 0.3f;
        float radius = (width - stroke) / 2f;
        int height = (int) Math.ceil(pad + stroke / 2f + radius + 2f);
        setMeasuredDimension(width, height);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float width = getWidth();
        float stroke = strokeFor(width);
        float pad = stroke * 0.3f;
        float radius = (width - stroke) / 2f;
        float cx = width / 2f;
        float cy = pad + stroke / 2f + radius;

        trackPaint.setStrokeWidth(stroke);
        fillPaint.setStrokeWidth(stroke);
        arc.set(stroke / 2f, pad + stroke / 2f, width - stroke / 2f, pad + stroke / 2f + 2f * radius);

        canvas.drawArc(arc, 180f, 180f, false, trackPaint);
        if (value != null) {
            float fraction = Math.max(0f, Math.min(1f, (float) (value / MAX)));
            if (fraction > 0f) canvas.drawArc(arc, 180f, 180f * fraction, false, fillPaint);
        }

        // marca da meta, atravessando o arco
        double angle = Math.toRadians(180.0 + 180.0 * Math.max(0f, Math.min(1f, goal / MAX)));
        float inner = radius - stroke * 0.75f;
        float outer = radius + stroke * 0.75f;
        tickPaint.setStrokeWidth(Math.max(2f, stroke * 0.22f));
        canvas.drawLine(
                cx + (float) Math.cos(angle) * inner, cy + (float) Math.sin(angle) * inner,
                cx + (float) Math.cos(angle) * outer, cy + (float) Math.sin(angle) * outer,
                tickPaint);

        textPaint.setTextSize(radius * 0.72f);
        String label = value == null ? "–" : Formatters.scoreCompact(value);
        canvas.drawText(label, cx, cy - radius * 0.06f, textPaint);
    }
}
