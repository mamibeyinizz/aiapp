// KVKK: işletme verisi silme (deleteBranchData), dışa aktarma (exportBranchData, exportStaffData). Emülatör (demo-qrservis).
import { test, beforeEach, before } from "node:test";
import assert from "node:assert/strict";
import { getAuth } from "firebase-admin/auth";
import { getFirestore, Timestamp } from "firebase-admin/firestore";
import { initEmulatorApp, clearEmulators, rejects } from "./helpers";
import {
  deleteBranchDataCore, silmeDevam, devamEdenSilmeler, branchDeletionSummaryCore, exportBranchDataCore, exportStaffDataCore,
  KAPSAM, SILME_ISLERI, SILME_KAYITLARI, DISA_SAYFA,
} from "../src/branchData";
import { GUN_MS } from "../src/retention";
import type { Deps } from "../src/staffUser";

before(() => initEmulatorApp());
const auth = () => getAuth();
const db = () => getFirestore();
const deps = (): Deps => ({ auth: auth(), db: db() });

const SUBELER = { b1: { ad: "Kafe A", isletmeKodu: "kafe-a" }, b2: { ad: "Kafe B", isletmeKodu: "kafe-b" } };
const KOLEKSIYONLAR = KAPSAM.map((k) => k.koleksiyon).filter((k) => k !== "users" && k !== "announcements");

async function tohumla() {
  const d = db();
  await d.collection("users").doc("admin").set({ rol: "admin", branchId: "", ad: "Admin", aktif: true });
  await auth().createUser({ uid: "admin" });
  for (const [b, s] of Object.entries(SUBELER)) {
    await d.collection("branches").doc(b).set({ ...s, aktif: true, keyEpoch: 3, keyEpochOncekiBitis: Timestamp.now(), siteUrl: "https://x" });
    await d.collection("isletmeKodlari").doc(s.isletmeKodu).set({ branchId: b });
    await d.collection("branches").doc(b).collection("menu").doc("m1").set({ ad: "Çay" });
    await d.collection("branches").doc(b).collection("meta").doc("menuStatus").set({ surum: 1 });
    for (const [uid, rol] of [[`${b}_mudur`, "mudur"], [`${b}_garson`, "garson"]]) {
      await d.collection("users").doc(uid).set({ rol, branchId: b, ad: uid, kullaniciAdi: uid, aktif: true });
      await auth().createUser({ uid });
    }
    for (const k of KOLEKSIYONLAR) for (let i = 0; i < 2; i++) await d.collection(k).doc(`${b}_${k}_${i}`).set({ branchId: b, createdAt: Timestamp.now() });
    await d.collection("shifts").doc(`${b}_shifts_0`).collection("molalar").doc("m").set({ x: 1 });
    await d.collection("announcements").doc(`${b}_duyuru`).set({ branchId: b });
    await d.collection("announcements").doc(`${b}_duyuru`).collection("reads").doc(`${b}_garson`).set({ okundu: true });
    await d.collection("announcements").doc(`${b}_dogrudan`).set({ branchId: "all", targetUserUid: `${b}_garson` });
  }
}
beforeEach(async () => { await clearEmulators(); await tohumla(); });

async function sayim(b: string) {
  const d = db();
  const out: Record<string, number> = {};
  for (const k of KAPSAM) out[k.koleksiyon] = (await d.collection(k.koleksiyon).where("branchId", "==", b).count().get()).data().count;
  out.menu = (await d.collection("branches").doc(b).collection("menu").count().get()).data().count;
  out.branch = (await d.collection("branches").doc(b).get()).exists ? 1 : 0;
  return out;
}

test("yetki ve onay: admin dışı ret; yanlış onay metni ret ve HİÇBİR şey silinmez", async () => {
  await rejects(deleteBranchDataCore(deps(), undefined, { branchId: "b1", onayMetni: "kafe-a" }), "unauthenticated");
  await rejects(deleteBranchDataCore(deps(), "b1_mudur", { branchId: "b1", onayMetni: "kafe-a" }), "permission-denied");
  await rejects(deleteBranchDataCore(deps(), "admin", { branchId: "b1", onayMetni: "Kafe-A" }), "invalid-argument");
  await rejects(deleteBranchDataCore(deps(), "admin", { branchId: "b1", onayMetni: "" }), "invalid-argument");
  await rejects(deleteBranchDataCore(deps(), "admin", { branchId: "b1", onayMetni: "kafe-b" }), "invalid-argument", /birebir/);
  await rejects(deleteBranchDataCore(deps(), "admin", { branchId: "yok", onayMetni: "x" }), "not-found");
  await rejects(deleteBranchDataCore(deps(), "admin", { branchId: "a/b", onayMetni: "x" }), "invalid-argument");
  assert.equal((await db().collection(SILME_ISLERI).count().get()).data().count, 0);
  assert.equal((await sayim("b1")).shifts, 2);
  await rejects(branchDeletionSummaryCore(deps(), "b1_mudur", { branchId: "b1" }), "permission-denied");
});

