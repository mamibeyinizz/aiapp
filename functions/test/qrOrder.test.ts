// createQrOrder + çağrı onayı tetikleyicisi — Firestore EMÜLATÖRÜ (demo-qrservis).
import { test, beforeEach, before } from "node:test";
import assert from "node:assert/strict";
import { getFirestore } from "firebase-admin/firestore";
import { createQrOrderCore, onCallUpdatedCore, qrRateKey, QR_RATE, qrOrderId } from "../src/qrOrder";
import { signBody } from "../src/menu";
import { deriveSiteKey, QR_KEY_PREFIX, MENU_KEY_PREFIX } from "../src/siteKey";
import { initEmulatorApp, clearEmulators } from "./helpers";
import { Timestamp } from "firebase-admin/firestore";

before(initEmulatorApp);
const db = () => getFirestore();
const MASTER = "qr-ana-sir";
const NOW = 1_800_000_000_000;
const key = (b: string, m = MASTER) => deriveSiteKey(m, QR_KEY_PREFIX, b);

beforeEach(async () => {
  await clearEmulators();
  const d = db();
  for (const b of ["b1", "b2"]) {
    await d.collection("branches").doc(b).set({ ad: b, siparisAkisi: "uygulama" });
    const menu = d.collection("branches").doc(b).collection("menu");
    await menu.doc("kofte").set({ ad: "Köfte", fiyatKurus: 32000, istasyon: "mutfak", aktif: true });
    await menu.doc("cay").set({ ad: "Çay", fiyatKurus: 3000, istasyon: "bar", aktif: true });
    await menu.doc("bitti").set({ ad: "Sufle", fiyatKurus: 15000, istasyon: "mutfak", aktif: true, tukendi: true });
    await menu.doc("pasif").set({ ad: "Eski", fiyatKurus: 1000, istasyon: "bar", aktif: false });
    await menu.doc("bozuk").set({ ad: "Bozuk", fiyatKurus: 12.5, istasyon: "mutfak", aktif: true });
  }
  await d.collection("branches").doc("bWp").set({ ad: "wp", siparisAkisi: "wp" });
  await d.collection("branches").doc("bVarsayilan").set({ ad: "v" });
  await d.collection("tables").doc("t1").set({ branchId: "b1", masaNo: "5" });
  await d.collection("tables").doc("t5n").set({ branchId: "b1", masaNo: 7 });
  await d.collection("tables").doc("tc1").set({ branchId: "b1", masaNo: "12" });
  await d.collection("tables").doc("tc2").set({ branchId: "b1", masaNo: "12" });
  await d.collection("tables").doc("t2").set({ branchId: "b2", masaNo: "9" });
});

let seq = 0;
const body = (o: Record<string, unknown> = {}) => ({
  branchId: "b1", tableId: "t1", wpOrderId: `wp-${++seq}`, callId: `call-${seq}`,
  items: [{ itemId: "kofte", adet: 2, not: "az pişmiş" }, { itemId: "cay", adet: 1 }], ...o,
});
// WP'nin imzalı birim fiyatı (F5c): verilmemişse menü fiyatıyla doldurulur; `birimFiyatKurus: null` → eksik gönderim testi.
const MENU_PRICE: Record<string, number> = { kofte: 32000, cay: 3000, bitti: 15000, pasif: 1000, bozuk: 0, hayalet: 0 };
const withPrices = (p: Record<string, unknown>) => Array.isArray(p.items)
  ? { ...p, items: (p.items as Array<Record<string, unknown>>).map((it) =>
    it && typeof it === "object" && !("birimFiyatKurus" in it) ? { ...it, birimFiyatKurus: MENU_PRICE[String(it.itemId)] ?? 0 } : it) }
  : p;
