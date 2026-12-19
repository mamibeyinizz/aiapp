// F5c: syncMenu porsiyon/ekstra/wpTukendi + meta/menuStatus + setItemSoldOut sürümü + menuStatus (GET, tek okuma) — EMÜLATÖR.
import { test, beforeEach, before } from "node:test";
import assert from "node:assert/strict";
import { getAuth } from "firebase-admin/auth";
import { getFirestore, type Firestore } from "firebase-admin/firestore";
import {
  syncMenuCore, signBody, setItemSoldOutCore, menuStatusCore, menuStatusRef, menuStatusSignedString, MemoryRateLimiter,
} from "../src/menu";
import { deriveSiteKey, MENU_KEY_PREFIX, QR_KEY_PREFIX } from "../src/siteKey";
import { initEmulatorApp, clearEmulators } from "./helpers";

before(initEmulatorApp);
const db = () => getFirestore();
const MASTER = "menu-ana-sir";
const NOW = 1_800_000_000_000;
const key = (b: string) => deriveSiteKey(MASTER, MENU_KEY_PREFIX, b);
const menu = (b = "b1") => db().collection("branches").doc(b).collection("menu");

beforeEach(async () => {
  await clearEmulators();
  for (const b of ["b1", "b2"]) await db().collection("branches").doc(b).set({ ad: b });
  await db().collection("users").doc("m1").set({ rol: "mudur", branchId: "b1", ad: "M1" });
  await db().collection("users").doc("admin").set({ rol: "admin" });
});

const item = (id: string, o: Record<string, unknown> = {}) => ({ id, ad: `Ürün ${id}`, fiyatKurus: 1000, istasyon: "mutfak", kategori: "Ana", ...o });
const sync = (branchId: string, items: unknown[]) => {
  const raw = JSON.stringify({ branchId, items });
  return syncMenuCore(db(), MASTER, raw, signBody(key(branchId), raw, NOW / 1000), NOW);
};
const status = (branchId: string, o: { sigKey?: string; signed?: string; t?: number; method?: string; limiter?: MemoryRateLimiter; dbo?: Firestore } = {}) => {
  const h = signBody(o.sigKey ?? key(branchId), o.signed ?? menuStatusSignedString(branchId), o.t ?? NOW / 1000);
  return menuStatusCore(o.dbo ?? db(), MASTER, branchId, h, NOW, o.method ?? "GET", o.limiter ?? new MemoryRateLimiter());
};
const soldOut = (uid: string, itemId: string, tukendi: boolean, branchId = "b1") =>
  setItemSoldOutCore({ auth: getAuth(), db: db() }, uid, { branchId, itemId, tukendi });
const meta = async (b = "b1") => (await menuStatusRef(db(), b).get()).data();

// ───────── syncMenu şeması ─────────
test("syncMenu: porsiyon (mutlak) + ekstra + ekstraMaks + wpTukendi yazılır; id yoksa ad; ekstraMaks ekstra sayısıyla sınırlanır", async () => {
  const r = await sync("b1", [item("1", {
    porsiyonlar: [{ ad: "Normal", fiyatKurus: 1000 }, { ad: "Duble", fiyatKurus: 1600 }],
    ekstralar: [{ id: "Peynir", ad: "Peynir", fiyatKurus: 250 }], ekstraMaks: 3, wpTukendi: true,
  }), item("2")]);
  assert.equal(r.status, 200, JSON.stringify(r.body));
  const d = (await menu().doc("1").get()).data()!;
  assert.deepEqual(d.porsiyonlar, [{ id: "Normal", ad: "Normal", fiyatKurus: 1000 }, { id: "Duble", ad: "Duble", fiyatKurus: 1600 }]);
  assert.equal(d.ekstraMaks, 1, "site geneli AZAMI_SECIM (3) üründeki 1 ekstraya sınırlanır");
  assert.equal(d.wpTukendi, true);
  assert.equal(d.tukendi, undefined, "uygulamanın tukendi alanına dokunulmaz");
  const d2 = (await menu().doc("2").get()).data()!;
  assert.equal(d2.porsiyonlar, undefined);
  assert.equal(d2.wpTukendi, false);
});

test("syncMenu: alan gönderilmezse silinir (tam eşitleme); aynı içerik değişmeyen sayılır; tukendi korunur", async () => {
  await sync("b1", [item("1", { porsiyonlar: [{ ad: "Normal", fiyatKurus: 1000 }], ekstralar: [{ ad: "Buz", fiyatKurus: 0 }] })]);
  await menu().doc("1").update({ tukendi: true });
  const same = await sync("b1", [item("1", { porsiyonlar: [{ ad: "Normal", fiyatKurus: 1000 }], ekstralar: [{ ad: "Buz", fiyatKurus: 0 }] })]);
  assert.equal(same.body.degismeyen, 1);
  const r = await sync("b1", [item("1")]);
  assert.equal(r.body.guncellenen, 1);
  const d = (await menu().doc("1").get()).data()!;
  assert.equal(d.porsiyonlar, undefined);
  assert.equal(d.ekstralar, undefined);
  assert.equal(d.ekstraMaks, undefined);
  assert.equal(d.tukendi, true);
});

