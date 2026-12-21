// Admin turu — kullanıcı yönetimi callable'ları. Auth + Firestore EMÜLATÖRÜ (demo-qrservis); canlıya bağlanmaz.
import { test, beforeEach, before } from "node:test";
import assert from "node:assert/strict";
import { getAuth } from "firebase-admin/auth";
import { getFirestore, Timestamp } from "firebase-admin/firestore";
import { initEmulatorApp, clearEmulators, rejects, authHost } from "./helpers";
import {
  changeStaffRoleCore, moveStaffBranchCore, deleteStaffUserCore, revokeStaffSessionsCore, staffLastSignInCore,
  temizle, AKTIF_VARDIYA_ROL, bulkSetStaffActiveCore, TOPLU_LIMIT,
  anonimlestir,
} from "../src/userAdmin";
import { updateStaffPasswordCore } from "../src/staffPassword";
import type { Deps } from "../src/staffUser";

before(() => initEmulatorApp());
const auth = () => getAuth();
const db = () => getFirestore();
const deps = (): Deps => ({ auth: auth(), db: db() });

type U = { rol: string; branchId: string; kullaniciAdi: string; isletmeKodu?: string; ad?: string };
const KOD: Record<string, string> = { b1: "kafe-a", b2: "kafe-b" };
const USERS: Record<string, U> = {
  admin: { rol: "admin", branchId: "", kullaniciAdi: "admin" },
  admin2: { rol: "admin", branchId: "", kullaniciAdi: "admin2" },
  m1: { rol: "mudur", branchId: "b1", kullaniciAdi: "mudur1", isletmeKodu: "kafe-a" },
  m1b: { rol: "mudur", branchId: "b1", kullaniciAdi: "mudur1b", isletmeKodu: "kafe-a" },
  m2: { rol: "mudur", branchId: "b2", kullaniciAdi: "mudur2", isletmeKodu: "kafe-b" },
  g1: { rol: "garson", branchId: "b1", kullaniciAdi: "garson1", isletmeKodu: "kafe-a", ad: "Garson Bir" },
  k1: { rol: "mutfak", branchId: "b1", kullaniciAdi: "mutfak1", isletmeKodu: "kafe-a" },
  bar1: { rol: "bar", branchId: "b1", kullaniciAdi: "bar1", isletmeKodu: "kafe-a" },
  komi1: { rol: "komi", branchId: "b1", kullaniciAdi: "komi1", isletmeKodu: "kafe-a" },
  g2: { rol: "garson", branchId: "b2", kullaniciAdi: "garson2", isletmeKodu: "kafe-b" },
  eski: { rol: "garson", branchId: "b1", kullaniciAdi: "eski.garson" }, // kod öncesi (eski biçim) hesap
};
const email = (u: U) => `${u.kullaniciAdi}${u.isletmeKodu ? `+${u.isletmeKodu}` : ""}@qrservis.local`;

beforeEach(async () => {
  await clearEmulators();
  const d = db();
  for (const [b, k] of Object.entries(KOD)) {
    await d.collection("branches").doc(b).set({ ad: b, isletmeKodu: k });
    await d.collection("isletmeKodlari").doc(k).set({ branchId: b });
  }
  await d.collection("branches").doc("b3").set({ ad: "kodsuz" });
  for (const [uid, u] of Object.entries(USERS)) {
    await d.collection("users").doc(uid).set({ ...u, ad: u.ad ?? uid, aktif: true });
    await auth().createUser({ uid, email: email(u), password: "sifre123" });
  }
});

async function signIn(mail: string, password = "sifre123"): Promise<number> {
  const r = await fetch(`http://${authHost}/identitytoolkit.googleapis.com/v1/accounts:signInWithPassword?key=fake`, {
    method: "POST", headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ email: mail, password, returnSecureToken: true }),
  });
  return r.status;
}

async function acikVardiya(uid: string, id = `v_${uid}`) {
  const ref = db().collection("shifts").doc(id);
  await ref.set({ garsonUid: uid, branchId: USERS[uid].branchId, durum: "acik", baslangic: Timestamp.now(), molada: true });
  await ref.collection("molalar").doc("m1").set({ baslangic: Timestamp.now() });
  return ref;
}

