import io.github.khys.soramoyou.Draw;
import io.github.khys.soramoyou.WeatherLogic;

import android.graphics.Bitmap;
import android.graphics.Canvas;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import javax.imageio.ImageIO;

/** Worst-case previews rendered with the real Draw code on desktop
 * stubs. Widget and chart images are the shipped drawing code; the
 * app-screen images are a dimension check (320dp wide, font scale
 * 1.3, status/navigation bars drawn in) using the same card metrics,
 * because no emulator is available in this environment.
 * Run via tools/make-previews.sh. */
public class PreviewMain {
    static WeatherLogic.Forecast sampleForecast() {
        Calendar today = WeatherLogic.tokyoNow();
        List<WeatherLogic.Hour> hours = new ArrayList<>();
        int[] codes = {3, 3, 2, 1, 1, 2, 3, 61, 63, 61, 3, 2};
        for (int d = 0; d < 3; d++) {
            Calendar day = (Calendar) today.clone();
            day.add(Calendar.DAY_OF_YEAR, d);
            String date = WeatherLogic.dateString(day);
            for (int h = 0; h < 24; h++) {
                double temp = 2 + 5 * Math.sin((h - 9) * Math.PI / 12.0)
                        + d;
                double prob = h >= 15 && h <= 20 ? 80 : h * 2 % 40;
                hours.add(new WeatherLogic.Hour(date, h, temp, temp - 3,
                        prob >= 80 ? 1.2 : 0, prob,
                        codes[(h + d * 3) % codes.length],
                        h >= 6 && h < 17));
            }
        }
        List<WeatherLogic.Day> days = new ArrayList<>();
        int[] dayCodes = {3, 1, 1, 2, 3, 61, 63};
        double[][] highsLows = {{5, -3}, {8, -1}, {8, 0}, {10, 1},
                {9, 1}, {7, 2}, {6, 3}};
        double[] probs = {0, 0, 10, 20, 40, 80, 70};
        for (int d = 0; d < 7; d++) {
            Calendar day = (Calendar) today.clone();
            day.add(Calendar.DAY_OF_YEAR, d);
            days.add(new WeatherLogic.Day(WeatherLogic.dateString(day),
                    dayCodes[d], highsLows[d][0], highsLows[d][1],
                    probs[d], probs[d] >= 80 ? 4.2 : 0,
                    "06:50", "16:36"));
        }
        WeatherLogic.Current current = new WeatherLogic.Current(
                "19:41", 3, -1, 43, 9, 315, 1011, 0, 3, false);
        return new WeatherLogic.Forecast(current, hours, days);
    }

    static void save(Bitmap bmp, File dir, String name) throws Exception {
        File out = new File(dir, name);
        ImageIO.write(bmp.toBufferedImage(), "png", out);
        System.out.println(out.getPath());
    }

    static void save(BufferedImage img, File dir, String name)
            throws Exception {
        File out = new File(dir, name);
        ImageIO.write(img, "png", out);
        System.out.println(out.getPath());
    }

    public static void main(String[] args) throws Exception {
        File dir = new File(args.length > 0 ? args[0] : "preview");
        dir.mkdirs();
        WeatherLogic.Forecast forecast = sampleForecast();

        // Widgets at 4x2 (1000x440 px), incl. warning row + long name.
        save(Draw.widgetClock(1000, 440, "東京", forecast,
                Draw.dateLabelNow(), "明日 10:00", null, true, "19:41"),
                dir, "widget-clock.png");
        save(Draw.widgetClock(1000, 440, "南アルプス市", forecast,
                Draw.dateLabelNow(), "なし",
                "レベル3大雨警報・雷注意報（南アルプス市）", true, "19:41"),
                dir, "widget-clock-warning.png");
        save(Draw.widgetWeather(1000, 440, "東京", forecast, null),
                dir, "widget-weather.png");
        save(Draw.widgetWeather(1000, 440, "南アルプス市", forecast,
                "レベル2大雨注意報・乾燥注意報（南アルプス市）"),
                dir, "widget-weather-warning.png");
        savePreviewV06(forecast);
        savePreviewV07(forecast);
        save(Draw.widgetMessage(1000, 440,
                "天気を取得できませんでした\nタップして開く"),
                dir, "widget-message.png");

        save(appWeather(forecast), dir, "app-weather-320.png");
        save(appEmpty(), dir, "app-empty-320.png");
        save(appSettings(), dir, "app-settings-320.png");
        save(appWeatherBanner(), dir, "app-weather-banner-320.png");
        save(appRadar(), dir, "app-radar-320.png");
        save(appRadarError(), dir, "app-radar-error-320.png");
        save(appDisaster(), dir, "app-disaster-320.png");
        save(appDisasterDetail(), dir, "app-disaster-detail-320.png");
        save(appMapPin(), dir, "app-map-pin-320.png");
    }

