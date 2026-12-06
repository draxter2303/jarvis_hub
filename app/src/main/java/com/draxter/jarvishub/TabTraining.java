package com.draxter.jarvishub;

import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Scheda ALLENAMENTO: piano di 12 settimane, frequenza, carico, skill, record, esercizi, storico. */
final class TabTraining {

    private TabTraining() {}

    static View build(final MainActivity a) {
        MainActivity.Model m = a.m;
        History.Training tr = m.ht;
        LinearLayout col = Ui.column(a);
        col.addView(a.header("ALLENAMENTO"));
        TextView title = Ui.text(a, "Allenamento", 34, Ui.TEXT, Ui.THIN);
        title.setPadding(0, a.dp(12), 0, 0);
        col.addView(title);
        col.addView(Ui.note(a, tr.has ? "Dal Diario · " + tr.sessions.size() + " allenamenti · aggiornato " + Ui.when(tr.updatedAt) : "Fonte: Diario allenamenti"));

        if (!tr.has) {
            col.addView(Ui.empty(a, "Nessun allenamento ancora",
                    "Nel Diario apri Altro › Esporta backup (JSON) e scegli Jarvis Hub. Quando il Diario sarà aggiornato, lo farà da solo a fine allenamento."), Ui.lp(a, 18));
            return col;
        }
        long now = m.now;

        // ---- piano di 12 settimane
        if (tr.planWeek > 0) {
            LinearLayout pc = Ui.card(a);
            pc.addView(Ui.header(a, "PIANO DI 12 SETTIMANE"));
            String[] ph = History.phase(tr.planWeek);
            LinearLayout r = Ui.row(a);
            r.addView(Ui.text(a, "Settimana " + Math.min(tr.planWeek, 99), 22, Ui.TEXT, Ui.LIGHT), Ui.weight(a, 1, 0));
            r.addView(Ui.text(a, ph[0].toUpperCase(Locale.ITALIAN), 11, tr.planWeek == 5 || tr.planWeek == 10 ? Ui.AMBER : Ui.LIME, Ui.MONO_B));
            pc.addView(r);
            LinearLayout seg = Ui.row(a);
            seg.setPadding(0, a.dp(12), 0, 0);
            for (int i = 1; i <= 12; i++) {
                View v = new View(a);
                int c = i < tr.planWeek ? Ui.LIME : (i == tr.planWeek ? Ui.CYAN : Ui.INSET);
                if ((i == 5 || i == 10) && i > tr.planWeek) c = 0xFF2A2410;
                v.setBackground(Ui.box(c, i == tr.planWeek ? Ui.CYAN : Ui.LINE, 2, a));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, a.dp(8), 1);
                lp.rightMargin = a.dp(3);
                seg.addView(v, lp);
            }
            pc.addView(seg);
            pc.addView(Ui.note(a, ph[1] + (tr.planWeek > 12 ? "" : "  Le settimane 5 e 10 sono di scarico.")));
            col.addView(pc, Ui.lp(a, 18));
        }

        // ---- questa settimana
        int[] wc = tr.weekCounts(12, now);
        double[] wl = tr.weekLoad(12, now);
        long[] ws = tr.weekSec(12, now);
        LinearLayout g = Ui.row(a);
        g.addView(Ui.stat(a, wc[11] + "/7", "QUESTA SETT.", wc[11] >= 6 ? Ui.LIME : Ui.TEXT), Ui.weight(a, 1, 3));
        g.addView(Ui.stat(a, Fmt.hm(ws[11]), "TEMPO", Ui.TEXT), Ui.weight(a, 1, 3));
        g.addView(Ui.stat(a, String.valueOf(Math.round(wl[11])), "CARICO (AU)", Ui.CYAN), Ui.weight(a, 1, 3));
        col.addView(g, Ui.lp(a, 14));

        String[] wlab = History.weekLabels(History.lastMondays(12, now));
        String[] wtips = new String[12];
        for (int i = 0; i < 12; i++) wtips[i] = "SETT. " + wlab[i];

