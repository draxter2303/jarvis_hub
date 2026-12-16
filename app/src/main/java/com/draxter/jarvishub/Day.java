package com.draxter.jarvishub;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * GIORNATA (derived.day, PROTOCOLLO.md sezione 6): a che punto sei di oggi e cosa hai fatto,
 * raccogliendo i dati che mandano tutte le app Jarvis (telefono e PC).
 *
 * La leggono Jarvis Voce e Jarvis Voce PC per rispondere a «a che punto sono?» e «cosa ho fatto oggi?».
 * Jarvis Desktop calcola la stessa cosa con jarvis_core/day.py: le regole devono restare uguali.
 */
public final class Day {

    private Day() {}

    public static final String SCHEMA = "jarvis.day/1";
    static final int MAX_TIMELINE = 80;
    static final long MIN_DONE_SEC = 25 * 60;

    /** Giornata calcolata adesso (senza scrivere l'esportazione): per /api/v1/day e il provider. */
    public static JSONObject now(HubStore store) throws JSONException {
        return compute(store, Derive.plan(store), Derive.study(store), System.currentTimeMillis());
    }

    public static JSONObject compute(HubStore store, JSONObject plan, JSONObject study, long now) throws JSONException {
        long d0 = startOfDay(now), d1 = d0 + 24 * 3600_000L;
        String today = Derive.dayKey(now);
        JSONObject out = new JSONObject();
        out.put("schema", SCHEMA);
        out.put("date", today);
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(now);
        out.put("weekday", Fmt.DAY_SHORT[c.get(Calendar.DAY_OF_WEEK) - 1]);
        out.put("now_ms", now);
        out.put("now", hm(now));
        out.put("phase", phase(c.get(Calendar.HOUR_OF_DAY)));

        // ---- registro: eventi di oggi da tutte le fonti
        List<JSONObject> tl = new ArrayList<>();
        List<long[]> focusSpans = new ArrayList<>();
        int trainingToday = 0;
        String trainingName = null;
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (String name : store.sourceNames()) {
            if (name.equals("calendar") || name.equals("plan")) continue;
            JSONObject src = store.source(name);
            JSONArray ev = src == null ? null : src.optJSONArray("events");
            if (ev == null) continue;
            JSONObject snap = src.optJSONObject("snapshot");
            JSONObject lib = snap == null ? null : snap.optJSONObject("lib");
            for (int i = 0; i < ev.length(); i++) {
                JSONObject e = ev.optJSONObject(i);
                if (e == null) continue;
                long t = Ingest.eventTime(e);
                if (t < d0 || t >= d1) continue;
                JSONObject en = entry(name, e, t, lib);
                if (en == null) continue;
                tl.add(en);
                counts.put(name, (counts.containsKey(name) ? counts.get(name) : 0) + 1);
                String kind = en.optString("kind");
                if (kind.equals("studio")) {
                    long end = e.optLong("end", 0L);
                    if (end <= t) end = t + e.optLong("focus_sec", 0L) * 1000L;
                    focusSpans.add(new long[]{t, end, e.optLong("focus_sec", 0L)});
                } else if (kind.equals("allenamento")) {
                    trainingToday++;
                    trainingName = en.optString("title");
                }
            }
        }
        Collections.sort(tl, new Comparator<JSONObject>() {
            @Override
            public int compare(JSONObject a, JSONObject b) { return Long.compare(a.optLong("at"), b.optLong("at")); }
        });
        JSONArray timeline = new JSONArray();
        for (int i = Math.max(0, tl.size() - MAX_TIMELINE); i < tl.size(); i++) timeline.put(tl.get(i));
        out.put("timeline", timeline);
        JSONObject cn = new JSONObject();
        for (Map.Entry<String, Integer> e : counts.entrySet()) cn.put(e.getKey(), e.getValue());
        out.put("counts", cn);
        if (!tl.isEmpty()) out.put("last", tl.get(tl.size() - 1));

        // ---- piano di oggi con lo stato di ogni impegno
        JSONArray items = new JSONArray();
        JSONArray its = plan == null ? null : plan.optJSONArray("today");
        int total = 0, done = 0, skipped = 0, passed = 0;
        long plannedStudy = 0;
        JSONObject cur = null, next = null;
        JSONObject running = runningOf(study, now);
        if (its != null) for (int i = 0; i < its.length(); i++) {
            JSONObject it = its.optJSONObject(i);
            if (it == null || it.optBoolean("all_day")) continue;
            long s = it.optLong("start_ms", 0L), e = it.optLong("end_ms", 0L);
            if (s <= 0) s = at(today, it.optString("start"));
            if (e <= 0) e = at(today, it.optString("end"));
            if (s <= 0) continue;
            if (e <= s) e = s + 3600_000L;
            String tag = it.optString("tag", Derive.tagOf(it.optString("title")));
            JSONObject o = new JSONObject();
            o.put("start", hm(s));
            o.put("end", hm(e));
            o.put("start_ms", s);
            o.put("end_ms", e);
            o.put("title", it.optString("title"));
            o.put("tag", tag);
            long fsec = 0;
            if (tag.equals("studio")) {
                plannedStudy += (e - s) / 1000;
                for (long[] f : focusSpans) {
                    long ov = Math.min(e, f[1]) - Math.max(s, f[0]);
                    if (ov > 0) fsec += Math.min(ov / 1000, f[2] > 0 ? f[2] : ov / 1000);
                }
                o.put("focus_sec", fsec);
            }
            String st;
            if (now < s) st = "da_fare";
            else if (now < e) st = "in_corso";
            else if (tag.equals("studio")) st = fsec >= Math.min(MIN_DONE_SEC, (e - s) / 2000) ? "fatto" : (fsec > 0 ? "parziale" : "saltato");
            else if (tag.equals("allenamento")) st = trainingToday > 0 ? "fatto" : "saltato";
            else st = "passato";
            o.put("status", st);
            total++;
            if (st.equals("fatto") || st.equals("passato")) done++;
            if (st.equals("saltato")) skipped++;
            if (now >= e) passed++;
            if (st.equals("in_corso") && cur == null) cur = o;
            if (st.equals("da_fare") && next == null) next = o;
            items.put(o);
        }
        JSONObject p = new JSONObject();
        p.put("from", plan == null ? "none" : plan.optString("from", "none"));
        p.put("items", items);
        p.put("total", total);
        p.put("passed", passed);
        p.put("done", done);
        p.put("skipped", skipped);
        p.put("left", total - passed);
        p.put("pct", total == 0 ? 0 : Math.round(passed * 100f / total));
        if (cur != null) p.put("current", cur);
        if (next != null) {
            p.put("next", next);
            p.put("next_in_min", Math.max(0, (next.optLong("start_ms") - now) / 60_000L));
        }
        out.put("plan", p);

        // ---- studio e allenamento di oggi
        JSONObject sd = new JSONObject();
        long sec = study == null ? 0 : study.optLong("today_sec");
        int goal = study == null ? 300 : study.optInt("goal_min", 300);
        sd.put("sec", sec);
        sd.put("goal_min", goal);
        sd.put("pct", Math.round(sec * 100f / Math.max(60, goal * 60L)));
        sd.put("planned_sec", plannedStudy);
        sd.put("sessions", study == null ? 0 : study.optInt("sessions_today"));
        sd.put("distractions", study == null ? 0 : study.optInt("distractions_today"));
        if (running != null) sd.put("running", running);
        out.put("study", sd);
        JSONObject tr = new JSONObject();
        tr.put("sessions", trainingToday);
        tr.put("done", trainingToday > 0);
        if (trainingName != null) tr.put("last", trainingName);
        out.put("training", tr);

        out.put("summary_it", summary(out, now));
        return out;
    }

