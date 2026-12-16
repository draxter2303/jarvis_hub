package com.draxter.jarvishub;

import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Scheda STUDIO: totali, grafico giornaliero, settimane, calendario, materie, uscite, storico sessioni. */
final class TabStudy {

    private TabStudy() {}

    static final int[] RANGES = {7, 30, 90};

    static View build(final MainActivity a) {
        MainActivity.Model m = a.m;
        History.Study st = m.hs;
        LinearLayout col = Ui.column(a);
        col.addView(a.header("STUDIO"));
        TextView title = Ui.text(a, "Studio", 34, Ui.TEXT, Ui.THIN);
        title.setPadding(0, a.dp(12), 0, 0);
        col.addView(title);
        boolean both = "telefono+pc".equals(m.study.optString("devices"));
        col.addView(Ui.note(a, st.has ? "Da Jarvis Focus" + (both ? " (telefono e PC)" : "") + " · aggiornato " + Ui.when(st.updatedAt) : "Fonte: Jarvis Focus e Jarvis Focus PC"));

        if (m.archive.optBoolean("has_data")) col.addView(archiveCard(a, m.archive), Ui.lp(a, 16));
        col.addView(programCard(a), Ui.lp(a, 14));

        if (!st.has) {
            col.addView(Ui.empty(a, "Nessuna sessione ancora",
                    "Fai una sessione con Jarvis Focus sul telefono o con Jarvis Focus PC: arriva qui da sola, con ore per materia e uscite."), Ui.lp(a, 18));
            return col;
        }

        final int n = RANGES[Math.max(0, Math.min(2, a.studyRange))];
        col.addView(Ui.segmented(a, new String[]{"7 GIORNI", "30 GIORNI", "90 GIORNI"}, a.studyRange, new Ui.OnPick() {
            @Override
            public void pick(int i) {
                a.studyRange = i;
                a.rebuild();
            }
        }), Ui.lp(a, 16));

        long now = m.now;
        long[] days = st.lastDays(n, now);
        String[] keys = History.lastDayKeys(n, now);
        long total = TabToday.sum(days);
        int active = st.activeDays(n, now);
        int goalDays = st.goalDays(n, now);
        Object[] best = st.bestDay(n, now);

        // ---- numeri del periodo
        LinearLayout g1 = Ui.row(a);
        g1.addView(Ui.stat(a, Fmt.hm(total), "TOTALE " + n + "G", Ui.LIME), Ui.weight(a, 1, 3));
        g1.addView(Ui.stat(a, Fmt.hm(total / n), "MEDIA AL GIORNO", Ui.TEXT), Ui.weight(a, 1, 3));
        col.addView(g1, Ui.lp(a, 12));
        LinearLayout g2 = Ui.row(a);
        g2.addView(Ui.stat(a, goalDays + "/" + n, "GIORNI A OBIETTIVO", goalDays > 0 ? Ui.LIME : Ui.DIM), Ui.weight(a, 1, 3));
        g2.addView(Ui.stat(a, best == null ? "—" : Fmt.hm((Long) best[1]),
                best == null ? "GIORNO MIGLIORE" : "MIGLIORE · " + MainActivity.dayTip((String) best[0]), Ui.CYAN), Ui.weight(a, 1, 3));
        col.addView(g2, Ui.lp(a, 6));
        LinearLayout g3 = Ui.row(a);
        g3.addView(Ui.stat(a, st.streak(now) + " gg", "SERIE ATTUALE", Ui.AMBER), Ui.weight(a, 1, 3));
        g3.addView(Ui.stat(a, st.bestStreak() + " gg", "SERIE RECORD", Ui.TEXT), Ui.weight(a, 1, 3));
        col.addView(g3, Ui.lp(a, 6));

        // ---- grafico giorno per giorno
        LinearLayout c1 = Ui.card(a);
        c1.addView(Ui.header(a, "ORE AL GIORNO"));
        double[] mins = new double[n];
        String[] labels = new String[n], tips = new String[n];
        for (int i = 0; i < n; i++) {
            mins[i] = days[i] / 60.0;
            labels[i] = History.dayLabel(keys[i], n <= 7);
            tips[i] = MainActivity.dayTip(keys[i]);
        }
        c1.addView(new Charts.Bars(a).set(mins, labels).goal(st.goalMin).highlight(n - 1).fmt(Charts.MINUTES).tips(tips).height(170));
        c1.addView(Ui.note(a, "Tocca una barra per il valore. Le barre piene hanno raggiunto l'obiettivo di " + Fmt.hm(st.goalMin * 60L) + "; " + active + " giorni su " + n + " con almeno 25 minuti."));
        col.addView(c1, Ui.lp(a, 14));

        // ---- settimane
        LinearLayout c2 = Ui.card(a);
        c2.addView(Ui.header(a, "ULTIME 12 SETTIMANE"));
        long[] w = st.weeks(12, now);
        long[] mons = History.lastMondays(12, now);
        double[] wm = new double[12];
        String[] wl = History.weekLabels(mons), wt = new String[12];
        for (int i = 0; i < 12; i++) {
            wm[i] = w[i] / 60.0;
            wt[i] = "SETT. " + wl[i];
        }
        c2.addView(new Charts.Line(a).set(wm, wl).color(Ui.CYAN).fmt(Charts.MINUTES).tips(wt).zeroBased(true).height(150));
        long prev = w[10], cur = w[11];
        String cmp = prev > 0 ? (cur >= prev ? "+" : "−") + Math.round(Math.abs(cur - prev) * 100.0 / prev) + "% rispetto alla settimana scorsa" : "prima settimana con dati";
        c2.addView(Ui.kv(a, "Questa settimana", Fmt.hm(cur), Ui.LIME));
        c2.addView(Ui.kv(a, "Settimana scorsa", Fmt.hm(prev), Ui.TEXT));
        c2.addView(Ui.note(a, cmp + ". Le etichette sono i lunedì."));
        col.addView(c2, Ui.lp(a, 14));

        // ---- calendario
        LinearLayout c3 = Ui.card(a);
        c3.addView(Ui.header(a, "CALENDARIO · 18 SETTIMANE"));
        int hd = 7 * 18 - (7 - dowIndex(now) - 1);
        c3.addView(new Charts.Heat(a).set(st.lastDays(hd, now), History.lastDayKeys(hd, now), st.goalMin * 60L));
        LinearLayout lg = Ui.row(a);
        lg.addView(Ui.text(a, "meno  ", 9, Ui.DIM, Ui.MONO));
        int[] shades = {Ui.INSET, Charts.alpha(Ui.LIME, 70), Charts.alpha(Ui.LIME, 140), Charts.alpha(Ui.LIME, 210), Ui.LIME};
        for (int s : shades) {
            View v = new View(a);
            v.setBackground(Ui.box(s, s, 2, a));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(a.dp(10), a.dp(10));
            lp.rightMargin = a.dp(3);
            lg.addView(v, lp);
        }
        lg.addView(Ui.text(a, " obiettivo", 9, Ui.DIM, Ui.MONO));
        c3.addView(lg);
        col.addView(c3, Ui.lp(a, 14));

        // ---- materie
        List<Map.Entry<String, Long>> subj = st.subjects(n, now);
        LinearLayout c4 = Ui.card(a);
        c4.addView(Ui.header(a, "MATERIE · " + n + " GIORNI"));
        if (subj.isEmpty()) c4.addView(Ui.note(a, "Nessuna materia nel periodo."));
        else {
            double[] parts = new double[subj.size()];
            int[] cols = new int[subj.size()];
            for (int i = 0; i < subj.size(); i++) {
                parts[i] = subj.get(i).getValue();
                cols[i] = Charts.PALETTE[i % Charts.PALETTE.length];
            }
            c4.addView(new Charts.Stack(a).set(parts, cols));
            View sp = new View(a);
            c4.addView(sp, new LinearLayout.LayoutParams(1, a.dp(8)));
            for (int i = 0; i < subj.size(); i++) {
                long v = subj.get(i).getValue();
                c4.addView(Ui.legend(a, cols[i], subj.get(i).getKey(), Fmt.hm(v), total > 0 ? Math.round(v * 100.0 / total) + "%" : ""));
            }
        }
        col.addView(c4, Ui.lp(a, 14));

        // ---- concentrazione: uscite dall'app
        LinearLayout c5 = Ui.card(a);
        c5.addView(Ui.header(a, "CONCENTRAZIONE"));
        int distr = st.distractions(n, now), sess = st.sessionsIn(n, now);
        LinearLayout r5 = Ui.row(a);
        r5.addView(Ui.stat(a, String.valueOf(sess), "SESSIONI COMPLETE", Ui.LIME), Ui.weight(a, 1, 3));
        r5.addView(Ui.stat(a, String.valueOf(distr), "USCITE DALL'APP", distr == 0 ? Ui.LIME : Ui.AMBER), Ui.weight(a, 1, 3));
        r5.addView(Ui.stat(a, sess > 0 ? Fmt.num(distr / (double) sess) : "—", "USCITE/SESSIONE", Ui.TEXT), Ui.weight(a, 1, 3));
        c5.addView(r5);
        double[] dd = new double[n];
        for (int i = 0; i < n; i++) {
            Integer v = st.dayDistr.get(keys[i]);
            dd[i] = v == null ? 0 : v;
        }
        c5.addView(Ui.label(a, "USCITE AL GIORNO"));
        c5.addView(new Charts.Bars(a).set(dd, labels).color(Ui.AMBER).tips(tips).highlight(n - 1).height(90).dimUnderGoal(false));
        col.addView(c5, Ui.lp(a, 14));

        // ---- storico sessioni
        col.addView(Ui.section(a, "STORICO SESSIONI", st.sessions.size() + " in tutto"));
        if (st.sessions.isEmpty()) {
            col.addView(Ui.note(a, "Le singole sessioni compaiono qui da quando Jarvis Focus 1.1 le manda all'hub."));
        } else {
            LinearLayout list = Ui.card(a);
            String lastDay = null;
            SimpleDateFormat hm = new SimpleDateFormat("HH:mm", Locale.ITALIAN);
            int shown = Math.min(a.sessionsShown, st.sessions.size());
            for (int i = 0; i < shown; i++) {
                JSONObject e = st.sessions.get(i);
                long t = Ingest.eventTime(e);
                String day = Derive.dayKey(t);
                if (!day.equals(lastDay)) {
                    TextView dh = Ui.text(a, new SimpleDateFormat("EEEE d MMMM", Locale.ITALIAN).format(new Date(t)).toUpperCase(Locale.ITALIAN)
                            + "  ·  " + Fmt.hm(st.sec(day)), 10, Ui.CYAN, Ui.MONO_B);
                    dh.setLetterSpacing(0.1f);
                    dh.setPadding(0, a.dp(lastDay == null ? 0 : 14), 0, a.dp(2));
                    list.addView(dh);
                    lastDay = day;
                }
                boolean ok = e.optBoolean("completed", true);
                int distrE = e.optInt("distractions", 0);
                long end = e.optLong("end", 0);
                String time = hm.format(new Date(t)) + (end > t ? "–" + hm.format(new Date(end)) : "");
                String subjE = e.optString("subject", "");
                list.addView(Ui.barRow(a, ok ? Ui.LIME : Ui.AMBER,
                        time + "  ·  " + Fmt.hm(e.optLong("focus_sec", 0)) + " di focus" + (distrE > 0 ? "  ·  " + distrE + " uscite" : ""),
                        Ui.DIM, (subjE.isEmpty() ? "" : subjE + " · ") + e.optString("title", "Sessione"), Ui.TEXT, ok ? "✓" : "INTERROTTA"));
            }
            col.addView(list);
            if (shown < st.sessions.size()) {
                TextView more = Ui.button(a, "MOSTRA ALTRE " + Math.min(20, st.sessions.size() - shown), Ui.CYAN);
                a.click(more, new Runnable() {
                    @Override
                    public void run() {
                        a.sessionsShown += 20;
                        a.rebuild();
                    }
                });
                col.addView(more, Ui.lp(a, 10));
            }
        }
        return col;
    }

