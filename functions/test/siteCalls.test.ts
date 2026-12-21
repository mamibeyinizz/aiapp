// createCall / callStatus + keyEpoch — Firestore EMÜLATÖRÜ (demo-qrservis). Canlıya bağlanmaz.
import { test, beforeEach, before } from "node:test";
import assert from "node:assert/strict";
import { createHmac } from "node:crypto";
import { getFirestore, Timestamp, type Firestore } from "firebase-admin/firestore";
import {
  callStatusCore, createCallCore, siteCallId, CALL_DEDUP_WINDOW_MS, CREATE_CALL_BODY_MAX, type SiteRequestContext,
} from "../src/siteCalls";
import { MemoryRateLimiter, signBody } from "../src/siteAuth";
import { createQrOrderCore } from "../src/qrOrder";
import { deriveSiteKey, MENU_KEY_PREFIX, QR_KEY_PREFIX } from "../src/siteKey";
import { initEmulatorApp, clearEmulators } from "./helpers";

before(initEmulatorApp);
const db = () => getFirestore();
const MASTER = "qr-ana-sir-test"; // sahte
const NOW = 1_800_000_000_000;
const key = (b: string, epoch = 0, m = MASTER) => deriveSiteKey(m, QR_KEY_PREFIX, b, epoch);

beforeEach(async () => {
  await clearEmulators();
  const d = db();
  await d.collection("branches").doc("b1").set({ ad: "Şube 1", siparisAkisi: "uygulama" });
  await d.collection("branches").doc("b2").set({ ad: "Şube 2" });
  await d.collection("branches").doc("bPasif").set({ ad: "P", aktif: false });
  // createQrOrder için asgari menü + masa
  await d.collection("branches").doc("b1").collection("menu").doc("cay").set({ ad: "Çay", fiyatKurus: 3000, istasyon: "bar", aktif: true });
  await d.collection("tables").doc("t1").set({ branchId: "b1", masaNo: "5" });
});

let seq = 0;
const callBody = (o: Record<string, unknown> = {}) => ({ branchId: "b1", masaNo: "bahce-6", tip: "garson", istemciKimligi: `ist-${++seq}-abcdef`, ...o });

interface Opt { sigKey?: string; t?: number; header?: string | null; method?: string; now?: number; ip?: string; ipLimiter?: MemoryRateLimiter; branchLimiter?: MemoryRateLimiter; dbo?: Firestore; raw?: string }
const ctx = (payload: unknown, o: Opt = {}): SiteRequestContext => {
  const raw = o.raw ?? JSON.stringify(payload);
  const b = String((payload as { branchId?: unknown })?.branchId ?? "");
  const header = o.header === null ? undefined : o.header ?? signBody(o.sigKey ?? key(b), raw, o.t ?? NOW / 1000);
  return { masterSecret: MASTER, rawBody: raw, signatureHeader: header, nowMs: o.now ?? NOW, method: o.method ?? "POST", ip: o.ip ?? "203.0.113.1", ipLimiter: o.ipLimiter, branchLimiter: o.branchLimiter };
};
const create = (p: unknown, o: Opt = {}) => createCallCore(o.dbo ?? db(), ctx(p, o));
const status = (p: unknown, o: Opt = {}) => callStatusCore(o.dbo ?? db(), ctx(p, o));
const calls = async () => (await db().collection("calls").get()).docs;

/** Okuma sayan sarmalayıcı (doc().get()); sorgu/transaction çağrılırsa hata. */
function counting() {
  let reads = 0;
  const deny = () => { throw new Error("beklenmeyen sorgu/transaction"); };
  const wrapDoc = (d: FirebaseFirestore.DocumentReference): unknown => ({ get: async () => { reads++; return d.get(); }, id: d.id });
  const wrapCol = (c: FirebaseFirestore.CollectionReference): unknown => ({ doc: (id: string) => wrapDoc(c.doc(id)), get: deny, where: deny });
  return { db: { collection: (n: string) => wrapCol(db().collection(n)), runTransaction: deny, getAll: deny } as unknown as Firestore, reads: () => reads };
}

