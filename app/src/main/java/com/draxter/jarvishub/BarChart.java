package com.draxter.jarvishub;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/** Minuti di studio degli ultimi 7 giorni, con la linea dell'obiettivo. */
public class BarChart extends View {

    private final Paint bar = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint goalP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rc = new RectF();
    private long[] values = new long[7]; // minuti
    private String[] labels = new String[7];
    private long goal = 300;
    private final float d;

    public BarChart(Context c) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
        label.setTypeface(Ui.MONO);
        label.setTextAlign(Paint.Align.CENTER);
        label.setTextSize(9 * d);
        goalP.setStyle(Paint.Style.STROKE);
        goalP.setStrokeWidth(1 * d);
        goalP.setColor(Ui.AMBER);
        goalP.setPathEffect(new DashPathEffect(new float[]{4 * d, 4 * d}, 0));
    }

    public void set(long[] minutes, String[] labels, long goalMin) {
        this.values = minutes;
        this.labels = labels;
        this.goal = Math.max(1, goalMin);
        invalidate();
    }

    @Override
    protected void onMeasure(int w, int h) {
        setMeasuredDimension(MeasureSpec.getSize(w), Math.round(130 * d));
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        float top = 16 * d, bottom = h - 16 * d;
        long max = goal;
        for (long v : values) max = Math.max(max, v);
        float colW = w / 7f;
        float bw = colW * 0.5f;
        for (int i = 0; i < 7; i++) {
            float cx = colW * i + colW / 2f;
            float bh = (bottom - top) * values[i] / (float) max;
            boolean today = i == 6;
            boolean hit = values[i] >= goal;
            bar.setColor(hit ? Ui.LIME : (today ? Ui.CYAN : 0xFF2A4A50));
            rc.set(cx - bw / 2f, bottom - Math.max(bh, values[i] > 0 ? 2 * d : 0), cx + bw / 2f, bottom);
            c.drawRoundRect(rc, 2 * d, 2 * d, bar);
            label.setColor(today ? Ui.TEXT : Ui.DIM);
            c.drawText(labels[i] == null ? "" : labels[i], cx, h - 3 * d, label);
            if (values[i] > 0) {
                label.setColor(hit ? Ui.LIME : Ui.DIM);
                String v = values[i] >= 60 ? (values[i] / 60) + "h" + (values[i] % 60 > 0 ? String.valueOf(values[i] % 60) : "") : values[i] + "'";
                c.drawText(v, cx, rc.top - 4 * d, label);
            }
        }
        float gy = bottom - (bottom - top) * goal / (float) max;
        c.drawLine(0, gy, w, gy, goalP);
    }
}
