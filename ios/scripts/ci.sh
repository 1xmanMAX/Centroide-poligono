#!/bin/bash
# Compila, ejecuta pruebas, genera capturas y un .ipa sin firmar. Se ejecuta en macOS (GitHub Actions).
# Uso: scripts/ci.sh [pruebas|capturas|ipa|todo]
set -euo pipefail
cd "$(dirname "$0")/.."
MODO="${1:-todo}"
OUT="${OUT:-build/ci}"
mkdir -p "$OUT"
command -v xcodegen >/dev/null || brew install xcodegen
xcodegen generate --quiet

simulador() { # nombre del primer simulador disponible que contenga $1
  xcrun simctl list devices available -j | python3 -c "
import json,sys
d=json.load(sys.stdin)['devices']
c=[x['name'] for k,v in d.items() if 'iOS' in k for x in v if '$1' in x['name']]
e=[n for n in c if n=='$1']
print((e or c or [''])[-1])"
}
IPHONE="$(simulador 'iPhone 16 Pro')"; [ -n "$IPHONE" ] || IPHONE="$(simulador 'iPhone')"
IPAD="$(simulador 'iPad Pro 13')"; [ -n "$IPAD" ] || IPAD="$(simulador 'iPad Pro')"; [ -n "$IPAD" ] || IPAD="$(simulador 'iPad')"
echo "Simuladores: $IPHONE / $IPAD"

if [[ "$MODO" == pruebas || "$MODO" == todo ]]; then
  set +e
  xcodebuild test -project EscanerProMax.xcodeproj -scheme EscanerProMax \
    -destination "platform=iOS Simulator,name=$IPHONE" -resultBundlePath "$OUT/pruebas.xcresult" \
    CODE_SIGNING_ALLOWED=NO > "$OUT/pruebas.log" 2>&1
  RC=$?
  set -e
  grep -E "error:|Test Suite '(All|Selected)|Executed|\*\* (BUILD|TEST)|failed" "$OUT/pruebas.log" | head -80 || true
  [ $RC -eq 0 ] || { echo "PRUEBAS FALLIDAS (código $RC)"; exit 1; }
fi

if [[ "$MODO" == capturas || "$MODO" == todo ]]; then
  for DEV in "$IPHONE" "$IPAD"; do
    R="$OUT/capturas-$(echo "$DEV" | tr -cd 'A-Za-z0-9').xcresult"
    xcodebuild test -project EscanerProMax.xcodeproj -scheme Capturas \
      -destination "platform=iOS Simulator,name=$DEV" -resultBundlePath "$R" \
      CODE_SIGNING_ALLOWED=NO > "$OUT/capturas.log" 2>&1 || echo "aviso: capturas en $DEV con errores"
    mkdir -p "$OUT/capturas"
    xcrun xcresulttool export attachments --path "$R" --output-path "$OUT/capturas/raw-$(echo "$DEV" | tr -cd A-Za-z0-9)" || true
  done
  python3 - "$OUT/capturas" <<'PY'
import json,os,shutil,sys,glob,re
base=sys.argv[1]
for m in glob.glob(os.path.join(base,'raw-*','manifest.json')):
    raw=os.path.dirname(m)
    for test in json.load(open(m)):
        for a in test.get('attachments',[]):
            n=a.get('suggestedHumanReadableName') or a['exportedFileName']
            n=re.sub(r'\.(png|jpe?g|heic)$','',n,flags=re.I)
            n=re.sub(r'_\d+_[0-9A-Fa-f-]{36}$','',n)
            shutil.copy(os.path.join(raw,a['exportedFileName']), os.path.join(base, n+'.png'))
PY
  ls "$OUT/capturas" | head -100
fi

if [[ "$MODO" == ipa || "$MODO" == todo ]]; then
  xcodebuild -project EscanerProMax.xcodeproj -scheme EscanerProMax -configuration Release \
    -sdk iphoneos -destination 'generic/platform=iOS' -derivedDataPath build/dd \
    CODE_SIGNING_ALLOWED=NO CODE_SIGNING_REQUIRED=NO CODE_SIGN_IDENTITY="" build | tail -3
  rm -rf build/Payload && mkdir -p build/Payload
  cp -R build/dd/Build/Products/Release-iphoneos/EscanerProMax.app build/Payload/
  (cd build && zip -qry "../$OUT/EscanerProMax-sin-firmar.ipa" Payload)
  ls -la "$OUT"/*.ipa
fi
