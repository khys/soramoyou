package io.github.khys.soramoyou;

import android.app.Application;

/** Installs crash recording. A recorded crash is sent automatically
 * on the next launch (kind=crash); if that fails it stays pending
 * for resend from the 診断 card. Manual reports are only sent when
 * the user taps the report button. Sending itself lives in the
 * ui-kit repo's :diagnostics module (see Diagnostics). */
public class SoramoyouApp extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        final Thread.UncaughtExceptionHandler previous =
                Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            ReportLog.recordCrash(this, thread, error);
            Diagnostics.dispatch().markCrashPending(this);
            if (previous != null) previous.uncaughtException(thread, error);
        });
        ReportLog.log(this, "app start");
        if (Diagnostics.dispatch().hasUnsentCrash(
                this, ReportLog.hasCrash(this))) {
            Diagnostics.dispatch().send(this, "crash",
                    ReportLog.buildReport(this), (ok, message) -> {
                        if (ok) {
                            ReportLog.clearCrash(this);
                            Diagnostics.dispatch().clearCrashPending(this);
                        }
                        ReportLog.log(this, "crash report send "
                                + (ok ? "ok" : "failed: " + message));
                    });
        }
    }
}