test("tam kapsam: b1'in her koleksiyonu + Auth silinir, kod işaretlenir, şube en son gider; b2'ye DOKUNULMAZ", async () => {
  const b2Once = await sayim("b2");
  const ozet = await branchDeletionSummaryCore(deps(), "admin", { branchId: "b1" });
  assert.equal(ozet.sayilar.users, 2);
  assert.equal(ozet.sayilar.orders, 2);
  const r = await deleteBranchDataCore(deps(), "admin", { branchId: "b1", onayMetni: "kafe-a" });
  assert.equal(r.bitti, true);
  const sonra = await sayim("b1");
  for (const [k, n] of Object.entries(sonra)) assert.equal(n, 0, `b1 ${k} kaldı`);
  assert.equal((await db().collection("announcements").doc("b1_dogrudan").get()).exists, false, "şube kullanıcısına doğrudan duyuru");
  assert.equal((await db().collection("announcements").doc("b1_duyuru").collection("reads").count().get()).data().count, 0);
  assert.equal((await db().collection("shifts").doc("b1_shifts_0").collection("molalar").count().get()).data().count, 0);
  for (const u of ["b1_mudur", "b1_garson"]) await assert.rejects(auth().getUser(u));
  const kod = (await db().collection("isletmeKodlari").doc("kafe-a").get()).data()!;
  assert.equal(kod.silindi, true);
  assert.ok(kod.silinmeZamani instanceof Timestamp);
  // b2 aynen
  assert.deepEqual(await sayim("b2"), b2Once);
  for (const u of ["b2_mudur", "b2_garson", "admin"]) assert.ok(await auth().getUser(u));
  assert.equal((await db().collection("announcements").doc("b2_dogrudan").get()).exists, true);
  assert.equal((await db().collection("isletmeKodlari").doc("kafe-b").get()).get("silindi"), undefined);
  // iş + kayıt (kişisel veri yok)
  const is = (await db().collection(SILME_ISLERI).doc("b1").get()).data()!;
  assert.equal(is.adim, "bitti");
  const k = (await db().collection(SILME_KAYITLARI).get()).docs.map((x) => x.data());
  assert.equal(k.length, 1);
  assert.deepEqual(Object.keys(k[0]).sort(), ["baslangic", "bitis", "branchId", "expireAt", "isletmeKodu", "koleksiyonBasinaSayilar", "yapanUid"]);
  assert.equal(k[0].koleksiyonBasinaSayilar.auth, 2);
  assert.equal(k[0].koleksiyonBasinaSayilar.users, 2);
  assert.equal(k[0].koleksiyonBasinaSayilar.orders, 2);
  assert.equal(k[0].koleksiyonBasinaSayilar.announcements, 2);
  assert.ok(!JSON.stringify(k[0]).includes("b1_garson"), "silme kaydında kişisel veri yok");
  assert.equal(Math.round((k[0].expireAt.toMillis() - k[0].bitis.toMillis()) / GUN_MS), 1825);
  // tekrar çağrı: bitti, yeni kayıt yok
  const t = await deleteBranchDataCore(deps(), "admin", { branchId: "b1", onayMetni: "kafe-a" });
  assert.equal(t.bitti, true);
  assert.equal((await db().collection(SILME_KAYITLARI).count().get()).data().count, 1);
});

test("adım a: şube pasif + keyEpoch hemen döner (önceki pencere ve siteUrl düşer) — ilk adımda kesilse bile", async () => {
  let t = 0;
  const r = await deleteBranchDataCore(deps(), "admin", { branchId: "b1", onayMetni: "Kafe A" }, { butceMs: 15, saat: () => (t += 10) });
  assert.equal(r.bitti, false);
  const b = (await db().collection("branches").doc("b1").get()).data()!;
  assert.deepEqual([b.aktif, b.keyEpoch, b.keyEpochOncekiBitis, b.siteUrl], [false, 4, undefined, undefined]);
});

test("yarıda kesilip yeniden çalıştırma: her bütçede ilerler, zamanlanmış devam bitirir; sonuç tam silmeyle aynı", async () => {
  // Çok sayfa: 900 çağrı
  const d = db();
  for (let i = 0; i < 900; i += 450) {
    const b = d.batch();
    for (let j = i; j < i + 450; j++) b.set(d.collection("calls").doc(`x${j}`), { branchId: "b1" });
    await b.commit();
  }
  const b2Once = await sayim("b2");
  let t = 0;
  const kisa = { butceMs: 35, saat: () => (t += 10) };
  const r1 = await deleteBranchDataCore(deps(), "admin", { branchId: "b1", onayMetni: "kafe-a" }, kisa);
  assert.equal(r1.bitti, false);
  const adimlar = [r1.adim];
  // Onay metni devamda da gerekir
  await rejects(deleteBranchDataCore(deps(), "admin", { branchId: "b1", onayMetni: "yanlis" }), "invalid-argument");
  for (let i = 0; i < 40; i++) {
    const r = await silmeDevam(deps(), "b1", kisa);
    adimlar.push(r.adim);
    if (r.bitti) break;
  }
  assert.ok(new Set(adimlar).size >= 3, `birden çok adımda kesildi: ${adimlar.join(",")}`);
  assert.equal((await db().collection(SILME_ISLERI).doc("b1").get()).get("adim"), "bitti");
  for (const [k, n] of Object.entries(await sayim("b1"))) assert.equal(n, 0, `b1 ${k} kaldı`);
  assert.deepEqual(await sayim("b2"), b2Once);
  const k = (await db().collection(SILME_KAYITLARI).get()).docs[0].data();
  assert.equal(k.koleksiyonBasinaSayilar.calls, 902, "kesintiler sayımı bozmaz");
  assert.equal((await db().collection(SILME_KAYITLARI).count().get()).data().count, 1);
});

