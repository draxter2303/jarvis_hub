package com.draxter.jarvishub;

import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Esportazione dei dati raccolti, per Claude e per le future app .exe.
 *
 *  - jarvis_hub.json: formato "jarvis.hub/1" (fonti + riassunti calcolati + riassunto in italiano)
 *  - jarvis_hub.md:   riassunto leggibile, pensato da incollare o mandare a Claude
 *
 * Ogni volta che arrivano dati i file vengono riscritti nella cartella dell'app e,
 * se l'hai scelto, nel file di sincronizzazione (per esempio su Google Drive).
 */
public final class Export {

    private Export() {}

    public static final String SCHEMA = "jarvis.hub/1";
    public static final String VERSION = "1.4";
    static final int EXPORT_EVENTS = 400;

    private static HandlerThread thread;
    private static Handler handler;

    private static synchronized Handler handler() {
        if (handler == null) {
            thread = new HandlerThread("jarvis-export");
            thread.start();
            handler = new Handler(thread.getLooper());
        }
        return handler;
    }

    /** Riscrive i file tra 1,5 secondi (più arrivi ravvicinati = una sola scrittura). */
    public static void scheduleWrite(final Context c) {
        final Context app = c.getApplicationContext();
        Handler h = handler();
        h.removeCallbacksAndMessages("write");
        h.postAtTime(new Runnable() {
            @Override
            public void run() { writeNow(app); }
        }, "write", android.os.SystemClock.uptimeMillis() + 1500);
    }

    /** Lavoro in background generico (stesso thread delle scritture). */
    public static void background(Runnable r) { handler().post(r); }

    // ================================================================ costruzione
    public static JSONObject build(Context c) throws JSONException {
        HubStore store = new HubStore(c);
        long now = System.currentTimeMillis();
        JSONObject out = new JSONObject();
        out.put("schema", SCHEMA);
        out.put("generated_at", iso(now));
        out.put("generated_at_ms", now);
        JSONObject hub = new JSONObject();
        hub.put("app", "Jarvis Hub");
        hub.put("version", VERSION);
        hub.put("device", Build.MANUFACTURER + " " + Build.MODEL);
        out.put("hub", hub);
        out.put("owner", "Draxter");

        JSONObject derived = new JSONObject();
        derived.put("plan", Derive.plan(store));
        derived.put("study", Derive.study(store));
        derived.put("archive", Derive.archive(store));
        derived.put("notes", Derive.notes(store, 15));
        derived.put("training", Derive.training(store));
        derived.put("history", history(store, now));
        derived.put("day", Day.compute(store, derived.getJSONObject("plan"), derived.getJSONObject("study"), now));
        out.put("derived", derived);
        out.put("summary_it", markdown(derived, now));

        JSONObject sources = new JSONObject();
        List<String> names = store.sourceNames();
        for (String n : names) {
            JSONObject s = store.source(n);
            if (s == null) continue;
            JSONArray ev = s.optJSONArray("events");
            if (ev != null && ev.length() > EXPORT_EVENTS) {
                JSONArray cut = new JSONArray();
                for (int i = ev.length() - EXPORT_EVENTS; i < ev.length(); i++) cut.put(ev.get(i));
                s.put("events", cut);
                s.put("events_truncated", ev.length() - EXPORT_EVENTS);
            }
            sources.put(n, s);
        }
        out.put("sources", sources);
        return out;
    }

    /** Storici compatti (12 settimane, serie delle skill) per Claude e per le altre app. */
    static JSONObject history(HubStore store, long now) throws JSONException {
        JSONObject h = new JSONObject();
        long[] mons = History.lastMondays(12, now);
        JSONArray weeks = new JSONArray();
        for (long m : mons) weeks.put(Derive.dayKey(m));
        h.put("weeks", weeks);
        History.Study st = History.study(store.studySource());
        if (st.has) {
            JSONArray w = new JSONArray();
            for (long x : st.weeks(12, now)) w.put(x / 60);
            h.put("study_min_per_week", w);
            JSONArray d = new JSONArray();
            for (long x : st.lastDays(30, now)) d.put(x / 60);
            h.put("study_min_last30", d);
            h.put("study_streak_record", st.bestStreak());
        }
        History.Training tr = History.training(store.source("training"), now);
        if (tr.has) {
            JSONArray c = new JSONArray(), l = new JSONArray();
            for (int x : tr.weekCounts(12, now)) c.put(x);
            for (double x : tr.weekLoad(12, now)) l.put(Math.round(x));
            h.put("training_per_week", c);
            h.put("training_load_per_week", l);
            JSONObject sk = new JSONObject();
            for (String[] s : Derive.SKILLS) {
                History.Exercise x = tr.exercise(s[0]);
                JSONArray pts = new JSONArray();
                for (int i = Math.max(0, x.n() - 20); i < x.n(); i++) {
                    History.Point p = x.pts.get(i);
                    pts.put(new JSONArray().put(p.label).put(p.v));
                }
                JSONObject o = new JSONObject();
                o.put("unit", x.unit);
                o.put("trend", x.trend());
                o.put("points", pts);
                sk.put(s[0], o);
            }
            h.put("skill_series", sk);
        }
        return h;
    }

