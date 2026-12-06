package com.draxter.jarvishub;

import android.Manifest;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Scheda PIANO: settimana giorno per giorno, pianificato contro fatto, tempo per tipo, settimana prossima. */
final class TabPlan {

    private TabPlan() {}

    static View build(final MainActivity a) {
        MainActivity.Model m = a.m;
        LinearLayout col = Ui.column(a);
        col.addView(a.header("PIANO"));
        TextView title = Ui.text(a, "Piano", 34, Ui.TEXT, Ui.THIN);
        title.setPadding(0, a.dp(12), 0, 0);
        col.addView(title);
        String from = m.plan.optString("from", "none");
        col.addView(Ui.note(a, from.equals("plan") ? "Dall'app di pianificazione" : from.equals("calendar")
                ? "Da Google Calendar · " + (new HubStore(a).calendarAll() ? "tutti gli eventi" : "solo eventi Jarvis") : "Nessuna fonte"));

        final List<History.DayPlan> week = m.week;
        if (week == null || from.equals("none")) {
            if (!PlanReader.hasPermission(a)) {
                LinearLayout c = Ui.empty(a, "Serve il calendario", "Jarvis Hub legge il piano della settimana (eventi [Jarvis Routine]) da Google Calendar sul telefono.");
                TextView b = Ui.button(a, "CONCEDI IL CALENDARIO", Ui.LIME);
                a.click(b, new Runnable() {
                    @Override
                    public void run() { a.requestPermissions(new String[]{Manifest.permission.READ_CALENDAR}, MainActivity.REQ_PERM); }
                });
                c.addView(b, Ui.lp(a, 14));
                col.addView(c, Ui.lp(a, 18));
            } else {
                col.addView(Ui.empty(a, "Settimana vuota", "Nessun evento in calendario questa settimana."), Ui.lp(a, 18));
            }
            return col;
        }

        // ---- striscia dei giorni (selezionabile)
        int sel = a.planDay;
        if (sel < 0 || sel >= week.size()) {
            sel = 0;
            for (int i = 0; i < week.size(); i++) if (week.get(i).today) sel = i;
        }
        LinearLayout strip = Ui.row(a);
        for (int i = 0; i < week.size(); i++) {
            final int idx = i;
            History.DayPlan d = week.get(i);
            boolean on = i == sel;
            LinearLayout c = Ui.column(a);
            c.setGravity(Gravity.CENTER_HORIZONTAL);
            c.setPadding(0, a.dp(8), 0, a.dp(8));
            c.setBackground(Ui.box(on ? 0x1AC6FF00 : Ui.INSET, on ? Ui.LIME : (d.today ? Ui.CYAN : Ui.LINE), 3, a));
            c.addView(Ui.text(a, d.weekday, 10, on ? Ui.LIME : (d.today ? Ui.CYAN : Ui.DIM), Ui.MONO_B));
            TextView dd = Ui.text(a, History.dayLabel(d.date, false).split("/")[0], 17, on ? Ui.TEXT : Ui.DIM, Ui.LIGHT);
            dd.setPadding(0, a.dp(4), 0, a.dp(4));
            c.addView(dd);
            LinearLayout dots = Ui.row(a);
            dots.setGravity(Gravity.CENTER);
            for (int k = 0; k < d.items.size() && k < 4; k++) {
                View dot = new View(a);
                int tc = MainActivity.tagColor(d.items.get(k).optString("tag", "altro"));
                dot.setBackground(Ui.box(tc, tc, 3, a));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(a.dp(4), a.dp(4));
                lp.leftMargin = a.dp(1);
                lp.rightMargin = a.dp(1);
                dots.addView(dot, lp);
            }
            c.addView(dots, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, a.dp(6)));
            a.click(c, new Runnable() {
                @Override
                public void run() {
                    a.planDay = idx;
                    a.rebuild();
                }
            });
            strip.addView(c, Ui.weight(a, 1, 2));
        }
        col.addView(strip, Ui.lp(a, 16));