        LinearLayout fc = Ui.card(a);
        fc.addView(Ui.header(a, "ALLENAMENTI A SETTIMANA"));
        double[] wcd = new double[12];
        for (int i = 0; i < 12; i++) wcd[i] = wc[i];
        fc.addView(new Charts.Bars(a).set(wcd, wlab).goal(6).highlight(11).color(Ui.CYAN).tips(wtips).height(140));
        int tot12 = 0;
        for (int x : wc) tot12 += x;
        fc.addView(Ui.note(a, "Obiettivo 6-7 a settimana. Media delle ultime 4: " + Fmt.num((wc[8] + wc[9] + wc[10] + wc[11]) / 4.0) + " · in 12 settimane: " + tot12 + "."));
        col.addView(fc, Ui.lp(a, 14));

        LinearLayout lc = Ui.card(a);
        lc.addView(Ui.header(a, "CARICO SETTIMANALE"));
        lc.addView(new Charts.Line(a).set(wl, wlab).color(Ui.AMBER).tips(wtips).zeroBased(true).height(140));
        double acute = wl[11], chronic = (wl[7] + wl[8] + wl[9] + wl[10]) / 4.0;
        if (chronic > 0) {
            double r = acute / chronic;
            String zone = r < 0.8 ? "carico basso" : r <= 1.3 ? "zona ottimale" : r <= 1.5 ? "attenzione" : "zona di rischio";
            int zc = r < 0.8 ? Ui.DIM : r <= 1.3 ? Ui.LIME : r <= 1.5 ? Ui.AMBER : Ui.RED;
            lc.addView(Ui.kv(a, "Rapporto acuto:cronico", Fmt.num(r) + " · " + zone, zc));
        }
        lc.addView(Ui.note(a, "Carico = sforzo percepito (RPE) × minuti. Confronta questa settimana con la media delle 4 precedenti: sopra 1,3 il carico sta salendo in fretta."));
        col.addView(lc, Ui.lp(a, 14));

        // ---- skill
        col.addView(Ui.section(a, "SKILL", "record e andamento"));
        for (String[] sk : Derive.SKILLS) col.addView(skillCard(a, tr.exercise(sk[0]), sk[1]), Ui.lp(a, sk == Derive.SKILLS[0] ? 0 : 10));

        // ---- record
        List<String[]> recs = tr.records(10);
        col.addView(Ui.section(a, "RECORD RECENTI", recs.size() > 0 ? String.valueOf(recs.size()) : null));
        LinearLayout rc = Ui.card(a);
        if (recs.isEmpty()) rc.addView(Ui.note(a, "I record compaiono qui appena ne batti uno nel Diario."));
        for (String[] r : recs) {
            rc.addView(Ui.barRow(a, Ui.LIME, MainActivity.dayTip(r[0]), Ui.DIM, r[1], Ui.TEXT, r[2]));
        }
        col.addView(rc);

        // ---- tutti gli esercizi
        final List<History.Exercise> ex = tr.exercises();
        col.addView(Ui.section(a, "ESERCIZI", ex.size() + " con dati"));
        LinearLayout ec = Ui.card(a);
        for (final History.Exercise x : ex) {
            LinearLayout row = Ui.row(a);
            row.setPadding(0, a.dp(8), 0, a.dp(8));
            LinearLayout t = Ui.column(a);
            TextView nm = Ui.text(a, x.name, 14, Ui.TEXT, Ui.LIGHT);
            nm.setSingleLine(true);
            t.addView(nm);
            TextView sub = Ui.text(a, x.n() + (x.n() == 1 ? " sessione" : " sessioni") + "  ·  ultimo " + Fmt.num(x.last) + " " + x.unit, 10, Ui.DIM, Ui.MONO);
            sub.setPadding(0, a.dp(4), 0, 0);
            t.addView(sub);
            row.addView(t, Ui.weight(a, 1, 0));
            int tr2 = x.trend();
            int col2 = tr2 > 0 ? Ui.LIME : tr2 < 0 ? Ui.RED : Ui.CYAN;
            if (x.n() > 1) {
                double[] sv = new double[Math.min(12, x.n())];
                for (int i = 0; i < sv.length; i++) {
                    double v = x.pts.get(x.n() - sv.length + i).v;
                    sv[i] = x.lowerBetter ? -v : v;
                }
                row.addView(new Charts.Spark(a).set(sv, col2));
            }
            TextView best = Ui.text(a, Fmt.num(x.best) + "\n" + x.unit, 12, col2, Ui.MONO_B);
            best.setGravity(android.view.Gravity.END);
            best.setPadding(a.dp(10), 0, 0, 0);
            row.addView(best);
            a.click(row, new Runnable() {
                @Override
                public void run() { exercisePopup(a, x); }
            });
            ec.addView(row);
        }
        ec.addView(Ui.note(a, "Tocca un esercizio per il grafico. Il valore a destra è il migliore: per i carichi è l'1RM stimato (Epley), per la one arm pull-up il minimo di elastico."));
        col.addView(ec);