async function olaylar() {
  return (await db().collection("kullaniciOlaylari").get()).docs.map((d) => d.data());
}

// ───────── yetki matrisi ─────────
test("yetki matrisi: çağıran (admin/müdür/garson) × hedef rol × şube", async () => {
  const hedefler: Array<[string, string, string]> = [
    // [hedefUid, rol, şube]
    ["m1b", "mudur", "aynı"], ["g1", "garson", "aynı"], ["k1", "mutfak", "aynı"], ["bar1", "bar", "aynı"],
    ["komi1", "komi", "aynı"], ["admin2", "admin", "-"], ["m2", "mudur", "başka"], ["g2", "garson", "başka"],
  ];
  const beklenen = (caller: string, rol: string, sube: string): string => {
    if (caller === "g1x") return "permission-denied";
    if (rol === "admin") return "permission-denied";
    if (caller === "admin") return "ok";
    // müdür (m1, b1)
    return sube === "aynı" && rol !== "mudur" ? "ok" : "permission-denied";
  };
  for (const caller of ["admin", "m1", "g1x"]) {
    const callerUid = caller === "g1x" ? "komi1" : caller; // saha rolü çağıran
    for (const [hedef, rol, sube] of hedefler) {
      if (hedef === callerUid) continue;
      const exp = beklenen(caller, rol, sube);
      const p = revokeStaffSessionsCore(deps(), callerUid, { targetUid: hedef });
      if (exp === "ok") assert.equal((await p).success, true, `${caller}→${hedef}`);
      else await rejects(p, exp);
    }
  }
  // kendi hesabı ve oturumsuz
  await rejects(revokeStaffSessionsCore(deps(), "admin", { targetUid: "admin" }), "permission-denied");
  await rejects(revokeStaffSessionsCore(deps(), "m1", { targetUid: "m1" }), "permission-denied");
  await rejects(revokeStaffSessionsCore(deps(), undefined, { targetUid: "g1" }), "unauthenticated");
  await rejects(revokeStaffSessionsCore(deps(), "admin", { targetUid: "yok" }), "not-found");
  await rejects(revokeStaffSessionsCore(deps(), "admin", { targetUid: "a/b" }), "invalid-argument");
});

test("yetki matrisi: yazan işlemler (rol, taşıma, silme) müdür ve garson için aynı kurala uyar", async () => {
  await rejects(changeStaffRoleCore(deps(), "m1", { targetUid: "g2", rol: "komi" }), "permission-denied");
  await rejects(changeStaffRoleCore(deps(), "m1", { targetUid: "m1b", rol: "garson" }), "permission-denied");
  await rejects(changeStaffRoleCore(deps(), "m1", { targetUid: "g1", rol: "mudur" }), "permission-denied");
  await rejects(changeStaffRoleCore(deps(), "komi1", { targetUid: "g1", rol: "bar" }), "permission-denied");
  await rejects(changeStaffRoleCore(deps(), "admin", { targetUid: "admin2", rol: "mudur" }), "permission-denied");
  await rejects(moveStaffBranchCore(deps(), "m1", { targetUid: "g1", branchId: "b2" }), "permission-denied");
  await rejects(deleteStaffUserCore(deps(), "m1", { targetUid: "g2", onayKullaniciAdi: "garson2" }), "permission-denied");
  await rejects(deleteStaffUserCore(deps(), "komi1", { targetUid: "g1", onayKullaniciAdi: "garson1" }), "permission-denied");
  await rejects(updateStaffPasswordCore(deps(), "m1", { targetUid: "m1b", sifre: "yenisifre1" }), "permission-denied");
  assert.equal((await olaylar()).length, 0);
});

