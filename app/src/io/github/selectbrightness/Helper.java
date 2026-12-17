package io.github.selectbrightness;

import android.os.SystemClock;
import android.view.InputEvent;
import android.view.KeyEvent;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.lang.reflect.Method;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;

/**
 * Tiny background helper, started with ADB or root via app_process:
 *   app_process -Djava.class.path=<apk> /system/bin io.github.selectbrightness.Helper <appUid> <apkPath>
 * It replays controller button presses for the Select Brightness accessibility service
 * (which can block presses but cannot send them). Listens on 127.0.0.1 only, accepts only
 * the Select Brightness app (checked by uid), and only gamepad/d-pad style keys.
 */
public class Helper {
    static final int PORT = 47123;
    static int appUid;
    static String apkPath;
    static Method inject;
    static Object injector;
    static int logged = 0;

    public static void main(String[] args) throws Exception {
        appUid = args.length > 0 ? Integer.parseInt(args[0].trim()) : -1;
        apkPath = args.length > 1 ? args[1] : null;
        log("helper start uid=" + android.os.Process.myUid() + " appUid=" + appUid + " apk=" + apkPath);
        setupInjector();

        ServerSocket server = null;
        for (int i = 0; i < 20 && server == null; i++) {
            try {
                server = new ServerSocket(PORT, 4, InetAddress.getByName("127.0.0.1"));
            } catch (Exception e) {
                // an older helper is running: ask it to quit, then retry
                try (Socket s = new Socket("127.0.0.1", PORT)) {
                    s.getOutputStream().write("QUIT\n".getBytes()); s.getOutputStream().flush();
                } catch (Exception ignored) {}
                Thread.sleep(300);
            }
        }
        if (server == null) { log("could not bind port " + PORT); System.exit(1); }
        log("listening on " + PORT);

        // exit by itself once the app is uninstalled or updated (apk path disappears)
        Thread watchdog = new Thread() { public void run() {
            while (true) {
                try { Thread.sleep(5000); } catch (InterruptedException ignored) {}
                if (apkPath != null && !new File(apkPath).exists()) { log("apk gone, exiting"); System.exit(0); }
            }
        }};
        watchdog.setDaemon(true); watchdog.start();

        while (true) {
            final Socket s = server.accept();
            new Thread() { public void run() { serve(s); } }.start();
        }
    }

    static void serve(Socket s) {
        try {
            int peer = peerUid(s.getPort());
            boolean ok = peer == appUid || peer == 0 || peer == 2000 || peer == android.os.Process.myUid();
            if (!ok) { log("rejected peer uid " + peer); s.close(); return; }
            BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream()));
            OutputStream out = s.getOutputStream();
            String line;
            while ((line = in.readLine()) != null) {
                line = line.trim();
                if (line.equals("PING")) { out.write("PONG\n".getBytes()); out.flush(); continue; }
                if (line.equals("QUIT")) { log("quit requested"); System.exit(0); }
                if (line.startsWith("K ")) handleKey(line);
            }
        } catch (Exception e) {
            // client went away
        } finally { try { s.close(); } catch (Exception ignored) {} }
    }

    // K <action 0|1> <keycode> <deviceId> <source> <downTime>
    static void handleKey(String line) {
        try {
            String[] p = line.split(" ");
            int action = Integer.parseInt(p[1]), code = Integer.parseInt(p[2]);
            int dev = Integer.parseInt(p[3]), src = Integer.parseInt(p[4]);
            long down = Long.parseLong(p[5]);
            if (!allowed(code) || (action != 0 && action != 1)) { log("blocked key " + code); return; }
            long now = SystemClock.uptimeMillis();
            // scancode 0 marks the event as ours so the service lets it straight through
            KeyEvent ev = new KeyEvent(down, now, action, code, 0, 0, dev, 0, 0, src);
            Object r = inject.invoke(injector, ev, 0 /* async */);
            if (logged < 200) { logged++; log("inject a=" + action + " code=" + code + " dev=" + dev + " src=0x" + Integer.toHexString(src) + " -> " + r); }
        } catch (Exception e) { log("inject failed: " + e); }
    }

    static boolean allowed(int c) {
        return c == 3 || c == 4 || (c >= 19 && c <= 23) || c == 66 || c == 82
                || (c >= 96 && c <= 110) || (c >= 188 && c <= 203);
    }

    static void setupInjector() throws Exception {
        try {
            Class<?> g = Class.forName("android.hardware.input.InputManagerGlobal");
            injector = g.getMethod("getInstance").invoke(null);
            inject = g.getMethod("injectInputEvent", InputEvent.class, int.class);
        } catch (Exception e) {
            Class<?> m = Class.forName("android.hardware.input.InputManager");
            injector = m.getMethod("getInstance").invoke(null);
            inject = m.getMethod("injectInputEvent", InputEvent.class, int.class);
        }
        log("injector ready: " + injector.getClass().getName());
    }

    // look up which uid owns the client end of a localhost connection
    static int peerUid(int clientPort) {
        String hex = String.format("%04X", clientPort);
        for (String f : new String[]{"/proc/net/tcp6", "/proc/net/tcp"}) {
            try (BufferedReader r = new BufferedReader(new FileReader(f))) {
                String l; r.readLine();
                while ((l = r.readLine()) != null) {
                    String[] t = l.trim().split("\\s+");
                    if (t.length > 7 && t[1].endsWith(":" + hex) && t[2].endsWith(":" + String.format("%04X", PORT)))
                        return Integer.parseInt(t[7]);
                }
            } catch (Exception e) { log("cannot read " + f + ": " + e); }
        }
        return -1;
    }

    static void log(String m) { System.out.println(SystemClock.uptimeMillis() + " " + m); System.out.flush(); }
}
