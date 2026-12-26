#!/bin/bash
# Release derlemesinin ilk adımı: deneme ayarı mağaza paketine girecekse derlemeyi durdurur. Debug'da hiçbir şey yapmaz.
[ "${CONFIGURATION:-}" = Release ] || exit 0
set -uo pipefail
hata() { echo "error: Mağaza denetimi: $*"; exit 1; }
deger() { plutil -extract "$1" raw -o - "$2" 2>/dev/null; }

plist="$SRCROOT/App/Kaynaklar/GoogleService-Info.plist"
[ -f "$plist" ] || hata "gerçek GoogleService-Info.plist yok ($plist). Bkz. ios/FIREBASE_KURULUM.md"
proje=$(deger PROJECT_ID "$plist") && [ -n "$proje" ] || hata "GoogleService-Info.plist okunamadı"
case "$proje" in demo-*) hata "GoogleService-Info.plist sahte projeye ait ($proje)" ;; esac
[ "$(deger BUNDLE_ID "$plist")" = "$PRODUCT_BUNDLE_IDENTIFIER" ] || hata "GoogleService-Info.plist başka uygulamaya ait"
# Dosya proje üretildikten sonra konduysa pakete girmez.
grep -q "GoogleService-Info.plist in Resources" "$PROJECT_FILE_PATH/project.pbxproj" || hata "GoogleService-Info.plist projede yok; dosyayı koyup xcodegen generate'i yeniden çalıştırın"

bilgi="$SRCROOT/$INFOPLIST_FILE"
[ -f "$bilgi" ] || hata "$INFOPLIST_FILE yok; xcodegen generate'i yeniden çalıştırın"
grep -q "NSLocationWhenInUseUsageDescription" "$bilgi" || hata "$INFOPLIST_FILE eksik"
if grep -qE "NSAppTransportSecurity|NSAllowsLocalNetworking" "$bilgi"; then hata "$INFOPLIST_FILE yerel ağ iznini taşıyor"; fi

case " ${EXCLUDED_SOURCE_FILE_NAMES:-} " in *" GoogleService-Info-Sahte.plist "*) ;; *) hata "sahte Firebase dosyası pakete giriyor" ;; esac
case " ${SWIFT_ACTIVE_COMPILATION_CONDITIONS:-} " in *" DEBUG "*) hata "DEBUG koşulu Release'te açık (demo modu pakete girer)" ;; esac
echo "Mağaza denetimi geçti: $proje"
