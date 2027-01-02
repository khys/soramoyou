package io.github.khys.soramoyou;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;

import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/** All canvas drawing: weather icons, the hourly chart and both
 * home-screen widgets. Kept free of Android UI types beyond
 * Bitmap/Canvas/Paint so tools/preview can render the real code on
 * desktop stubs for worst-case checks. */
public final class Draw {
    private Draw() {}

    public static final int NAVY = 0xFF232F3E;
    public static final int GREY = 0xFF6B7684;
    public static final int BORDER = 0xFFDCE0E4;
    public static final int BLUE = 0xFF2E7FC2;
    public static final int ORANGE = 0xFFE07B24;
    public static final int SUN = 0xFFF2A93B;
    public static final int CLOUD = 0xFFB9C4CF;
    public static final int CLOUD_DARK = 0xFF8FA1B1;
    public static final int WIDGET_BG = 0xFF1D2129;
    public static final int WIDGET_TEXT = 0xFFF5F7FA;
    public static final int WIDGET_MUTED = 0xFFA8B0BC;
    public static final int WIDGET_BLUE = 0xFF7FB6E4;
    public static final int WIDGET_AMBER = 0xFFF2B544;

    private static Paint paint(int color) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(color);
        return p;
    }

    private static Paint textPaint(int color, float size, boolean bold,
                                   Paint.Align align) {
        Paint p = paint(color);
        p.setTextSize(size);
        p.setFakeBoldText(bold);
        p.setTextAlign(align);
        return p;
    }

    static String ellipsize(Paint p, String s, float maxWidth) {
        if (s == null) return "";
        if (p.measureText(s) <= maxWidth) return s;
        String suffix = "…";
        int end = s.length();
        while (end > 0
                && p.measureText(s.substring(0, end) + suffix) > maxWidth) {
            end--;
        }
        return s.substring(0, end) + suffix;
    }

    // ---------- weather icon ----------

    /** Draw a weather glyph centred at (cx, cy); size is its width. */
    public static void weatherIcon(Canvas c, float cx, float cy, float size,
                                   int weatherCode, boolean day) {
        weatherIcon(c, cx, cy, size, weatherCode, day, 0xFFFFFFFF);
    }

    public static void weatherIcon(Canvas c, float cx, float cy, float size,
                                   int weatherCode, boolean day,
                                   int background) {
        int kind = WeatherLogic.iconKind(weatherCode);
        float u = size / 100f;
        if (kind == 0) {
            if (day) sun(c, cx, cy, 30 * u);
            else moon(c, cx, cy, 30 * u, background);
            return;
        }
        if (kind == 1) {
            if (day) sun(c, cx - 22 * u, cy - 20 * u, 22 * u);
            else moon(c, cx - 24 * u, cy - 22 * u, 20 * u, background);
            cloud(c, cx + 8 * u, cy + 12 * u, 78 * u, CLOUD);
            return;
        }
        if (kind == 3) {
            cloud(c, cx, cy - 12 * u, 84 * u, CLOUD);
            Paint line = paint(CLOUD_DARK);
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeWidth(6 * u);
            line.setStrokeCap(Paint.Cap.ROUND);
            for (int i = 0; i < 3; i++) {
                float y = cy + (18 + i * 14) * u;
                float inset = (i % 2) * 10 * u;
                c.drawLine(cx - 34 * u + inset, y,
                        cx + 34 * u - inset, y, line);
            }
            return;
        }
        cloud(c, cx, cy - 10 * u, 88 * u,
                kind == 2 ? CLOUD : CLOUD_DARK);
        if (kind == 4) {
            Paint rain = paint(BLUE);
            rain.setStyle(Paint.Style.STROKE);
            rain.setStrokeWidth(7 * u);
            rain.setStrokeCap(Paint.Cap.ROUND);
            for (int i = -1; i <= 1; i++) {
                float x = cx + i * 26 * u;
                c.drawLine(x + 5 * u, cy + 24 * u, x - 5 * u, cy + 46 * u,
                        rain);
            }
        } else if (kind == 5) {
            Paint snow = paint(0xFF9CC8E8);
            for (int i = -1; i <= 1; i++) {
                float x = cx + i * 26 * u;
                float y = cy + 34 * u;
                c.drawCircle(x, y, 6 * u, snow);
                c.drawCircle(x + 8 * u, y + 16 * u, 5 * u, snow);
            }
        } else if (kind == 6) {
            Paint bolt = paint(SUN);
            Path path = new Path();
            path.moveTo(cx + 8 * u, cy + 16 * u);
            path.lineTo(cx - 14 * u, cy + 44 * u);
            path.lineTo(cx + 0 * u, cy + 44 * u);
            path.lineTo(cx - 8 * u, cy + 62 * u);
            path.lineTo(cx + 18 * u, cy + 34 * u);
            path.lineTo(cx + 4 * u, cy + 34 * u);
            path.close();
            c.drawPath(path, bolt);
        }
    }

    private static void sun(Canvas c, float cx, float cy, float r) {
        Paint rays = paint(SUN);
        rays.setStyle(Paint.Style.STROKE);
        rays.setStrokeWidth(r * 0.22f);
        rays.setStrokeCap(Paint.Cap.ROUND);
        for (int i = 0; i < 8; i++) {
            double a = Math.PI * i / 4;
            float x1 = cx + (float) Math.cos(a) * r * 1.25f;
            float y1 = cy + (float) Math.sin(a) * r * 1.25f;
            float x2 = cx + (float) Math.cos(a) * r * 1.6f;
            float y2 = cy + (float) Math.sin(a) * r * 1.6f;
            c.drawLine(x1, y1, x2, y2, rays);
        }
        c.drawCircle(cx, cy, r, paint(SUN));
    }

    private static void moon(Canvas c, float cx, float cy, float r,
                             int background) {
        c.drawCircle(cx, cy, r, paint(0xFFF2D38A));
        Paint cut = paint(background);
        c.drawCircle(cx + r * 0.55f, cy - r * 0.35f, r * 0.82f, cut);
    }

    private static void cloud(Canvas c, float cx, float cy, float width,
                              int color) {
        Paint p = paint(color);
        float r = width * 0.30f;
        c.drawCircle(cx - width * 0.24f, cy + r * 0.25f, r * 0.78f, p);
        c.drawCircle(cx + width * 0.02f, cy - r * 0.28f, r, p);
        c.drawCircle(cx + width * 0.28f, cy + r * 0.28f, r * 0.72f, p);
        c.drawRect(cx - width * 0.42f, cy + r * 0.1f,
                cx + width * 0.44f, cy + r * 0.95f, p);
    }

    // ---------- hourly chart (app, light card) ----------

    /** Temperature line + precipitation-probability bars. Hours are
     * drawn left to right; labels every 6 hours. */
    public static void hourlyChart(Canvas c, float x, float y, float w,
                                   float h, List<WeatherLogic.Hour> hours,
                                   float density, float fontScale) {
        hourlyChart(c, x, y, w, h, hours, density, fontScale, false);
    }

    /** Dark-theme variant: value/label/grid/bar colours follow the
     * card surface so the chart stays readable. The temperature line
     * (orange) and the widget drawing are unchanged. */
    public static void hourlyChart(Canvas c, float x, float y, float w,
                                   float h, List<WeatherLogic.Hour> hours,
                                   float density, float fontScale,
                                   boolean dark) {
        if (hours.isEmpty()) return;
        float labelH = 18 * density * fontScale;
        float topPad = 16 * density * fontScale;
        float chartH = h - labelH - topPad;
        float barZone = chartH * 0.34f;
        float lineZone = chartH - barZone;

        double min = Double.POSITIVE_INFINITY;
        double max = Double.NEGATIVE_INFINITY;
        for (WeatherLogic.Hour hour : hours) {
            if (!Double.isNaN(hour.temp)) {
                min = Math.min(min, hour.temp);
                max = Math.max(max, hour.temp);
            }
        }
        if (min == Double.POSITIVE_INFINITY) {
            min = 0;
            max = 10;
        }
        if (max - min < 4) {
            max += 2;
            min -= 2;
        }
        double pad = (max - min) * 0.12;
        max += pad;
        min -= pad;

        Paint grid = paint(dark ? 0xFF3A414A : 0xFFE7EBEF);
        grid.setStyle(Paint.Style.STROKE);
        grid.setStrokeWidth(Math.max(1f, density));
        float baseY = y + topPad + chartH;
        c.drawLine(x, baseY, x + w, baseY, grid);

        int n = hours.size();
        float step = n > 1 ? w / (n - 1) : w;

        // Probability bars (behind the line).
        Paint bar = paint(dark ? 0xFF4A7CA8 : 0xFF7FB6E4);
        float barW = Math.max(2f, Math.min(step * 0.55f, 10 * density));
        for (int i = 0; i < n; i++) {
            double prob = hours.get(i).precipProb;
            if (Double.isNaN(prob) || prob <= 0) continue;
            float cx = x + step * i;
            float bh = (float) (barZone * Math.min(100, prob) / 100.0);
            c.drawRect(cx - barW / 2, baseY - bh, cx + barW / 2, baseY, bar);
        }

        // Temperature line.
        Paint line = paint(ORANGE);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(2.4f * density);
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setStrokeJoin(Paint.Join.ROUND);
        Path path = new Path();
        boolean started = false;
        float maxX = 0, maxY = 0, minX = 0, minY = 0;
        double seenMax = Double.NEGATIVE_INFINITY;
        double seenMin = Double.POSITIVE_INFINITY;
        for (int i = 0; i < n; i++) {
            double t = hours.get(i).temp;
            if (Double.isNaN(t)) {
                started = false;
                continue;
            }
            float cx = x + step * i;
            float cy = y + topPad
                    + (float) ((max - t) / (max - min)) * lineZone;
            if (!started) {
                path.moveTo(cx, cy);
                started = true;
            } else {
                path.lineTo(cx, cy);
            }
            if (t > seenMax) {
                seenMax = t;
                maxX = cx;
                maxY = cy;
            }
            if (t < seenMin) {
                seenMin = t;
                minX = cx;
                minY = cy;
            }
        }
        c.drawPath(path, line);

        Paint value = textPaint(dark ? 0xFFF2F4F6 : NAVY,
                12 * density * fontScale, true,
                Paint.Align.CENTER);
        if (seenMax != Double.NEGATIVE_INFINITY) {
            c.drawText(WeatherLogic.temp(seenMax),
                    clamp(maxX, x + 16 * density, x + w - 16 * density),
                    Math.max(y + 12 * density * fontScale,
                            maxY - 6 * density), value);
        }
        if (seenMin != Double.POSITIVE_INFINITY && seenMin != seenMax) {
            c.drawText(WeatherLogic.temp(seenMin),
                    clamp(minX, x + 16 * density, x + w - 16 * density),
                    minY + 16 * density * fontScale, value);
        }

        Paint label = textPaint(dark ? 0xFFADB5BD : GREY,
                11 * density * fontScale, false,
                Paint.Align.CENTER);
        for (int i = 0; i < n; i++) {
            WeatherLogic.Hour hour = hours.get(i);
            if (i != 0 && hour.hour % 6 != 0 && i != n - 1) continue;
            float cx = clamp(x + step * i, x + 14 * density,
                    x + w - 14 * density);
            c.drawText(hour.hour + "時", cx, y + h - 4 * density, label);
        }
    }

    private static float clamp(float v, float lo, float hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    // ---------- widgets ----------

    public static Bitmap widgetMessage(int w, int h, String message) {
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        background(c, w, h);
        Paint p = textPaint(WIDGET_MUTED, h * 0.11f, false,
                Paint.Align.CENTER);
        String[] lines = message.split("\n");
        float lineH = h * 0.15f;
        float y = h / 2f - lineH * (lines.length - 1) / 2f;
        for (String line : lines) {
            c.drawText(ellipsize(p, line, w * 0.9f), w / 2f, y, p);
            y += lineH;
        }
        return bmp;
    }

    private static void background(Canvas c, int w, int h) {
        Paint bg = paint(WIDGET_BG);
        c.drawRoundRect(0, 0, w, h, h * 0.10f, h * 0.10f, bg);
    }

    /** 案A integrated clock. When drawTime is false the time area is
     * left blank for the RemoteViews TextClock overlay (minute
     * accuracy without waking the app); previews pass true.
     * Layout: main area (time/date/current + 6 days), then the
     * warning row while issued, then a fixed bottom bar holding the
     * next alarm (large, left) and the news launch pill (right).
     * The bar is always the bottom 18% so the RemoteViews tap zones
     * line up whether or not a warning is showing. */
    public static Bitmap widgetClock(int w, int h, String placeName,
                                     WeatherLogic.Forecast forecast,
                                     String dateLabel, String alarmLabel,
                                     String warning, boolean drawTime,
                                     String sampleTime) {
        return widgetClock(w, h, placeName, forecast, dateLabel,
                alarmLabel, warning, drawTime, sampleTime,
                WeatherLogic.ClockWidgetItems.all());
    }

    /** Clock widget with per-instance display items. Time and
     * current weather always show; turning an item off gives its
     * space to what remains instead of leaving a blank: no week
     * widens the left column to the full width, no date moves the
     * current line up and enlarges it, no alarm and no news drops
     * the bottom bar entirely. */
    public static Bitmap widgetClock(int w, int h, String placeName,
                                     WeatherLogic.Forecast forecast,
                                     String dateLabel, String alarmLabel,
                                     String warning, boolean drawTime,
                                     String sampleTime,
                                     WeatherLogic.ClockWidgetItems items) {
        if (items == null) items = WeatherLogic.ClockWidgetItems.all();
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        background(c, w, h);
        float barH = items.hasBar() ? h * 0.18f : 0;
        float warnH = !items.warning || warning == null
                || warning.isEmpty() ? 0 : h * 0.15f;
        float mainH = h - barH - warnH;
        float pad = w * 0.045f;
        float leftW = items.week ? w * 0.46f : w - pad;

        if (drawTime) {
            Paint time = textPaint(WIDGET_TEXT, mainH * 0.34f, true,
                    Paint.Align.LEFT);
            c.drawText(sampleTime, pad, mainH * 0.50f, time);
        }
        if (items.date) {
            Paint date = textPaint(WIDGET_TEXT, mainH * 0.092f, false,
                    Paint.Align.LEFT);
            c.drawText(ellipsize(date, dateLabel, leftW - pad),
                    pad, mainH * 0.74f, date);
        }

        WeatherLogic.Current cur = forecast == null ? null : forecast.current;
        // Without the date line the current weather takes its row
        // and grows; without the week it may use the full width.
        float nowSize = items.date ? mainH * 0.092f : mainH * 0.115f;
        float nowY = items.date ? mainH * 0.96f : mainH * 0.82f;
        Paint now = textPaint(WIDGET_TEXT, nowSize, !items.date,
                Paint.Align.LEFT);
        String nowLine = cur == null
                ? placeName + " 天気を取得中…"
                : placeName + " " + WeatherLogic.weatherName(cur.weatherCode)
                        + " " + WeatherLogic.tempC(cur.temp)
                        + " 体感" + WeatherLogic.tempC(cur.apparent);
        fitText(now, nowLine, leftW - pad, mainH * 0.070f);
        c.drawText(ellipsize(now, nowLine, leftW - pad),
                pad, nowY, now);

        if (items.week && forecast != null) {
            List<WeatherLogic.Day> days = forecast.days;
            int count = Math.min(6, days.size());
            float areaX = leftW + w * 0.01f;
            float colW = (w - areaX - pad * 0.6f) / Math.max(1, count);
            Calendar today = WeatherLogic.tokyoNow();
            String todayStr = WeatherLogic.dateString(today);
            for (int i = 0; i < count; i++) {
                WeatherLogic.Day d = days.get(i);
                float cx = areaX + colW * (i + 0.5f);
                Paint dow = textPaint(
                        d.date.equals(todayStr) ? WIDGET_AMBER : WIDGET_TEXT,
                        mainH * 0.088f, d.date.equals(todayStr),
                        Paint.Align.CENTER);
                c.drawText(WeatherLogic.weekdayLabel(d.date), cx,
                        mainH * 0.22f, dow);
                weatherIcon(c, cx, mainH * 0.46f, colW * 0.72f,
                        d.weatherCode, true, WIDGET_BG);
                Paint temps = textPaint(WIDGET_TEXT, mainH * 0.078f,
                        false, Paint.Align.CENTER);
                c.drawText(WeatherLogic.temp(d.high) + "/"
                                + WeatherLogic.temp(d.low),
                        cx, mainH * 0.76f, temps);
                Paint prob = textPaint(WIDGET_BLUE, mainH * 0.076f,
                        false, Paint.Align.CENTER);
                c.drawText(WeatherLogic.percent(d.precipProbMax), cx,
                        mainH * 0.96f, prob);
            }
        }
        drawWarning(c, w, mainH, warnH, warning);
        if (items.hasBar()) {
            drawClockBottomBar(c, w, h, barH, pad, alarmLabel, items);
        }
        return bmp;
    }

    /** Bottom bar of the clock widget: next alarm large on the left
     * (tap opens the alarm app), news launch pill on the right.
     * Either side can be off; the remaining side gets the width. */
    private static void drawClockBottomBar(Canvas c, int w, int h,
                                           float barH, float pad,
                                           String alarmLabel,
                                           WeatherLogic.ClockWidgetItems
                                                   items) {
        float top = h - barH;
        Paint divider = paint(0xFF333A46);
        divider.setStrokeWidth(Math.max(1.5f, barH * 0.02f));
        c.drawLine(pad, top, w - pad, top, divider);

        float cy = top + barH * 0.54f;
        if (items.alarm) {
            boolean hasAlarm = alarmLabel != null && !alarmLabel.isEmpty()
                    && !"なし".equals(alarmLabel);
            bellIcon(c, pad + barH * 0.26f, cy, barH * 0.52f,
                    hasAlarm ? WIDGET_AMBER : WIDGET_MUTED);
            Paint alarm = textPaint(hasAlarm ? WIDGET_TEXT : WIDGET_MUTED,
                    barH * 0.50f, hasAlarm, Paint.Align.LEFT);
            String alarmText = "アラーム "
                    + (alarmLabel == null || alarmLabel.isEmpty()
                            ? "なし" : alarmLabel);
            float alarmX = pad + barH * 0.62f;
            // Alarm tap zone is the left 60% of the bar, or the
            // whole bar when the news pill is off.
            float alarmRight = items.news ? w * 0.60f : w - pad;
            fitText(alarm, alarmText, alarmRight - alarmX, barH * 0.34f);
            c.drawText(ellipsize(alarm, alarmText, alarmRight - alarmX),
                    alarmX, cy + barH * 0.18f, alarm);
        }

        if (!items.news) return;
        // News pill, right-aligned; its tap zone is the right 38%.
        Paint news = textPaint(WIDGET_BLUE, barH * 0.46f, true,
                Paint.Align.LEFT);
        String newsText = "ニュース";
        float iconW = barH * 0.52f;
        float pillPad = barH * 0.30f;
        float pillW = pillPad * 2 + iconW + barH * 0.16f
                + news.measureText(newsText);
        float pillH = barH * 0.72f;
        float pillRight = w - pad;
        float pillLeft = pillRight - pillW;
        float pillTop = top + (barH - pillH) / 2f;
        Paint pill = paint(WIDGET_BLUE);
        pill.setStyle(Paint.Style.STROKE);
        pill.setStrokeWidth(Math.max(2f, barH * 0.035f));
        c.drawRoundRect(pillLeft, pillTop, pillRight, pillTop + pillH,
                pillH / 2f, pillH / 2f, pill);
        newspaperIcon(c, pillLeft + pillPad + iconW / 2f, cy,
                iconW, WIDGET_BLUE);
        c.drawText(newsText,
                pillLeft + pillPad + iconW + barH * 0.16f,
                cy + barH * 0.17f, news);
    }

    /** Simple bell glyph centred at (cx, cy); size is its height. */
    private static void bellIcon(Canvas c, float cx, float cy,
                                 float size, int color) {
        float u = size / 100f;
        Paint p = paint(color);
        Path body = new Path();
        body.moveTo(cx - 34 * u, cy + 26 * u);
        body.lineTo(cx - 22 * u, cy + 6 * u);
        body.lineTo(cx - 22 * u, cy - 14 * u);
        body.quadTo(cx - 22 * u, cy - 38 * u, cx, cy - 38 * u);
        body.quadTo(cx + 22 * u, cy - 38 * u, cx + 22 * u, cy - 14 * u);
        body.lineTo(cx + 22 * u, cy + 6 * u);
        body.lineTo(cx + 34 * u, cy + 26 * u);
        body.close();
        c.drawPath(body, p);
        c.drawCircle(cx, cy - 44 * u, 7 * u, p);
        c.drawCircle(cx, cy + 40 * u, 9 * u, p);
    }

    /** Simple newspaper glyph centred at (cx, cy); size is its width. */
    private static void newspaperIcon(Canvas c, float cx, float cy,
                                      float size, int color) {
        float u = size / 100f;
        Paint outline = paint(color);
        outline.setStyle(Paint.Style.STROKE);
        outline.setStrokeWidth(9 * u);
        c.drawRoundRect(cx - 42 * u, cy - 36 * u, cx + 30 * u,
                cy + 36 * u, 8 * u, 8 * u, outline);
        Paint line = paint(color);
        line.setStrokeWidth(8 * u);
        line.setStrokeCap(Paint.Cap.ROUND);
        c.drawLine(cx - 28 * u, cy - 18 * u, cx + 16 * u,
                cy - 18 * u, line);
        c.drawLine(cx - 28 * u, cy, cx + 16 * u, cy, line);
        c.drawLine(cx - 28 * u, cy + 18 * u, cx + 2 * u,
                cy + 18 * u, line);
        // Folded edge on the right.
        c.drawLine(cx + 42 * u, cy - 24 * u, cx + 42 * u,
                cy + 36 * u, line);
    }

    /** 案B weather-focused widget: current + next 6 hours. */
    public static Bitmap widgetWeather(int w, int h, String placeName,
                                       WeatherLogic.Forecast forecast,
                                       String warning) {
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        background(c, w, h);
        float warnH = warning == null || warning.isEmpty() ? 0 : h * 0.16f;
        float contentH = h - warnH;
        float pad = w * 0.045f;
        float leftW = w * 0.44f;
        WeatherLogic.Current cur = forecast == null ? null : forecast.current;

        Paint title = textPaint(WIDGET_TEXT, contentH * 0.122f, true,
                Paint.Align.LEFT);
        String titleLine = cur == null
                ? placeName
                : placeName + " " + WeatherLogic.tempC(cur.temp) + " "
                        + WeatherLogic.weatherName(cur.weatherCode);
        fitText(title, titleLine, leftW - pad, contentH * 0.085f);
        c.drawText(ellipsize(title, titleLine, leftW - pad),
                pad, contentH * 0.34f, title);

        Paint detail = textPaint(WIDGET_MUTED, contentH * 0.072f, false,
                Paint.Align.LEFT);
        String detailLine = cur == null
                ? "天気を取得中…"
                : "体感 " + WeatherLogic.tempC(cur.apparent)
                        + "　湿度 " + WeatherLogic.percent(cur.humidity)
                        + "　" + WeatherLogic.windDirection(cur.windDir)
                        + " " + (Double.isNaN(cur.windSpeed)
                                ? "--" : Math.round(cur.windSpeed)) + "km/h";
        fitText(detail, detailLine, leftW - pad, contentH * 0.056f);
        c.drawText(ellipsize(detail, detailLine, leftW - pad),
                pad, contentH * 0.58f, detail);

        Paint hint = textPaint(WIDGET_MUTED, contentH * 0.070f, false,
                Paint.Align.LEFT);
        c.drawText("タップでアプリを開く", pad, contentH * 0.84f, hint);

        if (forecast != null) {
            List<WeatherLogic.Hour> upcoming =
                    forecast.upcoming(6, WeatherLogic.tokyoNow());
            int count = Math.max(1, upcoming.size());
            float areaX = leftW + w * 0.01f;
            float colW = (w - areaX - pad * 0.6f) / count;
            for (int i = 0; i < upcoming.size(); i++) {
                WeatherLogic.Hour hour = upcoming.get(i);
                float cx = areaX + colW * (i + 0.5f);
                Paint at = textPaint(WIDGET_TEXT, contentH * 0.075f,
                        false, Paint.Align.CENTER);
                c.drawText(hour.hour + "時", cx, contentH * 0.20f, at);
                weatherIcon(c, cx, contentH * 0.42f, colW * 0.72f,
                        hour.weatherCode, hour.day, WIDGET_BG);
                Paint temp = textPaint(WIDGET_TEXT, contentH * 0.082f,
                        true, Paint.Align.CENTER);
                c.drawText(WeatherLogic.temp(hour.temp), cx,
                        contentH * 0.72f, temp);
                Paint prob = textPaint(WIDGET_BLUE, contentH * 0.064f,
                        false, Paint.Align.CENTER);
                c.drawText(WeatherLogic.percent(hour.precipProb), cx,
                        contentH * 0.90f, prob);
            }
        }
        drawWarning(c, w, contentH, warnH, warning);
        return bmp;
    }

    private static void fitText(Paint p, String s, float maxWidth,
                                float minSize) {
        while (p.getTextSize() > minSize
                && p.measureText(s) > maxWidth) {
            p.setTextSize(p.getTextSize() * 0.94f);
        }
    }

    /** Warning row occupying [top, top + warnH]. */
    private static void drawWarning(Canvas c, int w, float top,
                                    float warnH, String warning) {
        if (warnH <= 0 || warning == null || warning.isEmpty()) return;
        float pad = w * 0.045f;
        Paint p = textPaint(WIDGET_AMBER, warnH * 0.62f, true,
                Paint.Align.LEFT);
        c.drawText(ellipsize(p, "⚠ " + warning, w - pad * 2),
                pad, top + warnH * 0.72f, p);
    }

    public static String dateLabelNow() {
        Calendar now = WeatherLogic.tokyoNow();
        return String.format(Locale.JAPAN, "%d/%d(%s)",
                now.get(Calendar.MONTH) + 1,
                now.get(Calendar.DAY_OF_MONTH),
                WeatherLogic.weekdayLabel(WeatherLogic.dateString(now)));
    }
}
