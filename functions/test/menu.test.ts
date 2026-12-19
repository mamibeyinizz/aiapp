// syncMenu + setItemSoldOut — Firestore + Auth EMÜLATÖRÜ (demo-qrservis).
import { test, beforeEach, before } from "node:test";
import assert from "node:assert/strict";
import { spawnSync } from "node:child_process";
import { getAuth } from "firebase-admin/auth";
import { getFirestore, Timestamp } from "firebase-admin/firestore";
import { syncMenuCore, signBody, setItemSoldOutCore, menuRateKey, MENU_RATE } from "../src/menu";
import type { Deps } from "../src/staffUser";
import { deriveSiteKey, MENU_KEY_PREFIX } from "../src/siteKey";
import { initEmulatorApp, clearEmulators, rejects, PROJECT } from "./helpers";

before(initEmulatorApp);
const db = () => getFirestore();
const deps = (extra: Partial<Deps> = {}): Deps => ({ auth: getAuth(), db: db(), ...extra });
const SECRET = "test-gizli-anahtar"; // ANA sır; WP'ye şube anahtarı (siteKey) verilir
const siteKey = (b: string, master = SECRET) => deriveSiteKey(master, MENU_KEY_PREFIX, b);
const NOW = 1_800_000_000_000;
const menu = (b = "b1") => db().collection("branches").doc(b).collection("menu");

beforeEach(async () => {
  await clearEmulators();
  await db().collection("branches").doc("b1").set({ ad: "b1" });
  await db().collection("branches").doc("b2").set({ ad: "b2" });
  for (const [uid, u] of Object.entries({
    admin: { rol: "admin" }, m1: { rol: "mudur", branchId: "b1", ad: "M1" },
    g1: { rol: "garson", branchId: "b1" }, k1: { rol: "mutfak", branchId: "b1" }, mSubesiz: { rol: "mudur" },
  })) await db().collection("users").doc(uid).set(u);
});

const item = (id: string, o: Record<string, unknown> = {}) => ({
  id, ad: `Ürün ${id}`, fiyatKurus: 1000, istasyon: "mutfak", kategori: "Ana", aktif: true, sira: 1,
  wpUpdatedAt: "2026-12-01T10:00:00Z", ...o,
});

async function sync(payload: unknown, { t = NOW / 1000, secret = SECRET, header, now = NOW, method = "POST" }:
  { t?: number; secret?: string; header?: string | null; now?: number; method?: string } = {}) {
  const raw = JSON.stringify(payload);
  const b = (payload as { branchId?: string })?.branchId ?? "";
  const h = header === null ? undefined : header ?? signBody(siteKey(b, secret), raw, t);
  return syncMenuCore(db(), SECRET, raw, h, now, method);
}

// ───────── imza ─────────
test("imza yok / yanlış anahtar / değiştirilmiş gövde / biçimsiz / eski-ileri zaman → 401; GET → 405; hiçbir şey yazılmaz", async () => {
  const p = { branchId: "b1", items: [item("1")] };
  assert.equal((await sync(p, { header: null })).status, 401);
  assert.equal((await sync(p, { secret: "yanlis" })).status, 401);
  assert.equal((await sync(p, { header: "t=1,v1=zz" })).status, 401);
  assert.equal((await sync(p, { header: "bozuk" })).status, 401);
  assert.equal((await sync(p, { t: NOW / 1000 - 301 })).status, 401);
  assert.equal((await sync(p, { t: NOW / 1000 + 301 })).status, 401);
  const raw = JSON.stringify(p);
  const tampered = await syncMenuCore(db(), SECRET, raw.replace("1000", "1"), signBody(siteKey("b1"), raw, NOW / 1000), NOW);
  assert.equal(tampered.status, 401);
  // ana sırla imza / başka şubenin anahtarı → 401 (şube başına anahtar)
  assert.equal((await syncMenuCore(db(), SECRET, raw, signBody(SECRET, raw, NOW / 1000), NOW)).status, 401);
  assert.equal((await syncMenuCore(db(), SECRET, raw, signBody(siteKey("b2"), raw, NOW / 1000), NOW)).status, 401);
  assert.equal((await syncMenuCore(db(), "", raw, signBody(siteKey("b1", ""), raw, NOW / 1000), NOW)).status, 401, "anahtar yapılandırılmamışsa reddet");
  assert.equal((await sync(p, { method: "GET" })).status, 405);
  assert.equal((await menu().get()).size, 0);
  assert.equal((await db().collection("audit_logs").get()).size, 0);
  // ±5 dk sınırın içi kabul
  assert.equal((await sync(p, { t: NOW / 1000 - 299 })).status, 200);
});

