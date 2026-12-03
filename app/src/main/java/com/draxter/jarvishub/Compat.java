package com.draxter.jarvishub;

import android.app.Notification;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;

import java.lang.reflect.Constructor;

/** Chiamate di Android 8+ fatte per riflessione, così l'app si compila anche con l'SDK di base. */
final class Compat {

    private Compat() {}

    static final String CHANNEL = "hub_server";

    static void ensureChannel(Context c) {
        try {
            Class<?> ch = Class.forName("android.app.NotificationChannel");
            Constructor<?> k = ch.getConstructor(String.class, CharSequence.class, int.class);
            Object o = k.newInstance(CHANNEL, "Server Wi-Fi di Jarvis Hub", 2 /* IMPORTANCE_LOW */);
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            NotificationManager.class.getMethod("createNotificationChannel", ch).invoke(nm, o);
        } catch (Exception ignored) {}
    }

    static Notification.Builder builder(Context c) {
        ensureChannel(c);
        try {
            return Notification.Builder.class.getConstructor(Context.class, String.class).newInstance(c, CHANNEL);
        } catch (Exception e) {
            return new Notification.Builder(c);
        }
    }

    static void startForegroundService(Context c, Intent i) {
        try {
            Context.class.getMethod("startForegroundService", Intent.class).invoke(c, i);
        } catch (Exception e) {
            try { c.startService(i); } catch (Exception ignored) {}
        }
    }
}
