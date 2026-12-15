package com.draxter.jarvishub;

import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/** Scheda OGGI: orologio, sessione in corso, anelli della giornata, prossimo impegno, colpo d'occhio. */
final class TabToday {

    private TabToday() {}

    static View build(final MainActivity a) {
        MainActivity.Model m = a.m;
        LinearLayout col = Ui.column(a);
        col.addView(a.header(null));

        Calendar cal = Calendar.getInstance();
        a.clock = Ui.text(a, new SimpleDateFormat("HH:mm", Locale.ITALIAN).format(cal.getTime()), 72, Ui.TEXT, Ui.THIN);
        a.clock.setPadding(0, a.dp(8), 0, 0);
        col.addView(a.clock);
        int hour = cal.get(Calendar.HOUR_OF_DAY);
        String greet = hour < 5 ? "Ancora sveglio, Draxter?" : hour < 13 ? "Buongiorno, Draxter." : (hour < 18 ? "Buon pomeriggio, Draxter." : "Buonasera, Draxter.");
        TextView date = Ui.text(a, new SimpleDateFormat("EEEE d MMMM", Locale.ITALIAN).format(cal.getTime()).toUpperCase(Locale.ITALIAN)
                + "  ·  " + greet, 11, Ui.DIM, Ui.MONO);
        date.setPadding(0, a.dp(4), 0, 0);
        col.addView(date);

        // ---- sessione di Focus in corso
        if (m.hs.running != null) col.addView(liveCard(a, m.hs.running), Ui.lp(a, 18));

        // ---- anelli della giornata
        LinearLayout rings = Ui.card(a);
        rings.addView(Ui.header(a, "LA TUA GIORNATA"));
        LinearLayout rr = Ui.row(a);
        long studySec = m.hs.sec(Derive.dayKey(m.now));
        int goal = m.hs.goalMin;
        rr.addView(ring(a, studySec / (float) Math.max(60, goal * 60L), Fmt.hm(studySec), "STUDIO", studySec >= goal * 60L ? Ui.LIME : Ui.CYAN,
                m.hs.has ? "obiettivo " + Fmt.hm(goal * 60L) : "nessun dato"), Ui.weight(a, 1, 2));
        int wc = m.training.optInt("week_count");
        rr.addView(ring(a, wc / 6f, wc + "/6", "ALLENAM.", wc >= 6 ? Ui.LIME : Ui.CYAN,
                m.ht.has ? "questa settimana" : "nessun dato"), Ui.weight(a, 1, 2));
        JSONArray today = MainActivity.arr(m.plan, "today");
        int done = 0, tot = 0;
        for (int i = 0; i < today.length(); i++) {
            JSONObject it = today.optJSONObject(i);
            if (it == null || it.optBoolean("all_day")) continue;
            tot++;
            if (it.optLong("end_ms", 0) > 0 && m.now >= it.optLong("end_ms")) done++;
        }
        rr.addView(ring(a, tot == 0 ? 0 : done / (float) tot, done + "/" + tot, "PIANO", done == tot && tot > 0 ? Ui.LIME : Ui.AMBER,
                tot == 0 ? "niente oggi" : "impegni passati"), Ui.weight(a, 1, 2));
        rings.addView(rr);
        col.addView(rings, Ui.lp(a, 18));

        // ---- prossimo impegno e oggi
        LinearLayout day = Ui.card(a);
        day.addView(Ui.header(a, "OGGI IN AGENDA"));
        if (today.length() == 0) {
            day.addView(Ui.note(a, PlanReader.hasPermission(a) ? "Niente in programma oggi." : "Concedi il calendario per vedere il piano (scheda PIANO)."));
        } else {
            boolean nextMarked = false;
            for (int i = 0; i < today.length(); i++) {
                JSONObject it = today.optJSONObject(i);
                long s = it.optLong("start_ms", 0), e = it.optLong("end_ms", 0);
                boolean past = e > 0 && m.now >= e, liveNow = s > 0 && m.now >= s && m.now < e;
                boolean isNext = !past && !liveNow && !nextMarked && !it.optBoolean("all_day");
                if (isNext) nextMarked = true;
                String tag = it.optString("tag", "altro");
                int tc = MainActivity.tagColor(tag);
                int bar = liveNow ? Ui.LIME : (isNext ? Ui.CYAN : (past ? Ui.LINE : tc));
                String time = it.optBoolean("all_day") ? "TUTTO IL GIORNO" : it.optString("start") + "–" + it.optString("end");
                String right = liveNow ? "IN CORSO" : (isNext ? "TRA " + Fmt.hm(Math.max(0, (s - m.now) / 1000)).toUpperCase(Locale.ITALIAN) : (past ? "✓" : ""));
                day.addView(Ui.barRow(a, bar, time + "  ·  " + MainActivity.tagName(tag).toUpperCase(Locale.ITALIAN), past ? Ui.DIM : tc,
                        it.optString("title"), past ? Ui.DIM : Ui.TEXT, right));
            }
        }
        col.addView(day, Ui.lp(a, 14));

        // ---- studio: ultimi 7 giorni
        if (m.hs.has) {
            LinearLayout sc = Ui.card(a);
            LinearLayout hr = Ui.row(a);
            hr.addView(Ui.header(a, "STUDIO · 7 GIORNI"), Ui.weight(a, 1, 0));
            hr.addView(Ui.text(a, Fmt.hm(sum(m.hs.lastDays(7, m.now))), 12, Ui.LIME, Ui.MONO_B));
            sc.addView(hr);
            long[] d = m.hs.lastDays(7, m.now);
            String[] keys = History.lastDayKeys(7, m.now);
            double[] mins = new double[7];
            String[] labels = new String[7], tips = new String[7];
            for (int i = 0; i < 7; i++) {
                mins[i] = d[i] / 60.0;
                labels[i] = History.dayLabel(keys[i], true);
                tips[i] = MainActivity.dayTip(keys[i]);
            }
            sc.addView(new Charts.Bars(a).set(mins, labels).goal(goal).highlight(6).fmt(Charts.MINUTES).tips(tips).height(120));
            sc.addView(more(a, "STORICO DELLO STUDIO ›", 1));
            col.addView(sc, Ui.lp(a, 14));
        }

        // ---- skill: avanzamento verso gli obiettivi
        if (m.ht.has) {
            LinearLayout kc = Ui.card(a);
            kc.addView(Ui.header(a, "SKILL · VERSO L'OBIETTIVO"));
            for (String[] sk : Derive.SKILLS) {
                History.Exercise x = m.ht.exercise(sk[0]);
                LinearLayout r = Ui.row(a);
                r.setPadding(0, a.dp(6), 0, 0);
                r.addView(Ui.text(a, sk[1], 13, Ui.TEXT, Ui.LIGHT), Ui.weight(a, 1, 0));
                double f = x.goalFrac();
                String val = Double.isNaN(x.best) ? "—" : Fmt.num(x.best) + " " + x.unit;
                r.addView(Ui.text(a, val + (Double.isNaN(f) ? "" : "  " + Math.round(f * 100) + "%"), 11, Double.isNaN(x.best) ? Ui.DIM : Ui.LIME, Ui.MONO_B));
                kc.addView(r);
                kc.addView(Ui.progress(a, Double.isNaN(f) ? 0 : (float) f, f >= 1 ? Ui.LIME : Ui.CYAN));
            }
            JSONArray rec = MainActivity.arr(m.training, "recent");
            if (rec.length() > 0) {
                JSONObject l = rec.optJSONObject(0);
                kc.addView(Ui.label(a, "ULTIMO ALLENAMENTO"));
                kc.addView(Ui.barRow(a, Ui.CYAN, l.optString("weekday") + " " + Export.shortDate(l.optString("date")) + "  ·  "
                                + l.optLong("dur_min") + "'" + (l.has("rpe") ? "  ·  RPE " + l.optInt("rpe") : ""),
                        Ui.CYAN, l.optString("name"), Ui.TEXT, l.optJSONArray("records") != null ? "RECORD" : null));
            }
            kc.addView(more(a, "PROGRESSI DELL'ALLENAMENTO ›", 2));
            col.addView(kc, Ui.lp(a, 14));
        }

        if (!m.hs.has && !m.ht.has) {
            col.addView(Ui.empty(a, "Aspetto i dati delle altre app",
                    "Jarvis Focus manda le sessioni da solo. Per gli allenamenti: nel Diario apri Altro › Esporta backup e scegli Jarvis Hub."), Ui.lp(a, 14));
        }

        TextView claude = Ui.button(a, "▶ INVIA IL RIASSUNTO A CLAUDE", Ui.LIME);
        a.click(claude, new Runnable() {
            @Override
            public void run() { TabData.sendToClaude(a); }
        });
        col.addView(claude, Ui.lp(a, 18));
        return col;
    }

