#!/usr/bin/env bash
# Сборка APK без Android Studio и без Gradle.
# Нужны пакеты Ubuntu (dl.google.com в облаке Claude закрыт, а архив Ubuntu открыт):
#   sudo apt-get install -y android-sdk-build-tools android-sdk-platform-23 dalvik-exchange
# Запуск: ./build.sh  -> готовый файл build/drone-arena.apk
set -euo pipefail
cd "$(dirname "$0")"

SDK="${ANDROID_SDK:-/usr/lib/android-sdk}"
BT="$SDK/build-tools/29.0.3"
PLATFORM="$SDK/platforms/android-23/android.jar"
KEYSTORE="${KEYSTORE:-$HOME/.drone-arena/debug.jks}"
KEYPASS="${KEYPASS:-dronearena}"

for f in "$PLATFORM" "$BT/dx" "$BT/aapt" "$BT/zipalign" "$BT/apksigner"; do
  [ -e "$f" ] || { echo "Нет $f — поставь пакеты из шапки файла"; exit 1; }
done

OUT=build
rm -rf "$OUT/gen" "$OUT/classes" "$OUT/dex" "$OUT"/*.apk
mkdir -p "$OUT/gen" "$OUT/classes" "$OUT/dex"

echo "1/5 ресурсы"
"$BT/aapt" package -f -m -J "$OUT/gen" -M AndroidManifest.xml -S res -I "$PLATFORM"

echo "2/5 java"
javac -nowarn -Xlint:-options -encoding UTF-8 -source 8 -target 8 \
  -bootclasspath "$PLATFORM" -d "$OUT/classes" \
  $(find src "$OUT/gen" -name '*.java')

echo "3/5 dex"
"$BT/dx" --dex --output="$OUT/dex/classes.dex" "$OUT/classes"

echo "4/5 apk"
"$BT/aapt" package -f -0 arsc -M AndroidManifest.xml -S res -I "$PLATFORM" \
  -F "$OUT/unsigned.apk" "$OUT/dex"
"$BT/zipalign" -f -p 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"

echo "5/5 подпись"
if [ ! -f "$KEYSTORE" ]; then
  mkdir -p "$(dirname "$KEYSTORE")"
  keytool -genkeypair -keystore "$KEYSTORE" -storepass "$KEYPASS" -keypass "$KEYPASS" \
    -alias dronearena -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Drone Arena" >/dev/null
fi
"$BT/apksigner" sign --ks "$KEYSTORE" --ks-pass "pass:$KEYPASS" --out "$OUT/drone-arena.apk" "$OUT/aligned.apk"
"$BT/apksigner" verify "$OUT/drone-arena.apk"
rm -f "$OUT/unsigned.apk" "$OUT/aligned.apk"
echo "Готово: $OUT/drone-arena.apk"
