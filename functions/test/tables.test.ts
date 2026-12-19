// F5d: syncMenu masalar (WP → tables), createQrOrder masa çözümü (belge kimliği önce), pasif masa, porsiyon sınırı — EMÜLATÖR.
import { test, beforeEach, before } from "node:test";
import assert from "node:assert/strict";
import { getAuth } from "firebase-admin/auth";
import { getFirestore } from "firebase-admin/firestore";
import { syncMenuCore, signBody } from "../src/menu";
import { createOrderCore } from "../src/order";
import { createQrOrderCore } from "../src/qrOrder";
import { parseTables, tableDocId, tableDisplayName } from "../src/tables";
import { deriveSiteKey, MENU_KEY_PREFIX, QR_KEY_PREFIX } from "../src/siteKey";
import type { Deps } from "../src/staffUser";
import { initEmulatorApp, clearEmulators, rejects } from "./helpers";

before(initEmulatorApp);
const db = () => getFirestore();
const deps = (): Deps => ({ auth: getAuth(), db: db() });
const MASTER = "masa-ana-sir";
const NOW = 1_800_000_000_000;
const tbl = (id: string) => db().collection("tables").doc(id);

beforeEach(async () => {
  await clearEmulators();
  for (const b of ["b1", "b2"]) {
    await db().collection("branches").doc(b).set({ ad: b, siparisAkisi: "uygulama" });
    await db().collection("branches").doc(b).collection("menu").doc("cay").set({ ad: "Çay", fiyatKurus: 3000, istasyon: "bar", aktif: true });
  }
  await db().collection("users").doc("g1").set({ rol: "garson", branchId: "b1", ad: "G1" });
});

// Menü eşitlemesi tam olduğu için çay her gövdede bulunur (yoksa pasifleşir).
const CAY = { id: "cay", ad: "Çay", fiyatKurus: 3000, istasyon: "bar", kategori: "İçecek" };
const sync = (body: Record<string, unknown>, branchId = "b1") => {
  const raw = JSON.stringify({ branchId, items: [CAY], ...body });
  return syncMenuCore(db(), MASTER, raw, signBody(deriveSiteKey(MASTER, MENU_KEY_PREFIX, branchId), raw, NOW / 1000), NOW);
};
const masalar = (r: { body: Record<string, unknown> }) => r.body.masalar as Record<string, unknown> & { atlanan: Array<{ slug: string; neden: string }> };

// ───────── parse ─────────
test("parseTables: slug deseni, ad kırpma/varsayılan, tekrar, uzun ad", () => {
  const p = parseTables([
    { slug: "bahce-6", ad: " Bahçe 6 " }, { slug: "31" }, { slug: "Masa-2", ad: "x" }, { slug: "a_b", ad: "x" }, { slug: "" , ad: "x" },
    { slug: "x".repeat(65), ad: "x" }, { slug: "bahce-6", ad: "tekrar" }, { slug: "u", ad: "u".repeat(61) }, { slug: "n", ad: 5 }, null,
  ]);
  assert.deepEqual([...p.rows.values()], [{ slug: "bahce-6", ad: "Bahçe 6" }, { slug: "31", ad: "31" }]);
  assert.equal(p.atlanan.length, 8);
  assert.equal(tableDocId("b1", "bahce-6"), "b1__bahce-6");
  assert.equal(tableDisplayName({ ad: " Ad ", masaNo: "x" }, "id"), "Ad");
  assert.equal(tableDisplayName({ masaNo: 7 }, "id"), "7");
  assert.equal(tableDisplayName({}, "id"), "id");
});

