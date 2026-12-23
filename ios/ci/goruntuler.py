"""xcresult eklerindeki ekran görüntülerini okunur adlarla `goruntuler/` klasörüne çıkarır."""
import json, pathlib, shutil, subprocess

hedef = pathlib.Path("goruntuler")
hedef.mkdir(exist_ok=True)
for sonuc in pathlib.Path("sonuc").glob("*.xcresult"):
    gecici = pathlib.Path("sonuc") / f"{sonuc.stem}-ekler"
    subprocess.run(["xcrun", "xcresulttool", "export", "attachments", "--path", sonuc, "--output-path", gecici], check=True)
    for test in json.loads((gecici / "manifest.json").read_text()):
        for ek in test["attachments"]:
            ad = ek["suggestedHumanReadableName"]
            # "iphone-01-giris_0_<uuid>.png"; hata anı ekleri olduğu gibi kalır.
            kisa = ad.split("_0_")[0] + pathlib.Path(ad).suffix if ad.startswith(("iphone-", "ipad-")) else f"hata-{ad}"
            shutil.copy(gecici / ek["exportedFileName"], hedef / kisa.replace("/", "-"))
print("\n".join(sorted(p.name for p in hedef.iterdir())))
