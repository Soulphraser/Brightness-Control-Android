package io.github.selectbrightness;

import android.accessibilityservice.AccessibilityService;
import android.content.ContentResolver;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;

/**
 * Select + Volume  = brightness (tap: 10% step, hold: smooth ramp)
 * Volume alone     = media volume (tap: 1 step, hold: repeats)
 * Both show the same on-screen bar; Android's own volume popup is never shown.
 * With the Helper running, Select is held back so frontends never see it during Select+Volume;
 * a plain Select tap (or Select + another button) is replayed through the Helper.
 */
public class BrightnessService extends AccessibilityService {
    private static final String TAG = "SelBright";

    private static final int BRIGHT_TAP = 10;        // % per tap
    private static final int BRIGHT_HOLD = 1;        // % per hold tick
    private static final long BRIGHT_HOLD_MS = 25;   // hold tick interval
    private static final long VOL_HOLD_MS = 110;     // volume repeat interval
    private static final long HOLD_DELAY_MS = 350;   // how long before a press counts as a hold
    private static final long HIDE_MS = 1500;

    // Android's brightness-slider curve (HLG), same one the system slider uses
    private static final float R = 0.5f, A = 0.17883277f, B = 0.28466892f, C = 0.55991073f;

    private static final int MODE_NONE = 0, MODE_BRIGHT = 1, MODE_VOL = 2;

    private boolean selectHeld = false;

    // --- Select hold-back (needs the Helper; without it Select simply passes through like 1.1) ---
    private static final long SELECT_LONG_MS = 600;  // held this long alone -> deliver Select anyway
    private HelperLink helper;
    private boolean selPending = false, selSwallowed = false, selDelivered = false;
    private int selDev, selSrc; private long selDown;
    private final java.util.HashMap<Integer, long[]> takenOver = new java.util.HashMap<Integer, long[]>();
    private final Runnable selLong = new Runnable() { public void run() { if (selPending) deliverSelectDown(); } };
    private int mode = MODE_NONE;
    private int activeKey = 0;
    private int dir = 0;
    private float brightPct = -1;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private WindowManager wm;
    private AudioManager am;
    private BarView bar;
    private boolean barShown = false;

    private boolean selfStartRunning = false;
    private final Runnable selfStart = new Runnable() { public void run() {
        if (helper == null || helper.isUp() || selfStartRunning) return;
        selfStartRunning = true;
        AdbSelfStart.runAsync(getApplicationContext(), 30000, new Runnable() { public void run() { selfStartRunning = false; } });
    }};

    private final Runnable hideBar = new Runnable() { public void run() { hide(); } };
    private final Runnable holdTick = new Runnable() {
        public void run() {
            if (mode == MODE_BRIGHT) {
                stepBrightness(dir * BRIGHT_HOLD);
                handler.postDelayed(this, BRIGHT_HOLD_MS);
            } else if (mode == MODE_VOL) {
                stepVolume(dir);
                handler.postDelayed(this, VOL_HOLD_MS);
            }
        }
    };

    @Override public void onAccessibilityEvent(AccessibilityEvent e) {}
    @Override public void onInterrupt() {}

    @Override protected void onServiceConnected() {
        wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
        am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        helper = new HelperLink();
        // after a reboot the helper is gone: try to bring it back through on-device ADB
        for (long delay : new long[]{15000, 45000, 120000}) handler.postDelayed(selfStart, delay);
        Log.i(TAG, "v1.0 connected, canWrite=" + Settings.System.canWrite(this));
    }

    @Override protected boolean onKeyEvent(KeyEvent ev) {
        int code = ev.getKeyCode();
        int act = ev.getAction();
        int sc = ev.getScanCode();
        boolean isVol = code == KeyEvent.KEYCODE_VOLUME_UP || code == KeyEvent.KEYCODE_VOLUME_DOWN;

        // scancode 0 = replayed by our Helper (or another virtual source): let it through untouched
        if (sc == 0 && !isVol) return false;

        if (code == KeyEvent.KEYCODE_BUTTON_SELECT || sc == 314) return onSelect(ev, act);
        if (isVol) return onVolume(ev, code, act);
        return onOtherKey(ev, code, act);
    }

