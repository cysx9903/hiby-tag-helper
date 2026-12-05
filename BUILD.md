# 构建说明

当前仓库使用手工构建链（未使用 Gradle）。

## 依赖

- JDK 17
- Android SDK platform android-34
- Android SDK build-tools 34.0.0
- jaudiotagger 3.0.1（`jaudiotagger-3.0.1.jar`）

## 路径变量

```bash
PROJ=app
JDK=<JDK17 根目录>
BT=<Android SDK build-tools 34.0.0 目录>
AJ=<Android SDK platforms/android-34/android.jar>
JAUDIOTAGGER=<jaudiotagger-3.0.1.jar 路径>
```

## 构建命令

```bash
mkdir -p "$PROJ/gen" "$PROJ/classes" "$PROJ/dex"

"$BT/aapt2" compile --dir "$PROJ/res" -o "$PROJ/compiled.flata"

"$BT/aapt2" link \
  -o "$PROJ/base.apk" \
  -I "$AJ" \
  --manifest "$PROJ/AndroidManifest.xml" \
  -A "$PROJ/assets" \
  "$PROJ/compiled.flata" \
  --java "$PROJ/gen" \
  --min-sdk-version 24 \
  --target-sdk-version 34

find "$PROJ/src" "$PROJ/gen" -name '*.java' > "$PROJ/sources.txt"

"$JDK/bin/javac" -encoding UTF-8 -source 8 -target 8 \
  -cp "$AJ;$JAUDIOTAGGER" \
  -d "$PROJ/classes" \
  @"$PROJ/sources.txt"

"$JDK/bin/jar" cf "$PROJ/classes.jar" -C "$PROJ/classes" .

export JAVA_HOME="$JDK"
"$BT/d8" --lib "$AJ" --min-api 24 \
  --output "$PROJ/dex" \
  "$PROJ/classes.jar" "$JAUDIOTAGGER"

cd "$PROJ" && "$JDK/bin/jar" uf base.apk dex/classes.dex && cd ..

"$BT/zipalign" -f -p 4 "$PROJ/base.apk" "$PROJ/aligned.apk"

"$BT/apksigner" sign \
  --ks <你的 release.jks> \
  --ks-key-alias <别名> \
  --out app-release.apk \
  "$PROJ/aligned.apk"
```

注意：不要将 `release.jks` 和密钥密码提交到仓库。
