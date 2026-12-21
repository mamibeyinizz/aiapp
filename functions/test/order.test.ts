// createOrder — Firestore + Auth EMÜLATÖRÜ (demo-qrservis).
import { test, beforeEach, before } from "node:test";
import assert from "node:assert/strict";
import { getAuth } from "firebase-admin/auth";
import { getFirestore, Timestamp } from "firebase-admin/firestore";
import { createOrderCore, orderRateKey, ORDER_RATE, type CreateOrderInput } from "../src/order";
import type { Deps } from "../src/staffUser";
import { initEmulatorApp, clearEmulators, rejects } from "./helpers";

before(initEmulatorApp);
const db = () => getFirestore();
const deps = (extra: Partial<Deps> = {}): Deps => ({ auth: getAuth(), db: db(), ...extra });

beforeEach(async () => {
  await clearEmulators();
  const d = db();
  const users: Record<string, Record<string, unknown>> = {
    admin: { rol: "admin", ad: "Yönetici" },
    m1: { rol: "mudur", branchId: "b1", ad: "Müdür 1" },
    g1: { rol: "garson", branchId: "b1", ad: "Garson 1" },
    g2: { rol: "garson", branchId: "b2", ad: "Garson 2" },
    gPasif: { rol: "garson", branchId: "b1", ad: "P", aktif: false },
    gSubesiz: { rol: "garson", ad: "S" },
    k1: { rol: "mutfak", branchId: "b1", ad: "Mutfak" },
    komi1: { rol: "komi", branchId: "b1", ad: "Komi" },
  };
  for (const [uid, u] of Object.entries(users)) await d.collection("users").doc(uid).set(u);
  for (const b of ["b1", "b2"]) {
    await d.collection("branches").doc(b).set({ ad: b });
    const menu = d.collection("branches").doc(b).collection("menu");
    await menu.doc("kofte").set({ ad: "Köfte", fiyatKurus: 32000, istasyon: "mutfak", kategori: "Ana", aktif: true, sira: 1 });
    await menu.doc("corba").set({ ad: "Çorba", fiyatKurus: 12050, istasyon: "mutfak", kategori: "Çorba", aktif: true, sira: 1 });
    await menu.doc("cay").set({ ad: "Çay", fiyatKurus: 3000, istasyon: "bar", kategori: "Sıcak", aktif: true, sira: 1 });
    await menu.doc("bitti").set({ ad: "Sufle", fiyatKurus: 15000, istasyon: "mutfak", kategori: "Tatlı", aktif: true, tukendi: true });
    await menu.doc("pasif").set({ ad: "Eski Ürün", fiyatKurus: 1000, istasyon: "bar", kategori: "x", aktif: false });
    await menu.doc("bozuk").set({ ad: "Bozuk", fiyatKurus: 12.5, istasyon: "mutfak", kategori: "x", aktif: true });
  }
  await d.collection("tables").doc("t1").set({ branchId: "b1", masaNo: "5" });
  await d.collection("tables").doc("t2").set({ branchId: "b2", masaNo: "9" });
});

let seq = 0;
const input = (o: CreateOrderInput = {}): CreateOrderInput => ({
  orderId: `ord_test_${++seq}`, branchId: "b1", tableId: "t1",
  items: [{ itemId: "kofte", adet: 2, not: "az pişmiş" }, { itemId: "cay", adet: 3 }], ...o,
});

// ───────── yetki ─────────
test("oturumsuz, mutfak, komi, pasif garson reddedilir; şubesiz garson failed-precondition", async () => {
  await rejects(createOrderCore(deps(), undefined, input()), "unauthenticated");
  for (const uid of ["k1", "komi1", "gPasif", "yok"]) await rejects(createOrderCore(deps(), uid, input()), "permission-denied");
  await rejects(createOrderCore(deps(), "gSubesiz", input()), "failed-precondition", /şube atanmamış/);
  assert.equal((await db().collection("orders").get()).size, 0);
});

test("garson ve müdür kendi şubesine, admin her şubeye sipariş verir", async () => {
  assert.equal((await createOrderCore(deps(), "g1", input())).success, true);
  assert.equal((await createOrderCore(deps(), "m1", input({ branchId: undefined }))).success, true);
  const r = await createOrderCore(deps(), "admin", input({ branchId: "b2", tableId: "t2" }));
  assert.equal((await db().collection("orders").doc(r.orderId).get()).data()!.branchId, "b2");
});

test("şube sınırı: garson başka şubeye veya başka şubenin masasına sipariş veremez", async () => {
  await rejects(createOrderCore(deps(), "g1", input({ branchId: "b2" })), "permission-denied");
  await rejects(createOrderCore(deps(), "g1", input({ tableId: "t2" })), "failed-precondition", /Masa bulunamadı/);
  await rejects(createOrderCore(deps(), "g1", input({ tableId: "yok" })), "failed-precondition", /Masa bulunamadı/);
  await rejects(createOrderCore(deps(), "admin", input({ branchId: "" })), "invalid-argument");
});

