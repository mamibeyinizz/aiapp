// F5c: porsiyon / ekstra — createOrder (menüden fiyat) ve createQrOrder (WP fiyatı) — Firestore EMÜLATÖRÜ.
import { test, beforeEach, before } from "node:test";
import assert from "node:assert/strict";
import { getAuth } from "firebase-admin/auth";
import { getFirestore } from "firebase-admin/firestore";
import { createOrderCore, parseLines, priceDeviates, type CreateOrderInput } from "../src/order";
import { createQrOrderCore, onCallUpdatedCore } from "../src/qrOrder";
import { signBody } from "../src/menu";
import { deriveSiteKey, QR_KEY_PREFIX } from "../src/siteKey";
import type { Deps } from "../src/staffUser";
import { initEmulatorApp, clearEmulators, rejects } from "./helpers";

before(initEmulatorApp);
const db = () => getFirestore();
const deps = (): Deps => ({ auth: getAuth(), db: db() });
const MASTER = "qr-ana-sir";
const NOW = 1_800_000_000_000;

beforeEach(async () => {
  await clearEmulators();
  const d = db();
  await d.collection("users").doc("g1").set({ rol: "garson", branchId: "b1", ad: "Garson 1" });
  await d.collection("branches").doc("b1").set({ ad: "b1", siparisAkisi: "uygulama" });
  await d.collection("tables").doc("t1").set({ branchId: "b1", masaNo: "5" });
  const menu = d.collection("branches").doc("b1").collection("menu");
  await menu.doc("lahmacun").set({
    ad: "Lahmacun", fiyatKurus: 10000, istasyon: "mutfak", kategori: "Ana", aktif: true,
    porsiyonlar: [{ id: "Normal", ad: "Normal", fiyatKurus: 10000 }, { id: "Duble", ad: "Duble", fiyatKurus: 16000 }],
    ekstralar: [{ id: "Ekstra peynir", ad: "Ekstra peynir", fiyatKurus: 2500 }, { id: "Acı", ad: "Acı", fiyatKurus: 0 }, { id: "İçli köfte", ad: "İçli köfte", fiyatKurus: 4000 }],
    ekstraMaks: 2,
  });
  await menu.doc("ayran").set({ ad: "Ayran", fiyatKurus: 3000, istasyon: "bar", kategori: "İçecek", aktif: true,
    ekstralar: [{ id: "Buz", ad: "Buz", fiyatKurus: 0 }], ekstraMaks: 1 });
  await menu.doc("cay").set({ ad: "Çay", fiyatKurus: 2000, istasyon: "bar", kategori: "İçecek", aktif: true });
  await menu.doc("wpbitti").set({ ad: "Künefe", fiyatKurus: 9000, istasyon: "mutfak", kategori: "Tatlı", aktif: true, wpTukendi: true });
});

let seq = 0;
const input = (items: unknown[], o: CreateOrderInput = {}): CreateOrderInput => ({ orderId: `ord_opt_${++seq}`, branchId: "b1", tableId: "t1", items, ...o });

// ───────── girdi ─────────
test("parseLines: tekrarlı ekstra (harf duyarsız) / 10+ ekstra / metin olmayan porsiyon invalid-argument; ekstralar sıralanır", () => {
  assert.throws(() => parseLines([{ itemId: "lahmacun", adet: 1, porsiyonId: "Normal", ekstraIdler: ["Acı", "acı"] }]), /iki kez/);
  assert.throws(() => parseLines([{ itemId: "x", adet: 1, ekstraIdler: Array.from({ length: 11 }, (_, i) => `e${i}`) }]), /en fazla 10/);
  assert.throws(() => parseLines([{ itemId: "x", adet: 1, porsiyonId: 5 }]), /porsiyonId/);
  assert.throws(() => parseLines([{ itemId: "x", adet: 1 }], { qr: true }), /birimFiyatKurus/);
  const [l] = parseLines([{ itemId: "x", adet: 1, ekstraIdler: [" Peynir ", "acı"] }]);
  assert.deepEqual(l.ekstraIdler, ["acı", "Peynir"]);
});

test("priceDeviates: %50 sınırı ve sıfır menü fiyatı", () => {
  assert.equal(priceDeviates(15000, 10000), false);
  assert.equal(priceDeviates(15001, 10000), true);
  assert.equal(priceDeviates(5000, 10000), false);
  assert.equal(priceDeviates(4999, 10000), true);
  assert.equal(priceDeviates(0, 0), false);
  assert.equal(priceDeviates(1, 0), true);
});