    /** v0.6 clock-widget preview sheet: normal, warning row, and
     * the narrowest/shortest widget size, all from the real Draw
     * code. Written next to the project as preview-v06.png. */
    static void savePreviewV06(WeatherLogic.Forecast forecast)
            throws Exception {
        Bitmap normal = Draw.widgetClock(1000, 440, "東京", forecast,
                Draw.dateLabelNow(), "明日 10:00", null, true, "19:41");
        Bitmap warning = Draw.widgetClock(1000, 440, "南アルプス市",
                forecast, Draw.dateLabelNow(), "12/31 23:59",
                "レベル3大雨警報・雷注意報（南アルプス市）", true, "19:41");
        Bitmap narrow = Draw.widgetClock(750, 300, "南アルプス市",
                forecast, "12/31(木)", "なし", null, true, "23:59");
        int gap = 28;
        int labelH = 44;
        int w = 1000 + gap * 2;
        int h = gap + labelH + 440 + gap + labelH + 440 + gap
                + labelH + 300 + gap;
        BufferedImage sheet = new BufferedImage(w, h,
                BufferedImage.TYPE_INT_RGB);
        Graphics2D g = sheet.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
                RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(new Color(0xEE, 0xF0, 0xF3));
        g.fillRect(0, 0, w, h);
        g.setColor(new Color(0x23, 0x2F, 0x3E));
        g.setFont(new Font("SansSerif", Font.BOLD, 30));
        int y = gap;
        g.drawString("通常（アラーム拡大＋ニュースボタン）", gap,
                y + 32);
        y += labelH;
        g.drawImage(normal.toBufferedImage(), gap, y, null);
        y += 440 + gap;
        g.drawString("警報行あり（最長級のアラーム表示）", gap, y + 32);
        y += labelH;
        g.drawImage(warning.toBufferedImage(), gap, y, null);
        y += 440 + gap;
        g.drawString("最小サイズ 250x100dp・アラームなし・長い地点名",
                gap, y + 32);
        y += labelH;
        g.drawImage(narrow.toBufferedImage(), gap, y, null);
        g.dispose();
        File out = new File("preview-v06.png");
        ImageIO.write(sheet, "png", out);
        System.out.println(out.getPath());
    }

    /** v0.7 display-item preview sheet: all on, date off, week
     * off, minimal (time + current only), news-only bar, and the
     * smallest size with everything on plus a warning row. All
     * from the real Draw code. Written as preview-v07.png. */
    static void savePreviewV07(WeatherLogic.Forecast forecast)
            throws Exception {
        String date = Draw.dateLabelNow();
        String warn = "レベル3大雨警報・雷注意報（南アルプス市）";
        WeatherLogic.ClockWidgetItems all =
                WeatherLogic.ClockWidgetItems.all();
        Object[][] panels = {
            {"全部表示（既定）", Draw.widgetClock(1000, 440, "東京",
                    forecast, date, "明日 10:00", null, true, "19:41",
                    all)},
            {"日付なし（現在天気が広がる）", Draw.widgetClock(1000, 440,
                    "東京", forecast, date, "明日 10:00", null, true,
                    "19:41", new WeatherLogic.ClockWidgetItems(
                            false, true, true, true, true))},
            {"週間予報なし（左が全幅に）", Draw.widgetClock(1000, 440,
                    "南アルプス市", forecast, date, "明日 10:00", null,
                    true, "19:41", new WeatherLogic.ClockWidgetItems(
                            true, true, false, true, true))},
            {"最小構成（時刻＋現在の天気だけ）", Draw.widgetClock(
                    1000, 440, "南アルプス市", forecast, date, "なし",
                    warn, true, "19:41",
                    WeatherLogic.ClockWidgetItems.fromMask(0))},
            {"アラームなし・ニュースのみ", Draw.widgetClock(1000, 440,
                    "東京", forecast, date, "明日 10:00", null, true,
                    "19:41", new WeatherLogic.ClockWidgetItems(
                            true, false, true, true, true))},
            {"最小サイズ 250x100dp・全部表示＋警報行", Draw.widgetClock(
                    750, 300, "南アルプス市", forecast, "12/31(木)",
                    "12/31 23:59", warn, true, "23:59", all)},
        };
        int gap = 28;
        int labelH = 44;
        int w = 1000 + gap * 2;
        int h = gap;
        for (Object[] panel : panels) {
            h += labelH + ((Bitmap) panel[1]).toBufferedImage().getHeight() + gap;
        }
        BufferedImage sheet = new BufferedImage(w, h,
                BufferedImage.TYPE_INT_RGB);
        Graphics2D g = sheet.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
                RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(new Color(0xEE, 0xF0, 0xF3));
        g.fillRect(0, 0, w, h);
        g.setColor(new Color(0x23, 0x2F, 0x3E));
        g.setFont(new Font("SansSerif", Font.BOLD, 30));
        int y = gap;
        for (Object[] panel : panels) {
            Bitmap bmp = (Bitmap) panel[1];
            g.drawString((String) panel[0], gap, y + 32);
            y += labelH;
            g.drawImage(bmp.toBufferedImage(), gap, y, null);
            y += bmp.toBufferedImage().getHeight() + gap;
        }
        g.dispose();
        File out = new File("preview-v07.png");
        ImageIO.write(sheet, "png", out);
        System.out.println(out.getPath());
    }

    // ---- app-screen dimension checks (320dp wide, font 1.3x) ----

    static final int W = 960;          // 320dp at density 3
    static final int H = 2350;
    static final float D = 3f;         // density
    static final float FS = 1.3f;      // font scale