// ───────── anahtar dönemi (türetim) ─────────
test("epoch 0: bugünkü türetimle birebir aynı (HMAC(sır, 'qr:'+branchId)); epoch ≥1 ayrı ve ':e<N>' biçiminde", () => {
  const legacy = createHmac("sha256", MASTER).update("qr:b1").digest("hex");
  assert.equal(deriveSiteKey(MASTER, QR_KEY_PREFIX, "b1"), legacy);
  assert.equal(deriveSiteKey(MASTER, QR_KEY_PREFIX, "b1", 0), legacy);
  assert.equal(deriveSiteKey(MASTER, QR_KEY_PREFIX, "b1", 1), createHmac("sha256", MASTER).update("qr:b1:e1").digest("hex"));
  assert.equal(deriveSiteKey(MASTER, MENU_KEY_PREFIX, "b1", 2), createHmac("sha256", MASTER).update("menu:b1:e2").digest("hex"));
  assert.notEqual(key("b1", 1), key("b1", 2));
  assert.throws(() => deriveSiteKey(MASTER, QR_KEY_PREFIX, "b1", -1));
  assert.throws(() => deriveSiteKey(MASTER, QR_KEY_PREFIX, "b1", 1.5));
});

// ───────── imza ─────────
test("createCall imza: geçerli → 200; yok / yanlış ana sır / başka şube anahtarı / menü anahtarı / süresi dolmuş / ileri / değiştirilmiş gövde → 401, yazma yok", async () => {
  assert.equal((await create(callBody(), { header: null })).status, 401);
  assert.equal((await create(callBody(), { sigKey: key("b1", 0, "yanlis") })).status, 401);
  assert.equal((await create(callBody(), { sigKey: key("b2") })).status, 401);
  assert.equal((await create(callBody(), { sigKey: deriveSiteKey(MASTER, MENU_KEY_PREFIX, "b1") })).status, 401);
  assert.equal((await create(callBody(), { t: NOW / 1000 - 301 })).status, 401);
  assert.equal((await create(callBody(), { t: NOW / 1000 + 301 })).status, 401);
  const p = callBody();
  const raw = JSON.stringify(p);
  const tampered = await createCallCore(db(), { ...ctx(p), rawBody: raw.replace("bahce-6", "bahce-7") });
  assert.equal(tampered.status, 401);
  assert.equal((await createCallCore(db(), { ...ctx(callBody()), masterSecret: "" })).status, 401, "sır yapılandırılmamış");
  assert.equal((await calls()).length, 0);
  const ok = await create(callBody());
  assert.equal(ok.status, 200);
  assert.equal(ok.body.yeni, true);
});

test("şube belgesi yok → 401 (404 değil: varlık sızmaz); pasif şube → 409", async () => {
  const r = await create(callBody({ branchId: "yok" }));
  assert.equal(r.status, 401);
  assert.equal((await status({ branchId: "yok", callId: "x" })).status, 401);
  const p = await create(callBody({ branchId: "bPasif" }));
  assert.equal(p.status, 409);
  assert.equal(p.body.kod, "sube-pasif");
});

// ───────── keyEpoch doğrulaması ─────────
test("epoch 1: yeni anahtar kabul; eski (epoch 0) anahtar geçiş penceresi yoksa/geçmişse 401, içindeyse kabul", async () => {
  const b = db().collection("branches").doc("b1");
  await b.update({ keyEpoch: 1 });
  assert.equal((await create(callBody(), { sigKey: key("b1", 1) })).status, 200);
  assert.equal((await create(callBody(), { sigKey: key("b1", 0) })).status, 401, "pencere alanı yok");
  await b.update({ keyEpochOncekiBitis: Timestamp.fromMillis(NOW + 60_000) });
  assert.equal((await create(callBody(), { sigKey: key("b1", 0) })).status, 200, "pencere içinde önceki dönem");
  assert.equal((await create(callBody(), { sigKey: key("b1", 1) })).status, 200);
  await b.update({ keyEpochOncekiBitis: Timestamp.fromMillis(NOW - 1) });
  assert.equal((await create(callBody(), { sigKey: key("b1", 0) })).status, 401, "pencere bitti");
  // epoch 2 + pencere: yalnız 1 ve 2; 0 asla
  await b.update({ keyEpoch: 2, keyEpochOncekiBitis: Timestamp.fromMillis(NOW + 60_000) });
  assert.equal((await create(callBody(), { sigKey: key("b1", 2) })).status, 200);
  assert.equal((await create(callBody(), { sigKey: key("b1", 1) })).status, 200);
  assert.equal((await create(callBody(), { sigKey: key("b1", 0) })).status, 401);
  // callStatus aynı kuralı izler
  assert.equal((await status({ branchId: "b1", callId: "x" }, { sigKey: key("b1", 0) })).status, 401);
  assert.equal((await status({ branchId: "b1", callId: "x" }, { sigKey: key("b1", 2) })).body.durum, "yok");
});