async function post(p0: Record<string, unknown>, o: { master?: string; sigBranch?: string; header?: string | null; now?: number; method?: string; t?: number } = {}) {
  const p = withPrices(p0);
  const raw = JSON.stringify(p);
  const b = o.sigBranch ?? String(p.branchId ?? "");
  const h = o.header === null ? undefined : o.header ?? signBody(key(b, o.master), raw, o.t ?? NOW / 1000);
  return createQrOrderCore(db(), MASTER, raw, h, o.now ?? NOW, o.method ?? "POST");
}
const orders = async () => (await db().collection("orders").get()).docs;
const tickets = async () => (await db().collection("tickets").get()).docs;

// ───────── imza ─────────
test("imza: yok / yanlış ana sır / başka şubenin anahtarı / menü anahtarı / eski zaman → 401; GET → 405; yazma yok", async () => {
  const p = body();
  assert.equal((await post(p, { header: null })).status, 401);
  assert.equal((await post(p, { master: "yanlis" })).status, 401);
  assert.equal((await post(p, { sigBranch: "b2" })).status, 401);
  const raw = JSON.stringify(withPrices(p));
  assert.equal((await createQrOrderCore(db(), MASTER, raw, signBody(deriveSiteKey(MASTER, MENU_KEY_PREFIX, "b1"), raw, NOW / 1000), NOW)).status, 401);
  assert.equal((await createQrOrderCore(db(), MASTER, raw, signBody(MASTER, raw, NOW / 1000), NOW)).status, 401);
  assert.equal((await post(p, { t: NOW / 1000 - 301 })).status, 401);
  assert.equal((await post(p, { method: "GET" })).status, 405);
  assert.equal((await createQrOrderCore(db(), "", raw, signBody(key("b1", ""), raw, NOW / 1000), NOW)).status, 401);
  assert.equal((await orders()).length, 0);
});

test("gövde hataları 400; imzalı ama şube yok 404; bayrak kapalı/yok 409", async () => {
  assert.equal((await createQrOrderCore(db(), MASTER, "{bozuk", undefined, NOW)).status, 400);
  assert.equal((await post({ ...body(), wpOrderId: "a_b" })).status, 400, "alt çizgi yasak");
  assert.equal((await post({ ...body(), wpOrderId: "" })).status, 400);
  assert.equal((await post({ ...body(), callId: "" })).status, 400);
  assert.equal((await post({ ...body(), items: [] })).status, 400);
  assert.equal((await post({ ...body(), items: [{ itemId: "kofte", adet: 0 }] })).status, 400);
  assert.equal((await post({ ...body(), musteriNotu: "x".repeat(301) })).status, 400);
  assert.equal((await post({ ...body(), tableId: undefined })).status, 400);
  assert.equal((await post({ ...body(), branchId: "yok" })).status, 404);
  const wp = await post({ ...body(), branchId: "bWp" });
  assert.equal(wp.status, 409);
  assert.equal(wp.body.kod, "akis-kapali");
  assert.equal((await post({ ...body(), branchId: "bVarsayilan" })).status, 409);
  assert.equal((await orders()).length, 0);
});

// ───────── yazım ─────────
test("başarılı sipariş: onay_bekliyor, FİŞ YOK, fiyat/ad menüden, kaynak qr, callId bağlı", async () => {
  const p = body({ musteriNotu: "Acısız lütfen" });
  const r = await post(p);
  assert.equal(r.status, 200);
  const id = qrOrderId("b1", p.wpOrderId as string);
  assert.equal(r.body.orderId, id);
  assert.equal(r.body.durum, "onay_bekliyor");
  assert.equal(r.body.tekrar, false);
  assert.equal(r.body.araToplamKurus, 67000);
  assert.deepEqual(r.body.uyarilar, []);
  assert.equal((await tickets()).length, 0);
  const o = (await db().collection("orders").doc(id).get()).data()!;
  assert.equal(o.kaynak, "qr");
  assert.equal(o.olusturanAd, "QR Menü");
  assert.equal(o.callId, p.callId);
  assert.equal(o.durum, "onay_bekliyor");
  assert.equal(o.musteriNotu, "Acısız lütfen");
  assert.equal(o.masaAd, "5");
  assert.deepEqual(o.fisler, []);
  assert.equal(o.kalemler.length, 2);
  assert.equal(o.kalemler[0].fiyatKurus, 32000);
  // calls'a dokunulmadı
  assert.equal((await db().collection("calls").get()).size, 0);
});

