package com.draxter.jarvishub;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/** Stile sci-fi minimale condiviso con Jarvis Focus e Jarvis Sveglia: colori, testi, riquadri, pop-up. */
public final class Ui {

    private Ui() {}

    public static final int BG = 0xFF05080A;
    public static final int PANEL = 0xFF0A1114;
    public static final int LINE = 0xFF1A2C30;
    public static final int LIME = 0xFFC6FF00;
    public static final int CYAN = 0xFF00E5FF;
    public static final int AMBER = 0xFFFFB300;
    public static final int RED = 0xFFFF5252;
    public static final int TEXT = 0xFFE6F1F2;
    public static final int DIM = 0xFF6B8085;
    public static final int MUTED = 0xFF2A4A50;
    public static final int INSET = 0xFF071012;

    public static final Typeface MONO = Typeface.MONOSPACE;
    public static final Typeface MONO_B = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD);
    public static final Typeface THIN = Typeface.create("sans-serif-thin", Typeface.NORMAL);
    public static final Typeface LIGHT = Typeface.create("sans-serif-light", Typeface.NORMAL);

    public static final String[] DAY_SHORT = Fmt.DAY_SHORT;

    public static int dp(Context c, float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics()));
    }

    public static void window(Activity a) {
        Window w = a.getWindow();
        w.setStatusBarColor(BG);
        w.setNavigationBarColor(BG);
        w.getDecorView().setBackgroundColor(BG);
    }

    public static TextView text(Context c, String s, float sp, int color, Typeface tf) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setTypeface(tf);
        t.setIncludeFontPadding(false);
        return t;
    }

    /** Testo secondario su più righe. */
    public static TextView note(Context c, String s) {
        TextView t = text(c, s, 12, DIM, MONO);
        t.setLineSpacing(0, 1.2f);
        t.setPadding(0, dp(c, 8), 0, 0);
        return t;
    }

    /** Intestazione di sezione "// TITOLO". */
    public static TextView header(Context c, String s) {
        TextView t = text(c, "// " + s, 11, CYAN, MONO_B);
        t.setLetterSpacing(0.15f);
        t.setPadding(0, 0, 0, dp(c, 10));
        return t;
    }

    public static GradientDrawable box(int fill, int stroke, float radiusDp, Context c) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(c, radiusDp));
        g.setStroke(dp(c, 1), stroke);
        return g;
    }

    public static LinearLayout card(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setBackground(box(PANEL, LINE, 4, c));
        int p = dp(c, 16);
        l.setPadding(p, p, p, p);
        return l;
    }

    public static LinearLayout.LayoutParams lp(Context c, int topMarginDp) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = dp(c, topMarginDp);
        return p;
    }

    public static LinearLayout.LayoutParams weight(Context c, float w, int marginDp) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, w);
        p.leftMargin = dp(c, marginDp);
        p.rightMargin = dp(c, marginDp);
        return p;
    }

    public static LinearLayout row(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    public static LinearLayout column(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    /** Bottone a contorno, testo monospace maiuscolo. */
    public static TextView button(Context c, String s, int accent) {
        TextView t = text(c, s, 13, accent, MONO_B);
        t.setLetterSpacing(0.08f);
        t.setGravity(Gravity.CENTER);
        int v = dp(c, 14);
        t.setPadding(dp(c, 10), v, dp(c, 10), v);
        t.setBackground(box(Color.argb(18, Color.red(accent), Color.green(accent), Color.blue(accent)), accent, 3, c));
        t.setClickable(true);
        t.setFocusable(true);
        return t;
    }

    /** Bottone piccolo, per azioni secondarie dentro una riga. */
    public static TextView chip(Context c, String s, int accent) {
        TextView t = text(c, s, 11, accent, MONO_B);
        t.setLetterSpacing(0.08f);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(c, 10), dp(c, 8), dp(c, 10), dp(c, 8));
        t.setBackground(box(Color.argb(14, Color.red(accent), Color.green(accent), Color.blue(accent)), accent, 3, c));
        t.setClickable(true);
        t.setFocusable(true);
        return t;
    }

    /** Riquadro numerico: valore grande + etichetta. */
    public static LinearLayout stat(Context c, String value, String label, int color) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setBackground(box(INSET, LINE, 3, c));
        int p = dp(c, 10);
        l.setPadding(p, p, p, p);
        TextView v = text(c, value, 20, color, MONO_B);
        v.setSingleLine(true);
        TextView lb = text(c, label, 9, DIM, MONO);
        lb.setLetterSpacing(0.1f);
        lb.setPadding(0, dp(c, 6), 0, 0);
        l.addView(v);
        l.addView(lb);
        return l;
    }

    /** Riga "etichetta ........ valore". */
    public static LinearLayout kv(Context c, String k, String v, int vColor) {
        LinearLayout r = row(c);
        r.setPadding(0, dp(c, 5), 0, dp(c, 5));
        r.addView(text(c, k, 12, DIM, MONO), weight(c, 1, 0));
        TextView tv = text(c, v, 12, vColor, MONO_B);
        tv.setGravity(Gravity.END);
        r.addView(tv);
        return r;
    }

    /** Riga con barretta colorata a sinistra (stile lista blocchi di Jarvis Focus). */
    public static LinearLayout barRow(Context c, int barColor, String top, int topColor, String main, int mainColor, String right) {
        LinearLayout row = row(c);
        row.setPadding(0, dp(c, 8), 0, dp(c, 8));
        View bar = new View(c);
        bar.setBackgroundColor(barColor);
        row.addView(bar, new LinearLayout.LayoutParams(dp(c, 3), dp(c, 34)));
        LinearLayout txt = column(c);
        txt.setPadding(dp(c, 12), 0, 0, 0);
        txt.addView(text(c, top, 11, topColor, MONO));
        TextView t2 = text(c, main, 15, mainColor, LIGHT);
        t2.setPadding(0, dp(c, 4), 0, 0);
        txt.addView(t2);
        row.addView(txt, weight(c, 1, 0));
        if (right != null) row.addView(text(c, right, 10, barColor == LINE ? DIM : barColor, MONO_B));
        return row;
    }

    public static View divider(Context c) {
        View v = new View(c);
        v.setBackgroundColor(LINE);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(c, 1));
        p.topMargin = dp(c, 10);
        p.bottomMargin = dp(c, 10);
        v.setLayoutParams(p);
        return v;
    }

    /** Barra di avanzamento sottile. */
    public static View progress(Context c, float f, int color) {
        LinearLayout barBg = new LinearLayout(c);
        barBg.setBackground(box(INSET, LINE, 2, c));
        View fill = new View(c);
        fill.setBackground(box(color, color, 2, c));
        barBg.setWeightSum(1f);
        barBg.addView(fill, new LinearLayout.LayoutParams(0, dp(c, 6), Math.max(0.001f, Math.min(1f, f))));
        LinearLayout.LayoutParams bp = lp(c, 10);
        bp.height = dp(c, 6);
        barBg.setLayoutParams(bp);
        return barBg;
    }

    /** Interfaccia per i controlli a scelta. */
    public interface OnPick { void pick(int i); }

    /** Controllo segmentato "7G | 30G | 90G". */
    public static LinearLayout segmented(Context c, String[] labels, int sel, final OnPick cb) {
        LinearLayout r = row(c);
        r.setBackground(box(INSET, LINE, 3, c));
        int p = dp(c, 3);
        r.setPadding(p, p, p, p);
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            boolean on = i == sel;
            TextView t = text(c, labels[i], 11, on ? BG : DIM, MONO_B);
            t.setGravity(Gravity.CENTER);
            t.setLetterSpacing(0.08f);
            t.setPadding(0, dp(c, 9), 0, dp(c, 9));
            if (on) t.setBackground(box(LIME, LIME, 2, c));
            t.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) { cb.pick(idx); }
            });
            r.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        }
        return r;
    }

    /** Titolo di sezione fuori dai riquadri: "STORICO ─────── 12". */
    public static LinearLayout section(Context c, String title, String right) {
        LinearLayout r = row(c);
        r.setPadding(dp(c, 2), dp(c, 22), dp(c, 2), dp(c, 8));
        TextView t = text(c, title, 11, TEXT, MONO_B);
        t.setLetterSpacing(0.14f);
        r.addView(t);
        View line = new View(c);
        line.setBackgroundColor(LINE);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(c, 1), 1);
        lp.leftMargin = dp(c, 10);
        lp.rightMargin = dp(c, 10);
        r.addView(line, lp);
        if (right != null) r.addView(text(c, right, 10, DIM, MONO));
        return r;
    }

    /** Stato vuoto con titolo e spiegazione. */
    public static LinearLayout empty(Context c, String title, String body) {
        LinearLayout l = card(c);
        l.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView ic = text(c, "◌", 34, MUTED, THIN);
        ic.setGravity(Gravity.CENTER);
        l.addView(ic);
        TextView t = text(c, title, 17, TEXT, LIGHT);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, dp(c, 8), 0, 0);
        l.addView(t);
        TextView b = note(c, body);
        b.setGravity(Gravity.CENTER);
        l.addView(b);
        return l;
    }

    /** Riga di legenda: pallino colorato, nome, valore, percentuale. */
    public static LinearLayout legend(Context c, int color, String name, String value, String pct) {
        LinearLayout r = row(c);
        r.setPadding(0, dp(c, 6), 0, dp(c, 6));
        View dot = new View(c);
        dot.setBackground(box(color, color, 5, c));
        r.addView(dot, new LinearLayout.LayoutParams(dp(c, 8), dp(c, 8)));
        TextView n = text(c, name, 13, TEXT, LIGHT);
        n.setPadding(dp(c, 10), 0, 0, 0);
        n.setSingleLine(true);
        r.addView(n, weight(c, 1, 0));
        r.addView(text(c, value, 12, color, MONO_B));
        if (pct != null) {
            TextView p = text(c, pct, 11, DIM, MONO);
            p.setGravity(Gravity.END);
            p.setPadding(dp(c, 8), 0, 0, 0);
            r.addView(p, new LinearLayout.LayoutParams(dp(c, 44), ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        return r;
    }

    /** Etichetta piccola maiuscola sopra un grafico. */
    public static TextView label(Context c, String s) {
        TextView t = text(c, s, 10, DIM, MONO_B);
        t.setLetterSpacing(0.12f);
        t.setPadding(0, dp(c, 14), 0, dp(c, 6));
        return t;
    }

    /** Indicatore di tendenza: ↗ in crescita, → stabile, ↘ in calo. */
    public static TextView trend(Context c, int t) {
        String s = t > 0 ? "↗ IN CRESCITA" : (t < 0 ? "↘ IN CALO" : "→ STABILE");
        TextView v = text(c, s, 10, t > 0 ? LIME : (t < 0 ? RED : DIM), MONO_B);
        v.setLetterSpacing(0.06f);
        return v;
    }

    // ---------------------------------------------------------------- pop-up HUD
    /** Pop-up nello stile di Jarvis: pannello scuro con bordo al neon. */
    public static final class Hud {
        public final Dialog dialog;
        public final LinearLayout body;
        private final LinearLayout buttons;
        private final Activity a;

        public Hud(Activity a, String code, String title, int color) {
            this.a = a;
            dialog = new Dialog(a);
            dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
            LinearLayout c = card(a);
            c.setBackground(box(PANEL, color, 6, a));
            int p = dp(a, 20);
            c.setPadding(p, p, p, p);
            TextView cd = text(a, code, 10, DIM, MONO_B);
            cd.setLetterSpacing(0.14f);
            c.addView(cd);
            TextView t = text(a, title, 18, color, LIGHT);
            t.setPadding(0, dp(a, 8), 0, 0);
            c.addView(t);
            body = column(a);
            c.addView(body);
            buttons = column(a);
            buttons.setPadding(0, dp(a, 14), 0, 0);
            c.addView(buttons);
            ScrollView sv = new ScrollView(a);
            int m = dp(a, 12);
            sv.setPadding(m, m, m, m);
            sv.addView(c);
            dialog.setContentView(sv);
            Window w = dialog.getWindow();
            if (w != null) {
                w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
                w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                w.setDimAmount(0.85f);
            }
        }

        public Hud line(String s) {
            TextView t = text(a, "› " + s, 14, TEXT, LIGHT);
            t.setLineSpacing(0, 1.15f);
            t.setPadding(0, dp(a, 10), 0, 0);
            body.addView(t);
            return this;
        }

        public Hud mono(String s) {
            TextView t = text(a, s, 12, DIM, MONO);
            t.setLineSpacing(0, 1.2f);
            t.setPadding(0, dp(a, 10), 0, 0);
            t.setTextIsSelectable(true);
            body.addView(t);
            return this;
        }

        public Hud view(View v) {
            LinearLayout.LayoutParams lp = lp(a, 12);
            body.addView(v, lp);
            return this;
        }

        public Hud button(String label, int color, final Runnable r) {
            TextView b = Ui.button(a, label, color);
            b.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    dialog.dismiss();
                    if (r != null) r.run();
                }
            });
            buttons.addView(b, lp(a, buttons.getChildCount() == 0 ? 0 : 8));
            return this;
        }

        public Hud onDismiss(final Runnable r) {
            dialog.setOnDismissListener(new android.content.DialogInterface.OnDismissListener() {
                @Override
                public void onDismiss(android.content.DialogInterface d) { r.run(); }
            });
            return this;
        }

        public void show() {
            if (buttons.getChildCount() == 0) button("OK", DIM, null);
            if (!a.isFinishing()) dialog.show();
        }
    }

    // ---------------------------------------------------------------- formati
    public static String hm(long sec) { return Fmt.hm(sec); }

    /** "oggi 14:02", "ieri 21:10", "lun 30/11 09:00", "mai". */
    public static String when(long ms) {
        if (ms <= 0) return "mai";
        Calendar now = Calendar.getInstance();
        Calendar t = Calendar.getInstance();
        t.setTimeInMillis(ms);
        String hm = new SimpleDateFormat("HH:mm", Locale.ITALIAN).format(new Date(ms));
        if (sameDay(now, t)) return "oggi " + hm;
        now.add(Calendar.DAY_OF_MONTH, -1);
        if (sameDay(now, t)) return "ieri " + hm;
        return new SimpleDateFormat("EEE d/M HH:mm", Locale.ITALIAN).format(new Date(ms));
    }

    public static boolean sameDay(Calendar a, Calendar b) {
        return a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR);
    }

    public static String num(double v) { return Fmt.num(v); }
}
