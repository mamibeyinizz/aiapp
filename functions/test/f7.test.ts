// F6 (istasyondan tükendi) + F7 (tableBill, closeTable, temizlik) + masalar:[] koruması — Firestore EMÜLATÖRÜ.
import { test, beforeEach, before } from "node:test";
import assert from "node:assert/strict";
import { getAuth } from "firebase-admin/auth";
import { getFirestore, Timestamp } from "firebase-admin/firestore";
import { syncMenuCore, signBody, setItemSoldOutCore } from "../src/menu";
import { createOrderCore } from "../src/order";
import { createQrOrderCore, onCallUpdatedCore } from "../src/qrOrder";
import { tableBillCore, closeTableCore, cleanupOrdersCore, allocatePayments, type Bill } from "../src/bill";
import { deriveSiteKey, MENU_KEY_PREFIX, QR_KEY_PREFIX } from "../src/siteKey";
import type { Deps } from "../src/staffUser";
import { initEmulatorApp, clearEmulators, rejects } from "./helpers";

before(initEmulatorApp);
const db = () => getFirestore();
const deps = (): Deps => ({ auth: getAuth(), db: db() });
const MASTER = "f7-ana-sir";
const NOW = 1_800_000_000_000;
const H = 3600_000;

beforeEach(async () => {
  await clearEmulators();
  const d = db();
  const users: Record<string, Record<string, unknown>> = {
    g1: { rol: "garson", branchId: "b1", ad: "Garson 1" }, g2: { rol: "garson", branchId: "b1", ad: "Garson 2" },
    m1: { rol: "mudur", branchId: "b1", ad: "Müdür" }, admin: { rol: "admin", ad: "Admin" },
    k1: { rol: "mutfak", branchId: "b1", ad: "Mutfak" }, bar1: { rol: "bar", branchId: "b1", ad: "Bar" },
    k2: { rol: "mutfak", branchId: "b2", ad: "Mutfak 2" }, komi1: { rol: "komi", branchId: "b1", ad: "Komi" },
    gx: { rol: "garson", branchId: "b2", ad: "Başka" },
  };
  for (const [id, u] of Object.entries(users)) await d.collection("users").doc(id).set(u);
  for (const b of ["b1", "b2"]) {
    await d.collection("branches").doc(b).set({ ad: b, siparisAkisi: "uygulama" });
    const menu = d.collection("branches").doc(b).collection("menu");
    await menu.doc("kofte").set({ ad: "Köfte", fiyatKurus: 30000, istasyon: "mutfak", kategori: "Ana", aktif: true });
    await menu.doc("cay").set({ ad: "Çay", fiyatKurus: 2000, istasyon: "bar", kategori: "İçecek", aktif: true });
    await menu.doc("lahmacun").set({ ad: "Lahmacun", fiyatKurus: 10000, istasyon: "mutfak", kategori: "Ana", aktif: true,
      porsiyonlar: [{ id: "Normal", ad: "Normal", fiyatKurus: 10000 }, { id: "Duble", ad: "Duble", fiyatKurus: 16000 }],
      ekstralar: [{ id: "Peynir", ad: "Peynir", fiyatKurus: 2500 }], ekstraMaks: 1 });
  }
  await d.collection("tables").doc("b1__bahce-6").set({ branchId: "b1", masaNo: "bahce-6", ad: "Bahçe 6", aktif: true, kaynak: "wp" });
  await d.collection("tables").doc("b1__7").set({ branchId: "b1", masaNo: "7", ad: "Masa 7", aktif: true, kaynak: "wp" });
  await d.collection("tables").doc("b2__1").set({ branchId: "b2", masaNo: "1", ad: "1", aktif: true, kaynak: "wp" });
});

let seq = 0;
const T = "b1__bahce-6";
const order = (uid: string, items: unknown[], tableId = T, branchId = "b1") =>
  createOrderCore(deps(), uid, { orderId: `ord_f7_${++seq}_x`, branchId, tableId, items });