test("istemci fiyat/ad/istasyon göndermesi yok sayılır", async () => {
  const p = body({ items: [{ itemId: "kofte", adet: 1, fiyatKurus: 1, ad: "X", istasyon: "bar" }] });
  const r = await post(p);
  assert.equal(r.body.araToplamKurus, 32000);
  const o = (await db().collection("orders").doc(r.body.orderId as string).get()).data()!;
  assert.equal(o.kalemler[0].istasyon, "mutfak");
  assert.equal(o.kalemler[0].ad, "Köfte");
});

test("tükendi ve pasif ürün sipariş kabul edilir, satırda uyarı; bozuk/menüde yok → 422 + itemIdler", async () => {
  const r = await post(body({ items: [{ itemId: "kofte", adet: 1 }, { itemId: "bitti", adet: 1 }, { itemId: "pasif", adet: 2 }] }));
  assert.equal(r.status, 200);
  assert.deepEqual(r.body.uyarilar, [
    { itemId: "bitti", ad: "Sufle", neden: "tukendi" }, { itemId: "pasif", ad: "Eski", neden: "pasif" },
  ]);
  const bad = await post(body({ items: [{ itemId: "kofte", adet: 1 }, { itemId: "bozuk", adet: 1 }, { itemId: "hayalet", adet: 1 }] }));
  assert.equal(bad.status, 422);
  assert.equal(bad.body.kod, "yonlendirilemeyen-urun");
  assert.deepEqual((bad.body.itemIdler as string[]).sort(), ["bozuk", "hayalet"]);
  assert.equal((await orders()).length, 1, "422 sipariş yazmaz");
});

test("masa: masaNo ile (string ve sayı), belirsiz/yok → 404, başka şubenin masası → 404", async () => {
  const a = await post({ ...body(), tableId: undefined, masaNo: "5" });
  assert.equal(a.status, 200);
  assert.equal((await db().collection("orders").doc(a.body.orderId as string).get()).data()!.tableId, "t1");
  const n = await post({ ...body(), tableId: undefined, masaNo: 7 });
  assert.equal(n.status, 200);
  assert.equal((await db().collection("orders").doc(n.body.orderId as string).get()).data()!.tableId, "t5n");
  assert.equal((await post({ ...body(), tableId: undefined, masaNo: "12" })).status, 404, "iki eşleşme");
  assert.equal((await post({ ...body(), tableId: undefined, masaNo: "99" })).status, 404);
  assert.equal((await post({ ...body(), tableId: "t2" })).status, 404, "başka şubenin masası");
  assert.equal((await post({ ...body(), tableId: "yok" })).status, 404);
});

test("idempotency: aynı wpOrderId + aynı içerik → 200 tekrar, tek belge; farklı içerik → 409; farklı şube aynı wpOrderId ayrı", async () => {
  const p = body();
  const a = await post(p);
  const b = await post(p);
  assert.equal(b.status, 200);
  assert.equal(b.body.tekrar, true);
  assert.equal(b.body.orderId, a.body.orderId);
  assert.equal((await orders()).length, 1);
  const diff = await post({ ...p, items: [{ itemId: "kofte", adet: 3 }] });
  assert.equal(diff.status, 409);
  assert.equal(diff.body.kod, "farkli-icerik");
  const other = await post({ ...p, branchId: "b2", tableId: "t2" });
  assert.equal(other.status, 200);
  assert.notEqual(other.body.orderId, a.body.orderId);
  assert.equal((await orders()).length, 2);
});