    static long sum(long[] v) {
        long t = 0;
        for (long x : v) t += x;
        return t;
    }

    private static View ring(MainActivity a, float frac, String center, String label, int color, String sub) {
        LinearLayout c = Ui.column(a);
        c.setGravity(Gravity.CENTER_HORIZONTAL);
        c.addView(new Charts.Ring(a).set(frac, center, label, color).size(88));
        TextView s = Ui.text(a, sub, 9, Ui.DIM, Ui.MONO);
        s.setGravity(Gravity.CENTER);
        s.setPadding(0, a.dp(6), 0, 0);
        c.addView(s);
        return c;
    }

    private static View liveCard(MainActivity a, JSONObject run) {
        LinearLayout c = Ui.card(a);
        c.setBackground(Ui.box(0x14C6FF00, Ui.LIME, 4, a));
        LinearLayout r = Ui.row(a);
        LinearLayout txt = Ui.column(a);
        TextView h = Ui.text(a, "● IN CORSO" + ("pc".equals(run.optString("device")) ? " SUL PC" : "") + " · " + run.optString("phase", "FOCUS"), 10, Ui.LIME, Ui.MONO_B);
        h.setLetterSpacing(0.12f);
        txt.addView(h);
        String subj = run.optString("subject", "");
        TextView t = Ui.text(a, subj.isEmpty() ? run.optString("title", "Sessione") : subj, 20, Ui.TEXT, Ui.LIGHT);
        t.setPadding(0, a.dp(6), 0, 0);
        txt.addView(t);
        if (!subj.isEmpty()) txt.addView(Ui.note(a, run.optString("title", "")));
        r.addView(txt, Ui.weight(a, 1, 0));
        a.live = Ui.text(a, "--:--", 28, Ui.LIME, Ui.MONO_B);
        r.addView(a.live);
        c.addView(r);
        c.addView(Ui.note(a, "Dati in diretta da Jarvis Focus. Il tempo è quello che manca alla fine della fase."));
        return c;
    }

    private static TextView more(final MainActivity a, String s, final int tab) {
        TextView t = Ui.text(a, s, 10, Ui.CYAN, Ui.MONO_B);
        t.setLetterSpacing(0.08f);
        t.setPadding(0, a.dp(12), 0, 0);
        t.setGravity(Gravity.END);
        a.click(t, new Runnable() {
            @Override
            public void run() { a.switchTab(tab); }
        });
        return t;
    }
}
