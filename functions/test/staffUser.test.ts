// createStaffUser çekirdeği — Auth + Firestore EMÜLATÖRÜ (demo-qrservis). Canlı Firebase'e bağlanmaz.
import { test, beforeEach, before } from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { initializeApp } from "firebase-admin/app";
import { getAuth } from "firebase-admin/auth";
import { getFirestore, Timestamp } from "firebase-admin/firestore";
import {
  createStaffUserCore, ROLES, RATE_LIMIT_MAX, RATE_LIMIT_WINDOW_MS, EMAIL_DOMAIN,
  type CreateStaffUserInput, type Deps,
} from "../src/staffUser";

const PROJECT = "demo-qrservis";
const fsHost = process.env.FIRESTORE_EMULATOR_HOST;
const authHost = process.env.FIREBASE_AUTH_EMULATOR_HOST;

before(() => {
  assert.ok(fsHost && authHost, "Emülatör ortam değişkenleri yok: npm test ile çalıştırın (canlıya bağlanmaz).");
  assert.ok(PROJECT.startsWith("demo-"));
  initializeApp({ projectId: PROJECT });
});

const auth = () => getAuth();
const db = () => getFirestore();
const deps = (extra: Partial<Deps> = {}): Deps => ({ auth: auth(), db: db(), ...extra });

beforeEach(async () => {
  await fetch(`http://${fsHost}/emulator/v1/projects/${PROJECT}/databases/(default)/documents`, { method: "DELETE" });
  await fetch(`http://${authHost}/emulator/v1/projects/${PROJECT}/accounts`, { method: "DELETE" });
  const d = db();
  await d.collection("branches").doc("b1").set({ ad: "Şube 1" });
  await d.collection("branches").doc("b2").set({ ad: "Şube 2" });
  await d.collection("users").doc("admin").set({ rol: "admin", branchId: "", ad: "Yönetici", kullaniciAdi: "admin", aktif: true });
  await d.collection("users").doc("m1").set({ rol: "mudur", branchId: "b1", ad: "Müdür 1", kullaniciAdi: "mudur1", aktif: true });
  await d.collection("users").doc("g1").set({ rol: "garson", branchId: "b1", ad: "Garson 1", kullaniciAdi: "garson1", aktif: true });
  await d.collection("users").doc("k1").set({ rol: "mutfak", branchId: "b1", ad: "Mutfak 1", kullaniciAdi: "mutfak1", aktif: true });
  await d.collection("users").doc("mpasif").set({ rol: "mudur", branchId: "b1", ad: "Pasif", kullaniciAdi: "mpasif", aktif: false });
});

const input = (o: CreateStaffUserInput = {}): CreateStaffUserInput => ({
  kullaniciAdi: "yeni.kisi", sifre: "sifre123", rol: "garson", ad: "Yeni Kişi", branchId: "b1", ...o,
});

async function rejects(p: Promise<unknown>, code: string) {
  await assert.rejects(p, (e: { code?: string }) => {
    assert.equal(e.code, code);
    return true;
  });
}

async function authCount(): Promise<number> {
  return (await auth().listUsers()).users.length;
}

// ───────── yetki ─────────
test("oturumsuz çağrı reddedilir (unauthenticated)", async () => {
  await rejects(createStaffUserCore(deps(), undefined, input()), "unauthenticated");
});

test("garson / mutfak / pasif müdür / profilsiz kullanıcı çağıramaz (permission-denied)", async () => {
  for (const uid of ["g1", "k1", "mpasif", "yok"]) {
    await rejects(createStaffUserCore(deps(), uid, input()), "permission-denied");
  }
  assert.equal(await authCount(), 0);
});

test("müdür kendi şubesinde garson/mutfak/bar/komi oluşturur; doküman, Auth ve audit kaydı yazılır", async () => {
  for (const rol of ["garson", "mutfak", "bar", "komi"]) {
    const r = await createStaffUserCore(deps(), "m1", input({ kullaniciAdi: `u.${rol}`, rol, branchId: undefined }));
    assert.equal(r.success, true);
    assert.equal(r.branchId, "b1");
    const u = (await db().collection("users").doc(r.uid).get()).data()!;
    assert.equal(u.rol, rol);
    assert.equal(u.branchId, "b1");
    const au = await auth().getUser(r.uid);
    assert.equal(au.email, `u.${rol}@${EMAIL_DOMAIN}`);
  }
  const logs = await db().collection("audit_logs").where("branchId", "==", "b1").get();
  assert.equal(logs.size, 4);
  const l = logs.docs[0].data();
  assert.equal(l.actorUid, "m1");
  assert.equal(l.actorName, "Müdür 1");
  assert.equal(l.action, "Personel Eklendi");
  assert.ok(l.createdAt instanceof Timestamp);
});

