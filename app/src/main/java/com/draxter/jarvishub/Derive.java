package com.draxter.jarvishub;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * Riassunti calcolati dalle fonti: piano della settimana, studio, allenamento.
 * Li usano la dashboard, il riassunto per Claude e il file di esportazione.
 */
public final class Derive {

    private Derive() {}

    // ================================================================ nomi e date
    public static String sourceTitle(String s) {
        if (s == null) return "";
        switch (s) {
            case "plan": return "Piano settimana";
            case "calendar": return "Google Calendar";
            case "focus": return "Jarvis Focus";
            case "training": return "Allenamento";
            case "sveglia": return "Jarvis Sveglia";
            case "voce": return "Jarvis Voce";
            case "focus_pc": return "Jarvis Focus PC";
            case "studio": return "Studio Link (sistema di studio)";
            case "voce_pc": return "Jarvis Voce PC";
            default: return s;
        }
    }

    private static final SimpleDateFormat DAY = new SimpleDateFormat("yyyy-MM-dd", Locale.US);

    public static String dayKey(long ms) {
        synchronized (DAY) { return DAY.format(new Date(ms)); }
    }

    public static long parseDay(String s) {
        if (s == null || !s.matches("\\d{4}-\\d{2}-\\d{2}.*")) return 0L;
        try {
            synchronized (DAY) { return DAY.parse(s.substring(0, 10)).getTime(); }
        } catch (ParseException e) {
            return 0L;
        }
    }

