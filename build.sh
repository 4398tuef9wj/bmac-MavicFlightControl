#!/bin/bash
set -eu
export PATH="$JAVA_HOME/bin:$ANDROID_HOME/build-tools/36.0.0:$PATH"
A="$ANDROID_HOME/platforms/android-37.0/android.jar"
O=$(mktemp -d)
mkdir "$O/classes"
javac --release 8 -cp "$A" -d "$O/classes" src/*.java
if [ -n "${DJI_JAR:-}" ]; then javac --release 8 -cp "$A:$DJI_JAR" -d "$O" adapter/*.java; fi
javac --release 8 -cp "$O/classes" -d "$O" test/*.java
java -ea -cp "$O:$O/classes" Test > "$O/check.json"
python3 -c 'import json,sys; f=json.load(open(sys.argv[1]))["features"];p=f[0]["properties"];assert len(f)==121 and p["photo_count"]==120 and p["mission_type"]=="GRID" and p["camera"]=="air2s" and f[0]["geometry"]["type"]=="LineString" and sum(1 for x in f if x["geometry"]["type"]=="Point")==120' "$O/check.json"
cp "$O/check.json" example.geojson
aapt2 compile --dir res -o "$O/res.zip"
aapt2 link -I "$A" --manifest AndroidManifest.xml -o "$O/base.apk" "$O/res.zip"
d8 --min-api 26 --lib "$A" --output "$O" "$O"/classes/media/bmac/mavicflightcontrol/*.class
python3 -m zipfile -t "$O/base.apk"
python3 -c 'import sys,zipfile; d=sys.argv[1];zipfile.ZipFile(d+"/base.apk","a").write(d+"/classes.dex","classes.dex")' "$O"
zipalign -f 4 "$O/base.apk" "$O/app.apk"
if [ -n "${SIGNING_KEY:-}" ]; then
  apksigner sign --key "$SIGNING_KEY" --cert "${SIGNING_CERT:?Set SIGNING_CERT}" --out bmac-MavicFlightControl.apk "$O/app.apk"
else
  keytool -genkeypair -keystore "$O/debug.jks" -alias debug -keyalg RSA -keysize 2048 -validity 3650 -dname "CN=bmac-MavicFlightControl Preview" -storepass android -keypass android
apksigner sign --ks "$O/debug.jks" --ks-pass pass:android --out bmac-MavicFlightControl.apk "$O/app.apk"
fi
apksigner verify --verbose bmac-MavicFlightControl.apk
aapt dump badging bmac-MavicFlightControl.apk | head -10
