package io.github.khys.soramoyou;

import android.Manifest;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationManager;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Settings, per-place forecast cache and Open-Meteo access.
 * Places are this app's own list; nothing is shared with other apps. */
public final class WeatherData {
    private WeatherData() {}

    static final String PREFS = "soramoyou";
    private static final long CACHE_FRESH_MS = 30L * 60 * 1000;

    public static final double DEFAULT_LAT = 35.6812;
    public static final double DEFAULT_LON = 139.7671;

    public static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    // ---------- settings ----------

    public static boolean useCurrentLocation(Context ctx) {
        return prefs(ctx).getBoolean("use_current", true);
    }

    public static void setUseCurrentLocation(Context ctx, boolean on) {
        prefs(ctx).edit().putBoolean("use_current", on).apply();
    }

    public static String model(Context ctx) {
        return WeatherLogic.normalizeModel(
                prefs(ctx).getString("model", WeatherLogic.MODEL_AUTO));
    }

    public static void setModel(Context ctx, String model) {
        prefs(ctx).edit()
                .putString("model", WeatherLogic.normalizeModel(model))
                .apply();
    }

    public static List<WeatherLogic.Place> places(Context ctx) {
        List<WeatherLogic.Place> stored = WeatherLogic.parsePlaces(
                prefs(ctx).getString("places", ""));
        if (stored.isEmpty()) {
            stored.add(new WeatherLogic.Place("tokyo", "東京", "東京都",
                    DEFAULT_LAT, DEFAULT_LON, false));
        }
        return stored;
    }

    public static void savePlaces(Context ctx,
                                  List<WeatherLogic.Place> places) {
        prefs(ctx).edit()
                .putString("places", WeatherLogic.serializePlaces(places))
                .apply();
    }

    /** Selected place id for the weather tab; "current" or a place id. */
    public static String selectedPlaceId(Context ctx) {
        return prefs(ctx).getString("selected_place", "current");
    }

    public static void setSelectedPlaceId(Context ctx, String id) {
        prefs(ctx).edit().putString("selected_place", id).apply();
    }

    /** Widget place id; empty means "follow the weather tab selection". */
    public static String widgetPlaceId(Context ctx) {
        return prefs(ctx).getString("widget_place", "");
    }

    public static void setWidgetPlaceId(Context ctx, String id) {
        prefs(ctx).edit().putString("widget_place", id == null ? "" : id)
                .apply();
    }

    /** Resolve an id to a place, or null for current location when it
     * cannot be obtained (permission missing / no fix yet). */
    public static WeatherLogic.Place resolvePlace(Context ctx, String id) {
        if (id == null || id.isEmpty() || "current".equals(id)) {
            if (useCurrentLocation(ctx)) {
                WeatherLogic.Place current = currentLocation(ctx);
                if (current != null) return current;
            }
            if ("current".equals(id)) return null;
            // Widget "follow selection" with no current fix falls through
            // to the first registered place below.
            if (id != null && !id.isEmpty()) return null;
        }
        for (WeatherLogic.Place p : places(ctx)) {
            if (p.id.equals(id)) return p;
        }
        List<WeatherLogic.Place> all = places(ctx);
        return all.isEmpty() ? null : all.get(0);
    }

    public static WeatherLogic.Place selectedPlace(Context ctx) {
        WeatherLogic.Place p = resolvePlace(ctx, selectedPlaceId(ctx));
        if (p != null) return p;
        List<WeatherLogic.Place> all = places(ctx);
        return all.isEmpty() ? null : all.get(0);
    }

    public static WeatherLogic.Place widgetPlace(Context ctx) {
        String id = widgetPlaceId(ctx);
        if (id.isEmpty()) return selectedPlace(ctx);
        WeatherLogic.Place p = resolvePlace(ctx, id);
        return p != null ? p : selectedPlace(ctx);
    }

    /** News app chosen for the clock widget button; "" = unset. */
    public static String newsPackageStored(Context ctx) {
        return prefs(ctx).getString("news_package", "");
    }

