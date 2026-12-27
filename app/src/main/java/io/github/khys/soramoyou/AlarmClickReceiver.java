package io.github.khys.soramoyou;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Handles taps on the clock widget's time/alarm area. */
public class AlarmClickReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context ctx, Intent intent) {
        if (WidgetSupport.ACTION_ALARM_CLICK.equals(intent.getAction())) {
            WidgetSupport.handleAlarmClick(ctx);
        }
    }
}
