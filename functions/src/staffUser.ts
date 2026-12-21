import { HttpsError } from "firebase-functions/v2/https";
import { expireAt } from "./retention";
import type { Auth } from "firebase-admin/auth";
import { FieldValue, Timestamp, type Firestore } from "firebase-admin/firestore";
import { ALAN_ADI, eposta, gecerli as kodGecerli, gosterim, normalize as kodNormalize } from "./isletmeKodu";

/** Uygulamanın tanıdığı roller (Roles.kt ile birebir). */
export const ROLES = ["admin", "mudur", "garson", "mutfak", "bar", "komi"] as const;
export type Role = (typeof ROLES)[number];

/** Müdürün kendi şubesinde oluşturabildiği roller (müdür/admin oluşturamaz). */
export const MANAGER_CREATABLE: readonly string[] = ["garson", "mutfak", "bar", "komi"];
/** Admin'in oluşturabildiği roller (admin hesabı bu yolla oluşturulmaz). */
export const ADMIN_CREATABLE: readonly string[] = ["mudur", ...MANAGER_CREATABLE];

/** Oran sınırı: çağıran başına pencere içinde en çok bu kadar oluşturma denemesi. */
export const RATE_LIMIT_MAX = 10;
export const RATE_LIMIT_WINDOW_MS = 10 * 60 * 1000;

/** Giriş ekranı e-posta eki (AppViewModel.login ile aynı; Faz D: isletmeKodu.ALAN_ADI). */
export const EMAIL_DOMAIN = ALAN_ADI;

const USERNAME_RE = /^[a-z0-9._-]{3,32}$/;

export interface CreateStaffUserInput {
  kullaniciAdi?: unknown;
  sifre?: unknown;
  rol?: unknown;
  ad?: unknown;
  branchId?: unknown;
}

export interface CreateStaffUserResult {
  success: true;
  uid: string;
  kullaniciAdi: string;
  rol: string;
  branchId: string;
  /** Faz D: şubenin işletme kodu (kodsuz şubede ""), oluşturulan Auth e-postası. */
  isletmeKodu: string;
  email: string;
}

export interface Deps {
  auth: Auth;
  db: Firestore;
  now?: () => number;
}

export const NO_BRANCH_MESSAGE = "Hesabınıza şube atanmamış. Yöneticinize başvurun.";

export interface Caller {
  role: "admin" | "mudur";
  branchId: string;
  actorName: string;
}

/**
 * Çağıranı doğrular: users/{uid} var, rol (yalnızca "rol" alanı, eski "role" TANINMAZ) admin|mudur,
 * `aktif` yoksa AKTİF sayılır (yalnızca açıkça false pasif). Müdürün branchId'si yoksa/boşsa
 * failed-precondition.
 */
export async function loadCaller(db: Firestore, callerUid: string): Promise<Caller> {
  const a = await loadActor(db, callerUid, ["admin", "mudur"], "Yönetici");
  return { role: a.role as "admin" | "mudur", branchId: a.branchId, actorName: a.actorName };
}

export interface Actor {
  role: string;
  branchId: string;
  actorName: string;
}

/**
 * Genel çağıran denetimi: users/{uid} var, `aktif != false` (alan yoksa aktif), `rol` ∈ [allowed]
 * (yalnızca "rol"; eski "role" tanınmaz). Admin dışındaki rollerde branchId yoksa failed-precondition.
 */
export async function loadActor(
  db: Firestore, uid: string, allowed: readonly string[], fallbackName = "Personel",
): Promise<Actor> {
  const snap = await db.collection("users").doc(uid).get();
  const d = snap.data();
  const role = typeof d?.rol === "string" ? d.rol : "";
  if (!snap.exists || d?.aktif === false || !allowed.includes(role)) {
    throw new HttpsError("permission-denied", "Bu işlem için yetkiniz yok.");
  }
  const branchId = str(d?.branchId);
  if (role !== "admin" && !branchId) throw new HttpsError("failed-precondition", NO_BRANCH_MESSAGE);
  return { role, branchId, actorName: str(d?.ad) || str(d?.kullaniciAdi) || fallbackName };
}

/** Girişte olduğu gibi: kırp + küçük harf. */
export function normalizeUsername(raw: unknown): string {
  return typeof raw === "string" ? raw.trim().toLowerCase() : "";
}

export function str(v: unknown): string {
  return typeof v === "string" ? v.trim() : "";
}

/**
 * users/{uid} dokümanı. Alanlar uygulamanın okuduklarıdır (AppViewModel: kullaniciAdi, rol, branchId,
 * ad, aktif, createdAt; fcmToken uygulama tarafından sonradan yazılır).
 */