test("syncMenu: geçersiz porsiyon/ekstra satırı ürünü atlar (tekrar eden ad harf duyarsız, negatif fiyat, 11 porsiyon, ad yok)", async () => {
  const bad = [
    item("a", { porsiyonlar: [{ ad: "Duble", fiyatKurus: 1 }, { ad: " duble ", fiyatKurus: 2 }] }),
    item("b", { ekstralar: [{ ad: "X", fiyatKurus: -1 }] }),
    item("c", { porsiyonlar: Array.from({ length: 11 }, (_, i) => ({ ad: `P${i}`, fiyatKurus: 1 })) }),
    item("d", { ekstralar: [{ fiyatKurus: 1 }] }),
    item("e", { ekstralar: [{ ad: "X", fiyatKurus: 1 }], ekstraMaks: -1 }),
    item("f", { wpTukendi: "evet" }),
  ];
  const r = await sync("b1", [...bad, item("ok")]);
  assert.equal(r.status, 200);
  assert.deepEqual((r.body.atlanan as Array<{ id: string }>).map((x) => x.id), ["a", "b", "c", "d", "e", "f"]);
  assert.equal((await menu().get()).size, 1);
});

// ───────── meta/menuStatus ─────────
test("syncMenu meta'yı geri doldurur (tukendi ∪ wpTukendi), değişiklik yoksa surum sabit, değişince artar", async () => {
  await menu().doc("eski").set({ ad: "Eski", fiyatKurus: 1, istasyon: "mutfak", kategori: "x", aktif: true, tukendi: true });
  let r = await sync("b1", [item("eski"), item("w", { wpTukendi: true }), item("z")]);
  assert.equal(r.body.menuSurum, 1);
  assert.deepEqual((await meta())!.tukendiItemIds, ["eski", "w"]);
  r = await sync("b1", [item("eski"), item("w", { wpTukendi: true }), item("z")]);
  assert.equal(r.body.menuSurum, 1, "aynı küme → sürüm sabit");
  r = await sync("b1", [item("eski"), item("w"), item("z", { wpTukendi: true })]);
  assert.equal(r.body.menuSurum, 2);
  assert.deepEqual((await meta())!.tukendiItemIds, ["eski", "z"]);
});

test("setItemSoldOut: her değişimde surum artar; aynı değer tekrar → sürüm sabit; wpTukendi'li üründe anahtar listeyi değiştirmez; meta yoksa oluşturur", async () => {
  await sync("b1", [item("1"), item("2"), item("w", { wpTukendi: true })]);
  const s0 = (await meta())!.surum;
  await soldOut("m1", "1", true);
  assert.equal((await meta())!.surum, s0 + 1);
  assert.deepEqual((await meta())!.tukendiItemIds, ["1", "w"]);
  await soldOut("m1", "1", true);
  assert.equal((await meta())!.surum, s0 + 1, "değişmeyen küme");
  await soldOut("m1", "w", true);
  await soldOut("m1", "w", false);
  assert.equal((await meta())!.surum, s0 + 1, "wpTukendi true iken liste aynı kalır");
  assert.deepEqual((await meta())!.tukendiItemIds, ["1", "w"]);
  await soldOut("m1", "1", false);
  assert.equal((await meta())!.surum, s0 + 2);
  assert.deepEqual((await meta())!.tukendiItemIds, ["w"]);
  // meta hiç yoksa (F2 verisi): ilk setItemSoldOut kümeyi menüden kurar
  await menuStatusRef(db(), "b1").delete();
  await menu().doc("2").update({ tukendi: true });
  await soldOut("m1", "1", true);
  assert.deepEqual((await meta())!.tukendiItemIds, ["1", "2", "w"]);
  assert.equal((await meta())!.surum, 1);
});

test("eşzamanlı setItemSoldOut + syncMenu sonunda meta kümesi menüyle tutarlı", async () => {
  await sync("b1", ["1", "2", "3", "4"].map((i) => item(i)));
  await Promise.all([
    soldOut("m1", "1", true), soldOut("m1", "2", true), sync("b1", ["1", "2", "3", "4"].map((i) => item(i, i === "4" ? { wpTukendi: true } : {}))),
    soldOut("m1", "3", true),
  ]);
  const ids = (await meta())!.tukendiItemIds;
  const truth = (await menu().get()).docs.filter((d) => d.data().tukendi === true || d.data().wpTukendi === true).map((d) => d.id).sort();
  assert.deepEqual(ids, truth);
  assert.deepEqual(truth, ["1", "2", "3", "4"]);
});

