package com.draxter.jarvishub;

import android.Manifest;
import android.content.ContentUris;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.provider.CalendarContract;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/**
 * Legge da Google Calendar (sul telefono) il piano della settimana di Jarvis:
 * da lunedì della settimana corrente a domenica della prossima.
 * Lo salva nella fonte "calendar", nello stesso formato che userà l'app di pianificazione.
 */
public final class PlanReader {

    private PlanReader() {}

    public static final String JARVIS_PREFIX = "[jarvis";

    public static boolean hasPermission(Context c) {
        return c.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED;
    }

    /** Rilegge il calendario e aggiorna la fonte. Ritorna false se manca il permesso. */
    public static boolean refresh(Context ctx) {
        if (!hasPermission(ctx)) return false;
        HubStore store = new HubStore(ctx);
        try {
            JSONObject snap = read(ctx, store.calendarAll());
            try {
                JSONObject exam = nextExam(ctx, System.currentTimeMillis());
                if (exam != null) snap.put("next_exam", exam);
            } catch (Exception ignored) {
                // senza esame il piano resta valido
            }
            JSONObject cur = new JSONObject();
            cur.put("source", "calendar");
            cur.put("app", "Google Calendar");
            cur.put("from", "calendar");
            cur.put("updated_at", System.currentTimeMillis());
            cur.put("snapshot", snap);
            cur.put("events", new JSONArray());
            JSONObject old = store.source("calendar");
            boolean same = old != null && old.optJSONObject("snapshot") != null
                    && old.optJSONObject("snapshot").toString().equals(snap.toString());
            if (same) cur.put("updated_at", old.optLong("updated_at", System.currentTimeMillis()));
            cur.put("checked_at", System.currentTimeMillis());
            store.saveSource("calendar", cur);
            return true;
        } catch (Exception e) {
            store.log("calendar", "Google Calendar", false, "Lettura del calendario non riuscita: " + e.getMessage());
            return false;
        }
    }

    public static final int EXAM_DAYS = 120;

    /**
     * Il primo evento futuro (entro 120 giorni) con "ESAME" maiuscolo nel titolo: {title, start_ms}, o null.
     * Il maiuscolo evita di prendere i blocchi tipo "Ripasso per l'esame".
     */
    static JSONObject nextExam(Context ctx, long now) throws JSONException {
        Uri.Builder ub = CalendarContract.Instances.CONTENT_URI.buildUpon();
        ContentUris.appendId(ub, now);
        ContentUris.appendId(ub, now + EXAM_DAYS * 24L * 3600_000L);
        String[] proj = {CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN, CalendarContract.Instances.ALL_DAY};
        Cursor c = ctx.getContentResolver().query(ub.build(), proj,
                CalendarContract.Instances.TITLE + " LIKE ?", new String[]{"%esame%"}, CalendarContract.Instances.BEGIN + " ASC");
        if (c == null) return null;
        try {
            while (c.moveToNext()) {
                String title = c.getString(0);
                if (title == null || !title.contains("ESAME")) continue;
                long s = c.getLong(1);
                if (c.getInt(2) == 1) {
                    Calendar u = Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"));
                    u.setTimeInMillis(s);
                    Calendar loc = Calendar.getInstance();
                    loc.clear();
                    loc.set(u.get(Calendar.YEAR), u.get(Calendar.MONTH), u.get(Calendar.DAY_OF_MONTH));
                    s = loc.getTimeInMillis();
                }
                if (s <= now) continue; // già iniziato o passato
                JSONObject o = new JSONObject();
                o.put("title", Derive.cleanTitle(title));
                o.put("start_ms", s);
                return o;
            }
        } finally {
            c.close();
        }
        return null;
    }

