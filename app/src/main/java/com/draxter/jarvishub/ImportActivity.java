package com.draxter.jarvishub;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

import java.io.InputStream;

/**
 * Riceve i dati condivisi da altre app (per esempio il backup del Diario allenamenti
 * o un pacchetto JSON) e mostra un pop-up con l'esito.
 */
public class ImportActivity extends Activity {

    private final Handler h = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        final Intent in = getIntent();
        final String from = sender();
        Export.background(new Runnable() {
            @Override
            public void run() {
                String txt = null, err = null;
                try {
                    txt = read(in);
                } catch (Exception e) {
                    err = e.getMessage();
                }
                final Ingest.Result r = txt != null ? Ingest.text(new HubStore(ImportActivity.this), txt, from) : null;
                final String fe = err;
                h.post(new Runnable() {
                    @Override
                    public void run() { show(r, fe); }
                });
            }
        });
    }

    private String sender() {
        try {
            Uri r = getReferrer();
            if (r != null && "android-app".equals(r.getScheme()) && r.getHost() != null) return "condivisione:" + r.getHost();
        } catch (Exception ignored) {}
        return "condivisione";
    }

    private String read(Intent in) throws Exception {
        if (in == null) throw new Exception("nessun dato");
        Uri u = null;
        if (Intent.ACTION_SEND.equals(in.getAction())) {
            String t = in.getStringExtra(Intent.EXTRA_TEXT);
            if (t != null && !t.trim().isEmpty()) return t;
            Object s = in.getParcelableExtra(Intent.EXTRA_STREAM);
            if (s instanceof Uri) u = (Uri) s;
        } else if (Intent.ACTION_VIEW.equals(in.getAction())) {
            u = in.getData();
        }
        if (u == null) throw new Exception("nessun testo o file nel messaggio");
        InputStream is = getContentResolver().openInputStream(u);
        if (is == null) throw new Exception("file non leggibile");
        try {
            return HubStore.readAll(is, Ingest.MAX_BYTES);
        } finally {
            is.close();
        }
    }

    private void show(Ingest.Result r, String err) {
        boolean ok = r != null && r.ok;
        Ui.Hud hud = new Ui.Hud(this, ok ? "JARVIS HUB // DATI RICEVUTI" : "JARVIS HUB // ERRORE",
                ok ? "Dati salvati" : "Non ho potuto salvare i dati", ok ? Ui.LIME : Ui.RED);
        hud.line(r != null ? r.message : "Non riesco a leggere i dati: " + err);
        if (ok && r.sources.contains("training")) hud.line("Gli allenamenti già presenti non vengono duplicati: puoi mandare il backup tutte le volte che vuoi.");
        hud.button("APRI JARVIS HUB", ok ? Ui.LIME : Ui.CYAN, new Runnable() {
            @Override
            public void run() {
                startActivity(new Intent(ImportActivity.this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            }
        });
        hud.button("CHIUDI", Ui.DIM, null);
        hud.onDismiss(new Runnable() {
            @Override
            public void run() { finish(); }
        });
        hud.show();
    }
}