// ───────── sınırlar ─────────
test("adet 0 / 51 / 1.5, 0 ve 41 kalem, uzun not, geçersiz orderId reddedilir; 1, 50 ve 40 kalem kabul", async () => {
  for (const adet of [0, 51, 1.5, "2", -1]) {
    await rejects(createOrderCore(deps(), "g1", input({ items: [{ itemId: "kofte", adet }] })), "invalid-argument");
  }
  await rejects(createOrderCore(deps(), "g1", input({ items: [] })), "invalid-argument");
  const many = (n: number) => Array.from({ length: n }, () => ({ itemId: "cay", adet: 1 }));
  await rejects(createOrderCore(deps(), "g1", input({ items: many(41) })), "invalid-argument");
  await rejects(createOrderCore(deps(), "g1", input({ items: [{ itemId: "kofte", adet: 1, not: "x".repeat(141) }] })), "invalid-argument");
  for (const orderId of ["kisa", "a/b/cdefgh", "x".repeat(65), 12345678]) {
    await rejects(createOrderCore(deps(), "g1", input({ orderId })), "invalid-argument");
  }
  await createOrderCore(deps(), "g1", input({ items: [{ itemId: "kofte", adet: 1, not: "x".repeat(140) }, { itemId: "cay", adet: 50 }] }));
  const r = await createOrderCore(deps(), "g1", input({ items: many(40) }));
  assert.equal(r.araToplamKurus, 40 * 3000);
});

// ───────── menü ─────────
test("menüde olmayan, pasif, tükendi ve eksik tanımlı kalem failed-precondition; mesajda kalem adı/kimliği", async () => {
  await rejects(createOrderCore(deps(), "g1", input({ items: [{ itemId: "hayalet", adet: 1 }] })), "failed-precondition", /hayalet/);
  await rejects(createOrderCore(deps(), "g1", input({ items: [{ itemId: "pasif", adet: 1 }] })), "failed-precondition", /Eski Ürün/);
  await rejects(createOrderCore(deps(), "g1", input({ items: [{ itemId: "kofte", adet: 1 }, { itemId: "bitti", adet: 1 }] })), "failed-precondition", /Tükendi: Sufle/);
  await rejects(createOrderCore(deps(), "g1", input({ items: [{ itemId: "bozuk", adet: 1 }] })), "failed-precondition", /Bozuk/);
  assert.equal((await db().collection("tickets").get()).size, 0);
});

test("createOrder hatası sorunlu itemId listesini makine-okunur döner (details.unavailableItemIds)", async () => {
  const ids = async (items: Array<{ itemId: string; adet: number }>) => {
    try { await createOrderCore(deps(), "g1", input({ items })); } catch (e) { return (e as { details?: { unavailableItemIds?: string[] } }).details?.unavailableItemIds; }
    return undefined;
  };
  assert.deepEqual(await ids([{ itemId: "kofte", adet: 1 }, { itemId: "bitti", adet: 1 }]), ["bitti"]);
  assert.deepEqual((await ids([{ itemId: "bitti", adet: 1 }, { itemId: "kofte", adet: 1 }, { itemId: "hayalet", adet: 1 }, { itemId: "pasif", adet: 1 }, { itemId: "bozuk", adet: 1 }]))?.sort(),
    ["bitti", "bozuk", "hayalet", "pasif"]);
  // tekrar eden itemId tek kez; birden çok sorun → tek mesajda hepsi
  await rejects(createOrderCore(deps(), "g1", input({ items: [{ itemId: "bitti", adet: 1 }, { itemId: "hayalet", adet: 2 }] })), "failed-precondition", /\(2\).*Tükendi: Sufle.*hayalet/);
  // doğrulama (invalid-argument) hatalarında liste YOK
  try { await createOrderCore(deps(), "g1", input({ items: [{ itemId: "kofte", adet: 0 }] })); assert.fail("beklenmedi"); }
  catch (e) { assert.equal((e as { details?: unknown }).details, undefined); }
  assert.equal((await db().collection("orders").get()).size, 0);
});

test("fiyat/ad/istasyon menüden alınır; istemcinin gönderdiği fiyat ve ad yok sayılır", async () => {
  const r = await createOrderCore(deps(), "g1", input({
    items: [{ itemId: "kofte", adet: 1, fiyatKurus: 1, ad: "Bedava", istasyon: "bar" } as never],
  }));
  const t = (await db().collection("tickets").doc(`${r.orderId}_mutfak`).get()).data()!;
  assert.deepEqual(t.kalemler, [{ itemId: "kofte", ad: "Köfte", adet: 1, fiyatKurus: 32000 }]);
  assert.equal((await db().collection("tickets").doc(`${r.orderId}_bar`).get()).exists, false);
});