        // ---- storico per settimana
        col.addView(Ui.section(a, "STORICO", tr.sessions.size() + " allenamenti"));
        List<List<JSONObject>> weeks = new ArrayList<>();
        long curMon = -1;
        for (JSONObject s : tr.sessions) {
            long mon = Derive.monday(Ingest.eventTime(s));
            if (mon != curMon) {
                weeks.add(new ArrayList<JSONObject>());
                curMon = mon;
            }
            weeks.get(weeks.size() - 1).add(s);
        }
        int shownW = Math.min(a.trainingShown, weeks.size());
        for (int wi = 0; wi < shownW; wi++) {
            List<JSONObject> wk = weeks.get(wi);
            long mon = Derive.monday(Ingest.eventTime(wk.get(0)));
            long secW = 0;
            for (JSONObject s : wk) secW += s.optLong("dur", 0L);
            LinearLayout card = Ui.card(a);
            LinearLayout hr = Ui.row(a);
            hr.addView(Ui.text(a, "SETTIMANA " + History.dayLabel(Derive.dayKey(mon), false) + " – " + History.dayLabel(Derive.dayKey(mon + 6 * History.DAY), false),
                    10, Ui.CYAN, Ui.MONO_B), Ui.weight(a, 1, 0));
            hr.addView(Ui.text(a, wk.size() + " · " + Fmt.hm(secW), 10, Ui.DIM, Ui.MONO_B));
            card.addView(hr);
            for (JSONObject s : wk) card.addView(sessionRow(a, s, tr));
            col.addView(card, Ui.lp(a, wi == 0 ? 0 : 10));
        }
        if (shownW < weeks.size()) {
            TextView more = Ui.button(a, "MOSTRA SETTIMANE PRECEDENTI", Ui.CYAN);
            a.click(more, new Runnable() {
                @Override
                public void run() {
                    a.trainingShown += 4;
                    a.rebuild();
                }
            });
            col.addView(more, Ui.lp(a, 10));
        }
        return col;
    }

    private static View skillCard(MainActivity a, History.Exercise x, String name) {
        LinearLayout c = Ui.card(a);
        LinearLayout top = Ui.row(a);
        LinearLayout t = Ui.column(a);
        TextView nm = Ui.text(a, name.toUpperCase(Locale.ITALIAN), 11, Ui.CYAN, Ui.MONO_B);
        nm.setLetterSpacing(0.12f);
        t.addView(nm);
        TextView best = Ui.text(a, Double.isNaN(x.best) ? "—" : Fmt.num(x.best) + " " + x.unit, 26, Double.isNaN(x.best) ? Ui.DIM : Ui.TEXT, Ui.LIGHT);
        best.setPadding(0, a.dp(6), 0, 0);
        t.addView(best);
        top.addView(t, Ui.weight(a, 1, 0));
        if (x.n() > 0) top.addView(Ui.trend(a, x.trend()));
        c.addView(top);
        if (x.n() == 0) {
            c.addView(Ui.note(a, "Nessun dato: registra \"" + x.name + "\" nel Diario."));
            return c;
        }
        c.addView(Ui.note(a, "record " + (x.bestDate == null ? "" : MainActivity.dayTip(x.bestDate)) + "  ·  ultimo " + Fmt.num(x.last) + " " + x.unit + "  ·  " + x.n() + " sessioni"));
        double f = x.goalFrac();
        if (!Double.isNaN(f)) {
            LinearLayout gr = Ui.row(a);
            gr.setPadding(0, a.dp(10), 0, 0);
            gr.addView(Ui.text(a, "OBIETTIVO " + Fmt.num(x.goal) + " " + x.unit, 10, Ui.AMBER, Ui.MONO_B), Ui.weight(a, 1, 0));
            gr.addView(Ui.text(a, Math.round(f * 100) + "%", 10, f >= 1 ? Ui.LIME : Ui.TEXT, Ui.MONO_B));
            c.addView(gr);
            c.addView(Ui.progress(a, (float) f, f >= 1 ? Ui.LIME : Ui.CYAN));
        }
        if (x.n() >= 2) c.addView(chart(a, x, 20, 130), Ui.lp(a, 8));
        return c;
    }

    static View chart(MainActivity a, History.Exercise x, int max, int heightDp) {
        int n = Math.min(max, x.n());
        double[] v = new double[n];
        String[] lab = new String[n], tips = new String[n];
        for (int i = 0; i < n; i++) {
            History.Point p = x.pts.get(x.n() - n + i);
            v[i] = p.v;
            lab[i] = History.dayLabel(p.label, false);
            tips[i] = MainActivity.dayTip(p.label);
        }
        final String unit = x.unit;
        Charts.Line l = new Charts.Line(a).set(v, lab).tips(tips).height(heightDp).color(x.lowerBetter ? Ui.AMBER : Ui.LIME)
                .fmt(new Charts.Fmt() {
                    @Override
                    public String f(double val) { return Fmt.num(val) + (unit.length() <= 3 ? unit : ""); }
                });
        if (!Double.isNaN(x.goal) && (x.goal > 0 || x.lowerBetter)) l.goal(x.goal);
        return l;
    }

    private static void exercisePopup(MainActivity a, History.Exercise x) {
        Ui.Hud hud = new Ui.Hud(a, "ESERCIZIO // " + x.n() + " SESSIONI", x.name, Ui.CYAN);
        hud.line("Migliore: " + Fmt.num(x.best) + " " + x.unit + (x.bestDate != null ? " (" + MainActivity.dayTip(x.bestDate) + ")" : ""));
        hud.line("Primo: " + Fmt.num(x.first) + " · ultimo: " + Fmt.num(x.last) + " " + x.unit);
        if (x.n() >= 2) hud.view(chart(a, x, 40, 170));
        int t = x.trend();
        hud.line(t > 0 ? "In crescita nelle ultime sessioni." : t < 0 ? "In calo nelle ultime sessioni: controlla recupero e sonno." : "Stabile nelle ultime sessioni.");
        hud.button("CHIUDI", Ui.DIM, null).show();
    }

    private static View sessionRow(final MainActivity a, JSONObject s, History.Training tr) {
        final LinearLayout box = Ui.column(a);
        JSONObject b;
        try {
            b = Derive.brief(s, tr.lib);
        } catch (Exception e) {
            return box;
        }
        String top = b.optString("weekday") + " " + Export.shortDate(b.optString("date")) + "  ·  " + b.optLong("dur_min") + "'"
                + (b.has("rpe") ? "  ·  RPE " + b.optInt("rpe") : "") + "  ·  " + b.optInt("sets") + " serie";
        final LinearLayout row = Ui.barRow(a, b.optJSONArray("records") != null ? Ui.LIME : Ui.CYAN, top, Ui.DIM, b.optString("name"), Ui.TEXT,
                b.optJSONArray("records") != null ? "RECORD ›" : "›");
        box.addView(row);
        final LinearLayout det = Ui.column(a);
        det.setPadding(a.dp(15), 0, 0, a.dp(6));
        det.setVisibility(View.GONE);
        org.json.JSONArray exs = b.optJSONArray("exercises");
        if (exs != null) for (int i = 0; i < exs.length(); i++) {
            JSONObject x = exs.optJSONObject(i);
            TextView l = Ui.text(a, "› " + x.optString("exercise") + ": " + x.optString("sets"), 12, Ui.DIM, Ui.MONO);
            l.setLineSpacing(0, 1.15f);
            l.setPadding(0, a.dp(3), 0, 0);
            det.addView(l);
        }
        if (b.optJSONArray("records") != null) {
            TextView pr = Ui.text(a, "RECORD: " + Export.join(b.optJSONArray("records")), 11, Ui.LIME, Ui.MONO_B);
            pr.setPadding(0, a.dp(6), 0, 0);
            det.addView(pr);
        }
        if (b.has("note")) det.addView(Ui.note(a, "Note: " + b.optString("note")));
        box.addView(det);
        a.click(row, new Runnable() {
            @Override
            public void run() { det.setVisibility(det.getVisibility() == View.GONE ? View.VISIBLE : View.GONE); }
        });
        return box;
    }
}
