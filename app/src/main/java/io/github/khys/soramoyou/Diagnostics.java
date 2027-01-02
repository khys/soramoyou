package io.github.khys.soramoyou;

import io.github.khys.diagnostics.ReportConfig;
import io.github.khys.diagnostics.ReportDispatch;

/**
 * 診断レポート送信の設定と入口。送信の仕組みは ui-kit repo の
 * :diagnostics モジュール、送信先の値はここ（アプリ側）で注入する。
 * PROJECT_ID / API_KEY は google-services.json 相当の公開情報で
 * 秘密ではない（アクセス制御はセキュリティルールとAPIキー制限）。
 */
final class Diagnostics {
    private static final ReportDispatch DISPATCH = new ReportDispatch(
            ReportConfig.of("app-reports-khys", "AIzaSyCVYct0SF0U1rK7D-N4POjRttATNYg4KeY", "そら模様"));

    private Diagnostics() {}

    static ReportDispatch dispatch() {
        return DISPATCH;
    }
}
