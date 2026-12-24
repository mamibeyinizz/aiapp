#!/usr/bin/env python3
"""Çağrı seslerini üretir (App/Kaynaklar/Sesler/*.wav). Sesler bu betikle sentezlenir: üçüncü taraf kaydı ve lisansı yoktur.

Çalıştırma: python3 ios/ci/sesler.py   (yalnız sesler değiştirilecekse; dosyalar depoda durur)
Her dosya en çok 3 sn, 22050 Hz, 16 bit, tek kanal PCM (ileride APNs bildirim sesi olarak da geçerli biçim).
"""
import math, pathlib, struct, wave

HZ = 22050
HEDEF = pathlib.Path(__file__).resolve().parent.parent / "App/Kaynaklar/Sesler"


def vurus(ses, bas, sure, frekans, sonum, uste, guc=1.0):
    """Sönümlenen tını; `uste`: (kat, güç, sönüm çarpanı)."""
    i0 = int(bas * HZ)
    for i in range(int(sure * HZ)):
        if i0 + i >= len(ses):
            break
        t = i / HZ
        atak = min(1.0, t / 0.004)
        ses[i0 + i] += guc * atak * sum(g * math.exp(-t * sonum * s) * math.sin(2 * math.pi * frekans * k * t) for k, g, s in uste)


CAN = [(0.5, 0.35, 0.6), (1, 1, 1), (1.19, 0.5, 1.3), (1.5, 0.35, 1.6), (2, 0.6, 1.8), (2.74, 0.25, 2.6), (3.76, 0.12, 4)]
DING = [(1, 1, 1), (2.76, 0.3, 2.5), (5.4, 0.12, 5)]
YUMUSAK = [(1, 1, 1), (2, 0.35, 1.8), (3, 0.12, 3)]


def zil():
    s = [0.0] * int(3.0 * HZ)
    for tur in (0.0, 1.5):  # iki çalış; her biri hızlı çift ton
        for n in range(20):
            vurus(s, tur + n * 0.05, 0.25, 1318.5 if n % 2 else 1046.5, 14, [(1, 1, 1), (2, 0.45, 1.4), (3, 0.2, 2)], 0.6)
    return s


def can():
    s = [0.0] * int(2.8 * HZ)
    vurus(s, 0, 2.8, 659.3, 2.0, CAN)
    vurus(s, 0.9, 1.9, 659.3, 2.2, CAN, 0.8)
    return s


def ding():
    s = [0.0] * int(1.4 * HZ)
    vurus(s, 0, 1.4, 1568, 4, DING)
    return s


def klasik():
    s = [0.0] * int(1.6 * HZ)
    for bas, f in ((0, 880), (0.16, 1108.7), (0.32, 1318.5)):
        vurus(s, bas, 1.2, f, 5, YUMUSAK, 0.8)
    return s


def alarm():
    s = [0.0] * int(3.0 * HZ)
    for i in range(len(s)):
        t = i / HZ
        d = t % 0.75
        if d < 0.5 and (d % 0.125) < 0.09:  # dörtlü kısa bip, ara
            x = d % 0.125
            zarf = min(1, x / 0.004, (0.09 - x) / 0.004)
            s[i] = zarf * (math.sin(2 * math.pi * 2093 * t) + 0.3 * math.sin(2 * math.pi * 4186 * t))
    return s


def yaz(ad, s):
    tepe = max(abs(x) for x in s)
    son = int(0.02 * HZ)  # dosya sonunda çıt sesi olmasın
    for i in range(son):
        s[-1 - i] *= i / son
    HEDEF.mkdir(parents=True, exist_ok=True)
    with wave.open(str(HEDEF / f"ses_{ad}.wav"), "wb") as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(HZ)
        w.writeframes(b"".join(struct.pack("<h", int(x / tepe * 0.89 * 32767)) for x in s))


for f in (zil, can, ding, klasik, alarm):
    yaz(f.__name__, f())
