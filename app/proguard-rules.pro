# そら模様 R8 keep ルール（v0.8 で minify 有効化）
#
# 追加の keep は不要。確認した根拠:
# - Application / Activity / Receiver（ウィジェットプロバイダ含む）は
#   マニフェストから参照されるため保持される（クラス名も変わらない）。
# - リフレクション（Class.forName 等）、Gson/Moshi 等の
#   シリアライズはない。JSON は org.json（Android フレームワーク）で
#   キー文字列読み。
# - enum 名を保存に使っていない（アプリ側に enum なし。表示テーマは
#   "system"/"light"/"dark" の文字列、地点・ウィジェット設定・
#   予報モデルも文字列／ビットマスクで保存）。
# - RemoteViews のレイアウトはプラットフォーム部品のみで、
#   アプリのクラス名を参照しない。
#
# 診断レポートのクラッシュ記録が読めるよう、ソースファイル名と
# 行番号だけは残す。
-keepattributes SourceFile,LineNumberTable
