package io.github.khys.soramoyou

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.setContent
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.zIndex
import io.github.khys.diagnostics.ReportDispatch
import io.github.khys.uikit.BodyText
import io.github.khys.uikit.FlatButton
import io.github.khys.uikit.FlatCard
import io.github.khys.uikit.FlatChip
import io.github.khys.uikit.FlatOutlinedButton
import io.github.khys.uikit.FlatSwitchRow
import io.github.khys.uikit.FlatTab
import io.github.khys.uikit.FlatTabBar
import io.github.khys.uikit.FlatTextField
import io.github.khys.uikit.FlatThemeMode
import io.github.khys.uikit.FlatThemeModeSelector
import io.github.khys.uikit.NoteText
import io.github.khys.uikit.SectionTitle
import io.github.khys.uikit.VerticalSpace
import io.github.khys.uikit.flatAccent
import io.github.khys.uikit.flatPalette
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * そら模様 main screen: 天気 / 雨雲 / 防災 / 地点・設定 tabs.
 *
 * v0.8 で Kotlin + Jetpack Compose + ui-kit へ移行。天気・防災の
 * ロジック（WeatherLogic / DisasterLogic / JmaData / WeatherData）と
 * 保存形式、ウィジェットは従来どおり。MapView と Canvas 描画
 * （天気アイコン・時間ごとグラフ・台風地図）は AndroidView で埋め込む。
 *
 * 状態は従来どおり Activity のフィールドに持ち、変更のたびに
 * [tick] を進める。tick を読むのは各タブ画面の内側だけにし、
 * ルートでは読まない（strong skipping で画面が古いまま残らない
 * よう、再描画のきっかけを画面側に置く）。
 */
class MainActivity : ComponentActivity() {

    companion object {
        const val EXTRA_TAB = "tab"
        private val TAB_NAMES = listOf("天気", "雨雲", "防災", "地点・設定")
    }

    private val tick = mutableIntStateOf(0)
    private val currentTab = mutableIntStateOf(0)
    private val themeMode = mutableStateOf(FlatThemeMode.System)
    private val dialogState = mutableStateOf<DialogState?>(null)
    private val searchQuery = mutableStateOf("")

    // 地点並び替えドラッグ中の表示順（null = 保存済みの順）。
    private val dragPlaces = mutableStateOf<List<WeatherLogic.Place>?>(null)
    private val draggingId = mutableStateOf<String?>(null)
    private val dragOffsetY = mutableFloatStateOf(0f)

    private var shownPlace: WeatherLogic.Place? = null
    private var forecast: WeatherLogic.Forecast? = null
    private var fetchedAt = 0L
    private var loading = false
    private var loadError: String? = null
    private var hourly48 = false
    private var expandedDate: String? = null

    // Disaster state (warnings / typhoon / quake / tsunami).
    private var warningInfo: JmaData.WarningInfo? = null
    private var warningError: String? = null
    private var warningLoading = false
    private var warningPlaceKey: String? = null
    private var typhoons: List<JmaData.Typhoon>? = null
    private var typhoonError: String? = null
    private var typhoonLoading = false
    private var typhoonsFetchedAt = 0L
    private var quakes: List<JmaData.Quake>? = null
    private var quakeError: String? = null
    private var quakeLoading = false
    private var quakesFetchedAt = 0L
    private var expandedQuakeEid: String? = null
    private var quakeDetail: JmaData.QuakeDetail? = null
    private var quakeDetailError: String? = null
    private var tsunami: JmaData.TsunamiInfo? = null
    private var tsunamiError: String? = null

    // Radar state.
    private var radarMap: MapView? = null
    private var radarFrames: List<JmaData.RadarFrame>? = null
    private var radarIndex = -1
    private var radarLoading = false
    private var radarError: String? = null
    private var radarPlaying = false
    private val handler = Handler(Looper.getMainLooper())

    private sealed interface DialogState {
        data class DeletePlace(val place: WeatherLogic.Place) : DialogState
        data class SearchResults(
            val results: List<WeatherLogic.Place>,
        ) : DialogState
        data object MapPin : DialogState
        data class Picker(
            val title: String,
            val labels: List<String>,
            val keys: List<String>,
            val checked: Int,
            val onPick: (Int) -> Unit,
        ) : DialogState
    }

    private fun bump() {
        tick.intValue++
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        themeMode.value = ThemeModeStore.load(this)
        currentTab.intValue = tabIndex(intent)
        setContent {
            SoramoyouTheme(themeMode.value) {
                RootScreen()
            }
        }
        if (currentTab.intValue == 1) ensureRadar()
        loadSelectedPlace(false)
        loadDisaster(false)
        WidgetSupport.updateAll(this, true)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        selectTab(tabIndex(intent))
    }

    override fun onResume() {
        super.onResume()
        // 設定・診断カードの状態（再送待ち等）を読み直す。
        bump()
        Diagnostics.dispatch().setUiListener(diagListener)
        scheduleRadarRefresh()
    }

    override fun onPause() {
        Diagnostics.dispatch().clearUiListener(diagListener)
        handler.removeCallbacks(radarRefreshRunnable)
        stopRadarPlayback()
        bump()
        super.onPause()
    }

    private val diagListener = ReportDispatch.Done { _, _ ->
        runOnUiThread { bump() }
    }

    private fun tabIndex(intent: Intent?): Int =
        when (intent?.getStringExtra(EXTRA_TAB)) {
            "radar" -> 1
            "disaster" -> 2
            "settings" -> 3
            else -> 0
        }

    private fun selectTab(index: Int) {
        currentTab.intValue = index
        if (index == 1) ensureRadar()
        if (index == 2) loadDisaster(false)
        if (index == 3) bump()
    }

    // ---------- shell ----------

