package io.github.khys.soramoyou;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/** Pure disaster/map logic: JMA warning codes, tile math, distances
 * and labels. No Android types, so unit tests can cover it directly.
 *
 * Warning codes follow the R8 (2026-05-29) system: 大雨・土砂災害・
 * 高潮・氾濫 carry 警戒レベル names （レベル2注意報〜レベル5特別警報,
 * レベル4は危険警報）. The old warning JSON stopped updating on
 * 2026-05-28; the live feed is warning/data/r8/{office}.json. */
public final class DisasterLogic {
    private DisasterLogic() {}

    // ---------- warning codes ----------

    public static String warningName(String code) {
        if (code == null) return "";
        switch (code) {
            case "02": return "暴風雪警報";
            case "03": return "レベル3大雨警報";
            case "04": return "洪水警報";
            case "05": return "暴風警報";
            case "06": return "大雪警報";
            case "07": return "波浪警報";
            case "08": return "レベル3高潮警報";
            case "09": return "レベル3土砂災害警報";
            case "10": return "レベル2大雨注意報";
            case "12": return "大雪注意報";
            case "13": return "風雪注意報";
            case "14": return "雷注意報";
            case "15": return "強風注意報";
            case "16": return "波浪注意報";
            case "17": return "融雪注意報";
            case "18": return "洪水注意報";
            case "19": return "レベル2高潮注意報";
            case "20": return "濃霧注意報";
            case "21": return "乾燥注意報";
            case "22": return "なだれ注意報";
            case "23": return "低温注意報";
            case "24": return "霜注意報";
            case "25": return "着氷注意報";
            case "26": return "着雪注意報";
            case "27": return "その他の注意報";
            case "29": return "レベル2土砂災害注意報";
            case "32": return "暴風雪特別警報";
            case "33": return "レベル5大雨特別警報";
            case "35": return "暴風特別警報";
            case "36": return "大雪特別警報";
            case "37": return "波浪特別警報";
            case "38": return "レベル5高潮特別警報";
            case "39": return "レベル5土砂災害特別警報";
            case "43": return "レベル4大雨危険警報";
            case "48": return "レベル4高潮危険警報";
            case "49": return "レベル4土砂災害危険警報";
            default: return "警報・注意報（コード" + code + "）";
        }
    }

    /** 4 特別警報 / 3 危険警報 / 2 警報 / 1 注意報 / 0 unknown. */
    public static int warningSeverity(String code) {
        if (code == null) return 0;
        switch (code) {
            case "32": case "33": case "35": case "36":
            case "37": case "38": case "39":
                return 4;
            case "43": case "48": case "49":
                return 3;
            case "02": case "03": case "04": case "05":
            case "06": case "07": case "08": case "09":
                return 2;
            default:
                return warningName(code).startsWith("警報・注意報") ? 0 : 1;
        }
    }

    /** A kind entry counts as in effect only for 発表/継続. 解除 and
     * 発表警報・注意報はなし are explicitly not in effect; unknown
     * statuses are treated as not in effect rather than guessed. */
    public static boolean warningInEffect(String status) {
        return "発表".equals(status) || "継続".equals(status);
    }

    /** One-line summary for banners/widgets: highest severity first,
     * e.g. "レベル3大雨警報・雷注意報". Input is warning codes. */
    public static String warningSummary(List<String> codes) {
        if (codes == null || codes.isEmpty()) return "";
        List<String> sorted = new ArrayList<>(codes);
        sorted.sort((a, b) -> {
            int d = warningSeverity(b) - warningSeverity(a);
            return d != 0 ? d : a.compareTo(b);
        });
        StringBuilder sb = new StringBuilder();
        int shown = Math.min(2, sorted.size());
        for (int i = 0; i < shown; i++) {
            if (i > 0) sb.append("・");
            sb.append(warningName(sorted.get(i)));
        }
        if (sorted.size() > shown) {
            sb.append(" ほか").append(sorted.size() - shown).append("件");
        }
        return sb.toString();
    }

    public static int maxSeverity(List<String> codes) {
        int max = 0;
        if (codes != null) {
            for (String code : codes) {
                max = Math.max(max, warningSeverity(code));
            }
        }
        return max;
    }

    // ---------- area mapping ----------

    /** GSI reverse-geocoder municipality code (5 digits) to the JMA
     * class20 (市区町村） area code, e.g. 13101 -> 1310100. */
    public static String class20FromMuniCd(String muniCd) {
        if (muniCd == null) return null;
        String trimmed = muniCd.trim();
        if (!trimmed.matches("\\d{5}")) return null;
        return trimmed + "00";
    }

    private static final String[] PREFECTURES = {
            "北海道", "青森県", "岩手県", "宮城県", "秋田県", "山形県",
            "福島県", "茨城県", "栃木県", "群馬県", "埼玉県", "千葉県",
            "東京都", "神奈川県", "新潟県", "富山県", "石川県", "福井県",
            "山梨県", "長野県", "岐阜県", "静岡県", "愛知県", "三重県",
            "滋賀県", "京都府", "大阪府", "兵庫県", "奈良県", "和歌山県",
            "鳥取県", "島根県", "岡山県", "広島県", "山口県", "徳島県",
            "香川県", "愛媛県", "高知県", "福岡県", "佐賀県", "長崎県",
            "熊本県", "大分県", "宮崎県", "鹿児島県", "沖縄県"};

