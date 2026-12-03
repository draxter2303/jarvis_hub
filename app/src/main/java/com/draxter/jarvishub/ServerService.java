package com.draxter.jarvishub;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.net.wifi.WifiManager;
import android.os.IBinder;

import java.util.List;

/** Tiene acceso il server Wi-Fi anche con l'app chiusa (notifica fissa, come Jarvis Focus). */
public class ServerService extends Service {

    private static volatile LanServer server;
    private static volatile String lastError;
    private WifiManager.MulticastLock mlock;

    public static boolean running() { return server != null && server.running(); }
    public static String lastError() { return lastError; }

    public static void start(Context c) {
        Compat.startForegroundService(c, new Intent(c, ServerService.class));
    }

    public static void stop(Context c) {
        c.stopService(new Intent(c, ServerService.class));
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        startForeground(41, notification());
        if (server == null || !server.running()) {
            LanServer s = new LanServer(this);
            try {
                s.start();
                server = s;
                lastError = null;
                try {
                    WifiManager wm = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
                    if (wm != null && mlock == null) {
                        mlock = wm.createMulticastLock("jarvis-hub");
                        mlock.setReferenceCounted(false);
                        mlock.acquire();
                    }
                } catch (Exception ignored) {}
            } catch (Exception e) {
                lastError = e.getMessage();
                new HubStore(this).log("hub", "Server Wi-Fi", false, "Server non avviato: " + e.getMessage());
                stopSelf();
                return START_NOT_STICKY;
            }
        }
        startForeground(41, notification());
        return START_STICKY;
    }

    private Notification notification() {
        List<String> ips = LanServer.addresses();
        String where = ips.isEmpty() ? "nessuna rete Wi-Fi" : ips.get(0) + ":" + LanServer.PORT;
        Intent open = new Intent(this, MainActivity.class);
        PendingIntent pi = PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_UPDATE_CURRENT | 0x04000000 /* IMMUTABLE */);
        return Compat.builder(this)
                .setSmallIcon(R.drawable.ic_stat_hub)
                .setContentTitle("Jarvis Hub · server attivo")
                .setContentText(where + " · codice " + HubStore.prettyToken(new HubStore(this).token()))
                .setContentIntent(pi)
                .setOngoing(true)
                .build();
    }

    @Override
    public void onDestroy() {
        if (server != null) server.stop();
        server = null;
        if (mlock != null) try { mlock.release(); } catch (Exception ignored) {}
        mlock = null;
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }
}
