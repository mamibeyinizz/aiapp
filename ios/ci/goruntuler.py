"""xcresult eklerindeki ekran görüntülerini okunur adlarla `goruntuler/` klasörüne çıkarır."""
import json, pathlib, re, shutil, subprocess

hedef = pathlib.Path("goruntuler")
hedef.mkdir(exist_ok=True)
for sonuc in pathlib.Path("sonuc").glob("*.xcresult"):
    gecici = pathlib.Path("sonuc") / f"{sonuc.stem}-ekler"
    subprocess.run(["xcrun", "xcresulttool", "export", "attachments", "--path", sonuc, "--output-path", gecici],
                   check=True, stdout=subprocess.DEVNULL)
    for test in json.loads((gecici / "manifest.json").read_text()):
        for ek in test["attachments"]:
            dosya, ad = gecici / ek["exportedFileName"], ek["suggestedHumanReadableName"]
            if ad.startswith(("iphone-", "ipad-")):  # "iphone-01-giris_0_<uuid>.png"
                shutil.copy(dosya, hedef / (ad.split("_0_")[0] + dosya.suffix))
            elif dosya.suffix in (".png", ".jpg", ".jpeg", ".mp4"):  # Xcode'un hata anı kaydı
                shutil.copy(dosya, hedef / re.sub(r"[^\w.-]+", "-", f"hata-{sonuc.stem}-{ad}"))
print("\n".join(sorted(p.name for p in hedef.iterdir())))
