// Faz B2: createPairingCode / pairSite / rotateSiteKey — Firestore EMÜLATÖRÜ (demo-qrservis). Canlıya bağlanmaz.
import { test, beforeEach, before } from "node:test";
import assert from "node:assert/strict";
import { getAuth } from "firebase-admin/auth";
import { getFirestore, Timestamp } from "firebase-admin/firestore";
import {
  createPairingCodeCore, generatePairingCode, normalizePairingCode, normalizeSiteUrl, pairSiteCore, pairingHash,
  rotateSiteKeyCore, PairingFailureTracker, CROCKFORD, PAIRINGS, PAIRING_TTL_MS, PAIR_FAIL_MAX, PAIR_LOCK_MS, ROTATE_GRACE_MS,
  SITE_KEY_EVENTS, SITE_URL_MAX, type PairSiteContext,
} from "../src/sitePairing";
import { MemoryRateLimiter, SiteEpochCache, signBody, verifySiteRequest } from "../src/siteAuth";
import { menuStatusCore, menuStatusSignedString } from "../src/menu";
import { deriveSiteKey, MENU_KEY_PREFIX, QR_KEY_PREFIX } from "../src/siteKey";
import { initEmulatorApp, clearEmulators, rejects } from "./helpers";

before(initEmulatorApp);
const db = () => getFirestore();
const NOW = 1_800_000_000_000;
const QR = "qr-ana-sir-sahte";
const MENU = "menu-ana-sir-sahte";
const deps = (now = NOW) => ({ auth: getAuth(), db: db(), now: () => now });

beforeEach(async () => {
  await clearEmulators();
  const d = db();
  await d.collection("branches").doc("b1").set({ ad: "Şube 1" });
  await d.collection("branches").doc("b2").set({ ad: "Şube 2", siteUrl: "https://eski.example", sonEslesme: Timestamp.fromMillis(NOW - 1000) });
  await d.collection("users").doc("admin").set({ rol: "admin" });
  await d.collection("users").doc("m1").set({ rol: "mudur", branchId: "b1" });
  await d.collection("users").doc("pasifAdmin").set({ rol: "admin", aktif: false });
});

const code = (branchId = "b1", uid = "admin", now = NOW) => createPairingCodeCore(deps(now), uid, { branchId });
const pctx = (body: unknown, o: Partial<PairSiteContext> = {}): PairSiteContext => ({
  projectId: "demo-qrservis", qrMaster: QR, menuMaster: MENU, rawBody: typeof body === "string" ? body : JSON.stringify(body),
  method: "POST", nowMs: NOW, ip: "198.51.100.7", failures: new PairingFailureTracker(), ...o,
});
const pair = (kod: string, o: Partial<PairSiteContext> = {}, extra: Record<string, unknown> = {}) =>
  pairSiteCore(db(), pctx({ kod, siteUrl: "https://lokanta.example/", eklentiSurumu: "1.4.0", ...extra }, o));
const events = async () => (await db().collection(SITE_KEY_EVENTS).get()).docs.map((d) => d.data());

// ───────── Kod üretimi ─────────
test("kod: 8 karakter Crockford (I/L/O/U yok), CSPRNG baytı & 31; normalize tire/küçük harf/O→0/I,L→1", () => {
  for (let i = 0; i < 500; i++) {
    const k = generatePairingCode();
    assert.match(k, /^[0-9A-HJKMNP-TV-Z]{8}$/);
  }
  assert.equal(generatePairingCode(() => Buffer.from([0, 31, 32, 63, 255, 10, 18, 27])), "0Z0ZZAJV");
  assert.equal(CROCKFORD.length, 32);
  assert.equal(normalizePairingCode("abcd-efgh"), "ABCDEFGH");
  assert.equal(normalizePairingCode(" o1il 2345 "), "01112345");
  assert.equal(normalizePairingCode("ABCDEFGU"), null, "U yok");
  assert.equal(normalizePairingCode("ABCDEFG"), null);
  assert.equal(normalizePairingCode(12345678), null);
});