const bill = (uid = "g1", tableId = T, branchId?: string) => tableBillCore(deps(), uid, { tableId, ...(branchId ? { branchId } : {}) });
const close = (uid: string, b: Bill, o: Record<string, unknown> = {}) => closeTableCore(deps(), uid, {
  tableId: b.tableId, closeId: `close_${++seq}_abc`, hesapOzeti: b.hesapOzeti, odemeler: [{ yontem: "nakit", tutarKurus: b.toplamKurus }], ...o,
});
const tk = (id: string) => db().collection("tickets").doc(id);

// ───────── 0) masalar: [] koruması ─────────
const sync = (body: Record<string, unknown>) => {
  const raw = JSON.stringify({ branchId: "b1", items: [{ id: "kofte", ad: "Köfte", fiyatKurus: 30000, istasyon: "mutfak", kategori: "Ana" }], ...body });
  return syncMenuCore(db(), MASTER, raw, signBody(deriveSiteKey(MASTER, MENU_KEY_PREFIX, "b1"), raw, NOW / 1000), NOW);
};
test("masalar: [] + aktif WP masası + onay yok → masa eşitlemesi atlanır, ürünler işlenir; onayla pasifleşir; aktif WP masası yoksa onaysız geçer", async () => {
  const r = await sync({ masalar: [] });
  assert.equal(r.status, 200);
  assert.deepEqual(r.body.masalar, { atlandi: "bos-liste-onaysiz" });
  assert.equal((await db().collection("tables").doc(T).get()).data()!.aktif, true);
  assert.equal((await db().collection("branches").doc("b1").collection("menu").doc("cay").get()).data()!.aktif, false, "ürün eşitlemesi yapıldı");
  const ok = await sync({ masalar: [], masalarBosOnay: true });
  assert.equal((ok.body.masalar as Record<string, number>).pasiflesen, 2);
  assert.equal((await db().collection("tables").doc(T).get()).data()!.aktif, false);
  const again = await sync({ masalar: [] });
  assert.equal((again.body.masalar as Record<string, unknown>).atlandi, undefined, "aktif WP masası kalmadı: koruma devrede değil");
  assert.equal((again.body.masalar as Record<string, number>).degismeyen, 2);
});

// ───────── F6 ─────────
test("F6: mutfak kendi istasyonunun ürününü tükendi yapar (tukendiUid); bar mutfak ürününe, başka şubeye, komi/garson red", async () => {
  const r = await setItemSoldOutCore(deps(), "k1", { itemId: "kofte", tukendi: true });
  assert.equal(r.success, true);
  const d = (await db().collection("branches").doc("b1").collection("menu").doc("kofte").get()).data()!;
  assert.equal(d.tukendi, true); assert.equal(d.tukendiUid, "k1");
  await setItemSoldOutCore(deps(), "bar1", { itemId: "cay", tukendi: true });
  await rejects(setItemSoldOutCore(deps(), "bar1", { itemId: "kofte", tukendi: false }), "permission-denied", /istasyon/);
  await rejects(setItemSoldOutCore(deps(), "k1", { itemId: "cay", tukendi: true }), "permission-denied", /istasyon/);
  await rejects(setItemSoldOutCore(deps(), "k1", { branchId: "b2", itemId: "kofte", tukendi: true }), "permission-denied");
  await rejects(setItemSoldOutCore(deps(), "komi1", { itemId: "kofte", tukendi: true }), "permission-denied");
  await rejects(setItemSoldOutCore(deps(), "g1", { itemId: "kofte", tukendi: true }), "permission-denied");
  assert.equal((await db().collection("branches").doc("b1").collection("menu").doc("kofte").get()).data()!.tukendi, true, "red alanlar değiştirmedi");
  assert.equal((await db().collection("branches").doc("b2").collection("menu").doc("kofte").get()).data()!.tukendi, undefined);
});

