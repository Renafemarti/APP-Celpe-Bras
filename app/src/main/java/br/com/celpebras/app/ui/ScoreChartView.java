package br.com.celpebras.app.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.AttributeSet;
import android.view.View;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

public class ScoreChartView extends View {

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final List<Float> scores = new ArrayList<>();

    private final int navy = android.graphics.Color.rgb(30, 55, 90);
    private final int blue = android.graphics.Color.rgb(55, 115, 190);
    private final int gray = android.graphics.Color.rgb(150, 150, 150);
    private final int grid = android.graphics.Color.rgb(225, 225, 225);

    public ScoreChartView(Context context) {
        super(context);
        inicializar();
    }

    public ScoreChartView(Context context, AttributeSet attrs) {
        super(context, attrs);
        inicializar();
    }

    public ScoreChartView(
            Context context,
            AttributeSet attrs,
            int defStyleAttr
    ) {
        super(context, attrs, defStyleAttr);
        inicializar();
    }

    private void inicializar() {
        setWillNotDraw(false);
    }

    public void setScores(List<Double> values) {

        scores.clear();

        for (Double value : values) {
            if (value != null) {
                scores.add(value.floatValue());
            }
        }

        // O histórico vem do mais recente para o mais antigo.
        // O gráfico deve mostrar do mais antigo para o mais recente.
        Collections.reverse(scores);

        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);

        float width = getWidth();
        float height = getHeight();

        float left = dp(38);
        float right = width - dp(16);
        float top = dp(20);
        float bottom = height - dp(35);

        if (scores.isEmpty()) {

            paint.setColor(gray);
            paint.setTextSize(dp(14));
            paint.setTextAlign(Paint.Align.CENTER);

            canvas.drawText(
                    "Realize simulações para visualizar sua evolução.",
                    width / 2,
                    height / 2,
                    paint
            );

            return;
        }

        // Desenha as linhas horizontais e os valores da escala.
        paint.setStrokeWidth(dp(1));
        paint.setColor(grid);
        paint.setTextSize(dp(11));
        paint.setTextAlign(Paint.Align.RIGHT);

        for (int i = 0; i <= 5; i++) {

            float y = bottom - (bottom - top) * i / 5f;

            canvas.drawLine(left, y, right, y, paint);

            paint.setColor(gray);

            canvas.drawText(
                    String.format(Locale.getDefault(), "%.0f", (float) i),
                    left - dp(8),
                    y + dp(4),
                    paint
            );

            paint.setColor(grid);
        }

        // Calcula as posições dos pontos.
        float spacing = scores.size() > 1
                ? (right - left) / (scores.size() - 1)
                : 0;

        Path path = new Path();

        for (int i = 0; i < scores.size(); i++) {

            float score = Math.max(0, Math.min(5, scores.get(i)));

            float x = scores.size() == 1
                    ? (left + right) / 2
                    : left + spacing * i;

            float y = bottom - (bottom - top) * score / 5f;

            if (i == 0) {
                path.moveTo(x, y);
            } else {
                path.lineTo(x, y);
            }
        }

        // Desenha a linha de evolução.
        paint.setColor(blue);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(3));
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);

        if (scores.size() > 1) {
            canvas.drawPath(path, paint);
        }

        paint.setStyle(Paint.Style.FILL);

        // Desenha os pontos e as notas.
        for (int i = 0; i < scores.size(); i++) {

            float score = Math.max(0, Math.min(5, scores.get(i)));

            float x = scores.size() == 1
                    ? (left + right) / 2
                    : left + spacing * i;

            float y = bottom - (bottom - top) * score / 5f;

            paint.setColor(blue);

            canvas.drawCircle(x, y, dp(5), paint);

            paint.setColor(navy);
            paint.setTextSize(dp(11));
            paint.setTextAlign(Paint.Align.CENTER);

            canvas.drawText(
                    String.format(Locale.getDefault(), "%.1f", score),
                    x,
                    y - dp(12),
                    paint
            );
        }

        // Identificação do eixo horizontal.
        paint.setColor(gray);
        paint.setTextSize(dp(11));
        paint.setTextAlign(Paint.Align.CENTER);

        canvas.drawText(
                "Simulações realizadas",
                width / 2,
                height - dp(5),
                paint
        );
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }
}