    /** Mezzanotte del lunedì della settimana che contiene {@code ms}. */
    public static long monday(long ms) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(ms);
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        int dow = c.get(Calendar.DAY_OF_WEEK);
        c.add(Calendar.DAY_OF_MONTH, dow == Calendar.SUNDAY ? -6 : Calendar.MONDAY - dow);
        return c.getTimeInMillis();
    }

    public static String cleanTitle(String t) {
        if (t == null) return "";
        String s = t.trim();
        if (s.toLowerCase(Locale.ITALIAN).startsWith("[jarvis")) {
            int i = s.indexOf(']');
            if (i > 0) s = s.substring(i + 1).trim();
        }
        while (s.startsWith("-") || s.startsWith("·") || s.startsWith(":")) s = s.substring(1).trim();
        return s;
    }

    public static String tagOf(String title) {
        String l = title == null ? "" : title.toLowerCase(Locale.ITALIAN);
        if (l.matches(".*(studio|interroga|ripasso|simulazione|esame|lezione|universit|lettura).*")) return "studio";
        if (l.matches(".*(allenamento|palestra|calisthenics|corsa|front lever|planche|pull-up|pull up|verticale|gambe|spinta|tirata).*")) return "allenamento";
        if (l.matches(".*(sveglia|colazione|pranzo|cena|sonno|dormire|doccia|routine).*")) return "routine";
        return "altro";
    }

    // ================================================================ piano della settimana
    /** Piano: quello dell'app di pianificazione se c'è, altrimenti Google Calendar. */
    public static JSONObject plan(HubStore store) throws JSONException {
        JSONObject src = store.source("plan");
        String from = "plan";
        if (src == null || src.optJSONObject("snapshot") == null || src.optJSONObject("snapshot").optJSONArray("days") == null) {
            src = store.source("calendar");
            from = "calendar";
        }
        JSONObject out = new JSONObject();
        out.put("from", src == null ? "none" : from);
        if (src == null) return out;
        out.put("updated_at", src.optLong("updated_at", 0L));
        JSONObject snap = src.optJSONObject("snapshot");
        JSONArray days = snap == null ? null : snap.optJSONArray("days");
        if (days == null) return out;
        long mon = monday(System.currentTimeMillis());
        String today = dayKey(System.currentTimeMillis());
        JSONArray week = new JSONArray();
        JSONArray next = new JSONArray();
        int studio = 0, allen = 0;
        for (int i = 0; i < days.length(); i++) {
            JSONObject d = days.optJSONObject(i);
            if (d == null) continue;
            long t = parseDay(d.optString("date"));
            if (t >= mon && t < mon + 7 * 86400_000L - 2 * 3600_000L) { // margine per l'ora legale
                week.put(d);
                JSONArray its = d.optJSONArray("items");
                if (its != null) for (int k = 0; k < its.length(); k++) {
                    JSONObject it = its.optJSONObject(k);
                    if (it == null) continue;
                    String tag = it.optString("tag", tagOf(it.optString("title")));
                    if (tag.equals("studio")) studio++;
                    if (tag.equals("allenamento")) allen++;
                }
            } else if (t >= mon + 7 * 86400_000L - 2 * 3600_000L) {
                next.put(d);
            }
            if (d.optString("date").equals(today)) out.put("today", d.optJSONArray("items") == null ? new JSONArray() : d.optJSONArray("items"));
        }
        if (!out.has("today")) out.put("today", new JSONArray());
        out.put("week", week);
        out.put("next_week", next);
        out.put("study_blocks_week", studio);
        out.put("training_blocks_week", allen);
        return out;
    }

    // ================================================================ sistema di studio (Studio Link dal PC)
    /** Progressi del sistema di studio in Claude Code: esami, domande, ripassi, simulazioni. */
    public static JSONObject archive(HubStore store) throws JSONException {
        JSONObject src = store.source("studio");
        JSONObject out = new JSONObject();
        out.put("has_data", src != null);
        if (src == null) return out;
        out.put("updated_at", src.optLong("updated_at", 0L));
        JSONObject snap = src.optJSONObject("snapshot");
        if (snap == null) snap = new JSONObject();
        out.put("folder", snap.optString("folder"));
        JSONObject tot = snap.optJSONObject("totals");
        if (tot != null) out.put("totals", tot);
        JSONArray exams = new JSONArray();
        JSONArray ex = snap.optJSONArray("exams");
        if (ex != null) for (int i = 0; i < ex.length(); i++) {
            JSONObject e = ex.optJSONObject(i);
            if (e == null) continue;
            JSONObject o = new JSONObject();
            for (String k : new String[]{"slug", "name", "exam_date", "days_left", "exam_passed", "questions", "pct_correct",
                    "topics_asked", "topics_total", "due_today"}) if (e.has(k) && !e.isNull(k)) o.put(k, e.get(k));
            JSONArray w = e.optJSONArray("weakest");
            if (w != null && w.length() > 0) {
                JSONArray ww = new JSONArray();
                for (int k = 0; k < Math.min(2, w.length()); k++) ww.put(w.getJSONObject(k));
                o.put("weakest", ww);
            }
            exams.put(o);
        }
        out.put("exams", exams);
        JSONArray due = snap.optJSONArray("due");
        out.put("due_count", due == null ? 0 : due.length());
        if (due != null && due.length() > 0) {
            JSONArray d = new JSONArray();
            for (int i = 0; i < Math.min(6, due.length()); i++) d.put(due.get(i));
            out.put("due", d);
        }
        if (snap.optJSONObject("next_review") != null) out.put("next_review", snap.optJSONObject("next_review"));
        JSONArray sims = snap.optJSONArray("simulations");
        if (sims != null && sims.length() > 0) {
            JSONArray s3 = new JSONArray();
            for (int i = 0; i < Math.min(3, sims.length()); i++) s3.put(sims.get(i));
            out.put("simulations", s3);
        }
        return out;
    }

    /** Ultime note dettate a Jarvis Voce (telefono) e Jarvis Voce PC, dalla più recente. */
    public static JSONArray notes(HubStore store, int max) throws JSONException {
        List<JSONObject> all = new ArrayList<>();
        for (String name : new String[]{"voce", "voce_pc"}) {
            JSONObject src = store.source(name);
            JSONArray ev = src == null ? null : src.optJSONArray("events");
            if (ev == null) continue;
            for (int i = 0; i < ev.length(); i++) {
                JSONObject e = ev.optJSONObject(i);
                if (e == null || !"note".equals(e.optString("type")) || e.optString("text").isEmpty()) continue;
                JSONObject o = new JSONObject();
                o.put("text", e.optString("text"));
                o.put("at", Ingest.eventTime(e));
                o.put("device", name.equals("voce_pc") ? "pc" : "telefono");
                all.add(o);
            }
        }
        Collections.sort(all, new Comparator<JSONObject>() {
            @Override
            public int compare(JSONObject a, JSONObject b) { return Long.compare(b.optLong("at"), a.optLong("at")); }
        });
        JSONArray out = new JSONArray();
        for (int i = 0; i < Math.min(max, all.size()); i++) out.put(all.get(i));
        return out;
    }

    // ================================================================ studio (Jarvis Focus)
    public static JSONObject study(HubStore store) throws JSONException {
        JSONObject src = store.studySource();
        JSONObject out = new JSONObject();
        out.put("has_data", src != null);
        if (src == null) return out;
        out.put("updated_at", src.optLong("updated_at", 0L));
        out.put("devices", src.optString("devices", "telefono"));
        JSONObject snap = src.optJSONObject("snapshot");
        if (snap == null) snap = new JSONObject();
        JSONArray ev = src.optJSONArray("events");
        if (ev == null) ev = new JSONArray();

        // secondi per giorno e per materia
        Map<String, Map<String, Long>> days = new TreeMap<>();
        JSONObject sd = snap.optJSONObject("days");
        if (sd != null) {
            Iterator<String> it = sd.keys();
            while (it.hasNext()) {
                String day = it.next();
                Object v = sd.opt(day);
                Map<String, Long> m = new LinkedHashMap<>();
                if (v instanceof JSONObject) {
                    JSONObject o = (JSONObject) v;
                    Iterator<String> si = o.keys();
                    while (si.hasNext()) {
                        String s = si.next();
                        m.put(s, o.optLong(s, 0L));
                    }
                } else if (v instanceof Number) {
                    m.put("Totale", ((Number) v).longValue());
                }
                days.put(day, m);
            }
        } else {
            for (int i = 0; i < ev.length(); i++) {
                JSONObject e = ev.optJSONObject(i);
                if (e == null) continue;
                long sec = e.optLong("focus_sec", 0L);
                if (sec <= 0) continue;
                String day = dayKey(Ingest.eventTime(e));
                String subj = e.optString("subject", "Altro");
                if (subj.isEmpty()) subj = "Altro";
                Map<String, Long> m = days.get(day);
                if (m == null) { m = new LinkedHashMap<>(); days.put(day, m); }
                Long cur = m.get(subj);
                m.put(subj, (cur == null ? 0L : cur) + sec);
            }
        }

        long now = System.currentTimeMillis();
        String today = dayKey(now);
        int goal = snap.optInt("goal_min", 300);
        out.put("goal_min", goal);
        out.put("today_sec", sum(days.get(today)));

        long mon = monday(now), week = 0;
        JSONArray last7 = new JSONArray();
        Map<String, Long> bySubj = new LinkedHashMap<>();
        Calendar c = Calendar.getInstance();
        c.add(Calendar.DAY_OF_MONTH, -6);
        for (int i = 0; i < 7; i++) {
            String k = dayKey(c.getTimeInMillis());
            Map<String, Long> m = days.get(k);
            JSONObject o = new JSONObject();
            o.put("date", k);
            o.put("weekday", Fmt.DAY_SHORT[c.get(Calendar.DAY_OF_WEEK) - 1]);
            o.put("sec", sum(m));
            last7.put(o);
            if (m != null) for (Map.Entry<String, Long> e : m.entrySet()) {
                Long cur = bySubj.get(e.getKey());
                bySubj.put(e.getKey(), (cur == null ? 0L : cur) + e.getValue());
            }
            c.add(Calendar.DAY_OF_MONTH, 1);
        }
        for (Map.Entry<String, Map<String, Long>> e : days.entrySet()) {
            long t = parseDay(e.getKey());
            if (t >= mon && t <= now) week += sum(e.getValue());
        }
        out.put("week_sec", week);
        out.put("last7", last7);
        JSONObject bs = new JSONObject();
        for (Map.Entry<String, Long> e : sortDesc(bySubj)) bs.put(e.getKey(), e.getValue());
        out.put("by_subject_7d", bs);

        // giorni di fila con almeno 25 minuti
        int streak = snap.has("streak") ? snap.optInt("streak") : -1;
        if (streak < 0) {
            Calendar s = Calendar.getInstance();
            streak = 0;
            if (sum(days.get(dayKey(s.getTimeInMillis()))) < 25 * 60) s.add(Calendar.DAY_OF_MONTH, -1);
            while (sum(days.get(dayKey(s.getTimeInMillis()))) >= 25 * 60 && streak < 3650) {
                streak++;
                s.add(Calendar.DAY_OF_MONTH, -1);
            }
        }
        out.put("streak_days", streak);

        int sessToday = 0, distrToday = 0;
        JSONObject sbd = snap.optJSONObject("sessions_by_day");
        JSONObject dbd = snap.optJSONObject("distractions_by_day");
        JSONObject lastSession = null;
        for (int i = 0; i < ev.length(); i++) {
            JSONObject e = ev.optJSONObject(i);
            if (e == null || !"session".equals(e.optString("type", "session"))) continue;
            if (dayKey(Ingest.eventTime(e)).equals(today)) {
                sessToday++;
                distrToday += e.optInt("distractions", 0);
            }
            lastSession = e;
        }
        out.put("sessions_today", sbd != null ? sbd.optInt(today, sessToday) : sessToday);
        out.put("distractions_today", dbd != null ? dbd.optInt(today, distrToday) : distrToday);
        if (lastSession != null) out.put("last_session", lastSession);
        if (snap.optJSONObject("running") != null) out.put("running", snap.optJSONObject("running"));
        return out;
    }

    private static long sum(Map<String, Long> m) {
        long t = 0;
        if (m != null) for (Long v : m.values()) t += v == null ? 0 : v;
        return t;
    }

    private static List<Map.Entry<String, Long>> sortDesc(Map<String, Long> m) {
        List<Map.Entry<String, Long>> l = new ArrayList<>(m.entrySet());
        Collections.sort(l, new Comparator<Map.Entry<String, Long>>() {
            @Override
            public int compare(Map.Entry<String, Long> a, Map.Entry<String, Long> b) {
                return b.getValue().compareTo(a.getValue());
            }
        });
        return l;
    }

    // ================================================================ allenamento (Diario)
    /** Libreria degli esercizi del Diario: id → {nome, tipo}. Gli id restano stabili. */
    static final Map<String, String[]> LIB = new HashMap<>();

    private static void L(String id, String name, String type) { LIB.put(id, new String[]{name, type}); }

    static {
        L("v_prep", "Prep polsi e spalle", "check");
        L("v_close", "Chiusura · tenute di linea a muro", "check");
        L("warm", "Riscaldamento specifico", "check");
        L("mob", "Mobilità e defaticamento", "check");
        L("v_tech", "Verticale · tecnica di equilibrio", "hold");
        L("v_force", "Verticale · pike push-up o negative a muro", "wr");
        L("fl_str", "Straddle front lever", "hold");
        L("fl_full", "Front lever completo", "hold");
        L("fl_neg", "Negative o front lever raise", "reps");
        L("pl_atuck", "Advanced tuck planche", "hold");
        L("pl_lean", "Planche lean", "hold");
        L("oap", "One arm pull-up con elastico", "oap");
        L("oap_neg", "Negative a un braccio", "wr");
        L("dh1", "Dead hang a un braccio", "hold");
        L("pullw", "Trazioni zavorrate", "wr");
        L("pull_hi", "Trazioni zavorrate carico alto", "wr");
        L("archer", "Archer pull-up", "reps");
        L("row_cable", "Rematore al cavo o con manubrio", "wr");
        L("lat_m", "Lat machine o trazioni larghe", "wr");
        L("row_b", "Rematore con bilanciere o manubrio", "wr");
        L("pulley", "Pulley basso o rematore al cavo", "wr");
        L("curl", "Curl (bilanciere o manubri)", "wr");
        L("shrug", "Shrug o trapezio alla macchina", "wr");
        L("bench", "Panca piana", "wr");
        L("mil", "Military press seduto con manubri", "wr");
        L("dip", "Dip", "wr");
        L("lat_raise", "Alzate laterali ai cavi", "wr");
        L("tri", "Tricipiti ai cavi", "wr");
        L("pspu", "Pseudo planche push-up", "wr");
        L("ext_rot", "Rotazioni esterne con elastico", "reps");
        L("squat", "Squat", "wr");
        L("rdl", "Stacco rumeno", "wr");
        L("lunge", "Affondi indietro / split squat", "wr");
        L("legc", "Leg curl alla macchina", "wr");
        L("hipt", "Hip thrust", "wr");
        L("calf", "Calf raise in piedi", "wr");
        L("run", "Corsa facile (zona 2)", "run");
        L("hlr", "Hanging leg raise", "reps");
        L("lsit", "L-sit alle parallele", "hold");
        L("pallof", "Pallof press", "wr");
        L("plank", "Plank con retroversione del bacino", "hold");
        L("facep", "Face pull ai cavi", "wr");
        L("forearm", "Prevenzione avambracci (wrist e reverse curl)", "wr");
        L("wrist", "Wrist curl", "wr");
        L("revc", "Reverse curl", "wr");
    }

    /** Giornate della scheda (0 = domenica). */
    public static final String[] TRAINING_DAY = {
            "Corsa facile", "Front lever", "Palestra: spinta", "One arm pull-up",
            "Palestra: gambe, core, prevenzione", "Planche", "Palestra: tirata"
    };

    /** Le quattro skill: esercizio guida, nome, unità. */
    static final String[][] SKILLS = {
            {"fl_full", "Front lever", "s"},
            {"pl_atuck", "Planche (adv. tuck)", "s"},
            {"oap", "One arm pull-up", "kg el."},
            {"v_tech", "Verticale", "s"}
    };

    static String exName(String id, JSONObject lib) {
        if (lib != null && lib.optJSONObject(id) != null) {
            String n = lib.optJSONObject(id).optString("name", "");
            if (!n.isEmpty()) return n;
        }
        String[] d = LIB.get(id);
        return d == null ? id : d[0];
    }

    static String exType(String id, JSONObject lib) {
        if (lib != null && lib.optJSONObject(id) != null) {
            String t = lib.optJSONObject(id).optString("type", "");
            if (!t.isEmpty()) return t;
        }
        String[] d = LIB.get(id);
        return d == null ? "reps" : d[1];
    }

    static double num(JSONObject v, String k) {
        if (v == null || !v.has(k)) return Double.NaN;
        try {
            return Double.parseDouble(v.optString(k).replace(',', '.'));
        } catch (NumberFormatException e) {
            return Double.NaN;
        }
    }

    /** Una serie in forma leggibile: "12s", "8 rip", "60kg×6", "15kg el.×2", "25' 4.2km". */
    static String fmtSet(String type, JSONObject v) {
        double t = num(v, "t"), w = num(v, "w"), r = num(v, "r"), a = num(v, "a"), m = num(v, "m"), km = num(v, "km");
        switch (type) {
            case "hold": return Double.isNaN(t) ? "✓" : Fmt.num(t) + "s";
            case "reps": return Double.isNaN(r) ? "✓" : Fmt.num(r) + " rip";
            case "oap": return (Double.isNaN(a) ? "?" : Fmt.num(a)) + "kg el." + (Double.isNaN(r) ? "" : "×" + Fmt.num(r));
            case "run": return (Double.isNaN(m) ? "" : Fmt.num(m) + "' ") + (Double.isNaN(km) ? "" : Fmt.num(km) + "km");
            case "check": return "✓";
            default:
                if (!Double.isNaN(w) && w > 0) return Fmt.num(w) + "kg×" + (Double.isNaN(r) ? "?" : Fmt.num(r));
                return Double.isNaN(r) ? "✓" : Fmt.num(r) + " rip";
        }
    }

    /** Valore di una sessione per un esercizio (più alto = meglio, tranne l'elastico della OAP). */
    static double metric(String type, JSONArray sets) {
        double best = Double.NaN;
        if (sets == null) return best;
        for (int i = 0; i < sets.length(); i++) {
            JSONObject s = sets.optJSONObject(i);
            JSONObject v = s == null ? null : s.optJSONObject("v");
            if (v == null) continue;
            double x;
            switch (type) {
                case "hold": x = num(v, "t"); break;
                case "reps": x = num(v, "r"); break;
                case "oap": x = num(v, "a"); break;
                case "wr": {
                    double w = num(v, "w"), r = num(v, "r");
                    x = (!Double.isNaN(w) && w > 0 && !Double.isNaN(r)) ? w * (1 + r / 30.0) : r;
                    break;
                }
                default: x = Double.NaN;
            }
            if (Double.isNaN(x)) continue;
            if (Double.isNaN(best) || (type.equals("oap") ? x < best : x > best)) best = x;
        }
        return best;
    }

    public static JSONObject training(HubStore store) throws JSONException {
        JSONObject src = store.source("training");
        JSONObject out = new JSONObject();
        out.put("has_data", src != null);
        if (src == null) return out;
        out.put("updated_at", src.optLong("updated_at", 0L));
        JSONObject snap = src.optJSONObject("snapshot");
        if (snap == null) snap = new JSONObject();
        JSONObject lib = snap.optJSONObject("lib");
        JSONArray ev = src.optJSONArray("events");
        if (ev == null) ev = new JSONArray();

        List<JSONObject> sessions = new ArrayList<>();
        for (int i = 0; i < ev.length(); i++) {
            JSONObject e = ev.optJSONObject(i);
            if (e != null && e.optJSONObject("entries") != null) sessions.add(e);
        }
        Collections.sort(sessions, new Comparator<JSONObject>() {
            @Override
            public int compare(JSONObject a, JSONObject b) {
                long x = Ingest.eventTime(a), y = Ingest.eventTime(b);
                return x > y ? -1 : (x == y ? 0 : 1); // più recenti prima
            }
        });
        out.put("sessions_total", sessions.size());
        if (snap.has("plan_start")) {
            out.put("plan_start", snap.optString("plan_start"));
            long ps = parseDay(snap.optString("plan_start"));
            if (ps > 0) out.put("plan_week", (int) ((System.currentTimeMillis() - ps) / (7 * 86400_000L)) + 1);
        }

        long mon = monday(System.currentTimeMillis());
        JSONArray week = new JSONArray();
        long weekSec = 0;
        double rpeSum = 0;
        int rpeN = 0;
        for (JSONObject s : sessions) {
            if (Ingest.eventTime(s) >= mon) {
                week.put(brief(s, lib));
                weekSec += s.optLong("dur", 0L);
                if (s.optInt("rpe", 0) > 0) { rpeSum += s.optInt("rpe"); rpeN++; }
            }
        }
        out.put("week_sessions", week);
        out.put("week_count", week.length());
        out.put("week_sec", weekSec);
        if (rpeN > 0) out.put("week_avg_rpe", Math.round(rpeSum / rpeN * 10) / 10.0);

        JSONArray recent = new JSONArray();
        for (int i = 0; i < Math.min(8, sessions.size()); i++) recent.put(brief(sessions.get(i), lib));
        out.put("recent", recent);

        // record per skill
        JSONArray skills = new JSONArray();
        for (String[] sk : SKILLS) {
            String id = sk[0], type = exType(id, lib);
            double best = Double.NaN, last = Double.NaN;
            String bestDate = null;
            for (JSONObject s : sessions) {
                double m = metric(type, s.optJSONObject("entries").optJSONArray(id));
                if (Double.isNaN(m)) continue;
                if (Double.isNaN(last)) last = m; // il primo trovato è il più recente
                if (Double.isNaN(best) || (type.equals("oap") ? m < best : m > best)) {
                    best = m;
                    bestDate = s.optString("date");
                }
            }
            JSONObject o = new JSONObject();
            o.put("id", id);
            o.put("name", sk[1]);
            o.put("unit", sk[2]);
            if (!Double.isNaN(best)) {
                o.put("best", best);
                o.put("best_date", bestDate);
                o.put("last", last);
            }
            JSONObject goals = snap.optJSONObject("goals");
            if (goals != null && goals.has(id)) o.put("goal", goals.optDouble(id));
            skills.put(o);
        }
        out.put("skills", skills);
        return out;
    }

    /** Sessione in breve: data, giornata, durata, sforzo e serie leggibili. */
    static JSONObject brief(JSONObject s, JSONObject lib) throws JSONException {
        JSONObject o = new JSONObject();
        o.put("id", s.optString("id"));
        o.put("date", s.optString("date", dayKey(Ingest.eventTime(s))));
        int day = s.optInt("day", -1);
        if (day < 0) {
            Calendar c = Calendar.getInstance();
            c.setTimeInMillis(Ingest.eventTime(s));
            day = c.get(Calendar.DAY_OF_WEEK) - 1;
        }
        o.put("weekday", Fmt.DAY_SHORT[Math.max(0, Math.min(6, day))]);
        o.put("name", s.optString("name", TRAINING_DAY[Math.max(0, Math.min(6, day))]));
        o.put("dur_min", s.optLong("dur", 0L) / 60);
        if (s.optInt("rpe", 0) > 0) o.put("rpe", s.optInt("rpe"));
        o.put("sets", s.optInt("sets", 0));
        if (!s.optString("note").isEmpty()) o.put("note", s.optString("note"));
        JSONArray prs = new JSONArray();
        JSONArray pr = s.optJSONArray("prs");
        if (pr != null) for (int i = 0; i < pr.length(); i++) prs.put(exName(pr.optString(i), lib));
        if (prs.length() > 0) o.put("records", prs);
        JSONArray ex = new JSONArray();
        JSONObject en = s.optJSONObject("entries");
        if (en != null) {
            Iterator<String> it = en.keys();
            while (it.hasNext()) {
                String id = it.next();
                String type = exType(id, lib);
                if (type.equals("check")) continue;
                JSONArray sets = en.optJSONArray(id);
                StringBuilder b = new StringBuilder();
                if (sets != null) for (int i = 0; i < sets.length(); i++) {
                    JSONObject st = sets.optJSONObject(i);
                    if (b.length() > 0) b.append(" · ");
                    b.append(fmtSet(type, st == null ? null : st.optJSONObject("v")));
                }
                JSONObject x = new JSONObject();
                x.put("exercise", exName(id, lib));
                x.put("sets", b.toString());
                ex.put(x);
            }
        }
        o.put("exercises", ex);
        return o;
    }
}
