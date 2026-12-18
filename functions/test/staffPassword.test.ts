// updateStaffPassword çekirdeği — Auth + Firestore EMÜLATÖRÜ (demo-qrservis).
import { test, beforeEach, before } from "node:test";
import assert from "node:assert/strict";
import { initializeApp } from "firebase-admin/app";
import { getAuth } from "firebase-admin/auth";
import { getFirestore, Timestamp } from "firebase-admin/firestore";
import { updateStaffPasswordCore, passwordRateKey, type UpdateStaffPasswordInput } from "../src/staffPassword";
import { RATE_LIMIT_MAX, RATE_LIMIT_WINDOW_MS, EMAIL_DOMAIN, type Deps } from "../src/staffUser";

const PROJECT = "demo-qrservis";
const fsHost = process.env.FIRESTORE_EMULATOR_HOST;
const authHost = process.env.FIREBASE_AUTH_EMULATOR_HOST;

before(() => {
  assert.ok(fsHost && authHost, "Emülatör ortam değişkenleri yok: npm test ile çalıştırın (canlıya bağlanmaz).");
  initializeApp({ projectId: PROJECT });
});

const auth = () => getAuth();
const db = () => getFirestore();
const deps = (extra: Partial<Deps> = {}): Deps => ({ auth: auth(), db: db(), ...extra });

const USERS: Record<string, Record<string, unknown>> = {
  admin: { rol: "admin", branchId: "", ad: "Yönetici", kullaniciAdi: "admin" },
  m1: { rol: "mudur", branchId: "b1", ad: "Müdür 1", kullaniciAdi: "mudur1", aktif: true },
  m2: { rol: "mudur", branchId: "b2", ad: "Müdür 2", kullaniciAdi: "mudur2" },
  mYok: { rol: "mudur", ad: "Şubesiz", kullaniciAdi: "msubesiz" },
  mpasif: { rol: "mudur", branchId: "b1", ad: "Pasif", kullaniciAdi: "mpasif", aktif: false },
  g1: { rol: "garson", branchId: "b1", ad: "Garson 1", kullaniciAdi: "garson1" },
  k1: { rol: "mutfak", branchId: "b1", ad: "Mutfak 1", kullaniciAdi: "mutfak1" },
  bar2: { rol: "bar", branchId: "b2", ad: "Bar 2", kullaniciAdi: "bar2" },
};

beforeEach(async () => {
  await fetch(`http://${fsHost}/emulator/v1/projects/${PROJECT}/databases/(default)/documents`, { method: "DELETE" });
  await fetch(`http://${authHost}/emulator/v1/projects/${PROJECT}/accounts`, { method: "DELETE" });
  for (const [uid, u] of Object.entries(USERS)) {
    await db().collection("users").doc(uid).set(u);
    await auth().createUser({ uid, email: `${u.kullaniciAdi}@${EMAIL_DOMAIN}`, password: "eskisifre1" });
  }
});

const input = (o: UpdateStaffPasswordInput = {}): UpdateStaffPasswordInput => ({ targetUid: "g1", sifre: "yenisifre1", ...o });

async function rejects(p: Promise<unknown>, code: string) {
  await assert.rejects(p, (e: { code?: string }) => {
    assert.equal(e.code, code);
    return true;
  });
}

async function signIn(kullaniciAdi: string, password: string): Promise<number> {
  const res = await fetch(`http://${authHost}/identitytoolkit.googleapis.com/v1/accounts:signInWithPassword?key=fake`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ email: `${kullaniciAdi}@${EMAIL_DOMAIN}`, password, returnSecureToken: true }),
  });
  return res.status;
}

test("oturumsuz ve yetkisiz çağıranlar reddedilir", async () => {
  await rejects(updateStaffPasswordCore(deps(), undefined, input()), "unauthenticated");
  for (const uid of ["g1", "k1", "mpasif", "yok"]) {
    await rejects(updateStaffPasswordCore(deps(), uid, input({ targetUid: "bar2" })), "permission-denied");
  }
  assert.equal(await signIn("garson1", "eskisifre1"), 200);
});

test("admin herkesin şifresini değiştirir (müdür dahil); passwordUpdatedAt sunucu zamanı + audit", async () => {
  for (const target of ["g1", "m2", "bar2"]) {
    const r = await updateStaffPasswordCore(deps(), "admin", input({ targetUid: target }));
    assert.deepEqual(r, { success: true, kayitYazildi: true });
  }
  assert.equal(await signIn("garson1", "yenisifre1"), 200);
  assert.equal(await signIn("garson1", "eskisifre1"), 400);
  assert.equal(await signIn("mudur2", "yenisifre1"), 200);
  const u = (await db().collection("users").doc("g1").get()).data()!;
  assert.ok(u.passwordUpdatedAt instanceof Timestamp);
  assert.equal(u.rol, "garson", "diğer alanlar korunur");
  const logs = await db().collection("audit_logs").where("action", "==", "Şifre Güncellendi").get();
  assert.equal(logs.size, 3);
  const l = logs.docs.find((d) => d.data().branchId === "b1")!.data();
  assert.equal(l.actorUid, "admin");
  assert.ok(!JSON.stringify(l).includes("yenisifre1"), "şifre audit kaydına girmemeli");
});