// ───────── createOrder kalemler ─────────
test("createOrder: siparişe kalemler (istasyon, porsiyon/ekstra) ve acikKaldi:false yazılır", async () => {
  const r = await order("g1", [{ itemId: "lahmacun", adet: 2, porsiyonId: "Duble", ekstraIdler: ["Peynir"] }, { itemId: "cay", adet: 1 }]);
  const o = (await db().collection("orders").doc(r.orderId).get()).data()!;
  assert.equal(o.acikKaldi, false);
  assert.equal(o.kalemler.length, 2);
  assert.equal(o.kalemler[0].istasyon, "mutfak"); assert.equal(o.kalemler[0].porsiyonAd, "Duble");
  assert.deepEqual(o.kalemler[0].ekstraAdlar, ["Peynir"]); assert.equal(o.kalemler[0].fiyatKurus, 18500);
});

// ───────── tableBill ─────────
test("tableBill: iptal fişi toplamdan düşer; teslim edilmemiş fiş uyarısı; garson siparişi kampanya notu; başka şube/komi red", async () => {
  const a = await order("g1", [{ itemId: "kofte", adet: 2 }, { itemId: "cay", adet: 3 }]);
  const b = await order("m1", [{ itemId: "kofte", adet: 1 }]);
  await tk(`${a.orderId}_mutfak`).update({ durum: "teslim" });
  await tk(`${a.orderId}_bar`).update({ durum: "iptal" });
  const r = await bill();
  assert.equal(r.masaAd, "Bahçe 6");
  assert.equal(r.siparisler.length, 2);
  assert.equal(r.siparisler[0].toplamKurus, 60000, "çaylar (iptal bar fişi) düştü");
  assert.ok(r.siparisler[0].kalemler.find((k) => k.ad === "Çay")!.iptal);
  assert.deepEqual(r.siparisler[0].iptalFisler, [`${a.orderId}_bar`]);
  assert.equal(r.toplamKurus, 90000);
  assert.equal(r.siparisler[0].kampanyaUygulanmadi, true);
  assert.deepEqual(r.uyarilar, [{ tip: "teslim-edilmedi", orderId: b.orderId, fisId: `${b.orderId}_mutfak`, istasyon: "mutfak", durum: "yeni" }]);
  assert.equal((await bill("admin", T, "b1")).hesapOzeti, r.hesapOzeti);
  await rejects(bill("gx", T, "b1"), "permission-denied");
  await rejects(bill("gx", T), "not-found", /Masa/);
  await rejects(bill("komi1"), "permission-denied");
  await rejects(bill("k1"), "permission-denied");
});

test("tableBill: QR siparişi WP fiyatı + fiyatFarkUyari; onay bekleyen QR uyarısı; F7 öncesi kalemsiz sipariş fişlerden okunur", async () => {
  const qr = (wp: string, call: string, price: number) => {
    const p = { branchId: "b1", masaNo: "bahce-6", wpOrderId: wp, callId: call, items: [{ itemId: "kofte", adet: 1, birimFiyatKurus: price }] };
    const raw = JSON.stringify(p);
    return createQrOrderCore(db(), MASTER, raw, signBody(deriveSiteKey(MASTER, QR_KEY_PREFIX, "b1"), raw, NOW / 1000), NOW);
  };
  assert.equal((await qr("w1", "c1", 50000)).status, 200);
  const bek = { tip: "siparis", durum: "bekliyor", branchId: "b1" };
  assert.equal(await onCallUpdatedCore(db(), "c1", bek, { ...bek, durum: "onaylandi", onaylayanUid: "g1", onaylayanAd: "G" }), "fis-olustu");
  const qo = (await db().collection("orders").doc("qr_b1_w1").get()).data()!;
  assert.equal(qo.acikKaldi, false);
  await tk("qr_b1_w1_mutfak").update({ durum: "teslim" });
  assert.equal((await qr("w2", "c2", 30000)).status, 200);                                     // onay bekliyor
  // kalemsiz eski sipariş
  const old = await order("g1", [{ itemId: "cay", adet: 2 }]);
  await db().collection("orders").doc(old.orderId).update({ kalemler: (await import("firebase-admin/firestore")).FieldValue.delete() });
  await tk(`${old.orderId}_bar`).update({ durum: "teslim" });
  const r = await bill();
  const q = r.siparisler.find((o) => o.orderId === "qr_b1_w1")!;
  assert.equal(q.toplamKurus, 50000); assert.equal(q.fiyatFarkUyari, true); assert.equal(q.kampanyaUygulanmadi, false);
  assert.equal(r.siparisler.find((o) => o.orderId === old.orderId)!.toplamKurus, 4000);
  assert.deepEqual(r.uyarilar, [{ tip: "onay-bekleyen-qr", orderId: "qr_b1_w2" }]);
});

