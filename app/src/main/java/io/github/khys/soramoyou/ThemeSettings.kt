package io.github.khys.soramoyou

import android.content.Context
import androidx.compose.runtime.Composable
import io.github.khys.uikit.FlatColors
import io.github.khys.uikit.FlatTheme
import io.github.khys.uikit.FlatThemeMode

/**
 * 表示テーマ（システムに従う／明るい／暗い）の保存と適用。
 *
 * 土台は共通ライブラリ ui-kit（libs/ui-kit、v0.1.7 に固定）で、
 * アプリ色は従来どおり紺 #232F3E。暗テーマでは ui-kit が紺を
 * 白へ寄せて沈みを防ぐ。選択の保存はアプリ側の担当で、既存の
 * 設定と同じ SharedPreferences に "theme_mode" として文字列で置く
 * （enum 名は保存しない。地点・ウィジェットの保存形式は変えない）。
 * ウィジェット描画はテーマに追随させない（従来どおり）。
 */
object ThemeModeStore {
    fun load(context: Context): FlatThemeMode =
        when (WeatherData.prefs(context).getString("theme_mode", "system")) {
            "light" -> FlatThemeMode.Light
            "dark" -> FlatThemeMode.Dark
            else -> FlatThemeMode.System
        }

    fun save(context: Context, mode: FlatThemeMode) {
        WeatherData.prefs(context).edit().putString(
            "theme_mode",
            when (mode) {
                FlatThemeMode.Light -> "light"
                FlatThemeMode.Dark -> "dark"
                FlatThemeMode.System -> "system"
            },
        ).apply()
    }
}

/** そら模様のテーマ。画面はこれで包む。 */
@Composable
fun SoramoyouTheme(mode: FlatThemeMode, content: @Composable () -> Unit) {
    FlatTheme(accent = FlatColors.Navy, mode = mode, content = content)
}
