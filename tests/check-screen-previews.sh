#!/bin/bash
# Worst-case preview gate: 画面ごとに、最悪ケース (320dp・
# フォント1.3倍・ステータスバー込み) のプレビュー画像が
# preview/ にあることを必須にする。明暗テーマ両方
# （v0.8 で表示テーマ切り替えを追加）。
# 命名は tools/make-previews.sh の出力:
#   preview/weather-320-font13.png / weather-dark-320-font13.png
#   preview/radar-320-font13.png / radar-dark-320-font13.png
#   preview/disaster-320-font13.png / disaster-dark-320-font13.png
#   preview/settings-320-font13.png / settings-dark-320-font13.png
#   preview/widget-config-320-font13.png /
#     widget-config-dark-320-font13.png
# 新しい画面を足したら、プレビューを生成して目視確認し、
# ここへ対応を足すまで CI が通らない。
# プレビューは寸法確認であり描画証明ではない。生成したら
# 必ず開いて見ること (見ていないプレビューは確認ではない)。
set -u
cd "$(dirname "$0")/.."
fail=0
SRC=app/src/main/java
if ! grep -rl 'setContent' "$SRC" --include='*.kt' >/dev/null; then
  echo "FAIL: no Compose screen found"
  fail=1
fi
for stem in weather radar disaster settings widget-config; do
  for suffix in 320-font13 dark-320-font13; do
    if ! ls preview/"$stem"-$suffix.png >/dev/null 2>&1; then
      echo "FAIL: no worst-case preview for $stem-$suffix (expected preview/$stem-$suffix.png)"
      fail=1
    fi
  done
done
if [ "$fail" -eq 0 ]; then
  echo "screen-preview check: OK"
fi
exit "$fail"