        // ---- giorno selezionato
        History.DayPlan d = week.get(sel);
        LinearLayout dc = Ui.card(a);
        long dt = Derive.parseDay(d.date);
        dc.addView(Ui.header(a, new SimpleDateFormat("EEEE d MMMM", Locale.ITALIAN).format(new Date(dt)).toUpperCase(Locale.ITALIAN) + (d.today ? " · OGGI" : "")));
        if (d.items.isEmpty()) dc.addView(Ui.note(a, "Nessun impegno."));
        long now = m.now;
        for (JSONObject it : d.items) {
            long s = it.optLong("start_ms", 0), e = it.optLong("end_ms", 0);
            boolean past = e > 0 && now >= e, liveNow = s > 0 && now >= s && now < e;
            String tag = it.optString("tag", "altro");
            int tc = MainActivity.tagColor(tag);
            String time = it.optBoolean("all_day") ? "TUTTO IL GIORNO" : it.optString("start") + "–" + it.optString("end");
            long dur = History.duration(it);
            dc.addView(Ui.barRow(a, liveNow ? Ui.LIME : (past ? Ui.LINE : tc), time + (dur > 0 ? "  ·  " + Fmt.hm(dur) : ""), past ? Ui.DIM : tc,
                    it.optString("title"), past ? Ui.DIM : Ui.TEXT, liveNow ? "IN CORSO" : (past ? "✓" : MainActivity.tagName(tag).toUpperCase(Locale.ITALIAN))));
        }
        if (d.plannedStudySec > 0 || d.doneStudySec > 0) {
            dc.addView(Ui.divider(a));
            dc.addView(Ui.kv(a, "Studio pianificato", Fmt.hm(d.plannedStudySec), Ui.TEXT));
            dc.addView(Ui.kv(a, "Studio fatto (Focus)", Fmt.hm(d.doneStudySec), d.doneStudySec >= d.plannedStudySec && d.plannedStudySec > 0 ? Ui.LIME : Ui.CYAN));
        }
        if (d.plannedTraining > 0 || d.doneTraining > 0)
            dc.addView(Ui.kv(a, "Allenamento", d.doneTraining > 0 ? "fatto ✓" : (d.past ? "saltato" : "in programma"), d.doneTraining > 0 ? Ui.LIME : (d.past ? Ui.RED : Ui.DIM)));
        col.addView(dc, Ui.lp(a, 12));

        // ---- pianificato contro fatto
        LinearLayout pc = Ui.card(a);
        pc.addView(Ui.header(a, "PIANIFICATO VS FATTO · STUDIO"));
        double[] done = new double[7], plan = new double[7];
        String[] lab = new String[7], tips = new String[7];
        long pTot = 0, dTot = 0, pSoFar = 0;
        int tPlan = 0, tDone = 0, today = 6;
        for (int i = 0; i < week.size() && i < 7; i++) {
            History.DayPlan x = week.get(i);
            done[i] = x.doneStudySec / 60.0;
            plan[i] = x.plannedStudySec / 60.0;
            lab[i] = x.weekday;
            tips[i] = MainActivity.dayTip(x.date);
            pTot += x.plannedStudySec;
            dTot += x.doneStudySec;
            if (x.past || x.today) pSoFar += x.plannedStudySec;
            tPlan += x.plannedTraining;
            tDone += Math.min(1, x.doneTraining);
            if (x.today) today = i;
        }
        pc.addView(new Charts.Bars(a).set(done, lab).ghost(plan).highlight(today).fmt(Charts.MINUTES).tips(tips).height(150).dimUnderGoal(false));
        pc.addView(Ui.note(a, "Barre piene: studio fatto con Jarvis Focus. Contorno tratteggiato: studio in calendario. Tocca un giorno per i numeri."));
        LinearLayout r = Ui.row(a);
        r.addView(Ui.stat(a, Fmt.hm(dTot), "FATTO", Ui.LIME), Ui.weight(a, 1, 3));
        r.addView(Ui.stat(a, Fmt.hm(pTot), "PIANIFICATO", Ui.TEXT), Ui.weight(a, 1, 3));
        r.addView(Ui.stat(a, pSoFar > 0 ? Math.round(dTot * 100.0 / pSoFar) + "%" : "—", "DEL PREVISTO", pSoFar > 0 && dTot >= pSoFar ? Ui.LIME : Ui.AMBER), Ui.weight(a, 1, 3));
        pc.addView(r, Ui.lp(a, 12));
        pc.addView(Ui.note(a, "La percentuale confronta lo studio fatto con quello pianificato fino a oggi."));

