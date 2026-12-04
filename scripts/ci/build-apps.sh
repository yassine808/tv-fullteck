#!/usr/bin/env bash
# CI check 1 (apps): build the shipped apps with the same chain as their build.ps1
# (aapt2 -> javac -> d8 -> zipalign -> apksigner), then prove each manifest component
# exists in the compiled code. Covers launcher, homebridge, tv-sources-app and the
# bootvideo generator; apps/tv-hdmi-tiles has its own build.ps1 and is not built here.
# Signs with a throwaway CI key; nothing here touches the TV or the lab keys.
# Usage: ANDROID_HOME=/path/to/sdk scripts/ci/build-apps.sh        (Linux or Git Bash)
set -euo pipefail

ROOT=$(cd "$(dirname "$0")/../.." && pwd)
SDK=${ANDROID_HOME:-${ANDROID_SDK_ROOT:?set ANDROID_HOME}}
BT=$SDK/build-tools/${BUILD_TOOLS:-35.0.0}
JAR=$SDK/platforms/android-${PLATFORM:-34}/android.jar
OUT=${OUT:-$ROOT/ci-out}
PY=
for c in "${PYTHON:-}" python3 python; do   # skip stubs (Windows' python3 alias opens the Store)
  [ -n "$c" ] && "$c" -c 'import sys' >/dev/null 2>&1 && { PY=$c; break; }
done
[ -n "$PY" ] || { echo "no working python" >&2; exit 1; }

tool() {   # build-tools ship aapt2 / aapt2.exe / d8.bat depending on the OS
  for n in "$BT/$1" "$BT/$1.exe" "$BT/$1.bat"; do [ -f "$n" ] && { echo "$n"; return; }; done
  echo "missing build tool: $1" >&2; exit 1
}
AAPT2=$(tool aapt2); D8=$(tool d8); ZIPALIGN=$(tool zipalign); APKSIGNER=$(tool apksigner)
[ -f "$JAR" ] || { echo "missing $JAR" >&2; exit 1; }

mkdir -p "$OUT"
KS=$OUT/ci.keystore
[ -f "$KS" ] || keytool -genkeypair -keystore "$KS" -alias ci -keyalg RSA -keysize 2048 -validity 2 \
  -storepass cistore -keypass cistore -dname CN=ci >/dev/null 2>&1

build() {   # name app-dir min-sdk target-sdk
  local name=$1 dir=$ROOT/apps/$2 min=$3 target=$4 b=$OUT/$1
  echo "::group::$name"
  rm -rf "$b"; mkdir -p "$b/gen" "$b/classes" "$b/dex"
  local res=()
  if [ -d "$dir/res" ]; then "$AAPT2" compile --dir "$dir/res" -o "$b/res.zip"; res=("$b/res.zip"); fi
  "$AAPT2" link -I "$JAR" --manifest "$dir/AndroidManifest.xml" -o "$b/unsigned.apk" --java "$b/gen" \
    --min-sdk-version "$min" --target-sdk-version "$target" --auto-add-overlay ${res[@]+"${res[@]}"}
  local srcs=()
  while IFS= read -r f; do srcs+=("$f"); done < <(find "$dir/src" "$b/gen" -name '*.java')
  javac --release 8 -nowarn -encoding UTF-8 -classpath "$JAR" -d "$b/classes" "${srcs[@]}"
  (cd "$b/classes" && jar cf ../classes.jar .)
  "$D8" --lib "$JAR" --min-api "$min" --output "$b/dex" "$b/classes.jar"
  (cd "$b/dex" && jar uf "$b/unsigned.apk" classes.dex)
  if [ -d "$dir/assets" ]; then (cd "$dir" && jar uf0 "$b/unsigned.apk" assets); fi
  "$ZIPALIGN" -f 4 "$b/unsigned.apk" "$b/aligned.apk"
  "$APKSIGNER" sign --ks "$KS" --ks-pass pass:cistore --key-pass pass:cistore --out "$b/$name.apk" "$b/aligned.apk"
  "$APKSIGNER" verify "$b/$name.apk"
  "$PY" - "$dir/AndroidManifest.xml" "$b/classes" <<'PY'
import os, sys, xml.etree.ElementTree as ET
A = '{http://schemas.android.com/apk/res/android}'
manifest, classes = sys.argv[1], sys.argv[2]
root = ET.parse(manifest).getroot()
pkg = root.get('package')
missing = []
for tag in ('activity', 'service', 'provider', 'receiver'):
    for el in root.iter(tag):
        name = el.get(A + 'name')
        fq = pkg + name if name.startswith('.') else (name if '.' in name else pkg + '.' + name)
        if not os.path.isfile(os.path.join(classes, *fq.split('.')) + '.class'):
            missing.append('%s %s' % (tag, fq))
if missing:
    print('manifest names classes that were not compiled:', *missing, sep='\n  ')
    sys.exit(1)
print('manifest components: all present')
PY
  echo "$name: $(wc -c < "$b/$name.apk") bytes"
  echo "::endgroup::"
}

build launcher   launcher       21 28
build homebridge homebridge     21 34
build tvsources  tv-sources-app 28 34

echo "::group::bootvideo generator"
mkdir -p "$OUT/bootanim"
javac -nowarn -d "$OUT/bootanim" "$ROOT/apps/bootvideo/BootAnim.java"
echo "::endgroup::"
echo "all apps built"
