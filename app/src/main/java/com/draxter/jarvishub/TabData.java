package com.draxter.jarvishub;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.List;
import java.util.Locale;

/** Scheda DATI: invio a Claude, file sincronizzato, server Wi-Fi, app collegate, fonti e registro. */
final class TabData {

    private TabData() {}

    static final String CLAUDE_PKG = "com.anthropic.claude";

    static View build(MainActivity a) {
        LinearLayout col = Ui.column(a);
        col.addView(a.header("DATI"));
        TextView title = Ui.text(a, "Dati", 34, Ui.TEXT, Ui.THIN);
        title.setPadding(0, a.dp(12), 0, 0);
        col.addView(title);
        col.addView(Ui.note(a, "Dove arrivano e dove vanno i dati di Jarvis."));
        col.addView(outCard(a), Ui.lp(a, 18));
        col.addView(widgetCard(a), Ui.lp(a, 14));
        col.addView(serverCard(a), Ui.lp(a, 14));
        col.addView(appsCard(a), Ui.lp(a, 14));
        col.addView(sourcesCard(a), Ui.lp(a, 14));
        col.addView(logCard(a), Ui.lp(a, 14));
        return col;
    }

    static View outCard(final MainActivity a) {
        LinearLayout c = Ui.card(a);
        c.addView(Ui.header(a, "INVIA I DATI"));
        TextView claude = Ui.button(a, "▶ INVIA IL RIASSUNTO A CLAUDE", Ui.LIME);
        a.click(claude, new Runnable() {
            @Override
            public void run() { sendToClaude(a); }
        });
        c.addView(claude);
        LinearLayout r = Ui.row(a);
        TextView copy = Ui.button(a, "COPIA RIASSUNTO", Ui.CYAN);
        a.click(copy, new Runnable() {
            @Override
            public void run() { copySummary(a); }
        });
        TextView share = Ui.button(a, "CONDIVIDI JSON", Ui.CYAN);
        a.click(share, new Runnable() {
            @Override
            public void run() { shareJson(a); }
        });
        r.addView(copy, Ui.weight(a, 1, 3));
        r.addView(share, Ui.weight(a, 1, 3));
        c.addView(r, Ui.lp(a, 8));

        c.addView(Ui.divider(a));
        TextView sh = Ui.text(a, "FILE SINCRONIZZATO", 10, Ui.DIM, Ui.MONO_B);
        sh.setLetterSpacing(0.12f);
        c.addView(sh);
        String uri = a.store.syncUri();
        if (uri == null) {
            c.addView(Ui.note(a, "Scegli dove tenere sempre aggiornato jarvis_hub.json. Consiglio: una cartella \"Jarvis\" su Google Drive. Claude lo legge dal connettore Google Drive e le app .exe dalla cartella Drive sul PC."));
            TextView pick = Ui.button(a, "SCEGLI IL FILE (ES. GOOGLE DRIVE)", Ui.LIME);
            a.click(pick, new Runnable() {
                @Override
                public void run() { pickSyncFile(a); }
            });
            c.addView(pick, Ui.lp(a, 12));
        } else {
            c.addView(Ui.kv(a, "File", a.store.syncName().isEmpty() ? "jarvis_hub.json" : a.store.syncName(), Ui.TEXT));
            String err = a.store.syncError();
            c.addView(Ui.kv(a, "Ultima scrittura", err != null ? "errore" : Ui.when(a.store.syncAt()), err != null ? Ui.RED : Ui.LIME));
            if (err != null) {
                TextView e = Ui.note(a, "Non riesco a scrivere il file: " + err + ". Sceglilo di nuovo.");
                e.setTextColor(Ui.RED);
                c.addView(e);
            }
            LinearLayout rr = Ui.row(a);
            TextView ch = Ui.chip(a, "CAMBIA FILE", Ui.CYAN);
            a.click(ch, new Runnable() {
                @Override
                public void run() { pickSyncFile(a); }
            });
            TextView un = Ui.chip(a, "SCOLLEGA", Ui.DIM);
            a.click(un, new Runnable() {
                @Override
                public void run() {
                    try {
                        a.getContentResolver().releasePersistableUriPermission(Uri.parse(a.store.syncUri()),
                                Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                    } catch (Exception ignored) {}
                    a.store.setSync(null, null);
                    a.rebuild();
                }
            });
            rr.addView(ch, Ui.weight(a, 1, 3));
            rr.addView(un, Ui.weight(a, 1, 3));
            c.addView(rr, Ui.lp(a, 10));
        }
        c.addView(Ui.note(a, "Copia sempre aggiornata anche qui: Android/data/com.draxter.jarvishub/files/jarvis_hub.json (" + Ui.when(a.store.exportAt()) + ")."));
        return c;
    }

    static String summary(final MainActivity a) {
        try {
            return Export.build(a).optString("summary_it");
        } catch (Exception e) {
            return "";
        }
    }

    static void sendToClaude(final MainActivity a) {
        String md = summary(a);
        Intent i = new Intent(Intent.ACTION_SEND);
        i.setType("text/plain");
        i.putExtra(Intent.EXTRA_TEXT, "Ecco i miei dati aggiornati da Jarvis Hub.\n\n" + md);
        boolean claudeOk;
        try {
            a.getPackageManager().getPackageInfo(CLAUDE_PKG, 0);
            claudeOk = true;
        } catch (PackageManager.NameNotFoundException e) {
            claudeOk = false;
        }
        if (claudeOk) {
            Intent direct = new Intent(i).setPackage(CLAUDE_PKG);
            try {
                a.startActivity(direct);
                return;
            } catch (Exception ignored) {}
        }
        a.startActivity(Intent.createChooser(i, "Invia a Claude"));
    }

    static void copySummary(final MainActivity a) {
        ClipboardManager cm = (ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText("Jarvis Hub", summary(a)));
            a.toast("Riassunto copiato: incollalo nella chat con Claude");
        }
    }