        // allenamenti: una casella per giorno
        pc.addView(Ui.label(a, "ALLENAMENTI · " + tDone + " FATTI SU " + tPlan + " IN PROGRAMMA"));
        LinearLayout tr = Ui.row(a);
        for (int i = 0; i < week.size() && i < 7; i++) {
            History.DayPlan x = week.get(i);
            String sym;
            int c;
            if (x.doneTraining > 0) { sym = "✓"; c = Ui.LIME; }
            else if (x.plannedTraining > 0 && x.past) { sym = "✕"; c = Ui.RED; }
            else if (x.plannedTraining > 0) { sym = "○"; c = Ui.CYAN; }
            else { sym = "·"; c = Ui.DIM; }
            LinearLayout cell = Ui.column(a);
            cell.setGravity(Gravity.CENTER_HORIZONTAL);
            cell.setPadding(0, a.dp(6), 0, a.dp(6));
            cell.setBackground(Ui.box(Ui.INSET, x.today ? Ui.CYAN : Ui.LINE, 3, a));
            cell.addView(Ui.text(a, sym, 15, c, Ui.MONO_B));
            TextView wl = Ui.text(a, x.weekday, 9, Ui.DIM, Ui.MONO);
            wl.setPadding(0, a.dp(4), 0, 0);
            cell.addView(wl);
            tr.addView(cell, Ui.weight(a, 1, 2));
        }
        pc.addView(tr);
        col.addView(pc, Ui.lp(a, 14));

        // ---- tempo per tipo
        Map<String, Long> tags = new LinkedHashMap<>();
        for (String t : new String[]{"studio", "allenamento", "routine", "altro"}) tags.put(t, 0L);
        long tagTot = 0;
        for (History.DayPlan x : week) for (Map.Entry<String, Long> e : x.tagSec.entrySet()) {
            Long cur = tags.get(e.getKey());
            tags.put(e.getKey(), (cur == null ? 0L : cur) + e.getValue());
            tagTot += e.getValue();
        }
        if (tagTot > 0) {
            LinearLayout tc = Ui.card(a);
            tc.addView(Ui.header(a, "LA SETTIMANA IN ORE"));
            double[] parts = new double[tags.size()];
            int[] cols = new int[tags.size()];
            int i = 0;
            for (Map.Entry<String, Long> e : tags.entrySet()) {
                parts[i] = e.getValue();
                cols[i] = MainActivity.tagColor(e.getKey());
                i++;
            }
            tc.addView(new Charts.Stack(a).set(parts, cols));
            View sp = new View(a);
            tc.addView(sp, new LinearLayout.LayoutParams(1, a.dp(8)));
            for (Map.Entry<String, Long> e : tags.entrySet()) {
                if (e.getValue() <= 0) continue;
                tc.addView(Ui.legend(a, MainActivity.tagColor(e.getKey()), MainActivity.tagName(e.getKey()), Fmt.hm(e.getValue()),
                        Math.round(e.getValue() * 100.0 / tagTot) + "%"));
            }
            col.addView(tc, Ui.lp(a, 14));
        }

        // ---- settimana prossima
        JSONArray next = MainActivity.arr(m.plan, "next_week");
        if (next.length() > 0) {
            col.addView(Ui.section(a, "SETTIMANA PROSSIMA", null));
            LinearLayout nc = Ui.card(a);
            for (int i = 0; i < next.length() && i < 7; i++) {
                JSONObject day = next.optJSONObject(i);
                JSONArray its = day.optJSONArray("items");
                StringBuilder b = new StringBuilder();
                if (its != null) for (int k = 0; k < its.length(); k++) {
                    JSONObject it = its.optJSONObject(k);
                    if (b.length() > 0) b.append(" · ");
                    String st = it.optString("start", "");
                    b.append(st.isEmpty() ? "" : st + " ").append(it.optString("title"));
                }
                nc.addView(Ui.barRow(a, its == null || its.length() == 0 ? Ui.LINE : Ui.CYAN, day.optString("weekday") + " " + Export.shortDate(day.optString("date")),
                        Ui.DIM, b.length() == 0 ? "—" : b.toString(), Ui.TEXT, null));
            }
            col.addView(nc);
        }

        LinearLayout opt = Ui.row(a);
        final HubStore store = new HubStore(a);
        TextView t = Ui.chip(a, store.calendarAll() ? "MOSTRA SOLO EVENTI JARVIS" : "MOSTRA TUTTI GLI EVENTI", Ui.DIM);
        a.click(t, new Runnable() {
            @Override
            public void run() {
                store.setCalendarAll(!store.calendarAll());
                a.refresh();
            }
        });
        opt.addView(t, Ui.weight(a, 1, 0));
        col.addView(opt, Ui.lp(a, 16));
        return col;
    }
}