test("müdür: müdür/admin oluşturamaz, başka şubeye oluşturamaz", async () => {
  await rejects(createStaffUserCore(deps(), "m1", input({ rol: "mudur" })), "permission-denied");
  await rejects(createStaffUserCore(deps(), "m1", input({ rol: "admin" })), "permission-denied");
  await rejects(createStaffUserCore(deps(), "m1", input({ branchId: "b2" })), "permission-denied");
  await rejects(createStaffUserCore(deps(), "m1", input({ rol: "yonetici" })), "permission-denied");
  assert.equal(await authCount(), 0);
  assert.equal((await db().collection("audit_logs").get()).size, 0);
});

test("admin her şubede müdür dahil tüm rolleri oluşturur; admin hesabı oluşturamaz; şube yoksa not-found", async () => {
  const r = await createStaffUserCore(deps(), "admin", input({ kullaniciAdi: "mudur.b2", rol: "mudur", branchId: "b2" }));
  assert.equal(r.branchId, "b2");
  assert.equal((await db().collection("users").doc(r.uid).get()).data()!.rol, "mudur");
  await createStaffUserCore(deps(), "admin", input({ kullaniciAdi: "bar.b2", rol: "bar", branchId: "b2" }));
  await rejects(createStaffUserCore(deps(), "admin", input({ rol: "admin" })), "invalid-argument");
  await rejects(createStaffUserCore(deps(), "admin", input({ branchId: "yok" })), "not-found");
  await rejects(createStaffUserCore(deps(), "admin", input({ branchId: "" })), "invalid-argument");
});

// ───────── doğrulama ─────────
test("geçersiz kullanıcı adı / şifre / ad reddedilir (invalid-argument)", async () => {
  for (const bad of ["ab", "a b c", "Ça", "x".repeat(33), "a@b.c", ""]) {
    await rejects(createStaffUserCore(deps(), "m1", input({ kullaniciAdi: bad })), "invalid-argument");
  }
  await rejects(createStaffUserCore(deps(), "m1", input({ sifre: "12345" })), "invalid-argument");
  await rejects(createStaffUserCore(deps(), "m1", input({ sifre: 123456 })), "invalid-argument");
  await rejects(createStaffUserCore(deps(), "m1", input({ ad: "   " })), "invalid-argument");
  assert.equal(await authCount(), 0);
});

// ───────── (b) küçük harf + trim ─────────
test("kullanıcı adı kırpılır ve küçük harfe çevrilir; farklı büyük/küçük yazım çakışır (already-exists)", async () => {
  const r = await createStaffUserCore(deps(), "m1", input({ kullaniciAdi: "  Ali.Veli  " }));
  assert.equal(r.kullaniciAdi, "ali.veli");
  assert.equal((await auth().getUser(r.uid)).email, `ali.veli@${EMAIL_DOMAIN}`);
  assert.equal((await db().collection("users").doc(r.uid).get()).data()!.kullaniciAdi, "ali.veli");
  await rejects(createStaffUserCore(deps(), "m1", input({ kullaniciAdi: "ALI.VELI" })), "already-exists");
  await rejects(createStaffUserCore(deps(), "m1", input({ kullaniciAdi: " ali.veli" })), "already-exists");
  assert.equal(await authCount(), 1);
});

// ───────── (d) pasif kullanıcının adı ─────────
test("müdür, devre dışı (aktif=false) kullanıcının adıyla yeni hesap açamaz (already-exists)", async () => {
  // Hem Firestore'da pasif doküman hem Auth hesabı olan durum
  const old = await createStaffUserCore(deps(), "m1", input({ kullaniciAdi: "eski.garson" }));
  await db().collection("users").doc(old.uid).update({ aktif: false });
  await rejects(createStaffUserCore(deps(), "m1", input({ kullaniciAdi: "eski.garson", rol: "mutfak" })), "already-exists");
  // Yalnızca pasif Firestore dokümanı kalmış (Auth hesabı silinmiş) durumu
  await db().collection("users").doc("hayalet").set({ rol: "garson", branchId: "b1", ad: "H", kullaniciAdi: "hayalet", aktif: false });
  await rejects(createStaffUserCore(deps(), "m1", input({ kullaniciAdi: "hayalet" })), "already-exists");
  // Yalnızca Auth hesabı kalmış (doküman yok) durumu
  await auth().createUser({ email: `sadece.auth@${EMAIL_DOMAIN}`, password: "sifre123" });
  await rejects(createStaffUserCore(deps(), "m1", input({ kullaniciAdi: "sadece.auth" })), "already-exists");
});