    static void shareJson(final MainActivity a) {
        if (!Export.writeLocal(a)) {
            a.toast("Non riesco a preparare il file");
            return;
        }
        Uri u = ShareProvider.uri("jarvis_hub.json");
        Intent i = new Intent(Intent.ACTION_SEND);
        i.setType("application/json");
        i.putExtra(Intent.EXTRA_STREAM, u);
        i.putExtra(Intent.EXTRA_SUBJECT, "jarvis_hub.json");
        i.setClipData(ClipData.newRawUri("jarvis_hub.json", u));
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        a.startActivity(Intent.createChooser(i, "Condividi jarvis_hub.json"));
    }

    static void pickSyncFile(final MainActivity a) {
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("application/json");
        i.putExtra(Intent.EXTRA_TITLE, "jarvis_hub.json");
        try {
            a.startActivityForResult(i, MainActivity.REQ_SYNC);
        } catch (Exception e) {
            a.toast("Nessuna app per scegliere i file");
        }
    }

    // ---------------------------------------------------------------- file per il widget
    static View widgetCard(final MainActivity a) {
        LinearLayout c = Ui.card(a);
        c.addView(Ui.header(a, "WIDGET DI CLAUDE · " + Widget.FILE.toUpperCase(Locale.ITALIAN)));
        String uri = a.store.widgetUri();
        if (uri == null) {
            c.addView(Ui.text(a, "Non collegato", 18, Ui.DIM, Ui.LIGHT));
            c.addView(Ui.note(a, "Il widget di Claude legge " + Widget.FILE + " dalla cartella \"Jarvis\" del tuo Google Drive: esame, studio di oggi e della settimana, capitoli del programma. "
                    + "Crealo una volta lì dentro: l'hub lo riscrive a ogni nuovo dato, ogni 3 ore e a ogni apertura. Se c'è già, sceglilo invece di crearne un altro."));
            LinearLayout r = Ui.row(a);
            TextView mk = Ui.chip(a, "CREA IN DRIVE/JARVIS", Ui.LIME);
            a.click(mk, new Runnable() {
                @Override
                public void run() { pickWidgetFile(a, true); }
            });
            TextView op = Ui.chip(a, "SCEGLI ESISTENTE", Ui.CYAN);
            a.click(op, new Runnable() {
                @Override
                public void run() { pickWidgetFile(a, false); }
            });
            r.addView(mk, Ui.weight(a, 1, 3));
            r.addView(op, Ui.weight(a, 1, 3));
            c.addView(r, Ui.lp(a, 12));
        } else {
            String err = a.store.widgetError();
            long at = a.store.widgetAt();
            String name = a.store.widgetName().isEmpty() ? Widget.FILE : a.store.widgetName();
            TextView big = Ui.text(a, err != null ? "Errore di scrittura" : (at > 0 ? "Scritto " + Ui.when(at) : "In attesa della prima scrittura"),
                    18, err != null ? Ui.RED : (at > 0 ? Ui.LIME : Ui.AMBER), Ui.LIGHT);
            c.addView(big);
            c.addView(Ui.kv(a, "File", name, name.equals(Widget.FILE) ? Ui.TEXT : Ui.AMBER));
            String mime = a.store.widgetMime();
            c.addView(Ui.kv(a, "Tipo", mime.isEmpty() ? "?" : mime, Widget.MIME.equals(mime) ? Ui.TEXT : Ui.AMBER));
            if (a.store.widgetBytes() > 0) c.addView(Ui.kv(a, "Dimensione", a.store.widgetBytes() + " byte su " + Widget.MAX_BYTES, Ui.TEXT));
            if (!name.equals(Widget.FILE)) {
                TextView w = Ui.note(a, "Il nome non è esattamente " + Widget.FILE + ": il widget non lo troverà. Rinominalo in Drive o crealo di nuovo.");
                w.setTextColor(Ui.AMBER);
                c.addView(w);
            }
            if (!mime.isEmpty() && !Widget.MIME.equals(mime)) {
                TextView w = Ui.note(a, "Il file è di tipo " + mime + " invece di " + Widget.MIME + ": il connettore Drive potrebbe non leggerlo come testo. Meglio crearlo da qui.");
                w.setTextColor(Ui.AMBER);
                c.addView(w);
            }
            if (err != null) {
                TextView e = Ui.note(a, "Non riesco a scrivere il file: " + err + ". Collegalo di nuovo.");
                e.setTextColor(Ui.RED);
                c.addView(e);
            }
            LinearLayout rr = Ui.row(a);
            TextView now = Ui.chip(a, "SCRIVI ORA", Ui.LIME);
            a.click(now, new Runnable() {
                @Override
                public void run() {
                    a.toast("Scrivo " + Widget.FILE + "…");
                    a.refresh();
                }
            });
            TextView un = Ui.chip(a, "SCOLLEGA", Ui.DIM);
            a.click(un, new Runnable() {
                @Override
                public void run() {
                    try {
                        a.getContentResolver().releasePersistableUriPermission(Uri.parse(a.store.widgetUri()),
                                Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                    } catch (Exception ignored) {}
                    a.store.setWidget(null, null, null);
                    a.rebuild();
                }
            });
            rr.addView(now, Ui.weight(a, 1, 3));
            rr.addView(un, Ui.weight(a, 1, 3));
            c.addView(rr, Ui.lp(a, 12));
        }
        try {
            JSONObject p = Widget.program(a.store);
            c.addView(Ui.note(a, "Contenuto: oggi " + Fmt.hm(a.m.study.optLong("today_sec")) + " · capitoli "
                    + (p.optBoolean("has_data") ? p.optInt("done") + "/" + p.optInt("total") : "non segnati (scheda STUDIO)")
                    + " · copia locale in Android/data/com.draxter.jarvishub/files/" + Widget.FILE));
        } catch (Exception ignored) {}
        return c;
    }

    /** create = crea il file nuovo (tipo text/plain), altrimenti apre quello che c'è già in Drive. */
    static void pickWidgetFile(final MainActivity a, boolean create) {
        Intent i;
        if (create) {
            i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            i.setType(Widget.MIME);
            i.putExtra(Intent.EXTRA_TITLE, Widget.FILE);
        } else {
            i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.setType("*/*");
            i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{Widget.MIME, "application/json", "application/octet-stream"});
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                    | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        }
        i.addCategory(Intent.CATEGORY_OPENABLE);
        try {
            a.startActivityForResult(i, create ? MainActivity.REQ_WIDGET_NEW : MainActivity.REQ_WIDGET_OPEN);
        } catch (Exception e) {
            a.toast("Nessuna app per scegliere i file");
        }
    }