// ───────── syncMenu masalar ─────────
test("syncMenu masalar: belgeler yazılır (kimlik, alanlar); aynı gövde tekrar → değişmedi, wpUpdatedAt sabit; ad değişir → güncellenen", async () => {
  const r = await sync({ masalar: [{ slug: "bahce-6", ad: "Bahçe 6" }, { slug: "31", ad: "Masa 31" }] });
  assert.equal(r.status, 200, JSON.stringify(r.body));
  assert.deepEqual({ ...masalar(r), atlanan: undefined }, { eklenen: 2, guncellenen: 0, pasiflesen: 0, degismeyen: 0, atlanan: undefined });
  const d = (await tbl("b1__bahce-6").get()).data()!;
  assert.equal(d.branchId, "b1"); assert.equal(d.masaNo, "bahce-6"); assert.equal(d.ad, "Bahçe 6");
  assert.equal(d.aktif, true); assert.equal(d.kaynak, "wp"); assert.ok(d.wpUpdatedAt && d.createdAt);
  const before = d.wpUpdatedAt;

  const again = await sync({ masalar: [{ slug: "bahce-6", ad: "Bahçe 6" }, { slug: "31", ad: "Masa 31" }] });
  assert.equal(masalar(again).degismeyen, 2);
  assert.ok(((await tbl("b1__bahce-6").get()).data()!.wpUpdatedAt).isEqual(before));

  const ren = await sync({ masalar: [{ slug: "bahce-6", ad: "Bahçe 6 (cam kenarı)" }, { slug: "31", ad: "Masa 31" }] });
  assert.equal(masalar(ren).guncellenen, 1);
  assert.equal((await tbl("b1__bahce-6").get()).data()!.ad, "Bahçe 6 (cam kenarı)");
  assert.equal((await db().collection("tables").get()).size, 2, "yalnızca b1 masaları; menü yazımı ayrı");
});

test("syncMenu masalar: listeden çıkan wp masası aktif=false (silinmez), geri gelince aktif; elle eklenen masaya dokunulmaz", async () => {
  await tbl("elle1").set({ branchId: "b1", masaNo: "99" });                                 // kaynak yok → elle
  await tbl("elle2").set({ branchId: "b1", masaNo: "98", aktif: false, ad: "Özel" });
  await sync({ masalar: [{ slug: "a", ad: "A" }, { slug: "b", ad: "B" }] });
  const r = await sync({ masalar: [{ slug: "a", ad: "A" }] });
  assert.equal(masalar(r).pasiflesen, 1);
  assert.equal((await tbl("b1__b").get()).data()!.aktif, false);
  assert.equal((await tbl("b1__a").get()).data()!.aktif, true);
  assert.deepEqual((await tbl("elle1").get()).data(), { branchId: "b1", masaNo: "99" });
  assert.deepEqual((await tbl("elle2").get()).data(), { branchId: "b1", masaNo: "98", aktif: false, ad: "Özel" });

  const r2 = await sync({ masalar: [{ slug: "a", ad: "A" }] });
  assert.equal(masalar(r2).degismeyen, 2, "zaten pasif olan tekrar yazılmaz");
  const back = await sync({ masalar: [{ slug: "a", ad: "A" }, { slug: "b", ad: "B" }] });
  assert.equal(masalar(back).guncellenen, 1);
  assert.equal((await tbl("b1__b").get()).data()!.aktif, true);
});

test("syncMenu masalar: alan yoksa masalara hiç dokunulmaz; [] + masalarBosOnay:true gönderilirse wp masaları pasifleşir", async () => {
  await sync({ masalar: [{ slug: "a", ad: "A" }] });
  const r = await sync({});
  assert.equal(r.status, 200);
  assert.equal(r.body.masalar, undefined);
  assert.equal((await tbl("b1__a").get()).data()!.aktif, true);
  const guarded = await sync({ masalar: [] });
  assert.deepEqual(guarded.body.masalar, { atlandi: "bos-liste-onaysiz" });
  assert.equal((await tbl("b1__a").get()).data()!.aktif, true);
  const empty = await sync({ masalar: [], masalarBosOnay: true });
  assert.equal(masalar(empty).pasiflesen, 1);
  assert.equal((await tbl("b1__a").get()).data()!.aktif, false);
});

