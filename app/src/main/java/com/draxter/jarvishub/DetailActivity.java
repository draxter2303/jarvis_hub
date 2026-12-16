package com.draxter.jarvishub;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Iterator;
import java.util.Locale;

/** Dettaglio di una fonte: cosa contiene, gli ultimi eventi e il JSON grezzo. */
public class DetailActivity extends Activity {

    private HubStore store;
    private String name;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        store = new HubStore(this);
        name = getIntent().getStringExtra("source");
        Ui.window(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        build();
    }

    private boolean shown;

    private void click(View v, final Runnable r) {
        Ui.onTap(v, Ui.CYAN, r);
    }

    /** La prima volta i riquadri entrano uno dopo l'altro; dopo (ritorno sulla schermata) compaiono subito. */
    private void show(ScrollView sv, LinearLayout content) {
        setContentView(sv);
        if (!shown) Ui.stagger(content, 8);
        shown = true;
    }

    private void build() {
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Ui.BG);
        LinearLayout content = Ui.column(this);
        int pad = Ui.dp(this, 18);
        content.setPadding(pad, Ui.dp(this, 24), pad, Ui.dp(this, 32));
        sv.addView(content);

        LinearLayout top = Ui.row(this);
        TextView back = Ui.text(this, "‹ HUB", 12, Ui.DIM, Ui.MONO_B);
        back.setPadding(0, Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 8));
        click(back, new Runnable() {
            @Override
            public void run() { finish(); }
        });
        top.addView(back);
        TextView brand = Ui.text(this, "◢ JARVIS // FONTE", 12, Ui.TEXT, Ui.MONO_B);
        brand.setLetterSpacing(0.12f);
        top.addView(brand);
        content.addView(top);

        TextView title = Ui.text(this, Derive.sourceTitle(name), 34, Ui.TEXT, Ui.THIN);
        title.setPadding(0, Ui.dp(this, 14), 0, 0);
        content.addView(title);

        final JSONObject s = store.source(name);
        if (s == null) {
            content.addView(Ui.note(this, "Nessun dato per questa fonte."));
            show(sv, content);
            return;
        }
        JSONArray ev = s.optJSONArray("events");
        JSONObject snap = s.optJSONObject("snapshot");

        LinearLayout info = Ui.card(this);
        info.addView(Ui.header(this, "INFORMAZIONI"));
        info.addView(Ui.kv(this, "App", s.optString("app", "—"), Ui.TEXT));
        if (s.has("app_version")) info.addView(Ui.kv(this, "Versione", s.optString("app_version"), Ui.TEXT));
        String from = s.optString("from", "—");
        info.addView(Ui.kv(this, "Arrivata da", from.startsWith("com.") || from.startsWith("it.") ? HubStore.appName(from) : from, Ui.TEXT));
        info.addView(Ui.kv(this, "Aggiornata", Ui.when(s.optLong("updated_at")), Ui.LIME));
        info.addView(Ui.kv(this, "Eventi salvati", String.valueOf(ev == null ? 0 : ev.length()), Ui.CYAN));
        info.addView(Ui.kv(this, "Campi di stato", String.valueOf(snap == null ? 0 : snap.length()), Ui.CYAN));
        content.addView(info, Ui.lp(this, 18));

        // contenuto leggibile
        LinearLayout list = Ui.card(this);
        try {
            if (name.equals("calendar") || name.equals("plan")) planList(list, snap);
            else if (name.equals("training")) trainingList(list);
            else eventList(list, ev);
        } catch (Exception e) {
            list.addView(Ui.note(this, "Non riesco a mostrare i dati: " + e.getMessage()));
        }
        content.addView(list, Ui.lp(this, 14));

        // JSON grezzo
        LinearLayout raw = Ui.card(this);
        raw.addView(Ui.header(this, "JSON GREZZO"));
        String js;
        try { js = s.toString(1); } catch (Exception e) { js = s.toString(); }
        final String full = js;
        TextView code = Ui.text(this, js.length() > 12000 ? js.substring(0, 12000) + "\n… (" + (js.length() / 1024) + " KB in totale: usa COPIA)" : js, 10, Ui.DIM, Ui.MONO);
        code.setTextIsSelectable(true);
        code.setLineSpacing(0, 1.1f);
        raw.addView(code);
        LinearLayout r = Ui.row(this);
        TextView copy = Ui.chip(this, "COPIA JSON", Ui.CYAN);
        click(copy, new Runnable() {
            @Override
            public void run() {
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null) cm.setPrimaryClip(ClipData.newPlainText(name, full));
                Toast.makeText(DetailActivity.this, "Copiato", Toast.LENGTH_SHORT).show();
            }
        });
        TextView del = Ui.chip(this, "ELIMINA FONTE", Ui.RED);
        click(del, new Runnable() {
            @Override
            public void run() { confirmDelete(); }
        });
        r.addView(copy, Ui.weight(this, 1, 3));
        r.addView(del, Ui.weight(this, 1, 3));
        raw.addView(r, Ui.lp(this, 12));
        content.addView(raw, Ui.lp(this, 14));
        show(sv, content);
    }

    private void planList(LinearLayout c, JSONObject snap) {
        c.addView(Ui.header(this, "PROSSIMI 14 GIORNI"));
        JSONArray days = snap == null ? null : snap.optJSONArray("days");
        if (days == null) {
            c.addView(Ui.note(this, "Nessun giorno nel piano."));
            return;
        }
        String today = Derive.dayKey(System.currentTimeMillis());
        for (int i = 0; i < days.length(); i++) {
            JSONObject d = days.optJSONObject(i);
            if (d == null) continue;
            boolean isToday = d.optString("date").equals(today);
            TextView dh = Ui.text(this, d.optString("weekday") + " " + Export.shortDate(d.optString("date")) + (isToday ? "  ·  OGGI" : ""),
                    11, isToday ? Ui.LIME : Ui.CYAN, Ui.MONO_B);
            dh.setPadding(0, Ui.dp(this, i == 0 ? 0 : 14), 0, Ui.dp(this, 2));
            c.addView(dh);
            JSONArray its = d.optJSONArray("items");
            if (its == null || its.length() == 0) {
                c.addView(Ui.note(this, "—"));
                continue;
            }
            for (int k = 0; k < its.length(); k++) {
                JSONObject it = its.optJSONObject(k);
                int tc = MainActivity.tagColor(it.optString("tag", "altro"));
                String time = it.optBoolean("all_day") ? "TUTTO IL GIORNO" : it.optString("start") + "–" + it.optString("end");
                c.addView(Ui.barRow(this, tc, time + (it.optBoolean("jarvis") ? "  ·  JARVIS" : ""), Ui.DIM, it.optString("title"), Ui.TEXT, null));
            }
        }
    }

    private void trainingList(LinearLayout c) throws Exception {
        c.addView(Ui.header(this, "ULTIMI ALLENAMENTI"));
        JSONObject t = Derive.training(store);
        JSONArray rec = t.optJSONArray("recent");
        if (rec == null || rec.length() == 0) {
            c.addView(Ui.note(this, "Nessun allenamento."));
            return;
        }
        for (int i = 0; i < rec.length(); i++) {
            JSONObject o = rec.optJSONObject(i);
            TextView h = Ui.text(this, o.optString("weekday") + " " + Export.shortDate(o.optString("date")) + "  ·  " + o.optLong("dur_min") + "'"
                    + (o.has("rpe") ? "  ·  RPE " + o.optInt("rpe") : ""), 11, Ui.CYAN, Ui.MONO_B);
            h.setPadding(0, Ui.dp(this, i == 0 ? 0 : 16), 0, 0);
            c.addView(h);
            TextView n = Ui.text(this, o.optString("name"), 17, Ui.TEXT, Ui.LIGHT);
            n.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 4));
            c.addView(n);
            JSONArray ex = o.optJSONArray("exercises");
            if (ex != null) for (int k = 0; k < ex.length(); k++) {
                JSONObject x = ex.optJSONObject(k);
                TextView l = Ui.text(this, "› " + x.optString("exercise") + ": " + x.optString("sets"), 12, Ui.DIM, Ui.MONO);
                l.setPadding(0, Ui.dp(this, 3), 0, 0);
                l.setLineSpacing(0, 1.15f);
                c.addView(l);
            }
            if (o.optJSONArray("records") != null) {
                TextView pr = Ui.text(this, "RECORD: " + Export.join(o.optJSONArray("records")), 11, Ui.LIME, Ui.MONO_B);
                pr.setPadding(0, Ui.dp(this, 6), 0, 0);
                c.addView(pr);
            }
            if (o.has("note")) c.addView(Ui.note(this, "Note: " + o.optString("note")));
        }
    }

    private void eventList(LinearLayout c, JSONArray ev) {
        c.addView(Ui.header(this, "ULTIMI EVENTI"));
        if (ev == null || ev.length() == 0) {
            c.addView(Ui.note(this, "Nessun evento: questa fonte manda solo lo stato attuale (vedi il JSON qui sotto)."));
            return;
        }
        SimpleDateFormat f = new SimpleDateFormat("EEE d/M HH:mm", Locale.ITALIAN);
        int shown = 0;
        for (int i = ev.length() - 1; i >= 0 && shown < 40; i--, shown++) {
            JSONObject e = ev.optJSONObject(i);
            if (e == null) continue;
            long t = Ingest.eventTime(e);
            StringBuilder main = new StringBuilder();
            String type = e.optString("type", "evento");
            if (e.has("subject")) main.append(e.optString("subject")).append(" · ");
            if (e.has("title")) main.append(e.optString("title")).append(" · ");
            if (e.has("focus_sec")) main.append(Ui.hm(e.optLong("focus_sec"))).append(" · ");
            if (e.has("distractions")) main.append(e.optInt("distractions")).append(" uscite · ");
            if (e.has("completed")) main.append(e.optBoolean("completed") ? "completata" : "interrotta");
            String m = main.toString();
            if (m.endsWith(" · ")) m = m.substring(0, m.length() - 3);
            if (m.isEmpty()) {
                StringBuilder k = new StringBuilder();
                Iterator<String> it = e.keys();
                while (it.hasNext() && k.length() < 80) {
                    String key = it.next();
                    if (key.equals("id")) continue;
                    if (k.length() > 0) k.append(", ");
                    k.append(key).append("=").append(String.valueOf(e.opt(key)));
                }
                m = k.toString();
            }
            c.addView(Ui.barRow(this, Ui.CYAN, (t > 0 ? f.format(new Date(t)) : "—") + "  ·  " + type.toUpperCase(Locale.ITALIAN), Ui.DIM, m, Ui.TEXT, null));
        }
    }

    private void confirmDelete() {
        new Ui.Hud(this, "FONTE // ELIMINA", "Eliminare " + Derive.sourceTitle(name) + "?", Ui.RED)
                .line("Cancello da Jarvis Hub tutti i dati di questa fonte. Le altre app non vengono toccate e possono rimandarli.")
                .button("ELIMINA", Ui.RED, new Runnable() {
                    @Override
                    public void run() {
                        store.deleteSource(name);
                        store.log("hub", Derive.sourceTitle(name), true, "Fonte eliminata a mano.");
                        Export.scheduleWrite(DetailActivity.this);
                        finish();
                    }
                })
                .button("ANNULLA", Ui.DIM, null)
                .show();
    }
}