test("müdür kendi şubesindeki garson/mutfak/bar/komi'nin şifresini değiştirir", async () => {
  await updateStaffPasswordCore(deps(), "m1", input({ targetUid: "g1" }));
  await updateStaffPasswordCore(deps(), "m1", input({ targetUid: "k1", sifre: "baska123" }));
  assert.equal(await signIn("mutfak1", "baska123"), 200);
  assert.ok((await db().collection("users").doc("k1").get()).data()!.passwordUpdatedAt instanceof Timestamp);
});

test("müdür: başka şube, müdür/admin hesabı ve kendi şifresi reddedilir", async () => {
  await rejects(updateStaffPasswordCore(deps(), "m1", input({ targetUid: "bar2" })), "permission-denied"); // başka şube
  await rejects(updateStaffPasswordCore(deps(), "m1", input({ targetUid: "m2" })), "permission-denied");   // başka müdür
  await rejects(updateStaffPasswordCore(deps(), "m1", input({ targetUid: "admin" })), "permission-denied");
  await rejects(updateStaffPasswordCore(deps(), "m1", input({ targetUid: "m1" })), "permission-denied");   // kendi
  await rejects(updateStaffPasswordCore(deps(), "admin", input({ targetUid: "admin" })), "permission-denied");
  assert.equal(await signIn("garson1", "eskisifre1"), 200);
  assert.equal((await db().collection("audit_logs").get()).size, 0);
});

test("şubesi olmayan müdür failed-precondition alır", async () => {
  await rejects(updateStaffPasswordCore(deps(), "mYok", input()), "failed-precondition");
});

test("doğrulama: kısa şifre, boş/hatalı hedef, olmayan kullanıcı", async () => {
  await rejects(updateStaffPasswordCore(deps(), "admin", input({ sifre: "12345" })), "invalid-argument");
  await rejects(updateStaffPasswordCore(deps(), "admin", input({ sifre: 123456 })), "invalid-argument");
  await rejects(updateStaffPasswordCore(deps(), "admin", input({ targetUid: "" })), "invalid-argument");
  await rejects(updateStaffPasswordCore(deps(), "admin", input({ targetUid: "a/b" })), "invalid-argument");
  await rejects(updateStaffPasswordCore(deps(), "admin", input({ targetUid: "yok" })), "not-found");
  assert.equal(await signIn("garson1", "eskisifre1"), 200);
});

test("Auth hesabı olmayan (yalnızca Firestore dokümanı) hedef not-found; kayıt yazılmaz", async () => {
  await db().collection("users").doc("hayalet").set({ rol: "garson", branchId: "b1", ad: "H", kullaniciAdi: "hayalet" });
  await rejects(updateStaffPasswordCore(deps(), "m1", input({ targetUid: "hayalet" })), "not-found");
  assert.equal((await db().collection("users").doc("hayalet").get()).data()!.passwordUpdatedAt, undefined);
});

test("Firestore yazımı başarısız olursa şifre ZATEN değişmiştir: success + kayitYazildi=false", async () => {
  const real = db();
  const failing = new Proxy(real, {
    get(target, prop, recv) {
      if (prop === "batch") {
        return () => new Proxy(target.batch(), {
          get(bt, bp) {
            if (bp === "commit") return async () => { throw new Error("yazma hatası (test)"); };
            const v = Reflect.get(bt, bp, bt);
            return typeof v === "function" ? v.bind(bt) : v;
          },
        });
      }
      const v = Reflect.get(target, prop, recv);
      return typeof v === "function" ? v.bind(target) : v;
    },
  });
  const r = await updateStaffPasswordCore({ auth: auth(), db: failing as typeof real }, "m1", input());
  assert.deepEqual(r, { success: true, kayitYazildi: false });
  assert.equal(await signIn("garson1", "yenisifre1"), 200);
});

test(`oran sınırı: ${RATE_LIMIT_MAX} değişiklik sonrası resource-exhausted; createStaffUser sayacından ayrı; pencere sıfırlar`, async () => {
  let t = 1_700_000_000_000;
  const d = deps({ now: () => t });
  for (let i = 0; i < RATE_LIMIT_MAX; i++) await updateStaffPasswordCore(d, "m1", input({ sifre: `sifre${i}xx` }));
  const rl = (await db().collection("rate_limits").doc(passwordRateKey("m1")).get()).data()!;
  assert.equal(rl.sayac, RATE_LIMIT_MAX);
  assert.ok(rl.pencereBaslangic instanceof Timestamp);
  await rejects(updateStaffPasswordCore(d, "m1", input()), "resource-exhausted");
  assert.equal((await db().collection("rate_limits").doc("m1").get()).exists, false, "createStaffUser sayacı etkilenmez");
  await updateStaffPasswordCore(d, "admin", input());
  t += RATE_LIMIT_WINDOW_MS + 1;
  await updateStaffPasswordCore(d, "m1", input());
  assert.equal((await db().collection("rate_limits").doc(passwordRateKey("m1")).get()).data()!.sayac, 1);
});
