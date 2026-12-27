package io.github.khys.soramoyou;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.provider.AlarmClock;
import android.widget.RemoteViews;
import android.widget.Toast;

/** Shared rendering/update logic for both widgets. The forecast is
 * and the JMA warning line are fetched at most on the 30-minute
 * widget period (and on app launch);
 * renders between fetches use the per-place cache. */
final class WidgetSupport {
    private WidgetSupport() {}

    static final String ACTION_ALARM_CLICK =
            "io.github.khys.soramoyou.action.ALARM_CLICK";
    private static final String SMART_ALARM_PACKAGE =
            "jp.tanyu.SmartAlarmFree";

    static void updateAll(Context ctx, boolean fetchIfStale) {
        AppWidgetManager mgr = AppWidgetManager.getInstance(ctx);
        int[] clockIds = mgr.getAppWidgetIds(
                new ComponentName(ctx, ClockWidgetProvider.class));
        int[] weatherIds = mgr.getAppWidgetIds(
                new ComponentName(ctx, WeatherWidgetProvider.class));
        if (clockIds.length == 0 && weatherIds.length == 0) return;
        WeatherLogic.Place place = WeatherData.widgetPlace(ctx);
        // Warning lookup can hit the network; always render off the
        // caller's thread.
        new Thread(() -> {
            if (fetchIfStale && place != null
                    && !WeatherData.cacheIsFresh(ctx, place)) {
                try {
                    WeatherData.fetchAndCache(ctx, place);
                } catch (Exception ignored) {
                    // Render falls back to the previous cache.
                }
            }
            String warning = warningLine(ctx, place);
            for (int id : clockIds) renderClock(ctx, mgr, id, warning);
            for (int id : weatherIds) {
                renderWeather(ctx, mgr, id, warning);
            }
        }).start();
    }

    /** Blocking fetch-then-render for AppWidgetProvider.onUpdate. */
    static void updateFromProvider(Context ctx, boolean clock) {
        WeatherLogic.Place place = WeatherData.widgetPlace(ctx);
        if (place != null && !WeatherData.cacheIsFresh(ctx, place)) {
            try {
                WeatherData.fetchAndCache(ctx, place);
            } catch (Exception ignored) {
            }
        }
        String warning = warningLine(ctx, place);
        AppWidgetManager mgr = AppWidgetManager.getInstance(ctx);
        int[] ids = mgr.getAppWidgetIds(new ComponentName(ctx,
                clock ? ClockWidgetProvider.class
                        : WeatherWidgetProvider.class));
        for (int id : ids) {
            if (clock) renderClock(ctx, mgr, id, warning);
            else renderWeather(ctx, mgr, id, warning);
        }
    }

    /** Warning lookup must never take the whole update down. */
    private static String warningLine(Context ctx,
                                      WeatherLogic.Place place) {
        if (place == null) return null;
        try {
            return JmaData.warningLine(ctx, place);
        } catch (Exception e) {
            return null;
        }
    }

    /** Minimal tappable fallback so a rendering failure degrades to
     * a message instead of the launcher's load-error placeholder. */
    private static void renderFallback(Context ctx, AppWidgetManager mgr,
                                       int id, boolean clock) {
        try {
            RemoteViews rv = new RemoteViews(ctx.getPackageName(),
                    clock ? R.layout.widget_clock
                            : R.layout.widget_weather);
            rv.setViewVisibility(R.id.widget_image,
                    android.view.View.GONE);
            if (clock) {
                rv.setViewVisibility(R.id.widget_clock_text,
                        android.view.View.GONE);
                rv.setViewVisibility(R.id.widget_alarm_zone,
                        android.view.View.GONE);
                rv.setViewVisibility(R.id.widget_alarm_bar_zone,
                        android.view.View.GONE);
                rv.setViewVisibility(R.id.widget_news_zone,
                        android.view.View.GONE);
            }
            rv.setViewVisibility(R.id.widget_message,
                    android.view.View.VISIBLE);
            rv.setTextViewText(R.id.widget_message,
                    "そら模様\nタップして開く");
            rv.setOnClickPendingIntent(R.id.widget_root,
                    openAppIntent(ctx, id, "weather"));
            mgr.updateAppWidget(id, rv);
        } catch (Exception ignored) {
            // Nothing more we can do from here.
        }
    }