// ───────── menuStatus ─────────
test("menuStatus: imza yok/yanlış/başka şube anahtarı/qr anahtarı/syncMenu imzası tekrarı/eski zaman → 401; POST → 405; branchId yok → 400", async () => {
  await sync("b1", [item("1", { wpTukendi: true })]);
  assert.equal((await menuStatusCore(db(), MASTER, "b1", undefined, NOW)).status, 401);
  assert.equal((await status("b1", { sigKey: deriveSiteKey("yanlis", MENU_KEY_PREFIX, "b1") })).status, 401);
  assert.equal((await status("b1", { sigKey: key("b2") })).status, 401);
  assert.equal((await status("b1", { sigKey: deriveSiteKey(MASTER, QR_KEY_PREFIX, "b1") })).status, 401);
  const syncRaw = JSON.stringify({ branchId: "b1", items: [] });
  assert.equal((await status("b1", { signed: syncRaw })).status, 401, "syncMenu gövde imzası burada geçmez");
  assert.equal((await status("b1", { signed: menuStatusSignedString("b2") })).status, 401, "başka şubenin imzalı dizgisi");
  assert.equal((await status("b1", { t: NOW / 1000 - 301 })).status, 401);
  assert.equal((await status("b1", { method: "POST" })).status, 405);
  assert.equal((await menuStatusCore(db(), MASTER, "", undefined, NOW)).status, 400);
  assert.equal((await menuStatusCore(db(), "", "b1", signBody(deriveSiteKey("", MENU_KEY_PREFIX, "b1"), menuStatusSignedString("b1"), NOW / 1000), NOW)).status, 401);
  const ok = await status("b1");
  assert.equal(ok.status, 200);
  assert.deepEqual(ok.body.tukendiItemIds, ["1"]);
  assert.equal(ok.body.surum, 1);
  assert.equal(typeof ok.body.guncellendiAt, "string");
});

test("menuStatus şube sınırı: her şube yalnızca kendi listesini görür; meta yok → boş/surum 0; şube yok → 404", async () => {
  await sync("b1", [item("1", { wpTukendi: true })]);
  const b2 = await status("b2");
  assert.equal(b2.status, 200);
  assert.deepEqual(b2.body.tukendiItemIds, []);
  assert.equal(b2.body.surum, 0);
  assert.equal((await status("yok")).status, 404);
});

test("menuStatus surum: setItemSoldOut değişimi yanıtta görünür", async () => {
  await sync("b1", [item("1"), item("2")]);
  const a = await status("b1");
  await soldOut("m1", "2", true);
  const b = await status("b1");
  assert.equal(b.body.surum, (a.body.surum as number) + 1);
  assert.deepEqual(b.body.tukendiItemIds, ["2"]);
});

test("menuStatus TEK okuma (meta varken); meta yokken en çok 2; sorgu/transaction yok", async () => {
  await sync("b1", [item("1", { wpTukendi: true })]);
  const counting = () => {
    let reads = 0;
    const deny = () => { throw new Error("menuStatus sorgu/transaction kullanmamalı"); };
    const wrapDoc = (d: FirebaseFirestore.DocumentReference): unknown => ({
      get: async () => { reads++; return d.get(); }, collection: (n: string) => wrapCol(d.collection(n)),
    });
    const wrapCol = (c: FirebaseFirestore.CollectionReference): unknown => ({
      doc: (id: string) => wrapDoc(c.doc(id)), get: deny, where: deny,
    });
    return { db: { collection: (n: string) => wrapCol(db().collection(n)), runTransaction: deny, getAll: deny } as unknown as Firestore, reads: () => reads };
  };
  const c1 = counting();
  assert.equal((await status("b1", { dbo: c1.db })).status, 200);
  assert.equal(c1.reads(), 1);
  const c2 = counting();
  assert.equal((await status("b2", { dbo: c2.db })).status, 200);
  assert.equal(c2.reads(), 2);
  const c3 = counting();
  await status("b1", { dbo: c3.db, sigKey: key("b2") });
  assert.equal(c3.reads(), 0, "imza hatasında okuma yok");
});

test("menuStatus oran sınırı: şube başına bellek içi; aşımda 429 ve OKUMA YOK; şubeler bağımsız; pencere sıfırlanır", async () => {
  const lim = new MemoryRateLimiter(3, 60_000);
  for (let i = 0; i < 3; i++) assert.equal((await status("b1", { limiter: lim })).status, 200);
  assert.equal((await status("b1", { limiter: lim })).status, 429);
  assert.equal((await status("b2", { limiter: lim })).status, 200);
  assert.equal(lim.take("b1", NOW + 60_000), true, "pencere sonunda sıfırlanır");
  assert.equal((await db().collection("rate_limits").get()).size, 0, "Firestore'a sayaç yazılmaz");
});
