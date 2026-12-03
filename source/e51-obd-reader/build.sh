#!/bin/bash
# Build E51 OBD Reader. Needs: aapt2, android.jar (API 29), ProGuard 7.6, dx 30 (dex-tools), apksig (inside jadx-all), JDK.
# Usage: ./build.sh <versionName> <versionCode>
set -e
cd "$(dirname "$0")"
VN=${1:-0.1}; VC=${2:-1}
T=${TOOLS:-/home/claude/tools}
AAPT2=$T/aapt2; AJAR=$T/sdk/android.jar
DX=$(ls $T/d2j/*/lib/dx-30.0.2.jar); APKSIG=$T/jadx/lib/jadx-1.5.1-all.jar
PG=$T/proguard/proguard-7.6.1/lib/proguard.jar
rm -rf build && mkdir -p build/res build/classes
sed -i -E "s/android:versionCode=\"[0-9]+\"/android:versionCode=\"$VC\"/; s/android:versionName=\"[^\"]+\"/android:versionName=\"$VN\"/" AndroidManifest.xml
sed -i -E "s/static final String VERSION = \"[^\"]+\"/static final String VERSION = \"$VN\"/" src/com/elgrand/obd/MainActivity.java
$AAPT2 compile --dir res -o build/res.zip
$AAPT2 link -I $AJAR --manifest AndroidManifest.xml -A assets -o build/base.apk build/res.zip \
    --min-sdk-version 26 --target-sdk-version 28 --version-code $VC --version-name $VN --no-auto-version
if ! javac -nowarn -g:source,lines -source 8 -target 8 -bootclasspath $AJAR -d build/classes $(find src -name '*.java') > build/javac.txt 2>&1; then
  grep -v JAVA_TOOL build/javac.txt; echo "BUILD FAILED (javac)"; exit 1
fi
java -jar $PG @proguard.pro -injars build/classes -outjars build/min.jar -libraryjars $AJAR -printmapping build/mapping.txt > build/proguard.txt 2>&1 \
  || { grep -v JAVA_TOOL build/proguard.txt | tail -20; echo "BUILD FAILED (proguard)"; exit 1; }
java -cp $DX com.android.dx.command.Main --dex --min-sdk-version=26 --output=build/classes.dex build/min.jar 2>&1 | grep -v JAVA_TOOL || true
python3 -I - build/base.apk build/classes.dex build/unsigned.apk <<'PY'
import sys, zipfile
src, dex, out = sys.argv[1:4]
with zipfile.ZipFile(src) as zi, zipfile.ZipFile(out, 'w') as zo:
    for i in zi.infolist():
        zo.writestr(i, zi.read(i.filename), compress_type=i.compress_type)
    zo.write(dex, 'classes.dex', compress_type=zipfile.ZIP_DEFLATED)
PY
# Signing: KEYSTORE / STOREPASS / KEYALIAS from the environment or signing/key.properties (both kept private).
# With neither, a new key is made in signing/ (fine for your own builds; keep it to install updates over the top).
[ -f signing/key.properties ] && . signing/key.properties
KEYSTORE=${KEYSTORE:-signing/release.p12}; KEYALIAS=${KEYALIAS:-obd}
if [ ! -f "$KEYSTORE" ]; then
  STOREPASS=${STOREPASS:-$(head -c 12 /dev/urandom | base64 | tr -dc A-Za-z0-9)}
  mkdir -p "$(dirname "$KEYSTORE")"
  keytool -genkeypair -keystore "$KEYSTORE" -storetype PKCS12 -storepass "$STOREPASS" -keypass "$STOREPASS" \
    -alias "$KEYALIAS" -keyalg RSA -keysize 2048 -validity 20000 -dname "CN=E51 OBD Reader" 2>&1 | grep -v JAVA_TOOL || true
  printf 'KEYSTORE=%s\nSTOREPASS=%s\nKEYALIAS=%s\n' "$KEYSTORE" "$STOREPASS" "$KEYALIAS" > signing/key.properties
  echo "New signing key made: $KEYSTORE (password in signing/key.properties - keep both, never publish them)"
fi
javac -nowarn -cp $APKSIG -d build/signer signer/Sign.java 2>&1 | grep -v JAVA_TOOL || true
OUT=build/E51-OBD-Reader-v$VN.apk
java -cp $APKSIG:build/signer Sign build/unsigned.apk $OUT "$KEYSTORE" "$STOREPASS" "$KEYALIAS" 2>&1 | grep -v JAVA_TOOL || true
ls -la $OUT