    static Graphics2D canvas(BufferedImage img) {
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
                RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(new Color(0xF7, 0xF8, 0xFA));
        g.fillRect(0, 0, W, H);
        // Status bar (24dp) and navigation bar (20dp) at real heights.
        g.setColor(new Color(0xE8, 0xEC, 0xF0));
        g.fillRect(0, 0, W, (int) (24 * D));
        g.fillRect(0, H - (int) (20 * D), W, (int) (20 * D));
        g.setColor(new Color(0x6B, 0x76, 0x84));
        g.setFont(new Font("SansSerif", Font.PLAIN, (int) (11 * D)));
        g.drawString("19:41", 14 * D, 17 * D);
        g.drawString("status bar", W - 110 * D, 17 * D);
        return g;
    }

    static void tabBar(Graphics2D g, int selected) {
        int barH = (int) (52 * D);
        int top = H - (int) (20 * D) - barH;
        g.setColor(Color.WHITE);
        g.fillRect(0, top, W, barH);
        g.setColor(new Color(0xDC, 0xE0, 0xE4));
        g.drawLine(0, top, W, top);
        String[] tabs = {"天気", "雨雲", "防災", "地点・設定"};
        for (int i = 0; i < tabs.length; i++) {
            int x = W * i / 4;
            if (i == selected) {
                g.setColor(new Color(0xED, 0xF2, 0xF7));
                g.fillRect(x, top + 1, W / 4, barH - 1);
            }
            g.setColor(new Color(i == selected ? 0x232F3E : 0x6B7684));
            g.setFont(new Font("SansSerif",
                    i == selected ? Font.BOLD : Font.PLAIN,
                    (int) ((i == 3 ? 10.5f : 14) * D * FS)));
            int tw = g.getFontMetrics().stringWidth(tabs[i]);
            g.drawString(tabs[i], x + (W / 4 - tw) / 2,
                    top + barH / 2 + (int) (6 * D));
        }
    }

    static int card(Graphics2D g, int y, int height) {
        int x = (int) (14 * D);
        int w = W - (int) (28 * D);
        g.setColor(Color.WHITE);
        g.fillRoundRect(x, y, w, height, (int) (24 * D), (int) (24 * D));
        g.setColor(new Color(0xDC, 0xE0, 0xE4));
        g.drawRoundRect(x, y, w, height, (int) (24 * D), (int) (24 * D));
        return y + height + (int) (14 * D);
    }

    static void text(Graphics2D g, String s, float xDp, float yDp,
                     float sp, int color, boolean bold) {
        g.setColor(new Color(color));
        g.setFont(new Font("SansSerif", bold ? Font.BOLD : Font.PLAIN,
                Math.round(sp * D * FS)));
        g.drawString(s, xDp * D, yDp * D);
    }

    static BufferedImage appWeather(WeatherLogic.Forecast forecast) {
        BufferedImage img = new BufferedImage(W, H,
                BufferedImage.TYPE_INT_RGB);
        Graphics2D g = canvas(img);
        float y = 24 + 12;
        // Header title ellipsizes against the single-line update time.
        text(g, "南アルプス…", 16, y + 24, 24, 0x232F3E, true);
        text(g, "19:41更新", 238, y + 20, 13, 0x6B7684, false);
        y += 44;
        // Chips
        String[] chips = {"現在地", "南アルプス市", "大阪市"};
        float chipX = 14;
        for (int i = 0; i < chips.length; i++) {
            g.setFont(new Font("SansSerif",
                    i == 1 ? Font.BOLD : Font.PLAIN,
                    Math.round(14 * D * FS)));
            int tw = g.getFontMetrics().stringWidth(chips[i]);
            int cw = tw + (int) (28 * D);
            g.setColor(new Color(i == 1 ? 0x232F3E : 0xFFFFFF));
            g.fillRoundRect((int) (chipX * D), (int) (y * D), cw,
                    (int) (34 * D), (int) (36 * D), (int) (36 * D));
            g.setColor(new Color(0xDC, 0xE0, 0xE4));
            g.drawRoundRect((int) (chipX * D), (int) (y * D), cw,
                    (int) (34 * D), (int) (36 * D), (int) (36 * D));
            g.setColor(new Color(i == 1 ? 0xFFFFFF : 0x232F3E));
            g.drawString(chips[i], chipX * D + 14 * D, (y + 23) * D);
            chipX += cw / D + 8;
            if (chipX > 320) break;
        }
        y += 46;

        // Current card (real icon drawing)
        int cardY = (int) (y * D);
        int next = card(g, cardY, (int) (202 * D));
        Bitmap icon = Bitmap.createBitmap(228, 228,
                Bitmap.Config.ARGB_8888);
        Canvas iconCanvas = new Canvas(icon);
        Draw.weatherIcon(iconCanvas, 114, 114, 210, 3, false);
        g.drawImage(icon.toBufferedImage(), (int) (30 * D),
                cardY + (int) (12 * D), null);
        text(g, "3℃", 118, y + 58, 52, 0x232F3E, true);
        text(g, "曇り　体感 -1℃", 30, y + 104, 16, 0x232F3E, false);
        text(g, "今日 5° / -3°", 30, y + 130, 16, 0x232F3E, false);
        text(g, "湿度 43%　北西の風 9km/h", 30, y + 156, 14,
                0x6B7684, false);
        text(g, "1011hPa", 30, y + 182, 14, 0x6B7684, false);
        y = next / D;

        // Hourly card (real chart drawing)
        cardY = (int) (y * D);
        next = card(g, cardY, (int) (238 * D));
        text(g, "時間ごと（24時間）", 30, y + 30, 17, 0x232F3E, true);
        text(g, "48時間", 240, y + 30, 14, 0x2E7FC2, true);
        Bitmap chart = Bitmap.createBitmap((int) (260 * D),
                (int) (170 * D), Bitmap.Config.ARGB_8888);
        Canvas chartCanvas = new Canvas(chart);
        Draw.hourlyChart(chartCanvas, 4 * D, 0, 252 * D, 170 * D,
                forecast.upcoming(24, WeatherLogic.tokyoNow()), D, FS);
        g.drawImage(chart.toBufferedImage(), (int) (30 * D),
                cardY + (int) (42 * D), null);
        text(g, "線＝気温、棒＝降水確率", 30, y + 228, 13, 0x6B7684,
                false);
        y = next / D;

        // Weekly card, first rows
        cardY = (int) (y * D);
        card(g, cardY, (int) (196 * D));
        text(g, "週間予報", 30, y + 30, 17, 0x232F3E, true);
        String[][] rows = {
                {"12/26", "土・今日", "曇り", "降水 0%", "5° / -3°"},
                {"12/27", "日", "晴れ", "降水 0%", "8° / -1°"},
                {"12/28", "月", "晴れ時々曇り", "降水 10%", "8° / 0°"}};
        int[] rowCodes = {3, 1, 2};
        for (int i = 0; i < rows.length; i++) {
            float rowY = y + 52 + i * 48;
            text(g, rows[i][0], 30, rowY + 14, 15, 0x232F3E, i == 0);
            text(g, rows[i][1], 30, rowY + 34, 12, 0x6B7684, false);
            Bitmap rowIcon = Bitmap.createBitmap(102, 102,
                    Bitmap.Config.ARGB_8888);
            Draw.weatherIcon(new Canvas(rowIcon), 51, 51, 94,
                    rowCodes[i], true);
            g.drawImage(rowIcon.toBufferedImage(), (int) (94 * D),
                    (int) ((rowY - 4) * D), null);
            text(g, rows[i][2], 136, rowY + 14, 15, 0x232F3E, false);
            text(g, rows[i][3], 136, rowY + 34, 13, 0x6B7684, false);
            text(g, rows[i][4], 224, rowY + 20, 16, 0x232F3E, true);
            text(g, "⌄", 292, rowY + 20, 16, 0x6B7684, false);
        }
        tabBar(g, 0);
        g.dispose();
        return img;
    }