// ───────── 2. rol ─────────
test("rol değiştir: admin garson→müdür, müdür garson→komi; aynı rol ve geçersiz rol reddedilir; olay yazılır", async () => {
  assert.equal((await changeStaffRoleCore(deps(), "admin", { targetUid: "g1", rol: "mudur" })).rol, "mudur");
  assert.equal((await db().collection("users").doc("g1").get()).get("rol"), "mudur");
  assert.equal((await changeStaffRoleCore(deps(), "m1", { targetUid: "k1", rol: "komi" })).rol, "komi");
  await rejects(changeStaffRoleCore(deps(), "admin", { targetUid: "bar1", rol: "bar" }), "invalid-argument");
  await rejects(changeStaffRoleCore(deps(), "admin", { targetUid: "bar1", rol: "admin" }), "invalid-argument");
  const o = (await olaylar()).filter((x) => x.olay === "rol");
  assert.equal(o.length, 2);
  const g = o.find((x) => x.hedefUid === "g1")!;
  assert.deepEqual([g.onceki, g.yeni, g.yapanUid, g.branchId], [{ rol: "garson" }, { rol: "mudur" }, "admin", "b1"]);
  assert.ok(g.zaman instanceof Timestamp);
});

test("rol değiştir: açık vardiyada önce uyarı (failed-precondition + aktifVardiya), onayla geçer; vardiya kapanmaz", async () => {
  const v = await acikVardiya("g1");
  await assert.rejects(changeStaffRoleCore(deps(), "m1", { targetUid: "g1", rol: "komi" }), (e: { code?: string; message?: string; details?: { aktifVardiya?: boolean } }) => {
    assert.equal(e.code, "failed-precondition");
    assert.equal(e.message, AKTIF_VARDIYA_ROL);
    assert.equal(e.details?.aktifVardiya, true);
    return true;
  });
  assert.equal((await db().collection("users").doc("g1").get()).get("rol"), "garson");
  await changeStaffRoleCore(deps(), "m1", { targetUid: "g1", rol: "komi", vardiyaUyarisiOnaylandi: true });
  assert.equal((await db().collection("users").doc("g1").get()).get("rol"), "komi");
  assert.equal((await v.get()).get("durum"), "acik");
});

test("rol değiştir: custom claim varsa güncellenir, yoksa eklenmez", async () => {
  await auth().setCustomUserClaims("g1", { rol: "garson", baska: 1 });
  await changeStaffRoleCore(deps(), "admin", { targetUid: "g1", rol: "bar" });
  assert.deepEqual((await auth().getUser("g1")).customClaims, { rol: "bar", baska: 1 });
  await changeStaffRoleCore(deps(), "admin", { targetUid: "k1", rol: "bar" });
  assert.equal((await auth().getUser("k1")).customClaims, undefined);
});

// ───────── 3. şube taşı ─────────
test("taşıma: kodlu→kodlu e-posta ad+yenikod olur, eski e-posta çalışmaz; kodsuz şubeye eski biçim", async () => {
  const r = await moveStaffBranchCore(deps(), "admin", { targetUid: "g1", branchId: "b2" });
  assert.deepEqual([r.branchId, r.isletmeKodu, r.epostaDegisti], ["b2", "kafe-b", true]);
  assert.equal((await auth().getUser("g1")).email, "garson1+kafe-b@qrservis.local");
  const d = (await db().collection("users").doc("g1").get()).data()!;
  assert.deepEqual([d.branchId, d.isletmeKodu, d.kullaniciAdi], ["b2", "kafe-b", "garson1"]);
  assert.equal(await signIn("garson1+kafe-b@qrservis.local"), 200);
  assert.notEqual(await signIn("garson1+kafe-a@qrservis.local"), 200);

  await moveStaffBranchCore(deps(), "admin", { targetUid: "g1", branchId: "b3" });
  assert.equal((await auth().getUser("g1")).email, "garson1@qrservis.local");
  assert.equal((await db().collection("users").doc("g1").get()).get("isletmeKodu"), undefined);
  const o = (await olaylar()).filter((x) => x.olay === "sube");
  assert.equal(o.length, 2);
  assert.ok(o.some((x) => x.onceki.email === "garson1+kafe-a@qrservis.local" && x.yeni.email === "garson1+kafe-b@qrservis.local"));
});

test("taşıma: eski biçimli hesap kodlu şubeye taşınınca kodlu biçime geçer", async () => {
  await moveStaffBranchCore(deps(), "admin", { targetUid: "eski", branchId: "b2" });
  assert.equal((await auth().getUser("eski")).email, "eski.garson+kafe-b@qrservis.local");
});

