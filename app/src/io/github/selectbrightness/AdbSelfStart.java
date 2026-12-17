package io.github.selectbrightness;

import android.content.Context;
import android.util.Base64;
import android.util.Log;

import java.io.DataInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.math.BigInteger;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.io.FileInputStream;
import java.io.ByteArrayOutputStream;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.RSAPublicKeySpec;
import java.security.interfaces.RSAPrivateCrtKey;

import javax.crypto.Cipher;

/**
 * Restarts the Select helper after a reboot by talking ADB to the handheld itself
 * (127.0.0.1:5555, enabled by the installer with persist.adb.tcp.port=5555).
 * Uses its own RSA key, which the user approves once ("Always allow from this computer").
 * The only command it ever runs is the helper launcher script.
 */
class AdbSelfStart {
    private static final String TAG = "SelBright";
    static final int ADB_PORT = 5555;
    static final String LAUNCH_CMD = "shell:sh /data/local/tmp/sb_launch_helper.sh";

    private static final int A_CNXN = 0x4e584e43, A_AUTH = 0x48545541, A_OPEN = 0x4e45504f,
            A_OKAY = 0x59414b4f, A_CLSE = 0x45534c43, A_WRTE = 0x45545257;
    private static final int AUTH_TOKEN = 1, AUTH_SIGNATURE = 2, AUTH_RSAPUBLICKEY = 3;
    private static final int VERSION = 0x01000000, MAXDATA = 4096;

    // SHA-1 DigestInfo prefix: ADB signs the 20-byte token as if it were a SHA-1 digest
    private static final byte[] SHA1_PREFIX = {0x30, 0x21, 0x30, 0x09, 0x06, 0x05, 0x2b, 0x0e, 0x03, 0x02, 0x1a, 0x05, 0x00, 0x04, 0x14};

    private static final Object LOCK = new Object();

    /** Blocking. Returns the launcher's output, or throws. authWaitMs = how long to wait for the user to tap Allow. */
    static String run(Context ctx, long authWaitMs) throws Exception {
        synchronized (LOCK) {
            KeyPair kp = loadOrCreateKey(ctx);
            Socket s = new Socket();
            try {
                s.connect(new InetSocketAddress("127.0.0.1", ADB_PORT), 2000);
                s.setSoTimeout(10000);
                DataInputStream in = new DataInputStream(s.getInputStream());
                OutputStream out = s.getOutputStream();

                send(out, A_CNXN, VERSION, MAXDATA, "host::selectbrightness\0".getBytes());
                boolean sentSig = false, sentPub = false;
                while (true) {
                    Msg m = read(in);
                    if (m.cmd == A_CNXN) break;
                    if (m.cmd == A_AUTH && m.arg0 == AUTH_TOKEN) {
                        if (!sentSig) {
                            send(out, A_AUTH, AUTH_SIGNATURE, 0, sign(kp.getPrivate(), m.data));
                            sentSig = true;
                        } else if (!sentPub) {
                            // key not known yet: offer it, the handheld shows "Allow USB debugging?"
                            send(out, A_AUTH, AUTH_RSAPUBLICKEY, 0, publicKeyBlob((RSAPublicKey) kp.getPublic()));
                            sentPub = true;
                            s.setSoTimeout((int) Math.max(10000, authWaitMs));
                        } else {
                            throw new Exception("ADB key was not accepted");
                        }
                    }
                }
                s.setSoTimeout(15000);
                send(out, A_OPEN, 1, 0, (LAUNCH_CMD + "\0").getBytes());
                StringBuilder sb = new StringBuilder();
                int remote = 0;
                while (true) {
                    Msg m = read(in);
                    if (m.cmd == A_OKAY) { remote = m.arg0; continue; }
                    if (m.cmd == A_WRTE) { sb.append(new String(m.data)); send(out, A_OKAY, 1, m.arg0, new byte[0]); continue; }
                    if (m.cmd == A_CLSE) { if (remote != 0) send(out, A_CLSE, 1, remote, new byte[0]); break; }
                }
                Log.i(TAG, "self-start: " + sb.toString().trim());
                return sb.toString().trim();
            } finally {
                try { s.close(); } catch (Exception ignored) {}
            }
        }
    }

    // ---------- protocol ----------

    private static class Msg { int cmd, arg0, arg1; byte[] data; }

