// Faz D ortak vektörler (shared/test-vectors/isletme-kodu.json) — Kotlin IsletmeKoduTest ile aynı dosya.
import { test } from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import path from "node:path";
import { AYRAC, ALAN_ADI, AYRILMIS, ayristir, dogrula, eposta, gecerli, gosterim } from "../src/isletmeKodu";

// lib/test → depo kökü
const V = JSON.parse(readFileSync(path.resolve(__dirname, "../../../shared/test-vectors/isletme-kodu.json"), "utf8"));

test("vektör: ayraç ve alan adı", () => {
  assert.equal(AYRAC, V.ayrac);
  assert.equal(ALAN_ADI, V.alanAdi);
});

test("vektör: e-posta biçimi", () => {
  for (const c of V.eposta) {
    if (c.hata) assert.throws(() => eposta(c.kullaniciAdi, c.kod), `${c.kullaniciAdi}/${c.kod}`);
    else assert.equal(eposta(c.kullaniciAdi, c.kod), c.beklenen);
  }
});

test("vektör: kod doğrulama ve ayrılmış kodlar", () => {
  for (const k of V.kodGecerli) assert.equal(dogrula(k), null, k);
  for (const k of V.kodGecersiz) assert.notEqual(dogrula(k), null, k);
  for (const k of V.ayrilmis) assert.equal(dogrula(k), "AYRILMIS", k);
  assert.deepEqual([...AYRILMIS].sort(), [...V.ayrilmis].sort());
  assert.equal(gecerli("kafeadi"), true);
});

test("vektör: 'mehmet@kafeadi' ayrıştırma ve gösterim", () => {
  for (const c of V.ayristir) assert.deepEqual(ayristir(c.girdi), { kullaniciAdi: c.kullaniciAdi, kod: c.kod }, c.girdi);
  for (const c of V.gosterim) assert.equal(gosterim(c.kullaniciAdi, c.kod), c.beklenen);
});
