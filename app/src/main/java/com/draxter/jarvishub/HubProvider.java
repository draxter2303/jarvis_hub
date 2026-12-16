package com.draxter.jarvishub;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.Bundle;

import org.json.JSONObject;

/**
 * Canale di sincronizzazione per le app Jarvis sul telefono.
 *
 *   authority: com.draxter.jarvishub.data
 *
 *   call(uri, "packet", json, null)       → Bundle {status: ok | pending | error, message}
 *   insert(.../packets, {json: "..."})    → .../packets/ok | /pending | /error
 *   query(.../snapshot)                   → una riga, colonna "json": l'esportazione completa
 *   query(.../summary)                    → una riga, colonna "text": il riassunto in italiano
 *   query(.../day)                        → una riga, colonna "json": la giornata di oggi (jarvis.day/1)
 *
 * Solo le app autorizzate possono scrivere o leggere: le app Jarvis lo sono già,
 * le altre restano "in attesa" finché non le autorizzi dalla dashboard.
 */
public class HubProvider extends ContentProvider {

    public static final String AUTHORITY = "com.draxter.jarvishub.data";
    public static final Uri BASE = Uri.parse("content://" + AUTHORITY);

    @Override
    public boolean onCreate() { return true; }

    private HubStore store() { return new HubStore(getContext()); }

    /** Pacchetto dell'app che chiama, se è autorizzata; altrimenti null (e la mette in attesa). */
    private String allowedCaller() {
        String pkg;
        try {
            pkg = getCallingPackage();
        } catch (SecurityException e) {
            pkg = null;
        }
        HubStore s = store();
        if (pkg == null) return null;
        if (s.isAllowed(pkg)) return pkg;
        if (!s.isBlocked(pkg)) {
            s.addPending(pkg);
            s.log(pkg, null, false, "App non ancora autorizzata: apri Jarvis Hub per autorizzarla.");
        }
        return null;
    }

    private Bundle deliver(String json) {
        Bundle b = new Bundle();
        String pkg = allowedCaller();
        if (pkg == null) {
            b.putString("status", "pending");
            b.putString("message", "Apri Jarvis Hub e autorizza questa app.");
            return b;
        }
        Ingest.Result r = Ingest.text(store(), json, pkg);
        b.putString("status", r.ok ? "ok" : "error");
        b.putString("message", r.message);
        return b;
    }

    @Override
    public Bundle call(String method, String arg, Bundle extras) {
        if ("packet".equals(method)) {
            String json = arg != null ? arg : (extras != null ? extras.getString("json") : null);
            return deliver(json);
        }
        if ("ping".equals(method)) {
            Bundle b = new Bundle();
            b.putString("status", "ok");
            b.putString("app", "Jarvis Hub");
            b.putString("version", Export.VERSION);
            String pkg;
            try { pkg = getCallingPackage(); } catch (SecurityException e) { pkg = null; }
            b.putBoolean("authorized", pkg != null && store().isAllowed(pkg));
            return b;
        }
        return null;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        String json = values == null ? null : values.getAsString("json");
        Bundle b = deliver(json);
        return Uri.withAppendedPath(BASE, "packets/" + b.getString("status"));
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) {
        if (allowedCaller() == null) return null;
        String path = uri.getLastPathSegment();
        try {
            if ("snapshot".equals(path)) {
                JSONObject ex = Export.build(getContext());
                MatrixCursor c = new MatrixCursor(new String[]{"json"});
                c.addRow(new Object[]{ex.toString()});
                return c;
            }
            if ("day".equals(path)) {
                MatrixCursor c = new MatrixCursor(new String[]{"json"});
                c.addRow(new Object[]{Day.now(new HubStore(getContext())).toString()});
                return c;
            }
            if ("summary".equals(path)) {
                JSONObject ex = Export.build(getContext());
                MatrixCursor c = new MatrixCursor(new String[]{"text"});
                c.addRow(new Object[]{ex.optString("summary_it")});
                return c;
            }
        } catch (Exception e) {
            return null;
        }
        return null;
    }

    @Override
    public String getType(Uri uri) { return "application/json"; }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) { return 0; }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) { return 0; }
}