    static BufferedImage appEmpty() {
        BufferedImage img = new BufferedImage(W, H,
                BufferedImage.TYPE_INT_RGB);
        Graphics2D g = canvas(img);
        float y = 36;
        text(g, "東京", 16, y + 24, 24, 0x232F3E, true);
        y += 88;
        int cardY = (int) (y * D);
        card(g, cardY, (int) (196 * D));
        text(g, "天気を取得できません", 30, y + 36, 17, 0x232F3E, true);
        text(g, "でした", 30, y + 62, 17, 0x232F3E, true);
        text(g, "通信環境を確認して、もう一度", 30, y + 92, 13,
                0x6B7684, false);
        text(g, "お試しください。", 30, y + 114, 13, 0x6B7684, false);
        g.setColor(new Color(0x232F3E));
        g.fillRoundRect((int) (30 * D), (int) ((y + 130) * D),
                (int) (260 * D), (int) (48 * D),
                (int) (18 * D), (int) (18 * D));
        text(g, "再試行", 142, y + 162, 15, 0xFFFFFF, false);
        tabBar(g, 0);
        g.dispose();
        return img;
    }

    static BufferedImage appSettings() {
        BufferedImage img = new BufferedImage(W, H,
                BufferedImage.TYPE_INT_RGB);
        Graphics2D g = canvas(img);
        float y = 36;
        text(g, "地点・設定", 16, y + 24, 24, 0x232F3E, true);
        y += 52;
        int cardY = (int) (y * D);
        int next = card(g, cardY, (int) (362 * D));
        text(g, "地点", 30, y + 30, 17, 0x232F3E, true);
        text(g, "現在地を使う", 30, y + 66, 16, 0x232F3E, false);
        text(g, "位置情報は使用中のみ、おおよその", 30, y + 94, 13,
                0x6B7684, false);
        text(g, "位置を使います。", 30, y + 116, 13, 0x6B7684, false);
        text(g, "登録地点", 30, y + 152, 15, 0x232F3E, true);
        text(g, "≡ を長押ししてドラッグすると", 30, y + 176, 13,
                0x6B7684, false);
        text(g, "並び替えできます。", 30, y + 198, 13, 0x6B7684, false);
        String[][] places = {
                {"南アルプス市", "山梨県"}, {"東京", "東京都"}};
        for (int i = 0; i < places.length; i++) {
            float rowY = y + 222 + i * 60;
            text(g, "≡", 34, rowY + 24, 22, 0x6B7684, false);
            text(g, places[i][0], 78, rowY + 14, 16, 0x232F3E, false);
            text(g, places[i][1], 78, rowY + 36, 13, 0x6B7684, false);
            text(g, "削除", 260, rowY + 24, 14, 0xB3261E, false);
        }
        y = next / D;
        cardY = (int) (y * D);
        card(g, cardY, (int) (150 * D));
        text(g, "診断", 30, y + 30, 17, 0x232F3E, true);
        text(g, "不具合の連絡用に、アプリの状態と", 30, y + 58, 13,
                0x6B7684, false);
        text(g, "ログを送信します。地点名・座標は", 30, y + 80, 13,
                0x6B7684, false);
        text(g, "含みません。", 30, y + 102, 13, 0x6B7684, false);
        tabBar(g, 3);
        g.dispose();
        return img;
    }