test("taşıma: hedefte aynı ad (kod içinde) → already-exists, e-posta ve belge değişmez; açık vardiya engeller; aynı şube/yok şube", async () => {
  await db().collection("users").doc("cakisan").set({ rol: "garson", branchId: "b2", kullaniciAdi: "garson1", isletmeKodu: "kafe-b" });
  await rejects(moveStaffBranchCore(deps(), "admin", { targetUid: "g1", branchId: "b2" }), "already-exists");
  assert.equal((await auth().getUser("g1")).email, "garson1+kafe-a@qrservis.local");
  assert.equal((await db().collection("users").doc("g1").get()).get("branchId"), "b1");
  await acikVardiya("k1");
  await rejects(moveStaffBranchCore(deps(), "admin", { targetUid: "k1", branchId: "b2" }), "failed-precondition");
  await rejects(moveStaffBranchCore(deps(), "admin", { targetUid: "bar1", branchId: "b1" }), "invalid-argument");
  await rejects(moveStaffBranchCore(deps(), "admin", { targetUid: "bar1", branchId: "yok" }), "not-found");
  assert.equal((await olaylar()).length, 0);
});

// ───────── 4. tam silme ─────────
test("tam silme: Auth + users silinir, açık vardiya ve mola kapanır; geçmiş vardiya ve çağrı kayıtları KALIR", async () => {
  const v = await acikVardiya("g1");
  await db().collection("shifts").doc("gecmis").set({ garsonUid: "g1", garsonAd: "Garson Bir", branchId: "b1", durum: "kapali", bitis: Timestamp.now() });
  await db().collection("shifts").doc("baskasi").set({ garsonUid: "k1", garsonAd: "Mutfak Bir", branchId: "b1", durum: "kapali" });
  await revokeStaffSessionsCore(deps(), "m1", { targetUid: "g1" }); // önceki olay: hedefAd anonimleşmeli
  await db().collection("calls").doc("c1").set({ branchId: "b1", onaylayanUid: "g1", onaylayanAd: "Garson Bir", durum: "tamamlandi" });
  await rejects(deleteStaffUserCore(deps(), "m1", { targetUid: "g1", onayKullaniciAdi: "garson" }), "invalid-argument");
  await rejects(deleteStaffUserCore(deps(), "m1", { targetUid: "g1" }), "invalid-argument");

  const r = await deleteStaffUserCore(deps(), "m1", { targetUid: "g1", onayKullaniciAdi: " Garson1 " });
  assert.deepEqual([r.authSilindi, r.kapatilanVardiya], [true, 1]);
  await assert.rejects(auth().getUser("g1"));
  assert.equal((await db().collection("users").doc("g1").get()).exists, false);
  const vd = (await v.get()).data()!;
  assert.equal(vd.durum, "kapali");
  assert.ok(vd.bitis instanceof Timestamp);
  assert.equal(vd.molada, false);
  assert.ok((await v.collection("molalar").doc("m1").get()).get("bitis") instanceof Timestamp);
  assert.equal((await db().collection("shifts").doc("gecmis").get()).exists, true);
  assert.equal((await db().collection("calls").doc("c1").get()).get("onaylayanAd"), "Silinmiş kullanıcı");
  assert.equal((await db().collection("calls").doc("c1").get()).get("onaylayanUid"), "g1");
  const o = (await olaylar()).find((x) => x.olay === "silme")!;
  assert.equal(o.onceki.kullaniciAdi, undefined, "silme olayında kullanıcı adı tutulmaz");
  assert.equal(o.onceki.ad, undefined);
  assert.equal(o.yeni.kapatilanVardiya, 1);
  // KVKK anonimleştirme: ad → "Silinmiş kullanıcı", uid kalır; başkasına dokunulmaz.
  const gecmis = (await db().collection("shifts").doc("gecmis").get()).data()!;
  assert.deepEqual([gecmis.garsonAd, gecmis.garsonUid], ["Silinmiş kullanıcı", "g1"]);
  assert.equal((await db().collection("shifts").doc("baskasi").get()).get("garsonAd"), "Mutfak Bir");
  for (const x of (await olaylar()).filter((x) => x.hedefUid === "g1")) assert.equal(x.hedefAd, "Silinmiş kullanıcı");
  assert.equal(await signIn("garson1+kafe-a@qrservis.local"), 400);
});

