#!/bin/bash
# Test individual choices and their combination. Never sign or install here.
set -eu
cd "$(dirname "$0")"
: "${JAVA_HOME:=/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home}"
: "${ANDROID_HOME:=$HOME/Library/Android/sdk}"
export JAVA_HOME ANDROID_HOME
export PATH="$JAVA_HOME/bin:$ANDROID_HOME/build-tools/36.0.0:$PATH"
jarfile="${MORPHE_JAR:-build/morphe-desktop-2.9.0-all.jar}"
echo "3da858a137836cf0c98499183320d8689a4df90c7fc62e560156ff6c9d4b54bd  $jarfile" | shasum -a 256 -c -
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
version=$(cat VERSION)
shasum -a 256 -c SHA256SUMS
# An enabled default bypasses the chooser in Manager's simple mode.
bundle="duxxed-patches-$version.mpp"
java -jar "$jarfile" list-patches --patches="$bundle" --out="$tmp/list.txt"
python3 - "$tmp/list.txt" "$version" <<'CHECK'
import json, pathlib, re, sys
from urllib.parse import unquote
listing = pathlib.Path(sys.argv[1]).read_text()
expected = {"Без рекламы": "false", "Старое меню": "false", "duxxed": "false"}
entries = re.findall(r'^Name: (.+)\nDescription: (.+)\nEnabled: (true|false)$', listing, re.M)
assert len(entries) == len(expected) and {n: v for n, d, v in entries} == expected, listing
descriptions = {n: d for n, d, v in entries}
for name in ("patches-list.json", "patches-bundle.json"):
    data = json.loads(pathlib.Path(name).read_text())
    assert data["version"] == sys.argv[2]
    assert data == json.loads((pathlib.Path("duxxed") / name).read_text())
    if name == "patches-list.json":
        assert {p["name"] for p in data["patches"]} == set(expected)
        assert all(p["default"] is False for p in data["patches"])
        assert all(p["description"] == descriptions[p["name"]] for p in data["patches"])
tabs = json.loads(pathlib.Path("assets/classicTabs").read_text())["tabs"]
assert [t["title"] for t in tabs] == ["Главная", "Опыт", "Розыгрыши", "Выгода", "Пэй"]
assert tabs[0]["deeplink"] == "edadeal://mainScreen"
level = json.loads(unquote(tabs[1]["deeplink"].split("?json=")[1]))
assert level["slug"] == "paydadeal_experience" and level["targetStackSlug"] == tabs[1]["slug"] == "experience"
print("PASS simple mode defaults and classic menu")
CHECK
for arch in arm64 arm; do
    apk="${1:-$HOME/Downloads}/Едадил+26.50.0+($arch).apk"
    code=47103
    abi=arm64-v8a
    if [ "$arch" = arm ]; then code=47101; abi=armeabi-v7a; fi
    apksigner verify --print-certs "$apk" | grep -F 'certificate SHA-256 digest: 51ccadf967c6eec705ac6f62c7f0d98d79c6dc827dc6a947a9c1c15997c9442d'
    aapt dump badging "$apk" | grep -F "name='com.edadeal.android' versionCode='$code' versionName='26.50.0'"
    aapt dump badging "$apk" | grep -F "native-code: '$abi'"
    for mode in standard classic duxxed standard+classic standard+duxxed classic+duxxed standard+classic+duxxed; do
        options=(--exclusive)
        if [[ "$mode" == *standard* ]]; then options+=(-e "Без рекламы"); fi
        if [[ "$mode" == *classic* ]]; then options+=(-e "Старое меню"); fi
        if [[ "$mode" == *duxxed* ]]; then options+=(-e duxxed); fi
        out="$tmp/$mode-$arch.apk"
        java -Xmx2400m -jar "$jarfile" patch -p "$bundle" "${options[@]}" --unsigned -o "$out" "$apk"
        aapt dump badging "$out" | grep -F "name='com.edadeal.android.duxxed' versionCode='$code' versionName='26.50.0'"
        aapt dump badging "$out" | grep -F "native-code: '$abi'"
        zipalign -c -P 16 4 "$out"
        python3 - "$mode" "$out" "$apk" <<'PY'
import sys, zipfile, pathlib, subprocess, re
mode, out, apk = sys.argv[1:]
with zipfile.ZipFile(out) as z, zipfile.ZipFile(apk) as original:
    libs = [x for x in original.namelist() if x.endswith('.so')]
    assert libs and all(z.read(i) == original.read(i) for i in libs)
    icons = {p.read_bytes() for p in pathlib.Path('assets/duck').glob('*')}
    matches = {z.read(i) for i in z.namelist() if i.endswith(('.webp','.png'))} & icons
    catalog = 'duxxed' in mode
    classic = 'classic' in mode and not catalog
    assert icons and matches == (icons if catalog else set())
    dex = [z.read(i) for i in z.namelist() if i.endswith('.dex')]
    def asset(name):
        return pathlib.Path('assets', name).read_bytes()
    def contains(value):
        return any(value in b for b in dex)
    assert contains(b'duxxedScanner')
    for key in (b'duxxedSearch', asset('search'), asset('searchBar')):
        assert contains(key) == (catalog or classic), key[:40]
    for key in (b'duxxedProducts', b'shopsAfterHeader', asset('classicTabs'), b'mosaic_main_screen'):
        assert contains(key) == classic, key[:40]
    for key in (asset('tabs'), b'catalogActions'):
        assert contains(key) == catalog, key[:40]
    # duxxed embeds this link inside its tabs JSON. Only classic uses it as a standalone action.
    assert contains(asset('catalog') + b'\0') == classic
    table = subprocess.check_output(['aapt2','dump','resources',out],text=True)
    home = re.search(r' resource 0x[0-9a-f]+ layout/home\n\s+\(\) \(file\) (\S+)',table)[1]
    xml = subprocess.check_output(['aapt','dump','xmltree',out,home])
    layout = re.findall(rb'android:onClick\([^)]*\)="([^"]+)"',xml)
    assert layout.count(b'duxxedScanner') == 1
    for name in (b'duxxedProducts',b'duxxedSearch'):
        assert layout.count(name) == int(classic), name
    assert any(b'https://ads.invalid/' in b for b in dex)
    print('PASS', mode, pathlib.Path(apk).name)
PY
    done
done
