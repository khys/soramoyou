package io.github.khys.soramoyou;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/** Pure forecast model + formatting. No Android types, so the unit
 * tests and the desktop preview renderer can use it directly. */
public final class WeatherLogic {
    private WeatherLogic() {}

    public static final String MODEL_AUTO = "auto";
    public static final String MODEL_JMA = "jma_seamless";
    public static final String MODEL_ECMWF = "ecmwf_ifs025";
    public static final String[] MODEL_VALUES =
            {MODEL_AUTO, MODEL_JMA, MODEL_ECMWF};
    public static final String[] MODEL_LABELS =
            {"自動選択", "気象庁モデル", "ECMWFモデル"};

    public static String normalizeModel(String model) {
        for (String value : MODEL_VALUES) {
            if (value.equals(model)) return value;
        }
        return MODEL_AUTO;
    }

    /** Display items of one placed clock widget. Time and current
     * weather are always shown; the rest can be turned off per
     * widget instance (not app-wide), so duplicated information on
     * the home screen can be removed where it overlaps. The
     * default is everything on: the widget stays complete as a
     * standalone app widget, and widgets placed before this
     * setting existed render exactly as before. Stored as a bit
     * mask in preferences, keyed by appWidgetId. */
    public static final class ClockWidgetItems {
        public static final int BIT_DATE = 1;
        public static final int BIT_ALARM = 2;
        public static final int BIT_WEEK = 4;
        public static final int BIT_WARNING = 8;
        public static final int BIT_NEWS = 16;
        public static final int ALL = BIT_DATE | BIT_ALARM | BIT_WEEK
                | BIT_WARNING | BIT_NEWS;

        public final boolean date;
        public final boolean alarm;
        public final boolean week;
        public final boolean warning;
        public final boolean news;

        public ClockWidgetItems(boolean date, boolean alarm,
                                boolean week, boolean warning,
                                boolean news) {
            this.date = date;
            this.alarm = alarm;
            this.week = week;
            this.warning = warning;
            this.news = news;
        }

        public static ClockWidgetItems all() {
            return fromMask(ALL);
        }

        /** Unknown bits are ignored; a negative mask (no stored
         * setting) means everything on. */
        public static ClockWidgetItems fromMask(int mask) {
            if (mask < 0) mask = ALL;
            return new ClockWidgetItems(
                    (mask & BIT_DATE) != 0,
                    (mask & BIT_ALARM) != 0,
                    (mask & BIT_WEEK) != 0,
                    (mask & BIT_WARNING) != 0,
                    (mask & BIT_NEWS) != 0);
        }

        public int toMask() {
            return (date ? BIT_DATE : 0) | (alarm ? BIT_ALARM : 0)
                    | (week ? BIT_WEEK : 0)
                    | (warning ? BIT_WARNING : 0)
                    | (news ? BIT_NEWS : 0);
        }

        /** The bottom bar exists only while it holds something. */
        public boolean hasBar() {
            return alarm || news;
        }
    }

    public static String modelLabel(String model) {
        String normalized = normalizeModel(model);
        for (int i = 0; i < MODEL_VALUES.length; i++) {
            if (MODEL_VALUES[i].equals(normalized)) return MODEL_LABELS[i];
        }
        return MODEL_LABELS[0];
    }

    /** A place the user can select. id is stable across reordering;
     * "current" is reserved for the device-location pseudo place. */
    public static final class Place {
        public final String id;
        public final String name;
        public final String detail;
        public final double lat;
        public final double lon;
        public final boolean current;

        public Place(String id, String name, String detail,
                     double lat, double lon, boolean current) {
            this.id = id == null || id.isEmpty() ? makeId(name, lat, lon) : id;
            this.name = name == null || name.trim().isEmpty()
                    ? "登録地点" : name.trim();
            this.detail = detail == null ? "" : detail.trim();
            this.lat = lat;
            this.lon = lon;
            this.current = current;
        }

