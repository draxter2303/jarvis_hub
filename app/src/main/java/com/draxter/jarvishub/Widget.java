package com.draxter.jarvishub;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Il file leggero per il widget Android di Claude: "jarvis.widget/1" (al massimo 4 KB).
 * Contiene solo esame, studio di oggi e della settimana, capitoli del programma e giorni di fila.
 */
public final class Widget {

    private Widget() {}

    public static final String SCHEMA = "jarvis.widget/1";
    public static final String FILE = "jarvis_widget.json";
    public static final String MIME = "text/plain";
    public static final int MAX_BYTES = 4096;

    /** Programma del secondo appello: materia e numero di capitoli. */
    public static final String[][] PROGRAM = {{"Biologia", "42"}, {"Fisica", "27"}, {"Chimica", "29"}};

    public static JSONObject build(HubStore store, long now) throws JSONException {
        JSONObject out = new JSONObject();
        out.put("schema", SCHEMA);
        out.put("generated_at", Export.iso(now));
        out.put("generated_at_ms", now);
        out.put("exam", exam(store, now));

        JSONObject st = Derive.study(store);
        int goal = st.optInt("goal_min", 300);
        long todaySec = st.optLong("today_sec", 0L);
        JSONObject today = new JSONObject();
        today.put("sec", todaySec);
        today.put("goal_min", goal);
        today.put("pct", goal > 0 ? pct(todaySec, goal * 60L) : JSONObject.NULL);
        out.put("today", today);

        long weekSec = st.optLong("week_sec", 0L);
        long planned = plannedStudySec(store, now);
        JSONObject week = new JSONObject();
        week.put("sec", weekSec);
        week.put("planned_sec", planned);
        week.put("pct", planned > 0 ? pct(weekSec, planned) : JSONObject.NULL);
        out.put("week", week);

        out.put("program", program(store));
        out.put("streak_days", st.optInt("streak_days", 0));
        return out;
    }

    /** Testo del file: JSON compatto, con "/" scritto normale (org.json lo scriverebbe "\\/"). */
    public static String text(JSONObject w) {
        return w.toString().replace("\\/", "/");
    }

    /** Percentuale intera arrotondata, senza limite a 100. */
    static int pct(long part, long whole) {
        return (int) Math.round(part * 100.0 / whole);
    }

    /** Il primo esame futuro trovato nel calendario (fino a 120 giorni), o null. */
    static Object exam(HubStore store, long now) throws JSONException {
        JSONObject cal = store.source("calendar");
        JSONObject snap = cal == null ? null : cal.optJSONObject("snapshot");
        JSONObject ex = snap == null ? null : snap.optJSONObject("next_exam");
        if (ex == null || ex.optLong("start_ms", 0L) <= now) return JSONObject.NULL;
        JSONObject o = new JSONObject();
        o.put("title", ex.optString("title"));
        o.put("start_ms", ex.optLong("start_ms"));
        o.put("start_iso", Export.iso(ex.optLong("start_ms")));
        return o;
    }

    /** Durata dei blocchi "studio" nel piano di questa settimana. */
    static long plannedStudySec(HubStore store, long now) throws JSONException {
        JSONObject plan = Derive.plan(store);
        long tot = 0;
        for (History.DayPlan d : History.week(plan.optJSONArray("week"), null, null, now)) tot += d.plannedStudySec;
        return tot;
    }

    /**
     * Capitoli fatti: quelli di Studio Link se li manda (snapshot.program.subjects),
     * altrimenti quelli segnati a mano nella scheda STUDIO.
     */
    public static JSONObject program(HubStore store) throws JSONException {
        JSONObject out = new JSONObject();
        JSONArray subjects = new JSONArray();
        int done = 0, total = 0;
        boolean has = false;
        JSONArray fromLink = linkSubjects(store);
        if (fromLink != null) {
            has = true;
            for (int i = 0; i < fromLink.length(); i++) {
                JSONObject s = fromLink.getJSONObject(i);
                int t = s.optInt("total", 0), d = Math.max(0, s.optInt("done", 0));
                subjects.put(new JSONObject().put("name", s.optString("name")).put("done", d).put("total", t));
                done += d;
                total += t;
            }
        } else {
            has = store.programSet();
            for (String[] p : PROGRAM) {
                int t = Integer.parseInt(p[1]), d = store.programDone(p[0]);
                subjects.put(new JSONObject().put("name", p[0]).put("done", d).put("total", t));
                done += d;
                total += t;
            }
        }
        out.put("has_data", has);
        out.put("done", done);
        out.put("total", total);
        out.put("pct", total > 0 ? pct(done, total) : 0);
        out.put("subjects", subjects);
        return out;
    }

    /** I capitoli mandati da Jarvis Studio Link, se ci sono (null altrimenti). */
    static JSONArray linkSubjects(HubStore store) {
        JSONObject src = store.source("studio");
        JSONObject snap = src == null ? null : src.optJSONObject("snapshot");
        JSONObject prog = snap == null ? null : snap.optJSONObject("program");
        JSONArray subs = prog == null ? null : prog.optJSONArray("subjects");
        if (subs == null || subs.length() == 0) return null;
        for (int i = 0; i < subs.length(); i++) {
            JSONObject s = subs.optJSONObject(i);
            if (s == null || s.optString("name").isEmpty() || !s.has("done") || s.optInt("total", 0) <= 0) return null;
        }
        return subs;
    }

    public static boolean fromStudioLink(HubStore store) { return linkSubjects(store) != null; }
}
