package com.draxter.jarvishub;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

/**
 * Grafici disegnati a mano nello stile di Jarvis: barre, linee, anelli, heatmap, barra a strati.
 * Si animano quando compaiono; barre, linee e heatmap mostrano il valore al tocco.
 */
public final class Charts {

    private Charts() {}

    /** Come scrivere un valore (minuti → "1h 20m", secondi → "12s"...). */
    public interface Fmt { String f(double v); }

    public static final Fmt PLAIN = new Fmt() {
        @Override
        public String f(double v) { return com.draxter.jarvishub.Fmt.num(v); }
    };

    /** Minuti in "1h 20m". */
    public static final Fmt MINUTES = new Fmt() {
        @Override
        public String f(double v) { return com.draxter.jarvishub.Fmt.hm((long) Math.round(v * 60)); }
    };

    /** Colori per le materie e le categorie. */
    public static final int[] PALETTE = {Ui.LIME, Ui.CYAN, Ui.AMBER, 0xFFB388FF, 0xFFFF8A65, 0xFF4DB6AC, 0xFFF06292, 0xFF90A4AE};

    static int alpha(int c, int a) { return Color.argb(a, Color.red(c), Color.green(c), Color.blue(c)); }

    /**
     * true mentre l'Hub ridisegna una scheda già vista (dati aggiornati, 7G/30G...): i grafici compaiono
     * subito completi invece di ripartire da zero. L'animazione resta per l'apertura e il cambio di scheda.
     */
    static boolean quiet;

    /** Vista che si anima da 0 a 1 la prima volta che compare. */
    abstract static class Anim extends View {
        float prog = 0f;
        private boolean started;
        final float d;
        final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);

