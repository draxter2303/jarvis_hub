package com.draxter.jarvishub;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Jarvis Hub: cinque schede (Oggi, Studio, Allenamento, Piano, Dati) con storici, grafici e progressi
 * dei dati arrivati dalle altre app, e in "Dati" dove vanno (Claude, file sincronizzato, server Wi-Fi).
 */
public class MainActivity extends Activity {

    static final int REQ_SYNC = 11, REQ_IMPORT = 12, REQ_PERM = 13, REQ_WIDGET_NEW = 14, REQ_WIDGET_OPEN = 15;
    static final String[] TABS = {"OGGI", "STUDIO", "ALLENAM.", "PIANO", "DATI"};
    static final String[] TAB_ICONS = {"◉", "▤", "▲", "▦", "⇅"};

    /** Tutto ciò che serve alle schede, calcolato in background. */
    static final class Model {
        long now;
        JSONObject plan = new JSONObject(), study = new JSONObject(), training = new JSONObject(), archive = new JSONObject();
        JSONObject day = new JSONObject();
        History.Study hs = new History.Study();
        History.Training ht = new History.Training();
        List<History.DayPlan> week;
    }

    final Handler h = new Handler(Looper.getMainLooper());
    HubStore store;
    Model m = new Model();
    int tab;
    int studyRange = 0;    // 0 = 7 giorni, 1 = 30, 2 = 90
    int planDay = -1;      // giorno selezionato nella scheda Piano
    int sessionsShown = 20, trainingShown = 4;
    final int[] scroll = new int[TABS.length];
    TextView clock, live;
    private boolean visible;
    private SharedPreferences ui;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        store = new HubStore(this);
        ui = getSharedPreferences("jarvis_hub_ui", MODE_PRIVATE);
        tab = Math.max(0, Math.min(TABS.length - 1, ui.getInt("tab", 0)));
        studyRange = ui.getInt("range", 0);
        Ui.window(this);
        SyncJob.schedule(this);
        if (!PlanReader.hasPermission(this)) {
            requestPermissions(new String[]{Manifest.permission.READ_CALENDAR}, REQ_PERM);
        }
        m = load(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        visible = true;
        if (store.serverOn() && !ServerService.running()) ServerService.start(this);
        build();
        refresh();
        h.post(tick);
    }

