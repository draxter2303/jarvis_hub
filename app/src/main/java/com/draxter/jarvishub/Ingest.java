package com.draxter.jarvishub;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Riceve i dati dalle altre app e li salva nelle fonti.
 *
 * Formati accettati:
 *  - pacchetto "jarvis.packet/1" (vedi PROTOCOLLO.md), anche più pacchetti in un array;
 *  - backup del Diario allenamenti ({"v":2, "sessions":[...]});
 *  - esportazione completa di Jarvis Hub ("jarvis.hub/1"), per ripristinare un backup.
 */
public final class Ingest {

    private Ingest() {}

    public static final int MAX_BYTES = 4 * 1024 * 1024;
    public static final int MAX_EVENTS = 3000;

    public static final class Result {
        public boolean ok;
        public String message = "";
        public final List<String> sources = new ArrayList<>();
        public int events, snapshots;

        public String sourcesLabel() {
            StringBuilder b = new StringBuilder();
            for (String s : sources) {
                if (b.length() > 0) b.append(", ");
                b.append(Derive.sourceTitle(s));
            }
            return b.toString();
        }
    }

    /** Punto d'ingresso unico: testo JSON da qualsiasi canale. {@code from} = pacchetto o "condivisione", "wifi:ip"... */
    public static Result text(HubStore store, String json, String from) {
        Result r = new Result();
        if (json == null || json.trim().isEmpty()) {
            r.message = "Nessun dato ricevuto.";
            store.log(from, null, false, r.message);
            return r;
        }
        if (json.length() > MAX_BYTES) {
            r.message = "Dati troppo grandi (max 4 MB): manda solo gli eventi nuovi.";
            store.log(from, null, false, r.message);
            return r;
        }
        Object root;
        try {
            root = new JSONTokener(json.trim()).nextValue();
        } catch (JSONException e) {
            r.message = "Non è un JSON valido.";
            store.log(from, null, false, r.message);
            return r;
        }
        try {
            if (root instanceof JSONArray) {
                JSONArray a = (JSONArray) root;
                for (int i = 0; i < a.length(); i++) {
                    JSONObject o = a.optJSONObject(i);
                    if (o != null) one(store, o, from, r);
                }
            } else if (root instanceof JSONObject) {
                JSONObject o = (JSONObject) root;
                JSONArray packets = o.optJSONArray("packets");
                if (packets != null) {
                    for (int i = 0; i < packets.length(); i++) {
                        JSONObject p = packets.optJSONObject(i);
                        if (p != null) one(store, p, from, r);
                    }
                } else {
                    one(store, o, from, r);
                }
            } else {
                throw new IllegalArgumentException("Formato non riconosciuto.");
            }
            r.ok = !r.sources.isEmpty();
            if (r.ok) {
                r.message = "Ricevuto: " + r.sourcesLabel()
                        + (r.events > 0 ? " · " + r.events + (r.events == 1 ? " evento" : " eventi") : "")
                        + (r.snapshots > 0 ? " · stato aggiornato" : "");
            } else if (r.message.isEmpty()) {
                r.message = "Nessun dato utile nel messaggio.";
            }
        } catch (Exception e) {
            r.ok = false;
            r.message = e.getMessage() == null ? "Errore nella lettura dei dati." : e.getMessage();
        }
        store.log(from, r.sourcesLabel(), r.ok, r.message);
        if (r.ok) Export.scheduleWrite(store.context());
        return r;
    }

    private static void one(HubStore store, JSONObject o, String from, Result r) throws Exception {
        String schema = o.optString("schema", "");
        if (schema.startsWith("jarvis.packet/")) {
            packet(store, o, from, r);
        } else if (schema.startsWith("jarvis.hub/")) {
            restore(store, o, from, r);
        } else if (o.optJSONArray("sessions") != null && (o.has("v") || o.has("exported") || o.has("meta"))) {
            packet(store, fromDiarioBackup(o), from, r);
        } else {
            throw new IllegalArgumentException("Formato non riconosciuto: manca \"schema\": \"jarvis.packet/1\".");
        }
    }

    /** Il backup del Diario diventa un pacchetto della fonte "training". */
    static JSONObject fromDiarioBackup(JSONObject b) throws JSONException {
        JSONObject p = new JSONObject();
        p.put("schema", "jarvis.packet/1");
        p.put("source", "training");
        p.put("app", "Diario allenamenti");
        p.put("app_version", "backup v" + b.optInt("v", 1));
        JSONObject snap = new JSONObject();
        JSONObject meta = b.optJSONObject("meta");
        if (meta != null && meta.has("start")) snap.put("plan_start", meta.optString("start"));
        if (b.optJSONObject("goals") != null) snap.put("goals", b.optJSONObject("goals"));
        if (b.has("exported")) snap.put("backup_exported", b.optString("exported"));
        JSONArray ss = b.optJSONArray("sessions");
        snap.put("sessions_total", ss == null ? 0 : ss.length());
        p.put("snapshot", snap);
        p.put("snapshot_merge", true);
        p.put("events", ss == null ? new JSONArray() : ss);
        return p;
    }

