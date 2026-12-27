package io.github.khys.soramoyou;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Canvas;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** そら模様 main screen: 天気 / 雨雲 / 防災 / 地点・設定 tabs.
 * Flat white cards, thin grey border, no elevation shadows. */
public class MainActivity extends Activity {
    static final String EXTRA_TAB = "tab";
    private static final int REQ_LOCATION = 10;
    private static final String[] TAB_NAMES =
            {"天気", "雨雲", "防災", "地点・設定"};

    private final ScrollView[] tabScrolls = new ScrollView[4];
    private final LinearLayout[] tabBodies = new LinearLayout[4];
    private final TextView[] tabButtons = new TextView[4];
    private int currentTab = 0;

    private WeatherLogic.Place shownPlace;
    private WeatherLogic.Forecast forecast;
    private long fetchedAt;
    private boolean loading;
    private String loadError;
    private boolean hourly48;
    private String expandedDate;
    private LinearLayout diagCard;

    // Disaster state (warnings / typhoon / quake / tsunami).
    private JmaData.WarningInfo warningInfo;
    private String warningError;
    private boolean warningLoading;
    private String warningPlaceKey;
    private List<JmaData.Typhoon> typhoons;
    private String typhoonError;
    private boolean typhoonLoading;
    private long typhoonsFetchedAt;
    private List<JmaData.Quake> quakes;
    private String quakeError;
    private boolean quakeLoading;
    private long quakesFetchedAt;
    private String expandedQuakeEid;
    private JmaData.QuakeDetail quakeDetail;
    private String quakeDetailError;
    private JmaData.TsunamiInfo tsunami;
    private String tsunamiError;