test("oran sınırı: 60/dk sonrası 429; tekrar gönderim hak tüketmez; şubeler bağımsız", async () => {
  await db().collection("rate_limits").doc(qrRateKey("b1")).set({ sayac: QR_RATE.max, pencereBaslangic: Timestamp.fromMillis(NOW - 1000) });
  const p = body();
  assert.equal((await post(p)).status, 429);
  assert.equal((await orders()).length, 0);
  assert.equal((await post({ ...body(), branchId: "b2", tableId: "t2" })).status, 200);
  // mevcut sipariş tekrarı sınırdan etkilenmez
  const first = body({ branchId: "b2", tableId: "t2" });
  await post(first);
  await db().collection("rate_limits").doc(qrRateKey("b2")).set({ sayac: QR_RATE.max, pencereBaslangic: Timestamp.fromMillis(NOW - 1000) });
  assert.equal((await post(first)).body.tekrar, true);
});

// ───────── onay tetikleyicisi ─────────
async function pending(extra: Record<string, unknown> = {}) {
  const p = body(extra);
  const r = await post(p);
  assert.equal(r.status, 200, JSON.stringify(r.body));
  return { p, orderId: r.body.orderId as string, callId: p.callId as string };
}
const siparisBekliyor = { tip: "siparis", durum: "bekliyor", masaNo: "5" };
const onay = (o: Record<string, unknown> = {}) => ({ ...siparisBekliyor, durum: "onaylandi", onaylayanUid: "g1", onaylayanAd: "Ayşe", ...o });

test("onay → fişler (mutfak+bar) onaylayan garson adına, order acik, kaynak/not/uyarı fişe taşınır", async () => {
  const { orderId, callId } = await pending({
    musteriNotu: "Acısız", items: [{ itemId: "kofte", adet: 2, not: "az" }, { itemId: "cay", adet: 1 }, { itemId: "bitti", adet: 1 }],
  });
  assert.equal(await onCallUpdatedCore(db(), callId, siparisBekliyor, onay()), "fis-olustu");
  const ts = await tickets();
  assert.deepEqual(ts.map((t) => t.id).sort(), [`${orderId}_bar`, `${orderId}_mutfak`]);
  const mutfak = (await db().collection("tickets").doc(`${orderId}_mutfak`).get()).data()!;
  assert.equal(mutfak.durum, "yeni");
  assert.equal(mutfak.olusturanUid, "g1");
  assert.equal(mutfak.olusturanAd, "Ayşe");
  assert.equal(mutfak.kaynak, "qr");
  assert.equal(mutfak.musteriNotu, "Acısız");
  assert.equal(mutfak.orderId, orderId);
  assert.equal(mutfak.masaAd, "5");
  const bitti = mutfak.kalemler.find((k: { itemId: string }) => k.itemId === "bitti");
  assert.equal(bitti.uyari, "tukendi");
  assert.equal(mutfak.kalemler.find((k: { itemId: string }) => k.itemId === "kofte").uyari, undefined);
  assert.equal(mutfak.kalemler.find((k: { itemId: string }) => k.itemId === "kofte").not, "az");
  const o = (await db().collection("orders").doc(orderId).get()).data()!;
  assert.equal(o.durum, "acik");
  assert.equal(o.olusturanUid, "g1");
  assert.deepEqual(o.fisler.sort(), [`${orderId}_bar`, `${orderId}_mutfak`]);
});

test("iptal → order iptal, fiş yok", async () => {
  const { orderId, callId } = await pending();
  assert.equal(await onCallUpdatedCore(db(), callId, siparisBekliyor, { ...siparisBekliyor, durum: "iptal", iptalEdenAd: "Ayşe" }), "iptal-edildi");
  assert.equal((await db().collection("orders").doc(orderId).get()).data()!.durum, "iptal");
  assert.equal((await tickets()).length, 0);
});