test("siteUrl: https zorunlu, kimlik bilgisi/uzunluk reddi; sorgu/parça/sondaki / atılır", () => {
  assert.equal(normalizeSiteUrl("https://Lokanta.Example/menu/?x=1#a"), "https://lokanta.example/menu");
  assert.equal(normalizeSiteUrl("http://lokanta.example"), null);
  assert.equal(normalizeSiteUrl("https://u:p@lokanta.example"), null);
  assert.equal(normalizeSiteUrl("javascript:alert(1)"), null);
  assert.equal(normalizeSiteUrl(`https://a.example/${"x".repeat(SITE_URL_MAX)}`), null);
  assert.equal(normalizeSiteUrl(""), null);
});

// ───────── createPairingCode ─────────
test("createPairingCode: yalnız admin; kod sha256 kimlikli belgede, düz metin hiçbir yerde yok; 15 dk; olay kaydı", async () => {
  const r = await code();
  assert.match(r.kod, /^[0-9A-HJKMNP-TV-Z]{8}$/);
  assert.equal(r.expiresAt, new Date(NOW + PAIRING_TTL_MS).toISOString());
  assert.equal(r.gecerlilikSn, 900);
  assert.equal((r as { uyari?: string }).uyari, undefined);
  const all = await db().collection(PAIRINGS).get();
  assert.equal(all.size, 1);
  assert.equal(all.docs[0].id, pairingHash(r.kod));
  const d = all.docs[0].data();
  assert.equal(d.branchId, "b1");
  assert.equal(d.used, false);
  assert.equal(d.createdBy, "admin");
  assert.equal(d.expiresAt.toMillis(), NOW + PAIRING_TTL_MS);
  assert.equal(d.expireAt.toMillis(), NOW + PAIRING_TTL_MS + 24 * 60 * 60 * 1000, "KVKK TTL: süre dolumu + 1 gün");
  assert.ok(!JSON.stringify(d).includes(r.kod), "kod düz metin saklanmaz");
  const ev = await events();
  assert.equal(ev.length, 1);
  assert.equal(ev[0].olay, "kod-olusturuldu");
  assert.ok(ev[0].expireAt.toMillis() > Date.now() + 729 * 24 * 60 * 60 * 1000, "KVKK TTL: siteAnahtarOlaylari 2 yıl");
  assert.ok(!JSON.stringify(ev).includes(r.kod));
  await rejects(code("b1", "m1"), "permission-denied");
  await rejects(code("b1", "pasifAdmin"), "permission-denied");
  await rejects(createPairingCodeCore(deps(), undefined, { branchId: "b1" }), "unauthenticated");
  await rejects(code("yok"), "not-found");
  await rejects(code("a/b"), "invalid-argument");
});

test("createPairingCode: yeni kod aynı şubenin kullanılmamış eskilerini geçersiz kılar; başka şube ve kullanılmış kod etkilenmez; bağlıysa uyarı", async () => {
  const a = await code("b1");
  const used = await code("b1");
  assert.equal((await pair(used.kod)).status, 200);
  const other = await code("b2");
  assert.equal((other as { uyari?: string }).uyari, "zaten-bagli");
  assert.equal((other as { bagliSite?: string }).bagliSite, "https://eski.example");
  const b = await code("b1");
  assert.equal((b as { uyari?: string }).uyari, "zaten-bagli", "b1 artık bağlı");
  assert.equal((await db().collection(PAIRINGS).doc(pairingHash(a.kod)).get()).exists, false);
  assert.equal((await db().collection(PAIRINGS).doc(pairingHash(used.kod)).get()).data()?.used, true, "kullanılmış kayıt korunur");
  assert.equal((await db().collection(PAIRINGS).doc(pairingHash(other.kod)).get()).exists, true);
  assert.equal((await pair(a.kod)).status, 401);
  assert.equal((await pair(b.kod)).status, 200);
});