        Anim(Context c) {
            super(c);
            if (quiet) {
                started = true;
                prog = 1f;
            }
            d = c.getResources().getDisplayMetrics().density;
            text.setTypeface(Ui.MONO);
            text.setTextSize(9 * c.getResources().getDisplayMetrics().scaledDensity);
            text.setColor(Ui.DIM);
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            if (started) return;
            started = true;
            ValueAnimator va = ValueAnimator.ofFloat(0f, 1f);
            va.setDuration(750);
            va.setInterpolator(new DecelerateInterpolator(1.6f));
            va.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override
                public void onAnimationUpdate(ValueAnimator a) {
                    prog = (Float) a.getAnimatedValue();
                    invalidate();
                }
            });
            va.start();
        }

        int heightDp() { return 150; }

        @Override
        protected void onMeasure(int w, int h) {
            setMeasuredDimension(MeasureSpec.getSize(w), Math.round(heightDp() * d));
        }

        /** Etichetta del valore toccato, in alto. */
        void tooltip(Canvas c, float x, String s, int color) {
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setTypeface(Ui.MONO_B);
            p.setTextSize(text.getTextSize() * 1.15f);
            float tw = p.measureText(s) + 14 * d;
            float left = Math.max(0, Math.min(getWidth() - tw, x - tw / 2));
            RectF r = new RectF(left, 0, left + tw, 18 * d);
            Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
            bg.setColor(Ui.INSET);
            c.drawRoundRect(r, 3 * d, 3 * d, bg);
            bg.setStyle(Paint.Style.STROKE);
            bg.setStrokeWidth(d);
            bg.setColor(color);
            c.drawRoundRect(r, 3 * d, 3 * d, bg);
            p.setColor(color);
            c.drawText(s, left + 7 * d, 13 * d, p);
        }
    }

    // ================================================================ barre
    /**
     * Barre verticali. Facoltativi: linea obiettivo, barre "pianificate" in trasparenza dietro
     * quelle fatte, barra evidenziata (oggi), etichette lunghe per il tocco.
     */
    public static class Bars extends Anim {
        double[] v = new double[0];
        double[] ghost;
        String[] labels = new String[0], tips;
        double goal = -1;
        int color = Ui.LIME, highlight = -1, selected = -1, height = 150;
        Fmt fmt = PLAIN;
        boolean dimUnderGoal = true;

        public Bars(Context c) { super(c); }

        public Bars set(double[] values, String[] labels) {
            this.v = values;
            this.labels = labels;
            if (selected < 0) selected = -1;
            invalidate();
            return this;
        }

        public Bars goal(double g) { goal = g; return this; }
        public Bars ghost(double[] g) { ghost = g; return this; }
        public Bars color(int c) { color = c; return this; }
        public Bars highlight(int i) { highlight = i; return this; }
        public Bars fmt(Fmt f) { fmt = f; return this; }
        public Bars tips(String[] t) { tips = t; return this; }
        public Bars height(int dp) { height = dp; requestLayout(); return this; }
        public Bars dimUnderGoal(boolean b) { dimUnderGoal = b; return this; }

        @Override
        int heightDp() { return height; }

        float top() { return 24 * d; }
        float bottom() { return getHeight() - 16 * d; }

        @Override
        protected void onDraw(Canvas c) {
            int n = v.length;
            if (n == 0) return;
            double max = goal > 0 ? goal * 1.15 : 0;
            for (double x : v) max = Math.max(max, x);
            if (ghost != null) for (double x : ghost) max = Math.max(max, x);
            if (max <= 0) max = 1;
            float w = getWidth(), top = top(), bot = bottom(), h = bot - top;
            float slot = w / n, bw = Math.max(2 * d, Math.min(slot * 0.62f, 28 * d));
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

            // linea di base
            p.setColor(Ui.LINE);
            p.setStrokeWidth(d);
            c.drawLine(0, bot, w, bot, p);

            for (int i = 0; i < n; i++) {
                float cx = slot * i + slot / 2;
                if (ghost != null && i < ghost.length && ghost[i] > 0) {
                    float gh = (float) (ghost[i] / max * h) * prog;
                    Paint g = new Paint(Paint.ANTI_ALIAS_FLAG);
                    g.setStyle(Paint.Style.STROKE);
                    g.setStrokeWidth(d);
                    g.setColor(alpha(color, 120));
                    g.setPathEffect(new DashPathEffect(new float[]{3 * d, 3 * d}, 0));
                    c.drawRoundRect(new RectF(cx - bw / 2, bot - gh, cx + bw / 2, bot), 2 * d, 2 * d, g);
                }
                float bh = (float) (v[i] / max * h) * prog;
                boolean reached = goal <= 0 || v[i] >= goal || !dimUnderGoal;
                int col = i == selected ? Ui.TEXT : (reached ? color : alpha(color, 110));
                if (i == highlight && i != selected) col = reached ? color : alpha(color, 170);
                p.setColor(col);
                if (v[i] > 0) c.drawRoundRect(new RectF(cx - bw / 2, bot - Math.max(bh, 2 * d), cx + bw / 2, bot), 2 * d, 2 * d, p);
                if (i == highlight) {
                    Paint hp = new Paint(Paint.ANTI_ALIAS_FLAG);
                    hp.setColor(Ui.LIME);
                    c.drawCircle(cx, bot + 3 * d, 1.6f * d, hp);
                }
            }

            // obiettivo
            if (goal > 0) {
                float gy = bot - (float) (goal / max * h);
                Paint g = new Paint(Paint.ANTI_ALIAS_FLAG);
                g.setColor(alpha(Ui.AMBER, 200));
                g.setStrokeWidth(d);
                g.setPathEffect(new DashPathEffect(new float[]{5 * d, 4 * d}, 0));
                c.drawLine(0, gy, w, gy, g);
                Paint t = new Paint(text);
                t.setColor(Ui.AMBER);
                String s = "OBIETTIVO " + fmt.f(goal);
                c.drawText(s, w - t.measureText(s), gy - 3 * d, t);
            }

            // etichette (diradate se tante)
            int step = (int) Math.ceil(n / (w / (34 * d)));
            if (step < 1) step = 1;
            for (int i = 0; i < n; i++) {
                if (labels == null || i >= labels.length) break;
                if ((n - 1 - i) % step != 0) continue;
                String s = labels[i];
                float cx = slot * i + slot / 2;
                Paint t = new Paint(text);
                t.setColor(i == highlight ? Ui.LIME : Ui.DIM);
                c.drawText(s, Math.max(0, Math.min(w - t.measureText(s), cx - t.measureText(s) / 2)), getHeight() - 3 * d, t);
            }

            if (selected >= 0 && selected < n) {
                float cx = slot * selected + slot / 2;
                String lab = tips != null && selected < tips.length ? tips[selected] : (selected < labels.length ? labels[selected] : "");
                String extra = ghost != null && selected < ghost.length && ghost[selected] > 0 ? " / " + fmt.f(ghost[selected]) : "";
                tooltip(c, cx, lab + " · " + fmt.f(v[selected]) + extra, color);
            }
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            if (v.length == 0) return false;
            if (e.getAction() == MotionEvent.ACTION_DOWN || e.getAction() == MotionEvent.ACTION_MOVE) {
                int i = (int) (e.getX() / (getWidth() / (float) v.length));
                i = Math.max(0, Math.min(v.length - 1, i));
                if (i != selected) {
                    selected = i;
                    invalidate();
                }
                return true;
            }
            return super.onTouchEvent(e);
        }
    }

    // ================================================================ linea
    /** Linea con area sfumata, punti, linea obiettivo e valore al tocco. NaN = punto mancante. */
    public static class Line extends Anim {
        double[] v = new double[0];
        String[] labels = new String[0], tips;
        double goal = Double.NaN;
        int color = Ui.CYAN, height = 150, selected = -1;
        Fmt fmt = PLAIN;
        boolean zeroBased = false;

        public Line(Context c) { super(c); }

        public Line set(double[] values, String[] labels) {
            this.v = values;
            this.labels = labels;
            invalidate();
            return this;
        }

        public Line goal(double g) { goal = g; return this; }
        public Line color(int c) { color = c; return this; }
        public Line fmt(Fmt f) { fmt = f; return this; }
        public Line tips(String[] t) { tips = t; return this; }
        public Line height(int dp) { height = dp; requestLayout(); return this; }
        public Line zeroBased(boolean z) { zeroBased = z; return this; }

        @Override
        int heightDp() { return height; }

        float xOf(int i) {
            int n = v.length;
            float l = 6 * d, r = getWidth() - 6 * d;
            return n <= 1 ? (l + r) / 2 : l + (r - l) * i / (n - 1);
        }

        @Override
        protected void onDraw(Canvas c) {
            int n = v.length;
            if (n == 0) return;
            double lo = Double.MAX_VALUE, hi = -Double.MAX_VALUE;
            for (double x : v) if (!Double.isNaN(x)) { lo = Math.min(lo, x); hi = Math.max(hi, x); }
            if (lo == Double.MAX_VALUE) return;
            if (!Double.isNaN(goal)) { lo = Math.min(lo, goal); hi = Math.max(hi, goal); }
            if (zeroBased) lo = Math.min(0, lo);
            if (hi - lo < 1e-9) { hi += 1; lo -= zeroBased ? 0 : 1; }
            double pad = (hi - lo) * 0.12;
            hi += pad;
            if (!zeroBased) lo -= pad;
            float top = 24 * d, bot = getHeight() - 16 * d, h = bot - top;

            // griglia
            Paint g = new Paint(Paint.ANTI_ALIAS_FLAG);
            g.setColor(Ui.LINE);
            g.setStrokeWidth(d);
            for (int k = 0; k <= 2; k++) {
                float y = top + h * k / 2f;
                c.drawLine(0, y, getWidth(), y, g);
                Paint t = new Paint(text);
                String s = fmt.f(hi - (hi - lo) * k / 2.0);
                c.drawText(s, getWidth() - t.measureText(s), y - 3 * d, t);
            }
            if (!Double.isNaN(goal)) {
                float gy = bot - (float) ((goal - lo) / (hi - lo) * h);
                Paint gp = new Paint(Paint.ANTI_ALIAS_FLAG);
                gp.setColor(alpha(Ui.AMBER, 200));
                gp.setStrokeWidth(d);
                gp.setPathEffect(new DashPathEffect(new float[]{5 * d, 4 * d}, 0));
                c.drawLine(0, gy, getWidth(), gy, gp);
                Paint t = new Paint(text);
                t.setColor(Ui.AMBER);
                c.drawText("OBIETTIVO " + fmt.f(goal), 0, gy - 3 * d, t);
            }

            // linea e area (si "srotola" con l'animazione)
            c.save();
            c.clipRect(0, 0, getWidth() * prog + 1, getHeight());
            Path line = new Path(), area = new Path();
            boolean started = false;
            float firstX = 0, lastX = 0;
            for (int i = 0; i < n; i++) {
                if (Double.isNaN(v[i])) continue;
                float x = xOf(i), y = bot - (float) ((v[i] - lo) / (hi - lo) * h);
                if (!started) {
                    line.moveTo(x, y);
                    area.moveTo(x, bot);
                    area.lineTo(x, y);
                    firstX = x;
                    started = true;
                } else {
                    line.lineTo(x, y);
                    area.lineTo(x, y);
                }
                lastX = x;
            }
            area.lineTo(lastX, bot);
            area.lineTo(firstX, bot);
            area.close();
            Paint ap = new Paint(Paint.ANTI_ALIAS_FLAG);
            ap.setShader(new LinearGradient(0, top, 0, bot, alpha(color, 70), alpha(color, 0), Shader.TileMode.CLAMP));
            c.drawPath(area, ap);
            Paint lp = new Paint(Paint.ANTI_ALIAS_FLAG);
            lp.setStyle(Paint.Style.STROKE);
            lp.setStrokeWidth(2 * d);
            lp.setColor(color);
            lp.setStrokeJoin(Paint.Join.ROUND);
            c.drawPath(line, lp);
            Paint dp = new Paint(Paint.ANTI_ALIAS_FLAG);
            for (int i = 0; i < n; i++) {
                if (Double.isNaN(v[i])) continue;
                float x = xOf(i), y = bot - (float) ((v[i] - lo) / (hi - lo) * h);
                dp.setColor(Ui.PANEL);
                c.drawCircle(x, y, (n > 30 ? 2f : 3.5f) * d, dp);
                dp.setColor(i == selected ? Ui.TEXT : color);
                c.drawCircle(x, y, (n > 30 ? 1.2f : 2.2f) * d, dp);
            }
            c.restore();

            // etichette asse x
            int step = (int) Math.ceil(n / (getWidth() / (40 * d)));
            if (step < 1) step = 1;
            for (int i = 0; i < n && labels != null && i < labels.length; i++) {
                if ((n - 1 - i) % step != 0) continue;
                Paint t = new Paint(text);
                float x = xOf(i), tw = t.measureText(labels[i]);
                c.drawText(labels[i], Math.max(0, Math.min(getWidth() - tw, x - tw / 2)), getHeight() - 3 * d, t);
            }

            if (selected >= 0 && selected < n && !Double.isNaN(v[selected])) {
                float x = xOf(selected);
                Paint cl = new Paint();
                cl.setColor(alpha(Ui.TEXT, 60));
                cl.setStrokeWidth(d);
                c.drawLine(x, top, x, bot, cl);
                String lab = tips != null && selected < tips.length ? tips[selected] : (selected < labels.length ? labels[selected] : "");
                tooltip(c, x, lab + " · " + fmt.f(v[selected]), color);
            }
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            if (v.length == 0) return false;
            if (e.getAction() == MotionEvent.ACTION_DOWN || e.getAction() == MotionEvent.ACTION_MOVE) {
                int best = -1;
                float bd = Float.MAX_VALUE;
                for (int i = 0; i < v.length; i++) {
                    if (Double.isNaN(v[i])) continue;
                    float dd = Math.abs(xOf(i) - e.getX());
                    if (dd < bd) { bd = dd; best = i; }
                }
                if (best != selected) {
                    selected = best;
                    invalidate();
                }
                return true;
            }
            return super.onTouchEvent(e);
        }
    }

    // ================================================================ anello
    /** Anello di avanzamento con testo al centro. */
    public static class Ring extends Anim {
        float frac;
        String center = "", sub = "";
        int color = Ui.LIME, size = 92;

        public Ring(Context c) { super(c); }

        public Ring set(float frac, String center, String sub, int color) {
            this.frac = Math.max(0, frac);
            this.center = center;
            this.sub = sub;
            this.color = color;
            invalidate();
            return this;
        }

        public Ring size(int dp) { size = dp; requestLayout(); return this; }

        @Override
        protected void onMeasure(int w, int h) {
            int s = Math.round(size * d);
            setMeasuredDimension(resolveSize(s, w), s);
        }

        @Override
        protected void onDraw(Canvas c) {
            float s = size * d, sw = 7 * d;
            float cx = getWidth() / 2f, cy = s / 2f, r = s / 2f - sw;
            RectF o = new RectF(cx - r, cy - r, cx + r, cy + r);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(sw);
            p.setColor(Ui.INSET);
            c.drawArc(o, 0, 360, false, p);
            p.setColor(Ui.LINE);
            p.setStrokeWidth(d);
            c.drawCircle(cx, cy, r + sw / 2 + d, p);
            p.setStrokeWidth(sw);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setColor(color);
            float sweep = Math.min(1f, frac) * 360f * prog;
            if (sweep > 0.5f) c.drawArc(o, -90, sweep, false, p);
            if (frac > 1f) { // oltre l'obiettivo: secondo giro più chiaro
                p.setColor(Ui.TEXT);
                c.drawArc(o, -90, Math.min(1f, frac - 1f) * 360f * prog, false, p);
            }
            Paint t = new Paint(Paint.ANTI_ALIAS_FLAG);
            t.setTypeface(Ui.MONO_B);
            t.setColor(Ui.TEXT);
            t.setTextSize(Math.min(16 * d, r * 0.5f));
            float tw = t.measureText(center);
            if (tw > r * 1.6f) {
                t.setTextSize(t.getTextSize() * r * 1.6f / tw);
                tw = t.measureText(center);
            }
            c.drawText(center, cx - tw / 2, cy + t.getTextSize() * 0.15f, t);
            Paint st = new Paint(text);
            st.setTextSize(8 * getResources().getDisplayMetrics().scaledDensity);
            float sw2 = st.measureText(sub);
            c.drawText(sub, cx - sw2 / 2, cy + t.getTextSize() * 0.15f + 13 * d, st);
        }
    }

    // ================================================================ heatmap
    /** Calendario a quadretti (una colonna per settimana) con l'intensità di studio di ogni giorno. */
    public static class Heat extends Anim {
        long[] daily = new long[0];   // secondi, dal più vecchio a oggi
        String[] keys = new String[0];
        long goal = 300 * 60;
        int selected = -1;

        public Heat(Context c) { super(c); }

        public Heat set(long[] daily, String[] keys, long goalSec) {
            this.daily = daily;
            this.keys = keys;
            this.goal = Math.max(60, goalSec);
            invalidate();
            return this;
        }

        @Override
        int heightDp() { return 7 * 15 + 34; }

        /** Colonna e riga (0 = lunedì) del giorno i. */
        int[] cell(int i) {
            long t = Derive.parseDay(keys[i]);
            java.util.Calendar c = java.util.Calendar.getInstance();
            c.setTimeInMillis(t);
            int row = (c.get(java.util.Calendar.DAY_OF_WEEK) + 5) % 7;
            long mon0 = Derive.monday(Derive.parseDay(keys[0]));
            int col = (int) Math.round((Derive.monday(t) - mon0) / (7.0 * History.DAY));
            return new int[]{col, row};
        }

        int cols() { return daily.length == 0 ? 0 : cell(daily.length - 1)[0] + 1; }

        @Override
        protected void onDraw(Canvas c) {
            int n = daily.length;
            if (n == 0) return;
            int cols = cols();
            float left = 22 * d, top = 22 * d;
            float cs = Math.min(15 * d, (getWidth() - left) / cols);
            float gap = 2.5f * d;
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            String[] rows = {"L", "", "M", "", "V", "", "D"};
            for (int r = 0; r < 7; r++) if (!rows[r].isEmpty()) c.drawText(rows[r], 4 * d, top + r * cs + cs * 0.75f, text);
            int lastMonth = -1;
            for (int i = 0; i < n; i++) {
                int[] cr = cell(i);
                float x = left + cr[0] * cs, y = top + cr[1] * cs;
                double f = Math.min(1.0, daily[i] / (double) goal);
                int col;
                if (daily[i] <= 0) col = Ui.INSET;
                else if (f >= 1) col = Ui.LIME;
                else col = alpha(Ui.LIME, (int) (50 + 170 * f));
                p.setColor(col);
                float a = prog;
                RectF rr = new RectF(x, y, x + (cs - gap) * a, y + (cs - gap) * a);
                c.drawRoundRect(rr, 2 * d, 2 * d, p);
                if (i == n - 1 || i == selected) {
                    Paint b = new Paint(Paint.ANTI_ALIAS_FLAG);
                    b.setStyle(Paint.Style.STROKE);
                    b.setStrokeWidth(d);
                    b.setColor(i == selected ? Ui.TEXT : Ui.CYAN);
                    c.drawRoundRect(new RectF(x - d, y - d, x + cs - gap + d, y + cs - gap + d), 2 * d, 2 * d, b);
                }
                long t = Derive.parseDay(keys[i]);
                java.util.Calendar cc = java.util.Calendar.getInstance();
                cc.setTimeInMillis(t);
                if (cr[1] == 0 && cc.get(java.util.Calendar.MONTH) != lastMonth && cc.get(java.util.Calendar.DAY_OF_MONTH) <= 7) {
                    lastMonth = cc.get(java.util.Calendar.MONTH);
                    String m = new java.text.SimpleDateFormat("MMM", java.util.Locale.ITALIAN).format(new java.util.Date(t)).toUpperCase(java.util.Locale.ITALIAN);
                    c.drawText(m, x, top + 7 * cs + 12 * d, text);
                }
            }
            if (selected >= 0 && selected < n) {
                int[] cr = cell(selected);
                tooltip(c, left + cr[0] * cs, History.dayLabel(keys[selected], true) + " " + History.dayLabel(keys[selected], false)
                        + " · " + com.draxter.jarvishub.Fmt.hm(daily[selected]), Ui.LIME);
            }
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            int n = daily.length;
            if (n == 0) return false;
            if (e.getAction() == MotionEvent.ACTION_DOWN || e.getAction() == MotionEvent.ACTION_MOVE) {
                float left = 22 * d, top = 22 * d;
                float cs = Math.min(15 * d, (getWidth() - left) / cols());
                int col = (int) ((e.getX() - left) / cs), row = (int) ((e.getY() - top) / cs);
                int found = -1;
                for (int i = 0; i < n; i++) {
                    int[] cr = cell(i);
                    if (cr[0] == col && cr[1] == row) { found = i; break; }
                }
                if (found != selected) {
                    selected = found;
                    invalidate();
                }
                return true;
            }
            return super.onTouchEvent(e);
        }
    }

    // ================================================================ barra a strati
    /** Barra orizzontale divisa in parti colorate (materie, tipi di impegno). */
    public static class Stack extends Anim {
        double[] parts = new double[0];
        int[] colors = new int[0];

        public Stack(Context c) { super(c); }

        public Stack set(double[] parts, int[] colors) {
            this.parts = parts;
            this.colors = colors;
            invalidate();
            return this;
        }

        @Override
        int heightDp() { return 10; }

        @Override
        protected void onDraw(Canvas c) {
            double tot = 0;
            for (double x : parts) tot += x;
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setColor(Ui.INSET);
            RectF all = new RectF(0, 0, getWidth(), getHeight());
            c.drawRoundRect(all, 3 * d, 3 * d, p);
            if (tot <= 0) return;
            c.save();
            Path clip = new Path();
            clip.addRoundRect(all, 3 * d, 3 * d, Path.Direction.CW);
            c.clipPath(clip);
            float x = 0, w = getWidth() * prog;
            for (int i = 0; i < parts.length; i++) {
                float pw = (float) (parts[i] / tot * w);
                p.setColor(colors[i % colors.length]);
                c.drawRect(x, 0, x + Math.max(0, pw - (i < parts.length - 1 ? d : 0)), getHeight(), p);
                x += pw;
            }
            c.restore();
        }
    }

    // ================================================================ mini linea
    /** Piccola linea senza assi, per le righe degli elenchi. */
    public static class Spark extends Anim {
        double[] v = new double[0];
        int color = Ui.CYAN;

        public Spark(Context c) { super(c); }

        public Spark set(double[] v, int color) {
            this.v = v;
            this.color = color;
            invalidate();
            return this;
        }

        @Override
        protected void onMeasure(int w, int h) {
            setMeasuredDimension(Math.round(64 * d), Math.round(24 * d));
        }

        @Override
        protected void onDraw(Canvas c) {
            int n = v.length;
            if (n < 2) return;
            double lo = Double.MAX_VALUE, hi = -Double.MAX_VALUE;
            for (double x : v) { lo = Math.min(lo, x); hi = Math.max(hi, x); }
            if (hi - lo < 1e-9) { hi += 1; lo -= 1; }
            float W = getWidth() - 4 * d, H = getHeight() - 4 * d;
            Path p = new Path();
            for (int i = 0; i < n; i++) {
                float x = 2 * d + W * i / (n - 1), y = 2 * d + H - (float) ((v[i] - lo) / (hi - lo) * H);
                if (i == 0) p.moveTo(x, y);
                else p.lineTo(x, y);
            }
            c.save();
            c.clipRect(0, 0, getWidth() * prog + 1, getHeight());
            Paint lp = new Paint(Paint.ANTI_ALIAS_FLAG);
            lp.setStyle(Paint.Style.STROKE);
            lp.setStrokeWidth(1.5f * d);
            lp.setColor(color);
            c.drawPath(p, lp);
            c.restore();
            Paint dp = new Paint(Paint.ANTI_ALIAS_FLAG);
            dp.setColor(color);
            float lx = 2 * d + W, ly = 2 * d + H - (float) ((v[n - 1] - lo) / (hi - lo) * H);
            c.drawCircle(lx, ly, 2.2f * d, dp);
        }
    }
}
