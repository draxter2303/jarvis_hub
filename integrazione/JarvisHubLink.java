package com.draxter.CAMBIA_PACCHETTO; // es. com.draxter.jarvisfocus oppure it.draxter.diario

import android.content.Context;
import android.net.Uri;
import android.os.Bundle;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Da copiare nelle app Jarvis: manda dati a Jarvis Hub.
 *
 * Nel manifest dell'app (serve da targetSdk 30 in su, quindi in Jarvis Focus):
 *   <queries>
 *       <provider android:authorities="com.draxter.jarvishub.data" />
 *   </queries>
 *
 * Esempio:
 *   JSONObject p = JarvisHubLink.packet("focus", "Jarvis Focus", "1.1");
 *   p.put("events", new JSONArray().put(sessione));
 *   JarvisHubLink.sendAsync(context, p);
 */
public final class JarvisHubLink {

    private JarvisHubLink() {}

    public static final Uri HUB = Uri.parse("content://com.draxter.jarvishub.data");

    /** Pacchetto vuoto "jarvis.packet/1": aggiungi "snapshot" e/o "events" / "delete". */
    public static JSONObject packet(String source, String app, String version) throws JSONException {
        JSONObject p = new JSONObject();
        p.put("schema", "jarvis.packet/1");
        p.put("source", source);
        p.put("app", app);
        p.put("app_version", version);
        p.put("sent_at", System.currentTimeMillis());
        return p;
    }

    /**
     * Manda il pacchetto. Ritorna:
     *  "ok"      ricevuto e salvato
     *  "pending" Jarvis Hub chiede di autorizzare l'app (aprilo una volta)
     *  "error"   pacchetto non valido (il messaggio è nel registro di Jarvis Hub)
     *  "missing" Jarvis Hub non è installato
     * Non lanciare mai eccezioni: l'app deve funzionare anche senza l'hub.
     */
    public static String send(Context c, JSONObject packet) {
        try {
            Bundle b = c.getContentResolver().call(HUB, "packet", packet.toString(), null);
            return b == null ? "error" : b.getString("status", "error");
        } catch (IllegalArgumentException e) {
            return "missing";
        } catch (Exception e) {
            return "error";
        }
    }

    /** Come send(), ma in un thread a parte (da usare dal thread dell'interfaccia). */
    public static void sendAsync(final Context c, final JSONObject packet) {
        final Context app = c.getApplicationContext();
        new Thread(new Runnable() {
            @Override
            public void run() { send(app, packet); }
        }, "jarvis-hub-link").start();
    }

    /** Scorciatoia: un solo evento. */
    public static void sendEvent(Context c, String source, String app, String version, JSONObject event) {
        try {
            JSONObject p = packet(source, app, version);
            p.put("events", new JSONArray().put(event));
            sendAsync(c, p);
        } catch (JSONException ignored) {}
    }
}
