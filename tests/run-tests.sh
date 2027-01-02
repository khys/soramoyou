#!/bin/bash
# JVM tests (weather / disaster logic + diagnostics report logic)
# and the Compose guards. Runs in CI on every push / PR.
set -e
cd "$(dirname "$0")/.."
bash tests/check-flat-buttons.sh
bash tests/check-compose-insets.sh
bash tests/check-screen-previews.sh
TC="${ANDROID_TOOLCHAIN:-$HOME/workspace/android-toolchain}"
if [ -z "$JAVA_HOME" ] && [ -x "$TC/jdk/bin/javac" ]; then
  export JAVA_HOME="$TC/jdk"
fi
if [ -n "$JAVA_HOME" ]; then
  PATH="$JAVA_HOME/bin:$PATH"
fi
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$TC/sdk}}"
AJAR="$SDK/platforms/android-36/android.jar"
SRC=app/src/main/java/io/github/khys/soramoyou
DIAG=libs/ui-kit/diagnostics/src/main/java/io/github/khys/diagnostics
OUT=tests/build; rm -rf "$OUT"; mkdir -p "$OUT"
# ReportSender / ReportDispatch は ui-kit repo の :diagnostics
# モジュールへ移行済み。アプリ側の ReportTest はその実体に対して
# ペイロード形式・状態行が変わらないことを確かめる。
javac -encoding UTF-8 -cp "$AJAR" -d "$OUT" \
  "$SRC/WeatherLogic.java" \
  "$SRC/DisasterLogic.java" \
  "$DIAG/ReportConfig.java" \
  "$DIAG/ReportSender.java" \
  "$DIAG/ReportDispatch.java" \
  tests/WeatherLogicTest.java \
  tests/ReportTest.java \
  tests/DisasterLogicTest.java
java -cp "$OUT" WeatherLogicTest
java -cp "$OUT:$AJAR" ReportTest
java -cp "$OUT" io.github.khys.soramoyou.DisasterLogicTest
# Version stamps must agree everywhere.
V_GRADLE="$(grep -o 'versionName "[^"]*"' app/build.gradle | cut -d'"' -f2)"
C_GRADLE="$(grep -o 'versionCode [0-9]*' app/build.gradle | awk '{print $2}')"
V_MANIFEST="$(grep -o 'versionName [0-9.]*' app/src/main/AndroidManifest.xml | awk '{print $2}')"
C_MANIFEST="$(grep -o 'versionCode [0-9]*' app/src/main/AndroidManifest.xml | awk '{print $2}')"
V_SCREEN="$(grep -o 'そら模様 v[0-9.]*' "$SRC/MainActivity.kt" | sed 's/.* v//')"
V_UA="$(grep -rho 'Soramoyou/[0-9.]*' "$SRC" | sort -u | sed 's|Soramoyou/||')"
if [ "$V_GRADLE" != "$V_MANIFEST" ] || [ "$C_GRADLE" != "$C_MANIFEST" ] \
    || [ "$V_GRADLE" != "$V_SCREEN" ] || [ "$V_GRADLE" != "$V_UA" ]; then
  echo "VERSION MISMATCH: gradle=$V_GRADLE/$C_GRADLE manifest=$V_MANIFEST/$C_MANIFEST screen=$V_SCREEN ua=$V_UA" >&2
  exit 1
fi
echo "version stamps in sync: $V_GRADLE (code $C_GRADLE)"