test("çift tetikleme tek fiş takımı; iptalden sonra onay tetiklemesi fiş üretmez", async () => {
  const { orderId, callId } = await pending();
  assert.equal(await onCallUpdatedCore(db(), callId, siparisBekliyor, onay()), "fis-olustu");
  const first = (await db().collection("tickets").doc(`${orderId}_mutfak`).get()).data()!;
  assert.equal(await onCallUpdatedCore(db(), callId, siparisBekliyor, onay({ onaylayanUid: "g2", onaylayanAd: "Başka" })), "islem-yok");
  assert.equal((await tickets()).length, 2);
  const after = (await db().collection("tickets").doc(`${orderId}_mutfak`).get()).data()!;
  assert.equal(after.olusturanUid, "g1");
  assert.deepEqual(after.createdAt, first.createdAt);
  // eşzamanlı çift tetikleme
  const b = await pending();
  const rs = await Promise.all([1, 2, 3].map(() => onCallUpdatedCore(db(), b.callId, siparisBekliyor, onay())));
  assert.equal(rs.filter((x) => x === "fis-olustu").length, 1);
  assert.equal((await tickets()).length, 4);
  // iptal edilmiş sipariş sonradan onay tetiklemesi alırsa fiş yok
  const c = await pending();
  await onCallUpdatedCore(db(), c.callId, siparisBekliyor, { ...siparisBekliyor, durum: "iptal" });
  assert.equal(await onCallUpdatedCore(db(), c.callId, siparisBekliyor, onay()), "islem-yok");
  assert.equal((await tickets()).length, 4);
});

test("bağlı sipariş yok / başka çağrı tipi / başka geçişler → işlem yok", async () => {
  const { orderId, callId } = await pending();
  assert.equal(await onCallUpdatedCore(db(), "baska-cagri", siparisBekliyor, onay()), "islem-yok");
  assert.equal(await onCallUpdatedCore(db(), callId, { ...siparisBekliyor, tip: "garson" }, onay({ tip: "garson" })), "islem-yok");
  assert.equal(await onCallUpdatedCore(db(), callId, { ...siparisBekliyor, tip: "hesap" }, onay({ tip: "hesap" })), "islem-yok");
  assert.equal(await onCallUpdatedCore(db(), callId, { ...siparisBekliyor, durum: "onaylandi" }, { ...siparisBekliyor, durum: "hazirlaniyor" }), "islem-yok");
  assert.equal(await onCallUpdatedCore(db(), callId, siparisBekliyor, { ...siparisBekliyor, durum: "bekliyor", x: 1 }), "islem-yok");
  assert.equal(await onCallUpdatedCore(db(), callId, siparisBekliyor, { ...siparisBekliyor, durum: "tamamlandi" }), "islem-yok");
  assert.equal(await onCallUpdatedCore(db(), callId, undefined, onay()), "islem-yok");
  assert.equal((await tickets()).length, 0);
  assert.equal((await db().collection("orders").doc(orderId).get()).data()!.durum, "onay_bekliyor");
});

test("garson siparişi (kaynak garson, callId yok) ve çağrının şubesi uyuşmazsa dokunulmaz; onaylayan uid sayı da olabilir", async () => {
  await db().collection("orders").doc("g-siparis").set({ branchId: "b1", kaynak: "garson", durum: "acik", callId: "cx" });
  assert.equal(await onCallUpdatedCore(db(), "cx", siparisBekliyor, onay()), "islem-yok");
  const a = await pending();
  assert.equal(await onCallUpdatedCore(db(), a.callId, siparisBekliyor, onay({ branchId: "b2" })), "islem-yok");
  assert.equal(await onCallUpdatedCore(db(), a.callId, siparisBekliyor, onay({ onaylayanUid: 42, onaylayanAd: "" })), "fis-olustu");
  const t = (await db().collection("tickets").doc(`${a.orderId}_mutfak`).get()).data()!;
  assert.equal(t.olusturanUid, "42");
  assert.equal(t.olusturanAd, "Garson");
});