    @Composable
    private fun RootScreen() {
        val p = flatPalette()
        val tab = currentTab.intValue
        // タブごとのスクロール位置は切り替えても保つ（従来どおり）。
        val scrollStates = remember { List(4) { ScrollState(0) } }
        Column(
            Modifier.fillMaxSize().background(p.background)
                .safeDrawingPadding(),
        ) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                Column(
                    Modifier.fillMaxSize()
                        .verticalScroll(scrollStates[tab])
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    when (tab) {
                        0 -> WeatherTab()
                        1 -> RadarTab()
                        2 -> DisasterTab()
                        else -> SettingsTab()
                    }
                    Spacer(Modifier.height(12.dp))
                }
            }
            FlatTabBar {
                TAB_NAMES.forEachIndexed { index, name ->
                    FlatTab(
                        label = name,
                        selected = tab == index,
                        onClick = { selectTab(index) },
                        modifier = Modifier.weight(1f)
                            .semantics { contentDescription = name + "タブ" },
                    )
                }
            }
        }
        Dialogs()
    }

    // ---------- shared pieces ----------

    @Composable
    private fun ScreenHeader(title: String, trailing: @Composable () -> Unit = {}) {
        val p = flatPalette()
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                title, fontSize = 24.sp, fontWeight = FontWeight.Bold,
                color = p.text, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            trailing()
        }
    }

    @Composable
    private fun ActionText(
        label: String,
        description: String? = null,
        onClick: () -> Unit,
    ) {
        val p = flatPalette()
        Text(
            label, fontSize = 14.sp, fontWeight = FontWeight.Bold,
            color = if (p.dark) Color(0xFF7FB6E4) else Color(0xFF2E7FC2),
            maxLines = 1,
            modifier = Modifier
                .clickable(onClick = onClick)
                .padding(horizontal = 10.dp, vertical = 8.dp)
                .semantics {
                    if (description != null) contentDescription = description
                },
        )
    }

    @Composable
    private fun CardSpacer() = Spacer(Modifier.height(14.dp))

    @Composable
    private fun PlaceChips() {
        tick.intValue // strong skipping対策: 外部状態を読み直す
        val selected = WeatherData.selectedPlaceId(this)
        Row(
            Modifier.fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (WeatherData.useCurrentLocation(this@MainActivity)) {
                FlatChip("現在地", selected == "current", { selectPlace("current") })
            }
            for (place in WeatherData.places(this@MainActivity)) {
                FlatChip(
                    place.shortLabel(), place.id == selected,
                    { selectPlace(place.id) },
                )
            }
        }
    }

    /** 天気アイコン（Canvas 描画を AndroidView で埋め込む）。 */
    @Composable
    private fun WeatherIcon(code: Int, day: Boolean, sizeDp: Int) {
        val surface = flatPalette().surface
        AndroidView(
            factory = { ctx -> IconView(ctx) },
            update = { view ->
                view.code = code
                view.day = day
                view.backgroundArgb = surface.toArgb()
                view.contentDescription = WeatherLogic.weatherName(code)
                view.invalidate()
            },
            modifier = Modifier.size(sizeDp.dp),
        )
    }

    private class IconView(context: Context) : View(context) {
        var code = 0
        var day = true
        var backgroundArgb = 0xFFFFFFFF.toInt()

        override fun onDraw(canvas: Canvas) {
            Draw.weatherIcon(
                canvas, width / 2f, height / 2f,
                minOf(width, height) * 0.92f, code, day, backgroundArgb,
            )
        }
    }

    private class ChartView(context: Context) : View(context) {
        var hours: List<WeatherLogic.Hour> = emptyList()
        var dark = false

        override fun onDraw(canvas: Canvas) {
            val density = resources.displayMetrics.density
            val fontScale = resources.configuration.fontScale
            Draw.hourlyChart(
                canvas, 4 * density, 0f, width - 8 * density,
                height.toFloat(), hours, density, fontScale, dark,
            )
        }
    }

    // ---------- weather tab ----------

    private fun loadSelectedPlace(force: Boolean) {
        val place = WeatherData.selectedPlace(this)
        shownPlace = place
        forecast = null
        fetchedAt = 0
        loadError = null
        if (place != null) {
            val json = WeatherData.cachedJson(this, place)
            if (json != null) {
                try {
                    forecast = WeatherData.parse(json)
                    fetchedAt = WeatherData.cachedAt(this, place)
                } catch (ignored: Exception) {
                    forecast = null
                }
            }
        }
        bump()
        val map = radarMap
        if (map != null && place != null) {
            map.setCenter(place.lat, place.lon, map.zoom())
            map.setMarker(place.lat, place.lon)
        }
        if (place != null && (force || !WeatherData.cacheIsFresh(this, place))) {
            fetch(place)
        }
    }

    private fun fetch(place: WeatherLogic.Place) {
        loading = true
        bump()
        Thread {
            try {
                val json = WeatherData.fetchAndCache(this, place)
                val parsed = WeatherData.parse(json)
                runOnUiThread {
                    loading = false
                    if (shownPlace?.id == place.id) {
                        forecast = parsed
                        fetchedAt = WeatherData.cachedAt(this, place)
                        loadError = null
                        bump()
                    }
                    WidgetSupport.updateAll(this, false)
                }
            } catch (e: Exception) {
                runOnUiThread {
                    loading = false
                    if (shownPlace?.id == place.id) {
                        loadError = e.javaClass.simpleName
                        bump()
                    }
                }
            }
        }.start()
    }

    @Composable
    private fun WeatherTab() {
        tick.intValue // 状態変更でこの画面だけ再描画する
        val p = flatPalette()
        ScreenHeader(shownPlace?.shortLabel() ?: "そら模様") {
            val updated = when {
                loading -> "更新中…"
                fetchedAt > 0 -> SimpleDateFormat("HH:mm", Locale.JAPAN)
                    .format(Date(fetchedAt)) + "更新"
                else -> ""
            }
            Text(updated, fontSize = 13.sp, color = p.muted, maxLines = 1)
        }
        PlaceChips()
        TyphoonBanner()?.let { CardSpacer(); it() }
        WarningBanner()?.let { CardSpacer(); it() }

        if (WeatherData.selectedPlaceId(this) == "current" &&
            (shownPlace == null || !shownPlace!!.current)
        ) {
            CardSpacer()
            FlatCard {
                Text(
                    "現在地を取得できません", fontSize = 16.sp,
                    fontWeight = FontWeight.Bold, color = p.text,
                )
                NoteText(
                    if (WeatherData.hasLocationPermission(this@MainActivity)) {
                        "位置情報がまだ取得できていません。登録地点の天気を表示しています。"
                    } else {
                        "位置情報の許可がないため、登録地点の天気を表示しています。"
                    },
                )
                if (!WeatherData.hasLocationPermission(this@MainActivity)) {
                    FlatButton("位置情報を許可する", {
                        locationPermissionLauncher.launch(
                            Manifest.permission.ACCESS_COARSE_LOCATION,
                        )
                    })
                }
            }
        }

        val fc = forecast
        if (fc == null) {
            CardSpacer()
            FlatCard {
                Text(
                    if (loading) "天気を取得中…" else "天気を取得できませんでした",
                    fontSize = 17.sp, fontWeight = FontWeight.Bold, color = p.text,
                )
                if (!loading) {
                    NoteText("通信環境を確認して、もう一度お試しください。")
                    FlatButton("再試行", { loadSelectedPlace(true) })
                }
            }
        } else {
            if (loadError != null) {
                CardSpacer()
                FlatCard {
                    Text(
                        "更新できませんでした", fontSize = 15.sp,
                        fontWeight = FontWeight.Bold, color = p.text,
                    )
                    NoteText(
                        (if (fetchedAt > 0) {
                            SimpleDateFormat("M/d HH:mm", Locale.JAPAN)
                                .format(Date(fetchedAt)) + "時点の"
                        } else {
                            "前回の"
                        }) + "予報を表示しています。",
                    )
                    FlatOutlinedButton("再試行", { loadSelectedPlace(true) })
                }
            }
            CardSpacer()
            CurrentCard(fc)
            CardSpacer()
            HourlyCard(fc)
            CardSpacer()
            WeeklyCard(fc)
        }

        Text(
            "天気データ: Open-Meteo (CC BY 4.0)　モデル: " +
                WeatherLogic.modelLabel(WeatherData.model(this)),
            fontSize = 12.sp, color = p.muted, lineHeight = 17.sp,
            modifier = Modifier
                .clickable { openUrl("https://open-meteo.com/") }
                .padding(horizontal = 2.dp, vertical = 10.dp),
        )
    }

    private fun selectPlace(id: String) {
        WeatherData.setSelectedPlaceId(this, id)
        expandedDate = null
        warningInfo = null
        warningError = null
        loadWarnings()
        if (id == "current" && !WeatherData.hasLocationPermission(this)) {
            locationPermissionLauncher.launch(
                Manifest.permission.ACCESS_COARSE_LOCATION,
            )
        }
        loadSelectedPlace(false)
    }

    @Composable
    private fun CurrentCard(fc: WeatherLogic.Forecast) {
        val p = flatPalette()
        FlatCard {
            val cur = fc.current
            if (cur == null) {
                Text(
                    "現在の天気は取得できませんでした", fontSize = 16.sp,
                    fontWeight = FontWeight.Bold, color = p.text,
                )
                return@FlatCard
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                WeatherIcon(cur.weatherCode, cur.day, 76)
                Text(
                    WeatherLogic.tempC(cur.temp), fontSize = 52.sp,
                    fontWeight = FontWeight.Bold, color = p.text,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
            val today = fc.today(WeatherLogic.tokyoNow())
            val line1 = buildString {
                append(WeatherLogic.weatherName(cur.weatherCode))
                append("　体感 ").append(WeatherLogic.tempC(cur.apparent))
                if (today != null) {
                    append("　今日 ").append(WeatherLogic.temp(today.high))
                    append(" / ").append(WeatherLogic.temp(today.low))
                }
            }
            Text(
                line1, fontSize = 16.sp, color = p.text,
                modifier = Modifier.padding(top = 4.dp),
            )
            val line2 = buildString {
                append("湿度 ").append(WeatherLogic.percent(cur.humidity))
                val dir = WeatherLogic.windDirection(cur.windDir)
                if (dir.isNotEmpty() && !cur.windSpeed.isNaN()) {
                    append("　").append(dir).append("の風 ")
                    append(Math.round(cur.windSpeed)).append("km/h")
                }
                if (!cur.pressure.isNaN()) {
                    append("　").append(Math.round(cur.pressure)).append("hPa")
                }
            }
            Text(
                line2, fontSize = 14.sp, color = p.muted,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }

    @Composable
    private fun HourlyCard(fc: WeatherLogic.Forecast) {
        val p = flatPalette()
        FlatCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "時間ごと（${if (hourly48) 48 else 24}時間）",
                    fontSize = 17.sp, fontWeight = FontWeight.Bold, color = p.text,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                ActionText(
                    if (hourly48) "24時間" else "48時間",
                    if (hourly48) "24時間表示に切り替え" else "48時間表示に切り替え",
                ) {
                    hourly48 = !hourly48
                    bump()
                }
            }
            val hours = fc.upcoming(
                if (hourly48) 48 else 24, WeatherLogic.tokyoNow(),
            )
            AndroidView(
                factory = { ctx -> ChartView(ctx) },
                update = { view ->
                    view.hours = hours
                    view.dark = p.dark
                    view.contentDescription = "時間ごとの気温と降水確率のグラフ"
                    view.invalidate()
                },
                modifier = Modifier.fillMaxWidth().height(170.dp),
            )
            NoteText("線＝気温、棒＝降水確率")
        }
    }

    @Composable
    private fun WeeklyCard(fc: WeatherLogic.Forecast) {
        val p = flatPalette()
        FlatCard {
            SectionTitle("週間予報")
            val days = fc.days.take(7)
            val today = WeatherLogic.dateString(WeatherLogic.tokyoNow())
            days.forEachIndexed { index, day ->
                key(day.date) {
                    WeeklyRow(fc, day, day.date == today)
                }
                if (index < days.size - 1) {
                    Box(
                        Modifier.fillMaxWidth().height(1.dp)
                            .background(p.border),
                    )
                }
            }
        }
    }

    @Composable
    private fun WeeklyRow(
        fc: WeatherLogic.Forecast,
        day: WeatherLogic.Day,
        isToday: Boolean,
    ) {
        val p = flatPalette()
        val expanded = day.date == expandedDate
        Column {
            Row(
                Modifier.fillMaxWidth()
                    .clickable {
                        expandedDate = if (expanded) null else day.date
                        bump()
                    }
                    .padding(vertical = 8.dp)
                    .semantics {
                        contentDescription = WeatherLogic.dateLabel(day.date) +
                            " " + WeatherLogic.weatherName(day.weatherCode) +
                            "。タップで時間ごとを" + if (expanded) "閉じる" else "開く"
                    },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.width(64.dp)) {
                    val md = if (day.date.length >= 10) {
                        day.date.substring(5, 7).toInt().toString() + "/" +
                            day.date.substring(8, 10).toInt()
                    } else {
                        day.date
                    }
                    Text(
                        md, fontSize = 15.sp, color = p.text,
                        fontWeight = if (isToday) {
                            FontWeight.Bold
                        } else {
                            FontWeight.Normal
                        },
                    )
                    Text(
                        WeatherLogic.weekdayLabel(day.date) +
                            if (isToday) "・今日" else "",
                        fontSize = 12.sp, color = p.muted,
                    )
                }
                WeatherIcon(day.weatherCode, true, 34)
                Column(
                    Modifier.weight(1f).padding(start = 8.dp, end = 4.dp),
                ) {
                    Text(
                        WeatherLogic.weatherName(day.weatherCode),
                        fontSize = 15.sp, color = p.text, maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        "降水 " + WeatherLogic.percent(day.precipProbMax),
                        fontSize = 13.sp, color = p.muted,
                    )
                }
                Text(
                    WeatherLogic.temp(day.high) + " / " +
                        WeatherLogic.temp(day.low),
                    fontSize = 16.sp, fontWeight = FontWeight.Bold,
                    color = p.text, maxLines = 1,
                )
                Text(
                    if (expanded) "⌃" else "⌄", fontSize = 16.sp,
                    color = p.muted, modifier = Modifier.padding(start = 8.dp),
                )
            }
            if (expanded) ExpandedHours(fc, day)
        }
    }

    @Composable
    private fun ExpandedHours(fc: WeatherLogic.Forecast, day: WeatherLogic.Day) {
        val p = flatPalette()
        Column(
            Modifier.fillMaxWidth()
                .background(p.background, RoundedCornerShape(9.dp))
                .border(1.dp, p.border, RoundedCornerShape(9.dp))
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            if (day.sunrise.isNotEmpty() || day.sunset.isNotEmpty()) {
                NoteText("日の出 " + day.sunrise + "　日の入り " + day.sunset)
            }
            val hours = fc.hoursOf(day.date)
            if (hours.isEmpty()) {
                NoteText("この日の時間ごとの予報はありません。")
                return@Column
            }
            for (hour in hours) {
                key(day.date + "-" + hour.hour) {
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            hour.hour.toString() + "時", fontSize = 14.sp,
                            color = p.text, modifier = Modifier.width(48.dp),
                        )
                        WeatherIcon(hour.weatherCode, hour.day, 26)
                        val detail = WeatherLogic.tempC(hour.temp) +
                            "　降水確率 " + WeatherLogic.percent(hour.precipProb) +
                            if (hour.precipMm.isNaN() || hour.precipMm <= 0) {
                                ""
                            } else {
                                "　" + String.format(
                                    Locale.JAPAN, "%.1fmm", hour.precipMm,
                                )
                            }
                        Text(
                            detail, fontSize = 14.sp, color = p.text,
                            modifier = Modifier.weight(1f).padding(start = 8.dp),
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }

    // ---------- banners on the weather tab ----------

    @Composable
    private fun BannerCard(
        title: String,
        bodyText: String,
        bg: Color,
        border: Color,
        titleColor: Color,
    ) {
        val p = flatPalette()
        Column(
            Modifier.fillMaxWidth()
                .background(bg, RoundedCornerShape(11.dp))
                .border(1.dp, border, RoundedCornerShape(11.dp))
                .clickable { selectTab(2) }
                .padding(horizontal = 16.dp, vertical = 14.dp)
                .semantics {
                    contentDescription = title + "。タップで防災タブを開く"
                },
        ) {
            Text(
                title, fontSize = 16.sp, fontWeight = FontWeight.Bold,
                color = titleColor,
            )
            if (bodyText.isNotEmpty()) {
                Text(
                    bodyText, fontSize = 13.sp, color = p.text,
                    lineHeight = 18.sp,
                    modifier = Modifier.padding(top = 3.dp),
                )
            }
        }
    }

    /** 警報バナー。無ければ null（呼び出し側で余白ごと省略する）。 */
    @Composable
    private fun WarningBanner(): (@Composable () -> Unit)? {
        val info = warningInfo ?: return null
        if (info.codes.isEmpty()) return null
        val p = flatPalette()
        val severity = DisasterLogic.maxSeverity(info.codes)
        val bg = when {
            severity >= 3 -> if (p.dark) Color(0xFF3A2320) else Color(0xFFFDECEA)
            severity == 2 -> if (p.dark) Color(0xFF3A2C1A) else Color(0xFFFFF1E0)
            else -> if (p.dark) Color(0xFF38311A) else Color(0xFFFFF8E1)
        }
        val border = when {
            severity >= 3 -> Color(0xFFB3261E)
            severity == 2 -> Color(0xFFE07B24)
            else -> Color(0xFFD9A400)
        }
        val title = "⚠ " + DisasterLogic.warningSummary(info.codes) +
            "（" + info.areaName + "）"
        val titleColor = if (severity >= 3) p.error else p.text
        return { BannerCard(title, info.headline, bg, border, titleColor) }
    }

    /** 台風接近バナー。無ければ null。 */
    @Composable
    private fun TyphoonBanner(): (@Composable () -> Unit)? {
        val list = typhoons ?: return null
        val place = shownPlace ?: return null
        val p = flatPalette()
        for (typhoon in list) {
            val centers = typhoon.points.map { doubleArrayOf(it.lat, it.lon) }
            val hours = typhoon.points.map { it.advancedHours }
            val approach = DisasterLogic.approachHours(
                place.lat, place.lon, centers, hours,
            )
            if (approach < 0) continue
            val name = typhoonTitle(typhoon)
            val title = if (approach == 0) {
                "🌀 " + name + "接近中"
            } else {
                "🌀 " + name + "が" + approach + "時間後に接近する見込み"
            }
            val analysis = typhoon.analysis()
            val bodyText = if (analysis == null) {
                ""
            } else {
                analysis.location + "　中心気圧 " + analysis.pressure +
                    "hPa　最大風速 " + analysis.windMs + "m/s"
            }
            val bg = if (p.dark) Color(0xFF1E2A38) else Color(0xFFE8F0FE)
            val border = if (p.dark) Color(0xFF7FB6E4) else Color(0xFF2E7FC2)
            return { BannerCard(title, bodyText, bg, border, p.text) }
        }
        return null
    }

    private fun typhoonTitle(typhoon: JmaData.Typhoon): String = buildString {
        when {
            typhoon.number > 0 -> append("台風").append(typhoon.number).append("号")
            typhoon.categoryJp.isNotEmpty() -> append(typhoon.categoryJp)
            else -> append("台風")
        }
        if (typhoon.nameJp.isNotEmpty()) {
            append("（").append(typhoon.nameJp).append("）")
        }
    }

    // ---------- disaster loading ----------

    private fun loadDisaster(force: Boolean) {
        loadWarnings()
        loadTyphoons(force)
        loadQuakes(force)
        loadTsunami(force)
    }

    private fun loadWarnings() {
        val place = WeatherData.selectedPlace(this) ?: return
        val key = place.id + "@" + String.format(
            Locale.US, "%.3f,%.3f", place.lat, place.lon,
        )
        if (warningLoading && key == warningPlaceKey) return
        warningLoading = true
        warningPlaceKey = key
        Thread {
            try {
                val info = JmaData.fetchWarnings(this, place)
                runOnUiThread {
                    warningLoading = false
                    if (key == warningPlaceKey) {
                        warningInfo = info
                        warningError = null
                        bump()
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    warningLoading = false
                    if (key == warningPlaceKey) {
                        warningError = e.javaClass.simpleName
                        bump()
                    }
                }
            }
        }.start()
    }

    private fun loadTyphoons(force: Boolean) {
        if (typhoonLoading) return
        if (typhoons == null) {
            typhoons = JmaData.cachedTyphoons(this)
            typhoonsFetchedAt = JmaData.typhoonsCachedAt(this)
        }
        if (!force && typhoons != null &&
            System.currentTimeMillis() - typhoonsFetchedAt < 30L * 60 * 1000
        ) {
            bump()
            return
        }
        typhoonLoading = true
        Thread {
            try {
                val fetched = JmaData.fetchTyphoons(this)
                runOnUiThread {
                    typhoonLoading = false
                    typhoons = fetched
                    typhoonError = null
                    typhoonsFetchedAt = System.currentTimeMillis()
                    bump()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    typhoonLoading = false
                    typhoonError = e.javaClass.simpleName
                    bump()
                }
            }
        }.start()
    }

    private fun loadQuakes(force: Boolean) {
        if (quakeLoading) return
        if (quakes == null) {
            quakes = JmaData.cachedQuakes(this)
            quakesFetchedAt = JmaData.quakesCachedAt(this)
        }
        if (!force && quakes != null &&
            System.currentTimeMillis() - quakesFetchedAt < 10L * 60 * 1000
        ) {
            return
        }
        quakeLoading = true
        Thread {
            try {
                val fetched = JmaData.fetchQuakes(this)
                runOnUiThread {
                    quakeLoading = false
                    quakes = fetched
                    quakeError = null
                    quakesFetchedAt = System.currentTimeMillis()
                    bump()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    quakeLoading = false
                    quakeError = e.javaClass.simpleName
                    bump()
                }
            }
        }.start()
    }

    private fun loadTsunami(force: Boolean) {
        if (tsunami == null) tsunami = JmaData.cachedTsunami(this)
        Thread {
            try {
                val fetched = JmaData.fetchTsunami(this)
                runOnUiThread {
                    tsunami = fetched
                    tsunamiError = null
                    bump()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    tsunamiError = e.javaClass.simpleName
                    bump()
                }
            }
        }.start()
    }

    // ---------- 雨雲 tab ----------

    private val radarRefreshRunnable = object : Runnable {
        override fun run() {
            if (currentTab.intValue == 1) ensureRadar()
            scheduleRadarRefresh()
        }
    }

    private fun scheduleRadarRefresh() {
        handler.removeCallbacks(radarRefreshRunnable)
        handler.postDelayed(radarRefreshRunnable, 5L * 60 * 1000)
    }

    private fun ensureRadar() {
        if (radarLoading) return
        radarLoading = true
        bump()
        Thread {
            try {
                val frames = JmaData.fetchRadarFrames()
                runOnUiThread {
                    radarLoading = false
                    val wasLatest = radarFrames == null ||
                        radarIndex >= radarFrames!!.size - 1
                    radarFrames = frames
                    radarError = null
                    if (wasLatest || radarIndex < 0 ||
                        radarIndex >= frames.size
                    ) {
                        radarIndex = latestRadarIndex(frames)
                    }
                    bump()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    radarLoading = false
                    radarError = e.javaClass.simpleName
                    bump()
                }
            }
        }.start()
    }

    private fun latestRadarIndex(frames: List<JmaData.RadarFrame>): Int {
        val now = System.currentTimeMillis()
        var best = 0
        for (i in frames.indices) {
            if (frames[i].validMillis() <= now) best = i
        }
        return best
    }

    @Composable
    private fun RadarTab() {
        tick.intValue
        val p = flatPalette()
        ScreenHeader("雨雲レーダー") {
            ActionText(if (radarLoading) "更新中…" else "更新") { ensureRadar() }
        }
        PlaceChips()
        CardSpacer()
        FlatCard {
            val place = WeatherData.selectedPlace(this@MainActivity)
            AndroidView(
                factory = { ctx ->
                    val map = radarMap ?: MapView(ctx).also { created ->
                        created.setZoomRange(5.0, 12.0)
                        if (place != null) {
                            created.setCenter(place.lat, place.lon, 8.0)
                            created.setMarker(place.lat, place.lon)
                        }
                        radarMap = created
                    }
                    (map.parent as? android.view.ViewGroup)?.removeView(map)
                    map
                },
                update = { map ->
                    map.setAttribution("出典: 気象庁 / 国土地理院")
                    map.setDarkTheme(p.dark)
                    applyRadarFrame()
                },
                modifier = Modifier.fillMaxWidth().height(400.dp),
            )

            val frames = radarFrames
            when {
                radarError != null && frames == null -> {
                    Text(
                        "雨雲データを取得できませんでした", fontSize = 16.sp,
                        fontWeight = FontWeight.Bold, color = p.text,
                        modifier = Modifier.padding(top = 12.dp),
                    )
                    NoteText(
                        "通信環境を確認して、もう一度お試しください。" +
                            "雨が降っていないという意味ではありません。",
                    )
                    FlatButton("再試行", { ensureRadar() })
                }
                frames.isNullOrEmpty() -> {
                    Text(
                        "雨雲データを取得中…", fontSize = 15.sp, color = p.muted,
                        modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
                    )
                }
                else -> {
                    Row(
                        Modifier.fillMaxWidth().padding(top = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ActionText(
                            if (radarPlaying) "⏸ 停止" else "▶ 再生",
                            if (radarPlaying) "再生を止める" else "雨雲を再生する",
                        ) {
                            if (radarPlaying) stopRadarPlayback()
                            else startRadarPlayback()
                            bump()
                        }
                        Text(
                            radarTimeText(), fontSize = 16.sp,
                            fontWeight = FontWeight.Bold, color = p.text,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Slider(
                        value = radarIndex.coerceAtLeast(0).toFloat(),
                        onValueChange = { value ->
                            stopRadarPlayback()
                            radarIndex = value.roundToInt()
                                .coerceIn(0, frames.size - 1)
                            applyRadarFrame()
                            bump()
                        },
                        valueRange = 0f..(frames.size - 1).toFloat(),
                        steps = if (frames.size > 2) frames.size - 2 else 0,
                        colors = SliderDefaults.colors(
                            thumbColor = flatAccent(),
                            activeTrackColor = flatAccent(),
                            inactiveTrackColor = p.border,
                        ),
                        modifier = Modifier.semantics {
                            contentDescription = "雨雲の時刻"
                        },
                    )
                    Row(Modifier.fillMaxWidth()) {
                        NoteText(
                            DisasterLogic.nowcastTimeLabel(frames[0].validtime),
                            modifier = Modifier.weight(1f),
                        )
                        NoteText(
                            DisasterLogic.nowcastTimeLabel(
                                frames[frames.size - 1].validtime,
                            ) + "（予報）",
                        )
                    }
                    if (radarError != null) {
                        NoteText(
                            "最新の雨雲を取得できませんでした。前回のデータを表示しています。",
                        )
                    }
                }
            }
            RadarLegend()
            NoteText(
                "気象庁の高解像度降水ナウキャスト（5分刻み、60分先まで予報）。" +
                    "地図は地理院タイル（淡色）です。",
            )
        }
    }

    private fun radarTimeText(): String {
        val frames = radarFrames ?: return ""
        if (radarIndex < 0 || radarIndex >= frames.size) return ""
        val frame = frames[radarIndex]
        val diffMin = (frame.validMillis() - System.currentTimeMillis()) / 60000
        val whenLabel = when {
            diffMin > 2 -> "（予報）"
            diffMin < -2 -> "（実況）"
            else -> "（現在）"
        }
        return DisasterLogic.nowcastTimeLabel(frame.validtime) +
            "の雨雲" + whenLabel
    }

    private fun applyRadarFrame() {
        val map = radarMap ?: return
        val frames = radarFrames ?: return
        if (radarIndex in frames.indices) {
            map.setRadarFrame(frames[radarIndex])
        }
    }

    private val radarPlayRunnable = object : Runnable {
        override fun run() {
            val frames = radarFrames
            if (!radarPlaying || frames.isNullOrEmpty()) return
            radarIndex = (radarIndex + 1) % frames.size
            applyRadarFrame()
            bump()
            handler.postDelayed(this, 700)
        }
    }

    private fun startRadarPlayback() {
        radarPlaying = true
        handler.removeCallbacks(radarPlayRunnable)
        handler.postDelayed(radarPlayRunnable, 700)
    }

    private fun stopRadarPlayback() {
        radarPlaying = false
        handler.removeCallbacks(radarPlayRunnable)
    }

    @Composable
    private fun RadarLegend() {
        val p = flatPalette()
        Column(Modifier.padding(top = 10.dp, bottom = 4.dp)) {
            NoteText("凡例（1時間あたりの雨量 mm/h）")
            val colors = listOf(
                Color(0xFFA9D6F5), Color(0xFF4A90D9), Color(0xFF1D5FA8),
                Color(0xFFF2B544), Color(0xFFE07B24), Color(0xFFB3261E),
            )
            val labels = listOf("1", "5", "10", "20", "30", "50+")
            Row(
                Modifier.fillMaxWidth().padding(top = 4.dp),
            ) {
                colors.forEachIndexed { i, color ->
                    Column(
                        Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            Modifier.fillMaxWidth().height(10.dp)
                                .background(color),
                        )
                        Text(labels[i], fontSize = 11.sp, color = p.muted)
                    }
                }
            }
        }
    }

    // ---------- 防災 tab ----------

    @Composable
    private fun DisasterTab() {
        tick.intValue
        val p = flatPalette()
        ScreenHeader("防災情報") {
            ActionText("更新") { loadDisaster(true) }
        }
        PlaceChips()

        val ts = tsunami
        if (ts != null && ts.active) {
            CardSpacer()
            BannerCard(
                title = "🌊 " + ts.title + "発表中",
                bodyText = ts.hypocenter + "の地震（" +
                    DisasterLogic.dateTimeLabel(ts.reportTime) + "発表）　" +
                    ts.kindsSummary +
                    "\n海岸から離れ、公式の発表を確認してください。",
                bg = if (p.dark) Color(0xFF3A2320) else Color(0xFFFDECEA),
                border = Color(0xFFB3261E),
                titleColor = p.error,
            )
        }

        CardSpacer()
        WarningCard()
        CardSpacer()
        TyphoonCard()
        CardSpacer()
        QuakeCard()
        CardSpacer()
        FlatCard {
            Text(
                "緊急地震速報は対象外です。公式の警報・放送を確認してください。",
                fontSize = 13.sp, fontWeight = FontWeight.Bold, color = p.error,
                lineHeight = 18.sp,
            )
            NoteText(
                "出典: 気象庁ホームページの発表（警報・台風・地震・津波）、" +
                    "地図は国土地理院。情報は表示した時点のもので、" +
                    "通知は出しません。",
            )
            if (ts != null && !ts.active && ts.reportTime.isNotEmpty()) {
                NoteText(
                    "津波情報：現在発表されていません（最新は" +
                        DisasterLogic.dateTimeLabel(ts.reportTime) + "の" +
                        ts.title + "）。",
                )
            } else if (tsunamiError != null && ts == null) {
                NoteText(
                    "津波情報を取得できませんでした（発表がないという意味ではありません）。",
                )
            }
        }
    }

    @Composable
    private fun WarningCard() {
        tick.intValue // strong skipping対策: 外部状態を読み直す
        val p = flatPalette()
        FlatCard {
            SectionTitle("警報・注意報")
            val info = warningInfo
            if (info == null) {
                if (warningError != null) {
                    Text(
                        "警報・注意報を取得できませんでした", fontSize = 15.sp,
                        fontWeight = FontWeight.Bold, color = p.text,
                    )
                    NoteText(
                        "発表がないという意味ではありません。通信環境を確認して更新してください。",
                    )
                    FlatOutlinedButton("再試行", { loadWarnings() })
                } else {
                    NoteText("取得中…")
                }
                return@FlatCard
            }
            val place = WeatherData.selectedPlace(this@MainActivity)
            Text(
                (place?.shortLabel() ?: "") + "（" + info.areaName + "）",
                fontSize = 14.sp, color = p.muted,
            )
            if (info.codes.isEmpty()) {
                Text(
                    "発表中の警報・注意報はありません", fontSize = 16.sp,
                    fontWeight = FontWeight.Bold, color = p.text,
                    modifier = Modifier.padding(top = 6.dp),
                )
            } else {
                for (code in info.codes) {
                    key(code) {
                        val severity = DisasterLogic.warningSeverity(code)
                        Text(
                            "⚠ " + DisasterLogic.warningName(code),
                            fontSize = 17.sp, fontWeight = FontWeight.Bold,
                            color = when {
                                severity >= 3 -> p.error
                                severity == 2 -> if (p.dark) {
                                    Color(0xFFFFB74D)
                                } else {
                                    Color(0xFFB85C00)
                                }
                                else -> p.text
                            },
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                }
                if (info.headline.isNotEmpty()) {
                    NoteText(
                        info.headline,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
            val meta = buildString {
                if (info.reportDatetime.isNotEmpty()) {
                    append("気象庁 ")
                    append(DisasterLogic.dateTimeLabel(info.reportDatetime))
                    append("発表")
                }
                if (info.fetchedAt > 0 &&
                    System.currentTimeMillis() - info.fetchedAt > 30L * 60 * 1000
                ) {
                    if (isNotEmpty()) append("　")
                    append("取得は")
                    append(
                        SimpleDateFormat("M/d HH:mm", Locale.JAPAN)
                            .format(Date(info.fetchedAt)),
                    )
                    append("時点")
                }
            }
            if (meta.isNotEmpty()) {
                NoteText(meta, modifier = Modifier.padding(top = 8.dp))
            }
            if (warningError != null) {
                NoteText("最新の情報を取得できませんでした。前回の取得内容を表示しています。")
            }
        }
    }

    @Composable
    private fun TyphoonCard() {
        tick.intValue // strong skipping対策: 外部状態を読み直す
        val p = flatPalette()
        FlatCard {
            SectionTitle("台風情報")
            val list = typhoons
            if (list == null) {
                if (typhoonError != null) {
                    Text(
                        "台風情報を取得できませんでした", fontSize = 15.sp,
                        fontWeight = FontWeight.Bold, color = p.text,
                    )
                    NoteText("台風が発生していないという意味ではありません。")
                    FlatOutlinedButton("再試行", { loadTyphoons(true) })
                } else {
                    NoteText("取得中…")
                }
                return@FlatCard
            }
            if (list.isEmpty()) {
                Text(
                    "現在、台風は発生していません", fontSize = 16.sp,
                    fontWeight = FontWeight.Bold, color = p.text,
                )
                if (typhoonError != null) {
                    NoteText(
                        "最新の情報を取得できませんでした（" +
                            SimpleDateFormat("M/d HH:mm", Locale.JAPAN)
                                .format(Date(typhoonsFetchedAt)) +
                            "時点の情報です）。",
                    )
                }
                return@FlatCard
            }
            for (typhoon in list) {
                key(typhoon.id + "@" + typhoon.issueJst) {
                    TyphoonSection(typhoon)
                }
            }
            if (typhoonError != null) {
                NoteText("最新の情報を取得できませんでした。前回の取得内容を表示しています。")
            }
        }
    }

    @Composable
    private fun TyphoonSection(typhoon: JmaData.Typhoon) {
        val p = flatPalette()
        Column {
            Text(
                typhoonTitle(typhoon), fontSize = 18.sp,
                fontWeight = FontWeight.Bold, color = p.text,
                modifier = Modifier.padding(top = 4.dp, bottom = 2.dp),
            )
            val analysis = typhoon.analysis()
            if (analysis != null) {
                val line = buildString {
                    if (analysis.location.isNotEmpty()) {
                        append(analysis.location).append("　")
                    }
                    append("中心気圧 ").append(analysis.pressure)
                    append("hPa　最大風速 ").append(analysis.windMs).append("m/s")
                    if (analysis.gustMs.isNotEmpty()) {
                        append("（瞬間 ").append(analysis.gustMs).append("m/s）")
                    }
                }
                Text(line, fontSize = 14.sp, color = p.text)
                val move = buildString {
                    if (analysis.course.isNotEmpty()) {
                        append(analysis.course).append("へ")
                    }
                    if (analysis.speedKmh.isNotEmpty()) {
                        append(analysis.speedKmh)
                        if (analysis.speedKmh.matches(Regex("\\d+"))) {
                            append("km/h")
                        }
                    }
                    if (analysis.intensity.isNotEmpty() &&
                        analysis.intensity != "-"
                    ) {
                        if (isNotEmpty()) append("　")
                        append("強さ ").append(analysis.intensity)
                    }
                }
                if (move.isNotEmpty()) NoteText(move)
            }
            TyphoonMap(typhoon)
            NoteText(
                "円は予報円（70%の確率で中心が入る範囲）、赤い円は暴風警戒域、" +
                    "黄色い円は強風域です。出典: 気象庁 / 国土地理院",
            )
            for (point in typhoon.points) {
                key(point.advancedHours) {
                    TyphoonPointRow(point)
                }
            }
            if (typhoon.issueJst.isNotEmpty()) {
                NoteText(
                    "気象庁 " + DisasterLogic.dateTimeLabel(typhoon.issueJst) +
                        "発表",
                )
            }
        }
    }

    @Composable
    private fun TyphoonMap(typhoon: JmaData.Typhoon) {
        val p = flatPalette()
        AndroidView(
            factory = { ctx ->
                val map = MapView(ctx)
                map.setZoomRange(3.0, 10.0)
                map.setAttribution("出典: 気象庁 / 国土地理院")
                val circles = mutableListOf<MapView.Circle>()
                val lines = mutableListOf<MapView.Polyline>()
                if (typhoon.trackPre.size >= 2) {
                    lines.add(
                        MapView.Polyline(typhoon.trackPre, 0xFF9AA5B1.toInt(), 2f),
                    )
                }
                val forecastTrack = mutableListOf<DoubleArray>()
                val analysis = typhoon.analysis()
                if (analysis != null) {
                    forecastTrack.add(doubleArrayOf(analysis.lat, analysis.lon))
                }
                for (point in typhoon.points) {
                    if (point.advancedHours > 0) {
                        forecastTrack.add(doubleArrayOf(point.lat, point.lon))
                        circles.add(
                            MapView.Circle(
                                point.lat, point.lon, point.probRadiusKm,
                                Draw.BLUE, true,
                            ),
                        )
                        circles.add(
                            MapView.Circle(
                                point.lat, point.lon, point.stormRadiusKm,
                                0xFFB3261E.toInt(), false,
                            ),
                        )
                    }
                }
                if (analysis != null) {
                    circles.add(
                        MapView.Circle(
                            analysis.lat, analysis.lon, analysis.galeRadiusKm,
                            0xFFD9A400.toInt(), true,
                        ),
                    )
                    circles.add(
                        MapView.Circle(
                            analysis.lat, analysis.lon, analysis.stormRadiusKm,
                            0xFFB3261E.toInt(), true,
                        ),
                    )
                }
                if (typhoon.track.size >= 2) {
                    lines.add(MapView.Polyline(typhoon.track, Draw.NAVY, 2.5f))
                }
                if (forecastTrack.size >= 2) {
                    lines.add(MapView.Polyline(forecastTrack, Draw.BLUE, 2.5f))
                }
                map.setOverlays(circles, lines)
                // Frame Japan + the typhoon track.
                var minLat = 24.0
                var maxLat = 45.0
                var minLon = 122.0
                var maxLon = 146.0
                for (point in typhoon.points) {
                    minLat = minOf(minLat, point.lat - 3)
                    maxLat = maxOf(maxLat, point.lat + 3)
                    minLon = minOf(minLon, point.lon - 3)
                    maxLon = maxOf(maxLon, point.lon + 3)
                }
                val centerLat = (minLat + maxLat) / 2
                val centerLon = (minLon + maxLon) / 2
                val latSpan = maxOf(6.0, maxLat - minLat)
                val zoom = Math.log(360.0 / latSpan) / Math.log(2.0) + 0.6
                map.setCenter(
                    centerLat, centerLon, zoom.coerceIn(3.5, 6.5),
                )
                map
            },
            update = { map -> map.setDarkTheme(p.dark) },
            modifier = Modifier.fillMaxWidth().height(300.dp)
                .padding(top = 8.dp, bottom = 4.dp),
        )
    }

    @Composable
    private fun TyphoonPointRow(point: JmaData.TyphoonPoint) {
        val p = flatPalette()
        Row(
            Modifier.fillMaxWidth().padding(vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                if (point.advancedHours == 0) {
                    "実況"
                } else {
                    point.advancedHours.toString() + "時間後"
                },
                fontSize = 14.sp, fontWeight = FontWeight.Bold, color = p.text,
                modifier = Modifier.width(76.dp),
            )
            val detail = buildString {
                append(DisasterLogic.dateTimeLabel(point.validJst))
                if (point.location.isNotEmpty()) {
                    append("　").append(point.location)
                }
                append("\n").append(point.pressure)
                append("hPa　最大風速 ").append(point.windMs).append("m/s")
            }
            Text(
                detail, fontSize = 13.sp, color = p.muted, lineHeight = 17.sp,
                modifier = Modifier.weight(1f),
            )
        }
    }

    @Composable
    private fun QuakeCard() {
        tick.intValue // strong skipping対策: 外部状態を読み直す
        val p = flatPalette()
        FlatCard {
            SectionTitle("地震情報（直近）")
            val list = quakes
            if (list == null) {
                if (quakeError != null) {
                    Text(
                        "地震情報を取得できませんでした", fontSize = 15.sp,
                        fontWeight = FontWeight.Bold, color = p.text,
                    )
                    FlatOutlinedButton("再試行", { loadQuakes(true) })
                } else {
                    NoteText("取得中…")
                }
                return@FlatCard
            }
            if (list.isEmpty()) {
                NoteText("直近の地震情報はありません。")
                return@FlatCard
            }
            val shown = list.take(10)
            shown.forEachIndexed { index, quake ->
                key(quake.eid) {
                    QuakeRow(quake)
                }
                if (index < shown.size - 1) {
                    Box(
                        Modifier.fillMaxWidth().height(1.dp)
                            .background(p.border),
                    )
                }
            }
            if (quakeError != null) {
                NoteText(
                    "最新の情報を取得できませんでした（" +
                        SimpleDateFormat("M/d HH:mm", Locale.JAPAN)
                            .format(Date(quakesFetchedAt)) + "時点の一覧です）。",
                )
            }
        }
    }

    @Composable
    private fun QuakeRow(quake: JmaData.Quake) {
        val p = flatPalette()
        val expanded = quake.eid == expandedQuakeEid
        Column {
            Row(
                Modifier.fillMaxWidth()
                    .clickable {
                        if (expanded) {
                            expandedQuakeEid = null
                            quakeDetail = null
                            bump()
                        } else {
                            expandedQuakeEid = quake.eid
                            quakeDetail = null
                            quakeDetailError = null
                            bump()
                            loadQuakeDetail(quake)
                        }
                    }
                    .padding(vertical = 8.dp)
                    .semantics {
                        contentDescription =
                            DisasterLogic.dateTimeLabel(quake.originTime) + " " +
                                quake.hypocenter + " 最大震度" +
                                DisasterLogic.intensityLabel(quake.maxIntensity) +
                                "。タップで詳細を" + if (expanded) "閉じる" else "開く"
                    },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        DisasterLogic.dateTimeLabel(quake.originTime) + "　" +
                            quake.hypocenter.ifEmpty { quake.title },
                        fontSize = 15.sp, fontWeight = FontWeight.Bold,
                        color = p.text, maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val sub = buildString {
                        if (quake.magnitude.isNotEmpty()) {
                            append("M").append(quake.magnitude).append("　")
                        }
                        append("最大震度")
                        append(DisasterLogic.intensityLabel(quake.maxIntensity))
                    }
                    Text(sub, fontSize = 13.sp, color = p.muted)
                }
                Text(
                    if (expanded) "⌃" else "⌄", fontSize = 16.sp,
                    color = p.muted, modifier = Modifier.padding(start = 8.dp),
                )
            }
            if (expanded) QuakeDetailView()
        }
    }

    private fun loadQuakeDetail(quake: JmaData.Quake) {
        Thread {
            try {
                val detail = JmaData.fetchQuakeDetail(quake)
                runOnUiThread {
                    if (quake.eid == expandedQuakeEid) {
                        quakeDetail = detail
                        bump()
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    if (quake.eid == expandedQuakeEid) {
                        quakeDetailError = e.javaClass.simpleName
                        bump()
                    }
                }
            }
        }.start()
    }

    @Composable
    private fun QuakeDetailView() {
        tick.intValue // strong skipping対策: 外部状態を読み直す
        val p = flatPalette()
        Column(
            Modifier.fillMaxWidth()
                .background(p.background, RoundedCornerShape(9.dp))
                .border(1.dp, p.border, RoundedCornerShape(9.dp))
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            val detail = quakeDetail
            if (detail == null) {
                NoteText(
                    if (quakeDetailError != null) {
                        "詳細を取得できませんでした。"
                    } else {
                        "詳細を取得中…"
                    },
                )
                return@Column
            }
            val head = buildString {
                if (detail.hypocenter.isNotEmpty()) {
                    append("震源地 ").append(detail.hypocenter)
                }
                if (!detail.depthKm.isNaN()) {
                    append("　深さ約").append(Math.round(detail.depthKm))
                    append("km")
                }
                if (detail.magnitude.isNotEmpty()) {
                    append("　M").append(detail.magnitude)
                }
            }
            if (head.isNotEmpty()) {
                Text(head, fontSize = 14.sp, color = p.text)
            }
            if (detail.tsunamiText.isNotEmpty()) {
                Text(
                    detail.tsunamiText, fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (detail.tsunamiText.contains("心配はあり")) {
                        p.text
                    } else {
                        p.error
                    },
                    lineHeight = 19.sp,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            for (line in detail.prefLines) {
                Text(
                    line, fontSize = 13.sp, color = p.text, lineHeight = 18.sp,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
    }

    // ---------- 地点・設定 tab ----------

    @Composable
    private fun SettingsTab() {
        tick.intValue
        ScreenHeader("地点・設定")
        PlacesCard()
        CardSpacer()
        SearchCard()
        CardSpacer()
        WidgetModelCard()
        CardSpacer()
        ThemeCard()
        CardSpacer()
        SourcesCard()
        CardSpacer()
        DiagCard()
    }

    @Composable
    private fun PlacesCard() {
        tick.intValue // strong skipping対策: 外部状態を読み直す
        FlatCard {
            SectionTitle("地点")
            FlatSwitchRow(
                label = "現在地を使う",
                checked = WeatherData.useCurrentLocation(this@MainActivity),
                onCheckedChange = { checked ->
                    WeatherData.setUseCurrentLocation(this@MainActivity, checked)
                    if (checked &&
                        !WeatherData.hasLocationPermission(this@MainActivity)
                    ) {
                        locationPermissionLauncher.launch(
                            Manifest.permission.ACCESS_COARSE_LOCATION,
                        )
                    }
                    if (!checked &&
                        WeatherData.selectedPlaceId(this@MainActivity) == "current"
                    ) {
                        val places = WeatherData.places(this@MainActivity)
                        if (places.isNotEmpty()) {
                            WeatherData.setSelectedPlaceId(
                                this@MainActivity, places[0].id,
                            )
                        }
                    }
                    bump()
                    loadSelectedPlace(false)
                    WidgetSupport.updateAll(this@MainActivity, true)
                },
                note = if (WeatherData.hasLocationPermission(this@MainActivity)) {
                    "位置情報は使用中のみ、おおよその位置を使います。"
                } else {
                    "位置情報の許可がありません。登録地点だけでも使えます。"
                },
            )

            val p = flatPalette()
            Text(
                "登録地点", fontSize = 15.sp, fontWeight = FontWeight.Bold,
                color = p.text, modifier = Modifier.padding(top = 14.dp),
            )
            NoteText("≡ を長押ししてドラッグすると並び替えできます。")

            val places = dragPlaces.value
                ?: WeatherData.places(this@MainActivity)
            Column {
                for (place in places) {
                    key(place.id) {
                        PlaceRow(place)
                    }
                }
            }
        }
    }

    @Composable
    private fun PlaceRow(place: WeatherLogic.Place) {
        val p = flatPalette()
        val density = LocalDensity.current
        val rowHeightPx = with(density) { 60.dp.toPx() }
        val dragging = draggingId.value == place.id
        Row(
            Modifier.fillMaxWidth().height(60.dp)
                .zIndex(if (dragging) 1f else 0f)
                .offset {
                    IntOffset(
                        0,
                        if (dragging) dragOffsetY.floatValue.roundToInt() else 0,
                    )
                }
                .background(
                    if (dragging) p.secondaryFill else Color.Transparent,
                    RoundedCornerShape(9.dp),
                )
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "≡", fontSize = 22.sp, color = p.muted,
                textAlign = TextAlign.Center,
                modifier = Modifier.width(44.dp).fillMaxSize()
                    .semantics {
                        contentDescription = place.label() + "を並び替え"
                    }
                    .pointerInput(place.id) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = {
                                dragPlaces.value =
                                    WeatherData.places(this@MainActivity)
                                draggingId.value = place.id
                                dragOffsetY.floatValue = 0f
                            },
                            onDragEnd = { finishPlaceDrag() },
                            onDragCancel = { finishPlaceDrag() },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                dragOffsetY.floatValue += dragAmount.y
                                val order = dragPlaces.value
                                    ?: return@detectDragGesturesAfterLongPress
                                var index = order.indexOfFirst {
                                    it.id == place.id
                                }
                                if (index < 0) {
                                    return@detectDragGesturesAfterLongPress
                                }
                                var next = order
                                while (dragOffsetY.floatValue >
                                    rowHeightPx * 0.55f &&
                                    index < next.size - 1
                                ) {
                                    next = next.toMutableList().also {
                                        val item = it.removeAt(index)
                                        it.add(index + 1, item)
                                    }
                                    index++
                                    dragOffsetY.floatValue -= rowHeightPx
                                }
                                while (dragOffsetY.floatValue <
                                    -rowHeightPx * 0.55f && index > 0
                                ) {
                                    next = next.toMutableList().also {
                                        val item = it.removeAt(index)
                                        it.add(index - 1, item)
                                    }
                                    index--
                                    dragOffsetY.floatValue += rowHeightPx
                                }
                                if (next !== order) dragPlaces.value = next
                            },
                        )
                    }
                    .padding(top = 12.dp),
            )
            Column(
                Modifier.weight(1f)
                    .clickable {
                        selectPlace(place.id)
                        selectTab(0)
                    },
            ) {
                Text(
                    place.name, fontSize = 16.sp, color = p.text, maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (place.detail.isNotEmpty()) {
                    Text(
                        place.detail, fontSize = 13.sp, color = p.muted,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Text(
                "削除", fontSize = 14.sp, color = p.error,
                modifier = Modifier
                    .clickable { confirmDeletePlace(place) }
                    .padding(start = 12.dp, top = 12.dp, end = 4.dp, bottom = 12.dp)
                    .semantics {
                        contentDescription = place.label() + "を削除"
                    },
            )
        }
    }

    private fun finishPlaceDrag() {
        val order = dragPlaces.value
        draggingId.value = null
        dragOffsetY.floatValue = 0f
        dragPlaces.value = null
        if (order != null) {
            WeatherData.savePlaces(this, order)
            Toast.makeText(this, "並び替えを保存しました", Toast.LENGTH_SHORT)
                .show()
        }
        bump()
    }

    private fun confirmDeletePlace(place: WeatherLogic.Place) {
        val places = WeatherData.places(this)
        if (places.size <= 1 && !WeatherData.useCurrentLocation(this)) {
            Toast.makeText(
                this,
                "地点が1つもなくなります。先に別の地点を追加してください",
                Toast.LENGTH_LONG,
            ).show()
            return
        }
        dialogState.value = DialogState.DeletePlace(place)
    }

    private fun deletePlace(place: WeatherLogic.Place) {
        val next = WeatherData.places(this).filter { it.id != place.id }
        WeatherData.savePlaces(this, next)
        if (place.id == WeatherData.selectedPlaceId(this)) {
            WeatherData.setSelectedPlaceId(
                this, if (next.isEmpty()) "current" else next[0].id,
            )
        }
        if (place.id == WeatherData.widgetPlaceId(this)) {
            WeatherData.setWidgetPlaceId(this, "")
        }
        bump()
        loadSelectedPlace(false)
        WidgetSupport.updateAll(this, true)
    }

    @Composable
    private fun SearchCard() {
        tick.intValue // strong skipping対策: 外部状態を読み直す
        FlatCard {
            SectionTitle("地点を追加")
            NoteText(
                "市区町村名で検索してください（例：新宿区、大阪市、横浜市）。" +
                    "駅名や「東京」のような短い名前は見つからないことがあります。",
            )
            VerticalSpace(8)
            FlatTextField(
                value = searchQuery.value,
                onValueChange = { searchQuery.value = it },
                hint = "地名を入力",
            )
            FlatButton("検索して追加", {
                val query = searchQuery.value.trim()
                if (query.isEmpty()) {
                    Toast.makeText(
                        this@MainActivity, "地名を入れてください",
                        Toast.LENGTH_SHORT,
                    ).show()
                } else {
                    searchPlaces(query)
                }
            })
            FlatOutlinedButton("地図でピンを置いて追加", {
                dialogState.value = DialogState.MapPin
            })
        }
    }

    private fun searchPlaces(query: String) {
        Toast.makeText(this, "検索中…", Toast.LENGTH_SHORT).show()
        Thread {
            try {
                val results = WeatherData.searchPlaces(query)
                runOnUiThread {
                    if (results.isEmpty()) {
                        Toast.makeText(
                            this,
                            "見つかりませんでした。市区町村名で試してください",
                            Toast.LENGTH_LONG,
                        ).show()
                    } else {
                        dialogState.value = DialogState.SearchResults(results)
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(
                        this, "検索できませんでした（通信を確認してください）",
                        Toast.LENGTH_LONG,
                    ).show()
                }
            }
        }.start()
    }

    private fun addPlace(place: WeatherLogic.Place) {
        val places = WeatherData.places(this)
        for (existing in places) {
            if (existing.sameSpot(place)) {
                Toast.makeText(this, "すでに登録されています", Toast.LENGTH_SHORT)
                    .show()
                selectPlace(existing.id)
                selectTab(0)
                return
            }
        }
        places.add(place)
        WeatherData.savePlaces(this, places)
        bump()
        selectPlace(place.id)
        selectTab(0)
        Toast.makeText(this, place.label() + "を追加しました", Toast.LENGTH_SHORT)
            .show()
    }

    @Composable
    private fun WidgetModelCard() {
        tick.intValue // strong skipping対策: 外部状態を読み直す
        FlatCard {
            SectionTitle("ウィジェットと予報モデル")
            val widgetId = WeatherData.widgetPlaceId(this@MainActivity)
            var widgetLabel = "天気タブの地点に合わせる"
            if (widgetId == "current") {
                widgetLabel = "現在地"
            } else if (widgetId.isNotEmpty()) {
                for (place in WeatherData.places(this@MainActivity)) {
                    if (place.id == widgetId) widgetLabel = place.label()
                }
            }
            FlatOutlinedButton(
                "ウィジェットの地点　" + widgetLabel, { pickWidgetPlace() },
            )
            NoteText(
                "統合時計と天気ウィジェットの両方に使います。" +
                    "約30分ごとに更新されます。",
            )
            FlatOutlinedButton(
                "ニュースボタンで開くアプリ　" +
                    WeatherData.newsLabel(this@MainActivity),
                { pickNewsApp() },
            )
            NoteText(
                "統合時計ウィジェットの「ニュース」で開きます。" +
                    "未設定のときは、日経電子版があればそれを開きます。",
            )
            FlatOutlinedButton(
                "予報モデル　" +
                    WeatherLogic.modelLabel(WeatherData.model(this@MainActivity)),
                { pickModel() },
            )
            NoteText(
                "自動選択は地点ごとに最適なモデルを組み合わせます。" +
                    "モデルによっては降水確率が表示されないことがあります。",
            )
        }
    }

    private fun pickWidgetPlace() {
        val labels = mutableListOf("天気タブの地点に合わせる")
        val ids = mutableListOf("")
        if (WeatherData.useCurrentLocation(this@MainActivity)) {
            labels.add("現在地")
            ids.add("current")
        }
        for (place in WeatherData.places(this)) {
            labels.add(place.label())
            ids.add(place.id)
        }
        val checked = maxOf(0, ids.indexOf(WeatherData.widgetPlaceId(this)))
        dialogState.value = DialogState.Picker(
            title = "ウィジェットの地点",
            labels = labels,
            keys = ids.map { "widget:" + it },
            checked = checked,
        ) { which ->
            WeatherData.setWidgetPlaceId(this, ids[which])
            bump()
            WidgetSupport.updateAll(this, true)
        }
    }

    /** Pick the app the clock widget's news button opens, from
     * installed launchable apps (日経電子版 pinned first). */
    private fun pickNewsApp() {
        val main = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = packageManager.queryIntentActivities(main, 0)
        val labels = mutableListOf<String>()
        val packages = mutableListOf<String>()
        for (info in resolved) {
            val pkg = info.activityInfo.packageName
            if (pkg == packageName || packages.contains(pkg)) continue
            packages.add(pkg)
            labels.add(info.loadLabel(packageManager).toString())
        }
        val order = packages.indices.sortedWith { a, b ->
            val aDefault = WeatherLogic.NEWS_DEFAULT_PACKAGE == packages[a]
            val bDefault = WeatherLogic.NEWS_DEFAULT_PACKAGE == packages[b]
            if (aDefault != bDefault) {
                if (aDefault) -1 else 1
            } else {
                labels[a].compareTo(labels[b])
            }
        }
        val sortedLabels = order.map { labels[it] }
        val sortedPackages = order.map { packages[it] }
        val checked = sortedPackages.indexOf(WeatherData.newsPackage(this))
        dialogState.value = DialogState.Picker(
            title = "ニュースボタンで開くアプリ",
            labels = sortedLabels,
            keys = sortedPackages,
            checked = checked,
        ) { which ->
            WeatherData.setNewsPackage(
                this, sortedPackages[which], sortedLabels[which],
            )
            bump()
            WidgetSupport.updateAll(this, false)
        }
    }

    private fun pickModel() {
        var checked = 0
        for (i in WeatherLogic.MODEL_VALUES.indices) {
            if (WeatherLogic.MODEL_VALUES[i] == WeatherData.model(this)) {
                checked = i
            }
        }
        dialogState.value = DialogState.Picker(
            title = "予報モデル",
            labels = WeatherLogic.MODEL_LABELS.toList(),
            keys = WeatherLogic.MODEL_VALUES.toList(),
            checked = checked,
        ) { which ->
            WeatherData.setModel(this, WeatherLogic.MODEL_VALUES[which])
            bump()
            loadSelectedPlace(true)
            WidgetSupport.updateAll(this, true)
        }
    }

    @Composable
    private fun ThemeCard() {
        tick.intValue // strong skipping対策: 外部状態を読み直す
        FlatCard {
            SectionTitle("表示テーマ")
            VerticalSpace(6)
            FlatThemeModeSelector(
                themeMode.value,
                onModeChange = { mode ->
                    themeMode.value = mode
                    ThemeModeStore.save(this@MainActivity, mode)
                },
            )
            NoteText("ウィジェットの見た目は変わりません。")
        }
    }

    @Composable
    private fun SourcesCard() {
        tick.intValue // strong skipping対策: 外部状態を読み直す
        FlatCard {
            SectionTitle("データ源とバージョン")
            SourceRow(
                "予報・地点検索", "Open-Meteo (CC BY 4.0)",
                "https://open-meteo.com/",
            )
            SourceRow(
                "雨雲・警報・地震・津波・台風", "気象庁",
                "https://www.jma.go.jp/",
            )
            SourceRow(
                "地図・住所検索", "国土地理院 地理院タイル",
                "https://maps.gsi.go.jp/development/ichiran.html",
            )
            NoteText(
                "そら模様 v0.8",
                modifier = Modifier.padding(top = 10.dp),
            )
        }
    }

    @Composable
    private fun SourceRow(label: String, source: String, url: String) {
        val p = flatPalette()
        Row(
            Modifier.fillMaxWidth()
                .clickable { openUrl(url) }
                .padding(vertical = 7.dp)
                .semantics { contentDescription = source + "のページを開く" },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                label, fontSize = 14.sp, color = p.text,
                modifier = Modifier.weight(1f),
            )
            Text(
                source + " ›", fontSize = 14.sp,
                color = if (p.dark) Color(0xFF7FB6E4) else Color(0xFF2E7FC2),
                textAlign = TextAlign.End,
            )
        }
    }

    private fun openUrl(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: RuntimeException) {
            Toast.makeText(this, "ページを開けませんでした", Toast.LENGTH_SHORT)
                .show()
        }
    }

    // ---------- 診断カード ----------

    @Composable
    private fun DiagCard() {
        tick.intValue // strong skipping対策: 外部状態を読み直す
        val p = flatPalette()
        FlatCard {
            SectionTitle("診断")
            NoteText(
                "不具合の連絡用に、アプリの状態とログを送信します。" +
                    "地点名・座標・検索した地名は含みません。",
            )
            Text(
                Diagnostics.dispatch().statusLine(
                    this@MainActivity, ReportLog.hasCrash(this@MainActivity),
                ),
                fontSize = 13.sp, color = p.text, lineHeight = 18.sp,
                modifier = Modifier.padding(top = 8.dp, bottom = 2.dp),
            )
            FlatOutlinedButton("レポートを送信", {
                startSend("manual", ReportLog.buildReport(this@MainActivity))
            })
            val unsentCrash = Diagnostics.dispatch().hasUnsentCrash(
                this@MainActivity, ReportLog.hasCrash(this@MainActivity),
            )
            if (Diagnostics.dispatch().hasPending(this@MainActivity) ||
                unsentCrash
            ) {
                FlatOutlinedButton("再送", {
                    if (Diagnostics.dispatch().hasPending(this@MainActivity)) {
                        val started = Diagnostics.dispatch().resendPending(
                            this@MainActivity, sendDone("resend"),
                        )
                        Toast.makeText(
                            this@MainActivity,
                            if (started) "送信中…" else "送信中です",
                            Toast.LENGTH_SHORT,
                        ).show()
                    } else {
                        startSend(
                            "crash", ReportLog.buildReport(this@MainActivity),
                        )
                    }
                })
            }
        }
    }

    private fun startSend(kind: String, body: String) {
        val started = Diagnostics.dispatch().send(this, kind, body, sendDone(kind))
        Toast.makeText(
            this, if (started) "送信中…" else "送信中です", Toast.LENGTH_SHORT,
        ).show()
    }

    private fun sendDone(kind: String): ReportDispatch.Done {
        val app = applicationContext
        return ReportDispatch.Done { ok, message ->
            if (ok) {
                ReportLog.clearCrash(app)
                Diagnostics.dispatch().clearCrashPending(app)
            }
            ReportLog.log(
                app,
                "report send kind=" + kind + " " +
                    if (ok) "ok" else "failed: " + message,
            )
            runOnUiThread {
                Toast.makeText(this, message, Toast.LENGTH_LONG).show()
                bump()
            }
        }
    }

    // ComponentActivity では onRequestPermissionsResult を上書きできない
    // ため、Activity Result API で現在地の許可を受ける。
    private val locationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (!granted) {
            Toast.makeText(
                this, "位置情報が許可されませんでした。登録地点で使えます",
                Toast.LENGTH_LONG,
            ).show()
        }
        bump()
        loadSelectedPlace(false)
        WidgetSupport.updateAll(this, true)
    }

    // ---------- dialogs ----------

    @Composable
    private fun Dialogs() {
        when (val state = dialogState.value) {
            null -> Unit
            is DialogState.DeletePlace -> {
                Dialog(onDismissRequest = { dialogState.value = null }) {
                    FlatCard {
                        SectionTitle("地点を削除")
                        VerticalSpace(6)
                        BodyText(state.place.label() + "を削除しますか？")
                        VerticalSpace(8)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FlatOutlinedButton(
                                "キャンセル", { dialogState.value = null },
                                modifier = Modifier.weight(1f),
                            )
                            FlatOutlinedButton(
                                "削除",
                                {
                                    dialogState.value = null
                                    deletePlace(state.place)
                                },
                                modifier = Modifier.weight(1f), danger = true,
                            )
                        }
                    }
                }
            }
            is DialogState.SearchResults -> {
                PickerDialog(
                    title = "追加する地点を選ぶ",
                    labels = state.results.map { it.label() },
                    keys = state.results.map {
                        it.id + "@" + it.lat + "," + it.lon
                    },
                    checked = -1,
                    onPick = { which ->
                        dialogState.value = null
                        addPlace(state.results[which])
                    },
                )
            }
            is DialogState.Picker -> {
                PickerDialog(
                    title = state.title,
                    labels = state.labels,
                    keys = state.keys,
                    checked = state.checked,
                    onPick = { which ->
                        dialogState.value = null
                        state.onPick(which)
                    },
                )
            }
            DialogState.MapPin -> MapPinDialog()
        }
    }

    /**
     * 一覧から選ぶダイアログ。項目数が多い（ニュースアプリ選択）ため
     * LazyColumn で、項目には安定した key と contentType を付け、
     * 省略・取り違えを防ぐ。
     */
    @Composable
    private fun PickerDialog(
        title: String,
        labels: List<String>,
        keys: List<String>,
        checked: Int,
        onPick: (Int) -> Unit,
    ) {
        val p = flatPalette()
        Dialog(onDismissRequest = { dialogState.value = null }) {
            FlatCard {
                SectionTitle(title)
                VerticalSpace(6)
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    itemsIndexed(
                        labels,
                        key = { index, _ -> keys.getOrElse(index) { "item-$index" } },
                        contentType = { _, _ -> "picker-row" },
                    ) { index, label ->
                        Row(
                            Modifier.fillMaxWidth()
                                .clickable { onPick(index) }
                                .padding(vertical = 12.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                if (index == checked) "●" else "○",
                                fontSize = 14.sp,
                                color = if (index == checked) {
                                    flatAccent()
                                } else {
                                    p.muted
                                },
                                modifier = Modifier.width(28.dp),
                            )
                            Text(
                                label, fontSize = 15.sp, color = p.text,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (index < labels.size - 1) {
                            Box(
                                Modifier.fillMaxWidth().height(1.dp)
                                    .background(p.border),
                            )
                        }
                    }
                }
                FlatOutlinedButton("キャンセル", { dialogState.value = null })
            }
        }
    }

    /** 地図ピンで地点を追加するダイアログ（中心ピンを合わせて登録）。 */
    @Composable
    private fun MapPinDialog() {
        val p = flatPalette()
        val base = remember { WeatherData.selectedPlace(this@MainActivity) }
        val map = remember {
            MapView(this@MainActivity).apply {
                setZoomRange(5.0, 15.0)
                setCenter(
                    base?.lat ?: WeatherData.DEFAULT_LAT,
                    base?.lon ?: WeatherData.DEFAULT_LON,
                    11.0,
                )
                setCenterPin(true)
                setAttribution("出典: 国土地理院")
            }
        }
        var name by remember { mutableStateOf("") }
        var coordLabel by remember { mutableStateOf("") }
        val candidate = remember { arrayOf("") }
        val detail = remember { arrayOf("") }
        val pending = remember { arrayOfNulls<Runnable>(1) }

        fun reverseGeocode() {
            val lat = map.centerLat()
            val lon = map.centerLon()
            coordLabel = String.format(Locale.JAPAN, "緯度 %.4f　経度 %.4f", lat, lon)
            Thread {
                try {
                    val result = JmaData.reverseGeocode(this@MainActivity, lat, lon)
                    runOnUiThread {
                        val found = if (result.municipalityName.isNotEmpty()) {
                            result.municipalityName + result.townName
                        } else {
                            result.townName
                        }
                        detail[0] = result.prefectureName
                        if (found.isNotEmpty() &&
                            (name.trim().isEmpty() || name == candidate[0])
                        ) {
                            candidate[0] = found
                            name = found
                        }
                    }
                } catch (ignored: Exception) {
                    // Name stays manual; registration still works.
                }
            }.start()
        }

        DisposableEffect(map) {
            map.setCenterListener { lat, lon ->
                coordLabel = String.format(
                    Locale.JAPAN, "緯度 %.4f　経度 %.4f", lat, lon,
                )
                pending[0]?.let { handler.removeCallbacks(it) }
                val runnable = Runnable { reverseGeocode() }
                pending[0] = runnable
                handler.postDelayed(runnable, 600)
            }
            onDispose {
                pending[0]?.let { handler.removeCallbacks(it) }
                map.setCenterListener(null)
            }
        }
        LaunchedEffect(Unit) { reverseGeocode() }

        Dialog(onDismissRequest = { dialogState.value = null }) {
            FlatCard {
                SectionTitle("地図で地点を追加")
                VerticalSpace(6)
                NoteText("地図を動かして、ピンの位置を登録したい地点に合わせてください。")
                AndroidView(
                    factory = {
                        (map.parent as? android.view.ViewGroup)?.removeView(map)
                        map
                    },
                    update = { it.setDarkTheme(p.dark) },
                    modifier = Modifier.fillMaxWidth().height(340.dp)
                        .padding(vertical = 8.dp),
                )
                FlatTextField(
                    value = name,
                    onValueChange = { name = it },
                    hint = "地点名",
                )
                NoteText(
                    coordLabel,
                    modifier = Modifier.padding(top = 4.dp),
                )
                VerticalSpace(8)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FlatOutlinedButton(
                        "キャンセル", { dialogState.value = null },
                        modifier = Modifier.weight(1f),
                    )
                    FlatButton(
                        "この地点を登録",
                        {
                            val placeName = name.trim().ifEmpty { "登録地点" }
                            val place = WeatherLogic.Place(
                                null, placeName, detail[0],
                                map.centerLat(), map.centerLon(), false,
                            )
                            dialogState.value = null
                            addPlace(place)
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}
