package com.draxter.jarvishub;

import android.content.Context;
import android.os.Build;

import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Piccolo server HTTP sulla rete Wi-Fi di casa, per le future app .exe sul PC.
 *
 *   GET  /api/v1/ping                → chi sono (senza codice)
 *   GET  /api/v1/snapshot            → esportazione completa jarvis.hub/1
 *   GET  /api/v1/summary             → riassunto in italiano (Markdown)
 *   GET  /api/v1/sources/{nome}      → una singola fonte
 *   GET  /api/v1/day                 → giornata di oggi (jarvis.day/1): piano, studio, registro delle app
 *   POST /api/v1/packet              → manda dati all'hub (pacchetto jarvis.packet/1)
 *
 * Tutto tranne /ping richiede il codice: header "Authorization: Bearer CODICE" oppure ?token=CODICE.
 * Scoperta automatica: un pacchetto UDP "JARVIS_HUB_DISCOVER" sulla porta 8766 riceve la risposta
 * con il nome del telefono e la porta HTTP.
 */
public final class LanServer {

    public static final int PORT = 8765;
    public static final int DISCOVERY_PORT = 8766;
    static final int MAX_BODY = Ingest.MAX_BYTES;

    private final Context ctx;
    private volatile boolean running;
    private ServerSocket server;
    private DatagramSocket udp;
    private ExecutorService pool;
    private volatile int requests;

    public LanServer(Context c) { ctx = c.getApplicationContext(); }

    public boolean running() { return running; }
    public int requests() { return requests; }

