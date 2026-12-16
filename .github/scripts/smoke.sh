#!/usr/bin/env bash
# Kur → aç → 30 sn bekle → çökme kontrolü → giriş ekranı görüntüsü. Giriş YAPILMAZ.
set -u
PKG=com.aistudio.qrservis.pqwtzm
mkdir -p smoke-out
adb install -r smoke.apk
adb logcat -c
adb shell am start -W -n "$PKG/com.example.MainActivity"
sleep 30
FAIL=0
if ! adb shell pidof "$PKG" >/dev/null; then echo "HATA: süreç yaşamıyor"; FAIL=1; fi
CRASH=$(adb logcat -d -b crash | grep -c "$PKG" || true)
ANR=$(adb logcat -d | grep -cE "ANR in $PKG" || true)
FATAL=$(adb logcat -d | grep -cE "FATAL EXCEPTION|AndroidRuntime: Process: $PKG" || true)
echo "crash=$CRASH anr=$ANR fatal=$FATAL"
if [ "$CRASH" != "0" ] || [ "$ANR" != "0" ] || [ "$FATAL" != "0" ]; then
  # Logu yalnızca job çıktısına (stack trace), artifact'a değil
  adb logcat -d -b crash | tail -80
  FAIL=1
fi
# Giriş ekranında olduğumuzu UI ağacından doğrula (ekran görüntüsü başka ekran içermesin)
adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
adb shell cat /sdcard/ui.xml > smoke-out/ui.xml || true
if grep -qiE "Giriş|Kullanıcı adı|Şifre" smoke-out/ui.xml; then
  adb exec-out screencap -p > smoke-out/login.png
else
  echo "UYARI: giriş ekranı tespit edilemedi; ekran görüntüsü alınmadı"; FAIL=1
fi
rm -f smoke-out/ui.xml
exit $FAIL