test("tam silme: Auth hesabı zaten yoksa belge yine silinir (yeniden deneme güvenli)", async () => {
  await auth().deleteUser("k1");
  const r = await deleteStaffUserCore(deps(), "admin", { targetUid: "k1", onayKullaniciAdi: "mutfak1" });
  assert.equal(r.authSilindi, false);
  assert.equal((await db().collection("users").doc("k1").get()).exists, false);
});

// ───────── 5. oturum ─────────
test("oturumları kapat: tokensValidAfterTime ileri alınır, users.oturumKapatildi sunucu zamanı", async () => {
  const once = (await auth().getUser("g1")).tokensValidAfterTime;
  await new Promise((r) => setTimeout(r, 1100));
  await revokeStaffSessionsCore(deps(), "m1", { targetUid: "g1" });
  const sonra = (await auth().getUser("g1")).tokensValidAfterTime;
  assert.ok(Date.parse(sonra!) > Date.parse(once!));
  assert.ok((await db().collection("users").doc("g1").get()).get("oturumKapatildi") instanceof Timestamp);
  assert.equal((await olaylar()).filter((x) => x.olay === "oturum").length, 1);
});

// ───────── 6. son giriş ─────────
test("son giriş: giriş yapan ms döner, hiç girmeyen null; müdür yalnız kendi şubesi; >100 uid reddedilir", async () => {
  // Emülatör hesap oluşturmayı da giriş sayabilir; bu yüzden giriş SONRASI değerin ilerlediği denetlenir.
  await db().collection("users").doc("hayalet").set({ rol: "garson", branchId: "b1", kullaniciAdi: "hayalet" });
  const once = (await staffLastSignInCore(deps(), "admin", { uids: ["g1"] })).sonGiris.g1 ?? 0;
  await new Promise((res) => setTimeout(res, 1100));
  assert.equal(await signIn("garson1+kafe-a@qrservis.local"), 200);
  const r = await staffLastSignInCore(deps(), "admin", { uids: ["g1", "k1", "g2", "yok", "hayalet"] });
  assert.equal(typeof r.sonGiris.g1, "number");
  assert.ok(r.sonGiris.g1! > once);
  assert.ok(Math.abs(r.sonGiris.g1! - Date.now()) < 60_000);
  assert.equal(r.sonGiris.hayalet, null, "Auth hesabı yok → null");
  assert.ok("g2" in r.sonGiris);
  assert.ok(!("yok" in r.sonGiris));
  const m = await staffLastSignInCore(deps(), "m1", { uids: ["g1", "g2"] });
  assert.deepEqual(Object.keys(m.sonGiris), ["g1"]);
  await rejects(staffLastSignInCore(deps(), "komi1", { uids: ["g1"] }), "permission-denied");
  await rejects(staffLastSignInCore(deps(), "admin", { uids: Array.from({ length: 101 }, (_, i) => `u${i}`) }), "invalid-argument");
});

// ───────── 7. denetim kaydında şifre yok ─────────
test("denetim kaydı: şifre değişikliği olay olarak yazılır; hiçbir olayda şifre değeri ya da şifre anahtarı yok", async () => {
  await updateStaffPasswordCore(deps(), "m1", { targetUid: "g1", sifre: "GizliSifre!42" });
  await changeStaffRoleCore(deps(), "admin", { targetUid: "k1", rol: "bar" });
  await revokeStaffSessionsCore(deps(), "admin", { targetUid: "bar1" });
  const o = await olaylar();
  const s = o.find((x) => x.olay === "sifre")!;
  assert.deepEqual([s.hedefUid, s.yapanUid, s.branchId, s.onceki, s.yeni], ["g1", "m1", "b1", null, null]);
  const json = JSON.stringify(o);
  assert.ok(!json.includes("GizliSifre!42"));
  assert.ok(!/"[^"]*(sifre|şifre|password|parola)[^"]*"\s*:/i.test(json), "şifre anahtarı yok");
  assert.deepEqual(temizle({ rol: "x", sifre: "a", yeniSifre: "b", password: "c" }), { rol: "x" });
});

// ───────── Admin turu kapanış ─────────

const pw = (targetUid: string) => ({ targetUid, sifre: "yeni123" });