// ───────── pairSite ─────────
test("pairSite: başarı → anahtarlar epoch'la türetilir, uçlar; kod tek kullanımlık; şube siteUrl/sonEslesme; olayda kod yok", async () => {
  const { kod } = await code("b1");
  const r = await pair(kod.toLowerCase().replace(/^(.{4})/, "$1-"));
  assert.equal(r.status, 200, JSON.stringify(r.body));
  const b = r.body as Record<string, unknown>;
  assert.equal(b.projectId, "demo-qrservis");
  assert.equal(b.branchId, "b1");
  assert.equal(b.epoch, 0);
  assert.equal(b.qrSiteKey, deriveSiteKey(QR, QR_KEY_PREFIX, "b1", 0));
  assert.equal(b.menuSiteKey, deriveSiteKey(MENU, MENU_KEY_PREFIX, "b1", 0));
  assert.deepEqual(Object.keys(b.uclar as object).sort(), ["callStatus", "createCall", "createQrOrder", "menuStatus", "syncMenu"]);
  assert.equal((b.uclar as Record<string, string>).createCall, "https://europe-west1-demo-qrservis.cloudfunctions.net/createCall");
  const br = (await db().collection("branches").doc("b1").get()).data()!;
  assert.equal(br.siteUrl, "https://lokanta.example");
  assert.ok(br.sonEslesme instanceof Timestamp);
  const p = (await db().collection(PAIRINGS).doc(pairingHash(kod)).get()).data()!;
  assert.equal(p.used, true);
  assert.ok(p.usedAt instanceof Timestamp);
  assert.equal(p.expireAt.toMillis(), NOW + 24 * 60 * 60 * 1000, "KVKK TTL: kullanım + 1 gün");
  assert.equal(p.siteUrl, "https://lokanta.example");
  const second = await pair(kod);
  assert.equal(second.status, 401);
  assert.deepEqual(second.body, { ok: false, hata: "gecersiz-kod", mesaj: "Eşleştirme kodu geçersiz veya süresi dolmuş." });
  const ev = await events();
  const s = JSON.stringify(ev);
  assert.ok(!s.includes(kod) && !s.includes(pairingHash(kod)), "olay kaydında kod/özet yok");
  assert.ok(!s.includes(String(b.qrSiteKey)) && !s.includes(String(b.menuSiteKey)), "olay kaydında anahtar yok");
  assert.deepEqual(ev.map((e) => e.olay).sort(), ["eslesme-basarili", "eslesme-basarisiz", "kod-olusturuldu"]);
  assert.equal(ev.find((e) => e.olay === "eslesme-basarisiz")!.neden, "kullanilmis");
});

test("pairSite: yok / kullanılmış / süresi dolmuş / biçimsiz → AYNI 401 gövdesi (varlık sızmaz)", async () => {
  const { kod } = await code("b1");
  const expired = await pair(kod, { nowMs: NOW + PAIRING_TTL_MS });
  const missing = await pair("ZZZZZZZZ");
  const bad = await pair("12");
  assert.equal(expired.status, 401);
  assert.deepEqual(missing, expired);
  assert.deepEqual(bad, expired);
  assert.equal((await pair(kod, { nowMs: NOW + PAIRING_TTL_MS - 1 })).status, 200, "son milisaniyede geçerli");
  assert.deepEqual((await pair(kod)).body, expired.body, "kullanılmış");
  const nedenler = (await events()).filter((e) => e.olay === "eslesme-basarisiz").map((e) => e.neden).sort();
  assert.deepEqual(nedenler, ["bicim", "kullanilmis", "suresi-dolmus", "yok"]);
});

