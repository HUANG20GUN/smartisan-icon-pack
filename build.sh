#!/usr/bin/env bash
# 锤子图标T —— 一键构建脚本（不需要 Gradle，直接 aapt2 + d8 + apksigner）
# 依赖：JDK 11、Android build-tools (aapt2/d8/zipalign/apksigner)、android-33 平台
set -e

SDK="${ANDROID_SDK:-/home/user/android-sdk}"
BT="$SDK/android-13"
PLAT="$BT/android.jar"
JAVA_HOME="${JAVA_HOME:-/home/user/jdk-11.0.25+9}"
export PATH="$JAVA_HOME/bin:$PATH"

APP_DIR="$(cd "$(dirname "$0")" && pwd)"
cd "$APP_DIR"

OUT="细红线_v2.12.0.apk"
KS="keystore/smartisan.jks"          # 永久保存，切勿删除，否则签名变更后无法覆盖安装
KS_PASS="smartisan2026"

rm -rf build
mkdir -p build/gen build/obj build/dex keystore

echo "[1/7] 编译资源（2171 枚图标，约 2 分钟）…"
"$BT/aapt2" compile --dir app/src/main/res -o build/res.zip

echo "[2/7] 链接资源 + 生成 R.java…"
"$BT/aapt2" link -o build/base.apk \
  -I "$PLAT" \
  --manifest app/src/main/AndroidManifest.xml \
  --java build/gen \
  --min-sdk-version 24 --target-sdk-version 34 \
  --version-code 68 --version-name 2.12.0 \
  build/res.zip

echo "[3/7] 编译 Java…"
# 先查 findViewById 的强转和布局里的控件类型对不对得上（v2.11.1 的闪退就是这么漏的）
python3 tools/check_types.py
javac -source 1.8 -target 1.8 -encoding UTF-8 \
  -bootclasspath "$PLAT" -classpath "$PLAT" \
  -d build/obj $(find build/gen app/src/main/java -name "*.java")

echo "[4/7] 转 dex…"
"$BT/d8" --release --min-api 24 --lib "$PLAT" --output build/dex \
  $(find build/obj -name "*.class")

echo "[5/7] 打包 dex 与图标清单…"
python3 - "$APP_DIR" <<'PY'
import zipfile, shutil, sys, os
app = sys.argv[1]
shutil.copyfile(app + '/build/base.apk', app + '/build/unsigned.apk')
with zipfile.ZipFile(app + '/build/unsigned.apk', 'a', zipfile.ZIP_DEFLATED) as z:
    z.write(app + '/build/dex/classes.dex', 'classes.dex')
    z.write(app + '/app/src/main/assets/iconmap.txt', 'assets/iconmap.txt')
    z.write(app + '/app/src/main/assets/aliases.txt', 'assets/aliases.txt')
    z.write(app + '/app/src/main/assets/generic.txt', 'assets/generic.txt')
    z.write(app + '/app/src/main/assets/iconvariants.txt', 'assets/iconvariants.txt')
    z.write(app + '/app/src/main/assets/sounds.txt', 'assets/sounds.txt')
    snddir = app + '/app/src/main/assets/sounds'
    if os.path.isdir(snddir):
        for f in sorted(os.listdir(snddir)):
            z.write(snddir + '/' + f, 'assets/sounds/' + f)
    z.write(app + '/app/src/main/assets/readme.md', 'assets/readme.md')
    z.write(app + '/app/src/main/assets/about.md', 'assets/about.md')
    fdir = app + '/app/src/main/assets/fonts'
    for f in sorted(os.listdir(fdir)):
        # 字体保持不压缩，系统读取时更稳妥
        z.write(fdir + '/' + f, 'assets/fonts/' + f, compress_type=zipfile.ZIP_STORED)
    wmdir = app + '/app/src/main/assets/wallpapers'
    for f in sorted(os.listdir(wmdir)):
        z.write(wmdir + '/' + f, 'assets/wallpapers/' + f)
PY

echo "[6/7] 4 字节对齐…"
"$BT/zipalign" -f -p 4 build/unsigned.apk build/aligned.apk

echo "[7/7] 签名…"
if [ ! -f "$KS" ]; then
  keytool -genkeypair -keystore "$KS" -alias smartisant \
    -keyalg RSA -keysize 2048 -validity 12000 \
    -storepass "$KS_PASS" -keypass "$KS_PASS" \
    -dname "CN=Smartisan Icon T, OU=Personal, O=Personal, L=Xingtai, ST=Hebei, C=CN" >/dev/null 2>&1
fi
"$BT/apksigner" sign --ks "$KS" \
  --ks-pass "pass:$KS_PASS" --key-pass "pass:$KS_PASS" \
  --min-sdk-version 24 --out "$OUT" build/aligned.apk

echo
echo "构建完成：$APP_DIR/$OUT"
ls -lh "$OUT"