    /** 0 = lunedì … 6 = domenica. */
    static int dowIndex(long ms) {
        java.util.Calendar c = java.util.Calendar.getInstance();
        c.setTimeInMillis(ms);
        return (c.get(java.util.Calendar.DAY_OF_WEEK) + 5) % 7;
    }

    /** Capitoli fatti del programma del secondo appello (per il widget e per i progressi). */
    static View programCard(final MainActivity a) {
        LinearLayout c = Ui.card(a);
        c.addView(Ui.header(a, "PROGRAMMA · SECONDO APPELLO"));
        JSONObject p;
        try {
            p = Widget.program(a.store);
        } catch (Exception e) {
            c.addView(Ui.note(a, "Programma non disponibile."));
            return c;
        }
        final boolean link = Widget.fromStudioLink(a.store);
        LinearLayout top = Ui.row(a);
        top.addView(Ui.text(a, p.optInt("done") + "/" + p.optInt("total") + " capitoli", 22, Ui.TEXT, Ui.LIGHT), Ui.weight(a, 1, 0));
        top.addView(Ui.text(a, p.optInt("pct") + "%", 16, Ui.LIME, Ui.MONO_B));
        c.addView(top);
        c.addView(Ui.progress(a, p.optInt("pct") / 100f, Ui.LIME));
        JSONArray subs = p.optJSONArray("subjects");
        if (subs != null) for (int i = 0; i < subs.length(); i++) {
            final JSONObject s = subs.optJSONObject(i);
            final int done = s.optInt("done"), tot = s.optInt("total");
            int col = Charts.PALETTE[(i + 1) % Charts.PALETTE.length];
            LinearLayout r = Ui.row(a);
            r.setPadding(0, a.dp(14), 0, 0);
            LinearLayout t = Ui.column(a);
            t.addView(Ui.text(a, s.optString("name"), 15, Ui.TEXT, Ui.LIGHT));
            TextView n = Ui.text(a, done + " / " + tot + "  ·  " + (tot > 0 ? Math.round(done * 100.0 / tot) : 0) + "%", 11, col, Ui.MONO_B);
            n.setPadding(0, a.dp(4), 0, 0);
            t.addView(n);
            r.addView(t, Ui.weight(a, 1, 0));
            if (!link) {
                TextView minus = Ui.chip(a, "−1", Ui.DIM);
                a.click(minus, new Runnable() {
                    @Override
                    public void run() { setProgram(a, s.optString("name"), done - 1, tot); }
                });
                TextView plus = Ui.chip(a, "+1", Ui.LIME);
                a.click(plus, new Runnable() {
                    @Override
                    public void run() { setProgram(a, s.optString("name"), done + 1, tot); }
                });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(a.dp(52), LinearLayout.LayoutParams.WRAP_CONTENT);
                r.addView(minus, lp);
                LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(a.dp(52), LinearLayout.LayoutParams.WRAP_CONTENT);
                lp2.leftMargin = a.dp(6);
                r.addView(plus, lp2);
            }
            c.addView(r);
            c.addView(Ui.progress(a, tot > 0 ? done / (float) tot : 0, col));
        }
        c.addView(Ui.note(a, link ? "Capitoli mandati da Jarvis Studio Link sul PC."
                : (p.optBoolean("has_data") ? "Segna +1 quando finisci un capitolo. Lo vede anche il widget di Claude."
                : "Segna +1 quando finisci un capitolo: il conteggio va nel widget di Claude.")));
        return c;
    }

