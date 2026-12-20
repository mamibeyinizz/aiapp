// F5c: syncMenu porsiyon/ekstra/wpTukendi + meta/menuStatus + setItemSoldOut sürümü + menuStatus (GET, tek okuma) — EMÜLATÖR.
import { test, beforeEach, before } from "node:test";
import assert from "node:assert/strict";
import { getAuth } from "firebase-admin/auth";
import { getFirestore, type Firestore } from "firebase-admin/firestore";
import {
  syncMenuCore, signBody, setItemSoldOutCore, menuStatusCore, menuStatusRef, menuStatusSignedString, MemoryRateLimiter,
} from "../src/menu";
import { SiteEpochCache, EPOCH_CACHE_TTL_MS, EPOCH_REFRESH_MIN_MS } from "../src/siteAuth";
import { Timestamp } from "firebase-admin/firestore";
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
type StatusOpts = {
  sigKey?: string; signed?: string; t?: number; method?: string; limiter?: MemoryRateLimiter; dbo?: Firestore;
  cache?: SiteEpochCache; now?: number; header?: string; ip?: string; ipLimiter?: MemoryRateLimiter;
};
const status = (branchId: string, o: StatusOpts = {}) => {
  const now = o.now ?? NOW;
  const h = o.header ?? signBody(o.sigKey ?? key(branchId), o.signed ?? menuStatusSignedString(branchId), o.t ?? Math.floor(now / 1000));
  return menuStatusCore(o.dbo ?? db(), MASTER, branchId, h, now, o.method ?? "GET", o.limiter ?? new MemoryRateLimiter(), {
    epochCache: o.cache ?? new SiteEpochCache(), ip: o.ip, ipLimiter: o.ipLimiter,
  });
};
const keyE = (b: string, e: number) => deriveSiteKey(MASTER, MENU_KEY_PREFIX, b, e);
/** Okuma sayan sarmalayıcı: yalnız doc().get() sayılır; sorgu/transaction/getAll hata fırlatır. */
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

// B2: menü uçları keyEpoch'u uygular. Dönem şube belgesindedir → önbellek ISKASINDA imza doğrulamadan önce şube belgesi
// okunur (eskiden imza hatasında 0 okuma idi; artık ıskada 1). İsabette okuma yok. Meta yokken eskiden yapılan ikinci
// (şube varlığı) okuması bu okumayla birleşti: varlık önbellekten gelir.
test("menuStatus okuma sayısı (B2, keyEpoch önbelleği): ıska meta var → 2, isabet → 1; meta yok → ıska 2 / isabet 1; sorgu/transaction yok", async () => {
  await sync("b1", [item("1", { wpTukendi: true })]);
  const cache = new SiteEpochCache();
  const c1 = counting();
  assert.equal((await status("b1", { dbo: c1.db, cache })).status, 200);
  assert.equal(c1.reads(), 2, "ıska: şube (dönem) + meta");
  const c1b = counting();
  assert.equal((await status("b1", { dbo: c1b.db, cache })).status, 200);
  assert.equal(c1b.reads(), 1, "isabet: yalnız meta (eski 'tek okuma' ile aynı)");
  const c2 = counting();
  assert.equal((await status("b2", { dbo: c2.db, cache })).status, 200);
  assert.equal(c2.reads(), 2, "meta yok + ıska: şube + meta (eskiden de 2)");
  const c2b = counting();
  assert.equal((await status("b2", { dbo: c2b.db, cache })).status, 200);
  assert.equal(c2b.reads(), 1, "meta yok + isabet: şube varlığı önbellekten (eskiden 2)");
  const c3 = counting();
  assert.equal((await status("b1", { dbo: c3.db, cache, sigKey: key("b2") })).status, 401);
  assert.equal(c3.reads(), 0, "isabette (taze kayıt) imza hatası → okuma yok");
  const c4 = counting();
  assert.equal((await status("b1", { dbo: c4.db, sigKey: key("b2") })).status, 401);
  assert.equal(c4.reads(), 1, "ıskada imza hatası → yalnız şube okuması (dönem bilinmeden doğrulanamaz)");
  const c5 = counting();
  assert.equal((await status("b1", { dbo: c5.db, header: "t=1,v1=zz" })).status, 401);
  assert.equal((await status("b1", { dbo: c5.db, t: NOW / 1000 - 3600 })).status, 401);
  assert.equal(c5.reads(), 0, "biçim/zaman hatası her okumadan önce");
});

test("menuStatus IP sınırı okumadan ÖNCE: aşımda 429 ve okuma yok", async () => {
  const ipl = new MemoryRateLimiter(2, 60_000);
  const c = counting();
  for (let i = 0; i < 2; i++) await status("b1", { dbo: c.db, ip: "1.2.3.4", ipLimiter: ipl });
  const before = c.reads();
  assert.equal((await status("b1", { dbo: c.db, ip: "1.2.3.4", ipLimiter: ipl })).status, 429);
  assert.equal(c.reads(), before);
  assert.equal((await status("b1", { dbo: c.db, ip: "5.6.7.8", ipLimiter: ipl })).status, 200, "IP'ler bağımsız");
});