    static String iso(long ms) {
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssZ", Locale.US);
        f.setTimeZone(TimeZone.getDefault());
        String s = f.format(new Date(ms));
        return s.substring(0, s.length() - 2) + ":" + s.substring(s.length() - 2);
    }

    // ================================================================ riassunto per Claude
    public static String markdown(JSONObject d, long now) throws JSONException {
        StringBuilder b = new StringBuilder();
        b.append("# Jarvis Hub · dati di Draxter\n");
        b.append("Aggiornato: ").append(new SimpleDateFormat("EEEE d MMMM yyyy, HH:mm", Locale.ITALIAN).format(new Date(now))).append("\n");
        Day.markdown(b, d.optJSONObject("day"));

        // ---- piano
        JSONObject p = d.getJSONObject("plan");
        String from = p.optString("from");
        b.append("\n## Piano della settimana");
        b.append(from.equals("plan") ? " (app di pianificazione)" : from.equals("calendar") ? " (Google Calendar)" : "").append("\n");
        JSONArray week = p.optJSONArray("week");
        if (week == null || week.length() == 0) {
            b.append("Nessun dato: concedi il calendario a Jarvis Hub o manda il piano dall'app di pianificazione.\n");
        } else {
            for (int i = 0; i < week.length(); i++) {
                JSONObject day = week.getJSONObject(i);
                JSONArray its = day.optJSONArray("items");
                b.append("- **").append(day.optString("weekday")).append(" ").append(shortDate(day.optString("date"))).append("**: ");
                if (its == null || its.length() == 0) { b.append("—\n"); continue; }
                for (int k = 0; k < its.length(); k++) {
                    JSONObject it = its.getJSONObject(k);
                    if (k > 0) b.append(" · ");
                    String st = it.optString("start", "");
                    if (!st.isEmpty()) b.append(st).append(it.optString("end", "").isEmpty() ? "" : "–" + it.optString("end")).append(" ");
                    b.append(it.optString("title"));
                }
                b.append("\n");
            }
        }

        // ---- studio
        JSONObject s = d.getJSONObject("study");
        b.append("\n## Studio (Jarvis Focus").append("telefono+pc".equals(s.optString("devices")) ? ", telefono e PC" : "").append(")\n");
        if (!s.optBoolean("has_data")) {
            b.append("Ancora nessun dato da Jarvis Focus.\n");
        } else {
            b.append("- Oggi: ").append(Fmt.hm(s.optLong("today_sec"))).append(" su ").append(Fmt.hm(s.optInt("goal_min", 300) * 60L))
                    .append(" di obiettivo · ").append(s.optInt("sessions_today")).append(" sessioni · ")
                    .append(s.optInt("distractions_today")).append(" uscite dall'app\n");
            b.append("- Settimana (da lunedì): ").append(Fmt.hm(s.optLong("week_sec"))).append(" · giorni di fila: ").append(s.optInt("streak_days")).append("\n");
            JSONArray l7 = s.optJSONArray("last7");
            if (l7 != null) {
                b.append("- Ultimi 7 giorni: ");
                for (int i = 0; i < l7.length(); i++) {
                    JSONObject o = l7.getJSONObject(i);
                    if (i > 0) b.append(" · ");
                    b.append(o.optString("weekday")).append(" ").append(Fmt.hm(o.optLong("sec")));
                }
                b.append("\n");
            }
            JSONObject bs = s.optJSONObject("by_subject_7d");
            if (bs != null && bs.length() > 0) {
                b.append("- Per materia (7 giorni): ");
                Iterator<String> it = bs.keys();
                boolean first = true;
                while (it.hasNext()) {
                    String k = it.next();
                    if (!first) b.append(" · ");
                    first = false;
                    b.append(k).append(" ").append(Fmt.hm(bs.optLong(k)));
                }
                b.append("\n");
            }
        }

        // ---- sistema di studio (Studio Link)
        JSONObject ar = d.optJSONObject("archive");
        if (ar != null && ar.optBoolean("has_data")) {
            b.append("\n## Sistema di studio (Claude Code, da Studio Link)\n");
            JSONObject tt = ar.optJSONObject("totals");
            if (tt != null) b.append("- Domande: ").append(tt.optInt("questions")).append(" · corrette ").append(tt.optInt("pct_correct")).append("%")
                    .append(" · argomenti interrogati ").append(tt.optInt("topics_asked")).append("/").append(tt.optInt("topics_total")).append("\n");
            JSONArray ex = ar.optJSONArray("exams");
            if (ex != null) for (int i = 0; i < ex.length(); i++) {
                JSONObject e = ex.getJSONObject(i);
                b.append("- **").append(e.optString("name")).append("**: ");
                if (e.optBoolean("exam_passed")) b.append("appello passato (").append(e.optString("exam_date")).append(")");
                else if (e.has("days_left")) b.append("appello tra ").append(e.optInt("days_left")).append(" giorni (").append(e.optString("exam_date")).append(")");
                b.append(" · ").append(e.optInt("questions")).append(" domande, ").append(e.optInt("pct_correct")).append("% corrette");
                JSONArray w = e.optJSONArray("weakest");
                if (w != null && w.length() > 0) {
                    b.append(" · più deboli: ");
                    for (int k = 0; k < w.length(); k++) {
                        if (k > 0) b.append(", ");
                        b.append(w.getJSONObject(k).optString("code")).append(" ").append(w.getJSONObject(k).optString("title"));
                    }
                }
                b.append("\n");
            }
            b.append("- Argomenti da ripassare: ").append(ar.optInt("due_count")).append("\n");
        }

        // ---- note dettate
        JSONArray nn = d.optJSONArray("notes");
        if (nn != null && nn.length() > 0) {
            b.append("\n## Note dettate a Jarvis\n");
            for (int i = 0; i < Math.min(8, nn.length()); i++) {
                JSONObject o = nn.getJSONObject(i);
                b.append("- ").append(new SimpleDateFormat("d/M HH:mm", Locale.ITALIAN).format(new Date(o.optLong("at"))))
                        .append(" (").append(o.optString("device")).append("): ").append(o.optString("text")).append("\n");
            }
        }

        // ---- allenamento
        JSONObject t = d.getJSONObject("training");
        b.append("\n## Allenamento (Diario: calisthenics e palestra)\n");
        if (!t.optBoolean("has_data")) {
            b.append("Ancora nessun dato dal Diario allenamenti.\n");
        } else {
            if (t.has("plan_week")) b.append("- Settimana del piano di 12: ").append(t.optInt("plan_week")).append("\n");
            b.append("- Questa settimana: ").append(t.optInt("week_count")).append(" allenamenti, ").append(Fmt.hm(t.optLong("week_sec")));
            if (t.has("week_avg_rpe")) b.append(", sforzo medio ").append(Fmt.num(t.optDouble("week_avg_rpe"))).append("/10");
            b.append("\n");
            JSONArray sk = t.optJSONArray("skills");
            if (sk != null) {
                b.append("- Record skill: ");
                for (int i = 0; i < sk.length(); i++) {
                    JSONObject o = sk.getJSONObject(i);
                    if (i > 0) b.append(" · ");
                    b.append(o.optString("name")).append(" ");
                    b.append(o.has("best") ? Fmt.num(o.optDouble("best")) + " " + o.optString("unit") : "—");
                }
                b.append("\n");
            }
            JSONArray rec = t.optJSONArray("recent");
            if (rec != null && rec.length() > 0) {
                b.append("\n### Ultimi allenamenti\n");
                for (int i = 0; i < Math.min(5, rec.length()); i++) {
                    JSONObject o = rec.getJSONObject(i);
                    b.append("- **").append(o.optString("weekday")).append(" ").append(shortDate(o.optString("date"))).append(" · ")
                            .append(o.optString("name")).append("** · ").append(o.optLong("dur_min")).append("'");
                    if (o.has("rpe")) b.append(" · RPE ").append(o.optInt("rpe"));
                    if (o.optJSONArray("records") != null) b.append(" · record: ").append(join(o.optJSONArray("records")));
                    b.append("\n");
                    JSONArray ex = o.optJSONArray("exercises");
                    if (ex != null) for (int k = 0; k < ex.length(); k++) {
                        JSONObject x = ex.getJSONObject(k);
                        b.append("  - ").append(x.optString("exercise")).append(": ").append(x.optString("sets")).append("\n");
                    }
                    if (o.has("note")) b.append("  - Note: ").append(o.optString("note")).append("\n");
                }
            }
        }
        return b.toString();
    }