// ───────── istasyon ayrımı ─────────
test("kalemler istasyona ayrılır; boş istasyona fiş yazılmaz; sipariş alanları ve toplam kuruş doğru", async () => {
  const r = await createOrderCore(deps(), "g1", input({
    items: [{ itemId: "kofte", adet: 2, not: "az pişmiş" }, { itemId: "cay", adet: 3 }, { itemId: "corba", adet: 1 }],
  }));
  assert.deepEqual(r.fisler.sort(), [`${r.orderId}_bar`, `${r.orderId}_mutfak`]);
  assert.equal(r.araToplamKurus, 2 * 32000 + 3 * 3000 + 12050);
  const o = (await db().collection("orders").doc(r.orderId).get()).data()!;
  assert.equal(o.branchId, "b1"); assert.equal(o.tableId, "t1"); assert.equal(o.masaAd, "5");
  assert.equal(o.kaynak, "garson"); assert.equal(o.durum, "acik"); assert.equal(o.olusturanUid, "g1");
  assert.equal(o.olusturanAd, "Garson 1"); assert.equal(o.araToplamKurus, r.araToplamKurus);
  assert.ok(o.createdAt instanceof Timestamp);
  // KVKK TTL: orders + tickets 365 gün
  const gun = (t: Timestamp) => Math.round((t.toMillis() - Date.now()) / (24 * 60 * 60 * 1000));
  assert.equal(gun(o.expireAt), 365);
  const mutfak = (await db().collection("tickets").doc(`${r.orderId}_mutfak`).get()).data()!;
  assert.equal(mutfak.istasyon, "mutfak"); assert.equal(mutfak.durum, "yeni"); assert.equal(mutfak.masaAd, "5");
  assert.equal(mutfak.olusturanUid, "g1"); assert.equal(mutfak.kalemler.length, 2);
  assert.equal(gun(mutfak.expireAt), 365);
  assert.deepEqual(mutfak.kalemler[0], { itemId: "kofte", ad: "Köfte", adet: 2, fiyatKurus: 32000, not: "az pişmiş" });
  const bar = (await db().collection("tickets").doc(`${r.orderId}_bar`).get()).data()!;
  assert.deepEqual(bar.kalemler, [{ itemId: "cay", ad: "Çay", adet: 3, fiyatKurus: 3000 }]);

  const yalnizBar = await createOrderCore(deps(), "g1", input({ items: [{ itemId: "cay", adet: 1 }] }));
  assert.deepEqual(yalnizBar.fisler, [`${yalnizBar.orderId}_bar`]);
  assert.equal((await db().collection("tickets").doc(`${yalnizBar.orderId}_mutfak`).get()).exists, false);
});

test("audit_logs'a sipariş kaydı yazılmaz", async () => {
  await createOrderCore(deps(), "g1", input());
  assert.equal((await db().collection("audit_logs").get()).size, 0);
});

// ───────── idempotency ─────────
test("aynı orderId + aynı içerik: yeni yazma yok, aynı sonuç (tekrar=true); farklı içerik/kişi: already-exists", async () => {
  const req = input({ orderId: "ord_idem_0001" });
  const a = await createOrderCore(deps(), "g1", req);
  const before = (await db().collection("orders").doc("ord_idem_0001").get()).updateTime!;
  const b = await createOrderCore(deps(), "g1", req);
  assert.equal(a.tekrar, false); assert.equal(b.tekrar, true);
  assert.deepEqual({ ...b, tekrar: false }, a);
  assert.ok((await db().collection("orders").doc("ord_idem_0001").get()).updateTime!.isEqual(before), "belge yeniden yazılmamalı");
  assert.equal((await db().collection("tickets").get()).size, 2);
  await rejects(createOrderCore(deps(), "g1", { ...req, items: [{ itemId: "cay", adet: 9 }] }), "already-exists", /farklı içerik/);
  await rejects(createOrderCore(deps(), "m1", req), "already-exists");
  // tekrar gönderimler oran sınırını tüketmez
  assert.equal((await db().collection("rate_limits").doc(orderRateKey("g1")).get()).data()!.sayac, 1);
});

// ───────── transaction geri alma ─────────
test("transaction geri alma: fiş belgesi önceden varsa hiçbir şey yazılmaz", async () => {
  await db().collection("tickets").doc("ord_rb_00001_bar").set({ durum: "yeni", branchId: "b1", eski: true });
  await assert.rejects(createOrderCore(deps(), "g1", input({ orderId: "ord_rb_00001" })));
  assert.equal((await db().collection("orders").doc("ord_rb_00001").get()).exists, false);
  assert.equal((await db().collection("tickets").doc("ord_rb_00001_mutfak").get()).exists, false);
  assert.deepEqual((await db().collection("tickets").doc("ord_rb_00001_bar").get()).data(), { durum: "yeni", branchId: "b1", eski: true });
});

// ───────── oran sınırı ─────────
test(`oran sınırı: dakikada ${ORDER_RATE.max}; aşılırsa resource-exhausted; pencere sıfırlanır`, async () => {
  let t = 1_700_000_000_000;
  const d = deps({ now: () => t });
  for (let i = 0; i < ORDER_RATE.max; i++) await createOrderCore(d, "g1", input({ items: [{ itemId: "cay", adet: 1 }] }));
  await rejects(createOrderCore(d, "g1", input()), "resource-exhausted");
  await createOrderCore(d, "m1", input());
  t += ORDER_RATE.windowMs + 1;
  await createOrderCore(d, "g1", input());
});