    public static void setNewsPackage(Context ctx, String pkg,
                                      String label) {
        prefs(ctx).edit()
                .putString("news_package", pkg == null ? "" : pkg)
                .putString("news_label", label == null ? "" : label)
                .apply();
    }

    /** Effective news package: stored choice, else 日経電子版 when
     * installed, else "" (button opens settings). */
    public static String newsPackage(Context ctx) {
        boolean defaultInstalled = ctx.getPackageManager()
                .getLaunchIntentForPackage(
                        WeatherLogic.NEWS_DEFAULT_PACKAGE) != null;
        return WeatherLogic.chooseNewsPackage(
                newsPackageStored(ctx), defaultInstalled);
    }

    /** Display label for the chosen news app, for settings. */
    public static String newsLabel(Context ctx) {
        String pkg = newsPackage(ctx);
        if (pkg.isEmpty()) return "未設定";
        String stored = prefs(ctx).getString("news_label", "");
        if (pkg.equals(newsPackageStored(ctx)) && !stored.isEmpty()) {
            return stored;
        }
        if (WeatherLogic.NEWS_DEFAULT_PACKAGE.equals(pkg)) {
            return "日経電子版";
        }
        return pkg;
    }

    /** Display items of one placed clock widget, by appWidgetId.
     * No stored value (widgets placed before v0.7) = all on. */
    public static WeatherLogic.ClockWidgetItems clockWidgetItems(
            Context ctx, int widgetId) {
        return WeatherLogic.ClockWidgetItems.fromMask(prefs(ctx)
                .getInt("widget_clock_items_" + widgetId, -1));
    }

    public static void setClockWidgetItems(Context ctx, int widgetId,
            WeatherLogic.ClockWidgetItems items) {
        prefs(ctx).edit().putInt("widget_clock_items_" + widgetId,
                items.toMask()).apply();
    }

    public static void clearClockWidgetItems(Context ctx,
                                             int[] widgetIds) {
        SharedPreferences.Editor editor = prefs(ctx).edit();
        for (int id : widgetIds) {
            editor.remove("widget_clock_items_" + id);
        }
        editor.apply();
    }

