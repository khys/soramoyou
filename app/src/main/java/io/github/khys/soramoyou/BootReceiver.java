package io.github.khys.soramoyou;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Refresh widgets after reboot (date/alarm/weather may be stale). */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context ctx, Intent intent) {
        if (Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) {
            WidgetSupport.updateAll(ctx, true);
        }
    }
}