// ───────── closeTable ─────────
test("closeTable: uyarı varsa onay-gerekli (yazma yok); force kapatır, açık fiş olduğu gibi kalır; gün sonu alanları; table_closes", async () => {
  const a = await order("g1", [{ itemId: "kofte", adet: 1 }, { itemId: "cay", adet: 2 }]);
  await tk(`${a.orderId}_bar`).update({ durum: "teslim" });
  const b0 = await bill();
  const first = await close("g1", b0);
  assert.equal(first.ok, false);
  assert.equal(first.ok === false && first.kod, "onay-gerekli");
  assert.equal((await db().collection("orders").doc(a.orderId).get()).data()!.durum, "acik");
  const done = await close("g1", b0, { force: true, odemeler: [{ yontem: "kart", tutarKurus: 34000 }] });
  assert.equal(done.ok, true);
  const o = (await db().collection("orders").doc(a.orderId).get()).data()!;
  assert.equal(o.durum, "kapandi"); assert.ok(o.odendiAt); assert.equal(o.odemeAlanUid, "g1"); assert.equal(o.odemeAlanAd, "Garson 1");
  assert.deepEqual(o.odemeler, [{ yontem: "kart", tutarKurus: 34000 }]); assert.equal(o.toplamKurus, 34000);
  assert.equal(o.odemeYontemi, undefined, "tek alan yazılmaz");
  assert.deepEqual(o.acikFislerleKapandi, [`${a.orderId}_mutfak`]);
  assert.equal(o.kapanisId, done.ok && done.kapanisId);
  assert.equal((await tk(`${a.orderId}_mutfak`).get()).data()!.durum, "yeni", "açık fiş olduğu gibi kaldı");
  const c = (await db().collection("table_closes").doc(done.ok ? done.kapanisId : "").get()).data()!;
  assert.equal(c.toplamKurus, 34000); assert.equal(c.force, true); assert.deepEqual(c.siparisIdler, [a.orderId]);
  assert.equal(c.kapatanUid, "g1");
  await rejects(bill().then((x) => close("g1", x)), "failed-precondition", /açık sipariş yok/);
});