    static JSONObject read(Context ctx, boolean all) throws JSONException {
        Calendar mon = Calendar.getInstance();
        mon.set(Calendar.HOUR_OF_DAY, 0);
        mon.set(Calendar.MINUTE, 0);
        mon.set(Calendar.SECOND, 0);
        mon.set(Calendar.MILLISECOND, 0);
        int dow = mon.get(Calendar.DAY_OF_WEEK); // 1 = domenica
        mon.add(Calendar.DAY_OF_MONTH, dow == Calendar.SUNDAY ? -6 : Calendar.MONDAY - dow);
        long begin = mon.getTimeInMillis();
        Calendar endC = (Calendar) mon.clone();
        endC.add(Calendar.DAY_OF_MONTH, 14);
        long end = endC.getTimeInMillis();

        SimpleDateFormat dayF = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        SimpleDateFormat hmF = new SimpleDateFormat("HH:mm", Locale.ITALIAN);

        JSONArray days = new JSONArray();
        JSONObject[] byIdx = new JSONObject[14];
        Calendar d = (Calendar) mon.clone();
        for (int i = 0; i < 14; i++) {
            JSONObject o = new JSONObject();
            o.put("date", dayF.format(d.getTime()));
            o.put("weekday", Fmt.DAY_SHORT[d.get(Calendar.DAY_OF_WEEK) - 1]);
            o.put("items", new JSONArray());
            byIdx[i] = o;
            days.put(o);
            d.add(Calendar.DAY_OF_MONTH, 1);
        }

        Uri.Builder ub = CalendarContract.Instances.CONTENT_URI.buildUpon();
        ContentUris.appendId(ub, begin);
        ContentUris.appendId(ub, end);
        String[] proj = {
                CalendarContract.Instances.TITLE,
                CalendarContract.Instances.BEGIN,
                CalendarContract.Instances.END,
                CalendarContract.Instances.ALL_DAY,
                CalendarContract.Instances.EVENT_LOCATION,
                CalendarContract.Instances.CALENDAR_DISPLAY_NAME
        };
        int total = 0, jarvis = 0;
        Cursor c = ctx.getContentResolver().query(ub.build(), proj, null, null, CalendarContract.Instances.BEGIN + " ASC");
        if (c != null) {
            try {
                while (c.moveToNext()) {
                    String title = c.getString(0);
                    if (title == null) continue;
                    long s = c.getLong(1), e = c.getLong(2);
                    boolean allDay = c.getInt(3) == 1;
                    boolean isJ = title.trim().toLowerCase(Locale.ITALIAN).startsWith(JARVIS_PREFIX);
                    if (!all && !isJ) continue;
                    if (allDay) {
                        // gli eventi "tutto il giorno" sono salvati in UTC: li colloco per data
                        Calendar u = Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"));
                        u.setTimeInMillis(s);
                        Calendar loc = Calendar.getInstance();
                        loc.clear();
                        loc.set(u.get(Calendar.YEAR), u.get(Calendar.MONTH), u.get(Calendar.DAY_OF_MONTH));
                        s = loc.getTimeInMillis();
                        e = s + 24L * 3600_000L - 1;
                    }
                    int idx = (int) Math.floor((s - begin) / (24.0 * 3600_000.0));
                    if (idx < 0 || idx >= 14) continue;
                    JSONObject it = new JSONObject();
                    it.put("title", Derive.cleanTitle(title));
                    it.put("start", allDay ? "" : hmF.format(new Date(s)));
                    it.put("end", allDay ? "" : hmF.format(new Date(e)));
                    it.put("start_ms", s);
                    it.put("end_ms", e);
                    if (allDay) it.put("all_day", true);
                    it.put("jarvis", isJ);
                    it.put("tag", Derive.tagOf(title));
                    String loc = c.getString(4);
                    if (loc != null && !loc.trim().isEmpty()) it.put("location", loc.trim());
                    String cal = c.getString(5);
                    if (cal != null) it.put("calendar", cal);
                    byIdx[idx].getJSONArray("items").put(it);
                    total++;
                    if (isJ) jarvis++;
                }
            } finally {
                c.close();
            }
        }
        JSONObject snap = new JSONObject();
        snap.put("week_start", dayF.format(new Date(begin)));
        snap.put("days_count", 14);
        snap.put("only_jarvis", !all);
        snap.put("events_total", total);
        snap.put("events_jarvis", jarvis);
        snap.put("days", days);
        return snap;
    }
}
