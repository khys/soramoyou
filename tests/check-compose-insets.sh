#!/bin/bash
# Compose insets guard: targetSdk 36 は edge-to-edge が既定のため、
# Compose 画面のルートに insets 対応がないとタイトルが
# ステータスバーに重なる。再発防止は「気をつける」でなくここで止める:
#  1. setContent を持つ全 Kotlin ファイルが、insets 内蔵の ui-kit
#     FlatScreen か、明示的な insets padding を使うこと
#     （MainActivity はタブバー付きシェルのため safeDrawingPadding を
#     ルートに直接付け、FlatScreen は使わない）
#  2. ui-kit（libs/ui-kit submodule）の FlatScreen から
#     safeDrawingPadding が消えていないこと
#  3. setContentView を持つ Java Activity が WindowInsets を
#     処理していること (旧View画面も同じ崩れ方をする)
# このスクリプトは tests/run-tests.sh 経由で CI でも必ず走る。
set -u
cd "$(dirname "$0")/.."
fail=0
SRC=app/src/main/java
THEME="libs/ui-kit/ui-kit/src/main/java/io/github/khys/uikit/FlatTheme.kt"

# 1. Compose 画面
for f in $(grep -rl 'setContent' "$SRC" --include='*.kt'); do
  if ! grep -qE 'FlatScreen[ ({]|FlatTitleBar[ ({]|safeDrawingPadding|statusBarsPadding|windowInsetsPadding|WindowInsets' "$f"; then
    echo "FAIL: Compose screen without FlatScreen/insets padding: $f"
    fail=1
  fi
  # FlatScreen を使うなら ui-kit のものであること
  if grep -qE 'FlatScreen[ ({]' "$f" \
      && ! grep -q 'import io.github.khys.uikit.FlatScreen' "$f"; then
    echo "FAIL: FlatScreen is not ui-kit's in $f"
    fail=1
  fi
done

# 2. ui-kit の共通部品そのもの（submodule 未取得なら止まる）
if [ ! -f "$THEME" ]; then
  echo "FAIL: ui-kit submodule not fetched ($THEME missing)"
  fail=1
elif grep -q 'fun FlatScreen' "$THEME"; then
  grep -q 'safeDrawingPadding()' "$THEME" || {
    echo "FAIL: ui-kit FlatScreen lost safeDrawingPadding"; fail=1; }
else
  echo "FAIL: ui-kit FlatTheme.kt has no FlatScreen"; fail=1
fi

# 3. 旧View画面
for f in $(grep -rl 'setContentView' "$SRC" --include='*.java'); do
  if ! grep -qE 'WindowInsets|OnApplyWindowInsetsListener' "$f"; then
    echo "FAIL: View activity without WindowInsets handling: $f"
    fail=1
  fi
done


# 4. strong skipping対策: 引数なしで外部状態を読むカードは tick を
#    読まないと再描画が省略され、診断の最終送信表示等が古いまま残る
#    （v0.8 Rakuten Hand確認で実測）。対象カードの tick 読みを必須にする。
MAIN="$SRC/io/github/khys/soramoyou/MainActivity.kt"
for card in PlaceChips WarningCard TyphoonCard QuakeCard QuakeDetailView PlacesCard SearchCard WidgetModelCard ThemeCard SourcesCard DiagCard; do
  if ! grep -A1 "private fun $card()" "$MAIN" | grep -q 'tick.intValue'; then
    echo "FAIL: $card does not read tick (strong skipping)"
    fail=1
  fi
done

if [ "$fail" -eq 0 ]; then
  echo "compose-insets check: OK"
fi
exit "$fail"
