package io.github.khys.soramoyou;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** JMA (気象庁） disaster data + GSI reverse geocoding.
 *
 * These are the JSON files the JMA website itself loads; there is no
 * published API spec, so every parser is defensive and callers must
 * distinguish "fetch failed" from "nothing issued" (an empty typhoon
 * array is a normal answer, a failed fetch is not).
 *
 * Warnings use the R8 feed (warning/data/r8/{office}.json): the old
 * warning/data/warning/ files stopped updating on 2026-05-28 when
 * the warning system changed. The R8 file is a list of per-hazard
 * reports that must be combined. */
public final class JmaData {
    private JmaData() {}

    private static final String BASE = "https://www.jma.go.jp/bosai/";
    private static final long WARNING_FRESH_MS = 25L * 60 * 1000;
    private static final long AREA_MAX_AGE_MS = 30L * 24 * 3600 * 1000;

    // ---------- models ----------

    public static final class WarningInfo {
        public String officeCode = "";
        public String officeName = "";
        public String areaName = "";      // 市区町村 or 一次細分区域
        public boolean byMunicipality;
        public final List<String> codes = new ArrayList<>();
        public String headline = "";
        public String reportDatetime = "";
        public long fetchedAt;
    }

    public static final class Quake {
        public String eid = "";
        public String originTime = "";
        public String reportTime = "";
        public String title = "";
        public String hypocenter = "";
        public String magnitude = "";
        public String maxIntensity = "";
        public String coordinate = "";
        public String detailJson = "";
    }

    public static final class QuakeDetail {
        public String headline = "";
        public String originTime = "";
        public String hypocenter = "";
        public String magnitude = "";
        public double depthKm = Double.NaN;
        public String maxIntensity = "";
        public String tsunamiText = "";
        public final List<String> prefLines = new ArrayList<>();
    }

    public static final class TsunamiInfo {
        public boolean active;
        public String title = "";
        public String hypocenter = "";
        public String reportTime = "";
        public String kindsSummary = "";
    }

    public static final class TyphoonPoint {
        public int advancedHours;
        public String validJst = "";
        public double lat;
        public double lon;
        public String pressure = "";
        public String windMs = "";
        public String gustMs = "";
        public String location = "";
        public String course = "";
        public String speedKmh = "";
        public String intensity = "";
        public String scale = "";
        public String categoryJp = "";
        public double probRadiusKm = Double.NaN;
        public double stormRadiusKm = Double.NaN;
        public double galeRadiusKm = Double.NaN;
    }

    public static final class Typhoon {
        public String id = "";
        public int number = -1;
        public String nameJp = "";
        public String categoryJp = "";
        public String issueJst = "";
        public final List<TyphoonPoint> points = new ArrayList<>();
        public final List<double[]> trackPre = new ArrayList<>();
        public final List<double[]> track = new ArrayList<>();

        public TyphoonPoint analysis() {
            for (TyphoonPoint p : points) {
                if (p.advancedHours == 0) return p;
            }
            return points.isEmpty() ? null : points.get(0);
        }
    }

    public static final class RadarFrame {
        public final String basetime;
        public final String validtime;

        RadarFrame(String basetime, String validtime) {
            this.basetime = basetime;
            this.validtime = validtime;
        }

        public long validMillis() {
            return DisasterLogic.nowcastMillis(validtime);
        }
    }

    /** Result of resolving a place to JMA areas. */
    static final class AreaRef {
        String officeCode;
        String officeName = "";
        String class10Code;
        String class10Name = "";
        String class20Code;
        String class20Name = "";
    }

    // ---------- cache helpers ----------

    private static SharedPreferences prefs(Context ctx) {
        return WeatherData.prefs(ctx);
    }

    private static void cachePut(Context ctx, String key, String json) {
        prefs(ctx).edit().putString(key, json)
                .putLong(key + ":at", System.currentTimeMillis()).apply();
    }

    private static String cacheGet(Context ctx, String key) {
        return prefs(ctx).getString(key, null);
    }

    private static long cacheAt(Context ctx, String key) {
        return prefs(ctx).getLong(key + ":at", 0);
    }

    // ---------- reverse geocoding (GSI) ----------

    public static final class ReverseResult {
        public String muniCd = "";
        public String townName = "";
        public String municipalityName = "";
        public String prefectureName = "";
    }

    /** Blocking. GSI reverse geocoder returns muniCd + town name;
     * municipality/prefecture names come from area.json / JIS table.
     * Results are cached per rounded coordinate. */
    public static ReverseResult reverseGeocode(Context ctx, double lat,
                                               double lon)
            throws Exception {
        String key = String.format(Locale.US, "revgeo:%.3f,%.3f",
                lat, lon);
        String cached = cacheGet(ctx, key);
        JSONObject root;
        if (cached != null) {
            root = new JSONObject(cached);
        } else {
            String url = "https://mreversegeocoder.gsi.go.jp"
                    + "/reverse-geocoder/LonLatToAddress?lat="
                    + String.format(Locale.US, "%.6f", lat)
                    + "&lon=" + String.format(Locale.US, "%.6f", lon);
            String json = WeatherData.httpGet(url);
            root = new JSONObject(json);
            cachePut(ctx, key, json);
        }
        ReverseResult result = new ReverseResult();
        JSONObject results = root.optJSONObject("results");
        if (results != null) {
            result.muniCd = results.optString("muniCd", "");
            result.townName = results.optString("lv01Nm", "");
        }
        if (result.muniCd.length() >= 2) {
            try {
                result.prefectureName = DisasterLogic.prefectureName(
                        Integer.parseInt(result.muniCd.substring(0, 2)));
            } catch (NumberFormatException ignored) {
            }
        }
        String class20 = DisasterLogic.class20FromMuniCd(result.muniCd);
        if (class20 != null) {
            try {
                AreaRef ref = areaRefForClass20(ctx, class20);
                if (ref != null) {
                    result.municipalityName = ref.class20Name;
                }
            } catch (Exception ignored) {
                // Name is a candidate only; town name still usable.
            }
        }
        return result;
    }

    // ---------- area.json ----------

    private static Map<String, JSONObject> areaTableCache;

    private static synchronized Map<String, JSONObject> areaTable(
            Context ctx) throws Exception {
        if (areaTableCache != null) return areaTableCache;
        File file = new File(ctx.getFilesDir(), "jma-area.json");
        String json = null;
        if (file.exists()
                && System.currentTimeMillis() - file.lastModified()
                        < AREA_MAX_AGE_MS) {
            json = readFile(file);
        }
        if (json == null) {
            try {
                json = WeatherData.httpGet(
                        BASE + "common/const/area.json");
                writeFile(file, json);
            } catch (Exception e) {
                if (file.exists()) {
                    json = readFile(file); // stale beats nothing
                } else {
                    throw e;
                }
            }
        }
        JSONObject root = new JSONObject(json);
        Map<String, JSONObject> table = new HashMap<>();
        for (String level : new String[]{"offices", "class10s",
                "class15s", "class20s"}) {
            JSONObject areas = root.optJSONObject(level);
            if (areas == null) continue;
            JSONArray names = areas.names();
            if (names == null) continue;
            for (int i = 0; i < names.length(); i++) {
                String code = names.getString(i);
                JSONObject area = areas.getJSONObject(code);
                // Tag the level; codes overlap between levels.
                area.put("_level", level);
                table.put(level + ":" + code, area);
            }
        }
        areaTableCache = table;
        return table;
    }

    private static String readFile(File file) throws Exception {
        try (FileInputStream in = new FileInputStream(file)) {
            byte[] buf = new byte[(int) file.length()];
            int read = 0;
            while (read < buf.length) {
                int n = in.read(buf, read, buf.length - read);
                if (n < 0) break;
                read += n;
            }
            return new String(buf, 0, read, StandardCharsets.UTF_8);
        }
    }

    private static void writeFile(File file, String content) {
        try (FileOutputStream out = new FileOutputStream(file)) {
            out.write(content.getBytes(StandardCharsets.UTF_8));
        } catch (Exception ignored) {
            // Cache is best-effort.
        }
    }

    /** Walk class20 -> ... -> office using parent links. */
    static AreaRef areaRefForClass20(Context ctx, String class20Code)
            throws Exception {
        Map<String, JSONObject> table = areaTable(ctx);
        JSONObject node = table.get("class20s:" + class20Code);
        if (node == null) return null;
        AreaRef ref = new AreaRef();
        ref.class20Code = class20Code;
        ref.class20Name = node.optString("name", "");
        String code = class20Code;
        String[] levels = {"class15s", "class10s", "offices"};
        for (int depth = 0; depth < 6; depth++) {
            String parent = node.optString("parent", "");
            if (parent.isEmpty()) break;
            JSONObject parentNode = null;
            String parentLevel = null;
            for (String level : levels) {
                parentNode = table.get(level + ":" + parent);
                if (parentNode != null) {
                    parentLevel = level;
                    break;
                }
            }
            if (parentNode == null) break;
            if ("class10s".equals(parentLevel)
                    && ref.class10Code == null) {
                ref.class10Code = parent;
                ref.class10Name = parentNode.optString("name", "");
            }
            if ("offices".equals(parentLevel)) {
                ref.officeCode = parent;
                ref.officeName = parentNode.optString("name", "");
                break;
            }
            code = parent;
            node = parentNode;
        }
        return ref.officeCode == null ? null : ref;
    }

    /** Resolve a place: reverse-geocode to municipality when
     * possible, else fall back to the prefecture in its detail.
     * Returns null when neither works (caller says so honestly). */
    static AreaRef resolveArea(Context ctx, WeatherLogic.Place place) {
        try {
            ReverseResult rev = reverseGeocode(ctx, place.lat, place.lon);
            String class20 =
                    DisasterLogic.class20FromMuniCd(rev.muniCd);
            if (class20 != null) {
                AreaRef ref = areaRefForClass20(ctx, class20);
                if (ref != null) return ref;
            }
        } catch (Exception e) {
            ReportLog.log(ctx, "reverse geocode failed: "
                    + e.getClass().getSimpleName());
        }
        int jis = DisasterLogic.prefectureInText(place.detail);
        if (jis == 0) {
            jis = DisasterLogic.prefectureInText(place.name);
        }
        String office = DisasterLogic.officeForPrefecture(
                jis, place.lat, place.lon);
        if (office == null) return null;
        AreaRef ref = new AreaRef();
        ref.officeCode = office;
        ref.officeName = DisasterLogic.prefectureName(jis);
        return ref;
    }

    // ---------- warnings ----------

    /** Blocking. Fetches (or reuses a fresh cache of) the R8 warning
     * file for the place's office and extracts its area. Throws on
     * fetch/parse failure and when the place cannot be mapped. */
    public static WarningInfo fetchWarnings(Context ctx,
                                            WeatherLogic.Place place)
            throws Exception {
        AreaRef ref = resolveArea(ctx, place);
        if (ref == null) {
            throw new IllegalStateException("area unmapped");
        }
        String key = "jma-warning:" + ref.officeCode;
        String json = cacheGet(ctx, key);
        long at = cacheAt(ctx, key);
        if (json == null
                || System.currentTimeMillis() - at >= WARNING_FRESH_MS) {
            try {
                json = WeatherData.httpGet(BASE + "warning/data/r8/"
                        + ref.officeCode + ".json");
                cachePut(ctx, key, json);
                at = System.currentTimeMillis();
            } catch (Exception e) {
                if (json == null) throw e;
                // Stale cache: still show it, fetchedAt says how old.
                ReportLog.log(ctx, "warning fetch failed, using cache: "
                        + e.getClass().getSimpleName());
            }
        }
        WarningInfo info = parseWarnings(json, ref);
        info.fetchedAt = at;
        return info;
    }

    static WarningInfo parseWarnings(String json, AreaRef ref)
            throws Exception {
        JSONArray reports = new JSONArray(json);
        WarningInfo info = new WarningInfo();
        info.officeCode = ref.officeCode;
        info.officeName = ref.officeName;
        info.byMunicipality = ref.class20Code != null;
        info.areaName = info.byMunicipality
                ? ref.class20Name
                : (ref.officeName.isEmpty()
                        ? "この区域" : ref.officeName + "内");

        // code -> [status, reportDatetime, headline]
        Map<String, String[]> byCode = new LinkedHashMap<>();
        String latestReport = "";
        for (int i = 0; i < reports.length(); i++) {
            JSONObject report = reports.getJSONObject(i);
            String reportTime = report.optString("reportDatetime", "");
            if (reportTime.compareTo(latestReport) > 0) {
                latestReport = reportTime;
            }
            JSONObject warning = report.optJSONObject("warning");
            if (warning == null) continue;
            List<JSONObject> items = new ArrayList<>();
            if (ref.class20Code != null) {
                JSONObject item = findItem(
                        warning.optJSONArray("class20Items"),
                        ref.class20Code);
                if (item == null && ref.class10Code != null) {
                    item = findItem(warning.optJSONArray("class10Items"),
                            ref.class10Code);
                    if (item != null) {
                        info.byMunicipality = false;
                        info.areaName = ref.class10Name;
                    }
                }
                if (item != null) items.add(item);
            } else {
                JSONArray class10 = warning.optJSONArray("class10Items");
                if (class10 != null) {
                    for (int j = 0; j < class10.length(); j++) {
                        items.add(class10.getJSONObject(j));
                    }
                }
            }
            for (JSONObject item : items) {
                JSONArray kinds = item.optJSONArray("kinds");
                if (kinds == null) continue;
                for (int j = 0; j < kinds.length(); j++) {
                    JSONObject kind = kinds.getJSONObject(j);
                    String code = kind.optString("code", "");
                    if (code.isEmpty()) continue;
                    String[] prev = byCode.get(code);
                    if (prev == null
                            || reportTime.compareTo(prev[1]) >= 0) {
                        byCode.put(code, new String[]{
                                kind.optString("status", ""),
                                reportTime,
                                report.optString("headlineText", "")});
                    }
                }
            }
        }
        String headline = "";
        String headlineTime = "";
        for (Map.Entry<String, String[]> e : byCode.entrySet()) {
            if (!DisasterLogic.warningInEffect(e.getValue()[0])) {
                continue;
            }
            info.codes.add(e.getKey());
            if (e.getValue()[1].compareTo(headlineTime) >= 0
                    && !e.getValue()[2].isEmpty()) {
                headlineTime = e.getValue()[1];
                headline = e.getValue()[2];
            }
        }
        info.codes.sort((a, b) -> {
            int d = DisasterLogic.warningSeverity(b)
                    - DisasterLogic.warningSeverity(a);
            return d != 0 ? d : a.compareTo(b);
        });
        info.headline = headline;
        info.reportDatetime = headlineTime.isEmpty()
                ? latestReport : headlineTime;
        return info;
    }

    private static JSONObject findItem(JSONArray items, String areaCode) {
        if (items == null) return null;
        for (int i = 0; i < items.length(); i++) {
            JSONObject item = items.optJSONObject(i);
            if (item != null
                    && areaCode.equals(item.optString("areaCode", ""))) {
                return item;
            }
        }
        return null;
    }

    /** Widget/banner line, or null when no warning is in effect or
     * the data could not be obtained (never fakes "no warning"). */
    public static String warningLine(Context ctx,
                                     WeatherLogic.Place place) {
        try {
            WarningInfo info = fetchWarnings(ctx, place);
            if (info.codes.isEmpty()) return null;
            return DisasterLogic.warningSummary(info.codes)
                    + "（" + info.areaName + "）";
        } catch (Exception e) {
            ReportLog.log(ctx, "warning line failed: "
                    + e.getClass().getSimpleName());
            return null;
        }
    }

    // ---------- earthquakes / tsunami ----------

    public static List<Quake> fetchQuakes(Context ctx) throws Exception {
        String json = WeatherData.httpGet(BASE + "quake/data/list.json");
        cachePut(ctx, "jma-quakes", json);
        return parseQuakes(json);
    }

    public static List<Quake> cachedQuakes(Context ctx) {
        String json = cacheGet(ctx, "jma-quakes");
        if (json == null) return null;
        try {
            return parseQuakes(json);
        } catch (Exception e) {
            return null;
        }
    }

    public static long quakesCachedAt(Context ctx) {
        return cacheAt(ctx, "jma-quakes");
    }

    static List<Quake> parseQuakes(String json) throws Exception {
        JSONArray list = new JSONArray(json);
        Map<String, Quake> byEvent = new LinkedHashMap<>();
        for (int i = 0; i < list.length(); i++) {
            JSONObject item = list.getJSONObject(i);
            Quake q = new Quake();
            q.eid = item.optString("eid", "");
            q.originTime = item.optString("at", "");
            q.reportTime = item.optString("rdt", "");
            q.title = item.optString("ttl", "");
            q.hypocenter = item.optString("anm", "");
            q.magnitude = item.optString("mag", "");
            q.maxIntensity = item.optString("maxi", "");
            q.coordinate = item.optString("cod", "");
            q.detailJson = item.optString("json", "");
            if (q.eid.isEmpty()) continue;
            Quake prev = byEvent.get(q.eid);
            if (prev == null || quakeScore(q) > quakeScore(prev)) {
                byEvent.put(q.eid, q);
            }
        }
        List<Quake> out = new ArrayList<>(byEvent.values());
        out.sort((a, b) -> b.originTime.compareTo(a.originTime));
        return out.size() > 30 ? out.subList(0, 30) : out;
    }

    private static int quakeScore(Quake q) {
        int score = 0;
        if (!q.hypocenter.isEmpty()) score += 2;
        if (!q.maxIntensity.isEmpty()) score += 2;
        if (q.title.contains("震源・震度")) score += 1;
        return score;
    }

    public static QuakeDetail fetchQuakeDetail(Quake quake)
            throws Exception {
        String json = WeatherData.httpGet(
                BASE + "quake/data/" + quake.detailJson);
        return parseQuakeDetail(json);
    }

    static QuakeDetail parseQuakeDetail(String json) throws Exception {
        JSONObject root = new JSONObject(json);
        QuakeDetail detail = new QuakeDetail();
        JSONObject head = root.optJSONObject("Head");
        if (head != null) {
            JSONObject headline = head.optJSONObject("Headline");
            if (headline != null) {
                detail.headline = headline.optString("Text", "");
            }
        }
        JSONObject body = root.optJSONObject("Body");
        if (body == null) return detail;
        JSONObject earthquake = body.optJSONObject("Earthquake");
        if (earthquake != null) {
            detail.originTime = earthquake.optString("OriginTime", "");
            detail.magnitude = earthquake.optString("Magnitude", "");
            JSONObject hypo = earthquake.optJSONObject("Hypocenter");
            if (hypo != null) {
                JSONObject area = hypo.optJSONObject("Area");
                if (area != null) {
                    detail.hypocenter = area.optString("Name", "");
                    double[] cod = DisasterLogic.parseCoordinate(
                            area.optString("Coordinate", ""));
                    if (cod != null) detail.depthKm = cod[2];
                }
            }
        }
        JSONObject intensity = body.optJSONObject("Intensity");
        if (intensity != null) {
            JSONObject observation =
                    intensity.optJSONObject("Observation");
            if (observation != null) {
                detail.maxIntensity =
                        observation.optString("MaxInt", "");
                JSONArray prefs = observation.optJSONArray("Pref");
                if (prefs != null) {
                    for (int i = 0; i < prefs.length(); i++) {
                        detail.prefLines.add(prefLine(
                                prefs.getJSONObject(i)));
                    }
                }
            }
        }
        JSONObject comments = body.optJSONObject("Comments");
        if (comments != null) {
            JSONObject forecast =
                    comments.optJSONObject("ForecastComment");
            if (forecast != null) {
                detail.tsunamiText = forecast.optString("Text", "");
            }
        }
        return detail;
    }

    private static String prefLine(JSONObject pref) throws Exception {
        StringBuilder sb = new StringBuilder(pref.optString("Name", ""));
        String maxInt = pref.optString("MaxInt", "");
        if (!maxInt.isEmpty()) {
            sb.append("（最大震度")
                    .append(DisasterLogic.intensityLabel(maxInt))
                    .append("）");
        }
        // Cities grouped by intensity, strongest first.
        Map<String, List<String>> byIntensity = new LinkedHashMap<>();
        JSONArray areas = pref.optJSONArray("Area");
        if (areas != null) {
            for (int i = 0; i < areas.length(); i++) {
                JSONArray cities =
                        areas.getJSONObject(i).optJSONArray("City");
                if (cities == null) continue;
                for (int j = 0; j < cities.length(); j++) {
                    JSONObject city = cities.getJSONObject(j);
                    String cityInt = city.optString("MaxInt", "");
                    String name = city.optString("Name", "");
                    if (cityInt.isEmpty() || name.isEmpty()) continue;
                    byIntensity.computeIfAbsent(cityInt,
                            k -> new ArrayList<>()).add(name);
                }
            }
        }
        List<String> intensities = new ArrayList<>(byIntensity.keySet());
        intensities.sort((a, b) -> DisasterLogic.intensityRank(b)
                - DisasterLogic.intensityRank(a));
        for (String cityInt : intensities) {
            List<String> names = byIntensity.get(cityInt);
            sb.append("\n　震度")
                    .append(DisasterLogic.intensityLabel(cityInt))
                    .append("：");
            int shown = Math.min(8, names.size());
            for (int i = 0; i < shown; i++) {
                if (i > 0) sb.append("、");
                sb.append(names.get(i));
            }
            if (names.size() > shown) {
                sb.append(" ほか").append(names.size() - shown)
                        .append("市区町村");
            }
        }
        return sb.toString();
    }

    public static TsunamiInfo fetchTsunami(Context ctx) throws Exception {
        String json = WeatherData.httpGet(
                BASE + "tsunami/data/list.json");
        cachePut(ctx, "jma-tsunami", json);
        return parseTsunami(json, System.currentTimeMillis());
    }

    public static TsunamiInfo cachedTsunami(Context ctx) {
        String json = cacheGet(ctx, "jma-tsunami");
        if (json == null) return null;
        try {
            return parseTsunami(json, System.currentTimeMillis());
        } catch (Exception e) {
            return null;
        }
    }

    static TsunamiInfo parseTsunami(String json, long nowMillis)
            throws Exception {
        JSONArray list = new JSONArray(json);
        TsunamiInfo info = new TsunamiInfo();
        if (list.length() == 0) return info;
        JSONObject latest = list.getJSONObject(0);
        info.title = latest.optString("ttl", "");
        info.hypocenter = latest.optString("anm", "");
        info.reportTime = latest.optString("rdt", "");
        List<String> kinds = new ArrayList<>();
        JSONArray kindArr = latest.optJSONArray("kind");
        if (kindArr != null) {
            for (int i = 0; i < kindArr.length(); i++) {
                String kind = kindArr.getJSONObject(i)
                        .optString("kind", "");
                if (!kind.isEmpty() && !kinds.contains(kind)) {
                    kinds.add(kind);
                }
            }
        }
        info.kindsSummary = String.join("、", kinds);
        long ageMs = nowMillis - parseIsoMillis(info.reportTime);
        info.active = "発表".equals(latest.optString("ift", ""))
                && !info.title.contains("解除")
                && !info.kindsSummary.contains("解除")
                && ageMs >= 0 && ageMs < 12L * 3600 * 1000;
        return info;
    }

    static long parseIsoMillis(String iso) {
        if (iso == null || iso.length() < 19) return 0;
        try {
            java.util.Calendar cal = java.util.Calendar.getInstance(
                    java.util.TimeZone.getTimeZone("Asia/Tokyo"));
            cal.clear();
            cal.set(Integer.parseInt(iso.substring(0, 4)),
                    Integer.parseInt(iso.substring(5, 7)) - 1,
                    Integer.parseInt(iso.substring(8, 10)),
                    Integer.parseInt(iso.substring(11, 13)),
                    Integer.parseInt(iso.substring(14, 16)),
                    Integer.parseInt(iso.substring(17, 19)));
            return cal.getTimeInMillis();
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    // ---------- typhoons ----------

    /** Blocking. Empty list is the normal "no typhoon" answer;
     * fetch failures throw. */
    public static List<Typhoon> fetchTyphoons(Context ctx)
            throws Exception {
        String json = WeatherData.httpGet(
                BASE + "typhoon/data/targetTc.json");
        cachePut(ctx, "jma-typhoon-list", json);
        JSONArray list = new JSONArray(json);
        List<Typhoon> out = new ArrayList<>();
        for (int i = 0; i < list.length(); i++) {
            JSONObject item = list.getJSONObject(i);
            String id = item.optString("tropicalCyclone", "");
            if (id.isEmpty()) continue;
            String specs = WeatherData.httpGet(BASE + "typhoon/data/"
                    + id + "/specifications.json");
            String forecast = WeatherData.httpGet(BASE + "typhoon/data/"
                    + id + "/forecast.json");
            cachePut(ctx, "jma-typhoon:" + id, specs);
            cachePut(ctx, "jma-typhoon-fc:" + id, forecast);
            out.add(parseTyphoon(id, specs, forecast));
        }
        return out;
    }

    public static List<Typhoon> cachedTyphoons(Context ctx) {
        String json = cacheGet(ctx, "jma-typhoon-list");
        if (json == null) return null;
        try {
            JSONArray list = new JSONArray(json);
            List<Typhoon> out = new ArrayList<>();
            for (int i = 0; i < list.length(); i++) {
                String id = list.getJSONObject(i)
                        .optString("tropicalCyclone", "");
                String specs = cacheGet(ctx, "jma-typhoon:" + id);
                String forecast = cacheGet(ctx, "jma-typhoon-fc:" + id);
                if (specs != null && forecast != null) {
                    out.add(parseTyphoon(id, specs, forecast));
                }
            }
            return out;
        } catch (Exception e) {
            return null;
        }
    }

    public static long typhoonsCachedAt(Context ctx) {
        return cacheAt(ctx, "jma-typhoon-list");
    }

    static Typhoon parseTyphoon(String id, String specsJson,
                                String forecastJson) throws Exception {
        Typhoon typhoon = new Typhoon();
        typhoon.id = id;
        JSONArray specs = new JSONArray(specsJson);
        for (int i = 0; i < specs.length(); i++) {
            JSONObject part = specs.getJSONObject(i);
            Object partObj = part.opt("part");
            if ("title".equals(partObj)) {
                typhoon.number = DisasterLogic.typhoonNumber(
                        part.optString("typhoonNumber", ""));
                JSONObject name = part.optJSONObject("name");
                if (name != null) typhoon.nameJp = name.optString("jp", "");
                JSONObject issue = part.optJSONObject("issue");
                if (issue != null) {
                    typhoon.issueJst = issue.optString("JST", "");
                }
                JSONObject category = part.optJSONObject("category");
                if (category != null) {
                    typhoon.categoryJp = category.optString("jp", "");
                }
                continue;
            }
            TyphoonPoint point = new TyphoonPoint();
            point.advancedHours = part.optInt("advancedHours", 0);
            JSONObject valid = part.optJSONObject("validtime");
            if (valid != null) point.validJst = valid.optString("JST", "");
            JSONObject position = part.optJSONObject("position");
            if (position != null) {
                JSONArray deg = position.optJSONArray("deg");
                if (deg != null && deg.length() >= 2) {
                    point.lat = deg.optDouble(0);
                    point.lon = deg.optDouble(1);
                }
            }
            point.pressure = part.optString("pressure", "");
            JSONObject wind = part.optJSONObject("maximumWind");
            if (wind != null) {
                JSONObject sustained = wind.optJSONObject("sustained");
                if (sustained != null) {
                    point.windMs = sustained.optString("m/s", "");
                }
                JSONObject gust = wind.optJSONObject("gust");
                if (gust != null) {
                    point.gustMs = gust.optString("m/s", "");
                }
            }
            point.location = part.optString("location", "");
            point.course = part.optString("course", "");
            JSONObject speed = part.optJSONObject("speed");
            if (speed != null) {
                point.speedKmh = speed.optString("km/h", "");
                if (point.speedKmh.isEmpty()) {
                    JSONObject note = speed.optJSONObject("note");
                    if (note != null) {
                        point.speedKmh = note.optString("jp", "");
                    }
                }
            }
            point.intensity = part.optString("intensity", "");
            point.scale = part.optString("scale", "");
            JSONObject category = part.optJSONObject("category");
            if (category != null) {
                point.categoryJp = category.optString("jp", "");
            }
            JSONObject prob = part.optJSONObject("probabilityCircleRadius");
            if (prob != null) point.probRadiusKm = prob.optDouble("km",
                    Double.NaN);
            point.stormRadiusKm = maxRangeKm(
                    part.optJSONArray("stormWarning"));
            point.galeRadiusKm = maxRangeKm(
                    part.optJSONArray("galeWarning"));
            typhoon.points.add(point);
        }
        // forecast.json: track + circle radii in metres.
        JSONArray forecast = new JSONArray(forecastJson);
        for (int i = 0; i < forecast.length(); i++) {
            JSONObject part = forecast.getJSONObject(i);
            if ("title".equals(part.opt("part"))) continue;
            int hours = part.optInt("advancedHours", -1);
            JSONObject track = part.optJSONObject("track");
            if (track != null) {
                addTrack(track.optJSONArray("preTyphoon"),
                        typhoon.trackPre);
                addTrack(track.optJSONArray("typhoon"), typhoon.track);
            }
            for (TyphoonPoint point : typhoon.points) {
                if (point.advancedHours != hours) continue;
                JSONObject prob = part.optJSONObject("probabilityCircle");
                if (prob != null && Double.isNaN(point.probRadiusKm)) {
                    point.probRadiusKm =
                            prob.optDouble("radius", Double.NaN) / 1000.0;
                }
                JSONObject gale = part.optJSONObject("galeWarningArea");
                if (gale != null && Double.isNaN(point.galeRadiusKm)) {
                    point.galeRadiusKm =
                            gale.optDouble("radius", Double.NaN) / 1000.0;
                }
            }
        }
        typhoon.points.sort(Comparator.comparingInt(
                p -> p.advancedHours));
        return typhoon;
    }

    private static double maxRangeKm(JSONArray areas) {
        if (areas == null) return Double.NaN;
        double max = Double.NaN;
        for (int i = 0; i < areas.length(); i++) {
            JSONObject range = areas.optJSONObject(i) == null ? null
                    : areas.optJSONObject(i).optJSONObject("range");
            if (range != null) {
                double km = range.optDouble("km", Double.NaN);
                if (!Double.isNaN(km)
                        && (Double.isNaN(max) || km > max)) {
                    max = km;
                }
            }
        }
        return max;
    }

    private static void addTrack(JSONArray points, List<double[]> out) {
        if (points == null) return;
        for (int i = 0; i < points.length(); i++) {
            JSONArray p = points.optJSONArray(i);
            if (p != null && p.length() >= 2) {
                out.add(new double[]{p.optDouble(0), p.optDouble(1)});
            }
        }
    }

    // ---------- nowcast radar times ----------

    /** Blocking. Merges N1 (analysis, past) and N2 (forecast)
     * frames into ascending validtime order, ±65 minutes. */
    public static List<RadarFrame> fetchRadarFrames() throws Exception {
        String n1 = WeatherData.httpGet(
                BASE + "jmatile/data/nowc/targetTimes_N1.json");
        String n2 = WeatherData.httpGet(
                BASE + "jmatile/data/nowc/targetTimes_N2.json");
        return parseRadarFrames(n1, n2, System.currentTimeMillis());
    }

    static List<RadarFrame> parseRadarFrames(String n1Json, String n2Json,
                                             long nowMillis)
            throws Exception {
        Map<String, RadarFrame> byValid = new LinkedHashMap<>();
        // Analysis first, forecast overwrites only future frames.
        addFrames(byValid, n1Json);
        JSONArray forecast = new JSONArray(n2Json);
        for (int i = 0; i < forecast.length(); i++) {
            JSONObject item = forecast.getJSONObject(i);
            String valid = item.optString("validtime", "");
            if (DisasterLogic.nowcastMillis(valid) > nowMillis
                    || !byValid.containsKey(valid)) {
                byValid.put(valid, new RadarFrame(
                        item.optString("basetime", ""), valid));
            }
        }
        List<RadarFrame> out = new ArrayList<>();
        for (RadarFrame frame : byValid.values()) {
            long diff = frame.validMillis() - nowMillis;
            if (diff >= -65L * 60 * 1000 && diff <= 65L * 60 * 1000) {
                out.add(frame);
            }
        }
        out.sort((a, b) -> a.validtime.compareTo(b.validtime));
        return out;
    }

    private static void addFrames(Map<String, RadarFrame> byValid,
                                  String json) throws Exception {
        JSONArray list = new JSONArray(json);
        for (int i = 0; i < list.length(); i++) {
            JSONObject item = list.getJSONObject(i);
            String valid = item.optString("validtime", "");
            if (!valid.isEmpty()) {
                byValid.put(valid, new RadarFrame(
                        item.optString("basetime", ""), valid));
            }
        }
    }

    public static String radarTileUrl(RadarFrame frame, int z, int x,
                                      int y) {
        return BASE + "jmatile/data/nowc/" + frame.basetime + "/none/"
                + frame.validtime + "/surf/hrpns/" + z + "/" + x + "/"
                + y + ".png";
    }

    public static String baseTileUrl(int z, int x, int y) {
        return "https://cyberjapandata.gsi.go.jp/xyz/pale/" + z + "/"
                + x + "/" + y + ".png";
    }

    static List<String> sortedCopy(List<String> in) {
        List<String> out = new ArrayList<>(in);
        Collections.sort(out);
        return out;
    }
}