// ───────── geri alma ─────────
test("Firestore batch başarısız olursa Auth kullanıcısı silinir ve doküman/audit kalmaz", async () => {
  const real = db();
  const failing = new Proxy(real, {
    get(target, prop, recv) {
      if (prop === "batch") {
        return () => {
          const b = target.batch();
          return new Proxy(b, {
            get(bt, bp) {
              if (bp === "commit") return async () => { throw new Error("yazma hatası (test)"); };
              const v = Reflect.get(bt, bp, bt);
              return typeof v === "function" ? v.bind(bt) : v;
            },
          });
        };
      }
      const v = Reflect.get(target, prop, recv);
      return typeof v === "function" ? v.bind(target) : v;
    },
  });
  await rejects(createStaffUserCore({ auth: auth(), db: failing as typeof real }, "m1", input({ kullaniciAdi: "geri.al" })), "internal");
  assert.equal(await authCount(), 0, "Auth kullanıcısı geri silinmeli");
  const found = await real.collection("users").where("kullaniciAdi", "==", "geri.al").get();
  assert.ok(found.empty);
  assert.equal((await real.collection("audit_logs").get()).size, 0);
  // Aynı ad sonra yine oluşturulabilir
  await createStaffUserCore(deps(), "m1", input({ kullaniciAdi: "geri.al" }));
});

// ───────── oran sınırı ─────────
test(`oran sınırı: ${RATE_LIMIT_MAX} deneme sonrası resource-exhausted; rate_limits/{uid} sayacı; pencere sonunda sıfırlanır`, async () => {
  let t = 1_700_000_000_000;
  const d = deps({ now: () => t });
  for (let i = 0; i < RATE_LIMIT_MAX; i++) {
    await createStaffUserCore(d, "m1", input({ kullaniciAdi: `kisi.${i}` }));
  }
  const rl = (await db().collection("rate_limits").doc("m1").get()).data()!;
  assert.equal(rl.sayac, RATE_LIMIT_MAX);
  assert.ok(rl.pencereBaslangic instanceof Timestamp);
  await rejects(createStaffUserCore(d, "m1", input({ kullaniciAdi: "kisi.fazla" })), "resource-exhausted");
  // Başka çağıranın sayacı ayrı
  await createStaffUserCore(d, "admin", input({ kullaniciAdi: "admin.kisi" }));
  // Pencere dolunca sıfırlanır
  t += RATE_LIMIT_WINDOW_MS + 1;
  await createStaffUserCore(d, "m1", input({ kullaniciAdi: "kisi.yeni" }));
  assert.equal((await db().collection("rate_limits").doc("m1").get()).data()!.sayac, 1);
});

// ───────── uygulama sözleşmesi ─────────
test("yazılan users/{uid} dokümanı uygulamanın (AppViewModel/Models.kt) beklediği alanlarla birebir uyumlu", async () => {
  const r = await createStaffUserCore(deps(), "m1", input({ kullaniciAdi: "sozlesme", rol: "komi" }));
  const u = (await db().collection("users").doc(r.uid).get()).data()!;
  // AppViewModel: getString("kullaniciAdi"/"rol"/"branchId"/"ad"/"fcmToken"), getBoolean("aktif"), getTimestamp("createdAt")
  assert.deepEqual(Object.keys(u).sort(), ["ad", "aktif", "branchId", "createdAt", "kullaniciAdi", "rol"]);
  assert.equal(typeof u.kullaniciAdi, "string");
  assert.equal(u.kullaniciAdi, u.kullaniciAdi.trim().toLowerCase());
  assert.equal(typeof u.ad, "string");
  assert.equal(typeof u.branchId, "string");
  assert.equal(typeof u.aktif, "boolean");
  assert.equal(u.aktif, true);
  assert.ok(u.createdAt instanceof Timestamp);
  assert.equal(u.rol, "komi");
  assert.equal(u.rol, u.rol.toLowerCase());

  // Roles.kt ile aynı rol listesi (const val X = "x")
  const kt = readFileSync(new URL("../../../app/src/main/java/com/example/utils/Roles.kt", `file://${__filename}`), "utf8");
  const ktRoles = [...kt.matchAll(/const val [A-Z_]+ = "([a-z]+)"/g)].map((m) => m[1]).sort();
  assert.deepEqual(ktRoles, [...ROLES].sort());

  // Giriş akışı: uygulama kullaniciAdi@qrservis.local + şifre ile signInWithPassword yapar.
  const res = await fetch(`http://${authHost}/identitytoolkit.googleapis.com/v1/accounts:signInWithPassword?key=fake`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ email: `sozlesme@${EMAIL_DOMAIN}`, password: "sifre123", returnSecureToken: true }),
  });
  assert.equal(res.status, 200);
  assert.equal(((await res.json()) as { localId: string }).localId, r.uid);
});

