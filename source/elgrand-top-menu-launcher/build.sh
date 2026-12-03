#!/bin/bash
set -e
T=~/tools; B=build; rm -rf $B; mkdir -p $B/gen $B/cls $B/res
$T/aapt2 compile --dir res -o $B/res/
$T/aapt2 link -o $B/base.apk -I $T/android.jar --manifest AndroidManifest.xml --java $B/gen -A assets \
   --min-sdk-version 21 --target-sdk-version 29 --version-code 50 --version-name 5.9 -0 ttf $B/res/*.flat
JL=$B/javac.log
javac -nowarn --release 8 -cp $T/android.jar -d $B/cls $(find src $B/gen -name '*.java') > $JL 2>&1 || { grep -v "^warning\|^Note\|Picked up" $JL; echo "javac failed"; exit 1; }
ls $B/cls/com/elgrand/menu/MainActivity.class >/dev/null
java -cp $T/dex-tools-v2.4/lib/dx-30.0.2.jar com.android.dx.command.Main --dex --min-sdk-version=21 --output=$B/classes.dex $B/cls
cp $B/base.apk $B/unsigned.apk && (cd $B && zip -q unsigned.apk classes.dex)
[ -f elg.keystore ] || keytool -genkeypair -keystore elg.keystore -storepass elgrand -keypass elgrand -alias elg \
   -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Elgrand Menu" >/dev/null 2>&1
jarsigner -keystore elg.keystore -storepass elgrand -keypass elgrand -sigalg SHA256withRSA -digestalg SHA-256 \
   -signedjar $B/signed.apk $B/unsigned.apk elg >/dev/null
VER=$(grep -o 'versionName="[^"]*"' AndroidManifest.xml | cut -d\" -f2)
OUT="Elgrand-Top-Menu-Launcher-v$VER.apk"
rm -f Elgrand-Top-Menu-Launcher-v*.apk Elgrand-Menu.apk
python3 art/zipalign.py $B/signed.apk "$OUT"
ls -la "$OUT"