    private static void setProgram(MainActivity a, String name, int done, int tot) {
        if (done < 0 || done > tot) return;
        a.store.setProgramDone(name, done);
        Export.scheduleWrite(a);
        a.rebuild();
    }

    /** Progressi del sistema di studio in Claude Code (mandati da Jarvis Studio Link sul PC). */
    static View archiveCard(MainActivity a, JSONObject ar) {
        LinearLayout c = Ui.card(a);
        c.addView(Ui.header(a, "SISTEMA DI STUDIO · CLAUDE CODE"));
        JSONObject tot = ar.optJSONObject("totals");
        if (tot != null) {
            LinearLayout g = Ui.row(a);
            g.addView(Ui.stat(a, String.valueOf(tot.optInt("questions")), "DOMANDE", Ui.TEXT), Ui.weight(a, 1, 3));
            int pct = tot.optInt("pct_correct");
            g.addView(Ui.stat(a, pct + "%", "CORRETTE", pct >= 70 ? Ui.LIME : pct >= 50 ? Ui.AMBER : Ui.RED), Ui.weight(a, 1, 3));
            g.addView(Ui.stat(a, String.valueOf(ar.optInt("due_count")), "DA RIPASSARE", ar.optInt("due_count") > 0 ? Ui.AMBER : Ui.DIM), Ui.weight(a, 1, 3));
            c.addView(g, Ui.lp(a, 8));
        }
        JSONArray ex = ar.optJSONArray("exams");
        if (ex != null) for (int i = 0; i < ex.length(); i++) {
            JSONObject e = ex.optJSONObject(i);
            if (e == null) continue;
            String when = e.optBoolean("exam_passed") ? "APPELLO PASSATO" : e.has("days_left") ? "APPELLO TRA " + e.optInt("days_left") + " GG" : "";
            int pct = e.optInt("pct_correct");
            c.addView(Ui.barRow(a, e.optBoolean("exam_passed") ? Ui.AMBER : Ui.CYAN,
                    e.optInt("questions") + " DOMANDE · " + e.optInt("topics_asked") + "/" + e.optInt("topics_total") + " ARGOMENTI",
                    Ui.DIM, e.optString("name"), Ui.TEXT, (when.isEmpty() ? "" : when + " · ") + pct + "%"));
        }
        JSONArray due = ar.optJSONArray("due");
        if (due != null && due.length() > 0) {
            c.addView(Ui.label(a, "DA RIPASSARE"), Ui.lp(a, 10));
            for (int i = 0; i < due.length(); i++) {
                JSONObject d = due.optJSONObject(i);
                if (d == null) continue;
                c.addView(Ui.kv(a, d.optString("exam_name") + " · " + d.optString("code") + " " + d.optString("title"),
                        d.optString("next_review"), Ui.AMBER));
            }
        }
        c.addView(Ui.note(a, "Da Jarvis Studio Link sul PC · aggiornato " + Ui.when(ar.optLong("updated_at"))));
        return c;
    }
}