export function buildUserDoc(p: { kullaniciAdi: string; rol: string; branchId: string; ad: string; isletmeKodu?: string }) {
  return {
    kullaniciAdi: p.kullaniciAdi,
    rol: p.rol,
    branchId: p.branchId,
    ad: p.ad,
    // Faz D: yalnız kodlu şubede; kullaniciAdi yalnız ad kalır. Alan yoksa eski (global) biçim.
    ...(p.isletmeKodu ? { isletmeKodu: p.isletmeKodu } : {}),
    aktif: true,
    createdAt: FieldValue.serverTimestamp(),
  };
}

/** audit_logs kaydı (AppViewModel.logAuditEvent ile aynı alanlar). */
export function buildAuditDoc(p: {
  branchId: string; actorUid: string; actorName: string; action: string; details: string;
}) {
  return { ...p, createdAt: FieldValue.serverTimestamp() };
}

/** Oran sınırı sayacı: rate_limits/{uid} = { pencereBaslangic: Timestamp, sayac: number }. */
export interface RateLimit { max: number; windowMs: number; message: string }

export const STAFF_RATE: RateLimit = {
  max: RATE_LIMIT_MAX,
  windowMs: RATE_LIMIT_WINDOW_MS,
  message: "Çok fazla kullanıcı oluşturma denemesi. Lütfen birkaç dakika sonra tekrar deneyin.",
};

export async function consumeRateLimit(
  db: Firestore, key: string, nowMs: number, limit: RateLimit = STAFF_RATE,
): Promise<void> {
  const ref = db.collection("rate_limits").doc(key);
  await db.runTransaction(async (tx) => {
    const snap = await tx.get(ref);
    const d = snap.data();
    const start: number = d?.pencereBaslangic instanceof Timestamp ? d.pencereBaslangic.toMillis() : 0;
    const count: number = typeof d?.sayac === "number" ? d.sayac : 0;
    if (!snap.exists || nowMs - start >= limit.windowMs) {
      tx.set(ref, { pencereBaslangic: Timestamp.fromMillis(nowMs), sayac: 1, expireAt: expireAt("rate_limits", nowMs) });
      return;
    }
    if (count >= limit.max) {
      throw new HttpsError("resource-exhausted", limit.message);
    }
    tx.update(ref, { sayac: count + 1 });
  });
}

/**
 * Faz D: şubenin işletme kodu (istemci göndermez). Kodlu şubede kod geçerli ve isletmeKodlari/{kod}.branchId
 * bu şube olmalı; değilse failed-precondition (yanlış biçimde hesap/e-posta oluşmaz). Kodsuz şube → "".
 */
export async function subeKodu(db: Firestore, branchId: string, raw: unknown): Promise<string> {
  const kod = kodNormalize(raw);
  if (!kod) return "";
  const kodSnap = kodGecerli(kod) ? await db.collection("isletmeKodlari").doc(kod).get() : null;
  if (!kodSnap?.exists || kodSnap.get("branchId") !== branchId) {
    throw new HttpsError("failed-precondition", "Şubenin işletme kodu kaydı tutarsız. Yöneticinize başvurun.");
  }
  return kod;
}

/**
 * Ad çakışması (pasif hesaplar dahil; Auth e-postası ayrıca denetlenir). Kodlu: aynı kod + aynı şubedeki eski
 * biçimli aynı ad. Kodsuz: eski (global) ad alanı. [haricUid]: taşınan kullanıcının kendisi sayılmaz.
 */
export async function adCakisiyor(
  db: Firestore, kullaniciAdi: string, kod: string, branchId: string, haricUid = "",
): Promise<boolean> {
  const sameName = await db.collection("users").where("kullaniciAdi", "==", kullaniciAdi).get();
  return sameName.docs.some((d) => {
    if (d.id === haricUid) return false;
    const k = kodNormalize(d.get("isletmeKodu"));
    return kod ? k === kod || (!k && d.get("branchId") === branchId) : !k;
  });
}

/**
 * Çekirdek akış (callable sarmalayıcıdan bağımsız; emülatörde test edilir).
 * Sıra: kimlik → yetki → doğrulama → şube → oran sınırı → ad çakışması → Auth → (users + audit_logs) tek batch.
 * Batch başarısız olursa Auth kullanıcısı silinir.
 */