test("keyEpoch 0 açıkça yazılıysa eski anahtar aynen çalışır; geçersiz keyEpoch → 500 (sessizce 0 sayılmaz)", async () => {
  const b = db().collection("branches").doc("b1");
  await b.update({ keyEpoch: 0 });
  assert.equal((await create(callBody())).status, 200);
  for (const bad of [-1, 1.5, "1"]) {
    await b.update({ keyEpoch: bad });
    assert.equal((await create(callBody())).status, 500, `keyEpoch=${JSON.stringify(bad)}`);
  }
});

test("createQrOrder da keyEpoch'u izler: epoch 1 anahtarı kabul, eski anahtar pencere dışında 401", async () => {
  await db().collection("branches").doc("b1").update({ keyEpoch: 1 });
  const p = { branchId: "b1", tableId: "t1", wpOrderId: "wp-1", callId: "c-1", items: [{ itemId: "cay", adet: 1, birimFiyatKurus: 3000 }] };
  const raw = JSON.stringify(p);
  assert.equal((await createQrOrderCore(db(), MASTER, raw, signBody(key("b1", 0), raw, NOW / 1000), NOW)).status, 401);
  assert.equal((await createQrOrderCore(db(), MASTER, raw, signBody(key("b1", 1), raw, NOW / 1000), NOW)).status, 200);
});

// ───────── gövde ─────────
test("createCall gövde: GET 405, büyük gövde 413, JSON değil/dizi 400, bilinmeyen alan 400, tip/masa/istemciKimligi/odemeYontemi sınırları", async () => {
  assert.equal((await create(callBody(), { method: "GET" })).status, 405);
  const big = JSON.stringify({ ...callBody(), x: "a".repeat(CREATE_CALL_BODY_MAX) });
  assert.equal((await create({ branchId: "b1" }, { raw: big })).status, 413);
  assert.equal((await create({ branchId: "b1" }, { raw: "[1]" })).status, 400);
  assert.equal((await create({ branchId: "b1" }, { raw: "{bozuk" })).status, 400);
  assert.equal((await create(callBody({ branchId: "b/1" }))).status, 400);
  const bad = [
    callBody({ fazla: 1 }), callBody({ tip: "siparis" }), callBody({ tip: "GARSON" }), callBody({ masaNo: "Bahçe 6" }),
    callBody({ masaNo: "x".repeat(65) }), callBody({ masaNo: undefined }), callBody({ masaSlug: "a" }),
    callBody({ istemciKimligi: "kisa" }), callBody({ istemciKimligi: "a/b-cdefgh" }), callBody({ odemeYontemi: "nakit" }),
    callBody({ tip: "hesap", odemeYontemi: "bitcoin" }), callBody({ masaNo: -1 }),
  ];
  for (const p of bad) assert.equal((await create(p)).status, 400, JSON.stringify(p));
  assert.equal((await calls()).length, 0);
  assert.equal((await create(callBody({ masaNo: undefined, masaSlug: "teras-2" }))).status, 200);
  assert.equal((await create(callBody({ masaNo: 31 }))).status, 200, "sayı masaNo metne çevrilir");
  const h = await create(callBody({ tip: "hesap", odemeYontemi: "kart" }));
  assert.equal(h.status, 200);
  assert.equal((await db().collection("calls").doc(String(h.body.id)).get()).data()?.odemeYontemi, "kart");
});

