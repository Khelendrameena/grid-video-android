#!/bin/bash
set -e
cd "$(dirname "$0")"
SDK=$HOME/android-sdk; BT=$SDK/build-tools/33.0.2; JAR=$SDK/platforms/android-33/android.jar
export JAVA_HOME=$HOME/tools/jdk17; export PATH=$JAVA_HOME/bin:$PATH
rm -rf build && mkdir -p build/classes build/dex build/gen
$BT/aapt2 compile --dir res -o build/compiled.zip
$BT/aapt2 link -o build/unsigned.apk -I $JAR --manifest AndroidManifest.xml build/compiled.zip --java build/gen
find src build/gen -name '*.java' > build/sources.txt
javac -encoding UTF-8 -source 8 -target 8 -bootclasspath $JAR -d build/classes @build/sources.txt
$BT/d8 --lib $JAR --min-api 29 --output build/dex $(find build/classes -name '*.class')
cd build/dex && zip -q ../unsigned.apk classes.dex && cd ../..
$BT/zipalign -f 4 build/unsigned.apk build/aligned.apk
$BT/apksigner sign --ks $HOME/workspace/railone-android/RailOneProject/build_manual/debug.keystore --ks-pass pass:android --key-pass pass:android --out GridVideo.apk build/aligned.apk
echo BUILT $(ls -lh GridVideo.apk)