        public static Place current(double lat, double lon) {
            return new Place("current", "現在地", "", lat, lon, true);
        }

        public String label() {
            if (current) return "現在地";
            return detail.isEmpty() ? name : name + "（" + detail + "）";
        }

        public String shortLabel() {
            return current ? "現在地" : name;
        }

        public boolean sameSpot(Place other) {
            return other != null
                    && Math.abs(lat - other.lat) < 0.00005
                    && Math.abs(lon - other.lon) < 0.00005;
        }

        static String makeId(String name, double lat, double lon) {
            return "p" + Integer.toHexString(
                    (String.valueOf(name) + "@"
                            + String.format(Locale.US, "%.5f,%.5f", lat, lon))
                            .hashCode());
        }
    }

    // Place list persistence: one place per line, tab-separated with
    // backslash escaping so names may contain tabs/newlines safely.
    public static String serializePlaces(List<Place> places) {
        StringBuilder sb = new StringBuilder();
        for (Place p : places) {
            if (p.current) continue;
            if (sb.length() > 0) sb.append('\n');
            sb.append(escape(p.id)).append('\t')
                    .append(escape(p.name)).append('\t')
                    .append(escape(p.detail)).append('\t')
                    .append(String.format(Locale.US, "%.6f", p.lat)).append('\t')
                    .append(String.format(Locale.US, "%.6f", p.lon));
        }
        return sb.toString();
    }

    public static List<Place> parsePlaces(String stored) {
        List<Place> out = new ArrayList<>();
        if (stored == null || stored.trim().isEmpty()) return out;
        for (String line : stored.split("\n")) {
            if (line.trim().isEmpty()) continue;
            String[] f = line.split("\t", -1);
            if (f.length != 5) continue;
            try {
                double lat = Double.parseDouble(f[3]);
                double lon = Double.parseDouble(f[4]);
                if (lat < -90 || lat > 90 || lon < -180 || lon > 180) continue;
                out.add(new Place(unescape(f[0]), unescape(f[1]),
                        unescape(f[2]), lat, lon, false));
            } catch (NumberFormatException ignored) {
                // Skip a corrupt line instead of losing every place.
            }
        }
        return out;
    }

    private static String escape(String s) {
        return s.replace("\\", "\\\\").replace("\t", "\\t")
                .replace("\n", "\\n").replace("\r", "\\r");
    }