    static String shortDate(String ymd) {
        long t = Derive.parseDay(ymd);
        return t == 0 ? ymd : new SimpleDateFormat("d/M", Locale.ITALIAN).format(new Date(t));
    }

    static String join(JSONArray a) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < a.length(); i++) {
            if (i > 0) b.append(", ");
            b.append(a.optString(i));
        }
        return b.toString();
    }

    // ================================================================ scrittura
    /** Cartella dove stanno sempre gli ultimi file (Android/data/com.draxter.jarvishub/files). */
    public static File dir(Context c) {
        File d = c.getExternalFilesDir(null);
        if (d == null) d = new File(c.getFilesDir(), "export");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    public static File jsonFile(Context c) { return new File(dir(c), "jarvis_hub.json"); }

    public static File mdFile(Context c) { return new File(dir(c), "jarvis_hub.md"); }

    /** Ricostruisce l'esportazione e la scrive ovunque serva. */
    public static synchronized JSONObject writeNow(Context c) {
        HubStore store = new HubStore(c);
        JSONObject ex;
        try {
            ex = build(c);
            String json = ex.toString(1);
            writeFile(jsonFile(c), json);
            writeFile(mdFile(c), ex.optString("summary_it"));
            store.setExportAt(System.currentTimeMillis());
            writeWidget(c, store);
            String uri = store.syncUri();
            if (uri != null) {
                try {
                    writeUri(c, Uri.parse(uri), json);
                    store.setSyncResult(true, null);
                } catch (Exception e) {
                    store.setSyncResult(false, e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
                }
            }
            return ex;
        } catch (Exception e) {
            store.log("hub", "Esportazione", false, "Esportazione non riuscita: " + e.getMessage());
            return null;
        }
    }

    public static File widgetFile(Context c) { return new File(dir(c), Widget.FILE); }

    /** Scrive jarvis_widget.json in locale e, se è stato scelto, nel file su Google Drive. */
    static void writeWidget(Context c, HubStore store) {
        String txt;
        try {
            txt = Widget.text(Widget.build(store, System.currentTimeMillis()));
        } catch (Exception e) {
            store.setWidgetResult(false, "calcolo non riuscito: " + e.getMessage(), 0);
            return;
        }
        int bytes = txt.getBytes(HubStore.UTF8).length;
        if (bytes > Widget.MAX_BYTES) {
            store.setWidgetResult(false, "file troppo grande (" + bytes + " byte)", bytes);
            return;
        }
        try {
            writeFile(widgetFile(c), txt);
        } catch (IOException ignored) {}
        String uri = store.widgetUri();
        if (uri == null) return;
        try {
            writeUri(c, Uri.parse(uri), txt);
            store.setWidgetResult(true, null, bytes);
        } catch (Exception e) {
            store.setWidgetResult(false, e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage(), bytes);
        }
    }

    /** Scrive solo i file locali (veloce, senza toccare il file sincronizzato). */
    public static synchronized boolean writeLocal(Context c) {
        try {
            JSONObject ex = build(c);
            writeFile(jsonFile(c), ex.toString(1));
            writeFile(mdFile(c), ex.optString("summary_it"));
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    static void writeFile(File f, String s) throws IOException {
        File tmp = new File(f.getPath() + ".tmp");
        FileOutputStream o = new FileOutputStream(tmp);
        try {
            o.write(s.getBytes(HubStore.UTF8));
        } finally {
            o.close();
        }
        if (!tmp.renameTo(f)) throw new IOException("rinomina non riuscita");
    }

    static void writeUri(Context c, Uri u, String s) throws IOException {
        OutputStream o;
        try {
            o = c.getContentResolver().openOutputStream(u, "wt");
        } catch (Exception e) {
            o = c.getContentResolver().openOutputStream(u, "w");
        }
        if (o == null) throw new IOException("file non raggiungibile");
        try {
            o.write(s.getBytes(HubStore.UTF8));
            o.flush();
        } finally {
            o.close();
        }
    }
}