test("pairSite: aynı kodla iki eşzamanlı istek → tam olarak biri başarılı", async () => {
  const { kod } = await code("b1");
  const rs = await Promise.all([pair(kod, { ip: "10.0.0.1" }), pair(kod, { ip: "10.0.0.2" }), pair(kod, { ip: "10.0.0.3" })]);
  assert.deepEqual(rs.map((r) => r.status).sort(), [200, 401, 401]);
  assert.equal((await events()).filter((e) => e.olay === "eslesme-basarili").length, 1);
});

test(`pairSite kilidi: IP başına ${PAIR_FAIL_MAX} hata → 15 dk 429 (geçerli kodla bile, okuma yok); başka IP etkilenmez; süre bitince açılır`, async () => {
  const failures = new PairingFailureTracker();
  for (let i = 0; i < PAIR_FAIL_MAX; i++) assert.equal((await pair("ZZZZZZZZ", { failures })).status, 401);
  const { kod } = await code("b1");
  const locked = await pair(kod, { failures });
  assert.equal(locked.status, 429);
  assert.equal((locked.body as { hata: string }).hata, "cok-fazla-deneme");
  assert.equal((await db().collection(PAIRINGS).doc(pairingHash(kod)).get()).data()?.used, false, "kilitliyken kod tüketilmez");
  assert.equal((await pair(kod, { failures, nowMs: NOW + PAIR_LOCK_MS - 1 })).status, 429);
  assert.equal((await pair(kod, { failures, ip: "198.51.100.8" })).status, 200, "başka IP");
  const { kod: k2 } = await code("b1", "admin", NOW + 60_000);
  assert.equal((await pair(k2, { failures, nowMs: NOW + PAIR_LOCK_MS })).status, 200, "kilit bitti");
});

test("pairSite: yöntem/gövde/siteUrl/sürüm/yapılandırma/IP sınırı hataları kodu TÜKETMEZ ve kilit sayacına girmez", async () => {
  const { kod } = await code("b1");
  const failures = new PairingFailureTracker(1);
  assert.equal((await pair(kod, { method: "GET", failures })).status, 405);
  assert.equal((await pair(kod, { qrMaster: "", failures })).status, 500);
  assert.equal((await pair(kod, { menuMaster: "", failures })).status, 500);
  assert.equal((await pairSiteCore(db(), pctx("x".repeat(2000), { failures }))).status, 413);
  assert.equal((await pairSiteCore(db(), pctx("[1]", { failures }))).status, 400);
  assert.equal((await pair(kod, { failures }, { siteUrl: "http://lokanta.example" })).status, 400);
  assert.equal((await pair(kod, { failures }, { siteUrl: undefined })).status, 400);
  assert.equal((await pair(kod, { failures }, { eklentiSurumu: "1.0 <script>" })).status, 400);
  const ipl = new MemoryRateLimiter(1, 60_000);
  await pair("ZZZZZZZY", { ipLimiter: ipl, ip: "192.0.2.1" });
  assert.equal((await pair(kod, { ipLimiter: ipl, ip: "192.0.2.1" })).status, 429);
  assert.equal((await pair(kod, { failures })).status, 200, "hiçbiri kilidi tetiklemedi, kod tüketilmedi");
});

// ───────── rotateSiteKey ─────────
const qrAuth = (branchId: string, k: string, nowMs = NOW) =>
  verifySiteRequest({
    db: db(), masterSecret: QR, prefix: QR_KEY_PREFIX, branchId, signed: "x", header: signBody(k, "x", Math.floor(nowMs / 1000)),
    nowMs, epochMode: "branch", requireBranch: true,
  });

