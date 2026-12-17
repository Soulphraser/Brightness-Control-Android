package io.github.selectbrightness;

import android.os.Handler;
import android.os.HandlerThread;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;

/** Connection from the accessibility service to the background Helper. All I/O on its own thread, in order. */
class HelperLink {
    private final HandlerThread thread = new HandlerThread("sb-helper-link");
    private final Handler io;
    private Socket sock;
    private OutputStream out;
    private volatile boolean ok = false;

    private final Runnable keepAlive = new Runnable() { public void run() {
        if (!ping()) { close(); connect(); }
        io.postDelayed(this, ok ? 5000 : 3000);
    }};

    HelperLink() { thread.start(); io = new Handler(thread.getLooper()); io.post(keepAlive); }

    boolean isUp() { return ok; }

    void key(final int action, final int code, final int dev, final int src, final long downTime) {
        io.post(new Runnable() { public void run() {
            if (out == null) connect();
            if (out == null) return;
            try {
                out.write(("K " + action + " " + code + " " + dev + " " + src + " " + downTime + "\n").getBytes());
                out.flush();
            } catch (Exception e) { close(); }
        }});
    }

    void shutdown() { io.removeCallbacksAndMessages(null); io.post(new Runnable() { public void run() { close(); thread.quit(); } }); }

    private void connect() {
        try {
            Socket s = new Socket();
            s.setTcpNoDelay(true);
            s.connect(new InetSocketAddress("127.0.0.1", Helper.PORT), 300);
            sock = s; out = s.getOutputStream();
            ok = ping();
            if (!ok) close();
        } catch (Exception e) { close(); }
    }

    private boolean ping() {
        if (sock == null || out == null) return false;
        try {
            sock.setSoTimeout(500);
            out.write("PING\n".getBytes()); out.flush();
            String r = new BufferedReader(new InputStreamReader(sock.getInputStream())).readLine();
            ok = "PONG".equals(r);
            return ok;
        } catch (Exception e) { ok = false; return false; }
    }

    private void close() {
        ok = false;
        try { if (sock != null) sock.close(); } catch (Exception ignored) {}
        sock = null; out = null;
    }
}