    // ================================================================ una riga del registro
    static JSONObject entry(String source, JSONObject e, long t, JSONObject lib) throws JSONException {
        String type = e.optString("type", "");
        String dev = source.endsWith("_pc") || source.equals("studio") || "pc".equals(e.optString("device")) ? "pc" : "telefono";
        String kind, title, detail = "";
        long end = e.optLong("end", 0L);
        if (end > 0 && end < 100000000000L) end *= 1000L;
        if ((source.equals("focus") || source.equals("focus_pc")) && (type.isEmpty() || type.equals("session"))) {
            if (e.optBoolean("mirror")) return null; // il PC segue la sessione del telefono: già contata
            kind = "studio";
            String subj = e.optString("subject", "");
            title = subj.isEmpty() ? e.optString("title", "Sessione di studio") : subj;
            long fs = e.optLong("focus_sec", 0L);
            detail = Fmt.hm(fs) + " di concentrazione" + (e.optBoolean("completed", true) ? "" : " · interrotta");
            int dis = e.optInt("distractions", 0);
            if (dis > 0) detail += " · " + dis + (dis == 1 ? " uscita" : " uscite");
            if (!subj.isEmpty() && !e.optString("title").isEmpty()) detail = e.optString("title") + " · " + detail;
        } else if (source.equals("training")) {
            kind = "allenamento";
            JSONObject b = Derive.brief(e, lib);
            title = b.optString("name", "Allenamento");
            detail = b.optLong("dur_min") + " min";
            if (b.has("rpe")) detail += " · RPE " + b.optInt("rpe");
            if (b.optJSONArray("records") != null) detail += " · record: " + Export.join(b.optJSONArray("records"));
        } else if (source.equals("studio") && type.equals("quiz")) {
            kind = "ripasso";
            String mode = e.optString("mode", "interroga");
            title = capital(mode) + " · " + e.optString("exam", "");
            detail = e.optInt("questions") + (e.optInt("questions") == 1 ? " domanda" : " domande") + " · " + e.optInt("pct_correct") + "% giuste";
            if (e.has("vote")) detail += " · voto " + e.optString("vote") + "/30" + (e.optBoolean("lode") ? " e lode" : "");
        } else if (type.equals("note")) {
            kind = "nota";
            title = "Nota";
            detail = e.optString("text");
        } else if (type.equals("command")) {
            kind = "domanda"; // una domanda a Jarvis Voce: non è una cosa fatta, la conto a parte
            title = "Chiesto a Jarvis: " + e.optString("said", e.optString("intent", ""));
            detail = "";
        } else if (type.equals("action")) {
            kind = "azione";
            title = e.optString("log", e.optString("text", "Azione"));
            detail = e.optString("detail", "");
        } else {
            kind = source.equals("sveglia") ? "sveglia" : "attivita";
            title = firstText(e, "log", "title", "text", "label", "name");
            if (title.isEmpty()) title = type.isEmpty() ? Derive.sourceTitle(source) : capital(type.replace('_', ' '));
            detail = e.optString("detail", "");
        }
        if (!e.optString("log").isEmpty() && !kind.equals("azione") && !kind.equals("attivita") && !kind.equals("sveglia")) {
            detail = e.optString("log");
        }
        JSONObject o = new JSONObject();
        o.put("id", source + ":" + e.optString("id"));
        o.put("at", t);
        o.put("time", hm(t));
        if (end > t) {
            o.put("end", end);
            o.put("end_time", hm(end));
        }
        o.put("source", source);
        o.put("app", Derive.sourceTitle(source));
        o.put("device", dev);
        o.put("kind", kind);
        o.put("title", cut(title, 90));
        if (!detail.isEmpty()) o.put("detail", cut(detail, 160));
        o.put("text", cut(title + (detail.isEmpty() ? "" : " — " + detail), 200));
        return o;
    }