test("zamanlanmış devam: bitmemiş işleri sürdürür, bitenlere dokunmaz", async () => {
  let t = 0;
  await deleteBranchDataCore(deps(), "admin", { branchId: "b1", onayMetni: "kafe-a" }, { butceMs: 15, saat: () => (t += 10) });
  const r = await devamEdenSilmeler(deps());
  assert.deepEqual(r, { b1: "bitti" });
  assert.deepEqual(await devamEdenSilmeler(deps()), {});
  assert.equal((await sayim("b1")).branch, 0);
});

test("exportBranchData: yalnız admin; orders/tickets/shifts sayfalı; yalnız o şube; shifts özet", async () => {
  await rejects(exportBranchDataCore(deps(), "b1_mudur", { branchId: "b1" }), "permission-denied");
  await rejects(exportBranchDataCore(deps(), "admin", { branchId: "b1", koleksiyon: "users" }), "invalid-argument");
  const d = db();
  const b = d.batch();
  for (let i = 0; i < DISA_SAYFA + 5; i++) b.set(d.collection("orders").doc(`o${String(i).padStart(3, "0")}`), { branchId: "b1", toplam: i, createdAt: Timestamp.now(), expireAt: Timestamp.now() });
  await b.commit();
  const s1 = await exportBranchDataCore(deps(), "admin", { branchId: "b1", koleksiyon: "orders" });
  assert.equal(s1.kayitlar.length, DISA_SAYFA);
  assert.ok(s1.sonraki);
  const s2 = await exportBranchDataCore(deps(), "admin", { branchId: "b1", koleksiyon: "orders", sonraki: s1.sonraki });
  assert.equal(s2.kayitlar.length, 7);
  assert.equal(s2.sonraki, null);
  const hepsi = [...s1.kayitlar, ...s2.kayitlar] as Record<string, unknown>[];
  assert.ok(hepsi.every((x) => x.branchId === "b1" && typeof x.createdAt === "string" && !("expireAt" in x)));
  await d.collection("shifts").doc("b1_shifts_0").update({ garsonUid: "g", garsonAd: "G", gizli: "x" });
  const sh = await exportBranchDataCore(deps(), "admin", { branchId: "b1", koleksiyon: "shifts" });
  const s0 = (sh.kayitlar as Record<string, unknown>[]).find((x) => x.id === "b1_shifts_0")!;
  assert.equal(s0.garsonAd, "G");
  assert.equal("gizli" in s0, false, "shifts yalnız özet alanlar");
  assert.equal((await exportBranchDataCore(deps(), "admin", { branchId: "b1", koleksiyon: "tickets" })).kayitlar.length, 2);
});

test("exportStaffData: admin herkes, müdür kendi şubesi personeli; kapsam: users (fcmToken yok), vardiya+mola, çağrı sayısı, olaylar", async () => {
  const d = db();
  await d.collection("users").doc("b1_garson").update({ fcmToken: "tok" });
  await d.collection("shifts").doc("v1").set({ garsonUid: "b1_garson", branchId: "b1", baslangic: Timestamp.now() });
  await d.collection("shifts").doc("v1").collection("molalar").doc("m").set({ baslangic: Timestamp.now() });
  await d.collection("calls").doc("c").set({ branchId: "b1", onaylayanUid: "b1_garson" });
  await d.collection("kullaniciOlaylari").doc("o").set({ hedefUid: "b1_garson", olay: "rol" });
  const r = await exportStaffDataCore(deps(), "b1_mudur", { uid: "b1_garson" });
  assert.equal((r.kullanici as Record<string, unknown>).kullaniciAdi, "b1_garson");
  assert.equal("fcmToken" in (r.kullanici as object), false);
  assert.equal(r.vardiyalar.length, 1);
  assert.equal((r.vardiyalar[0] as { molalar: unknown[] }).molalar.length, 1);
  assert.equal(r.onayladigiCagri, 1);
  assert.equal(r.olaylar.length, 1);
  assert.ok(await exportStaffDataCore(deps(), "admin", { uid: "b2_mudur" }));
  await rejects(exportStaffDataCore(deps(), "b1_mudur", { uid: "b2_garson" }), "permission-denied");
  await rejects(exportStaffDataCore(deps(), "b1_mudur", { uid: "admin" }), "permission-denied");
  await rejects(exportStaffDataCore(deps(), "b1_garson", { uid: "b1_garson" }), "permission-denied");
  await rejects(exportStaffDataCore(deps(), "admin", { uid: "yok" }), "not-found");
});