test("updateStaffPassword: admin hedefi herkes için reddedilir; kendini hedefleme reddedilir", async () => {
  await rejects(updateStaffPasswordCore(deps(), "admin", pw("admin2")), "permission-denied", /Yönetici/);
  await rejects(updateStaffPasswordCore(deps(), "admin", pw("admin")), "permission-denied");
  await rejects(updateStaffPasswordCore(deps(), "m1", pw("m1")), "permission-denied");
  await rejects(updateStaffPasswordCore(deps(), "m1", pw("admin")), "permission-denied");
  assert.equal(await signIn(email(USERS.admin2)), 200, "admin2 şifresi değişmedi");
  const r = await updateStaffPasswordCore(deps(), "admin", pw("m1"));
  assert.equal(r.success, true);
});

test("bulkSetStaffActive: yetki matrisi, kısmi başarı ve satır sonuçları", async () => {
  await rejects(bulkSetStaffActiveCore(deps(), undefined, { uids: ["g1"], aktif: false }), "unauthenticated");
  await rejects(bulkSetStaffActiveCore(deps(), "g1", { uids: ["k1"], aktif: false }), "permission-denied");
  await rejects(bulkSetStaffActiveCore(deps(), "m1", { uids: ["g1"], aktif: "hayir" }), "invalid-argument");

  const r = await bulkSetStaffActiveCore(deps(), "m1", { uids: ["g1", "k1", "g1", "g2", "m1b", "admin", "m1", "yok", "a/b"], aktif: false });
  const by = Object.fromEntries(r.sonuc.map((x) => [x.uid, x]));
  assert.equal(r.basarili, 2);
  assert.equal(r.sonuc.length, 8, "tekrar eden uid tekilleşir");
  assert.equal(by.g1.ok, true); assert.equal(by.k1.ok, true);
  for (const u of ["g2", "m1b", "admin", "m1"]) assert.equal(by[u].kod, "permission-denied", u);
  assert.equal(by.yok.kod, "not-found");
  assert.equal(by["a/b"].kod, "invalid-argument");
  const aktif = async (u: string) => (await db().collection("users").doc(u).get()).get("aktif");
  assert.equal(await aktif("g1"), false); assert.equal(await aktif("k1"), false);
  assert.equal(await aktif("g2"), true); assert.equal(await aktif("m1b"), true);

  // admin: müdür dahil (admin hariç) her şube
  const a = await bulkSetStaffActiveCore(deps(), "admin", { uids: ["g2", "m1b", "admin2", "g1"], aktif: false });
  assert.deepEqual(a.sonuc.map((x) => [x.uid, x.ok, x.degisti ?? null]),
    [["g2", true, true], ["m1b", true, true], ["admin2", false, null], ["g1", true, false]]);
});

test("bulkSetStaffActive: 50 sınırı", async () => {
  const elli = Array.from({ length: TOPLU_LIMIT }, (_, i) => `x${i}`);
  const r = await bulkSetStaffActiveCore(deps(), "admin", { uids: elli, aktif: false });
  assert.equal(r.sonuc.length, 50);
  assert.ok(r.sonuc.every((x) => x.kod === "not-found"));
  await rejects(bulkSetStaffActiveCore(deps(), "admin", { uids: [...elli, "x50"], aktif: false }), "invalid-argument");
  await rejects(bulkSetStaffActiveCore(deps(), "admin", { uids: [], aktif: false }), "invalid-argument");
});

test("bulkSetStaffActive: her değişen kullanıcı için kullaniciOlaylari kaydı (önceki/yeni aktif)", async () => {
  await bulkSetStaffActiveCore(deps(), "m1", { uids: ["g1", "bar1", "g2"], aktif: false });
  await bulkSetStaffActiveCore(deps(), "m1", { uids: ["g1"], aktif: true });
  await bulkSetStaffActiveCore(deps(), "m1", { uids: ["g1"], aktif: true }); // değişmedi → kayıt yok
  const ol = (await db().collection("kullaniciOlaylari").where("olay", "==", "aktif").get()).docs.map((d) => d.data());
  assert.equal(ol.length, 3);
  const g1 = ol.filter((o) => o.hedefUid === "g1").sort((x, y) => Number(x.yeni.aktif) - Number(y.yeni.aktif));
  assert.deepEqual([g1[0].onceki, g1[0].yeni, g1[1].onceki, g1[1].yeni], [{ aktif: true }, { aktif: false }, { aktif: false }, { aktif: true }]);
  assert.ok(ol.every((o) => o.yapanUid === "m1" && o.branchId === "b1" && o.zaman instanceof Timestamp));
  assert.ok(!ol.some((o) => o.hedefUid === "g2"));
});