    private boolean onSelect(KeyEvent ev, int act) {
        if (act == KeyEvent.ACTION_DOWN) {
            if (ev.getRepeatCount() > 0) return selPending || selSwallowed || selDelivered;
            selectHeld = true;
            if (helper != null && helper.isUp()) {
                selPending = true; selSwallowed = false; selDelivered = false;
                selDev = ev.getDeviceId(); selSrc = ev.getSource(); selDown = ev.getDownTime();
                handler.postDelayed(selLong, SELECT_LONG_MS);
                return true;                          // hold it back for now
            }
            return false;                             // no helper: plain pass-through
        }
        if (act == KeyEvent.ACTION_UP) {
            selectHeld = false;
            handler.removeCallbacks(selLong);
            boolean consumed = true;
            if (selPending) {                         // quick tap, no combo: replay a full press
                sendKey(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_SELECT, selDev, selSrc, selDown);
                sendKey(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BUTTON_SELECT, selDev, selSrc, selDown);
            } else if (selDelivered) {
                sendKey(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BUTTON_SELECT, selDev, selSrc, selDown);
            } else if (!selSwallowed) {
                consumed = false;                     // it was passed through normally
            }
            selPending = selSwallowed = selDelivered = false;
            return consumed;
        }
        return false;
    }

    private void deliverSelectDown() {
        handler.removeCallbacks(selLong);
        selPending = false; selDelivered = true;
        sendKey(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_SELECT, selDev, selSrc, selDown);
    }

    private void sendKey(int action, int code, int dev, int src, long down) {
        if (helper != null) helper.key(action, code, dev, src, down);
    }

    private boolean onOtherKey(KeyEvent ev, int code, int act) {
        if (act == KeyEvent.ACTION_UP) {
            long[] t = takenOver.remove(code);
            if (t != null) { sendKey(KeyEvent.ACTION_UP, code, (int) t[0], (int) t[1], t[2]); return true; }
            return false;
        }
        if (act == KeyEvent.ACTION_DOWN && ev.getRepeatCount() == 0 && selPending) {
            // another button while Select is held (e.g. Select+Start hotkey): deliver Select first,
            // then this button, in order, through the helper
            deliverSelectDown();
            takenOver.put(code, new long[]{ev.getDeviceId(), ev.getSource(), ev.getDownTime()});
            sendKey(KeyEvent.ACTION_DOWN, code, ev.getDeviceId(), ev.getSource(), ev.getDownTime());
            return true;
        }
        if (act == KeyEvent.ACTION_DOWN && takenOver.containsKey(code)) return true;
        return false;
    }

    private boolean onVolume(KeyEvent ev, int code, int act) {
        int d = (code == KeyEvent.KEYCODE_VOLUME_UP) ? 1 : -1;
        if (act == KeyEvent.ACTION_DOWN) {
            if (ev.getRepeatCount() > 0 || code == activeKey) return true; // we time holds ourselves
            handler.removeCallbacks(holdTick);
            activeKey = code;
            dir = d;
            mode = selectHeld ? MODE_BRIGHT : MODE_VOL;
            if (mode == MODE_BRIGHT && selPending) {  // Select was used as a modifier: never show it
                handler.removeCallbacks(selLong);
                selPending = false; selSwallowed = true;
            }
            if (mode == MODE_BRIGHT) tapBrightness(d); else stepVolume(d);
            handler.postDelayed(holdTick, HOLD_DELAY_MS);
            return true;
        }
        if (act == KeyEvent.ACTION_UP) {
            if (code == activeKey) {
                handler.removeCallbacks(holdTick);
                activeKey = 0;
                mode = MODE_NONE;
                scheduleHide();
            }
            return true;
        }
        return true;
    }