    // ================================================================ testo per Voce e per Claude
    static String summary(JSONObject d, long now) throws JSONException {
        StringBuilder b = new StringBuilder();
        b.append("Sono le ").append(hm(now)).append(". ");
        JSONObject p = d.getJSONObject("plan");
        int tot = p.optInt("total");
        if (tot == 0) {
            b.append("Oggi non hai impegni nel piano. ");
        } else {
            b.append("Piano: ").append(p.optInt("passed")).append(" impegni su ").append(tot).append(" passati");
            int dn = p.optInt("done"), sk = p.optInt("skipped");
            if (p.optInt("passed") > 0) {
                b.append(" (").append(dn).append(dn == 1 ? " fatto" : " fatti");
                if (sk > 0) b.append(", ").append(sk).append(sk == 1 ? " saltato" : " saltati");
                b.append(")");
            }
            b.append(". ");
            JSONObject cur = p.optJSONObject("current"), nx = p.optJSONObject("next");
            if (cur != null) b.append("Adesso: ").append(cur.optString("title")).append(" fino alle ").append(cur.optString("end")).append(". ");
            if (nx != null) b.append("Dopo: ").append(nx.optString("title")).append(" alle ").append(nx.optString("start")).append(". ");
            else if (cur == null) b.append("Per oggi gli impegni sono finiti. ");
        }
        JSONObject s = d.getJSONObject("study");
        b.append("Studio: ").append(Fmt.hm(s.optLong("sec"))).append(" su ").append(Fmt.hm(s.optInt("goal_min") * 60L))
                .append(" (").append(s.optInt("pct")).append("%)");
        int ses = s.optInt("sessions");
        if (ses > 0) b.append(", ").append(ses).append(ses == 1 ? " sessione" : " sessioni");
        b.append(". ");
        JSONObject run = s.optJSONObject("running");
        if (run != null) b.append("In corso: ").append(run.optString("subject", run.optString("title", "sessione")))
                .append("pc".equals(run.optString("device")) ? " sul PC" : "").append(". ");
        JSONObject t = d.getJSONObject("training");
        b.append(t.optBoolean("done") ? "Allenamento fatto" + (t.has("last") ? " (" + t.optString("last") + ")" : "") + ". " : "Allenamento non ancora registrato. ");
        int n = d.getJSONArray("timeline").length();
        b.append(n == 0 ? "Nessuna attività registrata oggi." : n + (n == 1 ? " attività registrata" : " attività registrate") + " dalle app Jarvis.");
        return b.toString();
    }