    public static String prefectureName(int jisCode) {
        return jisCode >= 1 && jisCode <= 47
                ? PREFECTURES[jisCode - 1] : "";
    }

    /** Prefecture (JIS 1-47) to JMA forecast office code. Hokkaido,
     * Kagoshima and Okinawa split into several offices; lat/lon picks
     * the nearest office centre there (fallback only — the primary
     * route is reverse-geocoding to a municipality). Returns null
     * when the prefecture is unknown. */
    public static String officeForPrefecture(int jis, double lat,
                                             double lon) {
        if (jis < 1 || jis > 47) return null;
        switch (jis) {
            case 1: // 北海道: nearest of the 8 offices
                return nearestOffice(lat, lon, new String[][]{
                        {"011000", "45.4", "141.7"},   // 宗谷
                        {"012000", "43.8", "142.4"},   // 上川・留萌
                        {"013000", "44.0", "144.3"},   // 網走・北見・紋別
                        {"014030", "42.9", "143.2"},   // 十勝
                        {"014100", "43.0", "144.4"},   // 釧路・根室
                        {"015000", "42.3", "141.6"},   // 胆振・日高
                        {"016000", "43.1", "141.3"},   // 石狩・空知・後志
                        {"017000", "41.8", "140.7"}}); // 渡島・檜山
            case 46: // 鹿児島県: 奄美 vs 本土
                return lat < 29.8 ? "460040" : "460100";
            case 47: // 沖縄県
                return nearestOffice(lat, lon, new String[][]{
                        {"471000", "26.2", "127.7"},   // 沖縄本島
                        {"472000", "25.8", "131.2"},   // 大東島
                        {"473000", "24.8", "125.3"},   // 宮古島
                        {"474000", "24.3", "124.2"}}); // 八重山
            default:
                return String.format(Locale.US, "%02d0000", jis);
        }
    }

    private static String nearestOffice(double lat, double lon,
                                        String[][] offices) {
        String best = null;
        double bestDist = Double.MAX_VALUE;
        for (String[] office : offices) {
            double d = haversineKm(lat, lon,
                    Double.parseDouble(office[1]),
                    Double.parseDouble(office[2]));
            if (d < bestDist) {
                bestDist = d;
                best = office[0];
            }
        }
        return best;
    }

    /** Find a prefecture name inside a place detail string such as
     * "東京都" or "山梨県 南アルプス市". Returns JIS code or 0. */
    public static int prefectureInText(String text) {
        if (text == null) return 0;
        for (int i = 0; i < PREFECTURES.length; i++) {
            if (text.contains(PREFECTURES[i])) return i + 1;
        }
        return 0;
    }

    // ---------- geo / tiles ----------

