#!/bin/bash
# CI: testleri iPhone'da (tümü), bitince iPad'de (yalnız garson ve müdür ekran turu, admin ana ekranı) koşar. `ios/` içinden, emülatörler açıkken çağrılır.
set -uo pipefail
export TEST_RUNNER_EMULATOR_GEREKLI=1
yaz() { echo "[$(date +%T)] $*"; }
sureli() { perl -e 'alarm shift; exec @ARGV' "$@"; }  # macOS'ta `timeout` yok

# --- Emülatör: portun açılması yetmez, soğuk JVM'de ilk istek 15 sn'yi aşabiliyor.
# Testlerin kullandığı yol (silme, hesap açma, yazma, firestore.rules'tan geçen okuma) bir kez baştan sona çalışmalı.
proje=demo-qrservis
auth=http://127.0.0.1:9099
fs=http://127.0.0.1:8088
belgeler="$fs/v1/projects/$proje/databases/(default)/documents"
istek() { curl -sS --fail --max-time 60 -H 'Content-Type: application/json' "$@"; }
emulator_turu() {
  local yanit jeton uid
  istek -X DELETE "$auth/emulator/v1/projects/$proje/accounts" >/dev/null || return 1
  istek -X DELETE "$fs/emulator/v1/projects/$proje/databases/(default)/documents" >/dev/null || return 1
  yanit=$(istek "$auth/identitytoolkit.googleapis.com/v1/accounts:signUp?key=sahte" \
    -d '{"email":"hazirlik@qrservis.local","password":"hazirlik-1","returnSecureToken":true}') || return 1
  read -r uid jeton < <(python3 -c 'import json,sys; y=json.loads(sys.argv[1]); print(y["localId"], y["idToken"])' "$yanit") || return 1
  istek -X PATCH -H 'Authorization: Bearer owner' "$belgeler/users/$uid" \
    -d '{"fields":{"rol":{"stringValue":"garson"},"branchId":{"stringValue":"hazirlik"}}}' >/dev/null || return 1
  istek -H "Authorization: Bearer $jeton" "$belgeler/users/$uid" >/dev/null
}
emulator_hazir() {
  local deneme
  for deneme in 1 2 3 4 5; do
    if emulator_turu; then yaz "emülatör hazır (deneme $deneme)"; return 0; fi
    sleep 3
  done
  yaz "HATA: emülatör yanıt vermiyor"; return 1
}

# --- Simülatör
# Aynı adlı cihaz birden çok iOS sürümünde olabilir: en yenisi seçilir (OS=latest ile aynı).
cihaz_no() {
  xcrun simctl list devices available -j | python3 -c '
import json, re, sys
aday = [([int(n) for n in re.findall(r"\d+", s)], c["udid"]) for s, l in json.load(sys.stdin)["devices"].items()
        if "SimRuntime.iOS" in s for c in l if c["name"] == sys.argv[1]]
print(max(aday)[1])' "$1"
}
simulator_hazir() { # udid
  local acik
  for acik in $(xcrun simctl list devices booted | grep -oE '[0-9A-F]{8}(-[0-9A-F]{4}){3}-[0-9A-F]{12}'); do
    [ "$acik" = "$1" ] || { yaz "kapatılıyor: $acik"; xcrun simctl shutdown "$acik"; }
  done
  if ! sureli 240 xcrun simctl bootstatus "$1" -b >/dev/null; then
    yaz "simülatör açılmadı, yeniden deneniyor"
    xcrun simctl shutdown "$1"
    sureli 240 xcrun simctl bootstatus "$1" -b || { yaz "HATA: simülatör açılmıyor"; return 1; }
  fi
  yaz "simülatör hazır: $1"
}

# "Derle" adımının ürettiği hazır test tanımı: proje ve paketler yeniden çözülmez. Tek dosya olmalı; yoksa test koşmadan durulur.
xctestrun_bul() {
  local d
  xctestrun=
  for d in DerivedData/Build/Products/*.xctestrun; do
    [ -f "$d" ] || continue
    [ -z "$xctestrun" ] || { yaz "HATA: birden çok .xctestrun var: $xctestrun, $d"; return 1; }
    xctestrun=$d
  done
  [ -n "$xctestrun" ] || { yaz "HATA: DerivedData/Build/Products içinde .xctestrun yok; önce build-for-testing çalışmalı"; return 1; }
  yaz "test tanımı: $xctestrun"
}

kos() { # ad, udid, ek argümanlar
  local ad=$1 cihaz=$2; shift 2
  yaz "$ad testleri başlıyor"
  xcodebuild test-without-building -xctestrun "$xctestrun" \
    -destination "platform=iOS Simulator,id=$cihaz" -derivedDataPath DerivedData \
    -resultBundlePath "sonuc/$ad.xcresult" "$@" 2>&1 | tee "sonuc/$ad.log" | xcbeautify
}

mkdir -p sonuc
xctestrun_bul || exit 1
iphone=$(cihaz_no "iPhone 17") && ipad=$(cihaz_no "iPad (A16)") || { yaz "HATA: simülatör bulunamadı"; exit 1; }
simulator_hazir "$iphone" && emulator_hazir || exit 1
kos iphone "$iphone"; a=$?
# iPad, iPhone testleri bitmeden açılmaz: iki simülatör birlikte yavaş makineyi boğuyor (simulator_hazir iPhone'u kapatır).
simulator_hazir "$ipad" && kos ipad "$ipad" -only-testing:ArayuzTests/DemoEkranTests/test2_GarsonCagriOnaylar \
  -only-testing:ArayuzTests/DemoEkranTests/test10_MudurAkisi \
  -only-testing:ArayuzTests/DemoEkranTests/test11_AdminAkisi; b=$?
yaz "bitti: iphone=$a ipad=$b"
exit $((a | b))
