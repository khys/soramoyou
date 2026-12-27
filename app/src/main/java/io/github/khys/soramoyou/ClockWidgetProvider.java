package io.github.khys.soramoyou;

import android.app.AlarmManager;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;

/** 案A integrated clock widget (time / next alarm / weather / week). */
public class ClockWidgetProvider extends AppWidgetProvider {
    @Override
    public void onUpdate(Context ctx, AppWidgetManager mgr, int[] ids) {
        final PendingResult pending = goAsync();
        new Thread(() -> {
            try {
                WidgetSupport.updateFromProvider(ctx, true);
            } finally {
                pending.finish();
            }
        }).start();
    }

    @Override
    public void onReceive(Context ctx, Intent intent) {
        super.onReceive(ctx, intent);
        if (AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED
                .equals(intent.getAction())) {
            WidgetSupport.updateAll(ctx, false);
        }
    }

    @Override
    public void onDeleted(Context ctx, int[] ids) {
        // Drop the per-instance display settings with the widget.
        WeatherData.clearClockWidgetItems(ctx, ids);
    }

    @Override
    public void onAppWidgetOptionsChanged(Context ctx,
                                          AppWidgetManager mgr, int id,
                                          Bundle newOptions) {
        WidgetSupport.updateAll(ctx, false);
    }
}