test("syncMenu masalar: şube yalıtımı; geçersiz satırlar atlanır ve bildirilir; elle kimlik çakışması atlanır", async () => {
  await sync({ masalar: [{ slug: "a", ad: "A" }] }, "b2");
  await tbl("b1__x").set({ branchId: "b1", masaNo: "x" });                                  // aynı kimlik, kaynak yok
  const r = await sync({ masalar: [{ slug: "a", ad: "A1" }, { slug: "Kotu Slug", ad: "x" }, { slug: "x", ad: "X" }] });
  assert.equal(r.status, 200);
  assert.equal(masalar(r).eklenen, 1);
  assert.equal(masalar(r).atlanan.length, 2);
  assert.ok(masalar(r).atlanan.some((a) => /elle eklenmiş/.test(a.neden)));
  assert.deepEqual((await tbl("b1__x").get()).data(), { branchId: "b1", masaNo: "x" });
  assert.equal((await tbl("b2__a").get()).data()!.ad, "A", "b2'ye dokunulmadı");
  assert.equal((await tbl("b2__a").get()).data()!.aktif, true);
});

test("syncMenu masalar: 300 üstü ve liste olmayan → 400, hiçbir şey yazılmaz (menü dahil); 300 kabul", async () => {
  const many = Array.from({ length: 301 }, (_, i) => ({ slug: `m${i}`, ad: `M${i}` }));
  const r = await sync({ masalar: many, items: [{ id: "1", ad: "A", fiyatKurus: 1, istasyon: "bar", kategori: "K" }] });
  assert.equal(r.status, 400);
  assert.equal((await sync({ masalar: "x" })).status, 400);
  assert.equal((await sync({ masalar: null })).status, 400);
  assert.equal((await db().collection("tables").get()).size, 0);
  assert.equal((await db().collection("branches").doc("b1").collection("menu").get()).size, 1, "yalnızca beforeEach'teki çay (reddedilen istek ürün yazmaz)");
  assert.equal((await db().collection("branches").doc("b1").collection("menu").doc("1").get()).exists, false);
  const ok = await sync({ masalar: many.slice(0, 300) });
  assert.equal(ok.status, 200);
  assert.equal(masalar(ok).eklenen, 300);
});

test("syncMenu masalar: imza olmadan hiçbir şey yazılmaz", async () => {
  const raw = JSON.stringify({ branchId: "b1", items: [CAY], masalar: [{ slug: "a", ad: "A" }] });
  const r = await syncMenuCore(db(), MASTER, raw, signBody("yanlis", raw, NOW / 1000), NOW);
  assert.equal(r.status, 401);
  assert.equal((await db().collection("tables").get()).size, 0);
});

// ───────── porsiyon sınırı ─────────
test("syncMenu: 10 porsiyon kabul, 11 ürün atlanır", async () => {
  const mk = (n: number) => ({ id: `p${n}`, ad: "A", fiyatKurus: 1, istasyon: "bar", kategori: "K",
    porsiyonlar: Array.from({ length: n }, (_, i) => ({ ad: `P${i}`, fiyatKurus: 1 })) });
  const r = await sync({ items: [mk(10), mk(11)] });
  assert.deepEqual((r.body.atlanan as Array<{ id: string }>).map((x) => x.id), ["p11"]);
});

// ───────── createQrOrder masa çözümü ─────────
const qkey = (b: string) => deriveSiteKey(MASTER, QR_KEY_PREFIX, b);
let seq = 0;
const qr = (o: Record<string, unknown>) => {
  const p = { branchId: "b1", wpOrderId: `wp-${++seq}`, callId: `c${seq}`, items: [{ itemId: "cay", adet: 1, birimFiyatKurus: 3000 }], ...o };
  const raw = JSON.stringify(p);
  return createQrOrderCore(db(), MASTER, raw, signBody(qkey(String(p.branchId)), raw, NOW / 1000), NOW, "POST");
};

test("QR: masaNo = WP slug'ı → belge kimliğiyle çözülür; masaAd = ad; sayı olarak gelen masaNo da", async () => {
  await sync({ masalar: [{ slug: "bahce-6", ad: "Bahçe 6" }, { slug: "31", ad: "Masa 31" }] });
  const a = await qr({ masaNo: "bahce-6" });
  assert.equal(a.status, 200, JSON.stringify(a.body));
  const o = (await db().collection("orders").doc(String(a.body.orderId)).get()).data()!;
  assert.equal(o.tableId, "b1__bahce-6"); assert.equal(o.masaAd, "Bahçe 6");
  const b = await qr({ masaNo: 31 });
  assert.equal(b.status, 200);
  assert.equal((await db().collection("orders").doc(String(b.body.orderId)).get()).data()!.masaAd, "Masa 31");
});