    // ---------------------------------------------------------------- server Wi-Fi
    static View serverCard(final MainActivity a) {
        LinearLayout c = Ui.card(a);
        c.addView(Ui.header(a, "SERVER WI-FI · APP .EXE SUL PC"));
        final boolean on = ServerService.running();
        if (on) {
            List<String> ips = LanServer.addresses();
            TextView addr = Ui.text(a, ips.isEmpty() ? "nessuna rete" : ips.get(0) + ":" + LanServer.PORT, 22, ips.isEmpty() ? Ui.AMBER : Ui.LIME, Ui.MONO_B);
            addr.setTextIsSelectable(true);
            c.addView(addr);
            LinearLayout tr = Ui.row(a);
            tr.setPadding(0, Ui.dp(a, 10), 0, 0);
            TextView tk = Ui.text(a, "CODICE  " + HubStore.prettyToken(a.store.token()), 16, Ui.TEXT, Ui.MONO_B);
            tk.setTextIsSelectable(true);
            tr.addView(tk, Ui.weight(a, 1, 0));
            TextView nt = Ui.chip(a, "NUOVO CODICE", Ui.DIM);
            a.click(nt, new Runnable() {
                @Override
                public void run() { confirmNewToken(a); }
            });
            tr.addView(nt);
            c.addView(tr);
            if (ips.isEmpty()) c.addView(Ui.note(a, "Collega il telefono alla stessa rete Wi-Fi del PC."));
            c.addView(Ui.note(a, "Il PC chiede i dati a http://" + (ips.isEmpty() ? "IP" : ips.get(0)) + ":" + LanServer.PORT
                    + "/api/v1/snapshot con il codice. Può anche trovare il telefono da solo (UDP " + LanServer.DISCOVERY_PORT + ") e mandare dati con POST /api/v1/packet."));
        } else {
            c.addView(Ui.text(a, "Spento", 18, Ui.DIM, Ui.LIGHT));
            c.addView(Ui.note(a, "Accendilo quando un'app sul PC deve leggere o mandare dati via Wi-Fi. Resta attivo con una notifica fissa finché non lo spegni."));
            if (ServerService.lastError() != null) {
                TextView e = Ui.note(a, "Ultimo errore: " + ServerService.lastError());
                e.setTextColor(Ui.RED);
                c.addView(e);
            }
        }
        TextView b = Ui.button(a, on ? "SPEGNI IL SERVER" : "ACCENDI IL SERVER", on ? Ui.RED : Ui.LIME);
        a.click(b, new Runnable() {
            @Override
            public void run() {
                a.store.setServerOn(!on);
                if (on) ServerService.stop(a);
                else ServerService.start(a);
                a.h.postDelayed(new Runnable() {
                    @Override
                    public void run() { a.rebuild(); }
                }, 600);
            }
        });
        c.addView(b, Ui.lp(a, 14));
        return c;
    }