test("rotateSiteKey 24 sa: epoch 1, eski dönem 24 sa geçerli; anahtar DÖNMEZ; olay kaydı; sonra eski red", async () => {
  const r = await rotateSiteKeyCore(deps(), "admin", { branchId: "b1" });
  assert.deepEqual(r, { success: true, branchId: "b1", epoch: 1, oncekiGecerliBitis: new Date(NOW + ROTATE_GRACE_MS).toISOString() });
  const s = JSON.stringify(r);
  assert.ok(!s.includes(deriveSiteKey(QR, QR_KEY_PREFIX, "b1", 1)) && !/SiteKey/i.test(s));
  const br = (await db().collection("branches").doc("b1").get()).data()!;
  assert.equal(br.keyEpoch, 1);
  assert.equal(br.keyEpochOncekiBitis.toMillis(), NOW + ROTATE_GRACE_MS);
  assert.ok(br.sonAnahtarYenileme instanceof Timestamp);
  assert.equal((await qrAuth("b1", deriveSiteKey(QR, QR_KEY_PREFIX, "b1", 0))).ok, true, "geçişte eski");
  assert.equal((await qrAuth("b1", deriveSiteKey(QR, QR_KEY_PREFIX, "b1", 1))).ok, true);
  const later = NOW + ROTATE_GRACE_MS;
  assert.equal((await qrAuth("b1", deriveSiteKey(QR, QR_KEY_PREFIX, "b1", 0), later)).ok, false, "24 sa sonra eski red");
  const ev = await events();
  assert.equal(ev.length, 1);
  assert.ok(ev[0].expireAt instanceof Timestamp, "KVKK TTL");
  assert.deepEqual({ ...ev[0], zaman: null, expireAt: null }, { branchId: "b1", olay: "anahtar-yenilendi-24s", epoch: 1, yapanUid: "admin", zaman: null, expireAt: null });
});

test("rotateSiteKey hemen: eski dönem anında geçersiz; art arda → epoch 2; yetki/doğrulama", async () => {
  await rotateSiteKeyCore(deps(), "admin", { branchId: "b1" });
  const r = await rotateSiteKeyCore(deps(), "admin", { branchId: "b1", hemen: true });
  assert.equal(r.epoch, 2);
  assert.equal(r.oncekiGecerliBitis, null);
  const br = (await db().collection("branches").doc("b1").get()).data()!;
  assert.equal(br.keyEpochOncekiBitis, undefined);
  assert.equal((await qrAuth("b1", deriveSiteKey(QR, QR_KEY_PREFIX, "b1", 1))).ok, false);
  assert.equal((await qrAuth("b1", deriveSiteKey(QR, QR_KEY_PREFIX, "b1", 2))).ok, true);
  assert.equal((await events()).filter((e) => e.olay === "anahtar-yenilendi-hemen").length, 1);
  await rejects(rotateSiteKeyCore(deps(), "m1", { branchId: "b1" }), "permission-denied");
  await rejects(rotateSiteKeyCore(deps(), undefined, { branchId: "b1" }), "unauthenticated");
  await rejects(rotateSiteKeyCore(deps(), "admin", { branchId: "yok" }), "not-found");
  await rejects(rotateSiteKeyCore(deps(), "admin", { branchId: "b1", hemen: "evet" as unknown as boolean }), "invalid-argument");
  await db().collection("branches").doc("b2").update({ keyEpoch: -1 });
  await rejects(rotateSiteKeyCore(deps(), "admin", { branchId: "b2" }), "failed-precondition");
});

test("uçtan uca: yenile (hemen) → yeni kod → pairSite yeni dönemin anahtarını verir → menuStatus o anahtarla 200, eskisiyle 401", async () => {
  await rotateSiteKeyCore(deps(), "admin", { branchId: "b1", hemen: true });
  const { kod } = await code("b1");
  const r = await pair(kod);
  assert.equal((r.body as { epoch: number }).epoch, 1);
  const menuKey = (r.body as { menuSiteKey: string }).menuSiteKey;
  const ms = (k: string) => menuStatusCore(db(), MENU, "b1", signBody(k, menuStatusSignedString("b1"), NOW / 1000), NOW, "GET",
    new MemoryRateLimiter(), { epochCache: new SiteEpochCache() });
  assert.equal((await ms(menuKey)).status, 200);
  assert.equal((await ms(deriveSiteKey(MENU, MENU_KEY_PREFIX, "b1", 0))).status, 401);
});