    private static int[] sizeDp(AppWidgetManager mgr, int id) {
        Bundle opts = mgr.getAppWidgetOptions(id);
        int w = Math.max(250, opts.getInt(
                AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 250));
        int h = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0);
        if (h <= 0) {
            h = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT,
                    110);
        }
        h = Math.max(100, Math.min(200, h));
        return new int[]{Math.min(480, w), h};
    }

    private static WeatherLogic.Forecast cachedForecast(
            Context ctx, WeatherLogic.Place place) {
        if (place == null) return null;
        String json = WeatherData.cachedJson(ctx, place);
        if (json == null) return null;
        try {
            return WeatherData.parse(json);
        } catch (Exception e) {
            return null;
        }
    }

    static void renderClock(Context ctx, AppWidgetManager mgr, int id,
                            String warning) {
        try {
            renderClockInner(ctx, mgr, id, warning);
        } catch (Exception e) {
            renderFallback(ctx, mgr, id, true);
        }
    }

    private static void renderClockInner(Context ctx,
                                         AppWidgetManager mgr, int id,
                                         String warning) {
        int[] size = sizeDp(mgr, id);
        int w = size[0] * 3;
        int h = size[1] * 3;
        WeatherLogic.Place place = WeatherData.widgetPlace(ctx);
        WeatherLogic.Forecast forecast = cachedForecast(ctx, place);
        // Per-instance display items; no stored setting (widgets
        // placed before v0.7) means everything on, as before.
        WeatherLogic.ClockWidgetItems items =
                WeatherData.clockWidgetItems(ctx, id);
        Bitmap bmp;
        if (place == null) {
            bmp = Draw.widgetMessage(w, h,
                    "地点が設定されていません\nタップして設定する");
        } else if (forecast == null) {
            bmp = Draw.widgetMessage(w, h,
                    "天気を取得できませんでした\nタップして開く");
        } else {
            // Warning row shows only while a warning/advisory is in
            // effect; null (none, or fetch failed) keeps it absent.
            bmp = Draw.widgetClock(w, h, place.shortLabel(), forecast,
                    Draw.dateLabelNow(), nextAlarmLabel(ctx), warning,
                    false, "", items);
        }
        RemoteViews rv = new RemoteViews(ctx.getPackageName(),
                R.layout.widget_clock);
        rv.setImageViewBitmap(R.id.widget_image, bmp);
        rv.setViewVisibility(R.id.widget_image,
                android.view.View.VISIBLE);
        rv.setViewVisibility(R.id.widget_message,
                android.view.View.GONE);
        rv.setOnClickPendingIntent(R.id.widget_root,
                openAppIntent(ctx, id, "weather"));
        // Without the bottom bar the main area is taller; let the
        // clock text grow into it a little (capped so HH:mm still
        // fits its fixed width).
        rv.setTextViewTextSize(R.id.widget_clock_text,
                android.util.TypedValue.COMPLEX_UNIT_SP,
                items.hasBar() ? 40f : 48f);
        // Tap zones follow what is drawn: a zone whose item is off
        // opens そら模様 instead of an invisible target.
        PendingIntent alarmTap = items.alarm
                ? alarmClickIntent(ctx, id)
                : openAppIntent(ctx, id, "weather");
        rv.setOnClickPendingIntent(R.id.widget_alarm_zone, alarmTap);
        rv.setOnClickPendingIntent(R.id.widget_alarm_bar_zone,
                alarmTap);
        rv.setOnClickPendingIntent(R.id.widget_news_zone,
                items.news ? newsClickIntent(ctx, id)
                        : openAppIntent(ctx, id, "weather"));
        // Belt and braces: the clock text itself also opens the
        // alarm app, in case the zone is ever covered.
        rv.setOnClickPendingIntent(R.id.widget_clock_text, alarmTap);
        mgr.updateAppWidget(id, rv);
    }

    static void renderWeather(Context ctx, AppWidgetManager mgr, int id,
                              String warning) {
        try {
            renderWeatherInner(ctx, mgr, id, warning);
        } catch (Exception e) {
            renderFallback(ctx, mgr, id, false);
        }
    }

    private static void renderWeatherInner(Context ctx,
                                           AppWidgetManager mgr, int id,
                                           String warning) {
        int[] size = sizeDp(mgr, id);
        int w = size[0] * 3;
        int h = size[1] * 3;
        WeatherLogic.Place place = WeatherData.widgetPlace(ctx);
        WeatherLogic.Forecast forecast = cachedForecast(ctx, place);
        Bitmap bmp;
        if (place == null) {
            bmp = Draw.widgetMessage(w, h,
                    "地点が設定されていません\nタップして設定する");
        } else if (forecast == null) {
            bmp = Draw.widgetMessage(w, h,
                    "天気を取得できませんでした\nタップして開く");
        } else {
            bmp = Draw.widgetWeather(w, h, place.shortLabel(), forecast,
                    warning);
        }
        RemoteViews rv = new RemoteViews(ctx.getPackageName(),
                R.layout.widget_weather);
        rv.setImageViewBitmap(R.id.widget_image, bmp);
        rv.setViewVisibility(R.id.widget_image,
                android.view.View.VISIBLE);
        rv.setViewVisibility(R.id.widget_message,
                android.view.View.GONE);
        rv.setOnClickPendingIntent(R.id.widget_root,
                openAppIntent(ctx, id, "weather"));
        mgr.updateAppWidget(id, rv);
    }

    private static PendingIntent openAppIntent(Context ctx, int id,
                                               String tab) {
        Intent open = new Intent(ctx, MainActivity.class);
        open.setAction(Intent.ACTION_VIEW);
        open.setData(Uri.parse("soramoyou://open/" + tab + "/" + id));
        open.putExtra(MainActivity.EXTRA_TAB, tab);
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return PendingIntent.getActivity(ctx, id * 4, open,
                PendingIntent.FLAG_UPDATE_CURRENT
                        | PendingIntent.FLAG_IMMUTABLE);
    }

    /** Alarm tap must be a direct activity PendingIntent on the
     * RemoteViews click, not a broadcast whose receiver then calls
     * startActivity: background-activity-launch restrictions
     * silently drop the latter on recent Android (v0.4 field
     * report: 16 taps reached the receiver, showIntent.send()
     * succeeded, no screen opened, no exception). The next
     * alarm's showIntent is itself an activity PendingIntent
     * created by the alarm app, so hand it to the launcher
     * directly; the tap then carries the launch exemption. */
    /** News button: direct activity PendingIntent (same
     * background-launch reason as the alarm tap). Unset or
     * uninstalled choice opens the settings tab instead, where
     * the app can be picked. */
    private static PendingIntent newsClickIntent(Context ctx, int id) {
        String pkg = WeatherData.newsPackage(ctx);
        if (!pkg.isEmpty()) {
            Intent launch = ctx.getPackageManager()
                    .getLaunchIntentForPackage(pkg);
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                logAlarmRoute(ctx, "news route: launch " + pkg);
                return PendingIntent.getActivity(ctx, id * 4 + 2,
                        launch, PendingIntent.FLAG_UPDATE_CURRENT
                                | PendingIntent.FLAG_IMMUTABLE);
            }
        }
        logAlarmRoute(ctx, "news route: settings (unset)");
        return openAppIntent(ctx, id, "settings");
    }

    private static String lastAlarmRouteLogged;

    private static PendingIntent alarmClickIntent(Context ctx, int id) {
        AlarmManager.AlarmClockInfo info = nextAlarmClock(ctx);
        if (info != null && info.getShowIntent() != null) {
            PendingIntent show = info.getShowIntent();
            logAlarmRoute(ctx, "alarm route: showIntent creator="
                    + show.getCreatorPackage());
            return show;
        }
        Intent launch = ctx.getPackageManager()
                .getLaunchIntentForPackage(SMART_ALARM_PACKAGE);
        if (launch != null) {
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                    | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            logAlarmRoute(ctx, "alarm route: smart alarm launch");
            return PendingIntent.getActivity(ctx, id * 4 + 1, launch,
                    PendingIntent.FLAG_UPDATE_CURRENT
                            | PendingIntent.FLAG_IMMUTABLE);
        }
        Intent clock = new Intent(AlarmClock.ACTION_SHOW_ALARMS);
        clock.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        logAlarmRoute(ctx, "alarm route: show alarms");
        return PendingIntent.getActivity(ctx, id * 4 + 1, clock,
                PendingIntent.FLAG_UPDATE_CURRENT
                        | PendingIntent.FLAG_IMMUTABLE);
    }

    private static void logAlarmRoute(Context ctx, String route) {
        if (route.equals(lastAlarmRouteLogged)) return;
        lastAlarmRouteLogged = route;
        ReportLog.log(ctx, route);
    }

    // ---------- next alarm ----------

    static String nextAlarmLabel(Context ctx) {
        AlarmManager.AlarmClockInfo info = nextAlarmClock(ctx);
        if (info == null) return "なし";
        return WeatherLogic.alarmLabel(info.getTriggerTime(),
                System.currentTimeMillis());
    }

    private static AlarmManager.AlarmClockInfo nextAlarmClock(Context ctx) {
        try {
            AlarmManager manager = (AlarmManager)
                    ctx.getSystemService(Context.ALARM_SERVICE);
            return manager == null ? null : manager.getNextAlarmClock();
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** Open the alarm app: the next alarm's showIntent first (what
     * スマートアラームFree registers), then its launch intent, then
     * the system clock's alarm list. */
    static void handleAlarmClick(Context ctx) {
        AlarmManager.AlarmClockInfo info = nextAlarmClock(ctx);
        if (info != null && info.getShowIntent() != null) {
            try {
                Intent fillIn = new Intent()
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                info.getShowIntent().send(ctx, 0, fillIn);
                ReportLog.log(ctx, "alarm click: showIntent");
                return;
            } catch (PendingIntent.CanceledException
                     | RuntimeException e) {
                ReportLog.log(ctx, "alarm click: showIntent failed "
                        + e.getClass().getSimpleName());
            }
        }
        Intent launch = ctx.getPackageManager()
                .getLaunchIntentForPackage(SMART_ALARM_PACKAGE);
        if (launch != null) {
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            if (tryStart(ctx, launch)) {
                ReportLog.log(ctx, "alarm click: smart alarm launch");
                return;
            }
        }
        Intent clock = new Intent(AlarmClock.ACTION_SHOW_ALARMS);
        clock.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (tryStart(ctx, clock)) {
            ReportLog.log(ctx, "alarm click: show alarms");
            return;
        }
        ReportLog.log(ctx, "alarm click: all failed");
        Toast.makeText(ctx, "アラームアプリを開けませんでした",
                Toast.LENGTH_LONG).show();
    }

    private static boolean tryStart(Context ctx, Intent intent) {
        // No resolveActivity gate: package visibility can make it
        // return null even when startActivity would succeed.
        try {
            ctx.startActivity(intent);
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }
}
