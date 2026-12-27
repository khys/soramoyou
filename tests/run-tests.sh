#!/bin/bash
set -e
cd "$(dirname "$0")/.."
TC="${ANDROID_TOOLCHAIN:-$HOME/workspace/android-toolchain}"
export JAVA_HOME="${JAVA_HOME:-$TC/jdk}"
PATH="$JAVA_HOME/bin:$PATH"
AJAR="$TC/sdk/platforms/android-36/android.jar"
mkdir -p build-manual/test-classes
javac -encoding UTF-8 -cp "$AJAR" -d build-manual/test-classes \
  app/src/main/java/io/github/khys/soramoyou/WeatherLogic.java \
  app/src/main/java/io/github/khys/soramoyou/ReportSender.java \
  app/src/main/java/io/github/khys/soramoyou/ReportDispatch.java \
  app/src/main/java/io/github/khys/soramoyou/DisasterLogic.java \
  tests/WeatherLogicTest.java \
  tests/ReportTest.java \
  tests/DisasterLogicTest.java
java -cp build-manual/test-classes WeatherLogicTest
java -cp "build-manual/test-classes:$AJAR" ReportTest
java -cp build-manual/test-classes io.github.khys.soramoyou.DisasterLogicTest
