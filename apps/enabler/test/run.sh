#!/bin/sh
# Desktop self-test: no head unit needed. usage: test/run.sh
set -e
D=$(cd "$(dirname "$0")/.." && pwd); O=$(mktemp -d)
SDK=${ANDROID_HOME:-/opt/homebrew/share/android-commandlinetools}; AJ=$SDK/platforms/android-34/android.jar
[ -n "$JAVA_HOME" ] || export JAVA_HOME=/opt/homebrew/opt/openjdk@21; export PATH=$JAVA_HOME/bin:$PATH
javac -nowarn -cp "$AJ" -d "$O" "$D"/src/dev/bilal/headunit/*.java "$D"/test/SelfTest.java
# android.jar is stubs only, so it must come AFTER our classes and only pure-Java paths may run here
java -cp "$O" dev.bilal.headunit.SelfTest