    static void chips(Graphics2D g, float y, int selected) {
        String[] chips = {"現在地", "南アルプス市", "大阪市"};
        float chipX = 14;
        for (int i = 0; i < chips.length; i++) {
            g.setFont(new Font("SansSerif",
                    i == selected ? Font.BOLD : Font.PLAIN,
                    Math.round(14 * D * FS)));
            int tw = g.getFontMetrics().stringWidth(chips[i]);
            int cw = tw + (int) (28 * D);
            g.setColor(new Color(i == selected ? 0x232F3E : 0xFFFFFF));
            g.fillRoundRect((int) (chipX * D), (int) (y * D), cw,
                    (int) (34 * D), (int) (36 * D), (int) (36 * D));
            g.setColor(new Color(0xDC, 0xE0, 0xE4));
            g.drawRoundRect((int) (chipX * D), (int) (y * D), cw,
                    (int) (34 * D), (int) (36 * D), (int) (36 * D));
            g.setColor(new Color(i == selected ? 0xFFFFFF : 0x232F3E));
            g.drawString(chips[i], chipX * D + 14 * D, (y + 23) * D);
            chipX += cw / D + 8;
            if (chipX > 320) break;
        }
    }

    static void mapPlaceholder(Graphics2D g, float xDp, float yDp,
                               float wDp, float hDp, boolean radar) {
        g.setColor(new Color(0xEE, 0xF1, 0xE9));
        g.fillRect((int) (xDp * D), (int) (yDp * D), (int) (wDp * D),
                (int) (hDp * D));
        // Fake road/coast lines so overlaps are visible.
        g.setColor(new Color(0xC9, 0xD4, 0xC0));
        for (int i = 0; i < 6; i++) {
            g.drawLine((int) (xDp * D),
                    (int) ((yDp + i * hDp / 5) * D),
                    (int) ((xDp + wDp) * D),
                    (int) ((yDp + (i + 1) * hDp / 5) * D));
        }
        if (radar) {
            int[][] blobs = {{70, 90, 90, 0x4A90D9}, {130, 60, 60,
                    0xF2B544}, {160, 130, 46, 0xE07B24}};
            for (int[] b : blobs) {
                Color c = new Color(b[3]);
                g.setColor(new Color(c.getRed(), c.getGreen(),
                        c.getBlue(), 170));
                g.fillOval((int) ((xDp + b[0]) * D),
                        (int) ((yDp + b[1]) * D), (int) (b[2] * D),
                        (int) (b[2] * 0.7f * D));
            }
        }
        // Place marker at centre.
        float cx = xDp + wDp / 2;
        float cy = yDp + hDp / 2;
        g.setColor(Color.WHITE);
        g.fillOval((int) ((cx - 8) * D), (int) ((cy - 8) * D),
                (int) (16 * D), (int) (16 * D));
        g.setColor(new Color(0xB3, 0x26, 0x1E));
        g.fillOval((int) ((cx - 5) * D), (int) ((cy - 5) * D),
                (int) (10 * D), (int) (10 * D));
        // Attribution bottom-right.
        g.setColor(new Color(255, 255, 255, 210));
        g.fillRect((int) ((xDp + wDp - 152) * D),
                (int) ((yDp + hDp - 20) * D), (int) (152 * D),
                (int) (20 * D));
        text(g, "出典: 気象庁 / 国土地理院", xDp + wDp - 148,
                yDp + hDp - 6, 10, 0x232F3E, false);
    }

