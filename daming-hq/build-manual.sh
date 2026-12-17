#!/bin/bash
# 手工构建（aapt2+javac+d8+zipalign+apksigner），无 Gradle 依赖缓存时用。
# 签名口令从环境变量 KS_PASS / KEY_PASS 注入，不写文件不回显。
set -e
cd "$(dirname "$0")"
export JAVA_HOME="$HOME/workspace/tools/jdk-21.0.13.1+2"
export PATH="$JAVA_HOME/bin:$PATH"
BT="$HOME/workspace/android-sdk/build-tools/35.0.0"
AJAR="$HOME/workspace/android-sdk/platforms/android-34/android.jar"
VER=$(grep -o "versionName '[^']*'" app/build.gradle | cut -d"'" -f2)
VC=$(grep -o "versionCode [0-9]*" app/build.gradle | awk '{print $2}')
OUT="DamingHQ-$VER.apk"
WORK=$(mktemp -d /tmp/hq-build.XXXXXX)
echo "building $OUT vc$VC in $WORK"

"$BT/aapt2" compile --dir app/src/main/res -o "$WORK/res.zip"
# aapt2 手工 link 需要 manifest 带 package（Gradle 靠 namespace 注入，这里临时补）
sed 's|<manifest |<manifest package="com.daming.hq" |' \
  app/src/main/AndroidManifest.xml > "$WORK/AndroidManifest.xml"
"$BT/aapt2" link -o "$WORK/base.apk" -I "$AJAR" \
  --manifest "$WORK/AndroidManifest.xml" \
  --min-sdk-version 24 --target-sdk-version 34 \
  -A app/src/main/assets \
  --version-code "$VC" --version-name "$VER" \
  "$WORK/res.zip"

mkdir -p "$WORK/classes"
javac -encoding UTF-8 --release 17 -classpath "$AJAR" \
  -d "$WORK/classes" $(find app/src/main/java -name '*.java')
"$BT/d8" --lib "$AJAR" --min-api 24 --output "$WORK" \
  $(find "$WORK/classes" -name '*.class')

cd "$WORK"
zip -q base.apk classes.dex
"$BT/zipalign" -f 4 base.apk aligned.apk
cd - >/dev/null
"$BT/apksigner" sign \
  --ks "$HOME/workspace/keystores/daming-release.jks" \
  --ks-key-alias daming \
  --ks-pass "env:KS_PASS" --key-pass "env:KEY_PASS" \
  --out "$OUT" "$WORK/aligned.apk"
"$BT/apksigner" verify --print-certs "$OUT" | head -5
ls -l "$OUT"
sha256sum "$OUT"
rm -rf "$WORK"