test("menuStatus keyEpoch: epoch 0 şube eskisi gibi; epoch 1 → yalnız e1 anahtarı; 24 sa geçişte e0 da; süre bitince e0 red", async () => {
  assert.equal((await status("b1")).status, 200, "epoch 0: eski (sonek yok) anahtar");
  await db().collection("branches").doc("b2").update({ keyEpoch: 1 });
  assert.equal((await status("b2", { sigKey: keyE("b2", 1) })).status, 200);
  assert.equal((await status("b2")).status, 401, "döndürülmüş e0 reddedilir");
  await db().collection("branches").doc("b2").update({ keyEpochOncekiBitis: Timestamp.fromMillis(NOW + 1000) });
  assert.equal((await status("b2")).status, 200, "geçiş penceresinde e0");
  assert.equal((await status("b2", { sigKey: keyE("b2", 1) })).status, 200);
  assert.equal((await status("b2", { now: NOW + 2000 })).status, 401, "pencere bitti");
  await db().collection("branches").doc("b2").update({ keyEpoch: "bozuk" });
  assert.equal((await status("b2", { sigKey: keyE("b2", 1) })).status, 500, "bozuk keyEpoch sessizce 0 sayılmaz");
});

test("menuStatus önbellek: hemen döndürmede eski dönem ≤60 sn kabul (bilinen sınır); yeni anahtar tazelemeyle ≥10 sn sonra; TTL sonunda eski red", async () => {
  const cache = new SiteEpochCache();
  assert.equal((await status("b1", { cache })).status, 200);
  await db().collection("branches").doc("b1").update({ keyEpoch: 1 }); // hemen kopar
  assert.equal((await status("b1", { cache, now: NOW + 5_000 })).status, 200, "önbellek: eski e0 hâlâ kabul (≤60 sn)");
  assert.equal((await status("b1", { cache, now: NOW + 5_000, sigKey: keyE("b1", 1) })).status, 401, "kayıt <10 sn: tazeleme yok");
  const c = counting();
  assert.equal((await status("b1", { cache, dbo: c.db, now: NOW + EPOCH_REFRESH_MIN_MS, sigKey: keyE("b1", 1) })).status, 200, "tutmazsa tazelenir");
  assert.equal(c.reads(), 2, "tazeleme okuması + meta");
  assert.equal((await status("b1", { cache, now: NOW + EPOCH_REFRESH_MIN_MS + 1 })).status, 401, "tazelendikten sonra e0 red");
  const cache2 = new SiteEpochCache();
  await db().collection("branches").doc("b2").update({ keyEpoch: 0 });
  assert.equal((await status("b2", { cache: cache2 })).status, 200);
  await db().collection("branches").doc("b2").update({ keyEpoch: 1 });
  assert.equal((await status("b2", { cache: cache2, now: NOW + EPOCH_CACHE_TTL_MS - 1 })).status, 200, "TTL içinde eski kabul");
  assert.equal((await status("b2", { cache: cache2, now: NOW + EPOCH_CACHE_TTL_MS })).status, 401, "TTL bitti → yeniden okunur, e0 red");
});

test("syncMenu keyEpoch + önbellek + IP sınırı: e1 şubesi yalnız e1 anahtarıyla; IP aşımında 429", async () => {
  await db().collection("branches").doc("b2").update({ keyEpoch: 1 });
  const raw = JSON.stringify({ branchId: "b2", items: [item("9")] });
  const cache = new SiteEpochCache();
  const r0 = await syncMenuCore(db(), MASTER, raw, signBody(key("b2"), raw, NOW / 1000), NOW, "POST", { epochCache: cache });
  assert.equal(r0.status, 401);
  const r1 = await syncMenuCore(db(), MASTER, raw, signBody(keyE("b2", 1), raw, NOW / 1000), NOW, "POST", { epochCache: cache });
  assert.equal(r1.status, 200, JSON.stringify(r1.body));
  const ipl = new MemoryRateLimiter(1, 60_000);
  await syncMenuCore(db(), MASTER, raw, signBody(keyE("b2", 1), raw, NOW / 1000), NOW, "POST", { epochCache: cache, ip: "9.9.9.9", ipLimiter: ipl });
  const r2 = await syncMenuCore(db(), MASTER, raw, signBody(keyE("b2", 1), raw, NOW / 1000), NOW, "POST", { epochCache: cache, ip: "9.9.9.9", ipLimiter: ipl });
  assert.equal(r2.status, 429);
});

test("menuStatus oran sınırı: şube başına bellek içi; aşımda 429 ve OKUMA YOK; şubeler bağımsız; pencere sıfırlanır", async () => {
  const lim = new MemoryRateLimiter(3, 60_000);
  for (let i = 0; i < 3; i++) assert.equal((await status("b1", { limiter: lim })).status, 200);
  assert.equal((await status("b1", { limiter: lim })).status, 429);
  assert.equal((await status("b2", { limiter: lim })).status, 200);
  assert.equal(lim.take("b1", NOW + 60_000), true, "pencere sonunda sıfırlanır");
  assert.equal((await db().collection("rate_limits").get()).size, 0, "Firestore'a sayaç yazılmaz");
});