    public static boolean hasLocationPermission(Context ctx) {
        return ctx.checkSelfPermission(
                Manifest.permission.ACCESS_COARSE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    /** Last known coarse location, rounded to ~100 m. Null when the
     * permission is missing or no provider has a fix yet. */
    public static WeatherLogic.Place currentLocation(Context ctx) {
        if (!hasLocationPermission(ctx)) return null;
        LocationManager lm = (LocationManager)
                ctx.getSystemService(Context.LOCATION_SERVICE);
        if (lm == null) return null;
        Location best = null;
        try {
            for (String provider : lm.getProviders(true)) {
                try {
                    Location loc = lm.getLastKnownLocation(provider);
                    if (loc != null && (best == null
                            || loc.getTime() > best.getTime())) {
                        best = loc;
                    }
                } catch (SecurityException ignored) {
                }
            }
        } catch (RuntimeException ignored) {
            return null;
        }
        if (best == null) return null;
        double lat = Math.round(best.getLatitude() * 1000) / 1000.0;
        double lon = Math.round(best.getLongitude() * 1000) / 1000.0;
        return WeatherLogic.Place.current(lat, lon);
    }

    // ---------- cache ----------
    // One cache slot per place id + model, so switching places or the
    // model never shows another selection's forecast as fresh.

    private static String cacheKey(Context ctx, WeatherLogic.Place place) {
        // Current location moves; key its cache by rounded coordinates.
        String id = place.current
                ? String.format(Locale.US, "current@%.3f,%.3f",
                        place.lat, place.lon)
                : place.id;
        return "cache:" + id + ":" + model(ctx);
    }

    public static String cachedJson(Context ctx, WeatherLogic.Place place) {
        return prefs(ctx).getString(cacheKey(ctx, place), null);
    }

    public static long cachedAt(Context ctx, WeatherLogic.Place place) {
        return prefs(ctx).getLong(cacheKey(ctx, place) + ":at", 0);
    }

    public static boolean cacheIsFresh(Context ctx,
                                       WeatherLogic.Place place) {
        long at = cachedAt(ctx, place);
        return at > 0 && System.currentTimeMillis() - at < CACHE_FRESH_MS
                && cachedJson(ctx, place) != null;
    }

    // ---------- fetch ----------

    static String forecastUrl(WeatherLogic.Place place, String model) {
        StringBuilder url = new StringBuilder(
                "https://api.open-meteo.com/v1/forecast?latitude=")
                .append(String.format(Locale.US, "%.4f", place.lat))
                .append("&longitude=")
                .append(String.format(Locale.US, "%.4f", place.lon))
                .append("&current=temperature_2m,relative_humidity_2m,"
                        + "apparent_temperature,is_day,precipitation,"
                        + "weather_code,pressure_msl,wind_speed_10m,"
                        + "wind_direction_10m")
                .append("&hourly=temperature_2m,apparent_temperature,"
                        + "precipitation_probability,precipitation,"
                        + "weather_code,is_day")
                .append("&daily=weather_code,temperature_2m_max,"
                        + "temperature_2m_min,sunrise,sunset,"
                        + "precipitation_sum,precipitation_probability_max")
                .append("&timezone=Asia%2FTokyo&forecast_days=8");
        String normalized = WeatherLogic.normalizeModel(model);
        if (!WeatherLogic.MODEL_AUTO.equals(normalized)) {
            url.append("&models=").append(normalized);
        }
        return url.toString();
    }

    static String httpGet(String url) throws Exception {
        HttpURLConnection c =
                (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(10000);
        c.setReadTimeout(10000);
        c.setRequestProperty("User-Agent", "Soramoyou/0.8");
        int status = c.getResponseCode();
        if (status < 200 || status >= 300) {
            c.disconnect();
            throw new java.io.IOException("HTTP " + status);
        }
        StringBuilder sb = new StringBuilder();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(
                c.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) sb.append(line);
        } finally {
            c.disconnect();
        }
        return sb.toString();
    }

    /** Fetch, validate and cache. Blocking; call off the main thread. */
    public static String fetchAndCache(Context ctx,
                                       WeatherLogic.Place place)
            throws Exception {
        try {
            String json = httpGet(forecastUrl(place, model(ctx)));
            parse(json); // validate before caching
            String key = cacheKey(ctx, place);
            prefs(ctx).edit()
                    .putString(key, json)
                    .putLong(key + ":at", System.currentTimeMillis())
                    .apply();
            ReportLog.log(ctx, "fetch ok place="
                    + (place.current ? "current" : "registered")
                    + " model=" + model(ctx));
            return json;
        } catch (Exception e) {
            // Exception class only: URLs carry coordinates, keep them out.
            ReportLog.log(ctx, "fetch failed: "
                    + e.getClass().getSimpleName());
            throw e;
        }
    }

    public static WeatherLogic.Forecast parse(String json) throws Exception {
        JSONObject root = new JSONObject(json);
        WeatherLogic.Current current = null;
        JSONObject cur = root.optJSONObject("current");
        if (cur != null) {
            String t = cur.optString("time", "");
            current = new WeatherLogic.Current(
                    t.length() >= 16 ? t.substring(11, 16) : "",
                    number(cur, "temperature_2m"),
                    number(cur, "apparent_temperature"),
                    number(cur, "relative_humidity_2m"),
                    number(cur, "wind_speed_10m"),
                    number(cur, "wind_direction_10m"),
                    number(cur, "pressure_msl"),
                    number(cur, "precipitation"),
                    cur.optInt("weather_code", 3),
                    cur.optInt("is_day", 1) == 1);
        }

        List<WeatherLogic.Hour> hours = new ArrayList<>();
        JSONObject hourly = root.getJSONObject("hourly");
        JSONArray time = hourly.getJSONArray("time");
        JSONArray temp = hourly.optJSONArray("temperature_2m");
        JSONArray apparent = hourly.optJSONArray("apparent_temperature");
        JSONArray prob = hourly.optJSONArray("precipitation_probability");
        JSONArray precip = hourly.optJSONArray("precipitation");
        JSONArray code = hourly.optJSONArray("weather_code");
        JSONArray isDay = hourly.optJSONArray("is_day");
        for (int i = 0; i < time.length(); i++) {
            String t = time.getString(i);
            if (t.length() < 13) continue;
            hours.add(new WeatherLogic.Hour(
                    t.substring(0, 10),
                    Integer.parseInt(t.substring(11, 13)),
                    number(temp, i), number(apparent, i),
                    number(precip, i), number(prob, i),
                    code == null ? 3 : code.optInt(i, 3),
                    isDay == null || isDay.optInt(i, 1) == 1));
        }

        List<WeatherLogic.Day> days = new ArrayList<>();
        JSONObject daily = root.optJSONObject("daily");
        if (daily != null) {
            JSONArray dates = daily.optJSONArray("time");
            JSONArray dCode = daily.optJSONArray("weather_code");
            JSONArray high = daily.optJSONArray("temperature_2m_max");
            JSONArray low = daily.optJSONArray("temperature_2m_min");
            JSONArray dProb =
                    daily.optJSONArray("precipitation_probability_max");
            JSONArray dPrecip = daily.optJSONArray("precipitation_sum");
            JSONArray sunrise = daily.optJSONArray("sunrise");
            JSONArray sunset = daily.optJSONArray("sunset");
            if (dates != null) {
                for (int i = 0; i < dates.length(); i++) {
                    days.add(new WeatherLogic.Day(
                            dates.optString(i, ""),
                            dCode == null ? 3 : dCode.optInt(i, 3),
                            number(high, i), number(low, i),
                            number(dProb, i), number(dPrecip, i),
                            clock(sunrise, i), clock(sunset, i)));
                }
            }
        }
        if (current == null && hours.isEmpty()) {
            throw new IllegalStateException("empty forecast");
        }
        return new WeatherLogic.Forecast(current, hours, days);
    }

    private static double number(JSONObject obj, String key) {
        return obj.isNull(key) ? Double.NaN : obj.optDouble(key, Double.NaN);
    }

    private static double number(JSONArray arr, int i) {
        if (arr == null || i >= arr.length() || arr.isNull(i)) {
            return Double.NaN;
        }
        return arr.optDouble(i, Double.NaN);
    }

    private static String clock(JSONArray arr, int i) {
        if (arr == null || i >= arr.length()) return "";
        String t = arr.optString(i, "");
        return t.length() >= 16 ? t.substring(11, 16) : "";
    }

    // ---------- place search ----------

    /** Blocking; call off the main thread. Japanese search is weak for
     * bare city names, so callers show the prefecture detail and guide
     * the user to municipality names. */
    public static List<WeatherLogic.Place> searchPlaces(String query)
            throws Exception {
        String url = "https://geocoding-api.open-meteo.com/v1/search?name="
                + URLEncoder.encode(query, "UTF-8")
                + "&count=10&language=ja&format=json";
        JSONObject root = new JSONObject(httpGet(url));
        List<WeatherLogic.Place> out = new ArrayList<>();
        JSONArray results = root.optJSONArray("results");
        if (results == null) return out;
        for (int i = 0; i < results.length(); i++) {
            JSONObject r = results.getJSONObject(i);
            String detail = r.optString("admin1", "");
            String admin2 = r.optString("admin2", "");
            if (!admin2.isEmpty() && !admin2.equals(detail)) {
                detail = detail.isEmpty() ? admin2 : detail + " " + admin2;
            }
            String name = r.optString("name", query);
            double lat = r.getDouble("latitude");
            double lon = r.getDouble("longitude");
            out.add(new WeatherLogic.Place(
                    WeatherLogic.Place.makeId(name, lat, lon),
                    name, detail, lat, lon, false));
        }
        return out;
    }
}