    static BufferedImage appRadar() {
        BufferedImage img = new BufferedImage(W, H,
                BufferedImage.TYPE_INT_RGB);
        Graphics2D g = canvas(img);
        float y = 36;
        text(g, "雨雲レーダー", 16, y + 24, 24, 0x232F3E, true);
        text(g, "更新", 282, y + 20, 14, 0x2E7FC2, true);
        y += 44;
        chips(g, y, 1);
        y += 46;
        int cardY = (int) (y * D);
        int next = card(g, cardY, (int) (646 * D));
        mapPlaceholder(g, 30, y + 14, 260, 400, true);
        text(g, "▶ 再生", 30, y + 442, 15, 0x2E7FC2, true);
        text(g, "19:45の雨雲（予報）", 104, y + 442, 16, 0x232F3E,
                true);
        // Slider
        g.setColor(new Color(0xC9, 0xD2, 0xDA));
        g.fillRoundRect((int) (30 * D), (int) ((y + 462) * D),
                (int) (260 * D), (int) (5 * D), (int) (5 * D),
                (int) (5 * D));
        g.setColor(new Color(0x2E, 0x7F, 0xC2));
        g.fillRoundRect((int) (30 * D), (int) ((y + 462) * D),
                (int) (180 * D), (int) (5 * D), (int) (5 * D),
                (int) (5 * D));
        g.fillOval((int) (202 * D), (int) ((y + 456) * D),
                (int) (16 * D), (int) (16 * D));
        text(g, "18:45", 30, y + 492, 13, 0x6B7684, false);
        text(g, "20:45（予報）", 196, y + 492, 13, 0x6B7684, false);
        text(g, "凡例（1時間あたりの雨量 mm/h）", 30, y + 518, 13,
                0x6B7684, false);
        int[] colors = {0xA9D6F5, 0x4A90D9, 0x1D5FA8, 0xF2B544,
                0xE07B24, 0xB3261E};
        String[] labels = {"1", "5", "10", "20", "30", "50+"};
        for (int i = 0; i < colors.length; i++) {
            float cellX = 30 + i * 43.3f;
            g.setColor(new Color(colors[i]));
            g.fillRect((int) (cellX * D), (int) ((y + 526) * D),
                    (int) (42 * D), (int) (10 * D));
            text(g, labels[i], cellX + 14, y + 550, 11, 0x6B7684,
                    false);
        }
        text(g, "気象庁の高解像度降水ナウキャスト（5分刻み、", 30,
                y + 576, 13, 0x6B7684, false);
        text(g, "60分先まで予報）。地図は地理院タイル（淡色）", 30,
                y + 598, 13, 0x6B7684, false);
        text(g, "です。", 30, y + 620, 13, 0x6B7684, false);
        y = next / D;
        tabBar(g, 1);
        g.dispose();
        return img;
    }

    static BufferedImage appRadarError() {
        BufferedImage img = new BufferedImage(W, H,
                BufferedImage.TYPE_INT_RGB);
        Graphics2D g = canvas(img);
        float y = 36;
        text(g, "雨雲レーダー", 16, y + 24, 24, 0x232F3E, true);
        text(g, "更新", 282, y + 20, 14, 0x2E7FC2, true);
        y += 44;
        chips(g, y, 1);
        y += 46;
        int cardY = (int) (y * D);
        card(g, cardY, (int) (640 * D));
        mapPlaceholder(g, 30, y + 14, 260, 400, false);
        text(g, "雨雲データを取得できません", 30, y + 448, 16,
                0x232F3E, true);
        text(g, "でした", 30, y + 474, 16, 0x232F3E, true);
        text(g, "通信環境を確認して、もう一度お試し", 30, y + 502, 13,
                0x6B7684, false);
        text(g, "ください。雨が降っていないという意味", 30, y + 524,
                13, 0x6B7684, false);
        text(g, "ではありません。", 30, y + 546, 13, 0x6B7684, false);
        g.setColor(new Color(0x232F3E));
        g.fillRoundRect((int) (30 * D), (int) ((y + 562) * D),
                (int) (260 * D), (int) (48 * D), (int) (18 * D),
                (int) (18 * D));
        text(g, "再試行", 142, y + 594, 15, 0xFFFFFF, false);
        tabBar(g, 1);
        g.dispose();
        return img;
    }

    static BufferedImage appDisaster() {
        BufferedImage img = new BufferedImage(W, H,
                BufferedImage.TYPE_INT_RGB);
        Graphics2D g = canvas(img);
        float y = 36;
        text(g, "防災情報", 16, y + 24, 24, 0x232F3E, true);
        text(g, "更新", 282, y + 20, 14, 0x2E7FC2, true);
        y += 44;
        chips(g, y, 1);
        y += 46;
        // Warning card
        int cardY = (int) (y * D);
        int next = card(g, cardY, (int) (212 * D));
        text(g, "警報・注意報", 30, y + 30, 17, 0x232F3E, true);
        text(g, "南アルプス市（南アルプス市）", 30, y + 56, 14,
                0x6B7684, false);
        text(g, "⚠ レベル3大雨警報", 30, y + 86, 17, 0xB85C00, true);
        text(g, "⚠ 雷注意報", 30, y + 114, 17, 0x232F3E, true);
        text(g, "山梨県では、26日夜遅くまで土砂災害", 30, y + 144,
                13, 0x6B7684, false);
        text(g, "に警戒してください。", 30, y + 166, 13, 0x6B7684, false);
        text(g, "気象庁 12/26 19:00発表", 30, y + 194, 13, 0x6B7684,
                false);
        y = next / D;
        // Typhoon card
        cardY = (int) (y * D);
        next = card(g, cardY, (int) (332 * D));
        text(g, "台風情報", 30, y + 30, 17, 0x232F3E, true);
        text(g, "台風26号（テスト）", 30, y + 60, 18, 0x232F3E, true);
        text(g, "日本の南　中心気圧 950hPa", 30, y + 86, 14, 0x232F3E,
                false);
        text(g, "最大風速 40m/s（瞬間 60m/s）", 30, y + 108, 14,
                0x232F3E, false);
        mapPlaceholder(g, 30, y + 122, 260, 150, false);
        // Track + circles over the mini map.
        g.setColor(new Color(0x2E, 0x7F, 0xC2));
        g.drawOval((int) (150 * D), (int) ((y + 150) * D),
                (int) (70 * D), (int) (70 * D));
        g.setColor(new Color(0xB3, 0x26, 0x1E));
        g.drawOval((int) (168 * D), (int) ((y + 196) * D),
                (int) (44 * D), (int) (44 * D));
        g.setColor(new Color(0x23, 0x2F, 0x3E));
        g.drawLine((int) (120 * D), (int) ((y + 252) * D),
                (int) (185 * D), (int) ((y + 185) * D));
        text(g, "円は予報円（70%の確率で中心が入る範囲）、", 30,
                y + 292, 13, 0x6B7684, false);
        text(g, "赤い円は暴風警戒域、黄色い円は強風域です。", 30,
                y + 314, 13, 0x6B7684, false);
        y = next / D;
        // Quake card head
        cardY = (int) (y * D);
        card(g, cardY, (int) (170 * D));
        text(g, "地震情報（直近）", 30, y + 30, 17, 0x232F3E, true);
        text(g, "12/26 18:12　福島県沖", 30, y + 62, 15, 0x232F3E,
                true);
        text(g, "M4.8　最大震度3", 30, y + 84, 13, 0x6B7684, false);
        text(g, "⌄", 282, y + 70, 16, 0x6B7684, false);
        text(g, "12/26 09:03　茨城県南部", 30, y + 118, 15, 0x232F3E,
                true);
        text(g, "M3.9　最大震度2", 30, y + 140, 13, 0x6B7684, false);
        text(g, "⌄", 282, y + 126, 16, 0x6B7684, false);
        tabBar(g, 2);
        g.dispose();
        return img;
    }