test("yazılan belge: Android Call modeliyle aynı alan adları/tipleri; createdAt sunucu zamanı (Timestamp)", async () => {
  const r = await create(callBody({ tip: "hesap", odemeYontemi: "nakit", masaNo: "masa-2" }));
  const snap = await db().collection("calls").doc(String(r.body.id)).get();
  const d = snap.data()!;
  assert.deepEqual(Object.keys(d).sort(), ["branchId", "createdAt", "durum", "expireAt", "istemciKimligi", "kaynak", "masaNo", "odemeYontemi", "tip"]);
  assert.equal(d.expireAt.toMillis(), NOW + 90 * 24 * 60 * 60 * 1000, "KVKK TTL: calls 90 gün");
  const kilit = (await db().collection("call_dedup").get()).docs.map((x) => x.data());
  assert.ok(kilit.length > 0 && kilit.every((k) => k.expireAt.toMillis() === NOW + 24 * 60 * 60 * 1000), "KVKK TTL: call_dedup 1 gün");
  assert.equal(d.branchId, "b1");
  assert.equal(d.masaNo, "masa-2");
  assert.equal(d.tip, "hesap");
  assert.equal(d.durum, "bekliyor");
  assert.ok(d.createdAt instanceof Timestamp);
  assert.equal(d.kaynak, "site");
  const g = await create(callBody());
  assert.equal("odemeYontemi" in (await db().collection("calls").doc(String(g.body.id)).get()).data()!, false);
});

// ───────── tekilleştirme ─────────
test("tekilleştirme: aynı anda iki istek (farklı istemciKimligi, aynı şube+masa+tip) → TEK belge", async () => {
  const [a, b] = await Promise.all([create(callBody()), create(callBody())]);
  assert.equal(a.status, 200);
  assert.equal(b.status, 200);
  assert.equal(a.body.id, b.body.id);
  assert.deepEqual([a.body.yeni, b.body.yeni].sort(), [false, true]);
  assert.equal((await calls()).length, 1);
});

test("tekilleştirme: beş eşzamanlı istek → tek belge; farklı tip/masa/şube ayrı çağrı", async () => {
  const rs = await Promise.all(Array.from({ length: 5 }, () => create(callBody())));
  assert.equal(new Set(rs.map((r) => r.body.id)).size, 1);
  assert.equal(rs.filter((r) => r.body.yeni === true).length, 1);
  await create(callBody({ tip: "hesap" }));
  await create(callBody({ masaNo: "bahce-7" }));
  await create(callBody({ branchId: "b2" }));
  assert.equal((await calls()).length, 4);
});

test("idempotency: aynı istemciKimligi tekrarı aynı id (onaylanmış olsa bile); farklı içerikle 409", async () => {
  const p = callBody();
  const a = await create(p);
  await db().collection("calls").doc(String(a.body.id)).update({ durum: "onaylandi" });
  const again = await create(p);
  assert.deepEqual(again.body, { id: a.body.id, yeni: false });
  const diff = await create({ ...p, masaNo: "bahce-9" });
  assert.equal(diff.status, 409);
  assert.equal(a.body.id, siteCallId("b1", p.istemciKimligi));
});

test("tekilleştirme yalnız bekleyen ve 2 saatten yeni çağrı için: onaylanınca / 2 saat geçince yeni çağrı", async () => {
  const a = await create(callBody());
  assert.equal((await create(callBody(), { now: NOW + CALL_DEDUP_WINDOW_MS - 1, t: (NOW + CALL_DEDUP_WINDOW_MS - 1000) / 1000 })).body.id, a.body.id);
  const later = NOW + CALL_DEDUP_WINDOW_MS;
  const b = await create(callBody(), { now: later, t: later / 1000 });
  assert.equal(b.body.yeni, true);
  assert.notEqual(b.body.id, a.body.id);
  await db().collection("calls").doc(String(b.body.id)).update({ durum: "onaylandi" });
  const c = await create(callBody(), { now: later + 1000, t: later / 1000 });
  assert.equal(c.body.yeni, true);
  assert.equal((await calls()).length, 3);
});

