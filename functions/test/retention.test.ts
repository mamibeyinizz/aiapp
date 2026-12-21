// KVKK saklama: TTL alanları + zamanlanmış süpürücü (sayfalama, kaldığı yerden devam). Emülatör (demo-qrservis).
import { test, beforeEach, before } from "node:test";
import assert from "node:assert/strict";
import { getAuth } from "firebase-admin/auth";
import { getFirestore, Timestamp } from "firebase-admin/firestore";
import { initEmulatorApp, clearEmulators } from "./helpers";
import { saklamaSupur, POLITIKALAR, TTL_ALANLARI, expireAt, GUN_MS, politika } from "../src/retention";
import { consumeRateLimit } from "../src/staffUser";
import { revokeStaffSessionsCore } from "../src/userAdmin";

before(() => initEmulatorApp());
beforeEach(() => clearEmulators());
const db = () => getFirestore();
const NOW = 1_800_000_000_000;
const eski = (gun: number) => Timestamp.fromMillis(NOW - gun * GUN_MS);

test("politika tablosu: istenen süreler; TTL alanları listesi", () => {
  const g = Object.fromEntries(POLITIKALAR.map((p) => [p.koleksiyon, p.gun]));
  assert.deepEqual(
    [g.calls, g.orders, g.tickets, g.shifts, g.kullaniciOlaylari, g.siteAnahtarOlaylari, g.pairings, g.call_dedup, g.rate_limits, g.silmeKayitlari, g.announcements, g.audit_logs, g.daily_tasks],
    [90, 365, 365, 730, 730, 730, 1, 1, 1, 1825, 365, 730, 365],
  );
  assert.equal(politika("shifts").yontem, "supurme", "istemci yazar → TTL değil süpürme");
  assert.ok(TTL_ALANLARI.includes("calls.expireAt") && !TTL_ALANLARI.includes("shifts.expireAt"));
  assert.equal(expireAt("calls", NOW).toMillis(), NOW + 90 * GUN_MS);
  assert.throws(() => expireAt("yok", NOW));
});

test("TTL yazım noktaları: rate_limits (pencere + 1 gün) ve kullaniciOlaylari (2 yıl)", async () => {
  await consumeRateLimit(db(), "k1", NOW);
  assert.equal((await db().collection("rate_limits").doc("k1").get()).get("expireAt").toMillis(), NOW + GUN_MS);
  await db().collection("users").doc("a").set({ rol: "admin", branchId: "", ad: "A", aktif: true });
  await db().collection("users").doc("g").set({ rol: "garson", branchId: "b1", ad: "G", kullaniciAdi: "g", aktif: true });
  await getAuth().createUser({ uid: "g" });
  await revokeStaffSessionsCore({ auth: getAuth(), db: db() }, "a", { targetUid: "g" });
  const o = (await db().collection("kullaniciOlaylari").get()).docs[0].data();
  assert.equal(Math.round((o.expireAt.toMillis() - Date.now()) / GUN_MS), 730);
});

test("süpürücü: yalnız süresi dolanları siler (sınır, alt koleksiyon, eksik zaman alanı kalır)", async () => {
  const d = db();
  await d.collection("calls").doc("eski").set({ createdAt: eski(91) });
  await d.collection("calls").doc("yeni").set({ createdAt: eski(89) });
  await d.collection("calls").doc("zamansiz").set({ branchId: "b1" });
  await d.collection("orders").doc("o").set({ createdAt: eski(366) });
  await d.collection("orders").doc("o2").set({ createdAt: eski(300) });
  await d.collection("shifts").doc("s").set({ baslangic: eski(731) });
  await d.collection("shifts").doc("s").collection("molalar").doc("m").set({ x: 1 });
  await d.collection("shifts").doc("s2").set({ baslangic: eski(700) });
  await d.collection("rate_limits").doc("r").set({ pencereBaslangic: eski(2) });
  const r = await saklamaSupur(d, NOW);
  assert.equal(r.bitti, true);
  assert.deepEqual(r.silinen, { calls: 1, orders: 1, shifts: 1, rate_limits: 1 });
  const ids = async (k: string) => (await d.collection(k).get()).docs.map((x) => x.id).sort();
  assert.deepEqual(await ids("calls"), ["yeni", "zamansiz"]);
  assert.deepEqual(await ids("orders"), ["o2"]);
  assert.deepEqual(await ids("shifts"), ["s2"]);
  assert.equal((await d.collection("shifts").doc("s").collection("molalar").get()).size, 0, "molalar da silinir");
});

test("süpürücü: 400'lük sayfalar; süre bütçesi dolunca durur, sonraki çalışma kaldığı koleksiyondan sürer", async () => {
  const d = db();
  for (let i = 0; i < 950; i += 475) {
    const b = d.batch();
    for (let j = i; j < Math.min(i + 475, 950); j++) b.set(d.collection("calls").doc(`c${j}`), { createdAt: eski(100) });
    await b.commit();
  }
  await d.collection("tickets").doc("t").set({ createdAt: eski(400) });
  // Sahte saat: her okumada 10 sn ilerler → 25 sn bütçe 2 sayfadan sonra biter.
  let t = 0;
  const r1 = await saklamaSupur(d, NOW, 25_000, () => (t += 10_000));
  assert.equal(r1.bitti, false);
  assert.equal(r1.sira, POLITIKALAR.findIndex((p) => p.koleksiyon === "calls"));
  assert.equal((await d.collection("calls").count().get()).data().count, 950 - r1.silinen.calls);
  assert.ok(r1.silinen.calls >= 400 && r1.silinen.calls % 400 === 0, "sayfa = 400");
  assert.equal((await d.collection("sistem").doc("saklamaSupurme").get()).get("sira"), r1.sira);
  const r2 = await saklamaSupur(d, NOW);
  assert.equal(r2.bitti, true);
  assert.equal(r1.silinen.calls + r2.silinen.calls, 950);
  assert.equal(r2.silinen.tickets, 1);
  assert.equal((await d.collection("calls").count().get()).data().count, 0);
  assert.equal((await d.collection("sistem").doc("saklamaSupurme").get()).get("sira"), 0);
});

test("süpürücü: announcements (+reads) 365, audit_logs 730, daily_tasks 365 gün; istemci yazdığı için TTL değil", async () => {
  const d = db();
  for (const k of ["announcements", "audit_logs", "daily_tasks"]) assert.equal(politika(k).yontem, "supurme");
  await d.collection("announcements").doc("a1").set({ createdAt: eski(366) });
  await d.collection("announcements").doc("a1").collection("reads").doc("u").set({ uid: "u" });
  await d.collection("announcements").doc("a2").set({ createdAt: eski(364) });
  await d.collection("audit_logs").doc("l1").set({ createdAt: eski(731) });
  await d.collection("audit_logs").doc("l2").set({ createdAt: eski(729) });
  await d.collection("daily_tasks").doc("t1").set({ createdAt: eski(366) });
  await d.collection("daily_tasks").doc("t2").set({ createdAt: eski(10) });
  const r = await saklamaSupur(d, NOW);
  assert.deepEqual(r.silinen, { announcements: 1, audit_logs: 1, daily_tasks: 1 });
  const ids = async (k: string) => (await d.collection(k).get()).docs.map((x) => x.id);
  assert.deepEqual([await ids("announcements"), await ids("audit_logs"), await ids("daily_tasks")], [["a2"], ["l2"], ["t2"]]);
  assert.equal((await d.collection("announcements").doc("a1").collection("reads").get()).size, 0);
});