// ───────── garson (fiyat menüden) ─────────
test("garson: fiyat = porsiyon (mutlak) + ekstralar; fişe porsiyonAd/ekstraAdlar; harf duyarsız eşleşme", async () => {
  const r = await createOrderCore(deps(), "g1", input([
    { itemId: "lahmacun", adet: 2, porsiyonId: "duble", ekstraIdler: ["EKSTRA PEYNİR", " acı "] },
    { itemId: "ayran", adet: 1, ekstraIdler: ["buz"] },
    { itemId: "cay", adet: 3 },
  ]));
  assert.equal(r.araToplamKurus, 2 * (16000 + 2500 + 0) + 3000 + 3 * 2000);
  const m = (await db().collection("tickets").doc(`${r.orderId}_mutfak`).get()).data()!;
  assert.equal(m.kalemler[0].porsiyonAd, "Duble");
  assert.deepEqual(m.kalemler[0].ekstraAdlar, ["Acı", "Ekstra peynir"]);
  assert.equal(m.kalemler[0].fiyatKurus, 18500, "birim fiyat");
  const b = (await db().collection("tickets").doc(`${r.orderId}_bar`).get()).data()!;
  const cay = b.kalemler.find((k: { itemId: string }) => k.itemId === "cay");
  assert.equal(cay.porsiyonAd, undefined);
  assert.equal(cay.ekstraAdlar, undefined);
  assert.deepEqual(b.kalemler.find((k: { itemId: string }) => k.itemId === "ayran").ekstraAdlar, ["Buz"]);
});

test("garson: porsiyonlu üründe porsiyon ZORUNLU; bilinmeyen porsiyon/ekstra, porsiyonsuz üründe porsiyon, ekstraMaks aşımı → failed-precondition + unavailableItemIds", async () => {
  await rejects(createOrderCore(deps(), "g1", input([{ itemId: "lahmacun", adet: 1 }])), "failed-precondition", /Porsiyon seçilmeli: Lahmacun/);
  await rejects(createOrderCore(deps(), "g1", input([{ itemId: "lahmacun", adet: 1, porsiyonId: "Üçlü" }])), "failed-precondition", /Porsiyon menüde yok/);
  await rejects(createOrderCore(deps(), "g1", input([{ itemId: "cay", adet: 1, porsiyonId: "Büyük" }])), "failed-precondition", /Porsiyon menüde yok: Çay/);
  await rejects(createOrderCore(deps(), "g1", input([{ itemId: "lahmacun", adet: 1, porsiyonId: "Normal", ekstraIdler: ["Sucuk"] }])), "failed-precondition", /Ekstra menüde yok: Lahmacun \(Sucuk\)/);
  await rejects(createOrderCore(deps(), "g1", input([{ itemId: "lahmacun", adet: 1, porsiyonId: "Normal", ekstraIdler: ["Acı", "Ekstra peynir", "İçli köfte"] }])), "failed-precondition", /En fazla 2 ekstra/);
  await rejects(createOrderCore(deps(), "g1", input([{ itemId: "lahmacun", adet: 1, porsiyonId: "Normal", ekstraIdler: ["Acı", "acı"] }])), "invalid-argument");
  try {
    await createOrderCore(deps(), "g1", input([{ itemId: "lahmacun", adet: 1 }, { itemId: "cay", adet: 1, ekstraIdler: ["Limon"] }, { itemId: "ayran", adet: 1 }]));
    assert.fail("reddedilmeliydi");
  } catch (e) {
    assert.deepEqual(((e as { details?: { unavailableItemIds: string[] } }).details!.unavailableItemIds).sort(), ["cay", "lahmacun"]);
  }
  assert.equal((await db().collection("orders").get()).size, 0);
});

test("garson: WP'nin tükendisi (wpTukendi) de reddeder", async () => {
  await rejects(createOrderCore(deps(), "g1", input([{ itemId: "wpbitti", adet: 1 }])), "failed-precondition", /Tükendi: Künefe/);
});

test("garson idempotency: ekstra sırası/harf farkı aynı istek; farklı porsiyon farklı içerik", async () => {
  const items = [{ itemId: "lahmacun", adet: 1, porsiyonId: "Normal", ekstraIdler: ["Acı", "Ekstra peynir"] }];
  const i1 = input(items);
  await createOrderCore(deps(), "g1", i1);
  const same = await createOrderCore(deps(), "g1", { ...i1, items: [{ itemId: "lahmacun", adet: 1, porsiyonId: "NORMAL", ekstraIdler: ["ekstra peynir", "acı"] }] });
  assert.equal(same.tekrar, true);
  await rejects(createOrderCore(deps(), "g1", { ...i1, items: [{ ...items[0], porsiyonId: "Duble" }] }), "already-exists");
  await rejects(createOrderCore(deps(), "g1", { ...i1, items: [{ ...items[0], ekstraIdler: ["Acı"] }] }), "already-exists");
});