    static BufferedImage appDisasterDetail() {
        BufferedImage img = new BufferedImage(W, H,
                BufferedImage.TYPE_INT_RGB);
        Graphics2D g = canvas(img);
        float y = 36;
        text(g, "防災情報", 16, y + 24, 24, 0x232F3E, true);
        text(g, "更新", 282, y + 20, 14, 0x2E7FC2, true);
        y += 44;
        chips(g, y, 1);
        y += 46;
        int cardY = (int) (y * D);
        int next = card(g, cardY, (int) (120 * D));
        text(g, "警報・注意報", 30, y + 30, 17, 0x232F3E, true);
        text(g, "南アルプス市（南アルプス市）", 30, y + 56, 14,
                0x6B7684, false);
        text(g, "発表中の警報・注意報は", 30, y + 86, 16, 0x232F3E,
                true);
        text(g, "ありません", 30, y + 110, 16, 0x232F3E, true);
        y = next / D;
        cardY = (int) (y * D);
        next = card(g, cardY, (int) (92 * D));
        text(g, "台風情報", 30, y + 30, 17, 0x232F3E, true);
        text(g, "現在、台風は発生して", 30, y + 62, 16, 0x232F3E,
                true);
        text(g, "いません", 30, y + 86, 16, 0x232F3E, true);
        y = next / D;
        // Quake detail expanded
        cardY = (int) (y * D);
        next = card(g, cardY, (int) (330 * D));
        text(g, "地震情報（直近）", 30, y + 30, 17, 0x232F3E, true);
        text(g, "12/26 18:12　福島県沖", 30, y + 62, 15, 0x232F3E,
                true);
        text(g, "M4.8　最大震度3", 30, y + 84, 13, 0x6B7684, false);
        text(g, "⌃", 282, y + 70, 16, 0x6B7684, false);
        g.setColor(new Color(0xF7, 0xF8, 0xFA));
        g.fillRoundRect((int) (30 * D), (int) ((y + 98) * D),
                (int) (260 * D), (int) (196 * D), (int) (18 * D),
                (int) (18 * D));
        g.setColor(new Color(0xE7, 0xEB, 0xEF));
        g.drawRoundRect((int) (30 * D), (int) ((y + 98) * D),
                (int) (260 * D), (int) (196 * D), (int) (18 * D),
                (int) (18 * D));
        text(g, "震源地 福島県沖　深さ約50km", 42, y + 124, 14,
                0x232F3E, false);
        text(g, "M4.8", 42, y + 146, 14, 0x232F3E, false);
        text(g, "この地震による津波の心配は", 42, y + 176, 14,
                0x232F3E, true);
        text(g, "ありません。", 42, y + 198, 14, 0x232F3E, true);
        text(g, "福島県（最大震度3）", 42, y + 230, 13, 0x232F3E,
                false);
        text(g, "震度3：いわき市、楢葉町", 42, y + 252, 13, 0x232F3E,
                false);
        text(g, "宮城県（最大震度2）", 42, y + 280, 13, 0x232F3E,
                false);
        y = next / D;
        cardY = (int) (y * D);
        card(g, cardY, (int) (130 * D));
        text(g, "緊急地震速報は対象外です。公式の", 30, y + 32, 13,
                0xB3261E, true);
        text(g, "警報・放送を確認してください。", 30, y + 54, 13,
                0xB3261E, true);
        text(g, "出典: 気象庁ホームページの発表（警報・", 30, y + 84,
                13, 0x6B7684, false);
        text(g, "台風・地震・津波）、地図は国土地理院。", 30, y + 106,
                13, 0x6B7684, false);
        tabBar(g, 2);
        g.dispose();
        return img;
    }

