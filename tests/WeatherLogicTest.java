import io.github.khys.soramoyou.WeatherLogic;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.List;
import java.util.TimeZone;

/** Plain-main unit tests (no JUnit dependency). */
public class WeatherLogicTest {
    private static int passed;
    private static int failed;

    private static void check(String name, boolean condition) {
        if (condition) {
            passed++;
        } else {
            failed++;
            System.out.println("FAIL: " + name);
        }
    }

    private static void eq(String name, Object expected, Object actual) {
        check(name + " expected=" + expected + " actual=" + actual,
                expected == null ? actual == null : expected.equals(actual));
    }

    public static void main(String[] args) {
        // Weather code names and icon families
        eq("clear name", "快晴", WeatherLogic.weatherName(0));
        eq("partly name", "晴れ時々曇り", WeatherLogic.weatherName(2));
        eq("rain name", "雨", WeatherLogic.weatherName(63));
        eq("snow name", "雪", WeatherLogic.weatherName(73));
        eq("thunder name", "雷雨", WeatherLogic.weatherName(95));
        eq("unknown name", "天気不明", WeatherLogic.weatherName(42));
        check("icon clear", WeatherLogic.iconKind(1) == 0);
        check("icon partly", WeatherLogic.iconKind(2) == 1);
        check("icon cloudy", WeatherLogic.iconKind(3) == 2);
        check("icon fog", WeatherLogic.iconKind(48) == 3);
        check("icon rain", WeatherLogic.iconKind(80) == 4);
        check("icon snow", WeatherLogic.iconKind(86) == 5);
        check("icon thunder", WeatherLogic.iconKind(99) == 6);

        // Model selection round-trip and fallback
        eq("model auto", "auto",
                WeatherLogic.normalizeModel("auto"));
        eq("model jma", "jma_seamless",
                WeatherLogic.normalizeModel("jma_seamless"));
        eq("model unknown falls back", "auto",
                WeatherLogic.normalizeModel("nope"));
        eq("model null falls back", "auto",
                WeatherLogic.normalizeModel(null));
        eq("model label", "気象庁モデル",
                WeatherLogic.modelLabel("jma_seamless"));

        // Place serialization round-trip, incl. awkward names
        List<WeatherLogic.Place> places = Arrays.asList(
                new WeatherLogic.Place("a", "東京", "東京都",
                        35.6812, 139.7671, false),
                new WeatherLogic.Place("b", "変な\t名前\nです", "県\\市",
                        -33.86, 151.21, false));
        List<WeatherLogic.Place> restored = WeatherLogic.parsePlaces(
                WeatherLogic.serializePlaces(places));
        check("places count", restored.size() == 2);
        eq("place name", "東京", restored.get(0).name);
        eq("place detail", "東京都", restored.get(0).detail);
        check("place lat", Math.abs(restored.get(0).lat - 35.6812) < 1e-6);
        eq("awkward name", "変な\t名前\nです", restored.get(1).name);
        eq("awkward detail", "県\\市", restored.get(1).detail);
        check("empty places", WeatherLogic.parsePlaces("").isEmpty());
        check("null places", WeatherLogic.parsePlaces(null).isEmpty());
        check("corrupt line skipped",
                WeatherLogic.parsePlaces("garbage\n"
                        + WeatherLogic.serializePlaces(places)).size() == 2);
        check("out-of-range skipped",
                WeatherLogic.parsePlaces("x\t名\t\t999\t0").isEmpty());
        check("current not serialized",
                WeatherLogic.serializePlaces(Arrays.asList(
                        WeatherLogic.Place.current(35.0, 139.0))).isEmpty());
        check("same spot",
                places.get(0).sameSpot(new WeatherLogic.Place(
                        "z", "別名", "", 35.68121, 139.76711, false)));
        eq("place label", "東京（東京都）", places.get(0).label());
        eq("current label", "現在地",
                WeatherLogic.Place.current(35, 139).label());

        // Formatting
        eq("temp", "3°", WeatherLogic.temp(3.4));
        eq("temp negative", "-2°", WeatherLogic.temp(-1.6));
        eq("temp nan", "--°", WeatherLogic.temp(Double.NaN));
        eq("percent", "80%", WeatherLogic.percent(79.6));
        eq("percent nan", "--%", WeatherLogic.percent(Double.NaN));
        eq("wind north", "北", WeatherLogic.windDirection(0));
        eq("wind northeast", "北東", WeatherLogic.windDirection(45));
        eq("wind wrap", "北", WeatherLogic.windDirection(359));
        eq("wind negative", "西", WeatherLogic.windDirection(-90));

        // Dates (2026-12-27 is a Sunday)
        eq("date label", "12/27(日)",
                WeatherLogic.dateLabel("2026-12-27"));
        eq("weekday", "土", WeatherLogic.weekdayLabel("2026-12-26"));
        eq("bad date passthrough", "x", WeatherLogic.dateLabel("x"));

        // Alarm labels
        Calendar now = Calendar.getInstance(
                TimeZone.getTimeZone("Asia/Tokyo"));
        now.clear();
        now.set(2026, Calendar.DECEMBER, 26, 19, 41);
        Calendar tomorrow = (Calendar) now.clone();
        tomorrow.add(Calendar.DAY_OF_YEAR, 1);
        tomorrow.set(Calendar.HOUR_OF_DAY, 10);
        tomorrow.set(Calendar.MINUTE, 0);
        eq("alarm tomorrow", "明日 10:00", WeatherLogic.alarmLabel(
                tomorrow.getTimeInMillis(), now.getTimeInMillis()));
        Calendar today = (Calendar) now.clone();
        today.set(Calendar.HOUR_OF_DAY, 23);
        today.set(Calendar.MINUTE, 5);
        eq("alarm today", "今日 23:05", WeatherLogic.alarmLabel(
                today.getTimeInMillis(), now.getTimeInMillis()));
        Calendar later = (Calendar) now.clone();
        later.add(Calendar.DAY_OF_YEAR, 3);
        later.set(Calendar.HOUR_OF_DAY, 7);
        later.set(Calendar.MINUTE, 0);
        eq("alarm later", "12/29 7:00", WeatherLogic.alarmLabel(
                later.getTimeInMillis(), now.getTimeInMillis()));

        // Forecast slicing
        List<WeatherLogic.Hour> hours = new ArrayList<>();
        for (int d = 26; d <= 28; d++) {
            for (int h = 0; h < 24; h++) {
                hours.add(new WeatherLogic.Hour("2026-12-" + d, h,
                        h, h - 1, 0, h * 4, 3, h >= 6 && h < 18));
            }
        }
        List<WeatherLogic.Day> days = Arrays.asList(
                new WeatherLogic.Day("2026-12-26", 3, 5, -3, 0, 0,
                        "06:50", "16:35"),
                new WeatherLogic.Day("2026-12-27", 1, 8, -1, 10, 0,
                        "06:50", "16:36"));
        WeatherLogic.Forecast forecast =
                new WeatherLogic.Forecast(null, hours, days);
        List<WeatherLogic.Hour> upcoming = forecast.upcoming(24, now);
        check("upcoming count", upcoming.size() == 24);
        check("upcoming starts current hour",
                upcoming.get(0).hour == 19
                        && upcoming.get(0).date.equals("2026-12-26"));
        check("upcoming crosses midnight",
                upcoming.get(5).date.equals("2026-12-27")
                        && upcoming.get(5).hour == 0);
        check("hours of day",
                forecast.hoursOf("2026-12-27").size() == 24);
        check("hours of missing day",
                forecast.hoursOf("2027-01-01").isEmpty());
        eq("today", "2026-12-26", forecast.today(now).date);

        // Widget news button package choice
        eq("news stored wins", "jp.example.news",
                WeatherLogic.chooseNewsPackage("jp.example.news", true));
        eq("news stored wins without default", "jp.example.news",
                WeatherLogic.chooseNewsPackage("jp.example.news", false));
        eq("news default when unset + installed",
                WeatherLogic.NEWS_DEFAULT_PACKAGE,
                WeatherLogic.chooseNewsPackage("", true));
        eq("news unset when default missing", "",
                WeatherLogic.chooseNewsPackage("", false));
        eq("news null stored", WeatherLogic.NEWS_DEFAULT_PACKAGE,
                WeatherLogic.chooseNewsPackage(null, true));
        eq("news blank stored", "",
                WeatherLogic.chooseNewsPackage("  ", false));

        // Clock widget display items: default all on (incl. widgets
        // placed before the setting existed), per-instance mask
        WeatherLogic.ClockWidgetItems all =
                WeatherLogic.ClockWidgetItems.all();
        check("widget items default all on", all.date && all.alarm
                && all.week && all.warning && all.news && all.hasBar());
        eq("widget items all mask",
                WeatherLogic.ClockWidgetItems.ALL, all.toMask());
        WeatherLogic.ClockWidgetItems unset =
                WeatherLogic.ClockWidgetItems.fromMask(-1);
        check("widget items unset = all on", unset.date && unset.alarm
                && unset.week && unset.warning && unset.news);
        WeatherLogic.ClockWidgetItems minimal =
                WeatherLogic.ClockWidgetItems.fromMask(0);
        check("widget items none on", !minimal.date && !minimal.alarm
                && !minimal.week && !minimal.warning && !minimal.news
                && !minimal.hasBar());
        WeatherLogic.ClockWidgetItems noDateWeek =
                new WeatherLogic.ClockWidgetItems(
                        false, true, false, true, true);
        WeatherLogic.ClockWidgetItems roundTrip =
                WeatherLogic.ClockWidgetItems.fromMask(
                        noDateWeek.toMask());
        check("widget items round trip", !roundTrip.date
                && roundTrip.alarm && !roundTrip.week
                && roundTrip.warning && roundTrip.news
                && roundTrip.hasBar());
        WeatherLogic.ClockWidgetItems unknownBits =
                WeatherLogic.ClockWidgetItems.fromMask(
                        WeatherLogic.ClockWidgetItems.ALL | 1024);
        check("widget items unknown bits ignored", unknownBits.date
                && unknownBits.news
                && unknownBits.toMask()
                        == WeatherLogic.ClockWidgetItems.ALL);
        check("widget bar news only",
                new WeatherLogic.ClockWidgetItems(
                        true, false, true, true, true).hasBar());
        check("widget bar alarm only",
                new WeatherLogic.ClockWidgetItems(
                        true, true, true, true, false).hasBar());

        System.out.println("WeatherLogicTest: " + passed + " passed, "
                + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