// ───────── QR (fiyat WP'den) ─────────
let wp = 0;
const qrBody = (items: unknown[], o: Record<string, unknown> = {}) => ({ branchId: "b1", tableId: "t1", wpOrderId: `wp-${++wp}`, callId: `c-${wp}`, items, ...o });
const post = (p: Record<string, unknown>) => {
  const raw = JSON.stringify(p);
  return createQrOrderCore(db(), MASTER, raw, signBody(deriveSiteKey(MASTER, QR_KEY_PREFIX, "b1"), raw, NOW / 1000), NOW);
};

test("QR: fiyat WP'nin birimFiyatKurus'u (kampanya dahil); porsiyon/ekstra adları menüden doğrulanır ve fişe taşınır", async () => {
  const p = qrBody([{ itemId: "lahmacun", adet: 2, porsiyonId: "Duble", ekstraIdler: ["Ekstra peynir"], birimFiyatKurus: 15000 }]);
  const r = await post(p);
  assert.equal(r.status, 200, JSON.stringify(r.body));
  assert.equal(r.body.araToplamKurus, 30000, "kampanyalı WP fiyatı (menü 18500) kullanılır");
  assert.equal(r.body.fiyatFarkUyari, false);
  const o = (await db().collection("orders").doc(r.body.orderId as string).get()).data()!;
  assert.equal(o.kalemler[0].fiyatKurus, 15000);
  assert.equal(o.kalemler[0].menuFiyatKurus, 18500);
  assert.equal(o.kalemler[0].porsiyonAd, "Duble");
  assert.equal(o.fiyatFarkUyari, undefined);
  await onCallUpdatedCore(db(), p.callId as string, { tip: "siparis", durum: "bekliyor" }, { tip: "siparis", durum: "onaylandi", onaylayanUid: "g1", onaylayanAd: "G" });
  const t = (await db().collection("tickets").doc(`${r.body.orderId}_mutfak`).get()).data()!;
  assert.equal(t.kalemler[0].porsiyonAd, "Duble");
  assert.deepEqual(t.kalemler[0].ekstraAdlar, ["Ekstra peynir"]);
  assert.equal(t.kalemler[0].menuFiyatKurus, undefined, "denetim alanı fişe taşınmaz");
});

test("QR: menü hesabından %50+ sapan fiyat reddedilmez, orders.fiyatFarkUyari=true", async () => {
  const r = await post(qrBody([{ itemId: "cay", adet: 1, birimFiyatKurus: 500 }]));
  assert.equal(r.status, 200);
  assert.equal(r.body.fiyatFarkUyari, true);
  assert.equal((await db().collection("orders").doc(r.body.orderId as string).get()).data()!.fiyatFarkUyari, true);
});

test("QR: birimFiyatKurus yok → 400; bilinmeyen/eksik porsiyon, bilinmeyen ekstra, maks aşımı → 422 (mutfağa gitmez)", async () => {
  assert.equal((await post(qrBody([{ itemId: "cay", adet: 1 }]))).status, 400);
  for (const it of [
    { itemId: "lahmacun", adet: 1, birimFiyatKurus: 10000 },
    { itemId: "lahmacun", adet: 1, porsiyonId: "Üçlü", birimFiyatKurus: 10000 },
    { itemId: "lahmacun", adet: 1, porsiyonId: "Normal", ekstraIdler: ["Sucuk"], birimFiyatKurus: 10000 },
    { itemId: "lahmacun", adet: 1, porsiyonId: "Normal", ekstraIdler: ["Acı", "Ekstra peynir", "İçli köfte"], birimFiyatKurus: 10000 },
  ]) {
    const r = await post(qrBody([it, { itemId: "cay", adet: 1, birimFiyatKurus: 2000 }]));
    assert.equal(r.status, 422, JSON.stringify(it));
    assert.deepEqual(r.body.itemIdler, ["lahmacun"]);
  }
  assert.equal((await db().collection("orders").get()).size, 0);
});

test("QR: wpTukendi ürün reddedilmez, uyari tukendi; idempotency WP fiyatını da kapsar", async () => {
  const p = qrBody([{ itemId: "wpbitti", adet: 1, birimFiyatKurus: 9000 }]);
  const r = await post(p);
  assert.deepEqual(r.body.uyarilar, [{ itemId: "wpbitti", ad: "Künefe", neden: "tukendi" }]);
  assert.equal((await post(p)).body.tekrar, true);
  assert.equal((await post({ ...p, items: [{ itemId: "wpbitti", adet: 1, birimFiyatKurus: 8000 }] })).status, 409);
});