    @Override
    protected void onPause() {
        super.onPause();
        visible = false;
        h.removeCallbacks(tick);
        saveScroll();
        ui.edit().putInt("tab", tab).putInt("range", studyRange).apply();
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        if (code == REQ_PERM) refresh();
    }

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (clock != null) clock.setText(new SimpleDateFormat("HH:mm", Locale.ITALIAN).format(new Date()));
            if (live != null && m.hs.running != null) {
                long end = m.hs.running.optLong("ends_at", 0);
                if (m.hs.running.optBoolean("paused")) live.setText("IN PAUSA");
                else if (end > 0) {
                    long left = Math.max(0, (end - System.currentTimeMillis()) / 1000);
                    live.setText(String.format(Locale.US, "%02d:%02d", left / 60, left % 60));
                }
            }
            h.postDelayed(this, 1000);
        }
    };

    static Model load(Context c) {
        Model md = new Model();
        md.now = System.currentTimeMillis();
        HubStore s = new HubStore(c);
        try {
            md.plan = Derive.plan(s);
            md.study = Derive.study(s);
            md.training = Derive.training(s);
            md.archive = Derive.archive(s);
            md.day = Day.compute(s, md.plan, md.study, md.now);
            md.hs = History.study(s.studySource());
            md.ht = History.training(s.source("training"), md.now);
            md.week = History.week(md.plan.optJSONArray("week"), md.hs, md.ht, md.now);
            // una sessione "in corso" vecchia di ore non è più in corso
            if (md.hs.running != null && md.hs.updatedAt < md.now - 4 * 3600_000L) md.hs.running = null;
        } catch (Exception ignored) {}
        return md;
    }

    /** Rilegge il calendario, riscrive l'esportazione, ricalcola e ridisegna. */
    void refresh() {
        final Context app = getApplicationContext();
        Export.background(new Runnable() {
            @Override
            public void run() {
                PlanReader.refresh(app);
                Export.writeNow(app);
                final Model md = load(app);
                h.post(new Runnable() {
                    @Override
                    public void run() {
                        m = md;
                        if (visible) build();
                    }
                });
            }
        });
    }

    // ================================================================ aiuti per le schede
    void click(View v, final Runnable r) {
        v.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View x) { r.run(); }
        });
    }

    void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }

    void openDetail(String source) {
        startActivity(new Intent(this, DetailActivity.class).putExtra("source", source));
    }

    int dp(float v) { return Ui.dp(this, v); }

    /** Ridisegna la scheda corrente mantenendo la posizione. */
    void rebuild() {
        saveScroll();
        build();
    }

    void switchTab(int t) {
        saveScroll();
        tab = t;
        build();
    }

    private void saveScroll() {
        View s = getWindow().getDecorView().findViewWithTag("scroll");
        if (s != null) scroll[tab] = s.getScrollY();
    }

    /** Intestazione comune: marchio, stato e AGGIORNA. */
    View header(String sub) {
        LinearLayout top = Ui.row(this);
        TextView brand = Ui.text(this, "◢ JARVIS // HUB", 12, Ui.TEXT, Ui.MONO_B);
        brand.setLetterSpacing(0.12f);
        top.addView(brand);
        if (sub != null) {
            TextView s = Ui.text(this, "  ·  " + sub, 12, Ui.DIM, Ui.MONO_B);
            s.setLetterSpacing(0.12f);
            top.addView(s);
        }
        top.addView(new View(this), Ui.weight(this, 1, 0));
        TextView upd = Ui.text(this, "↻ AGGIORNA", 11, Ui.DIM, Ui.MONO_B);
        upd.setPadding(dp(8), dp(8), 0, dp(8));
        click(upd, new Runnable() {
            @Override
            public void run() {
                toast("Aggiorno…");
                refresh();
            }
        });
        top.addView(upd);
        return top;
    }

    // ================================================================ costruzione
    void build() {
        clock = null;
        live = null;
        LinearLayout root = Ui.column(this);
        root.setBackgroundColor(Ui.BG);

        ScrollView sv = new ScrollView(this);
        sv.setTag("scroll");
        sv.setFillViewport(true);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout content = Ui.column(this);
        content.setPadding(dp(18), dp(20), dp(18), dp(28));
        sv.addView(content);
        View body;
        try {
            switch (tab) {
                case 1: body = TabStudy.build(this); break;
                case 2: body = TabTraining.build(this); break;
                case 3: body = TabPlan.build(this); break;
                case 4: body = TabData.build(this); break;
                default: body = TabToday.build(this);
            }
        } catch (Exception e) {
            body = Ui.empty(this, "Errore nella scheda", String.valueOf(e));
        }
        content.addView(body);
        root.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        root.addView(tabBar());
        setContentView(root);
        final int y = scroll[tab];
        if (y > 0) sv.post(new Runnable() {
            @Override
            public void run() {
                View s = getWindow().getDecorView().findViewWithTag("scroll");
                if (s != null) s.scrollTo(0, y);
            }
        });
    }

    private View tabBar() {
        LinearLayout bar = Ui.row(this);
        bar.setBackgroundColor(Ui.PANEL);
        LinearLayout wrap = Ui.column(this);
        View line = new View(this);
        line.setBackgroundColor(Ui.LINE);
        wrap.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));
        for (int i = 0; i < TABS.length; i++) {
            final int idx = i;
            boolean on = i == tab;
            LinearLayout it = Ui.column(this);
            it.setGravity(Gravity.CENTER_HORIZONTAL);
            it.setPadding(0, 0, 0, dp(10));
            View ind = new View(this);
            ind.setBackgroundColor(on ? Ui.LIME : 0x00000000);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(26), dp(2));
            it.addView(ind, ilp);
            TextView ic = Ui.text(this, TAB_ICONS[i], 16, on ? Ui.LIME : Ui.DIM, Ui.MONO_B);
            ic.setGravity(Gravity.CENTER);
            ic.setPadding(0, dp(8), 0, dp(4));
            it.addView(ic);
            TextView lb = Ui.text(this, TABS[i], 9, on ? Ui.TEXT : Ui.DIM, Ui.MONO_B);
            lb.setLetterSpacing(0.08f);
            lb.setGravity(Gravity.CENTER);
            it.addView(lb);
            // pallino se ci sono app in attesa di autorizzazione
            if (i == 4 && !store.pending().isEmpty()) lb.setTextColor(Ui.AMBER);
            click(it, new Runnable() {
                @Override
                public void run() { if (idx != tab) switchTab(idx); }
            });
            bar.addView(it, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        }
        wrap.addView(bar);
        return wrap;
    }

    // ================================================================ risultati
    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK || data == null || data.getData() == null) return;
        final Uri u = data.getData();
        if (req == REQ_SYNC) {
            try {
                getContentResolver().takePersistableUriPermission(u,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            } catch (Exception ignored) {}
            store.setSync(u.toString(), displayName(u, "jarvis_hub.json"));
            toast("File collegato: lo aggiorno a ogni nuovo dato");
            refresh();
        } else if (req == REQ_WIDGET_NEW || req == REQ_WIDGET_OPEN) {
            Uri wu = u;
            try {
                getContentResolver().takePersistableUriPermission(wu,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            } catch (Exception ignored) {}
            String name = displayName(wu, "");
            // il widget cerca esattamente jarvis_widget.json: se il sistema ha cambiato il nome, lo riporto
            if (!Widget.FILE.equals(name)) {
                try {
                    Uri renamed = android.provider.DocumentsContract.renameDocument(getContentResolver(), wu, Widget.FILE);
                    if (renamed != null) {
                        wu = renamed;
                        try {
                            getContentResolver().takePersistableUriPermission(wu,
                                    Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                        } catch (Exception ignored) {}
                    }
                    name = displayName(wu, "");
                } catch (Exception ignored) {}
            }
            store.setWidget(wu.toString(), name, getContentResolver().getType(wu));
            toast(Widget.FILE.equals(name) ? "File del widget collegato" : "Collegato, ma il nome è " + name);
            refresh();
        } else if (req == REQ_IMPORT) {
            final Context app = getApplicationContext();
            Export.background(new Runnable() {
                @Override
                public void run() {
                    String txt = null, err = null;
                    try {
                        InputStream in = app.getContentResolver().openInputStream(u);
                        if (in == null) throw new Exception("file non leggibile");
                        try { txt = HubStore.readAll(in, Ingest.MAX_BYTES); } finally { in.close(); }
                    } catch (Exception e) {
                        err = e.getMessage();
                    }
                    final Ingest.Result r = txt != null ? Ingest.text(new HubStore(app), txt, "file") : null;
                    final String fe = err;
                    final Model md = load(app);
                    h.post(new Runnable() {
                        @Override
                        public void run() {
                            m = md;
                            if (r == null) result(false, "Non riesco a leggere il file: " + fe);
                            else result(r.ok, r.message);
                            rebuild();
                        }
                    });
                }
            });
        }
    }

    void result(boolean ok, String msg) {
        new Ui.Hud(this, ok ? "DATI // RICEVUTI" : "DATI // ERRORE", ok ? "Importazione completata" : "Importazione non riuscita", ok ? Ui.LIME : Ui.RED)
                .line(msg)
                .button("OK", ok ? Ui.LIME : Ui.DIM, null)
                .show();
    }

    private String displayName(Uri u, String fallback) {
        Cursor c = null;
        try {
            c = getContentResolver().query(u, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null);
            if (c != null && c.moveToFirst()) return c.getString(0);
        } catch (Exception ignored) {
        } finally {
            if (c != null) c.close();
        }
        return fallback;
    }

    /** Colore per tipo di impegno del piano. */
    static int tagColor(String tag) {
        switch (tag) {
            case "studio": return Ui.LIME;
            case "allenamento": return Ui.CYAN;
            case "routine": return 0xFF4A6A70;
            default: return Ui.AMBER;
        }
    }

    static String tagName(String tag) {
        switch (tag) {
            case "studio": return "Studio";
            case "allenamento": return "Allenamento";
            case "routine": return "Routine";
            default: return "Altro";
        }
    }

    /** "MER 2/12" da aaaa-mm-gg. */
    static String dayTip(String key) {
        return History.dayLabel(key, true) + " " + History.dayLabel(key, false);
    }

    static JSONArray arr(JSONObject o, String k) {
        JSONArray a = o == null ? null : o.optJSONArray(k);
        return a == null ? new JSONArray() : a;
    }
}
