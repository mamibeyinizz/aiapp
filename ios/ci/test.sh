#!/bin/bash
# CI: testleri iPhone'da (tümü) ve iPad'de (yalnız demo ekran turu) koşar. `ios/` içinden, emülatörler açıkken çağrılır.
set -uo pipefail
export TEST_RUNNER_EMULATOR_GEREKLI=1
kos() { # ad, cihaz, ek argümanlar
  local ad=$1 cihaz=$2; shift 2
  xcodebuild test-without-building -project QRServis.xcodeproj -scheme QRServis \
    -destination "platform=iOS Simulator,name=$cihaz,OS=latest" \
    -derivedDataPath DerivedData -resultBundlePath "sonuc/$ad.xcresult" "$@" 2>&1 | tee "sonuc/$ad.log" | xcbeautify
}
mkdir -p sonuc
xcrun simctl boot "iPad (A16)" &  # iPhone testleri koşarken açılsın
kos iphone "iPhone 17"; a=$?
kos ipad "iPad (A16)" -only-testing:ArayuzTests/DemoEkranTests/test2_GarsonCagriOnaylar; b=$?
exit $((a | b))