test("closeTable: özet farklı → hesap-degisti (yazma yok); Σ ödeme ≠ toplam → invalid-argument; bölünmüş ödeme dağıtımı", async () => {
  const a = await order("g1", [{ itemId: "cay", adet: 1 }]);
  await tk(`${a.orderId}_bar`).update({ durum: "teslim" });
  const b0 = await bill();
  const b = await order("g1", [{ itemId: "cay", adet: 2 }]);                                  // ekran açıkken yeni sipariş
  await tk(`${b.orderId}_bar`).update({ durum: "teslim" });
  const r = await close("g1", b0);
  assert.equal(r.ok === false && r.kod, "hesap-degisti");
  assert.equal(r.ok === false && r.kod === "hesap-degisti" && r.hesap.toplamKurus, 6000);
  assert.equal((await db().collection("orders").doc(a.orderId).get()).data()!.durum, "acik");
  const b1 = await bill();
  await rejects(close("g1", b1, { odemeler: [{ yontem: "nakit", tutarKurus: 5000 }] }), "invalid-argument", /uyuşmuyor/);
  await rejects(close("g1", b1, { odemeler: [{ yontem: "cek", tutarKurus: 6000 }] }), "invalid-argument");
  await rejects(close("g1", b1, { odemeler: [] }), "invalid-argument");
  const ok = await close("g1", b1, { odemeler: [{ yontem: "nakit", tutarKurus: 2500 }, { yontem: "kart", tutarKurus: 3500 }] });
  assert.equal(ok.ok, true);
  assert.deepEqual((await db().collection("orders").doc(a.orderId).get()).data()!.odemeler, [{ yontem: "nakit", tutarKurus: 2000 }]);
  assert.deepEqual((await db().collection("orders").doc(b.orderId).get()).data()!.odemeler,
    [{ yontem: "nakit", tutarKurus: 500 }, { yontem: "kart", tutarKurus: 3500 }]);
});

test("closeTable: aynı closeId tekrarı aynı sonuç (tek yazım); başka kişi aynı closeId → already-exists; başka şube/komi red", async () => {
  const a = await order("g1", [{ itemId: "cay", adet: 1 }]);
  await tk(`${a.orderId}_bar`).update({ durum: "teslim" });
  const b0 = await bill();
  const input = { tableId: T, closeId: "close_sabit_123", hesapOzeti: b0.hesapOzeti, odemeler: [{ yontem: "nakit", tutarKurus: 2000 }] };
  const [x, y] = await Promise.all([closeTableCore(deps(), "g1", input), closeTableCore(deps(), "g1", input)]);
  assert.equal(x.ok && y.ok, true);
  assert.equal([x, y].filter((z) => z.ok && z.tekrar).length, 1, "biri yeni, biri tekrar");
  assert.equal((await db().collection("table_closes").get()).size, 1);
  await rejects(closeTableCore(deps(), "g2", input), "already-exists");
  await rejects(closeTableCore(deps(), "gx", { ...input, branchId: "b1", closeId: "close_baska_1" }), "permission-denied");
  await rejects(closeTableCore(deps(), "komi1", { ...input, closeId: "close_komi_11" }), "permission-denied");
  await rejects(closeTableCore(deps(), "g1", { ...input, closeId: "kisa" }), "invalid-argument");
});

test("closeTable: masadaki bekleyen hesap çağrısı onaylanır (kapatan); başka masa/başka durum/başka tip dokunulmaz", async () => {
  const a = await order("m1", [{ itemId: "cay", adet: 1 }]);
  await tk(`${a.orderId}_bar`).update({ durum: "teslim" });
  const calls = db().collection("calls");
  await calls.doc("h1").set({ branchId: "b1", tip: "hesap", durum: "bekliyor", masaNo: "bahce-6" });
  await calls.doc("h2").set({ branchId: "b1", tip: "hesap", durum: "bekliyor", masaNo: "7" });
  await calls.doc("h3").set({ branchId: "b1", tip: "hesap", durum: "iptal", masaNo: "bahce-6" });
  await calls.doc("h4").set({ branchId: "b1", tip: "garson", durum: "bekliyor", masaNo: "bahce-6" });
  await calls.doc("h5").set({ branchId: "b2", tip: "hesap", durum: "bekliyor", masaNo: "bahce-6" });
  const r = await close("m1", await bill("m1"));
  assert.equal(r.ok && r.onaylananHesapCagrilari, 1);
  const h1 = (await calls.doc("h1").get()).data()!;
  assert.equal(h1.durum, "onaylandi"); assert.equal(h1.onaylayanUid, "m1"); assert.equal(h1.onaylayanAd, "Müdür"); assert.ok(h1.onaylandiAt);
  for (const [id, durum] of [["h2", "bekliyor"], ["h3", "iptal"], ["h4", "bekliyor"], ["h5", "bekliyor"]]) {
    assert.equal((await calls.doc(id).get()).data()!.durum, durum, id);
  }
});