    /** Sezione Markdown per il riassunto a Claude. */
    static void markdown(StringBuilder b, JSONObject d) throws JSONException {
        if (d == null) return;
        b.append("\n## Giornata di oggi (").append(d.optString("weekday")).append(" ").append(Export.shortDate(d.optString("date"))).append(")\n");
        b.append(d.optString("summary_it")).append("\n");
        JSONArray items = d.getJSONObject("plan").optJSONArray("items");
        if (items != null && items.length() > 0) {
            b.append("\n### Piano di oggi\n");
            for (int i = 0; i < items.length(); i++) {
                JSONObject o = items.getJSONObject(i);
                b.append("- ").append(o.optString("start")).append("–").append(o.optString("end")).append(" ").append(o.optString("title"))
                        .append(" · ").append(statusLabel(o.optString("status"))).append("\n");
            }
        }
        JSONArray tl = d.optJSONArray("timeline");
        if (tl != null && tl.length() > 0) {
            b.append("\n### Registro della giornata\n");
            for (int i = Math.max(0, tl.length() - 25); i < tl.length(); i++) {
                JSONObject o = tl.getJSONObject(i);
                b.append("- ").append(o.optString("time")).append(" (").append(o.optString("app")).append("): ").append(o.optString("text")).append("\n");
            }
        }
    }

    public static String statusLabel(String s) {
        switch (s) {
            case "fatto": return "fatto";
            case "parziale": return "fatto in parte";
            case "saltato": return "saltato";
            case "in_corso": return "in corso";
            case "da_fare": return "da fare";
            default: return "passato";
        }
    }

    // ================================================================ aiuti
    static JSONObject runningOf(JSONObject study, long now) throws JSONException {
        JSONObject r = study == null ? null : study.optJSONObject("running");
        if (r == null) return null;
        long ends = r.optLong("ends_at", 0L);
        if (ends > 0 && ends < now - 15 * 60_000L) return null; // sessione finita da un pezzo: non è più in corso
        return r;
    }

    static String phase(int h) {
        if (h < 5) return "notte";
        if (h < 13) return "mattina";
        if (h < 18) return "pomeriggio";
        return "sera";
    }

    static long startOfDay(long ms) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(ms);
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    /** "2026-12-16" + "13:30" → millisecondi, 0 se non si legge. */
    static long at(String ymd, String hhmm) {
        if (hhmm == null || !hhmm.matches("\\d{1,2}:\\d{2}")) return 0L;
        long d = Derive.parseDay(ymd);
        if (d == 0) return 0L;
        String[] x = hhmm.split(":");
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(d);
        c.set(Calendar.HOUR_OF_DAY, Integer.parseInt(x[0]));
        c.set(Calendar.MINUTE, Integer.parseInt(x[1]));
        return c.getTimeInMillis();
    }

    static String hm(long ms) {
        return new SimpleDateFormat("HH:mm", Locale.ITALIAN).format(new Date(ms));
    }

    static String firstText(JSONObject e, String... keys) {
        for (String k : keys) {
            Object v = e.opt(k);
            if (v instanceof String && !((String) v).trim().isEmpty()) return ((String) v).trim();
        }
        return "";
    }

    static String capital(String s) {
        if (s == null || s.isEmpty()) return "";
        return s.substring(0, 1).toUpperCase(Locale.ITALIAN) + s.substring(1);
    }

    static String cut(String s, int n) {
        if (s == null) return "";
        s = s.replace('\n', ' ').trim();
        return s.length() <= n ? s : s.substring(0, n - 1) + "…";
    }
}
