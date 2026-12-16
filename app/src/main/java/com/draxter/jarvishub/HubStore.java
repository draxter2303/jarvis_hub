package com.draxter.jarvishub;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Archivio di Jarvis Hub: impostazioni, app autorizzate, registro e i dati di ogni fonte.
 * Ogni fonte (focus, plan, training, calendar, ...) è un file JSON in files/sources/.
 */
public final class HubStore {

    public static final Charset UTF8 = Charset.forName("UTF-8");
    static final Object LOCK = new Object();

    /** App Jarvis che possono mandare dati senza conferma. */
    public static final String[] DEFAULT_ALLOWED = {
            "com.draxter.jarvisfocus",   // Jarvis Focus (modalità concentrazione)
            "com.draxter.jarvissveglia", // Jarvis Sveglia
            "it.draxter.diario",         // Diario allenamenti (scheda calisthenics e palestra)
            "com.draxter.jarvisplan",    // futura app di pianificazione settimanale
            "com.draxter.jarvishub"
    };

    /** Nomi leggibili delle app conosciute. */
    public static String appName(String pkg) {
        if (pkg == null) return "?";
        switch (pkg) {
            case "com.draxter.jarvisfocus": return "Jarvis Focus";
            case "com.draxter.jarvissveglia": return "Jarvis Sveglia";
            case "it.draxter.diario": return "Diario allenamenti";
            case "com.draxter.jarvisplan": return "Jarvis Piano";
            case "com.draxter.jarvishub": return "Jarvis Hub";
            default: return pkg;
        }
    }

    private final Context ctx;
    private final SharedPreferences sp;

    public HubStore(Context c) {
        ctx = c.getApplicationContext();
        sp = ctx.getSharedPreferences("jarvis_hub", Context.MODE_PRIVATE);
    }

    public Context context() { return ctx; }

    // ================================================================ impostazioni
    /** Codice che le app sul PC devono mandare al server Wi-Fi. */
    public String token() {
        String t = sp.getString("token", null);
        if (t == null) t = newToken();
        return t;
    }