export async function createStaffUserCore(
  deps: Deps,
  callerUid: string | undefined,
  data: CreateStaffUserInput | undefined,
): Promise<CreateStaffUserResult> {
  const { auth, db } = deps;
  const nowMs = (deps.now ?? Date.now)();

  if (!callerUid) throw new HttpsError("unauthenticated", "Oturum bulunamadı. Lütfen tekrar giriş yapın.");

  const caller = await loadCaller(db, callerUid);
  const callerRole = caller.role;
  const callerBranch = caller.branchId;

  const input = data ?? {};
  const rol = typeof input.rol === "string" ? input.rol : "";
  const kullaniciAdi = normalizeUsername(input.kullaniciAdi);
  const ad = str(input.ad);
  const sifre = typeof input.sifre === "string" ? input.sifre : "";

  if (callerRole === "mudur") {
    if (!MANAGER_CREATABLE.includes(rol)) {
      throw new HttpsError("permission-denied", "Müdür yalnızca garson, mutfak, bar ve komi hesabı oluşturabilir.");
    }
  } else if (!ADMIN_CREATABLE.includes(rol)) {
    throw new HttpsError("invalid-argument", "Geçersiz rol.");
  }

  // Müdür: şube her zaman kendi şubesi (istemci başka şube gönderirse reddedilir).
  const requestedBranch = str(input.branchId);
  let branchId: string;
  if (callerRole === "mudur") {
    if (requestedBranch && requestedBranch !== callerBranch) {
      throw new HttpsError("permission-denied", "Yalnızca kendi şubenize kullanıcı ekleyebilirsiniz.");
    }
    branchId = callerBranch;
  } else {
    branchId = requestedBranch;
  }

  if (!USERNAME_RE.test(kullaniciAdi)) {
    throw new HttpsError("invalid-argument", "Kullanıcı adı 3-32 karakter olmalı; yalnızca küçük harf, rakam, nokta, tire ve alt çizgi kullanılabilir.");
  }
  if (ad.length < 1 || ad.length > 80) throw new HttpsError("invalid-argument", "Ad 1-80 karakter olmalı.");
  if (sifre.length < 6 || sifre.length > 128) throw new HttpsError("invalid-argument", "Şifre en az 6 karakter olmalı.");
  if (!branchId) throw new HttpsError("invalid-argument", "Şube seçilmelidir.");

  const branchSnap = await db.collection("branches").doc(branchId).get();
  if (!branchSnap.exists) throw new HttpsError("not-found", "Şube bulunamadı.");

  const isletmeKodu = await subeKodu(db, branchId, branchSnap.get("isletmeKodu"));

  await consumeRateLimit(db, callerUid, nowMs);

  if (await adCakisiyor(db, kullaniciAdi, isletmeKodu, branchId)) {
    throw new HttpsError("already-exists", "Bu kullanıcı adı zaten kullanılıyor.");
  }

  const email = eposta(kullaniciAdi, isletmeKodu);
  let uid: string;
  try {
    const created = await auth.createUser({
      email,
      password: sifre,
      displayName: ad,
    });
    uid = created.uid;
  } catch (e) {
    const code = (e as { code?: string }).code ?? "";
    if (code === "auth/email-already-exists") {
      throw new HttpsError("already-exists", "Bu kullanıcı adı zaten kullanılıyor.");
    }
    if (code === "auth/invalid-password" || code === "auth/weak-password") {
      throw new HttpsError("invalid-argument", "Şifre kabul edilmedi. Daha uzun bir şifre deneyin.");
    }
    console.error("createStaffUser: Auth oluşturma hatası", code);
    throw new HttpsError("internal", "Kullanıcı oluşturulamadı. Lütfen tekrar deneyin.");
  }

  try {
    const batch = db.batch();
    batch.set(db.collection("users").doc(uid), buildUserDoc({ kullaniciAdi, rol, branchId, ad, isletmeKodu }));
    batch.set(
      db.collection("audit_logs").doc(),
      buildAuditDoc({
        branchId,
        actorUid: callerUid,
        actorName: caller.actorName,
        action: "Personel Eklendi",
        details: `${ad} (${gosterim(kullaniciAdi, isletmeKodu)}) — rol: ${rol}`,
      }),
    );
    await batch.commit();
  } catch (e) {
    console.error("createStaffUser: Firestore yazma hatası, Auth kullanıcısı geri alınıyor", e);
    try {
      await auth.deleteUser(uid);
    } catch (e2) {
      console.error("createStaffUser: GERİ ALMA BAŞARISIZ, yetim Auth kullanıcısı:", uid, e2);
    }
    throw new HttpsError("internal", "Kullanıcı kaydedilemedi. Lütfen tekrar deneyin.");
  }

  return { success: true, uid, kullaniciAdi, rol, branchId, isletmeKodu, email };
}
