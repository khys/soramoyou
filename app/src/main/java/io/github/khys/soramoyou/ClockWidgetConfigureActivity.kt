package io.github.khys.soramoyou

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.khys.uikit.FlatButton
import io.github.khys.uikit.FlatCard
import io.github.khys.uikit.FlatScreen
import io.github.khys.uikit.FlatSwitchRow
import io.github.khys.uikit.FlatThemeMode
import io.github.khys.uikit.NoteText
import io.github.khys.uikit.flatPalette

/**
 * Display-item settings for one placed clock widget, shown when
 * the widget is placed and again on reconfigure (long-press the
 * widget, Android 12+). Time and current weather always show;
 * the switches below are per widget instance, so information
 * that overlaps another widget can be removed from this one
 * only. Default is everything on.
 *
 * v0.8 で Compose + ui-kit へ移行。保存キー・ウィジェット描画は
 * 従来どおり（表示テーマは設定画面の選択に従う）。
 */
class ClockWidgetConfigureActivity : ComponentActivity() {

    private var widgetId = AppWidgetManager.INVALID_APPWIDGET_ID

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Backing out of a fresh placement cancels the widget.
        setResult(RESULT_CANCELED)

        widgetId = intent?.extras?.getInt(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID,
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }
        val initial = WeatherData.clockWidgetItems(this, widgetId)

        setContent {
            SoramoyouTheme(ThemeModeStore.load(this)) {
                var date by remember { mutableStateOf(initial.date) }
                var alarm by remember { mutableStateOf(initial.alarm) }
                var week by remember { mutableStateOf(initial.week) }
                var warning by remember { mutableStateOf(initial.warning) }
                var news by remember { mutableStateOf(initial.news) }

                ConfigureBody(
                    date = date, alarm = alarm, week = week,
                    warning = warning, news = news,
                    onDate = { date = it },
                    onAlarm = { alarm = it },
                    onWeek = { week = it },
                    onWarning = { warning = it },
                    onNews = { news = it },
                    onDone = {
                        saveAndFinish(
                            WeatherLogic.ClockWidgetItems(
                                date, alarm, week, warning, news,
                            ),
                        )
                    },
                )
            }
        }
    }

    private fun saveAndFinish(items: WeatherLogic.ClockWidgetItems) {
        WeatherData.setClockWidgetItems(this, widgetId, items)
        // A configure activity must render the widget itself:
        // onUpdate is not called for the initial placement.
        WidgetSupport.updateAll(this, true)
        val result = Intent()
        result.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
        setResult(RESULT_OK, result)
        finish()
    }
}

@Composable
private fun ConfigureBody(
    date: Boolean,
    alarm: Boolean,
    week: Boolean,
    warning: Boolean,
    news: Boolean,
    onDate: (Boolean) -> Unit,
    onAlarm: (Boolean) -> Unit,
    onWeek: (Boolean) -> Unit,
    onWarning: (Boolean) -> Unit,
    onNews: (Boolean) -> Unit,
    onDone: () -> Unit,
) {
    // FlatScreen が背景・スクロール・insets を内蔵する
    FlatScreen(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp)) {
        Text(
            "ウィジェットの表示項目",
            fontSize = 20.sp, fontWeight = FontWeight.Bold,
            color = flatPalette().text,
        )
        NoteText(
            "時刻と現在の天気は常に表示されます。" +
                "消した項目の分だけ、残りが広がります。" +
                "この設定はこのウィジェットだけに効きます。",
            modifier = Modifier.padding(top = 6.dp, bottom = 14.dp),
        )
        FlatCard {
            FlatSwitchRow("日付", date, onCheckedChange = onDate)
            FlatSwitchRow("次のアラーム", alarm, onCheckedChange = onAlarm)
            FlatSwitchRow("週間予報", week, onCheckedChange = onWeek)
            FlatSwitchRow("警報・注意報の行", warning, onCheckedChange = onWarning)
            FlatSwitchRow("ニュースボタン", news, onCheckedChange = onNews)
        }
        Spacer(Modifier.height(16.dp))
        FlatButton("完了", onDone)
    }
}

/** 最悪ケース（320dp・フォント1.3倍）のプレビュー。 */
@Preview(name = "Widget config light 320dp font 1.3", widthDp = 320, fontScale = 1.3f)
@Composable
private fun WidgetConfigPreviewLight() {
    SoramoyouTheme(FlatThemeMode.Light) { WidgetConfigPreviewBody() }
}

@Preview(name = "Widget config dark 320dp font 1.3", widthDp = 320, fontScale = 1.3f)
@Composable
private fun WidgetConfigPreviewDark() {
    SoramoyouTheme(FlatThemeMode.Dark) { WidgetConfigPreviewBody() }
}

@Composable
private fun WidgetConfigPreviewBody() {
    ConfigureBody(
        date = true, alarm = true, week = true, warning = true, news = true,
        onDate = {}, onAlarm = {}, onWeek = {}, onWarning = {}, onNews = {},
        onDone = {},
    )
}