    public String newToken() {
        String alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"; // niente 0/O e 1/I
        SecureRandom r = new SecureRandom();
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 10; i++) b.append(alphabet.charAt(r.nextInt(alphabet.length())));
        String t = b.toString();
        sp.edit().putString("token", t).apply();
        return t;
    }

    public static String prettyToken(String t) {
        return t.length() == 10 ? t.substring(0, 5) + "-" + t.substring(5) : t;
    }

    public boolean serverOn() { return sp.getBoolean("server_on", false); }
    public void setServerOn(boolean v) { sp.edit().putBoolean("server_on", v).apply(); }

    public boolean calendarAll() { return sp.getBoolean("cal_all", true); }
    public void setCalendarAll(boolean v) { sp.edit().putBoolean("cal_all", v).apply(); }

    public String syncUri() { return sp.getString("sync_uri", null); }
    public String syncName() { return sp.getString("sync_name", ""); }
    public void setSync(String uri, String name) {
        sp.edit().putString("sync_uri", uri).putString("sync_name", name == null ? "" : name)
                .remove("sync_err").remove("sync_at").apply();
    }

    public long syncAt() { return sp.getLong("sync_at", 0L); }
    public String syncError() { return sp.getString("sync_err", null); }
    public void setSyncResult(boolean ok, String err) {
        SharedPreferences.Editor e = sp.edit();
        if (ok) e.putLong("sync_at", System.currentTimeMillis()).remove("sync_err");
        else e.putString("sync_err", err == null ? "errore" : err);
        e.apply();
    }

    // ---- file per il widget (jarvis_widget.json su Google Drive)
    public String widgetUri() { return sp.getString("widget_uri", null); }
    public String widgetName() { return sp.getString("widget_name", ""); }
    public String widgetMime() { return sp.getString("widget_mime", ""); }
    public void setWidget(String uri, String name, String mime) {
        sp.edit().putString("widget_uri", uri).putString("widget_name", name == null ? "" : name)
                .putString("widget_mime", mime == null ? "" : mime)
                .remove("widget_err").remove("widget_at").remove("widget_bytes").apply();
    }

    public long widgetAt() { return sp.getLong("widget_at", 0L); }
    public int widgetBytes() { return sp.getInt("widget_bytes", 0); }
    public String widgetError() { return sp.getString("widget_err", null); }
    public void setWidgetResult(boolean ok, String err, int bytes) {
        SharedPreferences.Editor e = sp.edit();
        if (ok) e.putLong("widget_at", System.currentTimeMillis()).putInt("widget_bytes", bytes).remove("widget_err");
        else e.putString("widget_err", err == null ? "errore" : err);
        e.apply();
    }

    // ---- programma del secondo appello, segnato a mano nella scheda STUDIO
    public boolean programSet() { return sp.getBoolean("program_set", false); }
    public int programDone(String subject) { return sp.getInt("program_" + subject, 0); }
    public void setProgramDone(String subject, int done) {
        sp.edit().putInt("program_" + subject, Math.max(0, done)).putBoolean("program_set", true).apply();
    }

    public long exportAt() { return sp.getLong("export_at", 0L); }
    public void setExportAt(long t) { sp.edit().putLong("export_at", t).apply(); }

    public boolean flag(String k, boolean def) { return sp.getBoolean(k, def); }
    public void setFlag(String k, boolean v) { sp.edit().putBoolean(k, v).apply(); }

    // ================================================================ app autorizzate
    private Set<String> set(String key) {
        return new LinkedHashSet<>(sp.getStringSet(key, Collections.<String>emptySet()));
    }

    public boolean isAllowed(String pkg) {
        if (pkg == null) return false;
        if (set("blocked").contains(pkg)) return false;
        return Arrays.asList(DEFAULT_ALLOWED).contains(pkg) || set("allowed").contains(pkg);
    }

    public boolean isBlocked(String pkg) { return set("blocked").contains(pkg); }

    public void allow(String pkg) {
        Set<String> a = set("allowed"), p = set("pending"), b = set("blocked");
        a.add(pkg);
        p.remove(pkg);
        b.remove(pkg);
        sp.edit().putStringSet("allowed", a).putStringSet("pending", p).putStringSet("blocked", b).apply();
    }

    public void block(String pkg) {
        Set<String> a = set("allowed"), p = set("pending"), b = set("blocked");
        a.remove(pkg);
        p.remove(pkg);
        b.add(pkg);
        sp.edit().putStringSet("allowed", a).putStringSet("pending", p).putStringSet("blocked", b).apply();
    }

    public void addPending(String pkg) {
        if (pkg == null || isBlocked(pkg)) return;
        Set<String> p = set("pending");
        if (p.add(pkg)) sp.edit().putStringSet("pending", p).apply();
    }

    public List<String> pending() { return new ArrayList<>(set("pending")); }

    /** App conosciute + autorizzate a mano, nell'ordine in cui mostrarle. */
    public List<String> knownApps() {
        Set<String> s = new LinkedHashSet<>();
        for (String p : DEFAULT_ALLOWED) if (!p.equals("com.draxter.jarvishub")) s.add(p);
        s.addAll(set("allowed"));
        s.addAll(set("blocked"));
        return new ArrayList<>(s);
    }

    // ================================================================ registro
    public void log(String from, String source, boolean ok, String msg) {
        synchronized (LOCK) {
            JSONArray old = logs();
            JSONArray out = new JSONArray();
            try {
                JSONObject o = new JSONObject();
                o.put("t", System.currentTimeMillis());
                o.put("from", from);
                o.put("source", source == null ? "" : source);
                o.put("ok", ok);
                o.put("msg", msg == null ? "" : msg);
                out.put(o);
                for (int i = 0; i < old.length() && out.length() < 40; i++) out.put(old.get(i));
            } catch (JSONException ignored) {}
            sp.edit().putString("log", out.toString()).apply();
            if (ok && from != null) sp.edit().putLong("last_from_" + from, System.currentTimeMillis()).apply();
        }
    }

    public JSONArray logs() {
        try { return new JSONArray(sp.getString("log", "[]")); }
        catch (JSONException e) { return new JSONArray(); }
    }

    /** Ultima volta che un'app ha mandato dati validi (0 = mai). */
    public long lastFrom(String pkg) { return sp.getLong("last_from_" + pkg, 0L); }

    // ================================================================ fonti
    private File dir() {
        File d = new File(ctx.getFilesDir(), "sources");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    public static boolean validName(String s) {
        return s != null && s.matches("[a-z0-9_-]{1,32}");
    }

    public JSONObject source(String name) {
        if (!validName(name)) return null;
        synchronized (LOCK) {
            File f = new File(dir(), name + ".json");
            if (!f.exists()) return null;
            try {
                return new JSONObject(readFile(f));
            } catch (Exception e) {
                return null;
            }
        }
    }

    public void saveSource(String name, JSONObject o) throws IOException {
        if (!validName(name)) throw new IOException("nome fonte non valido");
        synchronized (LOCK) {
            File tmp = new File(dir(), name + ".json.tmp");
            FileOutputStream out = new FileOutputStream(tmp);
            try {
                out.write(o.toString().getBytes(UTF8));
                out.getFD().sync();
            } finally {
                out.close();
            }
            File dst = new File(dir(), name + ".json");
            if (!tmp.renameTo(dst)) throw new IOException("salvataggio non riuscito");
        }
    }

    public void deleteSource(String name) {
        if (!validName(name)) return;
        synchronized (LOCK) {
            new File(dir(), name + ".json").delete();
        }
    }

    /**
     * Studio di Jarvis Focus sul telefono e di Jarvis Focus PC sommati in una sola fonte,
     * nello stesso formato di "focus": così statistiche, grafici e riassunti contano entrambi.
     * Le sessioni del PC che seguono una sessione del telefono (mirror) non si contano due volte.
     */
    public JSONObject studySource() {
        JSONObject phone = source("focus"), pc = source("focus_pc");
        if (pc == null) return phone;
        try {
            JSONObject out = new JSONObject();
            JSONObject ps = phone == null ? null : phone.optJSONObject("snapshot");
            JSONObject cs = pc.optJSONObject("snapshot");
            if (ps == null) ps = new JSONObject();
            if (cs == null) cs = new JSONObject();
            JSONObject snap = new JSONObject();
            snap.put("goal_min", ps.has("goal_min") ? ps.optInt("goal_min", 300) : cs.optInt("goal_min", 300));
            snap.put("days", mergeDays(ps.optJSONObject("days"), cs.optJSONObject("days")));
            snap.put("sessions_by_day", mergeCounts(ps.optJSONObject("sessions_by_day"), cs.optJSONObject("sessions_by_day")));
            snap.put("distractions_by_day", mergeCounts(ps.optJSONObject("distractions_by_day"), cs.optJSONObject("distractions_by_day")));
            JSONObject run = ps.optJSONObject("running");
            JSONObject pcRun = cs.optJSONObject("running");
            if (run == null && pcRun != null && !pcRun.optBoolean("mirror")) {
                run = new JSONObject(pcRun.toString());
                run.put("device", "pc");
            }
            if (run != null) snap.put("running", run);
            out.put("snapshot", snap);

            JSONArray ev = new JSONArray();
            JSONArray pe = phone == null ? null : phone.optJSONArray("events");
            if (pe != null) for (int i = 0; i < pe.length(); i++) ev.put(pe.get(i));
            JSONArray ce = pc.optJSONArray("events");
            if (ce != null) for (int i = 0; i < ce.length(); i++) {
                JSONObject e = ce.optJSONObject(i);
                if (e == null || e.optBoolean("mirror")) continue;
                JSONObject c = new JSONObject(e.toString());
                c.put("device", "pc");
                ev.put(c);
            }
            out.put("events", ev);
            out.put("updated_at", Math.max(phone == null ? 0L : phone.optLong("updated_at", 0L), pc.optLong("updated_at", 0L)));
            out.put("devices", phone == null ? "pc" : "telefono+pc");
            return out;
        } catch (JSONException e) {
            return phone;
        }
    }

    /** Somma i secondi per giorno e materia; un giorno scritto come numero vale "Studio". */
    private static JSONObject mergeDays(JSONObject a, JSONObject b) throws JSONException {
        JSONObject out = new JSONObject();
        for (JSONObject src : new JSONObject[]{a, b}) {
            if (src == null) continue;
            Iterator<String> it = src.keys();
            while (it.hasNext()) {
                String day = it.next();
                Object v = src.opt(day);
                JSONObject d = out.optJSONObject(day);
                if (d == null) { d = new JSONObject(); out.put(day, d); }
                if (v instanceof JSONObject) {
                    JSONObject o = (JSONObject) v;
                    Iterator<String> si = o.keys();
                    while (si.hasNext()) {
                        String sub = si.next();
                        d.put(sub, d.optLong(sub, 0L) + o.optLong(sub, 0L));
                    }
                } else if (v instanceof Number) {
                    d.put("Studio", d.optLong("Studio", 0L) + ((Number) v).longValue());
                }
            }
        }
        return out;
    }

    private static JSONObject mergeCounts(JSONObject a, JSONObject b) throws JSONException {
        JSONObject out = new JSONObject();
        for (JSONObject src : new JSONObject[]{a, b}) {
            if (src == null) continue;
            Iterator<String> it = src.keys();
            while (it.hasNext()) {
                String k = it.next();
                out.put(k, out.optInt(k, 0) + src.optInt(k, 0));
            }
        }
        return out;
    }

    /** Nomi delle fonti salvate, quelle note per prime. */
    public List<String> sourceNames() {
        List<String> out = new ArrayList<>();
        String[] order = {"plan", "calendar", "focus", "focus_pc", "training", "studio", "voce", "voce_pc", "sveglia"};
        Set<String> have = new HashSet<>();
        File[] fs = dir().listFiles();
        if (fs != null) for (File f : fs) {
            String n = f.getName();
            if (n.endsWith(".json")) have.add(n.substring(0, n.length() - 5));
        }
        for (String o : order) if (have.remove(o)) out.add(o);
        List<String> rest = new ArrayList<>(have);
        Collections.sort(rest);
        out.addAll(rest);
        return out;
    }

    public long updatedAt(String name) {
        JSONObject s = source(name);
        return s == null ? 0L : s.optLong("updated_at", 0L);
    }

    // ================================================================ utilità
    public static String readFile(File f) throws IOException {
        InputStream in = new FileInputStream(f);
        try {
            return readAll(in, Integer.MAX_VALUE);
        } finally {
            in.close();
        }
    }

    /** Legge tutto lo stream come UTF-8, con un limite di dimensione. */
    public static String readAll(InputStream in, int max) throws IOException {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n, tot = 0;
        while ((n = in.read(buf)) > 0) {
            tot += n;
            if (tot > max) throw new IOException("file troppo grande");
            bo.write(buf, 0, n);
        }
        return new String(bo.toByteArray(), UTF8);
    }
}