    private static String unescape(String s) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) {
                char n = s.charAt(++i);
                sb.append(n == 't' ? '\t' : n == 'n' ? '\n'
                        : n == 'r' ? '\r' : n);
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    public static final class Hour {
        public final String date;      // yyyy-MM-dd
        public final int hour;         // 0-23, Asia/Tokyo
        public final double temp;
        public final double apparent;
        public final double precipMm;
        public final double precipProb; // NaN when the model has none
        public final int weatherCode;
        public final boolean day;

        public Hour(String date, int hour, double temp, double apparent,
                    double precipMm, double precipProb, int weatherCode,
                    boolean day) {
            this.date = date;
            this.hour = hour;
            this.temp = temp;
            this.apparent = apparent;
            this.precipMm = precipMm;
            this.precipProb = precipProb;
            this.weatherCode = weatherCode;
            this.day = day;
        }
    }

    public static final class Day {
        public final String date;
        public final int weatherCode;
        public final double high;
        public final double low;
        public final double precipProbMax; // NaN when unavailable
        public final double precipSum;
        public final String sunrise; // HH:mm or ""
        public final String sunset;

        public Day(String date, int weatherCode, double high, double low,
                   double precipProbMax, double precipSum,
                   String sunrise, String sunset) {
            this.date = date;
            this.weatherCode = weatherCode;
            this.high = high;
            this.low = low;
            this.precipProbMax = precipProbMax;
            this.precipSum = precipSum;
            this.sunrise = sunrise == null ? "" : sunrise;
            this.sunset = sunset == null ? "" : sunset;
        }
    }

    public static final class Current {
        public final String time; // HH:mm
        public final double temp;
        public final double apparent;
        public final double humidity;
        public final double windSpeed; // km/h
        public final double windDir;   // degrees, direction wind comes from
        public final double pressure;  // hPa
        public final double precipMm;
        public final int weatherCode;
        public final boolean day;

        public Current(String time, double temp, double apparent,
                       double humidity, double windSpeed, double windDir,
                       double pressure, double precipMm, int weatherCode,
                       boolean day) {
            this.time = time == null ? "" : time;
            this.temp = temp;
            this.apparent = apparent;
            this.humidity = humidity;
            this.windSpeed = windSpeed;
            this.windDir = windDir;
            this.pressure = pressure;
            this.precipMm = precipMm;
            this.weatherCode = weatherCode;
            this.day = day;
        }
    }

    public static final class Forecast {
        public final Current current;
        public final List<Hour> hours;
        public final List<Day> days;

        public Forecast(Current current, List<Hour> hours, List<Day> days) {
            this.current = current;
            this.hours = hours;
            this.days = days;
        }

        /** Hours from the current hour onward (at most count). */
        public List<Hour> upcoming(int count, Calendar nowTokyo) {
            List<Hour> out = new ArrayList<>();
            String today = dateString(nowTokyo);
            int hour = nowTokyo.get(Calendar.HOUR_OF_DAY);
            for (Hour h : hours) {
                if (h.date.compareTo(today) < 0) continue;
                if (h.date.equals(today) && h.hour < hour) continue;
                out.add(h);
                if (out.size() >= count) break;
            }
            return out;
        }

        public List<Hour> hoursOf(String date) {
            List<Hour> out = new ArrayList<>();
            for (Hour h : hours) {
                if (h.date.equals(date)) out.add(h);
            }
            return out;
        }

        public Day today(Calendar nowTokyo) {
            String today = dateString(nowTokyo);
            for (Day d : days) {
                if (d.date.equals(today)) return d;
            }
            return days.isEmpty() ? null : days.get(0);
        }
    }

    // ---------- WMO weather codes ----------

    public static String weatherName(int code) {
        switch (code) {
            case 0: return "快晴";
            case 1: return "晴れ";
            case 2: return "晴れ時々曇り";
            case 3: return "曇り";
            case 45: case 48: return "霧";
            case 51: case 53: case 55: return "霧雨";
            case 56: case 57: return "着氷性の霧雨";
            case 61: return "弱い雨";
            case 63: return "雨";
            case 65: return "強い雨";
            case 66: case 67: return "着氷性の雨";
            case 71: return "弱い雪";
            case 73: return "雪";
            case 75: return "強い雪";
            case 77: return "霧雪";
            case 80: return "弱いにわか雨";
            case 81: return "にわか雨";
            case 82: return "激しいにわか雨";
            case 85: case 86: return "にわか雪";
            case 95: return "雷雨";
            case 96: case 97: case 99: return "雷雨（ひょう）";
            default: return "天気不明";
        }
    }

    /** Icon family: 0 clear, 1 partly, 2 cloudy, 3 fog, 4 rain,
     * 5 snow, 6 thunder. */
    public static int iconKind(int code) {
        if (code == 0 || code == 1) return 0;
        if (code == 2) return 1;
        if (code == 3) return 2;
        if (code == 45 || code == 48) return 3;
        if ((code >= 51 && code <= 67) || (code >= 80 && code <= 82)) return 4;
        if ((code >= 71 && code <= 77) || code == 85 || code == 86) return 5;
        if (code >= 95) return 6;
        return 2;
    }

    // ---------- formatting ----------

    public static String temp(double v) {
        return Double.isNaN(v) ? "--°" : Math.round(v) + "°";
    }

    public static String tempC(double v) {
        return Double.isNaN(v) ? "--℃" : Math.round(v) + "℃";
    }

    public static String percent(double v) {
        return Double.isNaN(v) ? "--%" : Math.round(v) + "%";
    }

    public static String windDirection(double degrees) {
        if (Double.isNaN(degrees)) return "";
        String[] names = {"北", "北東", "東", "南東",
                "南", "南西", "西", "北西"};
        double normalized = ((degrees % 360) + 360) % 360;
        return names[(int) Math.round(normalized / 45.0) % 8];
    }

    public static Calendar tokyoNow() {
        return Calendar.getInstance(TimeZone.getTimeZone("Asia/Tokyo"));
    }

    public static String dateString(Calendar cal) {
        return String.format(Locale.US, "%04d-%02d-%02d",
                cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1,
                cal.get(Calendar.DAY_OF_MONTH));
    }

    /** "12/27(日)" from yyyy-MM-dd; returns the input when malformed. */
    public static String dateLabel(String date) {
        Calendar cal = parseDate(date);
        if (cal == null) return date == null ? "" : date;
        return (cal.get(Calendar.MONTH) + 1) + "/"
                + cal.get(Calendar.DAY_OF_MONTH)
                + "(" + weekday(cal) + ")";
    }

    public static String weekdayLabel(String date) {
        Calendar cal = parseDate(date);
        return cal == null ? "" : weekday(cal);
    }

    private static String weekday(Calendar cal) {
        String[] names = {"日", "月", "火", "水", "木", "金", "土"};
        return names[cal.get(Calendar.DAY_OF_WEEK) - 1];
    }

    public static Calendar parseDate(String date) {
        if (date == null || date.length() != 10) return null;
        try {
            Calendar cal = Calendar.getInstance(
                    TimeZone.getTimeZone("Asia/Tokyo"));
            cal.clear();
            cal.set(Integer.parseInt(date.substring(0, 4)),
                    Integer.parseInt(date.substring(5, 7)) - 1,
                    Integer.parseInt(date.substring(8, 10)));
            return cal;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** Next-alarm label: "今日 7:00" / "明日 10:00" / "12/29 7:00". */
    public static String alarmLabel(long triggerMillis, long nowMillis) {
        Calendar alarm = Calendar.getInstance(
                TimeZone.getTimeZone("Asia/Tokyo"));
        alarm.setTimeInMillis(triggerMillis);
        Calendar now = Calendar.getInstance(
                TimeZone.getTimeZone("Asia/Tokyo"));
        now.setTimeInMillis(nowMillis);
        String time = String.format(Locale.JAPAN, "%d:%02d",
                alarm.get(Calendar.HOUR_OF_DAY),
                alarm.get(Calendar.MINUTE));
        long dayDiff = epochDay(alarm) - epochDay(now);
        if (dayDiff <= 0) return "今日 " + time;
        if (dayDiff == 1) return "明日 " + time;
        return (alarm.get(Calendar.MONTH) + 1) + "/"
                + alarm.get(Calendar.DAY_OF_MONTH) + " " + time;
    }

    // ---------- widget news button ----------

    /** 日経電子版 (default news app when installed). */
    public static final String NEWS_DEFAULT_PACKAGE =
            "com.nikkei.newspaper";

    /** Package the widget news button opens: the user's stored
     * choice when set, else 日経電子版 when installed, else ""
     * (unset; the button then opens settings instead). A stored
     * choice whose app was uninstalled is handled by the caller
     * falling back to settings, not silently switching apps. */
    public static String chooseNewsPackage(String stored,
                                           boolean defaultInstalled) {
        if (stored != null && !stored.trim().isEmpty()) {
            return stored.trim();
        }
        return defaultInstalled ? NEWS_DEFAULT_PACKAGE : "";
    }

    private static long epochDay(Calendar cal) {
        Calendar copy = (Calendar) cal.clone();
        copy.set(Calendar.HOUR_OF_DAY, 0);
        copy.set(Calendar.MINUTE, 0);
        copy.set(Calendar.SECOND, 0);
        copy.set(Calendar.MILLISECOND, 0);
        return copy.getTimeInMillis() / 86400000L;
    }
}