test("geçersiz gövde: JSON değil / branchId yok / items yok / şube yok", async () => {
  const raw = "{bozuk";
  assert.equal((await syncMenuCore(db(), SECRET, raw, undefined, NOW)).status, 400);
  assert.equal((await sync({ items: [] })).status, 400);
  assert.equal((await sync({ branchId: "b1" })).status, 400);
  assert.equal((await sync({ branchId: "yok", items: [] })).status, 404);
});

// ───────── eşitleme ─────────
test("tam eşitleme: ekle, güncelle, listede olmayanı pasifleştir (silme yok); tek audit kaydı ve sayılar", async () => {
  let r = await sync({ branchId: "b1", items: [item("1"), item("2", { istasyon: "bar" }), item("3")] });
  assert.equal(r.status, 200);
  assert.deepEqual({ e: r.body.eklenen, g: r.body.guncellenen, p: r.body.pasiflesen }, { e: 3, g: 0, p: 0 });
  const d1 = (await menu().doc("1").get()).data()!;
  assert.deepEqual(
    { ad: d1.ad, fiyatKurus: d1.fiyatKurus, istasyon: d1.istasyon, kategori: d1.kategori, aktif: d1.aktif, sira: d1.sira },
    { ad: "Ürün 1", fiyatKurus: 1000, istasyon: "mutfak", kategori: "Ana", aktif: true, sira: 1 },
  );
  assert.ok(d1.wpUpdatedAt instanceof Timestamp);
  assert.equal(d1.tukendi, undefined, "senkron tukendi yazmaz");

  r = await sync({ branchId: "b1", items: [item("1", { fiyatKurus: 1500, ad: "Yeni Ad" }), item("2", { istasyon: "bar" }), item("4")] });
  assert.deepEqual({ e: r.body.eklenen, g: r.body.guncellenen, p: r.body.pasiflesen, d: r.body.degismeyen }, { e: 1, g: 1, p: 1, d: 1 });
  assert.equal((await menu().doc("1").get()).data()!.fiyatKurus, 1500);
  assert.equal((await menu().doc("3").get()).data()!.aktif, false);
  assert.equal((await menu().get()).size, 4, "silme yok");

  // aynı liste tekrar: değişiklik yok
  r = await sync({ branchId: "b1", items: [item("1", { fiyatKurus: 1500, ad: "Yeni Ad" }), item("2", { istasyon: "bar" }), item("4")] });
  assert.deepEqual({ e: r.body.eklenen, g: r.body.guncellenen, p: r.body.pasiflesen }, { e: 0, g: 0, p: 0 });
  // pasif ürün yeniden listeye girerse aktifleşir
  r = await sync({ branchId: "b1", items: [item("3")] });
  assert.equal((await menu().doc("3").get()).data()!.aktif, true);

  const logs = await db().collection("audit_logs").get();
  assert.equal(logs.size, 4, "her başarılı senkron TEK kayıt");
  assert.ok(logs.docs.every((l) => l.data().action === "Menü Senkronlandı" && l.data().branchId === "b1"));
  assert.ok(logs.docs.some((l) => /eklenen: 1, güncellenen: 1, pasifleşen: 1/.test(l.data().details)));
});

test("tukendi / tukendiAt / tukendiUid senkronda korunur (güncellemede de pasifleştirmede de)", async () => {
  await sync({ branchId: "b1", items: [item("1"), item("2")] });
  const mark = { tukendi: true, tukendiAt: Timestamp.fromMillis(NOW), tukendiUid: "m1" };
  await menu().doc("1").update(mark);
  await menu().doc("2").update(mark);
  await sync({ branchId: "b1", items: [item("1", { fiyatKurus: 999 })] });
  const d1 = (await menu().doc("1").get()).data()!;
  assert.equal(d1.fiyatKurus, 999); assert.equal(d1.tukendi, true); assert.equal(d1.tukendiUid, "m1");
  const d2 = (await menu().doc("2").get()).data()!;
  assert.equal(d2.aktif, false); assert.equal(d2.tukendi, true);
});

test("şube sınırı: yalnızca gövdedeki şubenin menüsü değişir", async () => {
  await sync({ branchId: "b2", items: [item("x")] });
  await sync({ branchId: "b1", items: [item("1")] });
  await sync({ branchId: "b1", items: [] }); // b1 tamamen pasif
  assert.equal((await menu("b2").doc("x").get()).data()!.aktif, true);
  assert.equal((await menu("b1").doc("1").get()).data()!.aktif, false);
});

test("geçersiz ürünler atlanır ve cevapta listelenir (istasyonsuz, fiyat ondalık, tekrarlanan id); sayısal id kabul", async () => {
  const r = await sync({ branchId: "b1", items: [
    item("1"), item("2", { istasyon: undefined }), item("3", { fiyatKurus: 10.5 }), item("1"), { ...item("x"), id: 77 },
    item("a/b"),
  ] });
  assert.equal(r.status, 200);
  const atlanan = r.body.atlanan as Array<{ id: string; neden: string }>;
  assert.deepEqual(atlanan.map((a) => a.id), ["2", "3", "1", "a/b"]);
  assert.match(atlanan[0].neden, /istasyon/);
  assert.equal((await menu().doc("2").get()).exists, false);
  assert.equal((await menu().doc("77").get()).exists, true);
});