    // Radar state.
    private MapView radarMap;
    private List<JmaData.RadarFrame> radarFrames;
    private int radarIndex = -1;
    private boolean radarLoading;
    private String radarError;
    private boolean radarPlaying;
    private TextView radarTimeLabel;
    private SeekBar radarSeek;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        buildUi();
        selectTab(tabIndex(getIntent()));
        loadSelectedPlace(false);
        loadDisaster(false);
        WidgetSupport.updateAll(this, true);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        selectTab(tabIndex(intent));
    }

    @Override
    protected void onResume() {
        super.onResume();
        buildSettingsTab();
        ReportDispatch.setUiListener(diagListener);
        scheduleRadarRefresh();
    }

    @Override
    protected void onPause() {
        ReportDispatch.clearUiListener(diagListener);
        handler.removeCallbacks(radarRefreshRunnable);
        stopRadarPlayback();
        super.onPause();
    }

    private final ReportDispatch.Done diagListener =
            (ok, message) -> runOnUiThread(this::buildSettingsTab);

    private int tabIndex(Intent intent) {
        String tab = intent == null ? null : intent.getStringExtra(EXTRA_TAB);
        if ("radar".equals(tab)) return 1;
        if ("disaster".equals(tab)) return 2;
        if ("settings".equals(tab)) return 3;
        return 0;
    }

    // ---------- shell ----------

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFFF7F8FA);
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            v.setPadding(0, insets.getSystemWindowInsetTop(), 0,
                    insets.getSystemWindowInsetBottom());
            return insets;
        });

        FrameLayout content = new FrameLayout(this);
        content.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        for (int i = 0; i < 4; i++) {
            ScrollView scroll = new ScrollView(this);
            scroll.setFillViewport(true);
            LinearLayout body = new LinearLayout(this);
            body.setOrientation(LinearLayout.VERTICAL);
            body.setPadding(0, dp(8), 0, dp(20));
            scroll.addView(body);
            tabScrolls[i] = scroll;
            tabBodies[i] = body;
            content.addView(scroll);
        }
        root.addView(content);
        root.addView(buildTabBar());
        setContentView(root);
        buildRadarTab();
        buildDisasterTab();
        buildSettingsTab();
    }

    private View buildTabBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setBackgroundColor(0xFFFFFFFF);
        bar.setElevation(0);
        // Top hairline via a 1dp divider above the buttons.
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        View divider = new View(this);
        divider.setBackgroundColor(Draw.BORDER);
        divider.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1))));
        wrap.addView(divider);
        wrap.addView(bar);
        for (int i = 0; i < TAB_NAMES.length; i++) {
            final int index = i;
            TextView button = text(TAB_NAMES[i], 14, Draw.GREY, false);
            button.setGravity(Gravity.CENTER);
            button.setPadding(dp(4), dp(16), dp(4), dp(16));
            button.setLayoutParams(new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            button.setClickable(true);
            button.setFocusable(true);
            button.setContentDescription(TAB_NAMES[i] + "タブ");
            button.setSingleLine(true);
            button.setAutoSizeTextTypeUniformWithConfiguration(
                    10, 14, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
            button.setOnClickListener(v -> selectTab(index));
            tabButtons[i] = button;
            bar.addView(button);
        }
        return wrap;
    }

    private void selectTab(int index) {
        currentTab = index;
        for (int i = 0; i < 4; i++) {
            tabScrolls[i].setVisibility(
                    i == index ? View.VISIBLE : View.GONE);
            tabButtons[i].setTextColor(
                    i == index ? Draw.NAVY : Draw.GREY);
            tabButtons[i].setTypeface(i == index
                    ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            tabButtons[i].setBackgroundColor(
                    i == index ? 0xFFEDF2F7 : 0xFFFFFFFF);
        }
        if (index == 1) ensureRadar();
        if (index == 2) loadDisaster(false);
        if (index == 3) buildSettingsTab();
    }

    // ---------- shared widgets ----------

    private TextView text(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private LinearLayout card() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFFFFFFFF);
        bg.setCornerRadius(dp(12));
        bg.setStroke(Math.max(1, dp(1)), Draw.BORDER);
        l.setBackground(bg);
        l.setElevation(0);
        l.setPadding(dp(16), dp(14), dp(16), dp(14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(14), dp(7), dp(14), dp(7));
        l.setLayoutParams(lp);
        return l;
    }

    private Button button(String label, boolean primary) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(15);
        b.setStateListAnimator(null);
        b.setElevation(0);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(9));
        if (primary) {
            bg.setColor(Draw.NAVY);
            b.setTextColor(0xFFFFFFFF);
        } else {
            bg.setColor(0xFFF2F4F6);
            bg.setStroke(Math.max(1, dp(1)), Draw.BORDER);
            b.setTextColor(Draw.NAVY);
        }
        b.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        lp.setMargins(0, dp(6), 0, dp(6));
        b.setLayoutParams(lp);
        return b;
    }

    private TextView sectionTitle(String s) {
        TextView t = text(s, 17, Draw.NAVY, true);
        t.setPadding(0, 0, 0, dp(6));
        return t;
    }

    private TextView note(String s) {
        TextView t = text(s, 13, Draw.GREY, false);
        t.setLineSpacing(0, 1.35f);
        return t;
    }

    private View iconView(int weatherCode, boolean day, int sizeDp) {
        View v = new View(this) {
            @Override
            protected void onDraw(Canvas canvas) {
                Draw.weatherIcon(canvas, getWidth() / 2f,
                        getHeight() / 2f,
                        Math.min(getWidth(), getHeight()) * 0.92f,
                        weatherCode, day);
            }
        };
        v.setLayoutParams(new LinearLayout.LayoutParams(
                dp(sizeDp), dp(sizeDp)));
        v.setContentDescription(WeatherLogic.weatherName(weatherCode));
        return v;
    }

    // ---------- weather tab ----------

    private void loadSelectedPlace(boolean force) {
        WeatherLogic.Place place = WeatherData.selectedPlace(this);
        shownPlace = place;
        forecast = null;
        fetchedAt = 0;
        loadError = null;
        if (place != null) {
            String json = WeatherData.cachedJson(this, place);
            if (json != null) {
                try {
                    forecast = WeatherData.parse(json);
                    fetchedAt = WeatherData.cachedAt(this, place);
                } catch (Exception ignored) {
                    forecast = null;
                }
            }
        }
        buildWeatherTab();
        if (radarMap != null && place != null) {
            radarMap.setCenter(place.lat, place.lon, radarMap.zoom());
            radarMap.setMarker(place.lat, place.lon);
        }
        if (place != null && (force
                || !WeatherData.cacheIsFresh(this, place))) {
            fetch(place);
        }
    }

    private void fetch(WeatherLogic.Place place) {
        loading = true;
        buildWeatherTab();
        new Thread(() -> {
            try {
                String json = WeatherData.fetchAndCache(this, place);
                WeatherLogic.Forecast parsed = WeatherData.parse(json);
                runOnUiThread(() -> {
                    loading = false;
                    if (shownPlace != null
                            && shownPlace.id.equals(place.id)) {
                        forecast = parsed;
                        fetchedAt = WeatherData.cachedAt(this, place);
                        loadError = null;
                        buildWeatherTab();
                    }
                    WidgetSupport.updateAll(this, false);
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    loading = false;
                    if (shownPlace != null
                            && shownPlace.id.equals(place.id)) {
                        loadError = e.getClass().getSimpleName();
                        buildWeatherTab();
                    }
                });
            }
        }).start();
    }

    private void buildWeatherTab() {
        LinearLayout body = tabBodies[0];
        if (body == null) return;
        body.removeAllViews();

        // Header: place + update time
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(16), dp(4), dp(16), dp(2));
        String title = shownPlace == null ? "そら模様"
                : shownPlace.shortLabel();
        TextView titleView = text(title, 24, Draw.NAVY, true);
        titleView.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        titleView.setSingleLine(true);
        titleView.setEllipsize(android.text.TextUtils.TruncateAt.END);
        header.addView(titleView);
        String updated = loading ? "更新中…"
                : fetchedAt > 0
                        ? new SimpleDateFormat("HH:mm", Locale.JAPAN)
                                .format(new Date(fetchedAt)) + "更新"
                        : "";
        TextView updatedView = text(updated, 13, Draw.GREY, false);
        updatedView.setSingleLine(true);
        header.addView(updatedView);
        body.addView(header);

        body.addView(buildPlaceChips());
        View typhoonBanner = buildTyphoonBanner();
        if (typhoonBanner != null) body.addView(typhoonBanner);
        View warningBanner = buildWarningBanner();
        if (warningBanner != null) body.addView(warningBanner);

        if ("current".equals(WeatherData.selectedPlaceId(this))
                && (shownPlace == null || !shownPlace.current)) {
            LinearLayout warn = card();
            warn.addView(text("現在地を取得できません", 16, Draw.NAVY, true));
            warn.addView(note(WeatherData.hasLocationPermission(this)
                    ? "位置情報がまだ取得できていません。登録地点の天気を表示しています。"
                    : "位置情報の許可がないため、登録地点の天気を表示しています。"));
            if (!WeatherData.hasLocationPermission(this)) {
                Button perm = button("位置情報を許可する", true);
                perm.setOnClickListener(v -> requestPermissions(
                        new String[]{
                                Manifest.permission.ACCESS_COARSE_LOCATION},
                        REQ_LOCATION));
                warn.addView(perm);
            }
            body.addView(warn);
        }

        if (forecast == null) {
            LinearLayout empty = card();
            empty.addView(text(loading ? "天気を取得中…"
                    : "天気を取得できませんでした", 17, Draw.NAVY, true));
            if (!loading) {
                empty.addView(note(
                        "通信環境を確認して、もう一度お試しください。"));
                Button retry = button("再試行", true);
                retry.setOnClickListener(v -> loadSelectedPlace(true));
                empty.addView(retry);
            }
            body.addView(empty);
        } else {
            if (loadError != null) {
                LinearLayout stale = card();
                stale.addView(text("更新できませんでした", 15,
                        Draw.NAVY, true));
                stale.addView(note((fetchedAt > 0
                        ? new SimpleDateFormat("M/d HH:mm", Locale.JAPAN)
                                .format(new Date(fetchedAt)) + "時点の"
                        : "前回の") + "予報を表示しています。"));
                Button retry = button("再試行", false);
                retry.setOnClickListener(v -> loadSelectedPlace(true));
                stale.addView(retry);
                body.addView(stale);
            }
            body.addView(buildCurrentCard());
            body.addView(buildHourlyCard());
            body.addView(buildWeeklyCard());
        }

        TextView attribution = note(
                "天気データ: Open-Meteo (CC BY 4.0)　モデル: "
                        + WeatherLogic.modelLabel(WeatherData.model(this)));
        attribution.setPadding(dp(16), dp(8), dp(16), 0);
        attribution.setClickable(true);
        attribution.setOnClickListener(v -> openUrl(
                "https://open-meteo.com/"));
        body.addView(attribution);
    }

    private View buildPlaceChips() {
        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(dp(14), dp(6), dp(14), dp(2));
        String selected = WeatherData.selectedPlaceId(this);
        if (WeatherData.useCurrentLocation(this)) {
            row.addView(chip("現在地", "current".equals(selected),
                    () -> selectPlace("current")));
        }
        for (WeatherLogic.Place place : WeatherData.places(this)) {
            row.addView(chip(place.shortLabel(),
                    place.id.equals(selected),
                    () -> selectPlace(place.id)));
        }
        scroll.addView(row);
        return scroll;
    }

    private TextView chip(String label, boolean selected, Runnable action) {
        TextView chip = text(label, 14,
                selected ? 0xFFFFFFFF : Draw.NAVY, selected);
        chip.setGravity(Gravity.CENTER);
        chip.setPadding(dp(14), dp(8), dp(14), dp(8));
        chip.setSingleLine(true);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(18));
        bg.setColor(selected ? Draw.NAVY : 0xFFFFFFFF);
        bg.setStroke(Math.max(1, dp(1)),
                selected ? Draw.NAVY : Draw.BORDER);
        chip.setBackground(bg);
        chip.setElevation(0);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, dp(8), 0);
        chip.setLayoutParams(lp);
        chip.setClickable(true);
        chip.setFocusable(true);
        chip.setOnClickListener(v -> action.run());
        return chip;
    }

    private void selectPlace(String id) {
        WeatherData.setSelectedPlaceId(this, id);
        expandedDate = null;
        warningInfo = null;
        warningError = null;
        loadWarnings();
        if ("current".equals(id)
                && !WeatherData.hasLocationPermission(this)) {
            requestPermissions(new String[]{
                    Manifest.permission.ACCESS_COARSE_LOCATION},
                    REQ_LOCATION);
        }
        loadSelectedPlace(false);
    }

    private View buildCurrentCard() {
        LinearLayout card = card();
        WeatherLogic.Current cur = forecast.current;
        WeatherLogic.Day today = forecast.today(WeatherLogic.tokyoNow());
        if (cur == null) {
            card.addView(text("現在の天気は取得できませんでした", 16,
                    Draw.NAVY, true));
            return card;
        }
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(iconView(cur.weatherCode, cur.day, 76));
        TextView temp = text(WeatherLogic.tempC(cur.temp), 52,
                Draw.NAVY, true);
        temp.setPadding(dp(8), 0, 0, 0);
        top.addView(temp);
        card.addView(top);

        StringBuilder line1 = new StringBuilder(
                WeatherLogic.weatherName(cur.weatherCode));
        line1.append("　体感 ").append(WeatherLogic.tempC(cur.apparent));
        if (today != null) {
            line1.append("　今日 ").append(WeatherLogic.temp(today.high))
                    .append(" / ").append(WeatherLogic.temp(today.low));
        }
        TextView l1 = text(line1.toString(), 16, Draw.NAVY, false);
        l1.setPadding(0, dp(4), 0, 0);
        card.addView(l1);

        StringBuilder line2 = new StringBuilder();
        line2.append("湿度 ").append(WeatherLogic.percent(cur.humidity));
        String dir = WeatherLogic.windDirection(cur.windDir);
        if (!dir.isEmpty() && !Double.isNaN(cur.windSpeed)) {
            line2.append("　").append(dir).append("の風 ")
                    .append(Math.round(cur.windSpeed)).append("km/h");
        }
        if (!Double.isNaN(cur.pressure)) {
            line2.append("　").append(Math.round(cur.pressure))
                    .append("hPa");
        }
        TextView l2 = text(line2.toString(), 14, Draw.GREY, false);
        l2.setPadding(0, dp(2), 0, 0);
        card.addView(l2);
        return card;
    }

    private View buildHourlyCard() {
        LinearLayout card = card();
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = sectionTitle(
                "時間ごと（" + (hourly48 ? 48 : 24) + "時間）");
        title.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        header.addView(title);
        TextView toggle = text(hourly48 ? "24時間" : "48時間", 14,
                Draw.BLUE, true);
        toggle.setPadding(dp(10), dp(6), dp(2), dp(6));
        toggle.setSingleLine(true);
        toggle.setClickable(true);
        toggle.setFocusable(true);
        toggle.setContentDescription(
                hourly48 ? "24時間表示に切り替え" : "48時間表示に切り替え");
        toggle.setOnClickListener(v -> {
            hourly48 = !hourly48;
            buildWeatherTab();
        });
        header.addView(toggle);
        card.addView(header);

        final List<WeatherLogic.Hour> hours =
                forecast.upcoming(hourly48 ? 48 : 24,
                        WeatherLogic.tokyoNow());
        View chart = new View(this) {
            @Override
            protected void onDraw(Canvas canvas) {
                float density =
                        getResources().getDisplayMetrics().density;
                float fontScale =
                        getResources().getConfiguration().fontScale;
                Draw.hourlyChart(canvas, dp(4), 0, getWidth() - dp(8),
                        getHeight(), hours, density, fontScale);
            }
        };
        chart.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(170)));
        chart.setContentDescription("時間ごとの気温と降水確率のグラフ");
        card.addView(chart);
        card.addView(note("線＝気温、棒＝降水確率"));
        return card;
    }

    private View buildWeeklyCard() {
        LinearLayout card = card();
        card.addView(sectionTitle("週間予報"));
        List<WeatherLogic.Day> days = forecast.days;
        int count = Math.min(7, days.size());
        String today = WeatherLogic.dateString(WeatherLogic.tokyoNow());
        for (int i = 0; i < count; i++) {
            WeatherLogic.Day day = days.get(i);
            card.addView(weeklyRow(day, day.date.equals(today)));
            if (day.date.equals(expandedDate)) {
                card.addView(expandedHours(day));
            }
            if (i < count - 1) {
                View divider = new View(this);
                divider.setBackgroundColor(0xFFE7EBEF);
                divider.setLayoutParams(new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        Math.max(1, dp(1))));
                card.addView(divider);
            }
        }
        return card;
    }

    private View weeklyRow(WeatherLogic.Day day, boolean isToday) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(8), 0, dp(8));
        row.setClickable(true);
        row.setFocusable(true);
        boolean expanded = day.date.equals(expandedDate);
        row.setContentDescription(WeatherLogic.dateLabel(day.date) + " "
                + WeatherLogic.weatherName(day.weatherCode)
                + "。タップで時間ごとを" + (expanded ? "閉じる" : "開く"));

        LinearLayout dateBox = new LinearLayout(this);
        dateBox.setOrientation(LinearLayout.VERTICAL);
        dateBox.setLayoutParams(new LinearLayout.LayoutParams(
                dp(64), ViewGroup.LayoutParams.WRAP_CONTENT));
        String md = day.date.length() >= 10
                ? Integer.parseInt(day.date.substring(5, 7)) + "/"
                        + Integer.parseInt(day.date.substring(8, 10))
                : day.date;
        dateBox.addView(text(md, 15, Draw.NAVY, isToday));
        dateBox.addView(text(WeatherLogic.weekdayLabel(day.date)
                + (isToday ? "・今日" : ""), 12, Draw.GREY, false));
        row.addView(dateBox);
        row.addView(iconView(day.weatherCode, true, 34));

        LinearLayout middle = new LinearLayout(this);
        middle.setOrientation(LinearLayout.VERTICAL);
        middle.setPadding(dp(8), 0, dp(4), 0);
        middle.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView name = text(WeatherLogic.weatherName(day.weatherCode),
                15, Draw.NAVY, false);
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        middle.addView(name);
        middle.addView(text("降水 "
                + WeatherLogic.percent(day.precipProbMax), 13,
                Draw.GREY, false));
        row.addView(middle);

        TextView temps = text(WeatherLogic.temp(day.high) + " / "
                + WeatherLogic.temp(day.low), 16, Draw.NAVY, true);
        row.addView(temps);
        TextView chevron = text(expanded ? "⌃" : "⌄", 16, Draw.GREY,
                false);
        chevron.setPadding(dp(8), 0, 0, 0);
        row.addView(chevron);

        row.setOnClickListener(v -> {
            expandedDate = expanded ? null : day.date;
            buildWeatherTab();
        });
        return row;
    }

    private View expandedHours(WeatherLogic.Day day) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFFF7F8FA);
        bg.setCornerRadius(dp(9));
        bg.setStroke(Math.max(1, dp(1)), 0xFFE7EBEF);
        box.setBackground(bg);
        box.setElevation(0);
        box.setPadding(dp(12), dp(8), dp(12), dp(8));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(2), 0, dp(8));
        box.setLayoutParams(lp);

        if (!day.sunrise.isEmpty() || !day.sunset.isEmpty()) {
            box.addView(note("日の出 " + day.sunrise
                    + "　日の入り " + day.sunset));
        }
        List<WeatherLogic.Hour> hours = forecast.hoursOf(day.date);
        if (hours.isEmpty()) {
            box.addView(note("この日の時間ごとの予報はありません。"));
            return box;
        }
        for (WeatherLogic.Hour hour : hours) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, dp(3), 0, dp(3));
            TextView at = text(hour.hour + "時", 14, Draw.NAVY, false);
            at.setLayoutParams(new LinearLayout.LayoutParams(
                    dp(48), ViewGroup.LayoutParams.WRAP_CONTENT));
            row.addView(at);
            row.addView(iconView(hour.weatherCode, hour.day, 26));
            TextView detail = text(
                    WeatherLogic.tempC(hour.temp) + "　降水確率 "
                            + WeatherLogic.percent(hour.precipProb)
                            + (Double.isNaN(hour.precipMm)
                                    || hour.precipMm <= 0 ? ""
                                    : "　" + String.format(Locale.JAPAN,
                                            "%.1fmm", hour.precipMm)),
                    14, Draw.NAVY, false);
            detail.setPadding(dp(8), 0, 0, 0);
            detail.setLayoutParams(new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            row.addView(detail);
            box.addView(row);
        }
        return box;
    }

    // ---------- banners on the weather tab ----------

    private View bannerCard(String title, String bodyText, int bgColor,
                            int borderColor, int titleColor) {
        LinearLayout card = card();
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(bgColor);
        bg.setCornerRadius(dp(12));
        bg.setStroke(Math.max(1, dp(1)), borderColor);
        card.setBackground(bg);
        TextView t = text(title, 16, titleColor, true);
        card.addView(t);
        if (bodyText != null && !bodyText.isEmpty()) {
            TextView b = text(bodyText, 13, Draw.NAVY, false);
            b.setPadding(0, dp(3), 0, 0);
            b.setLineSpacing(0, 1.35f);
            card.addView(b);
        }
        card.setClickable(true);
        card.setFocusable(true);
        card.setContentDescription(title + "。タップで防災タブを開く");
        card.setOnClickListener(v -> selectTab(2));
        return card;
    }

    private View buildWarningBanner() {
        if (warningInfo == null || warningInfo.codes.isEmpty()) {
            return null;
        }
        int severity = DisasterLogic.maxSeverity(warningInfo.codes);
        int bg = severity >= 3 ? 0xFFFDECEA
                : severity == 2 ? 0xFFFFF1E0 : 0xFFFFF8E1;
        int border = severity >= 3 ? 0xFFB3261E
                : severity == 2 ? 0xFFE07B24 : 0xFFD9A400;
        String title = "⚠ "
                + DisasterLogic.warningSummary(warningInfo.codes)
                + "（" + warningInfo.areaName + "）";
        return bannerCard(title, warningInfo.headline, bg, border,
                severity >= 3 ? 0xFFB3261E : Draw.NAVY);
    }

    private View buildTyphoonBanner() {
        if (typhoons == null || shownPlace == null) return null;
        for (JmaData.Typhoon typhoon : typhoons) {
            List<double[]> centers = new ArrayList<>();
            List<Integer> hours = new ArrayList<>();
            for (JmaData.TyphoonPoint point : typhoon.points) {
                centers.add(new double[]{point.lat, point.lon});
                hours.add(point.advancedHours);
            }
            int approach = DisasterLogic.approachHours(
                    shownPlace.lat, shownPlace.lon, centers, hours);
            if (approach < 0) continue;
            String name = typhoonTitle(typhoon);
            String title = approach == 0
                    ? "🌀 " + name + "接近中"
                    : "🌀 " + name + "が" + approach
                            + "時間後に接近する見込み";
            JmaData.TyphoonPoint analysis = typhoon.analysis();
            String bodyText = analysis == null ? ""
                    : analysis.location + "　中心気圧 "
                            + analysis.pressure + "hPa　最大風速 "
                            + analysis.windMs + "m/s";
            return bannerCard(title, bodyText, 0xFFE8F0FE, Draw.BLUE,
                    Draw.NAVY);
        }
        return null;
    }

    private String typhoonTitle(JmaData.Typhoon typhoon) {
        StringBuilder sb = new StringBuilder();
        if (typhoon.number > 0) {
            sb.append("台風").append(typhoon.number).append("号");
        } else if (!typhoon.categoryJp.isEmpty()) {
            sb.append(typhoon.categoryJp);
        } else {
            sb.append("台風");
        }
        if (!typhoon.nameJp.isEmpty()) {
            sb.append("（").append(typhoon.nameJp).append("）");
        }
        return sb.toString();
    }

    // ---------- disaster loading ----------

    private void loadDisaster(boolean force) {
        loadWarnings();
        loadTyphoons(force);
        loadQuakes(force);
        loadTsunami(force);
    }

    private void loadWarnings() {
        WeatherLogic.Place place = WeatherData.selectedPlace(this);
        if (place == null) return;
        String key = place.id + "@"
                + String.format(Locale.US, "%.3f,%.3f",
                        place.lat, place.lon);
        if (warningLoading && key.equals(warningPlaceKey)) return;
        warningLoading = true;
        warningPlaceKey = key;
        new Thread(() -> {
            try {
                JmaData.WarningInfo info =
                        JmaData.fetchWarnings(this, place);
                runOnUiThread(() -> {
                    warningLoading = false;
                    if (key.equals(warningPlaceKey)) {
                        warningInfo = info;
                        warningError = null;
                        buildWeatherTab();
                        buildDisasterTab();
                    }
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    warningLoading = false;
                    if (key.equals(warningPlaceKey)) {
                        warningError = e.getClass().getSimpleName();
                        buildDisasterTab();
                    }
                });
            }
        }).start();
    }

    private void loadTyphoons(boolean force) {
        if (typhoonLoading) return;
        if (typhoons == null) {
            typhoons = JmaData.cachedTyphoons(this);
            typhoonsFetchedAt = JmaData.typhoonsCachedAt(this);
        }
        if (!force && typhoons != null
                && System.currentTimeMillis() - typhoonsFetchedAt
                        < 30L * 60 * 1000) {
            buildWeatherTab();
            return;
        }
        typhoonLoading = true;
        new Thread(() -> {
            try {
                List<JmaData.Typhoon> fetched =
                        JmaData.fetchTyphoons(this);
                runOnUiThread(() -> {
                    typhoonLoading = false;
                    typhoons = fetched;
                    typhoonError = null;
                    typhoonsFetchedAt = System.currentTimeMillis();
                    buildWeatherTab();
                    buildDisasterTab();
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    typhoonLoading = false;
                    typhoonError = e.getClass().getSimpleName();
                    buildDisasterTab();
                });
            }
        }).start();
    }

    private void loadQuakes(boolean force) {
        if (quakeLoading) return;
        if (quakes == null) {
            quakes = JmaData.cachedQuakes(this);
            quakesFetchedAt = JmaData.quakesCachedAt(this);
        }
        if (!force && quakes != null
                && System.currentTimeMillis() - quakesFetchedAt
                        < 10L * 60 * 1000) {
            return;
        }
        quakeLoading = true;
        new Thread(() -> {
            try {
                List<JmaData.Quake> fetched = JmaData.fetchQuakes(this);
                runOnUiThread(() -> {
                    quakeLoading = false;
                    quakes = fetched;
                    quakeError = null;
                    quakesFetchedAt = System.currentTimeMillis();
                    buildDisasterTab();
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    quakeLoading = false;
                    quakeError = e.getClass().getSimpleName();
                    buildDisasterTab();
                });
            }
        }).start();
    }

    private void loadTsunami(boolean force) {
        if (tsunami == null) tsunami = JmaData.cachedTsunami(this);
        new Thread(() -> {
            try {
                JmaData.TsunamiInfo fetched =
                        JmaData.fetchTsunami(this);
                runOnUiThread(() -> {
                    tsunami = fetched;
                    tsunamiError = null;
                    buildDisasterTab();
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    tsunamiError = e.getClass().getSimpleName();
                    buildDisasterTab();
                });
            }
        }).start();
    }

    // ---------- 雨雲 tab ----------

    private final Runnable radarRefreshRunnable = new Runnable() {
        @Override
        public void run() {
            if (currentTab == 1) ensureRadar();
            scheduleRadarRefresh();
        }
    };

    private void scheduleRadarRefresh() {
        handler.removeCallbacks(radarRefreshRunnable);
        handler.postDelayed(radarRefreshRunnable, 5L * 60 * 1000);
    }

    private void ensureRadar() {
        if (radarLoading) return;
        radarLoading = true;
        new Thread(() -> {
            try {
                List<JmaData.RadarFrame> frames =
                        JmaData.fetchRadarFrames();
                runOnUiThread(() -> {
                    radarLoading = false;
                    boolean wasLatest = radarFrames == null
                            || radarIndex >= radarFrames.size() - 1;
                    radarFrames = frames;
                    radarError = null;
                    if (wasLatest || radarIndex < 0
                            || radarIndex >= frames.size()) {
                        radarIndex = latestRadarIndex(frames);
                    }
                    buildRadarTab();
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    radarLoading = false;
                    radarError = e.getClass().getSimpleName();
                    buildRadarTab();
                });
            }
        }).start();
    }

    private int latestRadarIndex(List<JmaData.RadarFrame> frames) {
        long now = System.currentTimeMillis();
        int best = 0;
        for (int i = 0; i < frames.size(); i++) {
            if (frames.get(i).validMillis() <= now) best = i;
        }
        return best;
    }

    private void buildRadarTab() {
        LinearLayout body = tabBodies[1];
        if (body == null) return;
        body.removeAllViews();
        WeatherLogic.Place place = WeatherData.selectedPlace(this);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(16), dp(4), dp(16), dp(2));
        TextView title = text("雨雲レーダー", 24, Draw.NAVY, true);
        title.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        header.addView(title);
        TextView refresh = text(radarLoading ? "更新中…" : "更新", 14,
                Draw.BLUE, true);
        refresh.setPadding(dp(10), dp(8), dp(2), dp(8));
        refresh.setClickable(true);
        refresh.setFocusable(true);
        refresh.setOnClickListener(v -> ensureRadar());
        header.addView(refresh);
        body.addView(header);
        body.addView(buildPlaceChips());

        LinearLayout card = card();
        if (radarMap == null) {
            radarMap = new MapView(this);
            radarMap.setZoomRange(5, 12);
            if (place != null) {
                radarMap.setCenter(place.lat, place.lon, 8);
                radarMap.setMarker(place.lat, place.lon);
            }
        }
        if (radarMap.getParent() instanceof ViewGroup) {
            ((ViewGroup) radarMap.getParent()).removeView(radarMap);
        }
        radarMap.setAttribution("出典: 気象庁 / 国土地理院");
        radarMap.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(400)));
        card.addView(radarMap);

        if (radarError != null && radarFrames == null) {
            TextView error = text("雨雲データを取得できませんでした", 16,
                    Draw.NAVY, true);
            error.setPadding(0, dp(12), 0, 0);
            card.addView(error);
            card.addView(note(
                    "通信環境を確認して、もう一度お試しください。"
                            + "雨が降っていないという意味ではありません。"));
            Button retry = button("再試行", true);
            retry.setOnClickListener(v -> ensureRadar());
            card.addView(retry);
        } else if (radarFrames == null || radarFrames.isEmpty()) {
            TextView loadingText = text("雨雲データを取得中…", 15,
                    Draw.GREY, false);
            loadingText.setPadding(0, dp(12), 0, dp(4));
            card.addView(loadingText);
        } else {
            applyRadarFrame();
            LinearLayout controls = new LinearLayout(this);
            controls.setOrientation(LinearLayout.HORIZONTAL);
            controls.setGravity(Gravity.CENTER_VERTICAL);
            controls.setPadding(0, dp(8), 0, 0);
            TextView play = text(radarPlaying ? "⏸ 停止" : "▶ 再生", 15,
                    Draw.BLUE, true);
            play.setPadding(dp(4), dp(10), dp(12), dp(10));
            play.setClickable(true);
            play.setFocusable(true);
            play.setContentDescription(
                    radarPlaying ? "再生を止める" : "雨雲を再生する");
            play.setOnClickListener(v -> {
                if (radarPlaying) stopRadarPlayback();
                else startRadarPlayback();
                buildRadarTab();
            });
            controls.addView(play);
            radarTimeLabel = text(radarTimeText(), 16, Draw.NAVY, true);
            radarTimeLabel.setLayoutParams(new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            controls.addView(radarTimeLabel);
            card.addView(controls);

            radarSeek = new SeekBar(this);
            radarSeek.setMax(radarFrames.size() - 1);
            radarSeek.setProgress(Math.max(0, radarIndex));
            radarSeek.setContentDescription("雨雲の時刻");
            radarSeek.setOnSeekBarChangeListener(
                    new SeekBar.OnSeekBarChangeListener() {
                        @Override
                        public void onProgressChanged(SeekBar seekBar,
                                                      int progress,
                                                      boolean fromUser) {
                            if (fromUser) {
                                radarIndex = progress;
                                applyRadarFrame();
                                if (radarTimeLabel != null) {
                                    radarTimeLabel.setText(
                                            radarTimeText());
                                }
                            }
                        }

                        @Override
                        public void onStartTrackingTouch(SeekBar s) {
                            stopRadarPlayback();
                        }

                        @Override
                        public void onStopTrackingTouch(SeekBar s) {
                        }
                    });
            card.addView(radarSeek);
            LinearLayout range = new LinearLayout(this);
            range.setOrientation(LinearLayout.HORIZONTAL);
            TextView from = note(DisasterLogic.nowcastTimeLabel(
                    radarFrames.get(0).validtime));
            from.setLayoutParams(new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            range.addView(from);
            range.addView(note(DisasterLogic.nowcastTimeLabel(
                    radarFrames.get(radarFrames.size() - 1).validtime)
                    + "（予報）"));
            card.addView(range);
            if (radarError != null) {
                card.addView(note(
                        "最新の雨雲を取得できませんでした。前回のデータを表示しています。"));
            }
        }
        card.addView(buildRadarLegend());
        card.addView(note(
                "気象庁の高解像度降水ナウキャスト（5分刻み、60分先まで予報）。"
                        + "地図は地理院タイル（淡色）です。"));
        body.addView(card);
    }

    private String radarTimeText() {
        if (radarFrames == null || radarIndex < 0
                || radarIndex >= radarFrames.size()) {
            return "";
        }
        JmaData.RadarFrame frame = radarFrames.get(radarIndex);
        long diffMin = (frame.validMillis()
                - System.currentTimeMillis()) / 60000;
        String when = diffMin > 2 ? "（予報）"
                : diffMin < -2 ? "（実況）" : "（現在）";
        return DisasterLogic.nowcastTimeLabel(frame.validtime)
                + "の雨雲" + when;
    }

    private void applyRadarFrame() {
        if (radarMap != null && radarFrames != null
                && radarIndex >= 0 && radarIndex < radarFrames.size()) {
            radarMap.setRadarFrame(radarFrames.get(radarIndex));
        }
    }

    private final Runnable radarPlayRunnable = new Runnable() {
        @Override
        public void run() {
            if (!radarPlaying || radarFrames == null
                    || radarFrames.isEmpty()) {
                return;
            }
            radarIndex = (radarIndex + 1) % radarFrames.size();
            applyRadarFrame();
            if (radarSeek != null) radarSeek.setProgress(radarIndex);
            if (radarTimeLabel != null) {
                radarTimeLabel.setText(radarTimeText());
            }
            handler.postDelayed(this, 700);
        }
    };

    private void startRadarPlayback() {
        radarPlaying = true;
        handler.removeCallbacks(radarPlayRunnable);
        handler.postDelayed(radarPlayRunnable, 700);
    }

    private void stopRadarPlayback() {
        radarPlaying = false;
        handler.removeCallbacks(radarPlayRunnable);
    }

    private View buildRadarLegend() {
        LinearLayout legend = new LinearLayout(this);
        legend.setOrientation(LinearLayout.VERTICAL);
        legend.setPadding(0, dp(10), 0, dp(4));
        legend.addView(note("凡例（1時間あたりの雨量 mm/h）"));
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, dp(4), 0, 0);
        int[] colors = {0xFFA9D6F5, 0xFF4A90D9, 0xFF1D5FA8,
                0xFFF2B544, 0xFFE07B24, 0xFFB3261E};
        String[] labels = {"1", "5", "10", "20", "30", "50+"};
        for (int i = 0; i < colors.length; i++) {
            LinearLayout cell = new LinearLayout(this);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setLayoutParams(new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            View swatch = new View(this);
            swatch.setBackgroundColor(colors[i]);
            swatch.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(10)));
            cell.addView(swatch);
            TextView label = text(labels[i], 11, Draw.GREY, false);
            label.setGravity(Gravity.CENTER);
            cell.addView(label);
            row.addView(cell);
        }
        legend.addView(row);
        return legend;
    }

    // ---------- 防災 tab ----------

    private void buildDisasterTab() {
        LinearLayout body = tabBodies[2];
        if (body == null) return;
        body.removeAllViews();

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(16), dp(4), dp(16), dp(2));
        TextView title = text("防災情報", 24, Draw.NAVY, true);
        title.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        header.addView(title);
        TextView refresh = text("更新", 14, Draw.BLUE, true);
        refresh.setPadding(dp(10), dp(8), dp(2), dp(8));
        refresh.setClickable(true);
        refresh.setFocusable(true);
        refresh.setOnClickListener(v -> loadDisaster(true));
        header.addView(refresh);
        body.addView(header);
        body.addView(buildPlaceChips());

        if (tsunami != null && tsunami.active) {
            body.addView(bannerCard(
                    "🌊 " + tsunami.title + "発表中",
                    tsunami.hypocenter + "の地震（"
                            + DisasterLogic.dateTimeLabel(
                                    tsunami.reportTime)
                            + "発表）　" + tsunami.kindsSummary
                            + "\n海岸から離れ、公式の発表を確認してください。",
                    0xFFFDECEA, 0xFFB3261E, 0xFFB3261E));
        }

        body.addView(buildWarningCard());
        body.addView(buildTyphoonCard());
        body.addView(buildQuakeCard());

        LinearLayout caution = card();
        TextView cautionText = text(
                "緊急地震速報は対象外です。公式の警報・放送を確認してください。",
                13, 0xFFB3261E, true);
        cautionText.setLineSpacing(0, 1.35f);
        caution.addView(cautionText);
        caution.addView(note(
                "出典: 気象庁ホームページの発表（警報・台風・地震・津波）、"
                        + "地図は国土地理院。情報は表示した時点のもので、"
                        + "通知は出しません。"));
        if (tsunami != null && !tsunami.active
                && !tsunami.reportTime.isEmpty()) {
            caution.addView(note("津波情報：現在発表されていません"
                    + "（最新は" + DisasterLogic.dateTimeLabel(
                            tsunami.reportTime) + "の"
                    + tsunami.title + "）。"));
        } else if (tsunamiError != null && tsunami == null) {
            caution.addView(note(
                    "津波情報を取得できませんでした（発表がないという意味ではありません）。"));
        }
        body.addView(caution);
    }

    private View buildWarningCard() {
        LinearLayout card = card();
        card.addView(sectionTitle("警報・注意報"));
        WeatherLogic.Place place = WeatherData.selectedPlace(this);
        if (warningInfo == null) {
            if (warningError != null) {
                card.addView(text("警報・注意報を取得できませんでした", 15,
                        Draw.NAVY, true));
                card.addView(note(
                        "発表がないという意味ではありません。通信環境を確認して更新してください。"));
                Button retry = button("再試行", false);
                retry.setOnClickListener(v -> loadWarnings());
                card.addView(retry);
            } else {
                card.addView(note("取得中…"));
            }
            return card;
        }
        String areaLine = (place == null ? "" : place.shortLabel())
                + "（" + warningInfo.areaName + "）";
        card.addView(text(areaLine, 14, Draw.GREY, false));
        if (warningInfo.codes.isEmpty()) {
            TextView none = text("発表中の警報・注意報はありません", 16,
                    Draw.NAVY, true);
            none.setPadding(0, dp(6), 0, 0);
            card.addView(none);
        } else {
            for (String code : warningInfo.codes) {
                int severity = DisasterLogic.warningSeverity(code);
                TextView row = text("⚠ "
                        + DisasterLogic.warningName(code), 17,
                        severity >= 3 ? 0xFFB3261E
                                : severity == 2 ? 0xFFB85C00
                                        : Draw.NAVY,
                        true);
                row.setPadding(0, dp(6), 0, 0);
                card.addView(row);
            }
            if (!warningInfo.headline.isEmpty()) {
                TextView headline = note(warningInfo.headline);
                headline.setPadding(0, dp(8), 0, 0);
                card.addView(headline);
            }
        }
        StringBuilder meta = new StringBuilder();
        if (!warningInfo.reportDatetime.isEmpty()) {
            meta.append("気象庁 ")
                    .append(DisasterLogic.dateTimeLabel(
                            warningInfo.reportDatetime))
                    .append("発表");
        }
        if (warningInfo.fetchedAt > 0
                && System.currentTimeMillis() - warningInfo.fetchedAt
                        > 30L * 60 * 1000) {
            if (meta.length() > 0) meta.append("　");
            meta.append("取得は")
                    .append(new SimpleDateFormat("M/d HH:mm",
                            Locale.JAPAN)
                            .format(new Date(warningInfo.fetchedAt)))
                    .append("時点");
        }
        if (meta.length() > 0) {
            TextView metaView = note(meta.toString());
            metaView.setPadding(0, dp(8), 0, 0);
            card.addView(metaView);
        }
        if (warningError != null) {
            card.addView(note(
                    "最新の情報を取得できませんでした。前回の取得内容を表示しています。"));
        }
        return card;
    }

    private View buildTyphoonCard() {
        LinearLayout card = card();
        card.addView(sectionTitle("台風情報"));
        if (typhoons == null) {
            if (typhoonError != null) {
                card.addView(text("台風情報を取得できませんでした", 15,
                        Draw.NAVY, true));
                card.addView(note(
                        "台風が発生していないという意味ではありません。"));
                Button retry = button("再試行", false);
                retry.setOnClickListener(v -> loadTyphoons(true));
                card.addView(retry);
            } else {
                card.addView(note("取得中…"));
            }
            return card;
        }
        if (typhoons.isEmpty()) {
            card.addView(text("現在、台風は発生していません", 16,
                    Draw.NAVY, true));
            if (typhoonError != null) {
                card.addView(note(
                        "最新の情報を取得できませんでした（"
                                + new SimpleDateFormat("M/d HH:mm",
                                        Locale.JAPAN).format(
                                                new Date(
                                                        typhoonsFetchedAt))
                                + "時点の情報です）。"));
            }
            return card;
        }
        for (JmaData.Typhoon typhoon : typhoons) {
            TextView name = text(typhoonTitle(typhoon), 18, Draw.NAVY,
                    true);
            name.setPadding(0, dp(4), 0, dp(2));
            card.addView(name);
            JmaData.TyphoonPoint analysis = typhoon.analysis();
            if (analysis != null) {
                StringBuilder line = new StringBuilder();
                if (!analysis.location.isEmpty()) {
                    line.append(analysis.location).append("　");
                }
                line.append("中心気圧 ").append(analysis.pressure)
                        .append("hPa　最大風速 ").append(analysis.windMs)
                        .append("m/s");
                if (!analysis.gustMs.isEmpty()) {
                    line.append("（瞬間 ").append(analysis.gustMs)
                            .append("m/s）");
                }
                card.addView(text(line.toString(), 14, Draw.NAVY, false));
                StringBuilder move = new StringBuilder();
                if (!analysis.course.isEmpty()) {
                    move.append(analysis.course).append("へ");
                }
                if (!analysis.speedKmh.isEmpty()) {
                    move.append(analysis.speedKmh);
                    if (analysis.speedKmh.matches("\\d+")) {
                        move.append("km/h");
                    }
                }
                if (!analysis.intensity.isEmpty()
                        && !"-".equals(analysis.intensity)) {
                    if (move.length() > 0) move.append("　");
                    move.append("強さ ").append(analysis.intensity);
                }
                if (move.length() > 0) {
                    card.addView(note(move.toString()));
                }
            }
            card.addView(buildTyphoonMap(typhoon));
            card.addView(note(
                    "円は予報円（70%の確率で中心が入る範囲）、赤い円は暴風警戒域、"
                            + "黄色い円は強風域です。出典: 気象庁 / 国土地理院"));
            for (JmaData.TyphoonPoint point : typhoon.points) {
                card.addView(typhoonPointRow(point));
            }
            if (!typhoon.issueJst.isEmpty()) {
                card.addView(note("気象庁 "
                        + DisasterLogic.dateTimeLabel(typhoon.issueJst)
                        + "発表"));
            }
        }
        if (typhoonError != null) {
            card.addView(note(
                    "最新の情報を取得できませんでした。前回の取得内容を表示しています。"));
        }
        return card;
    }

    private View buildTyphoonMap(JmaData.Typhoon typhoon) {
        MapView map = new MapView(this);
        map.setZoomRange(3, 10);
        map.setAttribution("出典: 気象庁 / 国土地理院");
        List<MapView.Circle> circles = new ArrayList<>();
        List<MapView.Polyline> lines = new ArrayList<>();
        if (typhoon.trackPre.size() >= 2) {
            lines.add(new MapView.Polyline(
                    typhoon.trackPre, 0xFF9AA5B1, 2f));
        }
        List<double[]> forecastTrack = new ArrayList<>();
        JmaData.TyphoonPoint analysis = typhoon.analysis();
        if (analysis != null) {
            forecastTrack.add(new double[]{analysis.lat, analysis.lon});
        }
        for (JmaData.TyphoonPoint point : typhoon.points) {
            if (point.advancedHours > 0) {
                forecastTrack.add(
                        new double[]{point.lat, point.lon});
                circles.add(new MapView.Circle(point.lat, point.lon,
                        point.probRadiusKm, Draw.BLUE, true));
                circles.add(new MapView.Circle(point.lat, point.lon,
                        point.stormRadiusKm, 0xFFB3261E, false));
            }
        }
        if (analysis != null) {
            circles.add(new MapView.Circle(analysis.lat, analysis.lon,
                    analysis.galeRadiusKm, 0xFFD9A400, true));
            circles.add(new MapView.Circle(analysis.lat, analysis.lon,
                    analysis.stormRadiusKm, 0xFFB3261E, true));
        }
        if (typhoon.track.size() >= 2) {
            lines.add(new MapView.Polyline(
                    typhoon.track, Draw.NAVY, 2.5f));
        }
        if (forecastTrack.size() >= 2) {
            lines.add(new MapView.Polyline(
                    forecastTrack, Draw.BLUE, 2.5f));
        }
        map.setOverlays(circles, lines);
        // Frame Japan + the typhoon track.
        double minLat = 24, maxLat = 45, minLon = 122, maxLon = 146;
        for (JmaData.TyphoonPoint point : typhoon.points) {
            minLat = Math.min(minLat, point.lat - 3);
            maxLat = Math.max(maxLat, point.lat + 3);
            minLon = Math.min(minLon, point.lon - 3);
            maxLon = Math.max(maxLon, point.lon + 3);
        }
        double centerLat = (minLat + maxLat) / 2;
        double centerLon = (minLon + maxLon) / 2;
        double latSpan = Math.max(6, maxLat - minLat);
        double zoom = Math.log(360.0 / latSpan) / Math.log(2) + 0.6;
        map.setCenter(centerLat, centerLon,
                Math.max(3.5, Math.min(6.5, zoom)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(300));
        lp.setMargins(0, dp(8), 0, dp(4));
        map.setLayoutParams(lp);
        return map;
    }

    private View typhoonPointRow(JmaData.TyphoonPoint point) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(5), 0, dp(5));
        String when = point.advancedHours == 0 ? "実況"
                : point.advancedHours + "時間後";
        TextView whenView = text(when, 14, Draw.NAVY, true);
        whenView.setLayoutParams(new LinearLayout.LayoutParams(
                dp(76), ViewGroup.LayoutParams.WRAP_CONTENT));
        row.addView(whenView);
        StringBuilder detail = new StringBuilder(
                DisasterLogic.dateTimeLabel(point.validJst));
        if (!point.location.isEmpty()) {
            detail.append("　").append(point.location);
        }
        detail.append("\n").append(point.pressure).append("hPa　最大風速 ")
                .append(point.windMs).append("m/s");
        TextView detailView = text(detail.toString(), 13, Draw.GREY,
                false);
        detailView.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        detailView.setLineSpacing(0, 1.3f);
        row.addView(detailView);
        return row;
    }

    private View buildQuakeCard() {
        LinearLayout card = card();
        card.addView(sectionTitle("地震情報（直近）"));
        if (quakes == null) {
            if (quakeError != null) {
                card.addView(text("地震情報を取得できませんでした", 15,
                        Draw.NAVY, true));
                Button retry = button("再試行", false);
                retry.setOnClickListener(v -> loadQuakes(true));
                card.addView(retry);
            } else {
                card.addView(note("取得中…"));
            }
            return card;
        }
        if (quakes.isEmpty()) {
            card.addView(note("直近の地震情報はありません。"));
            return card;
        }
        int count = Math.min(10, quakes.size());
        for (int i = 0; i < count; i++) {
            JmaData.Quake quake = quakes.get(i);
            card.addView(quakeRow(quake));
            if (quake.eid.equals(expandedQuakeEid)) {
                card.addView(quakeDetailView(quake));
            }
            if (i < count - 1) {
                View divider = new View(this);
                divider.setBackgroundColor(0xFFE7EBEF);
                divider.setLayoutParams(new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        Math.max(1, dp(1))));
                card.addView(divider);
            }
        }
        if (quakeError != null) {
            card.addView(note(
                    "最新の情報を取得できませんでした（"
                            + new SimpleDateFormat("M/d HH:mm",
                                    Locale.JAPAN)
                                    .format(new Date(quakesFetchedAt))
                            + "時点の一覧です）。"));
        }
        return card;
    }

    private View quakeRow(JmaData.Quake quake) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(8), 0, dp(8));
        row.setClickable(true);
        row.setFocusable(true);
        boolean expanded = quake.eid.equals(expandedQuakeEid);
        row.setContentDescription(
                DisasterLogic.dateTimeLabel(quake.originTime) + " "
                        + quake.hypocenter + " 最大震度"
                        + DisasterLogic.intensityLabel(
                                quake.maxIntensity)
                        + "。タップで詳細を"
                        + (expanded ? "閉じる" : "開く"));
        LinearLayout labels = new LinearLayout(this);
        labels.setOrientation(LinearLayout.VERTICAL);
        labels.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView head = text(
                DisasterLogic.dateTimeLabel(quake.originTime) + "　"
                        + (quake.hypocenter.isEmpty()
                                ? quake.title : quake.hypocenter),
                15, Draw.NAVY, true);
        head.setSingleLine(true);
        head.setEllipsize(android.text.TextUtils.TruncateAt.END);
        labels.addView(head);
        StringBuilder sub = new StringBuilder();
        if (!quake.magnitude.isEmpty()) {
            sub.append("M").append(quake.magnitude).append("　");
        }
        sub.append("最大震度").append(
                DisasterLogic.intensityLabel(quake.maxIntensity));
        labels.addView(text(sub.toString(), 13, Draw.GREY, false));
        row.addView(labels);
        TextView chevron = text(expanded ? "⌃" : "⌄", 16, Draw.GREY,
                false);
        chevron.setPadding(dp(8), 0, 0, 0);
        row.addView(chevron);
        row.setOnClickListener(v -> {
            if (expanded) {
                expandedQuakeEid = null;
                quakeDetail = null;
                buildDisasterTab();
            } else {
                expandedQuakeEid = quake.eid;
                quakeDetail = null;
                quakeDetailError = null;
                buildDisasterTab();
                loadQuakeDetail(quake);
            }
        });
        return row;
    }

    private void loadQuakeDetail(JmaData.Quake quake) {
        new Thread(() -> {
            try {
                JmaData.QuakeDetail detail =
                        JmaData.fetchQuakeDetail(quake);
                runOnUiThread(() -> {
                    if (quake.eid.equals(expandedQuakeEid)) {
                        quakeDetail = detail;
                        buildDisasterTab();
                    }
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    if (quake.eid.equals(expandedQuakeEid)) {
                        quakeDetailError =
                                e.getClass().getSimpleName();
                        buildDisasterTab();
                    }
                });
            }
        }).start();
    }

    private View quakeDetailView(JmaData.Quake quake) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFFF7F8FA);
        bg.setCornerRadius(dp(9));
        bg.setStroke(Math.max(1, dp(1)), 0xFFE7EBEF);
        box.setBackground(bg);
        box.setElevation(0);
        box.setPadding(dp(12), dp(8), dp(12), dp(8));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(2), 0, dp(8));
        box.setLayoutParams(lp);
        if (quakeDetail == null) {
            box.addView(note(quakeDetailError != null
                    ? "詳細を取得できませんでした。"
                    : "詳細を取得中…"));
            return box;
        }
        StringBuilder head = new StringBuilder();
        if (!quakeDetail.hypocenter.isEmpty()) {
            head.append("震源地 ").append(quakeDetail.hypocenter);
        }
        if (!Double.isNaN(quakeDetail.depthKm)) {
            head.append("　深さ約")
                    .append(Math.round(quakeDetail.depthKm))
                    .append("km");
        }
        if (!quakeDetail.magnitude.isEmpty()) {
            head.append("　M").append(quakeDetail.magnitude);
        }
        if (head.length() > 0) {
            box.addView(text(head.toString(), 14, Draw.NAVY, false));
        }
        if (!quakeDetail.tsunamiText.isEmpty()) {
            TextView tsunamiText = text(quakeDetail.tsunamiText, 14,
                    quakeDetail.tsunamiText.contains("心配はあり")
                            ? Draw.NAVY : 0xFFB3261E,
                    true);
            tsunamiText.setPadding(0, dp(4), 0, 0);
            tsunamiText.setLineSpacing(0, 1.35f);
            box.addView(tsunamiText);
        }
        for (String line : quakeDetail.prefLines) {
            TextView pref = text(line, 13, Draw.NAVY, false);
            pref.setPadding(0, dp(6), 0, 0);
            pref.setLineSpacing(0, 1.35f);
            box.addView(pref);
        }
        return box;
    }

    // ---------- map-pin place registration ----------

    private void showMapPinDialog() {
        WeatherLogic.Place base = WeatherData.selectedPlace(this);
        double startLat = base == null
                ? WeatherData.DEFAULT_LAT : base.lat;
        double startLon = base == null
                ? WeatherData.DEFAULT_LON : base.lon;

        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(dp(16), dp(8), dp(16), 0);
        layout.addView(note(
                "地図を動かして、ピンの位置を登録したい地点に合わせてください。"));
        MapView map = new MapView(this);
        map.setZoomRange(5, 15);
        map.setCenter(startLat, startLon, 11);
        map.setCenterPin(true);
        map.setAttribution("出典: 国土地理院");
        LinearLayout.LayoutParams mapLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(340));
        mapLp.setMargins(0, dp(8), 0, dp(8));
        map.setLayoutParams(mapLp);
        layout.addView(map);

        EditText nameInput = new EditText(this);
        nameInput.setHint("地点名");
        nameInput.setTextSize(16);
        nameInput.setTextColor(Draw.NAVY);
        nameInput.setSingleLine(true);
        layout.addView(nameInput);
        TextView coordLabel = note("");
        coordLabel.setPadding(0, dp(4), 0, 0);
        layout.addView(coordLabel);

        final String[] candidate = {""};
        final String[] detail = {""};
        final Runnable[] pending = new Runnable[1];
        Runnable reverse = () -> {
            double lat = map.centerLat();
            double lon = map.centerLon();
            coordLabel.setText(String.format(Locale.JAPAN,
                    "緯度 %.4f　経度 %.4f", lat, lon));
            new Thread(() -> {
                try {
                    JmaData.ReverseResult result =
                            JmaData.reverseGeocode(this, lat, lon);
                    runOnUiThread(() -> {
                        String name = !result.municipalityName.isEmpty()
                                ? result.municipalityName
                                        + result.townName
                                : result.townName;
                        detail[0] = result.prefectureName;
                        if (!name.isEmpty()
                                && (nameInput.getText().toString()
                                                .trim().isEmpty()
                                        || nameInput.getText()
                                                .toString()
                                                .equals(candidate[0]))) {
                            candidate[0] = name;
                            nameInput.setText(name);
                            nameInput.setSelection(name.length());
                        }
                    });
                } catch (Exception ignored) {
                    // Name stays manual; registration still works.
                }
            }).start();
        };
        map.setCenterListener((lat, lon) -> {
            coordLabel.setText(String.format(Locale.JAPAN,
                    "緯度 %.4f　経度 %.4f", lat, lon));
            if (pending[0] != null) {
                handler.removeCallbacks(pending[0]);
            }
            pending[0] = reverse;
            handler.postDelayed(reverse, 600);
        });
        reverse.run();

        new AlertDialog.Builder(this)
                .setTitle("地図で地点を追加")
                .setView(layout)
                .setNegativeButton("キャンセル", null)
                .setPositiveButton("この地点を登録", (dialog, which) -> {
                    String name = nameInput.getText().toString().trim();
                    if (name.isEmpty()) name = "登録地点";
                    WeatherLogic.Place place = new WeatherLogic.Place(
                            null, name, detail[0],
                            map.centerLat(), map.centerLon(), false);
                    addPlace(place);
                })
                .show();
    }

    // ---------- 地点・設定 tab ----------

    private void buildSettingsTab() {
        LinearLayout body = tabBodies[3];
        if (body == null) return;
        body.removeAllViews();
        TextView title = text("地点・設定", 24, Draw.NAVY, true);
        title.setPadding(dp(16), dp(4), dp(16), dp(2));
        body.addView(title);

        body.addView(buildPlacesCard());
        body.addView(buildSearchCard());
        body.addView(buildWidgetModelCard());
        body.addView(buildSourcesCard());
        diagCard = buildDiagCard();
        body.addView(diagCard);
    }

    private View buildPlacesCard() {
        LinearLayout card = card();
        card.addView(sectionTitle("地点"));
        Switch currentSwitch = new Switch(this);
        currentSwitch.setText("現在地を使う");
        currentSwitch.setTextSize(16);
        currentSwitch.setTextColor(Draw.NAVY);
        currentSwitch.setChecked(WeatherData.useCurrentLocation(this));
        currentSwitch.setPadding(0, dp(4), 0, dp(4));
        currentSwitch.setOnCheckedChangeListener((v, checked) -> {
            WeatherData.setUseCurrentLocation(this, checked);
            if (checked && !WeatherData.hasLocationPermission(this)) {
                requestPermissions(new String[]{
                        Manifest.permission.ACCESS_COARSE_LOCATION},
                        REQ_LOCATION);
            }
            if (!checked && "current".equals(
                    WeatherData.selectedPlaceId(this))) {
                List<WeatherLogic.Place> places = WeatherData.places(this);
                if (!places.isEmpty()) {
                    WeatherData.setSelectedPlaceId(this, places.get(0).id);
                }
            }
            buildSettingsTab();
            loadSelectedPlace(false);
            WidgetSupport.updateAll(this, true);
        });
        card.addView(currentSwitch);
        card.addView(note(WeatherData.hasLocationPermission(this)
                ? "位置情報は使用中のみ、おおよその位置を使います。"
                : "位置情報の許可がありません。登録地点だけでも使えます。"));

        TextView listTitle = text("登録地点", 15, Draw.NAVY, true);
        listTitle.setPadding(0, dp(14), 0, dp(2));
        card.addView(listTitle);
        card.addView(note("≡ を長押ししてドラッグすると並び替えできます。"));

        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        List<WeatherLogic.Place> places = WeatherData.places(this);
        for (WeatherLogic.Place place : places) {
            list.addView(placeRow(list, place));
        }
        card.addView(list);
        return card;
    }

    private View placeRow(LinearLayout list, WeatherLogic.Place place) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(6), 0, dp(6));
        row.setTag(place);
        row.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(60)));

        TextView handle = text("≡", 22, Draw.GREY, false);
        handle.setGravity(Gravity.CENTER);
        handle.setLayoutParams(new LinearLayout.LayoutParams(
                dp(44), ViewGroup.LayoutParams.MATCH_PARENT));
        handle.setContentDescription(place.label() + "を並び替え");
        attachDrag(handle, row, list);
        row.addView(handle);

        LinearLayout labels = new LinearLayout(this);
        labels.setOrientation(LinearLayout.VERTICAL);
        labels.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView name = text(place.name, 16, Draw.NAVY, false);
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        labels.addView(name);
        if (!place.detail.isEmpty()) {
            TextView detail = text(place.detail, 13, Draw.GREY, false);
            detail.setSingleLine(true);
            detail.setEllipsize(android.text.TextUtils.TruncateAt.END);
            labels.addView(detail);
        }
        labels.setClickable(true);
        labels.setOnClickListener(v -> {
            selectPlace(place.id);
            selectTab(0);
        });
        row.addView(labels);

        TextView delete = text("削除", 14, 0xFFB3261E, false);
        delete.setPadding(dp(12), dp(12), dp(4), dp(12));
        delete.setClickable(true);
        delete.setFocusable(true);
        delete.setContentDescription(place.label() + "を削除");
        delete.setOnClickListener(v -> confirmDeletePlace(place));
        row.addView(delete);
        return row;
    }

    /** Ordinary reorder: long-press the handle, the row follows the
     * finger, neighbours swap aside, order saves on release. */
    private void attachDrag(View handle, View row, LinearLayout list) {
        handle.setOnTouchListener(new View.OnTouchListener() {
            private float startY;
            private boolean dragging;

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        startY = event.getRawY();
                        dragging = false;
                        v.postDelayed(() -> {
                            if (v.isPressed()) {
                                dragging = true;
                                row.setBackgroundColor(0xFFEDF2F7);
                                row.setElevation(dp(2));
                                if (row.getParent() != null) {
                                    row.getParent()
                                            .requestDisallowInterceptTouchEvent(
                                                    true);
                                }
                            }
                        }, 180);
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        if (!dragging) return true;
                        float dy = event.getRawY() - startY;
                        row.setTranslationY(dy);
                        int index = list.indexOfChild(row);
                        int rowH = row.getHeight();
                        if (dy > rowH * 0.55f
                                && index < list.getChildCount() - 1) {
                            list.removeView(row);
                            list.addView(row, index + 1);
                            startY += rowH;
                            row.setTranslationY(event.getRawY() - startY);
                        } else if (dy < -rowH * 0.55f && index > 0) {
                            list.removeView(row);
                            list.addView(row, index - 1);
                            startY -= rowH;
                            row.setTranslationY(event.getRawY() - startY);
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        if (dragging) {
                            row.setTranslationY(0);
                            row.setBackgroundColor(0x00000000);
                            row.setElevation(0);
                            List<WeatherLogic.Place> order =
                                    new ArrayList<>();
                            for (int i = 0; i < list.getChildCount(); i++) {
                                Object tag = list.getChildAt(i).getTag();
                                if (tag instanceof WeatherLogic.Place) {
                                    order.add((WeatherLogic.Place) tag);
                                }
                            }
                            WeatherData.savePlaces(MainActivity.this, order);
                            buildWeatherTab();
                            Toast.makeText(MainActivity.this,
                                    "並び替えを保存しました",
                                    Toast.LENGTH_SHORT).show();
                        }
                        dragging = false;
                        return true;
                    default:
                        return false;
                }
            }
        });
    }

    private void confirmDeletePlace(WeatherLogic.Place place) {
        List<WeatherLogic.Place> places = WeatherData.places(this);
        if (places.size() <= 1 && !WeatherData.useCurrentLocation(this)) {
            Toast.makeText(this,
                    "地点が1つもなくなります。先に別の地点を追加してください",
                    Toast.LENGTH_LONG).show();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("地点を削除")
                .setMessage(place.label() + "を削除しますか？")
                .setNegativeButton("キャンセル", null)
                .setPositiveButton("削除", (dialog, which) -> {
                    List<WeatherLogic.Place> next = new ArrayList<>();
                    for (WeatherLogic.Place p : WeatherData.places(this)) {
                        if (!p.id.equals(place.id)) next.add(p);
                    }
                    WeatherData.savePlaces(this, next);
                    if (place.id.equals(WeatherData.selectedPlaceId(this))) {
                        WeatherData.setSelectedPlaceId(this,
                                next.isEmpty() ? "current" : next.get(0).id);
                    }
                    if (place.id.equals(WeatherData.widgetPlaceId(this))) {
                        WeatherData.setWidgetPlaceId(this, "");
                    }
                    buildSettingsTab();
                    loadSelectedPlace(false);
                    WidgetSupport.updateAll(this, true);
                })
                .show();
    }

    private View buildSearchCard() {
        LinearLayout card = card();
        card.addView(sectionTitle("地点を追加"));
        card.addView(note(
                "市区町村名で検索してください（例：新宿区、大阪市、横浜市）。"
                        + "駅名や「東京」のような短い名前は見つからないことがあります。"));
        EditText input = new EditText(this);
        input.setHint("地名を入力");
        input.setTextSize(16);
        input.setTextColor(Draw.NAVY);
        input.setSingleLine(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52));
        lp.setMargins(0, dp(8), 0, dp(2));
        input.setLayoutParams(lp);
        card.addView(input);
        Button search = button("検索して追加", true);
        search.setOnClickListener(v -> {
            String query = input.getText().toString().trim();
            if (query.isEmpty()) {
                Toast.makeText(this, "地名を入れてください",
                        Toast.LENGTH_SHORT).show();
                return;
            }
            searchPlaces(query);
        });
        card.addView(search);
        Button pin = button("地図でピンを置いて追加", false);
        pin.setOnClickListener(v -> showMapPinDialog());
        card.addView(pin);
        return card;
    }

    private void searchPlaces(String query) {
        Toast.makeText(this, "検索中…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            try {
                List<WeatherLogic.Place> results =
                        WeatherData.searchPlaces(query);
                runOnUiThread(() -> {
                    if (results.isEmpty()) {
                        Toast.makeText(this,
                                "見つかりませんでした。市区町村名で試してください",
                                Toast.LENGTH_LONG).show();
                        return;
                    }
                    String[] labels = new String[results.size()];
                    for (int i = 0; i < results.size(); i++) {
                        labels[i] = results.get(i).label();
                    }
                    new AlertDialog.Builder(this)
                            .setTitle("追加する地点を選ぶ")
                            .setItems(labels, (dialog, which) ->
                                    addPlace(results.get(which)))
                            .setNegativeButton("キャンセル", null)
                            .show();
                });
            } catch (Exception e) {
                runOnUiThread(() -> Toast.makeText(this,
                        "検索できませんでした（通信を確認してください）",
                        Toast.LENGTH_LONG).show());
            }
        }).start();
    }

    private void addPlace(WeatherLogic.Place place) {
        List<WeatherLogic.Place> places = WeatherData.places(this);
        for (WeatherLogic.Place existing : places) {
            if (existing.sameSpot(place)) {
                Toast.makeText(this, "すでに登録されています",
                        Toast.LENGTH_SHORT).show();
                selectPlace(existing.id);
                selectTab(0);
                return;
            }
        }
        places.add(place);
        WeatherData.savePlaces(this, places);
        buildSettingsTab();
        selectPlace(place.id);
        selectTab(0);
        Toast.makeText(this, place.label() + "を追加しました",
                Toast.LENGTH_SHORT).show();
    }

    private View buildWidgetModelCard() {
        LinearLayout card = card();
        card.addView(sectionTitle("ウィジェットと予報モデル"));

        String widgetId = WeatherData.widgetPlaceId(this);
        String widgetLabel = "天気タブの地点に合わせる";
        if ("current".equals(widgetId)) {
            widgetLabel = "現在地";
        } else if (!widgetId.isEmpty()) {
            for (WeatherLogic.Place p : WeatherData.places(this)) {
                if (p.id.equals(widgetId)) widgetLabel = p.label();
            }
        }
        Button widgetPlace = button("ウィジェットの地点　" + widgetLabel,
                false);
        widgetPlace.setOnClickListener(v -> pickWidgetPlace());
        card.addView(widgetPlace);
        card.addView(note(
                "統合時計と天気ウィジェットの両方に使います。"
                        + "約30分ごとに更新されます。"));

        Button news = button("ニュースボタンで開くアプリ　"
                + WeatherData.newsLabel(this), false);
        news.setOnClickListener(v -> pickNewsApp());
        card.addView(news);
        card.addView(note(
                "統合時計ウィジェットの「ニュース」で開きます。"
                        + "未設定のときは、日経電子版があればそれを"
                        + "開きます。"));

        Button model = button("予報モデル　"
                + WeatherLogic.modelLabel(WeatherData.model(this)), false);
        model.setOnClickListener(v -> pickModel());
        card.addView(model);
        card.addView(note(
                "自動選択は地点ごとに最適なモデルを組み合わせます。"
                        + "モデルによっては降水確率が表示されないことがあります。"));
        return card;
    }

    private void pickWidgetPlace() {
        List<String> labels = new ArrayList<>();
        List<String> ids = new ArrayList<>();
        labels.add("天気タブの地点に合わせる");
        ids.add("");
        if (WeatherData.useCurrentLocation(this)) {
            labels.add("現在地");
            ids.add("current");
        }
        for (WeatherLogic.Place p : WeatherData.places(this)) {
            labels.add(p.label());
            ids.add(p.id);
        }
        int checked = Math.max(0,
                ids.indexOf(WeatherData.widgetPlaceId(this)));
        new AlertDialog.Builder(this)
                .setTitle("ウィジェットの地点")
                .setSingleChoiceItems(
                        labels.toArray(new String[0]), checked,
                        (dialog, which) -> {
                            dialog.dismiss();
                            WeatherData.setWidgetPlaceId(this,
                                    ids.get(which));
                            buildSettingsTab();
                            WidgetSupport.updateAll(this, true);
                        })
                .setNegativeButton("キャンセル", null)
                .show();
    }

    /** Pick the app the clock widget's news button opens, from
     * installed launchable apps (日経電子版 pinned first). */
    private void pickNewsApp() {
        Intent main = new Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> resolved = getPackageManager()
                .queryIntentActivities(main, 0);
        List<String> labels = new ArrayList<>();
        List<String> packages = new ArrayList<>();
        for (ResolveInfo info : resolved) {
            String pkg = info.activityInfo.packageName;
            if (pkg.equals(getPackageName())
                    || packages.contains(pkg)) {
                continue;
            }
            packages.add(pkg);
            labels.add(String.valueOf(
                    info.loadLabel(getPackageManager())));
        }
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < packages.size(); i++) order.add(i);
        Collections.sort(order, (a, b) -> {
            boolean aDefault = WeatherLogic.NEWS_DEFAULT_PACKAGE
                    .equals(packages.get(a));
            boolean bDefault = WeatherLogic.NEWS_DEFAULT_PACKAGE
                    .equals(packages.get(b));
            if (aDefault != bDefault) return aDefault ? -1 : 1;
            return labels.get(a).compareTo(labels.get(b));
        });
        List<String> sortedLabels = new ArrayList<>();
        List<String> sortedPackages = new ArrayList<>();
        for (int i : order) {
            sortedLabels.add(labels.get(i));
            sortedPackages.add(packages.get(i));
        }
        int checked = sortedPackages.indexOf(
                WeatherData.newsPackage(this));
        new AlertDialog.Builder(this)
                .setTitle("ニュースボタンで開くアプリ")
                .setSingleChoiceItems(
                        sortedLabels.toArray(new String[0]), checked,
                        (dialog, which) -> {
                            dialog.dismiss();
                            WeatherData.setNewsPackage(this,
                                    sortedPackages.get(which),
                                    sortedLabels.get(which));
                            buildSettingsTab();
                            WidgetSupport.updateAll(this, false);
                        })
                .setNegativeButton("キャンセル", null)
                .show();
    }

    private void pickModel() {
        int checked = 0;
        for (int i = 0; i < WeatherLogic.MODEL_VALUES.length; i++) {
            if (WeatherLogic.MODEL_VALUES[i].equals(
                    WeatherData.model(this))) {
                checked = i;
            }
        }
        new AlertDialog.Builder(this)
                .setTitle("予報モデル")
                .setSingleChoiceItems(WeatherLogic.MODEL_LABELS, checked,
                        (dialog, which) -> {
                            dialog.dismiss();
                            WeatherData.setModel(this,
                                    WeatherLogic.MODEL_VALUES[which]);
                            buildSettingsTab();
                            loadSelectedPlace(true);
                            WidgetSupport.updateAll(this, true);
                        })
                .setNegativeButton("キャンセル", null)
                .show();
    }

    private View buildSourcesCard() {
        LinearLayout card = card();
        card.addView(sectionTitle("データ源とバージョン"));
        card.addView(sourceRow("予報・地点検索",
                "Open-Meteo (CC BY 4.0)", "https://open-meteo.com/"));
        card.addView(sourceRow("雨雲・警報・地震・津波・台風",
                "気象庁", "https://www.jma.go.jp/"));
        card.addView(sourceRow("地図・住所検索",
                "国土地理院 地理院タイル",
                "https://maps.gsi.go.jp/development/ichiran.html"));
        TextView version = note("そら模様 v0.7");
        version.setPadding(0, dp(10), 0, 0);
        card.addView(version);
        return card;
    }

    private View sourceRow(String label, String source, String url) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(7), 0, dp(7));
        TextView left = text(label, 14, Draw.NAVY, false);
        left.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(left);
        TextView right = text(source + " ›", 14, Draw.BLUE, false);
        right.setGravity(Gravity.END);
        row.addView(right);
        row.setClickable(true);
        row.setFocusable(true);
        row.setContentDescription(source + "のページを開く");
        row.setOnClickListener(v -> openUrl(url));
        return row;
    }

    private void openUrl(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (RuntimeException e) {
            Toast.makeText(this, "ページを開けませんでした",
                    Toast.LENGTH_SHORT).show();
        }
    }

    // ---------- 診断カード ----------

    private LinearLayout buildDiagCard() {
        LinearLayout card = card();
        card.addView(sectionTitle("診断"));
        card.addView(note(
                "不具合の連絡用に、アプリの状態とログを送信します。"
                        + "地点名・座標・検索した地名は含みません。"));
        TextView status = text(
                ReportDispatch.statusLine(this, ReportLog.hasCrash(this)),
                13, Draw.NAVY, false);
        status.setPadding(0, dp(8), 0, dp(2));
        status.setLineSpacing(0, 1.35f);
        card.addView(status);

        Button report = button("レポートを送信", false);
        report.setOnClickListener(v ->
                startSend("manual", ReportLog.buildReport(this)));
        card.addView(report);

        boolean unsentCrash =
                ReportDispatch.hasUnsentCrash(this, ReportLog.hasCrash(this));
        if (ReportDispatch.hasPending(this) || unsentCrash) {
            Button resend = button("再送", false);
            resend.setOnClickListener(v -> {
                if (ReportDispatch.hasPending(this)) {
                    boolean started = ReportDispatch.resendPending(
                            this, sendDone("resend"));
                    Toast.makeText(this, started ? "送信中…" : "送信中です",
                            Toast.LENGTH_SHORT).show();
                } else {
                    startSend("crash", ReportLog.buildReport(this));
                }
            });
            card.addView(resend);
        }
        return card;
    }

    private void startSend(String kind, String body) {
        boolean started = ReportDispatch.send(this, kind, body,
                sendDone(kind));
        Toast.makeText(this, started ? "送信中…" : "送信中です",
                Toast.LENGTH_SHORT).show();
    }

    private ReportDispatch.Done sendDone(String kind) {
        android.content.Context app = getApplicationContext();
        return (ok, message) -> {
            if (ok) ReportLog.clearCrash(app);
            ReportLog.log(app, "report send kind=" + kind + " "
                    + (ok ? "ok" : "failed: " + message));
            runOnUiThread(() -> {
                Toast.makeText(this, message, Toast.LENGTH_LONG).show();
                buildSettingsTab();
            });
        };
    }

    @Override
    public void onRequestPermissionsResult(int requestCode,
                                           String[] permissions,
                                           int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions,
                grantResults);
        if (requestCode == REQ_LOCATION) {
            boolean granted = grantResults.length > 0
                    && grantResults[0] == PackageManager.PERMISSION_GRANTED;
            if (!granted) {
                Toast.makeText(this,
                        "位置情報が許可されませんでした。登録地点で使えます",
                        Toast.LENGTH_LONG).show();
            }
            buildSettingsTab();
            loadSelectedPlace(false);
            WidgetSupport.updateAll(this, true);
        }
    }
}