    public synchronized void start() throws IOException {
        if (running) return;
        server = new ServerSocket();
        server.setReuseAddress(true);
        server.bind(new InetSocketAddress(PORT));
        pool = Executors.newFixedThreadPool(4);
        running = true;
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() { acceptLoop(); }
        }, "jarvis-http");
        t.setDaemon(true);
        t.start();
        Thread u = new Thread(new Runnable() {
            @Override
            public void run() { discoveryLoop(); }
        }, "jarvis-udp");
        u.setDaemon(true);
        u.start();
    }

    public synchronized void stop() {
        running = false;
        try { if (server != null) server.close(); } catch (IOException ignored) {}
        if (udp != null) udp.close();
        if (pool != null) pool.shutdownNow();
    }

    private void acceptLoop() {
        while (running) {
            try {
                final Socket s = server.accept();
                s.setSoTimeout(15000);
                pool.execute(new Runnable() {
                    @Override
                    public void run() { handle(s); }
                });
            } catch (IOException e) {
                if (!running) return;
            } catch (Exception e) {
                // pool chiuso
                if (!running) return;
            }
        }
    }

    private void discoveryLoop() {
        try {
            udp = new DatagramSocket(null);
            udp.setReuseAddress(true);
            udp.setBroadcast(true);
            udp.bind(new InetSocketAddress(DISCOVERY_PORT));
            byte[] buf = new byte[512];
            while (running) {
                DatagramPacket p = new DatagramPacket(buf, buf.length);
                udp.receive(p);
                String msg = new String(p.getData(), 0, p.getLength(), HubStore.UTF8).trim();
                if (!msg.startsWith("JARVIS_HUB_DISCOVER")) continue;
                JSONObject o = new JSONObject();
                o.put("app", "Jarvis Hub");
                o.put("version", Export.VERSION);
                o.put("device", Build.MANUFACTURER + " " + Build.MODEL);
                o.put("port", PORT);
                o.put("schema", Export.SCHEMA);
                byte[] r = o.toString().getBytes(HubStore.UTF8);
                udp.send(new DatagramPacket(r, r.length, p.getAddress(), p.getPort()));
            }
        } catch (Exception ignored) {
            // la scoperta automatica è facoltativa: il server HTTP resta attivo
        }
    }

    // ================================================================ HTTP
    private void handle(Socket s) {
        try {
            InputStream in = new BufferedInputStream(s.getInputStream());
            OutputStream out = s.getOutputStream();
            String line = readLine(in);
            if (line == null || line.isEmpty()) { s.close(); return; }
            String[] parts = line.split(" ");
            if (parts.length < 2) { send(out, 400, "application/json", err("richiesta non valida")); s.close(); return; }
            String method = parts[0].toUpperCase(Locale.US);
            String target = parts[1];
            Map<String, String> headers = new HashMap<>();
            String h;
            int count = 0;
            while ((h = readLine(in)) != null && !h.isEmpty() && count++ < 100) {
                int i = h.indexOf(':');
                if (i > 0) headers.put(h.substring(0, i).trim().toLowerCase(Locale.US), h.substring(i + 1).trim());
            }
            String path = target, query = "";
            int q = target.indexOf('?');
            if (q >= 0) { path = target.substring(0, q); query = target.substring(q + 1); }
            Map<String, String> params = parseQuery(query);
            requests++;
            route(method, path, params, headers, in, out, s.getInetAddress());
            out.flush();
            s.close();
        } catch (Exception e) {
            try { s.close(); } catch (IOException ignored) {}
        }
    }

    private void route(String method, String path, Map<String, String> params, Map<String, String> headers,
                       InputStream in, OutputStream out, InetAddress from) throws Exception {
        if (method.equals("OPTIONS")) { send(out, 204, "text/plain", ""); return; }
        if (path.equals("/") || path.equals("/api/v1/ping")) {
            JSONObject o = new JSONObject();
            o.put("app", "Jarvis Hub");
            o.put("version", Export.VERSION);
            o.put("schema", Export.SCHEMA);
            o.put("device", Build.MANUFACTURER + " " + Build.MODEL);
            o.put("auth", "Authorization: Bearer <codice> oppure ?token=<codice>");
            o.put("endpoints", new org.json.JSONArray(
                    "[\"GET /api/v1/snapshot\",\"GET /api/v1/summary\",\"GET /api/v1/sources/{nome}\",\"GET /api/v1/day\",\"POST /api/v1/packet\"]"));
            send(out, 200, "application/json", o.toString(1));
            return;
        }
        HubStore store = new HubStore(ctx);
        String given = params.get("token");
        String auth = headers.get("authorization");
        if (auth != null && auth.toLowerCase(Locale.US).startsWith("bearer ")) given = auth.substring(7).trim();
        if (given != null) given = given.replace("-", "").toUpperCase(Locale.US);
        if (given == null || !MessageDigest.isEqual(given.getBytes(HubStore.UTF8), store.token().getBytes(HubStore.UTF8))) {
            send(out, 401, "application/json", err("codice mancante o sbagliato: lo trovi in Jarvis Hub, riquadro Server Wi-Fi"));
            return;
        }
        String who = "wifi:" + from.getHostAddress();
        if (method.equals("GET") && path.equals("/api/v1/snapshot")) {
            send(out, 200, "application/json", Export.build(ctx).toString(1));
        } else if (method.equals("GET") && path.equals("/api/v1/summary")) {
            send(out, 200, "text/markdown", Export.build(ctx).optString("summary_it"));
        } else if (method.equals("GET") && path.equals("/api/v1/day")) {
            send(out, 200, "application/json", Day.now(store).toString(1));
        } else if (method.equals("GET") && path.startsWith("/api/v1/sources/")) {
            String name = path.substring("/api/v1/sources/".length());
            JSONObject src = store.source(name);
            if (src == null) send(out, 404, "application/json", err("fonte non trovata"));
            else send(out, 200, "application/json", src.toString(1));
        } else if (method.equals("POST") && path.equals("/api/v1/packet")) {
            int len;
            try { len = Integer.parseInt(headers.containsKey("content-length") ? headers.get("content-length") : "0"); }
            catch (NumberFormatException e) { len = -1; }
            if (len <= 0 || len > MAX_BODY) { send(out, 413, "application/json", err("corpo mancante o troppo grande")); return; }
            byte[] body = new byte[len];
            int off = 0;
            while (off < len) {
                int n = in.read(body, off, len - off);
                if (n < 0) break;
                off += n;
            }
            Ingest.Result r = Ingest.text(store, new String(body, 0, off, HubStore.UTF8), who);
            JSONObject o = new JSONObject();
            o.put("status", r.ok ? "ok" : "error");
            o.put("message", r.message);
            send(out, r.ok ? 200 : 400, "application/json", o.toString());
        } else {
            send(out, 404, "application/json", err("percorso sconosciuto"));
        }
    }

    private static String err(String m) {
        try {
            JSONObject o = new JSONObject();
            o.put("status", "error");
            o.put("message", m);
            return o.toString();
        } catch (Exception e) {
            return "{\"status\":\"error\"}";
        }
    }

    private static void send(OutputStream out, int code, String type, String body) throws IOException {
        byte[] b = body.getBytes(HubStore.UTF8);
        String reason = code == 200 ? "OK" : code == 204 ? "No Content" : code == 401 ? "Unauthorized"
                : code == 404 ? "Not Found" : code == 413 ? "Payload Too Large" : "Bad Request";
        String head = "HTTP/1.1 " + code + " " + reason + "\r\n"
                + "Content-Type: " + type + "; charset=utf-8\r\n"
                + "Content-Length: " + b.length + "\r\n"
                + "Cache-Control: no-store\r\n"
                + "Connection: close\r\n\r\n";
        out.write(head.getBytes(HubStore.UTF8));
        out.write(b);
    }

    private static String readLine(InputStream in) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        int c;
        while ((c = in.read()) >= 0) {
            if (c == '\n') break;
            if (c != '\r') b.write(c);
            if (b.size() > 8192) throw new IOException("riga troppo lunga");
        }
        if (c < 0 && b.size() == 0) return null;
        return new String(b.toByteArray(), HubStore.UTF8);
    }

    private static Map<String, String> parseQuery(String q) {
        Map<String, String> m = new HashMap<>();
        if (q == null || q.isEmpty()) return m;
        for (String kv : q.split("&")) {
            int i = kv.indexOf('=');
            try {
                if (i > 0) m.put(URLDecoder.decode(kv.substring(0, i), "UTF-8"), URLDecoder.decode(kv.substring(i + 1), "UTF-8"));
            } catch (Exception ignored) {}
        }
        return m;
    }

    /** Indirizzi IPv4 del telefono sulla rete locale (Wi-Fi o hotspot). */
    public static List<String> addresses() {
        List<String> out = new ArrayList<>();
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp() || ni.isLoopback()) continue;
                for (InetAddress a : Collections.list(ni.getInetAddresses())) {
                    if (a instanceof Inet4Address && a.isSiteLocalAddress()) {
                        String n = ni.getName();
                        String ip = a.getHostAddress();
                        if (n.startsWith("wlan") || n.startsWith("ap") || n.startsWith("swlan")) out.add(0, ip);
                        else out.add(ip);
                    }
                }
            }
        } catch (Exception ignored) {}
        return out;
    }
}
