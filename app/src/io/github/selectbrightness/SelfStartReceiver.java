package io.github.selectbrightness;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * BOOT_COMPLETED: restart the Select helper (if auto-restart was enabled by the installer).
 * io.github.selectbrightness.SELF_START: sent by Install.bat so the user can approve the app's ADB key once.
 */
public class SelfStartReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context ctx, Intent intent) {
        final PendingResult pr = goAsync();
        long wait = Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction()) ? 30000 : 300000;
        AdbSelfStart.runAsync(ctx.getApplicationContext(), wait, new Runnable() { public void run() { pr.finish(); } });
    }
}
