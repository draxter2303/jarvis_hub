package com.draxter.jarvishub;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Storici e progressi calcolati dalle fonti, per i grafici della dashboard:
 * studio giorno per giorno e per materia, allenamenti per settimana, serie delle skill,
 * record, andamento di ogni esercizio, piano della settimana contro quanto fatto.
 * Niente Android qui dentro: si prova anche sul PC.
 */
public final class History {

    private History() {}

    static final long DAY = 86400_000L;

    /** Un punto di una serie: istante, valore, etichetta breve. */
    public static final class Point {
        public final long t;
        public final double v;
        public final String label;

        Point(long t, double v, String label) {
            this.t = t;
            this.v = v;
            this.label = label;
        }
    }

    // ================================================================ date
    static Calendar midnight(long ms) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(ms);
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c;
    }

    /** Chiavi aaaa-mm-gg degli ultimi n giorni, l'ultima è oggi. */
    public static String[] lastDayKeys(int n, long now) {
        String[] out = new String[n];
        Calendar c = midnight(now);
        c.add(Calendar.DAY_OF_MONTH, -(n - 1));
        for (int i = 0; i < n; i++) {
            out[i] = Derive.dayKey(c.getTimeInMillis());
            c.add(Calendar.DAY_OF_MONTH, 1);
        }
        return out;
    }

    /** Etichetta corta per un giorno: "LUN" (n ≤ 7) oppure "2/12". */
    public static String dayLabel(String key, boolean weekday) {
        long t = Derive.parseDay(key);
        if (t == 0) return key;
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(t);
        if (weekday) return Fmt.DAY_SHORT[c.get(Calendar.DAY_OF_WEEK) - 1];
        return c.get(Calendar.DAY_OF_MONTH) + "/" + (c.get(Calendar.MONTH) + 1);
    }

    /** Lunedì (mezzanotte) delle ultime n settimane, l'ultimo è questa settimana. */
    public static long[] lastMondays(int n, long now) {
        long[] out = new long[n];
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(Derive.monday(now));
        c.add(Calendar.DAY_OF_MONTH, -7 * (n - 1));
        for (int i = 0; i < n; i++) {
            out[i] = c.getTimeInMillis();
            c.add(Calendar.DAY_OF_MONTH, 7);
        }
        return out;
    }

    static int weekIndex(long[] mondays, long t) {
        for (int i = mondays.length - 1; i >= 0; i--) {
            if (t >= mondays[i]) return t < mondays[i] + 7 * DAY + 2 * 3600_000L ? i : -1;
        }
        return -1;
    }

    public static String[] weekLabels(long[] mondays) {
        String[] out = new String[mondays.length];
        for (int i = 0; i < mondays.length; i++) out[i] = dayLabel(Derive.dayKey(mondays[i]), false);
        return out;
    }

    // ================================================================ studio
    public static final class Study {
        public boolean has;
        public long updatedAt;
        public int goalMin = 300;
        public final TreeMap<String, Long> daySec = new TreeMap<>();
        public final TreeMap<String, Map<String, Long>> daySubj = new TreeMap<>();
        public final Map<String, Integer> daySessions = new HashMap<>();
        public final Map<String, Integer> dayDistr = new HashMap<>();
        /** Sessioni di Focus, la più recente per prima. */
        public final List<JSONObject> sessions = new ArrayList<>();
        public JSONObject running;

        public long sec(String day) {
            Long v = daySec.get(day);
            return v == null ? 0L : v;
        }

        /** Secondi di studio degli ultimi n giorni (l'ultimo è oggi). */
        public long[] lastDays(int n, long now) {
            String[] k = lastDayKeys(n, now);
            long[] out = new long[n];
            for (int i = 0; i < n; i++) out[i] = sec(k[i]);
            return out;
        }

        /** Totale per settimana (lun-dom) delle ultime n settimane. */
        public long[] weeks(int n, long now) {
            long[] mons = lastMondays(n, now);
            long[] out = new long[n];
            for (Map.Entry<String, Long> e : daySec.entrySet()) {
                int i = weekIndex(mons, Derive.parseDay(e.getKey()));
                if (i >= 0) out[i] += e.getValue();
            }
            return out;
        }

        /** Materie degli ultimi n giorni, dalla più studiata. */
        public List<Map.Entry<String, Long>> subjects(int n, long now) {
            Map<String, Long> m = new LinkedHashMap<>();
            for (String k : lastDayKeys(n, now)) {
                Map<String, Long> d = daySubj.get(k);
                if (d == null) continue;
                for (Map.Entry<String, Long> e : d.entrySet()) {
                    Long cur = m.get(e.getKey());
                    m.put(e.getKey(), (cur == null ? 0L : cur) + e.getValue());
                }
            }
            List<Map.Entry<String, Long>> l = new ArrayList<>(m.entrySet());
            Collections.sort(l, new Comparator<Map.Entry<String, Long>>() {
                @Override
                public int compare(Map.Entry<String, Long> a, Map.Entry<String, Long> b) {
                    return b.getValue().compareTo(a.getValue());
                }
            });
            return l;
        }

        public int goalDays(int n, long now) {
            int c = 0;
            for (long s : lastDays(n, now)) if (s >= goalMin * 60L) c++;
            return c;
        }

        public int activeDays(int n, long now) {
            int c = 0;
            for (long s : lastDays(n, now)) if (s >= 25 * 60) c++;
            return c;
        }

        public int distractions(int n, long now) {
            int c = 0;
            for (String k : lastDayKeys(n, now)) {
                Integer v = dayDistr.get(k);
                if (v != null) c += v;
            }
            return c;
        }

        public int sessionsIn(int n, long now) {
            int c = 0;
            for (String k : lastDayKeys(n, now)) {
                Integer v = daySessions.get(k);
                if (v != null) c += v;
            }
            return c;
        }

        /** Giorni di fila con almeno 25 minuti (oggi conta solo se già raggiunto). */
        public int streak(long now) {
            Calendar c = midnight(now);
            int s = 0;
            if (sec(Derive.dayKey(c.getTimeInMillis())) < 25 * 60) c.add(Calendar.DAY_OF_MONTH, -1);
            while (sec(Derive.dayKey(c.getTimeInMillis())) >= 25 * 60 && s < 3650) {
                s++;
                c.add(Calendar.DAY_OF_MONTH, -1);
            }
            return s;
        }

        /** Serie più lunga di sempre. */
        public int bestStreak() {
            int best = 0, cur = 0;
            long prev = 0;
            for (Map.Entry<String, Long> e : daySec.entrySet()) {
                if (e.getValue() < 25 * 60) { cur = 0; prev = 0; continue; }
                long t = Derive.parseDay(e.getKey());
                cur = (prev > 0 && Math.abs(t - prev - DAY) < 3 * 3600_000L) ? cur + 1 : 1;
                prev = t;
                best = Math.max(best, cur);
            }
            return best;
        }

        /** Giorno migliore negli ultimi n giorni: {chiave, secondi} oppure null. */
        public Object[] bestDay(int n, long now) {
            String bk = null;
            long bv = 0;
            for (String k : lastDayKeys(n, now)) {
                long v = sec(k);
                if (v > bv) { bv = v; bk = k; }
            }
            return bk == null ? null : new Object[]{bk, bv};
        }
    }

    public static Study study(JSONObject src) {
        Study s = new Study();
        if (src == null) return s;
        s.has = true;
        s.updatedAt = src.optLong("updated_at", 0L);
        JSONObject snap = src.optJSONObject("snapshot");
        if (snap == null) snap = new JSONObject();
        s.goalMin = snap.optInt("goal_min", 300);
        s.running = snap.optJSONObject("running");
        JSONArray ev = src.optJSONArray("events");
        if (ev == null) ev = new JSONArray();

        JSONObject days = snap.optJSONObject("days");
        if (days != null) {
            Iterator<String> it = days.keys();
            while (it.hasNext()) {
                String k = it.next();
                Object v = days.opt(k);
                Map<String, Long> m = new LinkedHashMap<>();
                long tot = 0;
                if (v instanceof JSONObject) {
                    JSONObject o = (JSONObject) v;
                    Iterator<String> si = o.keys();
                    while (si.hasNext()) {
                        String sub = si.next();
                        long sec = o.optLong(sub, 0L);
                        m.put(sub, sec);
                        tot += sec;
                    }
                } else if (v instanceof Number) {
                    tot = ((Number) v).longValue();
                    m.put("Studio", tot);
                }
                s.daySubj.put(k, m);
                s.daySec.put(k, tot);
            }
        }
        for (int i = 0; i < ev.length(); i++) {
            JSONObject e = ev.optJSONObject(i);
            if (e == null || !"session".equals(e.optString("type", "session"))) continue;
            s.sessions.add(e);
            if (days == null) {
                long sec = e.optLong("focus_sec", 0L);
                String k = Derive.dayKey(Ingest.eventTime(e));
                String sub = e.optString("subject", "Altro");
                if (sub.isEmpty()) sub = "Altro";
                Map<String, Long> m = s.daySubj.get(k);
                if (m == null) { m = new LinkedHashMap<>(); s.daySubj.put(k, m); }
                Long cur = m.get(sub);
                m.put(sub, (cur == null ? 0L : cur) + sec);
                Long tot = s.daySec.get(k);
                s.daySec.put(k, (tot == null ? 0L : tot) + sec);
            }
        }
        Collections.sort(s.sessions, NEWEST_FIRST);
        fillCounts(snap.optJSONObject("sessions_by_day"), s.daySessions);
        fillCounts(snap.optJSONObject("distractions_by_day"), s.dayDistr);
        if (snap.optJSONObject("sessions_by_day") == null || snap.optJSONObject("distractions_by_day") == null) {
            for (JSONObject e : s.sessions) {
                String k = Derive.dayKey(Ingest.eventTime(e));
                if (snap.optJSONObject("sessions_by_day") == null && e.optBoolean("completed", true)) bump(s.daySessions, k, 1);
                if (snap.optJSONObject("distractions_by_day") == null) bump(s.dayDistr, k, e.optInt("distractions", 0));
            }
        }
        return s;
    }

    private static void fillCounts(JSONObject o, Map<String, Integer> m) {
        if (o == null) return;
        Iterator<String> it = o.keys();
        while (it.hasNext()) {
            String k = it.next();
            m.put(k, o.optInt(k, 0));
        }
    }

    private static void bump(Map<String, Integer> m, String k, int by) {
        Integer v = m.get(k);
        m.put(k, (v == null ? 0 : v) + by);
    }

    static final Comparator<JSONObject> NEWEST_FIRST = new Comparator<JSONObject>() {
        @Override
        public int compare(JSONObject a, JSONObject b) {
            long x = Ingest.eventTime(a), y = Ingest.eventTime(b);
            return x > y ? -1 : (x == y ? 0 : 1);
        }
    };

    // ================================================================ allenamento
    /** Andamento di un esercizio. */
    public static final class Exercise {
        public String id, name, type, unit;
        public boolean lowerBetter;
        public final List<Point> pts = new ArrayList<>(); // dal più vecchio
        public double best = Double.NaN, last = Double.NaN, first = Double.NaN;
        public String bestDate;
        public double goal = Double.NaN;

        public int n() { return pts.size(); }

        /** -1 peggiora, 0 stabile, +1 migliora (retta sugli ultimi 8 valori, soglia 3% in 4 settimane). */
        public int trend() {
            int n = pts.size();
            if (n < 3) return 0;
            List<Point> p = pts.subList(Math.max(0, n - 8), n);
            double t0 = p.get(0).t, mx = 0, my = 0;
            for (Point q : p) { mx += (q.t - t0) / (7.0 * DAY); my += q.v; }
            mx /= p.size();
            my /= p.size();
            double sxx = 0, sxy = 0;
            for (Point q : p) {
                double x = (q.t - t0) / (7.0 * DAY) - mx;
                sxx += x * x;
                sxy += x * (q.v - my);
            }
            if (sxx < 1e-9 || Math.abs(my) < 1e-9) return 0;
            double rel = (sxy / sxx) * 4 / Math.abs(my);
            if (Math.abs(rel) < 0.03) return 0;
            boolean up = rel > 0;
            return (up != lowerBetter) ? 1 : -1;
        }

        /** Avanzamento verso l'obiettivo, da 0 a 1 (NaN se non c'è obiettivo). */
        public double goalFrac() {
            if (Double.isNaN(goal) || Double.isNaN(best)) return Double.NaN;
            if (lowerBetter) {
                if (best <= goal) return 1;
                if (Double.isNaN(first) || first <= goal) return 0;
                return Math.max(0, Math.min(1, (first - best) / (first - goal)));
            }
            if (goal <= 0) return Double.NaN;
            return Math.max(0, Math.min(1, best / goal));
        }
    }

    public static final class Training {
        public boolean has;
        public long updatedAt;
        public final List<JSONObject> sessions = new ArrayList<>(); // la più recente per prima
        public JSONObject lib, goals;
        public String planStart;
        public int planWeek;

        public static double load(JSONObject s) {
            int rpe = s.optInt("rpe", 0);
            return (rpe > 0 ? rpe : 6) * Math.max(1, s.optLong("dur", 0L) / 60.0);
        }

        public int[] weekCounts(int n, long now) {
            long[] m = lastMondays(n, now);
            int[] out = new int[n];
            for (JSONObject s : sessions) {
                int i = weekIndex(m, Ingest.eventTime(s));
                if (i >= 0) out[i]++;
            }
            return out;
        }

        public double[] weekLoad(int n, long now) {
            long[] m = lastMondays(n, now);
            double[] out = new double[n];
            for (JSONObject s : sessions) {
                int i = weekIndex(m, Ingest.eventTime(s));
                if (i >= 0) out[i] += load(s);
            }
            return out;
        }

        public long[] weekSec(int n, long now) {
            long[] m = lastMondays(n, now);
            long[] out = new long[n];
            for (JSONObject s : sessions) {
                int i = weekIndex(m, Ingest.eventTime(s));
                if (i >= 0) out[i] += s.optLong("dur", 0L);
            }
            return out;
        }

        /** Andamento di un esercizio: un punto per sessione, valore migliore della sessione. */
        public Exercise exercise(String id) {
            Exercise x = new Exercise();
            x.id = id;
            x.type = Derive.exType(id, lib);
            x.name = Derive.exName(id, lib);
            x.lowerBetter = x.type.equals("oap");
            boolean heavy = false;
            for (int i = sessions.size() - 1; i >= 0; i--) {
                JSONObject s = sessions.get(i);
                JSONObject en = s.optJSONObject("entries");
                JSONArray sets = en == null ? null : en.optJSONArray(id);
                if (sets == null) continue;
                double m = x.type.equals("run") ? runMetric(sets) : Derive.metric(x.type, sets);
                if (Double.isNaN(m)) continue;
                if (x.type.equals("wr")) heavy |= hasWeight(sets);
                String d = s.optString("date", Derive.dayKey(Ingest.eventTime(s)));
                x.pts.add(new Point(Ingest.eventTime(s), m, d));
                if (Double.isNaN(x.first)) x.first = m;
                x.last = m;
                if (Double.isNaN(x.best) || (x.lowerBetter ? m < x.best : m > x.best)) {
                    x.best = m;
                    x.bestDate = d;
                }
            }
            switch (x.type) {
                case "hold": x.unit = "s"; break;
                case "reps": x.unit = "rip"; break;
                case "oap": x.unit = "kg el."; break;
                case "run": x.unit = "km"; break;
                default: x.unit = heavy ? "kg" : "rip";
            }
            if (goals != null && goals.has(id)) x.goal = goals.optDouble(id);
            else {
                for (String[] g : DEFAULT_GOALS) if (g[0].equals(id)) x.goal = Double.parseDouble(g[1]);
            }
            return x;
        }

        /** Tutti gli esercizi con almeno un valore, dal più allenato. */
        public List<Exercise> exercises() {
            LinkedHashMap<String, Integer> ids = new LinkedHashMap<>();
            for (JSONObject s : sessions) {
                JSONObject en = s.optJSONObject("entries");
                if (en == null) continue;
                Iterator<String> it = en.keys();
                while (it.hasNext()) {
                    String id = it.next();
                    if (Derive.exType(id, lib).equals("check")) continue;
                    Integer c = ids.get(id);
                    ids.put(id, c == null ? 1 : c + 1);
                }
            }
            List<Exercise> out = new ArrayList<>();
            for (String id : ids.keySet()) {
                Exercise x = exercise(id);
                if (x.n() > 0) out.add(x);
            }
            Collections.sort(out, new Comparator<Exercise>() {
                @Override
                public int compare(Exercise a, Exercise b) { return b.n() - a.n(); }
            });
            return out;
        }

        /** Record battuti, il più recente per primo: {data, nome esercizio, valore formattato}. */
        public List<String[]> records(int limit) {
            List<String[]> out = new ArrayList<>();
            for (JSONObject s : sessions) {
                JSONArray prs = s.optJSONArray("prs");
                if (prs == null) continue;
                for (int i = 0; i < prs.length() && out.size() < limit; i++) {
                    String id = prs.optString(i);
                    String type = Derive.exType(id, lib);
                    JSONObject en = s.optJSONObject("entries");
                    double m = en == null ? Double.NaN : Derive.metric(type, en.optJSONArray(id));
                    String unit = type.equals("hold") ? "s" : type.equals("oap") ? "kg el." : type.equals("reps") ? "rip" : "";
                    if (type.equals("wr")) unit = en != null && hasWeight(en.optJSONArray(id)) ? "kg (1RM st.)" : "rip";
                    out.add(new String[]{s.optString("date"), Derive.exName(id, lib),
                            Double.isNaN(m) ? "" : Fmt.num(m) + " " + unit});
                }
                if (out.size() >= limit) break;
            }
            return out;
        }
    }

    /** Obiettivi della scheda quando il Diario non ne manda (front lever 8s, planche 10s, OAP 0 kg, verticale 30s). */
    static final String[][] DEFAULT_GOALS = {{"fl_full", "8"}, {"pl_atuck", "10"}, {"oap", "0"}, {"v_tech", "30"}};

    static double runMetric(JSONArray sets) {
        double km = 0, m = 0;
        boolean any = false;
        for (int i = 0; i < sets.length(); i++) {
            JSONObject v = sets.optJSONObject(i) == null ? null : sets.optJSONObject(i).optJSONObject("v");
            double a = Derive.num(v, "km"), b = Derive.num(v, "m");
            if (!Double.isNaN(a)) { km += a; any = true; }
            if (!Double.isNaN(b)) { m += b; any = true; }
        }
        if (!any) return Double.NaN;
        return km > 0 ? km : m;
    }

    static boolean hasWeight(JSONArray sets) {
        if (sets == null) return false;
        for (int i = 0; i < sets.length(); i++) {
            JSONObject v = sets.optJSONObject(i) == null ? null : sets.optJSONObject(i).optJSONObject("v");
            double w = Derive.num(v, "w");
            if (!Double.isNaN(w) && w > 0) return true;
        }
        return false;
    }

    public static Training training(JSONObject src, long now) {
        Training t = new Training();
        if (src == null) return t;
        t.has = true;
        t.updatedAt = src.optLong("updated_at", 0L);
        JSONObject snap = src.optJSONObject("snapshot");
        if (snap == null) snap = new JSONObject();
        t.lib = snap.optJSONObject("lib");
        t.goals = snap.optJSONObject("goals");
        t.planStart = snap.optString("plan_start", null);
        long ps = Derive.parseDay(t.planStart);
        t.planWeek = ps > 0 ? (int) ((now - ps) / (7 * DAY)) + 1 : 0;
        JSONArray ev = src.optJSONArray("events");
        if (ev != null) for (int i = 0; i < ev.length(); i++) {
            JSONObject e = ev.optJSONObject(i);
            if (e != null && e.optJSONObject("entries") != null) t.sessions.add(e);
        }
        Collections.sort(t.sessions, NEWEST_FIRST);
        return t;
    }

    /** Fase del piano di 12 settimane (come nel Diario): {nome, consiglio}. */
    public static String[] phase(int week) {
        if (week <= 0) return new String[]{"—", ""};
        if (week <= 2) return new String[]{"Reintroduzione", "Skill al 70-80% del volume, tenute a RPE 7, gambe leggere, corsa a intervalli."};
        if (week <= 4) return new String[]{"Accumulo", "Volume pieno, RPE 7-8."};
        if (week == 5 || week == 10) return new String[]{"Deload", "Serie ridotte del 40-50%, intensità tecnica mantenuta."};
        if (week <= 9) return new String[]{"Intensificazione", "Carichi più alti e progressioni più difficili."};
        if (week == 11) return new String[]{"Consolidamento", "Volume al 70%, niente cedimento."};
        if (week == 12) return new String[]{"Test", "Una prova massimale per skill, a inizio sessione."};
        return new String[]{"Mantenimento", "Oltre le 12 settimane: ripianifica gli obiettivi."};
    }

    // ================================================================ piano contro fatto
    public static final class DayPlan {
        public String date, weekday;
        public boolean today, past;
        public long plannedStudySec, doneStudySec;
        public int plannedTraining, doneTraining;
        public final List<JSONObject> items = new ArrayList<>();
        public final Map<String, Long> tagSec = new LinkedHashMap<>();
    }

    /** I 7 giorni della settimana corrente con pianificato e fatto. {@code days}: snapshot.days del piano. */
    public static List<DayPlan> week(JSONArray days, Study st, Training tr, long now) {
        List<DayPlan> out = new ArrayList<>();
        long mon = Derive.monday(now);
        String today = Derive.dayKey(now);
        Map<String, JSONArray> byDate = new HashMap<>();
        if (days != null) for (int i = 0; i < days.length(); i++) {
            JSONObject d = days.optJSONObject(i);
            if (d != null) byDate.put(d.optString("date"), d.optJSONArray("items"));
        }
        Map<String, Integer> trainDone = new HashMap<>();
        if (tr != null) for (JSONObject s : tr.sessions) {
            bump(trainDone, s.optString("date", Derive.dayKey(Ingest.eventTime(s))), 1);
        }
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(mon);
        for (int i = 0; i < 7; i++) {
            DayPlan dp = new DayPlan();
            dp.date = Derive.dayKey(c.getTimeInMillis());
            dp.weekday = Fmt.DAY_SHORT[c.get(Calendar.DAY_OF_WEEK) - 1];
            dp.today = dp.date.equals(today);
            dp.past = dp.date.compareTo(today) < 0;
            JSONArray its = byDate.get(dp.date);
            if (its != null) for (int k = 0; k < its.length(); k++) {
                JSONObject it = its.optJSONObject(k);
                if (it == null) continue;
                dp.items.add(it);
                String tag = it.optString("tag", Derive.tagOf(it.optString("title")));
                long dur = duration(it);
                Long cur = dp.tagSec.get(tag);
                dp.tagSec.put(tag, (cur == null ? 0L : cur) + dur);
                if (tag.equals("studio")) dp.plannedStudySec += dur;
                if (tag.equals("allenamento")) dp.plannedTraining++;
            }
            dp.doneStudySec = st == null ? 0 : st.sec(dp.date);
            Integer td = trainDone.get(dp.date);
            dp.doneTraining = td == null ? 0 : td;
            out.add(dp);
            c.add(Calendar.DAY_OF_MONTH, 1);
        }
        return out;
    }

    /** Durata di un impegno in secondi (da start_ms/end_ms o da "HH:mm"). */
    static long duration(JSONObject it) {
        if (it.optBoolean("all_day")) return 0;
        long s = it.optLong("start_ms", 0), e = it.optLong("end_ms", 0);
        if (s > 0 && e > s) return (e - s) / 1000;
        int a = hm(it.optString("start")), b = hm(it.optString("end"));
        if (a >= 0 && b > a) return (b - a) * 60L;
        return 0;
    }

    static int hm(String s) {
        if (s == null || !s.matches("\\d{1,2}:\\d{2}")) return -1;
        String[] p = s.split(":");
        return Integer.parseInt(p[0]) * 60 + Integer.parseInt(p[1]);
    }
}