// ───────── setItemSoldOut ─────────
test("setItemSoldOut: müdür kendi şubesi, admin her şube; tukendi+tukendiAt+tukendiUid; audit yok", async () => {
  await sync({ branchId: "b1", items: [item("1")] });
  await sync({ branchId: "b2", items: [item("9")] });
  const auditBefore = (await db().collection("audit_logs").get()).size;
  await setItemSoldOutCore(deps(), "m1", { itemId: "1", tukendi: true });
  let d = (await menu().doc("1").get()).data()!;
  assert.equal(d.tukendi, true); assert.equal(d.tukendiUid, "m1"); assert.ok(d.tukendiAt instanceof Timestamp);
  await setItemSoldOutCore(deps(), "admin", { branchId: "b2", itemId: "9", tukendi: true });
  await setItemSoldOutCore(deps(), "admin", { branchId: "b1", itemId: "1", tukendi: false });
  d = (await menu().doc("1").get()).data()!;
  assert.equal(d.tukendi, false); assert.equal(d.tukendiUid, "admin");
  assert.equal((await db().collection("audit_logs").get()).size, auditBefore);
});

test("setItemSoldOut reddeder: garson, mutfak başka istasyonun ürünü (F6), başka şube, şubesiz müdür, olmayan ürün, hatalı tukendi", async () => {
  await sync({ branchId: "b1", items: [item("1"), item("b", { istasyon: "bar" })] });
  await sync({ branchId: "b2", items: [item("9")] });
  await rejects(setItemSoldOutCore(deps(), undefined, { itemId: "1", tukendi: true }), "unauthenticated");
  await rejects(setItemSoldOutCore(deps(), "g1", { itemId: "1", tukendi: true }), "permission-denied");
  // F6: mutfak yalnızca kendi istasyonunun ürününü; bar ürünü "b" reddedilir.
  await rejects(setItemSoldOutCore(deps(), "k1", { itemId: "b", tukendi: true }), "permission-denied");
  await rejects(setItemSoldOutCore(deps(), "m1", { branchId: "b2", itemId: "9", tukendi: true }), "permission-denied");
  await rejects(setItemSoldOutCore(deps(), "m1", { itemId: "9", tukendi: true }), "not-found"); // b2 ürünü b1'de yok
  await rejects(setItemSoldOutCore(deps(), "mSubesiz", { itemId: "1", tukendi: true }), "failed-precondition");
  await rejects(setItemSoldOutCore(deps(), "m1", { itemId: "1", tukendi: "evet" }), "invalid-argument");
  await rejects(setItemSoldOutCore(deps(), "admin", { itemId: "1", tukendi: true }), "invalid-argument"); // admin şube vermeli
  assert.equal((await menu("b2").doc("9").get()).data()!.tukendi, undefined);
});

test(`setItemSoldOut oran sınırı: menu_{uid}, dakikada ${MENU_RATE.max}`, async () => {
  await sync({ branchId: "b1", items: [item("1")] });
  let t = NOW;
  const d = deps({ now: () => t });
  for (let i = 0; i < MENU_RATE.max; i++) await setItemSoldOutCore(d, "m1", { itemId: "1", tukendi: i % 2 === 0 });
  await rejects(setItemSoldOutCore(d, "m1", { itemId: "1", tukendi: true }), "resource-exhausted");
  assert.equal((await db().collection("rate_limits").doc(menuRateKey("m1")).get()).data()!.sayac, MENU_RATE.max);
  t += MENU_RATE.windowMs + 1;
  await setItemSoldOutCore(d, "m1", { itemId: "1", tukendi: true });
});

// ───────── seed-menu betiği ─────────
test("seed-menu: proje kimliği demo- değilse veya emülatör yoksa reddeder; demo projede yükler", () => {
  const script = new URL("../../../scripts/seed-menu/seed-menu.mjs", `file://${__filename}`).pathname;
  const env = { ...process.env };
  let r = spawnSync(process.execPath, [script, "--project", "qr-canli-proje"], { env, encoding: "utf8" });
  assert.equal(r.status, 2); assert.match(r.stderr, /demo- ile başlamıyor/);
  const noEmu = { ...env }; delete noEmu.FIRESTORE_EMULATOR_HOST;
  r = spawnSync(process.execPath, [script, "--project", PROJECT], { env: noEmu, encoding: "utf8" });
  assert.equal(r.status, 2); assert.match(r.stderr, /FIRESTORE_EMULATOR_HOST/);
  r = spawnSync(process.execPath, [script, "--project", PROJECT, "--branch", "b1"], { env, encoding: "utf8" });
  assert.equal(r.status, 0, r.stderr);
});