test("anonimlestir: iptal/audit/duyuru ad alanları → 'Silinmiş kullanıcı'; uid kalır; başka şube/kişi dokunulmaz", async () => {
  const d = db();
  await d.collection("calls").doc("i1").set({ branchId: "b1", durum: "iptal", iptalEdenAd: "Ayşe" });
  await d.collection("calls").doc("i2").set({ branchId: "b2", durum: "iptal", iptalEdenAd: "Ayşe" });
  await d.collection("calls").doc("i3").set({ branchId: "b1", durum: "iptal", iptalEdenAd: "Veli" });
  await d.collection("calls").doc("i4").set({ branchId: "b1", durum: "iptal", iptalEdenUid: "g1", iptalEdenAd: "Eski Ad" });
  await d.collection("calls").doc("i5").set({ branchId: "b1", durum: "iptal", iptalEdenUid: "g9", iptalEdenAd: "Ayşe" });
  await d.collection("tickets").doc("t1").set({ branchId: "b1", iptalEdenUid: "g1", iptalEdenAd: "Ayşe" });
  await d.collection("audit_logs").doc("l1").set({ branchId: "b1", actorUid: "g1", actorName: "Ayşe", details: "x" });
  await d.collection("audit_logs").doc("l2").set({ branchId: "b1", actorUid: "m1", actorName: "Müdür", details: "Ayşe (ayse@K1) — rol: garson" });
  await d.collection("audit_logs").doc("l3").set({ branchId: "b2", actorUid: "m2", actorName: "M2", details: "Ayşe eklendi" });
  await d.collection("audit_logs").doc("l4").set({ branchId: "b1", actorUid: "m1", actorName: "Müdür", details: "Ayşegül (aysegul@K1) — rol: garson" });
  await d.collection("announcements").doc("a1").set({ branchId: "b1", senderUid: "g1", senderName: "Ayşe" });
  await d.collection("announcements").doc("a2").set({ branchId: "b1", senderUid: "m1", senderName: "Müdür", targetUserUid: "g1", targetUserName: "Ayşe" });
  await anonimlestir(d, "g1", { ad: "Ayşe", branchId: "b1" });
  const g = async (k: string, id: string) => (await d.collection(k).doc(id).get()).data()!;
  const S = "Silinmiş kullanıcı";
  assert.equal((await g("calls", "i1")).iptalEdenAd, S);
  assert.equal((await g("calls", "i2")).iptalEdenAd, "Ayşe", "başka şube");
  assert.equal((await g("calls", "i3")).iptalEdenAd, "Veli");
  assert.equal((await g("calls", "i4")).iptalEdenAd, S, "uid ile eşleşir");
  assert.equal((await g("calls", "i5")).iptalEdenAd, "Ayşe", "aynı adlı başka kişi");
  assert.deepEqual([(await g("tickets", "t1")).iptalEdenAd, (await g("tickets", "t1")).iptalEdenUid], [S, "g1"]);
  assert.deepEqual([(await g("audit_logs", "l1")).actorName, (await g("audit_logs", "l1")).actorUid], [S, "g1"]);
  assert.equal((await g("audit_logs", "l2")).details, `${S} (ayse@K1) — rol: garson`);
  assert.equal((await g("audit_logs", "l2")).actorName, "Müdür");
  assert.equal((await g("audit_logs", "l3")).details, "Ayşe eklendi", "başka şube");
  assert.equal((await g("audit_logs", "l4")).details, "Ayşegül (aysegul@K1) — rol: garson", "kelime içinde geçen ad değişmez");
  assert.deepEqual([(await g("announcements", "a1")).senderName, (await g("announcements", "a1")).senderUid], [S, "g1"]);
  assert.deepEqual([(await g("announcements", "a2")).targetUserName, (await g("announcements", "a2")).senderName], [S, "Müdür"]);
  await anonimlestir(d, "g1", { ad: "Ayşe", branchId: "b1" }); // tekrar güvenli
});