    private static void send(OutputStream out, int cmd, int a0, int a1, byte[] data) throws Exception {
        ByteBuffer b = ByteBuffer.allocate(24 + data.length).order(ByteOrder.LITTLE_ENDIAN);
        int sum = 0; for (byte x : data) sum += (x & 0xff);
        b.putInt(cmd).putInt(a0).putInt(a1).putInt(data.length).putInt(sum).putInt(cmd ^ 0xffffffff).put(data);
        out.write(b.array()); out.flush();
    }

    private static Msg read(DataInputStream in) throws Exception {
        byte[] h = new byte[24]; in.readFully(h);
        ByteBuffer b = ByteBuffer.wrap(h).order(ByteOrder.LITTLE_ENDIAN);
        Msg m = new Msg(); m.cmd = b.getInt(); m.arg0 = b.getInt(); m.arg1 = b.getInt();
        int len = b.getInt();
        if (len < 0 || len > 1 << 20) throw new Exception("bad adb packet");
        m.data = new byte[len]; in.readFully(m.data);
        return m;
    }

    private static byte[] sign(PrivateKey key, byte[] token) throws Exception {
        byte[] payload = new byte[SHA1_PREFIX.length + token.length];
        System.arraycopy(SHA1_PREFIX, 0, payload, 0, SHA1_PREFIX.length);
        System.arraycopy(token, 0, payload, SHA1_PREFIX.length, token.length);
        Cipher c = Cipher.getInstance("RSA/ECB/PKCS1Padding");
        c.init(Cipher.ENCRYPT_MODE, key);
        return c.doFinal(payload);
    }

    // Android's adb public key format: base64(struct RSAPublicKey) + " name\0"
    private static byte[] publicKeyBlob(RSAPublicKey pub) {
        int words = 64; // 2048-bit
        BigInteger n = pub.getModulus();
        BigInteger r32 = BigInteger.ONE.shiftLeft(32);
        BigInteger n0inv = n.mod(r32).modInverse(r32).negate().mod(r32);
        BigInteger rr = BigInteger.ONE.shiftLeft(words * 32 * 2).mod(n);
        ByteBuffer b = ByteBuffer.allocate(4 + 4 + words * 4 + words * 4 + 4).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(words).putInt(n0inv.intValue());
        putWords(b, n, words); putWords(b, rr, words);
        b.putInt(pub.getPublicExponent().intValue());
        String s = Base64.encodeToString(b.array(), Base64.NO_WRAP) + " Select Brightness@retroid\0";
        return s.getBytes();
    }

    private static void putWords(ByteBuffer b, BigInteger v, int words) {
        BigInteger mask = BigInteger.ONE.shiftLeft(32).subtract(BigInteger.ONE);
        for (int i = 0; i < words; i++) { b.putInt(v.and(mask).intValue()); v = v.shiftRight(32); }
    }

    // ---------- key storage (app-private) ----------

    private static byte[] readAll(File f) throws Exception {
        FileInputStream in = new FileInputStream(f);
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[4096]; int n;
        while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
        in.close();
        return bo.toByteArray();
    }

    /** Runs a self-start in the background and records the result for the installer to read. */
    static void runAsync(final Context ctx, final long authWaitMs, final Runnable done) {
        new Thread() { public void run() {
            String result;
            try { result = "OK " + AdbSelfStart.run(ctx, authWaitMs); }
            catch (Exception e) { result = "FAIL " + e; Log.w(TAG, "self-start failed", e); }
            try {
                File dir = ctx.getExternalFilesDir(null);
                if (dir != null) {
                    FileOutputStream o = new FileOutputStream(new File(dir, "selfstart.txt"));
                    o.write((result + "\n").getBytes()); o.close();
                }
            } catch (Exception ignored) {}
            if (done != null) done.run();
        }}.start();
    }

    private static KeyPair loadOrCreateKey(Context ctx) throws Exception {
        File f = new File(ctx.getFilesDir(), "adbkey.pk8");
        KeyFactory kf = KeyFactory.getInstance("RSA");
        if (f.exists()) {
            PrivateKey priv = kf.generatePrivate(new PKCS8EncodedKeySpec(readAll(f)));
            RSAPrivateCrtKey crt = (RSAPrivateCrtKey) priv;
            java.security.PublicKey pub = kf.generatePublic(new RSAPublicKeySpec(crt.getModulus(), crt.getPublicExponent()));
            return new KeyPair(pub, priv);
        }
        KeyPairGenerator g = KeyPairGenerator.getInstance("RSA");
        g.initialize(2048);
        KeyPair kp = g.generateKeyPair();
        FileOutputStream o = new FileOutputStream(f);
        o.write(kp.getPrivate().getEncoded()); o.close();
        return kp;
    }
}