// ───────── canlı veri biçimleri (F1.1-a) ─────────
test("müdürün branchId'si yoksa / boşsa / boşluksa failed-precondition + Türkçe mesaj", async () => {
  const d = db();
  await d.collection("users").doc("mYok").set({ rol: "mudur", ad: "Şubesiz", kullaniciAdi: "msubesiz" });
  await d.collection("users").doc("mBos").set({ rol: "mudur", branchId: "", ad: "Boş", kullaniciAdi: "mbos" });
  await d.collection("users").doc("mBosluk").set({ rol: "mudur", branchId: "   ", ad: "Boşluk", kullaniciAdi: "mbosluk" });
  await d.collection("users").doc("mTip").set({ rol: "mudur", branchId: 5, ad: "Tip", kullaniciAdi: "mtip" });
  for (const uid of ["mYok", "mBos", "mBosluk", "mTip"]) {
    await assert.rejects(createStaffUserCore(deps(), uid, input()), (e: { code?: string; message?: string }) => {
      assert.equal(e.code, "failed-precondition");
      assert.equal(e.message, "Hesabınıza şube atanmamış. Yöneticinize başvurun.");
      return true;
    });
  }
  assert.equal(await authCount(), 0);
  assert.equal((await d.collection("rate_limits").get()).size, 0, "reddedilen çağrı sayacı tüketmemeli");
});

test("aktif alanı olmayan çağıran AKTİF sayılır; yalnızca aktif=false pasiftir", async () => {
  await db().collection("users").doc("mEski").set({ rol: "mudur", branchId: "b1", ad: "Eski", kullaniciAdi: "meski" });
  const r = await createStaffUserCore(deps(), "mEski", input({ kullaniciAdi: "aktifsiz.cagiran" }));
  assert.equal(r.success, true);
  await rejects(createStaffUserCore(deps(), "mpasif", input({ kullaniciAdi: "pasif.cagiran" })), "permission-denied");
});

test("eski biçimli çağıran: yalnızca 'role' alanı olan (rol yok) hesap yetkisizdir", async () => {
  await db().collection("users").doc("eski").set({ role: "admin", uid: "eski", branchId: "b1", kullaniciAdi: "eski" });
  await rejects(createStaffUserCore(deps(), "eski", input({ kullaniciAdi: "x.eski" })), "permission-denied");
});

test("müdür dokümanında eski 'uid' alanı fazladan olsa da (rol+branchId geçerli) çalışır", async () => {
  await db().collection("users").doc("mUid").set({ rol: "mudur", branchId: "b1", uid: "mUid", kullaniciAdi: "muid" });
  const r = await createStaffUserCore(deps(), "mUid", input({ kullaniciAdi: "uid.alanli" }));
  assert.equal(r.branchId, "b1");
});

// ───────── Faz D: işletme kodu ad alanı ─────────
async function kodla(branchId: string, kod: string) {
  await db().collection("branches").doc(branchId).update({ isletmeKodu: kod });
  await db().collection("isletmeKodlari").doc(kod).set({ branchId });
}

