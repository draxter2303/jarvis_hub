package com.draxter.jarvishub;

import android.Manifest;
import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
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
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;

/**
 * Dashboard di Jarvis Hub: cosa è arrivato dalle altre app (piano, studio, allenamento)
 * e dove vanno i dati (Claude, file sincronizzato, server Wi-Fi per le app .exe).
 */
public class MainActivity extends Activity {

    static final int REQ_SYNC = 11, REQ_IMPORT = 12, REQ_PERM = 13;
    static final String CLAUDE_PKG = "com.anthropic.claude";

    private final Handler h = new Handler(Looper.getMainLooper());
    private HubStore store;
    private TextView clock;
    private JSONObject plan, study, training;
    private boolean visible;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        store = new HubStore(this);
        Ui.window(this);
        SyncJob.schedule(this);
        if (!PlanReader.hasPermission(this)) {
            requestPermissions(new String[]{Manifest.permission.READ_CALENDAR}, REQ_PERM);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        visible = true;
        if (store.serverOn() && !ServerService.running()) ServerService.start(this);
        derive();
        build();
        refresh();
        h.post(tick);
    }

    @Override
    protected void onPause() {
        super.onPause();
        visible = false;
        h.removeCallbacks(tick);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        if (code == REQ_PERM) refresh();
    }

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (clock != null) clock.setText(new SimpleDateFormat("HH:mm", Locale.ITALIAN).format(new Date()));
            h.postDelayed(this, 1000);
        }
    };

    /** Rilegge il calendario, riscrive l'esportazione e ridisegna. */
    private void refresh() {
        final Context app = getApplicationContext();
        Export.background(new Runnable() {
            @Override
            public void run() {
                PlanReader.refresh(app);
                Export.writeNow(app);
                h.post(new Runnable() {
                    @Override
                    public void run() {
                        if (!visible) return;
                        derive();
                        build();
                    }
                });
            }
        });
    }

    private void derive() {
        try {
            plan = Derive.plan(store);
            study = Derive.study(store);
            training = Derive.training(store);
        } catch (Exception e) {
            plan = new JSONObject();
            study = new JSONObject();
            training = new JSONObject();
        }
    }

    private void click(View v, final Runnable r) {
        v.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View x) { r.run(); }
        });
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }

    // ================================================================ costruzione
    private void build() {
        int y = 0;
        View old = getWindow().getDecorView().findViewWithTag("scroll");
        if (old instanceof ScrollView) y = old.getScrollY();

        ScrollView sv = new ScrollView(this);
        sv.setTag("scroll");
        sv.setBackgroundColor(Ui.BG);
        sv.setFillViewport(true);
        LinearLayout content = Ui.column(this);
        int pad = Ui.dp(this, 18);
        content.setPadding(pad, Ui.dp(this, 24), pad, Ui.dp(this, 32));
        sv.addView(content);

        // ---- intestazione
        LinearLayout top = Ui.row(this);
        TextView brand = Ui.text(this, "◢ JARVIS // HUB", 12, Ui.TEXT, Ui.MONO_B);
        brand.setLetterSpacing(0.12f);
        top.addView(brand, Ui.weight(this, 1, 0));
        TextView upd = Ui.text(this, "AGGIORNA", 11, Ui.DIM, Ui.MONO_B);
        upd.setPadding(Ui.dp(this, 8), Ui.dp(this, 8), 0, Ui.dp(this, 8));
        click(upd, new Runnable() {
            @Override
            public void run() {
                toast("Aggiorno…");
                refresh();
            }
        });
        top.addView(upd);
        content.addView(top);

        Calendar cal = Calendar.getInstance();
        clock = Ui.text(this, new SimpleDateFormat("HH:mm", Locale.ITALIAN).format(cal.getTime()), 72, Ui.TEXT, Ui.THIN);
        clock.setPadding(0, Ui.dp(this, 10), 0, 0);
        content.addView(clock);
        int hour = cal.get(Calendar.HOUR_OF_DAY);
        String greet = hour < 13 ? "Buongiorno, Draxter." : (hour < 18 ? "Buon pomeriggio, Draxter." : "Buonasera, Draxter.");
        TextView date = Ui.text(this, new SimpleDateFormat("EEEE d MMMM", Locale.ITALIAN).format(cal.getTime()).toUpperCase(Locale.ITALIAN)
                + "  ·  " + greet, 11, Ui.DIM, Ui.MONO);
        date.setPadding(0, Ui.dp(this, 4), 0, 0);
        content.addView(date);

        // ---- stato generale
        LinearLayout st = Ui.row(this);
        int active = 0;
        if (!"none".equals(plan.optString("from", "none"))) active++;
        if (study.optBoolean("has_data")) active++;
        if (training.optBoolean("has_data")) active++;
        long last = 0;
        for (String n : store.sourceNames()) if (!n.equals("calendar")) last = Math.max(last, store.updatedAt(n));
        String out = store.syncUri() != null ? (store.syncError() != null ? "ERRORE" : "SYNC OK") : "LOCALE";
        st.addView(Ui.stat(this, active + "/3", "FONTI ATTIVE", active == 3 ? Ui.LIME : Ui.TEXT), Ui.weight(this, 1, 3));
        st.addView(Ui.stat(this, last > 0 ? new SimpleDateFormat("HH:mm", Locale.ITALIAN).format(new Date(last)) : "—",
                last > 0 && !Ui.sameDay(cal, calOf(last)) ? "ULTIMO DATO " + new SimpleDateFormat("d/M", Locale.ITALIAN).format(new Date(last)) : "ULTIMO DATO", Ui.CYAN), Ui.weight(this, 1, 3));
        st.addView(Ui.stat(this, out, "USCITA DATI", store.syncError() != null ? Ui.RED : (store.syncUri() != null ? Ui.LIME : Ui.DIM)), Ui.weight(this, 1, 3));
        content.addView(st, Ui.lp(this, 18));

        content.addView(planCard(), Ui.lp(this, 14));
        content.addView(studyCard(), Ui.lp(this, 14));
        content.addView(trainingCard(), Ui.lp(this, 14));
        content.addView(outCard(), Ui.lp(this, 14));
        content.addView(serverCard(), Ui.lp(this, 14));
        content.addView(appsCard(), Ui.lp(this, 14));
        content.addView(sourcesCard(), Ui.lp(this, 14));
        content.addView(logCard(), Ui.lp(this, 14));

        setContentView(sv);
        final int keep = y;
        if (keep > 0) sv.post(new Runnable() {
            @Override
            public void run() {
                View s = getWindow().getDecorView().findViewWithTag("scroll");
                if (s != null) s.scrollTo(0, keep);
            }
        });
    }

    private static Calendar calOf(long ms) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(ms);
        return c;
    }

    private TextView footer(String text, final String source) {
        TextView f = Ui.text(this, text + (source != null ? "   DETTAGLI ›" : ""), 10, Ui.DIM, Ui.MONO);
        f.setLetterSpacing(0.06f);
        f.setPadding(0, Ui.dp(this, 12), 0, 0);
        if (source != null) click(f, new Runnable() {
            @Override
            public void run() { openDetail(source); }
        });
        return f;
    }

    private void openDetail(String source) {
        startActivity(new Intent(this, DetailActivity.class).putExtra("source", source));
    }

    // ---------------------------------------------------------------- piano
    static int tagColor(String tag) {
        switch (tag) {
            case "studio": return Ui.LIME;
            case "allenamento": return Ui.CYAN;
            case "routine": return 0xFF4A6A70;
            default: return Ui.AMBER;
        }
    }

    private View planCard() {
        LinearLayout c = Ui.card(this);
        String from = plan.optString("from", "none");
        c.addView(Ui.header(this, "PIANO DELLA SETTIMANA" + (from.equals("plan") ? " · JARVIS PIANO" : from.equals("calendar") ? " · GOOGLE CALENDAR" : "")));
        JSONArray week = plan.optJSONArray("week");
        if (week == null || week.length() == 0) {
            if (!PlanReader.hasPermission(this)) {
                c.addView(Ui.note(this, "Per leggere il piano settimanale di Jarvis (eventi [Jarvis Routine] su Google Calendar) serve l'accesso al calendario."));
                TextView b = Ui.button(this, "CONCEDI IL CALENDARIO", Ui.LIME);
                click(b, new Runnable() {
                    @Override
                    public void run() { requestPermissions(new String[]{Manifest.permission.READ_CALENDAR}, REQ_PERM); }
                });
                c.addView(b, Ui.lp(this, 12));
            } else {
                c.addView(Ui.note(this, "Nessun evento in calendario questa settimana."));
            }
            return c;
        }

        // striscia dei 7 giorni
        LinearLayout strip = Ui.row(this);
        String today = Derive.dayKey(System.currentTimeMillis());
        for (int i = 0; i < week.length(); i++) {
            final JSONObject d = week.optJSONObject(i);
            JSONArray its = d.optJSONArray("items");
            int n = its == null ? 0 : its.length();
            boolean isToday = d.optString("date").equals(today);
            LinearLayout col = Ui.column(this);
            col.setGravity(Gravity.CENTER_HORIZONTAL);
            col.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
            col.setBackground(Ui.box(isToday ? 0x1AC6FF00 : Ui.INSET, isToday ? Ui.LIME : Ui.LINE, 3, this));
            TextView dn = Ui.text(this, d.optString("weekday"), 10, isToday ? Ui.LIME : Ui.DIM, Ui.MONO_B);
            col.addView(dn);
            TextView dd = Ui.text(this, Export.shortDate(d.optString("date")).split("/")[0], 16, isToday ? Ui.TEXT : Ui.DIM, Ui.LIGHT);
            dd.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 4));
            col.addView(dd);
            // puntini colorati per tipo
            LinearLayout dots = Ui.row(this);
            dots.setGravity(Gravity.CENTER);
            int shown = 0;
            if (its != null) for (int k = 0; k < its.length() && shown < 4; k++, shown++) {
                View dot = new View(this);
                dot.setBackground(Ui.box(tagColor(its.optJSONObject(k).optString("tag", "altro")), 0x00000000, 3, this));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(this, 4), Ui.dp(this, 4));
                lp.leftMargin = Ui.dp(this, 1);
                lp.rightMargin = Ui.dp(this, 1);
                dots.addView(dot, lp);
            }
            col.addView(dots, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 6)));
            click(col, new Runnable() {
                @Override
                public void run() { dayPopup(d); }
            });
            strip.addView(col, Ui.weight(this, 1, 2));
        }
        c.addView(strip);

        // oggi
        JSONArray its = plan.optJSONArray("today");
        TextView oh = Ui.text(this, "OGGI", 10, Ui.DIM, Ui.MONO_B);
        oh.setLetterSpacing(0.12f);
        oh.setPadding(0, Ui.dp(this, 16), 0, Ui.dp(this, 2));
        c.addView(oh);
        if (its == null || its.length() == 0) {
            c.addView(Ui.note(this, "Niente in programma oggi."));
        } else {
            long now = System.currentTimeMillis();
            boolean nextMarked = false;
            for (int k = 0; k < its.length(); k++) {
                JSONObject it = its.optJSONObject(k);
                long s = it.optLong("start_ms", 0), e = it.optLong("end_ms", 0);
                boolean past = e > 0 && now >= e, live = s > 0 && now >= s && now < e;
                boolean isNext = !past && !live && !nextMarked && !it.optBoolean("all_day");
                if (isNext) nextMarked = true;
                int tc = tagColor(it.optString("tag", "altro"));
                int bar = live ? Ui.LIME : (isNext ? Ui.CYAN : (past ? Ui.LINE : tc));
                String time = it.optBoolean("all_day") ? "TUTTO IL GIORNO" : it.optString("start") + "–" + it.optString("end");
                String right = live ? "IN CORSO" : (isNext ? "PROSSIMO" : (past ? "FATTO" : ""));
                c.addView(Ui.barRow(this, bar, time + "  ·  " + it.optString("tag", "").toUpperCase(Locale.ITALIAN), past ? Ui.DIM : tc,
                        it.optString("title"), past ? Ui.DIM : Ui.TEXT, right));
            }
        }
        c.addView(footer(plan.optInt("study_blocks_week") + " BLOCCHI STUDIO · " + plan.optInt("training_blocks_week") + " ALLENAMENTI IN SETTIMANA",
                from.equals("none") ? null : from));
        return c;
    }

    private void dayPopup(JSONObject d) {
        Ui.Hud hud = new Ui.Hud(this, "PIANO // " + d.optString("weekday"),
                new SimpleDateFormat("EEEE d MMMM", Locale.ITALIAN).format(new Date(Derive.parseDay(d.optString("date")))), Ui.CYAN);
        JSONArray its = d.optJSONArray("items");
        if (its == null || its.length() == 0) hud.line("Nessun impegno.");
        else for (int k = 0; k < its.length(); k++) {
            JSONObject it = its.optJSONObject(k);
            hud.line((it.optBoolean("all_day") ? "Tutto il giorno" : it.optString("start") + "–" + it.optString("end")) + "  " + it.optString("title"));
        }
        hud.button("CHIUDI", Ui.DIM, null).show();
    }

    // ---------------------------------------------------------------- studio
    private View studyCard() {
        LinearLayout c = Ui.card(this);
        c.addView(Ui.header(this, "STUDIO · JARVIS FOCUS"));
        if (!study.optBoolean("has_data")) {
            c.addView(Ui.text(this, "In attesa di Jarvis Focus", 18, Ui.DIM, Ui.LIGHT));
            c.addView(Ui.note(this, "Quando Jarvis Focus sarà aggiornato per la sincronizzazione, ogni sessione di studio arriverà qui da sola: ore per materia, uscite dall'app, giorni di fila."));
            return c;
        }
        long sec = study.optLong("today_sec");
        int goal = study.optInt("goal_min", 300);
        LinearLayout r = Ui.row(this);
        r.addView(Ui.text(this, Ui.hm(sec), 30, sec >= goal * 60L ? Ui.LIME : Ui.TEXT, Ui.LIGHT));
        r.addView(Ui.text(this, "  / " + Ui.hm(goal * 60L) + " oggi", 12, Ui.DIM, Ui.MONO));
        c.addView(r);
        c.addView(Ui.progress(this, sec / (float) Math.max(60, goal * 60L), Ui.LIME));

        LinearLayout s = Ui.row(this);
        s.addView(Ui.stat(this, Ui.hm(study.optLong("week_sec")), "SETTIMANA", Ui.TEXT), Ui.weight(this, 1, 3));
        s.addView(Ui.stat(this, String.valueOf(study.optInt("streak_days")), "STREAK GG", Ui.CYAN), Ui.weight(this, 1, 3));
        int distr = study.optInt("distractions_today");
        s.addView(Ui.stat(this, study.optInt("sessions_today") + " · " + distr, "SESS. · USCITE", distr == 0 ? Ui.LIME : Ui.AMBER), Ui.weight(this, 1, 3));
        c.addView(s, Ui.lp(this, 14));

        JSONArray l7 = study.optJSONArray("last7");
        if (l7 != null && l7.length() == 7) {
            long[] mins = new long[7];
            String[] labels = new String[7];
            for (int i = 0; i < 7; i++) {
                mins[i] = l7.optJSONObject(i).optLong("sec") / 60;
                labels[i] = l7.optJSONObject(i).optString("weekday");
            }
            BarChart chart = new BarChart(this);
            chart.set(mins, labels, goal);
            c.addView(chart, Ui.lp(this, 14));
        }
        JSONObject bs = study.optJSONObject("by_subject_7d");
        if (bs != null && bs.length() > 0) {
            c.addView(Ui.divider(this));
            Iterator<String> it = bs.keys();
            int n = 0;
            while (it.hasNext() && n++ < 4) {
                String k = it.next();
                c.addView(Ui.kv(this, k, Ui.hm(bs.optLong(k)), Ui.CYAN));
            }
        }
        c.addView(footer("AGGIORNATO " + Ui.when(study.optLong("updated_at")).toUpperCase(Locale.ITALIAN), "focus"));
        return c;
    }

    // ---------------------------------------------------------------- allenamento
    private View trainingCard() {
        LinearLayout c = Ui.card(this);
        c.addView(Ui.header(this, "ALLENAMENTO · CALISTHENICS E PALESTRA"));
        if (!training.optBoolean("has_data")) {
            c.addView(Ui.text(this, "In attesa del Diario", 18, Ui.DIM, Ui.LIGHT));
            c.addView(Ui.note(this, "Puoi già portare qui i tuoi allenamenti: nel Diario apri Altro › Esporta backup (JSON) e scegli Jarvis Hub dalla lista di condivisione. Quando il Diario sarà aggiornato, lo farà da solo a fine allenamento."));
            return c;
        }
        LinearLayout s = Ui.row(this);
        int wc = training.optInt("week_count");
        s.addView(Ui.stat(this, wc + "/7", "QUESTA SETT.", wc >= 6 ? Ui.LIME : Ui.TEXT), Ui.weight(this, 1, 3));
        s.addView(Ui.stat(this, Ui.hm(training.optLong("week_sec")), "TEMPO", Ui.TEXT), Ui.weight(this, 1, 3));
        s.addView(Ui.stat(this, training.has("week_avg_rpe") ? Ui.num(training.optDouble("week_avg_rpe")) : "—", "RPE MEDIO", Ui.CYAN), Ui.weight(this, 1, 3));
        c.addView(s);

        JSONArray sk = training.optJSONArray("skills");
        if (sk != null) {
            TextView h2 = Ui.text(this, "RECORD SKILL", 10, Ui.DIM, Ui.MONO_B);
            h2.setLetterSpacing(0.12f);
            h2.setPadding(0, Ui.dp(this, 16), 0, Ui.dp(this, 2));
            c.addView(h2);
            LinearLayout grid = null;
            for (int i = 0; i < sk.length(); i++) {
                if (i % 2 == 0) {
                    grid = Ui.row(this);
                    c.addView(grid, Ui.lp(this, 6));
                }
                JSONObject o = sk.optJSONObject(i);
                String v = o.has("best") ? Ui.num(o.optDouble("best")) + " " + o.optString("unit") : "—";
                grid.addView(Ui.stat(this, v, o.optString("name").toUpperCase(Locale.ITALIAN), o.has("best") ? Ui.LIME : Ui.DIM), Ui.weight(this, 1, 3));
            }
        }
        JSONArray rec = training.optJSONArray("recent");
        if (rec != null && rec.length() > 0) {
            JSONObject l = rec.optJSONObject(0);
            TextView h3 = Ui.text(this, "ULTIMO ALLENAMENTO", 10, Ui.DIM, Ui.MONO_B);
            h3.setLetterSpacing(0.12f);
            h3.setPadding(0, Ui.dp(this, 16), 0, Ui.dp(this, 2));
            c.addView(h3);
            c.addView(Ui.barRow(this, Ui.CYAN, l.optString("weekday") + " " + Export.shortDate(l.optString("date")) + "  ·  "
                            + l.optLong("dur_min") + "'" + (l.has("rpe") ? "  ·  RPE " + l.optInt("rpe") : "") + "  ·  " + l.optInt("sets") + " serie",
                    Ui.CYAN, l.optString("name"), Ui.TEXT, l.optJSONArray("records") != null ? "RECORD" : null));
        }
        String wk = training.has("plan_week") ? "SETTIMANA " + training.optInt("plan_week") + " DI 12 · " : "";
        c.addView(footer(wk + training.optInt("sessions_total") + " ALLENAMENTI SALVATI", "training"));
        return c;
    }

    // ---------------------------------------------------------------- uscita dati
    private View outCard() {
        LinearLayout c = Ui.card(this);
        c.addView(Ui.header(this, "INVIA I DATI"));
        TextView claude = Ui.button(this, "▶ INVIA IL RIASSUNTO A CLAUDE", Ui.LIME);
        click(claude, new Runnable() {
            @Override
            public void run() { sendToClaude(); }
        });
        c.addView(claude);
        LinearLayout r = Ui.row(this);
        TextView copy = Ui.button(this, "COPIA RIASSUNTO", Ui.CYAN);
        click(copy, new Runnable() {
            @Override
            public void run() { copySummary(); }
        });
        TextView share = Ui.button(this, "CONDIVIDI JSON", Ui.CYAN);
        click(share, new Runnable() {
            @Override
            public void run() { shareJson(); }
        });
        r.addView(copy, Ui.weight(this, 1, 3));
        r.addView(share, Ui.weight(this, 1, 3));
        c.addView(r, Ui.lp(this, 8));

        c.addView(Ui.divider(this));
        TextView sh = Ui.text(this, "FILE SINCRONIZZATO", 10, Ui.DIM, Ui.MONO_B);
        sh.setLetterSpacing(0.12f);
        c.addView(sh);
        String uri = store.syncUri();
        if (uri == null) {
            c.addView(Ui.note(this, "Scegli dove tenere sempre aggiornato jarvis_hub.json. Consiglio: una cartella \"Jarvis\" su Google Drive. Claude lo legge dal connettore Google Drive e le app .exe dalla cartella Drive sul PC."));
            TextView pick = Ui.button(this, "SCEGLI IL FILE (ES. GOOGLE DRIVE)", Ui.LIME);
            click(pick, new Runnable() {
                @Override
                public void run() { pickSyncFile(); }
            });
            c.addView(pick, Ui.lp(this, 12));
        } else {
            c.addView(Ui.kv(this, "File", store.syncName().isEmpty() ? "jarvis_hub.json" : store.syncName(), Ui.TEXT));
            String err = store.syncError();
            c.addView(Ui.kv(this, "Ultima scrittura", err != null ? "errore" : Ui.when(store.syncAt()), err != null ? Ui.RED : Ui.LIME));
            if (err != null) {
                TextView e = Ui.note(this, "Non riesco a scrivere il file: " + err + ". Sceglilo di nuovo.");
                e.setTextColor(Ui.RED);
                c.addView(e);
            }
            LinearLayout rr = Ui.row(this);
            TextView ch = Ui.chip(this, "CAMBIA FILE", Ui.CYAN);
            click(ch, new Runnable() {
                @Override
                public void run() { pickSyncFile(); }
            });
            TextView un = Ui.chip(this, "SCOLLEGA", Ui.DIM);
            click(un, new Runnable() {
                @Override
                public void run() {
                    try {
                        getContentResolver().releasePersistableUriPermission(Uri.parse(store.syncUri()),
                                Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                    } catch (Exception ignored) {}
                    store.setSync(null, null);
                    build();
                }
            });
            rr.addView(ch, Ui.weight(this, 1, 3));
            rr.addView(un, Ui.weight(this, 1, 3));
            c.addView(rr, Ui.lp(this, 10));
        }
        c.addView(Ui.note(this, "Copia sempre aggiornata anche qui: Android/data/com.draxter.jarvishub/files/jarvis_hub.json (" + Ui.when(store.exportAt()) + ")."));
        return c;
    }

    private String summary() {
        try {
            return Export.build(this).optString("summary_it");
        } catch (Exception e) {
            return "";
        }
    }

    private void sendToClaude() {
        String md = summary();
        Intent i = new Intent(Intent.ACTION_SEND);
        i.setType("text/plain");
        i.putExtra(Intent.EXTRA_TEXT, "Ecco i miei dati aggiornati da Jarvis Hub.\n\n" + md);
        boolean claudeOk;
        try {
            getPackageManager().getPackageInfo(CLAUDE_PKG, 0);
            claudeOk = true;
        } catch (PackageManager.NameNotFoundException e) {
            claudeOk = false;
        }
        if (claudeOk) {
            Intent direct = new Intent(i).setPackage(CLAUDE_PKG);
            try {
                startActivity(direct);
                return;
            } catch (Exception ignored) {}
        }
        startActivity(Intent.createChooser(i, "Invia a Claude"));
    }

    private void copySummary() {
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText("Jarvis Hub", summary()));
            toast("Riassunto copiato: incollalo nella chat con Claude");
        }
    }

    private void shareJson() {
        if (!Export.writeLocal(this)) {
            toast("Non riesco a preparare il file");
            return;
        }
        Uri u = ShareProvider.uri("jarvis_hub.json");
        Intent i = new Intent(Intent.ACTION_SEND);
        i.setType("application/json");
        i.putExtra(Intent.EXTRA_STREAM, u);
        i.putExtra(Intent.EXTRA_SUBJECT, "jarvis_hub.json");
        i.setClipData(ClipData.newRawUri("jarvis_hub.json", u));
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(Intent.createChooser(i, "Condividi jarvis_hub.json"));
    }

    private void pickSyncFile() {
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("application/json");
        i.putExtra(Intent.EXTRA_TITLE, "jarvis_hub.json");
        try {
            startActivityForResult(i, REQ_SYNC);
        } catch (Exception e) {
            toast("Nessuna app per scegliere i file");
        }
    }

    // ---------------------------------------------------------------- server Wi-Fi
    private View serverCard() {
        LinearLayout c = Ui.card(this);
        c.addView(Ui.header(this, "SERVER WI-FI · APP .EXE SUL PC"));
        final boolean on = ServerService.running();
        if (on) {
            List<String> ips = LanServer.addresses();
            TextView addr = Ui.text(this, ips.isEmpty() ? "nessuna rete" : ips.get(0) + ":" + LanServer.PORT, 22, ips.isEmpty() ? Ui.AMBER : Ui.LIME, Ui.MONO_B);
            addr.setTextIsSelectable(true);
            c.addView(addr);
            LinearLayout tr = Ui.row(this);
            tr.setPadding(0, Ui.dp(this, 10), 0, 0);
            TextView tk = Ui.text(this, "CODICE  " + HubStore.prettyToken(store.token()), 16, Ui.TEXT, Ui.MONO_B);
            tk.setTextIsSelectable(true);
            tr.addView(tk, Ui.weight(this, 1, 0));
            TextView nt = Ui.chip(this, "NUOVO CODICE", Ui.DIM);
            click(nt, new Runnable() {
                @Override
                public void run() { confirmNewToken(); }
            });
            tr.addView(nt);
            c.addView(tr);
            if (ips.isEmpty()) c.addView(Ui.note(this, "Collega il telefono alla stessa rete Wi-Fi del PC."));
            c.addView(Ui.note(this, "Il PC chiede i dati a http://" + (ips.isEmpty() ? "IP" : ips.get(0)) + ":" + LanServer.PORT
                    + "/api/v1/snapshot con il codice. Può anche trovare il telefono da solo (UDP " + LanServer.DISCOVERY_PORT + ") e mandare dati con POST /api/v1/packet."));
        } else {
            c.addView(Ui.text(this, "Spento", 18, Ui.DIM, Ui.LIGHT));
            c.addView(Ui.note(this, "Accendilo quando un'app sul PC deve leggere o mandare dati via Wi-Fi. Resta attivo con una notifica fissa finché non lo spegni."));
            if (ServerService.lastError() != null) {
                TextView e = Ui.note(this, "Ultimo errore: " + ServerService.lastError());
                e.setTextColor(Ui.RED);
                c.addView(e);
            }
        }
        TextView b = Ui.button(this, on ? "SPEGNI IL SERVER" : "ACCENDI IL SERVER", on ? Ui.RED : Ui.LIME);
        click(b, new Runnable() {
            @Override
            public void run() {
                store.setServerOn(!on);
                if (on) ServerService.stop(MainActivity.this);
                else ServerService.start(MainActivity.this);
                h.postDelayed(new Runnable() {
                    @Override
                    public void run() { if (visible) build(); }
                }, 600);
            }
        });
        c.addView(b, Ui.lp(this, 14));
        return c;
    }

    private void confirmNewToken() {
        new Ui.Hud(this, "SERVER // CODICE", "Creare un nuovo codice?", Ui.AMBER)
                .line("Le app sul PC che usano il codice attuale smetteranno di funzionare finché non inserisci quello nuovo.")
                .button("NUOVO CODICE", Ui.AMBER, new Runnable() {
                    @Override
                    public void run() {
                        store.newToken();
                        if (ServerService.running()) ServerService.start(MainActivity.this); // aggiorna la notifica
                        build();
                    }
                })
                .button("ANNULLA", Ui.DIM, null)
                .show();
    }

    // ---------------------------------------------------------------- app collegate
    private boolean installed(String pkg) {
        try {
            getPackageManager().getPackageInfo(pkg, 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    private View appsCard() {
        LinearLayout c = Ui.card(this);
        c.addView(Ui.header(this, "APP COLLEGATE"));
        for (final String pending : store.pending()) {
            LinearLayout box = Ui.column(this);
            box.setBackground(Ui.box(0x14FFB300, Ui.AMBER, 3, this));
            int p = Ui.dp(this, 12);
            box.setPadding(p, p, p, p);
            box.addView(Ui.text(this, "VUOLE MANDARE DATI", 10, Ui.AMBER, Ui.MONO_B));
            TextView n = Ui.text(this, pending, 14, Ui.TEXT, Ui.MONO);
            n.setPadding(0, Ui.dp(this, 6), 0, 0);
            box.addView(n);
            LinearLayout r = Ui.row(this);
            TextView ok = Ui.chip(this, "AUTORIZZA", Ui.LIME);
            click(ok, new Runnable() {
                @Override
                public void run() {
                    store.allow(pending);
                    build();
                }
            });
            TextView no = Ui.chip(this, "BLOCCA", Ui.RED);
            click(no, new Runnable() {
                @Override
                public void run() {
                    store.block(pending);
                    build();
                }
            });
            r.addView(ok, Ui.weight(this, 1, 3));
            r.addView(no, Ui.weight(this, 1, 3));
            box.addView(r, Ui.lp(this, 10));
            c.addView(box, Ui.lp(this, 0));
            View sp = new View(this);
            c.addView(sp, new LinearLayout.LayoutParams(1, Ui.dp(this, 10)));
        }
        for (final String pkg : store.knownApps()) {
            boolean inst = installed(pkg);
            // l'app di pianificazione non esiste ancora: la mostro solo quando c'è
            if (pkg.equals("com.draxter.jarvisplan") && !inst && store.lastFrom(pkg) == 0) continue;
            boolean blocked = store.isBlocked(pkg);
            long lastData = store.lastFrom(pkg);
            String state = blocked ? "BLOCCATA" : (lastData > 0 ? "OK" : (inst ? "IN ATTESA" : "—"));
            int col = blocked ? Ui.RED : (lastData > 0 ? Ui.LIME : (inst ? Ui.CYAN : Ui.LINE));
            String sub = blocked ? "tocca per sbloccare"
                    : (lastData > 0 ? "ultimo dato " + Ui.when(lastData)
                    : (inst ? "installata · aspetta l'aggiornamento per sincronizzarsi" : "non installata"));
            LinearLayout row = Ui.barRow(this, col, sub, Ui.DIM, HubStore.appName(pkg), inst ? Ui.TEXT : Ui.DIM, state);
            if (blocked) click(row, new Runnable() {
                @Override
                public void run() {
                    store.allow(pkg);
                    build();
                }
            });
            c.addView(row);
        }
        c.addView(Ui.note(this, "Le app mandano i dati a content://" + HubProvider.AUTHORITY + " (istruzioni in PROTOCOLLO.md). Le app Jarvis sono già autorizzate; le altre chiedono il permesso qui."));
        TextView imp = Ui.button(this, "IMPORTA UN FILE .JSON", Ui.CYAN);
        click(imp, new Runnable() {
            @Override
            public void run() {
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("*/*");
                i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"application/json", "text/plain", "application/octet-stream"});
                try {
                    startActivityForResult(i, REQ_IMPORT);
                } catch (Exception e) {
                    toast("Nessuna app per scegliere i file");
                }
            }
        });
        c.addView(imp, Ui.lp(this, 12));
        return c;
    }

    // ---------------------------------------------------------------- fonti e registro
    private View sourcesCard() {
        LinearLayout c = Ui.card(this);
        c.addView(Ui.header(this, "FONTI SALVATE"));
        List<String> names = store.sourceNames();
        if (names.isEmpty()) c.addView(Ui.note(this, "Ancora niente."));
        for (final String n : names) {
            JSONObject s = store.source(n);
            if (s == null) continue;
            JSONArray ev = s.optJSONArray("events");
            String info = (ev == null ? 0 : ev.length()) + " eventi · " + Ui.when(s.optLong("updated_at"));
            LinearLayout row = Ui.barRow(this, Ui.CYAN, info, Ui.DIM, Derive.sourceTitle(n), Ui.TEXT, "›");
            click(row, new Runnable() {
                @Override
                public void run() { openDetail(n); }
            });
            c.addView(row);
        }
        return c;
    }

    private View logCard() {
        LinearLayout c = Ui.card(this);
        c.addView(Ui.header(this, "REGISTRO"));
        JSONArray l = store.logs();
        if (l.length() == 0) c.addView(Ui.note(this, "Qui compare ogni invio ricevuto, riuscito o no."));
        for (int i = 0; i < Math.min(8, l.length()); i++) {
            JSONObject o = l.optJSONObject(i);
            boolean ok = o.optBoolean("ok");
            String from = o.optString("from");
            String who = from.startsWith("com.") || from.startsWith("it.") ? HubStore.appName(from) : from;
            TextView t1 = Ui.text(this, Ui.when(o.optLong("t")).toUpperCase(Locale.ITALIAN) + "  ·  " + who, 10, ok ? Ui.LIME : Ui.RED, Ui.MONO_B);
            t1.setPadding(0, Ui.dp(this, i == 0 ? 0 : 10), 0, 0);
            c.addView(t1);
            TextView t2 = Ui.text(this, o.optString("msg"), 12, Ui.DIM, Ui.MONO);
            t2.setPadding(0, Ui.dp(this, 4), 0, 0);
            t2.setLineSpacing(0, 1.15f);
            c.addView(t2);
        }
        return c;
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
            store.setSync(u.toString(), displayName(u));
            toast("File collegato: lo aggiorno a ogni nuovo dato");
            refresh();
        } else if (req == REQ_IMPORT) {
            final Context app = getApplicationContext();
            Export.background(new Runnable() {
                @Override
                public void run() {
                    String txt = null;
                    String err = null;
                    try {
                        InputStream in = app.getContentResolver().openInputStream(u);
                        if (in == null) throw new Exception("file non leggibile");
                        try { txt = HubStore.readAll(in, Ingest.MAX_BYTES); } finally { in.close(); }
                    } catch (Exception e) {
                        err = e.getMessage();
                    }
                    final Ingest.Result r = txt != null ? Ingest.text(new HubStore(app), txt, "file") : null;
                    final String fe = err;
                    h.post(new Runnable() {
                        @Override
                        public void run() {
                            if (r == null) result(false, "Non riesco a leggere il file: " + fe);
                            else result(r.ok, r.message);
                            derive();
                            build();
                        }
                    });
                }
            });
        }
    }

    private void result(boolean ok, String msg) {
        new Ui.Hud(this, ok ? "DATI // RICEVUTI" : "DATI // ERRORE", ok ? "Importazione completata" : "Importazione non riuscita", ok ? Ui.LIME : Ui.RED)
                .line(msg)
                .button("OK", ok ? Ui.LIME : Ui.DIM, null)
                .show();
    }

    private String displayName(Uri u) {
        Cursor c = null;
        try {
            c = getContentResolver().query(u, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null);
            if (c != null && c.moveToFirst()) return c.getString(0);
        } catch (Exception ignored) {
        } finally {
            if (c != null) c.close();
        }
        return "jarvis_hub.json";
    }
}