    static void confirmNewToken(final MainActivity a) {
        new Ui.Hud(a, "SERVER // CODICE", "Creare un nuovo codice?", Ui.AMBER)
                .line("Le app sul PC che usano il codice attuale smetteranno di funzionare finché non inserisci quello nuovo.")
                .button("NUOVO CODICE", Ui.AMBER, new Runnable() {
                    @Override
                    public void run() {
                        a.store.newToken();
                        if (ServerService.running()) ServerService.start(a); // aggiorna la notifica
                        a.rebuild();
                    }
                })
                .button("ANNULLA", Ui.DIM, null)
                .show();
    }

    // ---------------------------------------------------------------- app collegate
    static boolean installed(MainActivity a, String pkg) {
        try {
            a.getPackageManager().getPackageInfo(pkg, 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    static View appsCard(final MainActivity a) {
        LinearLayout c = Ui.card(a);
        c.addView(Ui.header(a, "APP COLLEGATE"));
        for (final String pending : a.store.pending()) {
            LinearLayout box = Ui.column(a);
            box.setBackground(Ui.box(0x14FFB300, Ui.AMBER, 3, a));
            int p = Ui.dp(a, 12);
            box.setPadding(p, p, p, p);
            box.addView(Ui.text(a, "VUOLE MANDARE DATI", 10, Ui.AMBER, Ui.MONO_B));
            TextView n = Ui.text(a, pending, 14, Ui.TEXT, Ui.MONO);
            n.setPadding(0, Ui.dp(a, 6), 0, 0);
            box.addView(n);
            LinearLayout r = Ui.row(a);
            TextView ok = Ui.chip(a, "AUTORIZZA", Ui.LIME);
            a.click(ok, new Runnable() {
                @Override
                public void run() {
                    a.store.allow(pending);
                    a.rebuild();
                }
            });
            TextView no = Ui.chip(a, "BLOCCA", Ui.RED);
            a.click(no, new Runnable() {
                @Override
                public void run() {
                    a.store.block(pending);
                    a.rebuild();
                }
            });
            r.addView(ok, Ui.weight(a, 1, 3));
            r.addView(no, Ui.weight(a, 1, 3));
            box.addView(r, Ui.lp(a, 10));
            c.addView(box, Ui.lp(a, 0));
            View sp = new View(a);
            c.addView(sp, new LinearLayout.LayoutParams(1, Ui.dp(a, 10)));
        }
        for (final String pkg : a.store.knownApps()) {
            boolean inst = installed(a, pkg);
            // l'app di pianificazione non esiste ancora: la mostro solo quando c'è
            if (pkg.equals("com.draxter.jarvisplan") && !inst && a.store.lastFrom(pkg) == 0) continue;
            boolean blocked = a.store.isBlocked(pkg);
            long lastData = a.store.lastFrom(pkg);
            String state = blocked ? "BLOCCATA" : (lastData > 0 ? "OK" : (inst ? "IN ATTESA" : "—"));
            int col = blocked ? Ui.RED : (lastData > 0 ? Ui.LIME : (inst ? Ui.CYAN : Ui.LINE));
            String sub = blocked ? "tocca per sbloccare"
                    : (lastData > 0 ? "ultimo dato " + Ui.when(lastData)
                    : (inst ? "installata · aspetta l'aggiornamento per sincronizzarsi" : "non installata"));
            LinearLayout row = Ui.barRow(a, col, sub, Ui.DIM, HubStore.appName(pkg), inst ? Ui.TEXT : Ui.DIM, state);
            if (blocked) a.click(row, new Runnable() {
                @Override
                public void run() {
                    a.store.allow(pkg);
                    a.rebuild();
                }
            });
            c.addView(row);
        }
        c.addView(Ui.note(a, "Le app mandano i dati a content://" + HubProvider.AUTHORITY + " (istruzioni in PROTOCOLLO.md). Le app Jarvis sono già autorizzate; le altre chiedono il permesso qui."));
        TextView imp = Ui.button(a, "IMPORTA UN FILE .JSON", Ui.CYAN);
        a.click(imp, new Runnable() {
            @Override
            public void run() {
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("*/*");
                i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"application/json", "text/plain", "application/octet-stream"});
                try {
                    a.startActivityForResult(i, MainActivity.REQ_IMPORT);
                } catch (Exception e) {
                    a.toast("Nessuna app per scegliere i file");
                }
            }
        });
        c.addView(imp, Ui.lp(a, 12));
        return c;
    }

    // ---------------------------------------------------------------- fonti e registro
    static View sourcesCard(final MainActivity a) {
        LinearLayout c = Ui.card(a);
        c.addView(Ui.header(a, "FONTI SALVATE"));
        List<String> names = a.store.sourceNames();
        if (names.isEmpty()) c.addView(Ui.note(a, "Ancora niente."));
        for (final String n : names) {
            JSONObject s = a.store.source(n);
            if (s == null) continue;
            JSONArray ev = s.optJSONArray("events");
            String info = (ev == null ? 0 : ev.length()) + " eventi · " + Ui.when(s.optLong("updated_at"));
            LinearLayout row = Ui.barRow(a, Ui.CYAN, info, Ui.DIM, Derive.sourceTitle(n), Ui.TEXT, "›");
            a.click(row, new Runnable() {
                @Override
                public void run() { a.openDetail(n); }
            });
            c.addView(row);
        }
        return c;
    }

    static View logCard(final MainActivity a) {
        LinearLayout c = Ui.card(a);
        c.addView(Ui.header(a, "REGISTRO"));
        JSONArray l = a.store.logs();
        if (l.length() == 0) c.addView(Ui.note(a, "Qui compare ogni invio ricevuto, riuscito o no."));
        for (int i = 0; i < Math.min(8, l.length()); i++) {
            JSONObject o = l.optJSONObject(i);
            boolean ok = o.optBoolean("ok");
            String from = o.optString("from");
            String who = from.startsWith("com.") || from.startsWith("it.") ? HubStore.appName(from) : from;
            TextView t1 = Ui.text(a, Ui.when(o.optLong("t")).toUpperCase(Locale.ITALIAN) + "  ·  " + who, 10, ok ? Ui.LIME : Ui.RED, Ui.MONO_B);
            t1.setPadding(0, Ui.dp(a, i == 0 ? 0 : 10), 0, 0);
            c.addView(t1);
            TextView t2 = Ui.text(a, o.optString("msg"), 12, Ui.DIM, Ui.MONO);
            t2.setPadding(0, Ui.dp(a, 4), 0, 0);
            t2.setLineSpacing(0, 1.15f);
            c.addView(t2);
        }
        return c;
    }

}
