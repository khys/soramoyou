package io.github.khys.soramoyou;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.os.Bundle;

/** 案B weather-focused widget (current + next 6 hours). */
public class WeatherWidgetProvider extends AppWidgetProvider {
    @Override
    public void onUpdate(Context ctx, AppWidgetManager mgr, int[] ids) {
        final PendingResult pending = goAsync();
        new Thread(() -> {
            try {
                WidgetSupport.updateFromProvider(ctx, false);
            } finally {
                pending.finish();
            }
        }).start();
    }

    @Override
    public void onAppWidgetOptionsChanged(Context ctx,
                                          AppWidgetManager mgr, int id,
                                          Bundle newOptions) {
        WidgetSupport.updateAll(ctx, false);
    }
}
