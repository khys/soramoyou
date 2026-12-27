package io.github.khys.soramoyou;

import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

/** Display-item settings for one placed clock widget, shown when
 * the widget is placed and again on reconfigure (long-press the
 * widget, Android 12+). Time and current weather always show;
 * the switches below are per widget instance, so information
 * that overlaps another widget can be removed from this one
 * only. Default is everything on. */
public class ClockWidgetConfigureActivity extends Activity {
    private int widgetId = AppWidgetManager.INVALID_APPWIDGET_ID;
    private Switch dateSwitch;
    private Switch alarmSwitch;
    private Switch weekSwitch;
    private Switch warningSwitch;
    private Switch newsSwitch;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // Backing out of a fresh placement cancels the widget.
        setResult(RESULT_CANCELED);

        Bundle extras = getIntent().getExtras();
        if (extras != null) {
            widgetId = extras.getInt(
                    AppWidgetManager.EXTRA_APPWIDGET_ID,
                    AppWidgetManager.INVALID_APPWIDGET_ID);
        }
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish();
            return;
        }
        WeatherLogic.ClockWidgetItems items =
                WeatherData.clockWidgetItems(this, widgetId);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFFF7F8FA);
        int pad = dp(16);
        root.setPadding(pad, pad, pad, pad);

        TextView title = new TextView(this);
        title.setText("ウィジェットの表示項目");
        title.setTextSize(20);
        title.setTextColor(0xFF232F3E);
        title.setTypeface(title.getTypeface(),
                android.graphics.Typeface.BOLD);
        root.addView(title);

        TextView note = new TextView(this);
        note.setText("時刻と現在の天気は常に表示されます。"
                + "消した項目の分だけ、残りが広がります。"
                + "この設定はこのウィジェットだけに効きます。");
        note.setTextSize(13);
        note.setTextColor(0xFF6B7684);
        LinearLayout.LayoutParams noteParams =
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT);
        noteParams.topMargin = dp(6);
        noteParams.bottomMargin = dp(14);
        root.addView(note, noteParams);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setColor(0xFFFFFFFF);
        cardBg.setCornerRadius(dp(12));
        cardBg.setStroke(Math.max(1, dp(1)), 0xFFE7EBEF);
        card.setBackground(cardBg);
        int cardPad = dp(6);
        card.setPadding(cardPad, cardPad, cardPad, cardPad);

        dateSwitch = addRow(card, "日付", items.date);
        alarmSwitch = addRow(card, "次のアラーム", items.alarm);
        weekSwitch = addRow(card, "週間予報", items.week);
        warningSwitch = addRow(card, "警報・注意報の行",
                items.warning);
        newsSwitch = addRow(card, "ニュースボタン", items.news);
        root.addView(card);

        Button done = new Button(this);
        done.setText("完了");
        done.setTextSize(16);
        done.setTextColor(0xFFFFFFFF);
        GradientDrawable doneBg = new GradientDrawable();
        doneBg.setColor(Draw.NAVY);
        doneBg.setCornerRadius(dp(10));
        done.setBackground(doneBg);
        LinearLayout.LayoutParams doneParams =
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, dp(52));
        doneParams.topMargin = dp(16);
        done.setOnClickListener(v -> saveAndFinish());
        root.addView(done, doneParams);

        ScrollView scroll = new ScrollView(this);
        scroll.addView(root);
        setContentView(scroll);
    }

    private Switch addRow(LinearLayout card, String label,
                          boolean checked) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int pad = dp(10);
        row.setPadding(pad, dp(8), pad, dp(8));

        TextView text = new TextView(this);
        text.setText(label);
        text.setTextSize(16);
        text.setTextColor(0xFF232F3E);
        row.addView(text, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        Switch toggle = new Switch(this);
        toggle.setChecked(checked);
        toggle.setContentDescription(label);
        row.addView(toggle);
        row.setOnClickListener(v -> toggle.toggle());
        card.addView(row);
        return toggle;
    }

    private void saveAndFinish() {
        WeatherData.setClockWidgetItems(this, widgetId,
                new WeatherLogic.ClockWidgetItems(
                        dateSwitch.isChecked(),
                        alarmSwitch.isChecked(),
                        weekSwitch.isChecked(),
                        warningSwitch.isChecked(),
                        newsSwitch.isChecked()));
        // A configure activity must render the widget itself:
        // onUpdate is not called for the initial placement.
        WidgetSupport.updateAll(this, true);
        Intent result = new Intent();
        result.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId);
        setResult(RESULT_OK, result);
        finish();
    }

    private int dp(int value) {
        return Math.round(value
                * getResources().getDisplayMetrics().density);
    }
}