test("QR: belge kimliği sorgudan önce gelir (aynı masaNo'lu elle masalar belirsizlik yaratmaz); WP masası olmayan slug elle masaya düşer", async () => {
  await tbl("e1").set({ branchId: "b1", masaNo: "31" });
  await tbl("e2").set({ branchId: "b1", masaNo: "31" });
  assert.equal((await qr({ masaNo: "31" })).status, 404, "yalnızca elle: belirsiz");
  await sync({ masalar: [{ slug: "31", ad: "Masa 31" }] });
  const r = await qr({ masaNo: "31" });
  assert.equal(r.status, 200, JSON.stringify(r.body));
  assert.equal((await db().collection("orders").doc(String(r.body.orderId)).get()).data()!.tableId, "b1__31");
  await tbl("h1").set({ branchId: "b1", masaNo: "7" });
  const h = await qr({ masaNo: "7" });
  assert.equal(h.status, 200);
  assert.equal((await db().collection("orders").doc(String(h.body.orderId)).get()).data()!.tableId, "h1");
});

test("QR: başka şubenin masası / bilinmeyen slug → 404; pasif masa → 404 ve sipariş yazılmaz; aynı sipariş tekrarı yine 200", async () => {
  await sync({ masalar: [{ slug: "a", ad: "A" }] }, "b2");
  assert.equal((await qr({ masaNo: "a" })).status, 404, "b2 masası b1 siparişine çözülmez");
  assert.equal((await qr({ masaNo: "yok" })).status, 404);

  await sync({ masalar: [{ slug: "a", ad: "A" }, { slug: "b", ad: "B" }] });
  const first = await qr({ masaNo: "b", wpOrderId: "wp-sabit", callId: "c-sabit" });
  assert.equal(first.status, 200);
  await sync({ masalar: [{ slug: "a", ad: "A" }] });                                          // b pasifleşti
  const n = (await db().collection("orders").get()).size;
  const fresh = await qr({ masaNo: "b" });
  assert.equal(fresh.status, 404); assert.match(String(fresh.body.hata), /pasif/);
  assert.equal((await db().collection("orders").get()).size, n);
  const retry = await qr({ masaNo: "b", wpOrderId: "wp-sabit", callId: "c-sabit" });
  assert.equal(retry.status, 200); assert.equal(retry.body.tekrar, true);
  assert.equal((await qr({ tableId: "b1__b" })).status, 404, "tableId ile de pasif reddedilir");
});

// ───────── garson createOrder ─────────
test("garson: masa adı fişe taşınır; pasif masa reddedilir; elle masa (aktif alanı yok) çalışır", async () => {
  await sync({ masalar: [{ slug: "bahce-6", ad: "Bahçe 6" }, { slug: "x", ad: "X" }] });
  await tbl("elle").set({ branchId: "b1", masaNo: "5" });
  const r = await createOrderCore(deps(), "g1", { orderId: "ord_masa_1", branchId: "b1", tableId: "b1__bahce-6", items: [{ itemId: "cay", adet: 1 }] });
  assert.equal(r.success, true);
  assert.equal((await db().collection("tickets").doc("ord_masa_1_bar").get()).data()!.masaAd, "Bahçe 6");
  const e = await createOrderCore(deps(), "g1", { orderId: "ord_masa_2", branchId: "b1", tableId: "elle", items: [{ itemId: "cay", adet: 1 }] });
  assert.equal(e.success, true);
  await sync({ masalar: [{ slug: "bahce-6", ad: "Bahçe 6" }] });
  await rejects(createOrderCore(deps(), "g1", { orderId: "ord_masa_3", branchId: "b1", tableId: "b1__x", items: [{ itemId: "cay", adet: 1 }] }), "failed-precondition", /pasif/);
  assert.equal((await db().collection("orders").doc("ord_masa_3").get()).exists, false);
});