    // ---------- brightness ----------

    private void loadBrightness() {
        if (brightPct >= 0) return;
        int cur = Settings.System.getInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, 128);
        brightPct = toPercent(cur);
    }

    private void tapBrightness(int d) {
        loadBrightness();
        // snap taps to the 10% grid: 43 -> 50 (up) or 40 (down)
        float target = d > 0 ? (float) Math.floor(brightPct / BRIGHT_TAP + 0.001f) * BRIGHT_TAP + BRIGHT_TAP
                             : (float) Math.ceil(brightPct / BRIGHT_TAP - 0.001f) * BRIGHT_TAP - BRIGHT_TAP;
        setBrightness(target);
    }

    private void stepBrightness(float delta) {
        loadBrightness();
        setBrightness(brightPct + delta);
    }

    private void setBrightness(float pct) {
        brightPct = Math.max(0f, Math.min(100f, pct));
        ContentResolver cr = getContentResolver();
        try {
            Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE,
                    Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
            Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, toSetting(brightPct));
        } catch (Exception e) { Log.e(TAG, "brightness write failed", e); }
        show(BarView.ICON_SUN, Math.round(brightPct), false);
    }

    // percent (slider position) -> 1..255 setting
    private static int toSetting(float pct) {
        float v = pct / 100f, lin;
        if (v <= R) lin = (v / R) * (v / R); else lin = (float) Math.exp((v - C) / A) + B;
        lin /= 12f;
        return Math.max(1, Math.min(255, Math.round(lin * 255f)));
    }

    // 0..255 setting -> percent (slider position)
    private static float toPercent(int val) {
        float lin = Math.max(0f, val / 255f) * 12f, v;
        if (lin <= 1f) v = R * (float) Math.sqrt(lin); else v = A * (float) Math.log(lin - B) + C;
        return Math.max(0f, Math.min(1f, v)) * 100f;
    }

    // ---------- volume ----------

    private void stepVolume(int d) {
        if (am == null) return;
        int max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        int cur = am.getStreamVolume(AudioManager.STREAM_MUSIC);
        int next = Math.max(0, Math.min(max, cur + d));
        if (next != cur) {
            try { am.setStreamVolume(AudioManager.STREAM_MUSIC, next, 0); } // 0 = no system popup
            catch (Exception e) { Log.e(TAG, "volume write failed", e); }
        }
        int now = am.getStreamVolume(AudioManager.STREAM_MUSIC);
        show(BarView.ICON_SPEAKER, max > 0 ? Math.round(now * 100f / max) : 0, now == 0);
    }

    // ---------- on-screen bar ----------

    private void show(int icon, int pct, boolean muted) {
        if (wm == null) return;
        if (bar == null) bar = new BarView(this);
        bar.icon = icon; bar.pct = pct; bar.muted = muted;
        bar.invalidate();
        if (!barShown) {
            float dp = getResources().getDisplayMetrics().density;
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    (int) (260 * dp), (int) (44 * dp),
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
            lp.y = (int) (24 * dp);
            try { wm.addView(bar, lp); barShown = true; } catch (Exception e) { Log.e(TAG, "overlay failed", e); }
        }
        handler.removeCallbacks(hideBar);
        if (mode == MODE_NONE) scheduleHide();
    }

    private void scheduleHide() {
        handler.removeCallbacks(hideBar);
        handler.postDelayed(hideBar, HIDE_MS);
    }

    private void hide() {
        if (barShown && bar != null) {
            try { wm.removeView(bar); } catch (Exception ignored) {}
            barShown = false;
        }
        brightPct = -1; // re-read next time in case the system slider changed it
    }

    @Override public void onDestroy() {
        handler.removeCallbacksAndMessages(null); hide();
        if (helper != null) helper.shutdown();
        super.onDestroy();
    }

    static class BarView extends View {
        static final int ICON_SUN = 0, ICON_SPEAKER = 1;
        int icon, pct; boolean muted;
        final float dp;
        final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG), track = new Paint(Paint.ANTI_ALIAS_FLAG),
                fill = new Paint(Paint.ANTI_ALIAS_FLAG), text = new Paint(Paint.ANTI_ALIAS_FLAG),
                ink = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG);
        final RectF r = new RectF();
        final Path path = new Path();

        BarView(Context c) {
            super(c);
            dp = c.getResources().getDisplayMetrics().density;
            bg.setColor(0xD0202020); track.setColor(0xFF555555); fill.setColor(0xFFFFD54F); // set per icon in onDraw
            text.setColor(Color.WHITE); text.setTextSize(15 * dp); text.setFakeBoldText(true);
            ink.setColor(Color.WHITE);
            line.setColor(Color.WHITE); line.setStyle(Paint.Style.STROKE);
            line.setStrokeWidth(2 * dp); line.setStrokeCap(Paint.Cap.ROUND);
        }

        @Override protected void onDraw(Canvas cv) {
            float w = getWidth(), h = getHeight();
            r.set(0, 0, w, h); cv.drawRoundRect(r, h / 2, h / 2, bg);

            float cx = 26 * dp, cy = h / 2;
            if (icon == ICON_SUN) drawSun(cv, cx, cy); else drawSpeaker(cv, cx, cy);

            String label = pct + "%";
            float tx = 46 * dp, ty = h / 2 - (text.descent() + text.ascent()) / 2;
            cv.drawText(label, tx, ty, text);

            float left = tx + text.measureText("100%") + 10 * dp, right = w - 18 * dp;
            float th = 8 * dp, top = h / 2 - th / 2;
            r.set(left, top, right, top + th); cv.drawRoundRect(r, th / 2, th / 2, track);
            if (pct > 0) {
                fill.setColor(icon == ICON_SUN ? 0xFFFFD54F : 0xFF42A5F5); // yellow = brightness, blue = volume
                r.set(left, top, left + (right - left) * pct / 100f, top + th);
                cv.drawRoundRect(r, th / 2, th / 2, fill);
            }
        }

        private void drawSun(Canvas cv, float cx, float cy) {
            cv.drawCircle(cx, cy, 4.5f * dp, ink);
            for (int i = 0; i < 8; i++) {
                double a = Math.PI / 4 * i;
                float c = (float) Math.cos(a), s = (float) Math.sin(a);
                cv.drawLine(cx + c * 7.5f * dp, cy + s * 7.5f * dp, cx + c * 10.5f * dp, cy + s * 10.5f * dp, line);
            }
        }

        private void drawSpeaker(Canvas cv, float cx, float cy) {
            float x0 = cx - 10 * dp;
            path.reset();
            path.moveTo(x0, cy - 3.5f * dp);
            path.lineTo(x0 + 4 * dp, cy - 3.5f * dp);
            path.lineTo(x0 + 9 * dp, cy - 8 * dp);
            path.lineTo(x0 + 9 * dp, cy + 8 * dp);
            path.lineTo(x0 + 4 * dp, cy + 3.5f * dp);
            path.lineTo(x0, cy + 3.5f * dp);
            path.close();
            cv.drawPath(path, ink);
            float ax = x0 + 11 * dp;
            if (muted) {
                cv.drawLine(ax + 1 * dp, cy - 4 * dp, ax + 9 * dp, cy + 4 * dp, line);
                cv.drawLine(ax + 1 * dp, cy + 4 * dp, ax + 9 * dp, cy - 4 * dp, line);
            } else {
                if (pct > 0) { r.set(ax - 4 * dp, cy - 4 * dp, ax + 4 * dp, cy + 4 * dp); cv.drawArc(r, -50, 100, false, line); }
                if (pct > 50) { r.set(ax - 8 * dp, cy - 8 * dp, ax + 8 * dp, cy + 8 * dp); cv.drawArc(r, -50, 100, false, line); }
            }
        }
    }
}
