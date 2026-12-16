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
import android.animation.ArgbEvaluator;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.LinearInterpolator;
import android.widget.FrameLayout;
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

    // guscio costruito una volta sola: si cambia solo il contenuto (niente setContentView a ogni tocco)
    private ScrollView sv;
    private LinearLayout content;
    private View tabInd;
    private final TextView[] tabIcons = new TextView[TABS.length], tabLabels = new TextView[TABS.length];
    private boolean loaded, refreshing;
    private TextView refreshIcon;
    private ObjectAnimator spin;

    static final int QUIET = 0, ENTER = 1, SWITCH = 2;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        store = new HubStore(this);
        ui = getSharedPreferences("jarvis_hub_ui", MODE_PRIVATE);
        tab = Math.max(0, Math.min(TABS.length - 1, ui.getInt("tab", 0)));
        studyRange = ui.getInt("range", 0);
        Ui.window(this);
        setContentView(shell());
        SyncJob.schedule(this);
        if (!PlanReader.hasPermission(this)) {
            requestPermissions(new String[]{Manifest.permission.READ_CALENDAR}, REQ_PERM);
        }
        // i dati si leggono in background: l'app si apre subito, poi il contenuto entra con un'animazione
        final Context app = getApplicationContext();
        Export.background(new Runnable() {
            @Override
            public void run() {
                final Model md = load(app);
                h.post(new Runnable() {
                    @Override
                    public void run() {
                        if (loaded) return; // l'aggiornamento di onResume è arrivato prima
                        m = md;
                        loaded = true;
                        render(ENTER);
                    }
                });
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        visible = true;
        if (store.serverOn() && !ServerService.running()) ServerService.start(this);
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
        if (refreshing) return;
        refreshing = true;
        spinRefresh(true);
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
                        refreshing = false;
                        spinRefresh(false);
                        m = md;
                        boolean first = !loaded;
                        loaded = true;
                        if (visible || first) render(first ? ENTER : QUIET); // senza flash: stessa posizione, grafici già completi
                    }
                });
            }
        });
    }

    /** ↻ gira mentre aggiorno. */
    private void spinRefresh(boolean on) {
        if (refreshIcon == null) return;
        if (on) {
            if (spin == null || !spin.isRunning()) {
                spin = ObjectAnimator.ofFloat(refreshIcon, "rotation", 0f, 360f);
                spin.setDuration(800);
                spin.setRepeatCount(ValueAnimator.INFINITE);
                spin.setInterpolator(new LinearInterpolator());
                spin.start();
            }
            refreshIcon.setTextColor(Ui.CYAN);
        } else {
            if (spin != null) spin.cancel();
            refreshIcon.animate().rotation(0f).setDuration(200).start();
            refreshIcon.setTextColor(Ui.DIM);
        }
    }

    // ================================================================ aiuti per le schede
    void click(View v, final Runnable r) {
        Ui.onTap(v, Ui.CYAN, r);
    }

    void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }

    void openDetail(String source) {
        startActivity(new Intent(this, DetailActivity.class).putExtra("source", source));
    }

    int dp(float v) { return Ui.dp(this, v); }

    /** Ridisegna la scheda corrente mantenendo la posizione, senza animazioni né lampi. */
    void rebuild() {
        saveScroll();
        render(QUIET);
    }

    /** Come rebuild (lo usano le schede). */
    void build() { rebuild(); }

    void switchTab(int t) {
        if (t == tab) {
            if (sv != null) sv.smoothScrollTo(0, 0); // secondo tocco sulla scheda: torna in cima
            return;
        }
        saveScroll();
        tab = t;
        paintTabs(true);
        render(SWITCH);
    }

    private void saveScroll() {
        if (sv != null) scroll[tab] = sv.getScrollY();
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
        LinearLayout upd = Ui.row(this);
        upd.setPadding(dp(10), dp(8), dp(4), dp(8));
        refreshIcon = Ui.text(this, "↻", 14, refreshing ? Ui.CYAN : Ui.DIM, Ui.MONO_B);
        upd.addView(refreshIcon);
        TextView lbl = Ui.text(this, " AGGIORNA", 11, Ui.DIM, Ui.MONO_B);
        lbl.setLetterSpacing(0.08f);
        upd.addView(lbl);
        click(upd, new Runnable() {
            @Override
            public void run() { refresh(); }
        });
        top.addView(upd);
        if (refreshing) h.post(new Runnable() {
            @Override
            public void run() { spinRefresh(true); }
        });
        return top;
    }

    // ================================================================ costruzione
    /** Guscio fisso: area di scorrimento e barra delle schede. Si costruisce una volta sola. */
    private View shell() {
        LinearLayout root = Ui.column(this);
        root.setBackgroundColor(Ui.BG);
        sv = new ScrollView(this);
        sv.setTag("scroll");
        sv.setFillViewport(true);
        sv.setVerticalScrollBarEnabled(false);
        sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        content = Ui.column(this);
        content.setPadding(dp(18), dp(20), dp(18), dp(28));
        sv.addView(content);
        // in attesa dei dati: intestazione e un segnale che pulsa (dura pochi istanti)
        content.addView(header(null));
        TextView wait = Ui.text(this, "◌  CARICO I DATI…", 11, Ui.DIM, Ui.MONO_B);
        wait.setLetterSpacing(0.14f);
        wait.setGravity(Gravity.CENTER);
        wait.setPadding(0, dp(140), 0, 0);
        ObjectAnimator pulse = ObjectAnimator.ofFloat(wait, "alpha", 0.25f, 1f);
        pulse.setDuration(650);
        pulse.setRepeatMode(ValueAnimator.REVERSE);
        pulse.setRepeatCount(ValueAnimator.INFINITE);
        pulse.start();
        content.addView(wait);
        root.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        root.addView(tabBar());
        return root;
    }

    private View tabView() {
        try {
            switch (tab) {
                case 1: return TabStudy.build(this);
                case 2: return TabTraining.build(this);
                case 3: return TabPlan.build(this);
                case 4: return TabData.build(this);
                default: return TabToday.build(this);
            }
        } catch (Exception e) {
            return Ui.empty(this, "Errore nella scheda", String.valueOf(e));
        }
    }

    /**
     * Disegna la scheda corrente nel guscio.
     *   QUIET  dati aggiornati o scelta nella scheda: stessa posizione, niente animazioni (nessun lampo)
     *   ENTER  prima apertura: i riquadri entrano uno dopo l'altro
     *   SWITCH cambio di scheda: dissolvenza e piccolo scorrimento
     */
    void render(final int mode) {
        if (!loaded || content == null) return;
        if (mode == SWITCH) {
            content.animate().cancel();
            content.animate().alpha(0f).translationY(-dp(6)).setDuration(90).withEndAction(new Runnable() {
                @Override
                public void run() {
                    fill(false);
                    sv.scrollTo(0, scroll[tab]);
                    content.setTranslationY(dp(14));
                    content.animate().alpha(1f).translationY(0f).setDuration(240).setInterpolator(new DecelerateInterpolator(2f)).start();
                    final int y = scroll[tab];
                    if (y > 0) sv.post(new Runnable() {
                        @Override
                        public void run() { sv.scrollTo(0, y); }
                    });
                }
            }).start();
            return;
        }
        fill(mode == QUIET);
        content.setAlpha(1f);
        content.setTranslationY(0f);
        if (mode == ENTER) {
            View body = content.getChildAt(0);
            if (body instanceof ViewGroup) Ui.stagger((ViewGroup) body, 9);
        }
        final int y = scroll[tab];
        sv.post(new Runnable() {
            @Override
            public void run() { sv.scrollTo(0, y); }
        });
    }

    private void fill(boolean quiet) {
        clock = null;
        live = null;
        Charts.quiet = quiet;
        View body;
        try {
            body = tabView();
        } finally {
            Charts.quiet = false;
        }
        content.removeAllViews();
        content.addView(body);
    }

    private View tabBar() {
        FrameLayout wrap = new FrameLayout(this);
        LinearLayout col = Ui.column(this);
        View line = new View(this);
        line.setBackgroundColor(Ui.LINE);
        col.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));
        final LinearLayout bar = Ui.row(this);
        bar.setBackgroundColor(Ui.PANEL);
        for (int i = 0; i < TABS.length; i++) {
            final int idx = i;
            LinearLayout it = Ui.column(this);
            it.setGravity(Gravity.CENTER_HORIZONTAL);
            it.setPadding(0, dp(10), 0, dp(10));
            TextView ic = Ui.text(this, TAB_ICONS[i], 16, Ui.DIM, Ui.MONO_B);
            ic.setGravity(Gravity.CENTER);
            ic.setPadding(0, 0, 0, dp(4));
            it.addView(ic);
            TextView lb = Ui.text(this, TABS[i], 9, Ui.DIM, Ui.MONO_B);
            lb.setLetterSpacing(0.08f);
            lb.setGravity(Gravity.CENTER);
            it.addView(lb);
            tabIcons[i] = ic;
            tabLabels[i] = lb;
            click(it, new Runnable() {
                @Override
                public void run() { switchTab(idx); }
            });
            bar.addView(it, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        }
        col.addView(bar);
        wrap.addView(col);
        // indicatore che scivola sotto la scheda scelta
        tabInd = new View(this);
        tabInd.setBackgroundColor(Ui.LIME);
        FrameLayout.LayoutParams ip = new FrameLayout.LayoutParams(dp(26), dp(2), Gravity.TOP | Gravity.START);
        ip.topMargin = dp(1);
        wrap.addView(tabInd, ip);
        bar.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override
            public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
                if (r - l != or - ol) paintTabs(false);
            }
        });
        paintTabs(false);
        return wrap;
    }

    /** Colori della barra e posizione dell'indicatore; con animate scivolano invece di saltare. */
    void paintTabs(boolean animate) {
        if (tabInd == null) return;
        int w = ((View) tabIcons[0].getParent()).getWidth();
        float x = tab * w + (w - dp(26)) / 2f;
        if (animate && w > 0) tabInd.animate().translationX(x).setDuration(260).setInterpolator(new DecelerateInterpolator(2f)).start();
        else tabInd.setTranslationX(x);
        boolean pend = !store.pending().isEmpty();
        for (int i = 0; i < TABS.length; i++) {
            boolean on = i == tab;
            int icTo = on ? Ui.LIME : Ui.DIM;
            int lbTo = on ? Ui.TEXT : (i == 4 && pend ? Ui.AMBER : Ui.DIM);
            if (animate) {
                colorTo(tabIcons[i], icTo);
                colorTo(tabLabels[i], lbTo);
                if (on) {
                    tabIcons[i].setScaleX(0.8f);
                    tabIcons[i].setScaleY(0.8f);
                    tabIcons[i].animate().scaleX(1f).scaleY(1f).setDuration(320)
                            .setInterpolator(new android.view.animation.OvershootInterpolator(3f)).start();
                }
            } else {
                tabIcons[i].setTextColor(icTo);
                tabLabels[i].setTextColor(lbTo);
            }
        }
    }

    private static void colorTo(final TextView t, int to) {
        int from = t.getCurrentTextColor();
        if (from == to) return;
        ValueAnimator va = ValueAnimator.ofObject(new ArgbEvaluator(), from, to);
        va.setDuration(200);
        va.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator a) { t.setTextColor((Integer) a.getAnimatedValue()); }
        });
        va.start();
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