    public static double haversineKm(double lat1, double lon1,
                                     double lat2, double lon2) {
        double r = 6371.0;
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1))
                * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        return 2 * r * Math.asin(Math.min(1, Math.sqrt(a)));
    }

    /** Web-mercator world pixel coordinates at a fractional zoom
     * (tile size 256). */
    public static double worldX(double lon, double zoom) {
        return (lon + 180.0) / 360.0 * 256.0 * Math.pow(2, zoom);
    }

    public static double worldY(double lat, double zoom) {
        double clamped = Math.max(-85.0511, Math.min(85.0511, lat));
        double sin = Math.sin(Math.toRadians(clamped));
        return (0.5 - Math.log((1 + sin) / (1 - sin)) / (4 * Math.PI))
                * 256.0 * Math.pow(2, zoom);
    }

    public static double lonFromWorldX(double x, double zoom) {
        return x / (256.0 * Math.pow(2, zoom)) * 360.0 - 180.0;
    }

    public static double latFromWorldY(double y, double zoom) {
        double n = Math.PI
                - 2 * Math.PI * y / (256.0 * Math.pow(2, zoom));
        return Math.toDegrees(Math.atan(Math.sinh(n)));
    }

    /** Tile index containing a coordinate at an integer zoom. */
    public static int tileX(double lon, int zoom) {
        int max = (1 << zoom) - 1;
        int x = (int) Math.floor(worldX(lon, zoom) / 256.0);
        return Math.max(0, Math.min(max, x));
    }

    public static int tileY(double lat, int zoom) {
        int max = (1 << zoom) - 1;
        int y = (int) Math.floor(worldY(lat, zoom) / 256.0);
        return Math.max(0, Math.min(max, y));
    }

    /** Nowcast tiles exist only at even zooms 4/6/8/10; pick the
     * largest even zoom not above the map zoom (scaled up on draw). */
    public static int radarZoom(double mapZoom) {
        int z = (int) Math.floor(mapZoom);
        if (z % 2 != 0) z--;
        return Math.max(4, Math.min(10, z));
    }

    /** Ground metres per screen pixel at a latitude/zoom, for
     * drawing radius circles (typhoon probability/storm areas). */
    public static double metersPerPixel(double lat, double zoom) {
        return 156543.03392 * Math.cos(Math.toRadians(lat))
                / Math.pow(2, zoom);
    }

    // ---------- typhoon approach ----------

    /** JMA calls a typhoon 接近 when its centre is within 300 km.
     * Banner criterion: the analysis centre, or any forecast centre
     * within 72 hours, comes within 300 km of the place. Returns the
     * earliest advancedHours that qualifies, or -1. */
    public static int approachHours(double placeLat, double placeLon,
                                    List<double[]> centersLatLon,
                                    List<Integer> advancedHours) {
        int best = -1;
        for (int i = 0; i < centersLatLon.size(); i++) {
            int hours = i < advancedHours.size()
                    ? advancedHours.get(i) : 0;
            if (hours > 72) continue;
            double[] c = centersLatLon.get(i);
            if (haversineKm(placeLat, placeLon, c[0], c[1]) <= 300.0) {
                if (best < 0 || hours < best) best = hours;
            }
        }
        return best;
    }

    /** "2626" (year+serial) -> 26 （号）. Returns -1 when malformed. */
    public static int typhoonNumber(String typhoonNumber) {
        if (typhoonNumber == null
                || !typhoonNumber.matches("\\d{3,4}")) {
            return -1;
        }
        return Integer.parseInt(
                typhoonNumber.substring(typhoonNumber.length() - 2));
    }

    // ---------- quake / tsunami labels ----------

    /** JMA intensity "5-" -> "5弱", "5+" -> "5強". */
    public static String intensityLabel(String maxi) {
        if (maxi == null || maxi.isEmpty()) return "不明";
        return maxi.replace("-", "弱").replace("+", "強");
    }

    public static int intensityRank(String maxi) {
        if (maxi == null) return -1;
        switch (maxi) {
            case "1": return 1;
            case "2": return 2;
            case "3": return 3;
            case "4": return 4;
            case "5-": return 5;
            case "5+": return 6;
            case "6-": return 7;
            case "6+": return 8;
            case "7": return 9;
            default: return -1;
        }
    }

    /** Parse JMA coordinate "+37.8+139.3-10000/" into
     * {lat, lon, depthKm}; depth is NaN when absent. Null on junk. */
    public static double[] parseCoordinate(String cod) {
        if (cod == null) return null;
        String s = cod.trim();
        if (s.endsWith("/")) s = s.substring(0, s.length() - 1);
        // Split keeping signs: +37.8 +139.3 -10000
        List<Double> parts = new ArrayList<>();
        int i = 0;
        while (i < s.length()) {
            int j = i + 1;
            while (j < s.length() && s.charAt(j) != '+'
                    && s.charAt(j) != '-') {
                j++;
            }
            try {
                parts.add(Double.parseDouble(s.substring(i, j)));
            } catch (NumberFormatException e) {
                return null;
            }
            i = j;
        }
        if (parts.size() < 2) return null;
        double depthKm = parts.size() >= 3
                ? Math.abs(parts.get(2)) / 1000.0 : Double.NaN;
        return new double[]{parts.get(0), parts.get(1), depthKm};
    }

    // ---------- time labels ----------

    /** "2026-12-26T16:44:00+09:00" -> "12/26 16:44". */
    public static String dateTimeLabel(String iso) {
        if (iso == null || iso.length() < 16) return iso == null ? "" : iso;
        try {
            int month = Integer.parseInt(iso.substring(5, 7));
            int day = Integer.parseInt(iso.substring(8, 10));
            return month + "/" + day + " " + iso.substring(11, 16);
        } catch (NumberFormatException e) {
            return iso;
        }
    }

    /** Nowcast basetime/validtime are UTC "yyyyMMddHHmmss";
     * label in JST "HH:mm". */
    public static String nowcastTimeLabel(String utcStamp) {
        Calendar parsed = parseUtcStamp(utcStamp);
        if (parsed == null) return "";
        Calendar cal = Calendar.getInstance(
                TimeZone.getTimeZone("Asia/Tokyo"));
        cal.setTimeInMillis(parsed.getTimeInMillis());
        return String.format(Locale.JAPAN, "%d:%02d",
                cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE));
    }

    public static long nowcastMillis(String utcStamp) {
        Calendar cal = parseUtcStamp(utcStamp);
        return cal == null ? 0 : cal.getTimeInMillis();
    }

    private static Calendar parseUtcStamp(String stamp) {
        if (stamp == null || stamp.length() != 14) return null;
        try {
            Calendar cal = Calendar.getInstance(
                    TimeZone.getTimeZone("UTC"));
            cal.clear();
            cal.set(Integer.parseInt(stamp.substring(0, 4)),
                    Integer.parseInt(stamp.substring(4, 6)) - 1,
                    Integer.parseInt(stamp.substring(6, 8)),
                    Integer.parseInt(stamp.substring(8, 10)),
                    Integer.parseInt(stamp.substring(10, 12)),
                    Integer.parseInt(stamp.substring(12, 14)));
            return cal;
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