test("allocatePayments: tek ödeme sipariş toplamlarına bölünür; sıfır toplamlı sipariş boş liste", () => {
  assert.deepEqual(allocatePayments([{ yontem: "nakit", tutarKurus: 300 }], [100, 0, 200]),
    [[{ yontem: "nakit", tutarKurus: 100 }], [], [{ yontem: "nakit", tutarKurus: 200 }]]);
});

// ───────── temizlik ─────────
test("cleanupOrders: 12 sa onay_bekliyor → zaman_asimi, bekleyen çağrı iptal, başka durumdaki çağrıya dokunulmaz; 24 sa açık → acikKaldi", async () => {
  const o = db().collection("orders"), c = db().collection("calls");
  const at = (ms: number) => Timestamp.fromMillis(NOW - ms);
  await o.doc("p1").set({ branchId: "b1", durum: "onay_bekliyor", kaynak: "qr", callId: "cp1", createdAt: at(13 * H) });
  await o.doc("p2").set({ branchId: "b1", durum: "onay_bekliyor", kaynak: "qr", callId: "cp2", createdAt: at(13 * H) });
  await o.doc("p3").set({ branchId: "b1", durum: "onay_bekliyor", kaynak: "qr", callId: "cp3", createdAt: at(11 * H) });
  await c.doc("cp1").set({ branchId: "b1", tip: "siparis", durum: "bekliyor" });
  await c.doc("cp2").set({ branchId: "b1", tip: "siparis", durum: "hazirlaniyor" });
  await c.doc("cp3").set({ branchId: "b1", tip: "siparis", durum: "bekliyor" });
  await o.doc("a1").set({ branchId: "b1", durum: "acik", acikKaldi: false, createdAt: at(25 * H) });
  await o.doc("a2").set({ branchId: "b1", durum: "acik", acikKaldi: false, createdAt: at(23 * H) });
  await o.doc("a3").set({ branchId: "b1", durum: "acik", acikKaldi: true, createdAt: at(30 * H) });
  await o.doc("k1").set({ branchId: "b1", durum: "kapandi", acikKaldi: false, createdAt: at(30 * H) });
  const r = await cleanupOrdersCore(db(), NOW);
  assert.deepEqual(r, { zamanAsimi: 2, cagriIptal: 1, acikKaldi: 1 });
  assert.equal((await o.doc("p1").get()).data()!.durum, "zaman_asimi");
  assert.ok((await o.doc("p1").get()).data()!.zamanAsimiAt);
  const cp1 = (await c.doc("cp1").get()).data()!;
  assert.equal(cp1.durum, "iptal"); assert.equal(cp1.iptalNedeni, "zaman aşımı"); assert.ok(cp1.iptalAt);
  assert.equal((await c.doc("cp2").get()).data()!.durum, "hazirlaniyor");
  assert.equal((await o.doc("p3").get()).data()!.durum, "onay_bekliyor");
  assert.equal((await c.doc("cp3").get()).data()!.durum, "bekliyor");
  assert.equal((await o.doc("a1").get()).data()!.acikKaldi, true);
  assert.equal((await o.doc("a1").get()).data()!.durum, "acik", "kapatılmaz");
  assert.equal((await o.doc("a2").get()).data()!.acikKaldi, false);
  // zaman aşımından sonra geç gelen onay hiçbir şey yapmaz
  const bek = { tip: "siparis", durum: "bekliyor", branchId: "b1" };
  assert.equal(await onCallUpdatedCore(db(), "cp1", bek, { ...bek, durum: "onaylandi", onaylayanUid: "g1" }), "islem-yok");
  assert.deepEqual(await cleanupOrdersCore(db(), NOW), { zamanAsimi: 0, cagriIptal: 0, acikKaldi: 0 }, "ikinci çalışma boş");
});