    private static void packet(HubStore store, JSONObject p, String from, Result r) throws Exception {
        String name = p.optString("source", "");
        if (!HubStore.validName(name)) throw new IllegalArgumentException("Campo \"source\" mancante o non valido.");
        synchronized (HubStore.LOCK) {
            JSONObject cur = store.source(name);
            if (cur == null) {
                cur = new JSONObject();
                cur.put("source", name);
                cur.put("snapshot", new JSONObject());
                cur.put("events", new JSONArray());
            }
            boolean changed = false;

            JSONObject snap = p.optJSONObject("snapshot");
            if (snap != null) {
                if (p.optBoolean("snapshot_merge", false)) {
                    JSONObject old = cur.optJSONObject("snapshot");
                    if (old == null) old = new JSONObject();
                    Iterator<String> it = snap.keys();
                    while (it.hasNext()) {
                        String k = it.next();
                        old.put(k, snap.get(k));
                    }
                    cur.put("snapshot", old);
                } else {
                    cur.put("snapshot", snap);
                }
                r.snapshots++;
                changed = true;
            }

            JSONArray ev = p.optJSONArray("events");
            JSONArray del = p.optJSONArray("delete");
            if ((ev != null && ev.length() > 0) || (del != null && del.length() > 0)) {
                int n = mergeEvents(cur, ev, del);
                r.events += n;
                changed = true;
            }

            if (!changed) throw new IllegalArgumentException("Il pacchetto non contiene né \"snapshot\" né \"events\".");

            cur.put("app", p.optString("app", cur.optString("app", HubStore.appName(from))));
            if (p.has("app_version")) cur.put("app_version", p.optString("app_version"));
            if (p.has("sent_at")) cur.put("sent_at", p.opt("sent_at"));
            cur.put("from", from);
            cur.put("updated_at", System.currentTimeMillis());
            store.saveSource(name, cur);
        }
        if (!r.sources.contains(name)) r.sources.add(name);
    }

    /** Aggiunge o sostituisce gli eventi per "id", toglie quelli in "delete", tiene i più recenti. */
    static int mergeEvents(JSONObject cur, JSONArray ev, JSONArray del) throws JSONException {
        Map<String, JSONObject> byId = new LinkedHashMap<>();
        JSONArray old = cur.optJSONArray("events");
        if (old != null) for (int i = 0; i < old.length(); i++) {
            JSONObject e = old.optJSONObject(i);
            if (e != null) byId.put(e.optString("id", "old_" + i), e);
        }
        int n = 0;
        if (ev != null) for (int i = 0; i < ev.length(); i++) {
            JSONObject e = ev.optJSONObject(i);
            if (e == null) continue;
            String id = e.optString("id", "");
            if (id.isEmpty()) {
                id = "ev_" + eventTime(e) + "_" + Integer.toHexString(e.toString().hashCode());
                e.put("id", id);
            }
            byId.put(id, e);
            n++;
        }
        if (del != null) for (int i = 0; i < del.length(); i++) {
            if (byId.remove(del.optString(i)) != null) n++;
        }
        List<JSONObject> list = new ArrayList<>(byId.values());
        Collections.sort(list, new Comparator<JSONObject>() {
            @Override
            public int compare(JSONObject a, JSONObject b) {
                long x = eventTime(a), y = eventTime(b);
                return x < y ? -1 : (x == y ? 0 : 1);
            }
        });
        int from = Math.max(0, list.size() - MAX_EVENTS);
        JSONArray out = new JSONArray();
        for (int i = from; i < list.size(); i++) out.put(list.get(i));
        cur.put("events", out);
        return n;
    }

    /** Istante di un evento: "start" o "t" in millisecondi, oppure "date" (aaaa-mm-gg). */
    public static long eventTime(JSONObject e) {
        long t = e.optLong("start", 0L);
        if (t <= 0) t = e.optLong("t", 0L);
        if (t <= 0) t = e.optLong("time", 0L);
        if (t > 0 && t < 100000000000L) t *= 1000L; // secondi → millisecondi
        if (t <= 0) t = Derive.parseDay(e.optString("date", ""));
        return t;
    }

    /** Ripristina un'esportazione completa di Jarvis Hub. */
    private static void restore(HubStore store, JSONObject o, String from, Result r) throws Exception {
        JSONObject sources = o.optJSONObject("sources");
        if (sources == null) throw new IllegalArgumentException("Esportazione senza fonti.");
        Iterator<String> it = sources.keys();
        while (it.hasNext()) {
            String name = it.next();
            JSONObject s = sources.optJSONObject(name);
            if (s == null || !HubStore.validName(name)) continue;
            JSONObject p = new JSONObject();
            p.put("schema", "jarvis.packet/1");
            p.put("source", name);
            p.put("app", s.optString("app", name));
            if (s.optJSONObject("snapshot") != null) p.put("snapshot", s.optJSONObject("snapshot"));
            if (s.optJSONArray("events") != null) p.put("events", s.optJSONArray("events"));
            if (p.has("snapshot") || p.has("events")) packet(store, p, from, r);
        }
    }
}
