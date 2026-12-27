#!/bin/bash
# Render worst-case previews (preview/*.png) with the real Draw code
# on desktop Java2D stubs: both widgets (incl. warning row and a long
# place name), the hourly chart, and a 320dp / font-1.3x app-screen
# dimension check. Preview code lives in tools/preview/ and is never
# part of the APK. Needs only a JDK.
set -e
cd "$(dirname "$0")/.."
TC="${ANDROID_TOOLCHAIN:-$HOME/workspace/android-toolchain}"
if [ -z "$JAVA_HOME" ] && [ -x "$TC/jdk/bin/javac" ]; then
  export JAVA_HOME="$TC/jdk"
fi
PATH="${JAVA_HOME:+$JAVA_HOME/bin:}$PATH"
OUT=build-manual/preview-classes
mkdir -p "$OUT" preview
javac -encoding UTF-8 -d "$OUT" \
  tools/preview/stubs/android/graphics/*.java \
  app/src/main/java/io/github/khys/soramoyou/WeatherLogic.java \
  app/src/main/java/io/github/khys/soramoyou/Draw.java \
  tools/preview/PreviewMain.java
java -Djava.awt.headless=true -cp "$OUT" PreviewMain preview