    static BufferedImage appMapPin() {
        BufferedImage img = new BufferedImage(W, H,
                BufferedImage.TYPE_INT_RGB);
        Graphics2D g = canvas(img);
        // Dialog sheet over dimmed settings.
        g.setColor(new Color(0, 0, 0, 90));
        g.fillRect(0, (int) (24 * D), W, H - (int) (44 * D));
        float x = 24;
        float y = 90;
        float w = 272;
        g.setColor(Color.WHITE);
        g.fillRoundRect((int) (x * D), (int) (y * D), (int) (w * D),
                (int) (560 * D), (int) (24 * D), (int) (24 * D));
        text(g, "地図で地点を追加", x + 16, y + 34, 18, 0x232F3E, true);
        text(g, "地図を動かして、ピンの位置を登録", x + 16,
                y + 64, 13, 0x6B7684, false);
        text(g, "したい地点に合わせてください。", x + 16, y + 86, 13, 0x6B7684,
                false);
        mapPlaceholder(g, x + 16, y + 98, 240, 340, false);
        // Centre pin
        float cx = x + 16 + 120;
        float cy = y + 98 + 170;
        g.setColor(new Color(0xB3, 0x26, 0x1E));
        g.fillOval((int) ((cx - 11) * D), (int) ((cy - 34) * D),
                (int) (22 * D), (int) (22 * D));
        int[] px = {(int) ((cx - 8) * D), (int) ((cx + 8) * D),
                (int) (cx * D)};
        int[] py = {(int) ((cy - 18) * D), (int) ((cy - 18) * D),
                (int) (cy * D)};
        g.fillPolygon(px, py, 3);
        g.setColor(Color.WHITE);
        g.fillOval((int) ((cx - 4) * D), (int) ((cy - 27) * D),
                (int) (8 * D), (int) (8 * D));
        // Name field
        g.setColor(new Color(0xDC, 0xE0, 0xE4));
        g.drawLine((int) ((x + 16) * D), (int) ((y + 486) * D),
                (int) ((x + 256) * D), (int) ((y + 486) * D));
        text(g, "南アルプス市小笠原", x + 16, y + 478, 16, 0x232F3E,
                false);
        text(g, "緯度 35.6039　経度 138.4719", x + 16, y + 510, 13,
                0x6B7684, false);
        // AlertDialog stacks buttons vertically when they do not fit.
        text(g, "この地点を登録", x + 140, y + 546, 15, 0x2E7FC2,
                true);
        tabBar(g, 3);
        g.dispose();
        return img;
    }

    static BufferedImage appWeatherBanner() {
        BufferedImage img = new BufferedImage(W, H,
                BufferedImage.TYPE_INT_RGB);
        Graphics2D g = canvas(img);
        float y = 36;
        text(g, "南アルプス…", 16, y + 24, 24, 0x232F3E, true);
        text(g, "19:41更新", 238, y + 20, 13, 0x6B7684, false);
        y += 44;
        chips(g, y, 1);
        y += 46;
        // Typhoon banner
        int cardY = (int) (y * D);
        int next = card(g, cardY, (int) (96 * D));
        g.setColor(new Color(0xE8, 0xF0, 0xFE));
        g.fillRoundRect((int) (14 * D), cardY, W - (int) (28 * D),
                (int) (96 * D), (int) (24 * D), (int) (24 * D));
        g.setColor(new Color(0x2E, 0x7F, 0xC2));
        g.drawRoundRect((int) (14 * D), cardY, W - (int) (28 * D),
                (int) (96 * D), (int) (24 * D), (int) (24 * D));
        text(g, "🌀 台風26号（テスト）が48", 30, y + 32, 16, 0x232F3E,
                true);
        text(g, "時間後に接近する見込み", 30, y + 56, 16, 0x232F3E,
                true);
        text(g, "日本の南　中心気圧 950hPa", 30, y + 82, 13,
                0x232F3E, false);
        y = next / D;
        // Warning banner
        cardY = (int) (y * D);
        next = card(g, cardY, (int) (120 * D));
        g.setColor(new Color(0xFF, 0xF1, 0xE0));
        g.fillRoundRect((int) (14 * D), cardY, W - (int) (28 * D),
                (int) (120 * D), (int) (24 * D), (int) (24 * D));
        g.setColor(new Color(0xE0, 0x7B, 0x24));
        g.drawRoundRect((int) (14 * D), cardY, W - (int) (28 * D),
                (int) (120 * D), (int) (24 * D), (int) (24 * D));
        text(g, "⚠ レベル3大雨警報・雷注意報", 30, y + 32, 16,
                0x232F3E, true);
        text(g, "（南アルプス市）", 30, y + 56, 16, 0x232F3E, true);
        text(g, "山梨県では、26日夜遅くまで土砂災害", 30, y + 84, 13,
                0x232F3E, false);
        text(g, "に警戒してください。", 30, y + 106, 13, 0x232F3E, false);
        y = next / D;
        cardY = (int) (y * D);
        card(g, cardY, (int) (150 * D));
        text(g, "3℃", 118, y + 64, 52, 0x232F3E, true);
        text(g, "曇り　体感 -1℃", 30, y + 110, 16, 0x232F3E, false);
        text(g, "今日 5° / -3°", 30, y + 136, 16, 0x232F3E, false);
        tabBar(g, 0);
        g.dispose();
        return img;
    }
}
