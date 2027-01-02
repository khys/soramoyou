#!/bin/bash
# Flat-button guard (Compose + ui-kit): カード・ボタンが elevation の
# 影を持たないことと、共通UIが ui-kit 固定版であることを守る。
#  1. Button / OutlinedButton / Card の直接使用はアプリ側に無い
#     （ui-kit の FlatCard / FlatButton / FlatOutlinedButton を使う）
#  2. elevation / shadowElevation / tonalElevation は 0.dp のみ
#  3. ローカル FlatTheme.kt が復活していない（共通部品は ui-kit）
#  4. ui-kit の版固定: .gitmodules / settings.gradle の
#     includeBuild / 依存行の版数 / workflow の submodules:true
#  5. 診断送信のアプリ内コピー（ReportSender/ReportDispatch）が
#     復活していない（共通部品は :diagnostics）
#  6. 固定色 Color(0x...) はリンク色・警報/台風バナー・雨雲凡例・
#     警報の重要度色だけ（他は ui-kit の役割色）
#  7. 旧View側（styles.xml の FlatButton）の影なし指定も残っている
set -u
cd "$(dirname "$0")/.."
fail=0
SRC=app/src/main/java
RES=app/src/main/res
UIKIT_VERSION="0.1.7"

# 1. Material部品の直接使用なし
hits=$(grep -rnE '(^|[^A-Za-z])(Button|OutlinedButton|Card|ElevatedCard|ElevatedButton)\(' \
  "$SRC" --include='*.kt' || true)
if [ -n "$hits" ]; then
  echo "FAIL: Material button/card used directly (use ui-kit Flat*):"; echo "$hits"; fail=1
fi

# 2. 非ゼロの elevation 指定
hits=$(grep -rnE '(Elevation|elevation) *= *[0-9]' "$SRC" --include='*.kt' \
  | grep -vE '= *0(\.0)?\.dp' | grep -vE ':[0-9]+: *\*' || true)
if [ -n "$hits" ]; then
  echo "FAIL: non-zero elevation in Compose code:"; echo "$hits"; fail=1
fi
hits=$(grep -rnE 'set(Elevation|TranslationZ)\(' "$SRC" --include='*.java' \
  | grep -vE 'set(Elevation|TranslationZ)\(0(\.0)?f?\)' || true)
if [ -n "$hits" ]; then
  echo "FAIL: non-zero elevation/translationZ in Java code:"; echo "$hits"; fail=1
fi

# 3. ローカル FlatTheme の復活禁止
if [ -e "$SRC/io/github/khys/soramoyou/FlatTheme.kt" ]; then
  echo "FAIL: local FlatTheme.kt exists (common UI belongs in ui-kit)"; fail=1
fi

# 4. ui-kit 版固定
grep -q 'path = libs/ui-kit' .gitmodules 2>/dev/null || {
  echo "FAIL: .gitmodules lost libs/ui-kit"; fail=1; }
grep -q 'url = https://github.com/khys/ui-kit.git' .gitmodules 2>/dev/null || {
  echo "FAIL: .gitmodules lost ui-kit url"; fail=1; }
grep -q 'includeBuild("libs/ui-kit")' settings.gradle || {
  echo "FAIL: settings.gradle lost ui-kit includeBuild"; fail=1; }
grep -q "io.github.khys:ui-kit:$UIKIT_VERSION" app/build.gradle || {
  echo "FAIL: app/build.gradle lost ui-kit $UIKIT_VERSION dependency"; fail=1; }
grep -q "io.github.khys:diagnostics:$UIKIT_VERSION" app/build.gradle || {
  echo "FAIL: app/build.gradle lost diagnostics $UIKIT_VERSION dependency"; fail=1; }
grep -q 'submodules: true' .github/workflows/build.yml || {
  echo "FAIL: workflow checkout lost submodules: true"; fail=1; }

# 5. 診断送信のアプリ内コピーの復活禁止
for f in ReportSender.java ReportDispatch.java; do
  if [ -e "$SRC/io/github/khys/soramoyou/$f" ]; then
    echo "FAIL: local $f exists (report sending belongs in :diagnostics)"; fail=1
  fi
done

# 6. 固定色はリンク・バナー・凡例・重要度だけ
ALLOWED_COLORS='0xFF7FB6E4|0xFF2E7FC2|0xFF3A2320|0xFFFDECEA|0xFF3A2C1A|0xFFFFF1E0|0xFF38311A|0xFFFFF8E1|0xFFB3261E|0xFFE07B24|0xFFD9A400|0xFF1E2A38|0xFFE8F0FE|0xFFFFB74D|0xFFB85C00|0xFFA9D6F5|0xFF4A90D9|0xFF1D5FA8|0xFFF2B544'
hits=$(grep -rnE 'Color\(0x[0-9A-Fa-f]+\)' "$SRC" --include='*.kt' \
  | grep -vE "Color\(($ALLOWED_COLORS)\)" || true)
if [ -n "$hits" ]; then
  echo "FAIL: fixed Color outside link/banner/legend/severity (use role colors):"; echo "$hits"; fail=1
fi

# 7. 旧View側の指定（ダイアログ等のプラットフォーム部品用）
for pat in 'android:elevation">0dp<' 'android:stateListAnimator">@null<'; do
  grep -qF "$pat" "$RES/values/styles.xml" || {
    echo "FAIL: styles.xml FlatButton lost $pat"; fail=1; }
done

if [ "$fail" -eq 0 ]; then
  echo "flat-button check: OK (no shadows, ui-kit $UIKIT_VERSION pinned)"
fi
exit "$fail"