test("Faz D: kodlu şubede e-posta ad+kod@, users.isletmeKodu yazılır, kullaniciAdi yalnız ad", async () => {
  await kodla("b1", "kafe-a");
  const r = await createStaffUserCore(deps(), "m1", input({ kullaniciAdi: "Mehmet", branchId: undefined }));
  assert.equal(r.email, `mehmet+kafe-a@${EMAIL_DOMAIN}`);
  assert.equal(r.isletmeKodu, "kafe-a");
  assert.equal((await auth().getUser(r.uid)).email, `mehmet+kafe-a@${EMAIL_DOMAIN}`);
  const d = (await db().collection("users").doc(r.uid).get()).data()!;
  assert.equal(d.kullaniciAdi, "mehmet");
  assert.equal(d.isletmeKodu, "kafe-a");
});

test("Faz D: farklı kodlu iki şubede aynı kullanıcı adı açılır; aynı kodda çakışır", async () => {
  await kodla("b1", "kafe-a");
  await kodla("b2", "kafe-b");
  const a = await createStaffUserCore(deps(), "admin", input({ kullaniciAdi: "mehmet", branchId: "b1" }));
  const b = await createStaffUserCore(deps(), "admin", input({ kullaniciAdi: "mehmet", branchId: "b2" }));
  assert.notEqual(a.email, b.email);
  await rejects(createStaffUserCore(deps(), "m1", input({ kullaniciAdi: "mehmet", branchId: undefined })), "already-exists");
  assert.equal(await authCount(), 2);
});

test("Faz D: kodsuz şube eski biçim (alan yazılmaz); kodlu 'mehmet' eski ad alanını işgal etmez", async () => {
  await kodla("b1", "kafe-a");
  await createStaffUserCore(deps(), "admin", input({ kullaniciAdi: "mehmet", branchId: "b1" }));
  const r = await createStaffUserCore(deps(), "admin", input({ kullaniciAdi: "mehmet", branchId: "b2" }));
  assert.equal(r.email, `mehmet@${EMAIL_DOMAIN}`);
  assert.equal(r.isletmeKodu, "");
  assert.equal((await db().collection("users").doc(r.uid).get()).data()!.isletmeKodu, undefined);
  // eski biçimde ikinci 'mehmet' yine çakışır
  await createStaffUserCore(deps(), "admin", input({ kullaniciAdi: "ayse", branchId: "b2" }));
  await rejects(createStaffUserCore(deps(), "admin", input({ kullaniciAdi: "ayse", branchId: "b2", rol: "bar" })), "already-exists");
});

test("Faz D: şube sonradan kod alınca aynı şubedeki eski biçimli adla kodlu hesap açılmaz", async () => {
  await createStaffUserCore(deps(), "m1", input({ kullaniciAdi: "eski.ad", branchId: undefined }));
  await kodla("b1", "kafe-a");
  await rejects(createStaffUserCore(deps(), "m1", input({ kullaniciAdi: "eski.ad", branchId: undefined })), "already-exists");
});

test("Faz D: kod kaydı yok/başka şubeye ait/geçersiz → failed-precondition, Auth hesabı açılmaz", async () => {
  await db().collection("branches").doc("b1").update({ isletmeKodu: "kafe-a" });
  await rejects(createStaffUserCore(deps(), "m1", input({ branchId: undefined })), "failed-precondition");
  await db().collection("isletmeKodlari").doc("kafe-a").set({ branchId: "b2" });
  await rejects(createStaffUserCore(deps(), "m1", input({ branchId: undefined })), "failed-precondition");
  await db().collection("branches").doc("b1").update({ isletmeKodu: "admin" });
  await db().collection("isletmeKodlari").doc("admin").set({ branchId: "b1" });
  await rejects(createStaffUserCore(deps(), "m1", input({ branchId: undefined })), "failed-precondition");
  assert.equal(await authCount(), 0);
});

test("Faz D: kodlu hesap kodlu e-postayla giriş yapar, eski biçimle yapamaz", async () => {
  await kodla("b1", "kafe-a");
  await createStaffUserCore(deps(), "m1", input({ kullaniciAdi: "giris", branchId: undefined }));
  const signIn = (email: string) => fetch(
    `http://${authHost}/identitytoolkit.googleapis.com/v1/accounts:signInWithPassword?key=fake`,
    { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ email, password: "sifre123", returnSecureToken: true }) },
  );
  assert.equal((await signIn(`giris+kafe-a@${EMAIL_DOMAIN}`)).status, 200);
  assert.notEqual((await signIn(`giris@${EMAIL_DOMAIN}`)).status, 200);
});
