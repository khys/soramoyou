package io.github.khys.soramoyou;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Plain-main unit tests for DisasterLogic (no JUnit, run by script). */
public final class DisasterLogicTest {
    private static int passed;
    private static int failed;

    private DisasterLogicTest() {
    }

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
                expected == null ? actual == null
                        : expected.equals(actual));
    }

    public static void main(String[] args) {
        warningCodes();
        areaMapping();
        geoMath();
        typhoon();
        quakeFormatting();
        System.out.println("DisasterLogicTest: " + passed + " passed, "
                + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    private static void warningCodes() {
        eq("special warning name", "レベル5大雨特別警報",
                DisasterLogic.warningName("33"));
        eq("danger warning name", "レベル4土砂災害危険警報",
                DisasterLogic.warningName("49"));
        eq("warning name", "レベル3大雨警報",
                DisasterLogic.warningName("03"));
        eq("advisory name", "雷注意報",
                DisasterLogic.warningName("14"));
        eq("unknown code name", "警報・注意報（コード99）",
                DisasterLogic.warningName("99"));
        check("severity order", DisasterLogic.warningSeverity("33")
                > DisasterLogic.warningSeverity("43")
                && DisasterLogic.warningSeverity("43")
                > DisasterLogic.warningSeverity("03")
                && DisasterLogic.warningSeverity("03")
                > DisasterLogic.warningSeverity("14")
                && DisasterLogic.warningSeverity("14")
                > DisasterLogic.warningSeverity("99"));
        check("発表 is in effect",
                DisasterLogic.warningInEffect("発表"));
        check("継続 is in effect",
                DisasterLogic.warningInEffect("継続"));
        check("解除 is not in effect",
                !DisasterLogic.warningInEffect("解除"));
        check("なし is not in effect",
                !DisasterLogic.warningInEffect("発表警報・注意報はなし"));
        check("unknown status is not in effect",
                !DisasterLogic.warningInEffect("不明"));
        List<String> codes = Arrays.asList("14", "03", "15");
        eq("summary sorted by severity", "レベル3大雨警報・雷注意報 ほか1件",
                DisasterLogic.warningSummary(codes));
        eq("summary single", "雷注意報",
                DisasterLogic.warningSummary(
                        Collections.singletonList("14")));
        eq("summary empty", "", DisasterLogic.warningSummary(
                Collections.<String>emptyList()));
        check("max severity", DisasterLogic.maxSeverity(codes) == 2);
        check("max severity empty",
                DisasterLogic.maxSeverity(
                        Collections.<String>emptyList()) == 0);
    }

    private static void areaMapping() {
        eq("muniCd to class20", "1310100",
                DisasterLogic.class20FromMuniCd("13101"));
        eq("muniCd short rejected", null,
                DisasterLogic.class20FromMuniCd("1310"));
        eq("muniCd non-numeric rejected", null,
                DisasterLogic.class20FromMuniCd("abcde"));
        eq("muniCd null rejected", null,
                DisasterLogic.class20FromMuniCd(null));
        eq("Tokyo office", "130000",
                DisasterLogic.officeForPrefecture(13, 35.68, 139.69));
        eq("Osaka office", "270000",
                DisasterLogic.officeForPrefecture(27, 34.69, 135.50));
        eq("Hokkaido Sapporo office", "016000",
                DisasterLogic.officeForPrefecture(1, 43.06, 141.35));
        eq("Hokkaido Hakodate office", "017000",
                DisasterLogic.officeForPrefecture(1, 41.77, 140.73));
        eq("Kagoshima mainland office", "460100",
                DisasterLogic.officeForPrefecture(46, 31.59, 130.56));
        eq("Kagoshima Amami office", "460040",
                DisasterLogic.officeForPrefecture(46, 28.28, 129.36));
        eq("Okinawa main office", "471000",
                DisasterLogic.officeForPrefecture(47, 26.21, 127.68));
        eq("Okinawa Miyako office", "473000",
                DisasterLogic.officeForPrefecture(47, 24.80, 125.28));
        eq("unknown prefecture", null,
                DisasterLogic.officeForPrefecture(0, 35.0, 139.0));
        check("prefecture in text",
                DisasterLogic.prefectureInText("神奈川県横浜市") == 14);
        check("prefecture in text none",
                DisasterLogic.prefectureInText("横浜市") == 0);
        eq("prefecture name by jis", "東京都",
                DisasterLogic.prefectureName(13));
        eq("prefecture name invalid", "",
                DisasterLogic.prefectureName(99));
    }

    private static void geoMath() {
        double tokyoOsaka = DisasterLogic.haversineKm(
                35.68, 139.69, 34.69, 135.50);
        check("Tokyo-Osaka ~400km: " + tokyoOsaka,
                tokyoOsaka > 380 && tokyoOsaka < 420);
        check("same point 0km", DisasterLogic.haversineKm(
                35.68, 139.69, 35.68, 139.69) < 0.001);
        // Tokyo station tile at z10 is x=909, y=403 (standard slippy map).
        check("tile x Tokyo z10",
                DisasterLogic.tileX(139.767, 10) == 909);
        check("tile y Tokyo z10",
                DisasterLogic.tileY(35.681, 10) == 403);
        check("tile x clamps", DisasterLogic.tileX(179.9, 2) == 3
                && DisasterLogic.tileX(-179.9, 2) == 0);
        double worldX = DisasterLogic.worldX(139.767, 10);
        double worldY = DisasterLogic.worldY(35.681, 10);
        check("world round trip lon", Math.abs(
                DisasterLogic.lonFromWorldX(worldX, 10) - 139.767)
                < 0.0001);
        check("world round trip lat", Math.abs(
                DisasterLogic.latFromWorldY(worldY, 10) - 35.681)
                < 0.0001);
        check("radar zoom even", DisasterLogic.radarZoom(9) == 8
                && DisasterLogic.radarZoom(8) == 8
                && DisasterLogic.radarZoom(7.5) == 6);
        check("radar zoom clamp", DisasterLogic.radarZoom(3) == 4
                && DisasterLogic.radarZoom(14) == 10);
        double mpp = DisasterLogic.metersPerPixel(35.68, 10);
        check("meters per pixel z10 Tokyo ~124: " + mpp,
                mpp > 110 && mpp < 140);
    }

    private static void typhoon() {
        // Centre passing within 300 km of Tokyo at +48h.
        List<double[]> centers = Arrays.asList(
                new double[]{20.0, 130.0},
                new double[]{28.0, 135.0},
                new double[]{34.0, 138.5},
                new double[]{36.0, 140.0});
        List<Integer> hours = Arrays.asList(0, 24, 48, 72);
        check("approach detected at 48h",
                DisasterLogic.approachHours(35.68, 139.69,
                        centers, hours) == 48);
        // Far away the whole time.
        List<double[]> far = Arrays.asList(
                new double[]{15.0, 125.0},
                new double[]{18.0, 122.0});
        check("no approach when far",
                DisasterLogic.approachHours(35.68, 139.69, far,
                        Arrays.asList(0, 24)) == -1);
        // Within range only after 72h: not an approach banner.
        check("beyond 72h ignored",
                DisasterLogic.approachHours(35.68, 139.69,
                        Collections.singletonList(
                                new double[]{35.7, 139.7}),
                        Collections.singletonList(96)) == -1);
        // Already within range now.
        check("approach now",
                DisasterLogic.approachHours(35.68, 139.69,
                        Collections.singletonList(
                                new double[]{34.0, 139.0}),
                        Collections.singletonList(0)) == 0);
        check("typhoon number", DisasterLogic.typhoonNumber("2626")
                == 26);
        check("typhoon number junk",
                DisasterLogic.typhoonNumber("x") == -1);
    }

    private static void quakeFormatting() {
        eq("intensity 5-", "5弱", DisasterLogic.intensityLabel("5-"));
        eq("intensity 5+", "5強", DisasterLogic.intensityLabel("5+"));
        eq("intensity 3", "3", DisasterLogic.intensityLabel("3"));
        check("intensity rank order",
                DisasterLogic.intensityRank("7")
                        > DisasterLogic.intensityRank("6+")
                        && DisasterLogic.intensityRank("6+")
                        > DisasterLogic.intensityRank("6-")
                        && DisasterLogic.intensityRank("5+")
                        > DisasterLogic.intensityRank("5-")
                        && DisasterLogic.intensityRank("1")
                        > DisasterLogic.intensityRank(""));
        double[] coord = DisasterLogic.parseCoordinate(
                "+37.8+139.3-10000/");
        check("coordinate lat/lon/depth", coord != null
                && Math.abs(coord[0] - 37.8) < 0.001
                && Math.abs(coord[1] - 139.3) < 0.001
                && Math.abs(coord[2] - 10.0) < 0.001);
        double[] noDepth = DisasterLogic.parseCoordinate(
                "+35.0+139.0/");
        check("coordinate without depth", noDepth != null
                && Double.isNaN(noDepth[2]));
        check("coordinate junk", DisasterLogic.parseCoordinate(
                "junk") == null);
        eq("date time label", "12/26 10:00",
                DisasterLogic.dateTimeLabel(
                        "2026-12-26T10:00:00+09:00"));
        eq("nowcast UTC stamp to JST label", "19:05",
                DisasterLogic.nowcastTimeLabel("20261226100500"));
        check("nowcast millis", DisasterLogic.nowcastMillis(
                "20261226100500") > 0);
        check("nowcast junk millis",
                DisasterLogic.nowcastMillis("junk") == 0);
    }
}