// ───────── callStatus ─────────
test("callStatus: yalnız {durum, tip, guncellenme}; başka şubenin çağrısı / olmayan → {durum:'yok'}", async () => {
  const a = await create(callBody({ tip: "hesap", odemeYontemi: "nakit" }));
  const s = await status({ branchId: "b1", callId: a.body.id });
  assert.equal(s.status, 200);
  assert.deepEqual(Object.keys(s.body).sort(), ["durum", "guncellenme", "tip"]);
  assert.equal(s.body.durum, "bekliyor");
  assert.equal(s.body.tip, "hesap");
  assert.ok(!Number.isNaN(Date.parse(String(s.body.guncellenme))));
  // b2 kendi anahtarıyla b1'in çağrısını soramaz
  assert.deepEqual((await status({ branchId: "b2", callId: a.body.id })).body, { durum: "yok" });
  assert.deepEqual((await status({ branchId: "b1", callId: "olmayan" })).body, { durum: "yok" });
  // b1 gövdesi b2 anahtarıyla → 401
  assert.equal((await status({ branchId: "b1", callId: a.body.id }, { sigKey: key("b2") })).status, 401);
  assert.equal((await status({ branchId: "b1", callId: a.body.id, fazla: 1 })).status, 400);
  assert.equal((await status({ branchId: "b1", callId: "a/b" })).status, 400);
  assert.equal((await status({ branchId: "b1", callId: "x" }, { method: "GET" })).status, 405);
  await db().collection("calls").doc(String(a.body.id)).update({ durum: "tamamlandi" });
  assert.equal((await status({ branchId: "b1", callId: a.body.id })).body.durum, "tamamlandi");
});

// ───────── hız sınırı / okuma sırası ─────────
test("okuma sırası: imzasız / biçimsiz / süresi dolmuş istek ve IP sınırı aşımı şube OKUMASI tetiklemez", async () => {
  const c0 = counting();
  assert.equal((await status({ branchId: "b1", callId: "x" }, { header: null, dbo: c0.db })).status, 401);
  assert.equal((await status({ branchId: "b1", callId: "x" }, { header: "t=1,v1=zz", dbo: c0.db })).status, 401);
  assert.equal((await status({ branchId: "b1", callId: "x" }, { t: NOW / 1000 - 301, dbo: c0.db })).status, 401);
  assert.equal((await create(callBody(), { header: null, dbo: c0.db })).status, 401);
  assert.equal(c0.reads(), 0);

  const lim = new MemoryRateLimiter(2, 60_000);
  const c1 = counting();
  assert.equal((await status({ branchId: "b1", callId: "x" }, { ipLimiter: lim, dbo: c1.db })).status, 200);
  assert.equal((await status({ branchId: "b1", callId: "x" }, { ipLimiter: lim, dbo: c1.db })).status, 200);
  const before = c1.reads();
  assert.equal(before, 4, "her geçerli istek: şube + çağrı");
  // biçimi doğru ama anahtarı yanlış istekler de IP sınırına takılır; sınır aşımında OKUMA YOK
  assert.equal((await status({ branchId: "b1", callId: "x" }, { ipLimiter: lim, dbo: c1.db, sigKey: key("b2") })).status, 429);
  assert.equal((await create(callBody(), { ipLimiter: lim, dbo: c1.db })).status, 429);
  assert.equal(c1.reads(), before, "429'da okuma yok");
  assert.equal((await status({ branchId: "b1", callId: "x" }, { ipLimiter: lim, ip: "198.51.100.7", dbo: c1.db })).status, 200, "başka IP bağımsız");
  assert.equal((await db().collection("rate_limits").get()).size, 0, "Firestore'a sayaç yazılmaz");
});

test("şube sınırı imzadan sonra: aşımda 429, belge yazılmaz", async () => {
  const lim = new MemoryRateLimiter(1, 60_000);
  assert.equal((await create(callBody(), { branchLimiter: lim })).status, 200);
  assert.equal((await create(callBody({ masaNo: "x-1" }), { branchLimiter: lim })).status, 429);
  assert.equal((await create(callBody({ branchId: "b2" }), { branchLimiter: lim })).status, 200, "şubeler bağımsız");
  assert.equal((await calls()).length, 2);
});
