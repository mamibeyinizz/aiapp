/**
 * Admin turu — kullanıcı yönetimi callable seti (rol değiştir, şube taşı, tam silme, oturumları kapat, son giriş)
 * ve kullaniciOlaylari denetim kaydı. Şifre belirleme: staffPassword.ts (updateStaffPassword) aynı kayda yazar.
 *
 * Yetki (hepsi sunucuda): çağıran users/{uid} rol ∈ {admin, mudur}, aktif.
 *  - admin: admin olmayan herkesi hedefler (admin hesapları bu yolla yönetilmez).
 *  - müdür: yalnız kendi şubesindeki garson/mutfak/bar/komi; müdür/admin hedefleyemez; şube taşıyamaz.
 *  - kimse kendi hesabını hedefleyemez.
 * Şifre hiçbir kayda yazılmaz.
 */
import { expireAt } from "./retention";
import { HttpsError } from "firebase-functions/v2/https";
import { FieldValue, type DocumentData, type QueryDocumentSnapshot, type Firestore, type WriteBatch } from "firebase-admin/firestore";
import {
  ADMIN_CREATABLE, MANAGER_CREATABLE, adCakisiyor, consumeRateLimit, loadCaller, str, subeKodu,
  type Caller, type Deps, type RateLimit,
} from "./staffUser";
import { eposta, normalize as kodNormalize } from "./isletmeKodu";

export const USER_ADMIN_RATE: RateLimit = {
  max: 30,
  windowMs: 10 * 60 * 1000,
  message: "Çok fazla kullanıcı işlemi. Lütfen birkaç dakika sonra tekrar deneyin.",
};
export const userAdminRateKey = (uid: string) => `uadm_${uid}`;

export const AKTIF_VARDIYA_ROL =
  "Kullanıcının açık vardiyası var. Rol değişikliği vardiyayı kapatmaz; onaylayıp tekrar deneyin.";
export const AKTIF_VARDIYA_TASIMA = "Kullanıcının açık vardiyası var. Önce vardiyayı kapatın, sonra şubesini değiştirin.";

export type OlayTuru = "sifre" | "rol" | "sube" | "silme" | "oturum" | "aktif";

export interface Hedef {
  uid: string;
  data: DocumentData;
  rol: string;
  branchId: string;
  kullaniciAdi: string;
  ad: string;
  isletmeKodu: string;
}

// ───────── denetim kaydı ─────────

const YASAK_ANAHTAR = /sifre|şifre|password|parola/i;

/** onceki/yeni içinden şifre benzeri anahtarları atar (savunma: çağıran yanlışlıkla gönderse de kayda girmez). */
export function temizle(v: Record<string, unknown> | null | undefined): Record<string, unknown> | null {
  if (!v) return null;
  const out: Record<string, unknown> = {};
  for (const [k, x] of Object.entries(v)) if (!YASAK_ANAHTAR.test(k) && x !== undefined) out[k] = x;
  return out;
}

export function olayBelgesi(p: {
  hedefUid: string; hedefAd: string; olay: OlayTuru; branchId: string; yapanUid: string; yapanAd: string;
  onceki?: Record<string, unknown> | null; yeni?: Record<string, unknown> | null;
}) {
  return {
    hedefUid: p.hedefUid,
    hedefAd: p.hedefAd,
    olay: p.olay,
    onceki: temizle(p.onceki),
    yeni: temizle(p.yeni),
    yapanUid: p.yapanUid,
    yapanAd: p.yapanAd,
    branchId: p.branchId,
    zaman: FieldValue.serverTimestamp(),
    expireAt: expireAt("kullaniciOlaylari", Date.now()),
  };
}

export function olayYaz(db: Firestore, batch: WriteBatch, p: Parameters<typeof olayBelgesi>[0]) {
  batch.set(db.collection("kullaniciOlaylari").doc(), olayBelgesi(p));
}

// ───────── yetki ─────────

function hedefUidOku(raw: unknown): string {
  const uid = typeof raw === "string" ? raw.trim() : "";
  if (!uid || uid.includes("/") || uid.length > 128) throw new HttpsError("invalid-argument", "Geçersiz kullanıcı.");
  return uid;
}

/** Ortak hedef yetkisi (yukarıdaki tablo). */
export async function hedefYetkisi(db: Firestore, caller: Caller, callerUid: string, targetUid: string): Promise<Hedef> {
  if (targetUid === callerUid) throw new HttpsError("permission-denied", "Kendi hesabınızda bu işlemi yapamazsınız.");
  const snap = await db.collection("users").doc(targetUid).get();
  if (!snap.exists) throw new HttpsError("not-found", "Kullanıcı bulunamadı.");
  const data = snap.data() ?? {};
  const rol = typeof data.rol === "string" ? data.rol : "";
  const branchId = str(data.branchId);
  if (rol === "admin") throw new HttpsError("permission-denied", "Yönetici hesapları bu ekrandan yönetilemez.");
  if (caller.role === "mudur" && (branchId !== caller.branchId || !MANAGER_CREATABLE.includes(rol))) {
    throw new HttpsError("permission-denied", "Yalnızca kendi şubenizdeki garson, mutfak, bar ve komi hesaplarını yönetebilirsiniz.");
  }
  return {
    uid: targetUid, data, rol, branchId,
    kullaniciAdi: str(data.kullaniciAdi), ad: str(data.ad), isletmeKodu: kodNormalize(data.isletmeKodu),
  };
}

async function hazirla(deps: Deps, callerUid: string | undefined, rawTarget: unknown) {
  if (!callerUid) throw new HttpsError("unauthenticated", "Oturum bulunamadı. Lütfen tekrar giriş yapın.");
  const caller = await loadCaller(deps.db, callerUid);
  const targetUid = hedefUidOku(rawTarget);
  const hedef = await hedefYetkisi(deps.db, caller, callerUid, targetUid);
  return { caller, hedef, nowMs: (deps.now ?? Date.now)() };
}

const hedefAdi = (h: Hedef) => h.ad || h.kullaniciAdi || h.uid;

async function acikVardiyalar(db: Firestore, uid: string) {
  return (await db.collection("shifts").where("garsonUid", "==", uid).where("durum", "==", "acik").get()).docs;
}

// ───────── 2. rol değiştir ─────────

export interface ChangeRoleInput { targetUid?: unknown; rol?: unknown; vardiyaUyarisiOnaylandi?: unknown }

export async function changeStaffRoleCore(deps: Deps, callerUid: string | undefined, data: ChangeRoleInput | undefined) {
  const { auth, db } = deps;
  const { caller, hedef, nowMs } = await hazirla(deps, callerUid, data?.targetUid);
  const rol = typeof data?.rol === "string" ? data.rol : "";
  const izinli = caller.role === "mudur" ? MANAGER_CREATABLE : ADMIN_CREATABLE;
  if (!izinli.includes(rol)) {
    throw new HttpsError(caller.role === "mudur" ? "permission-denied" : "invalid-argument",
      caller.role === "mudur" ? "Müdür yalnızca garson, mutfak, bar ve komi rolü verebilir." : "Geçersiz rol.");
  }
  if (rol === hedef.rol) throw new HttpsError("invalid-argument", "Kullanıcı zaten bu rolde.");

  if (data?.vardiyaUyarisiOnaylandi !== true && (await acikVardiyalar(db, hedef.uid)).length > 0) {
    throw new HttpsError("failed-precondition", AKTIF_VARDIYA_ROL, { aktifVardiya: true });
  }
  await consumeRateLimit(db, userAdminRateKey(callerUid!), nowMs, USER_ADMIN_RATE);

  // Custom claim bugün kullanılmıyor; varsa (ileride) rol claim'i de güncellenir.
  try {
    const claims = (await auth.getUser(hedef.uid)).customClaims;
    if (claims && "rol" in claims) await auth.setCustomUserClaims(hedef.uid, { ...claims, rol });
  } catch (e) {
    if ((e as { code?: string }).code !== "auth/user-not-found") throw new HttpsError("internal", "Rol güncellenemedi.");
  }

  const batch = db.batch();
  batch.update(db.collection("users").doc(hedef.uid), { rol });
  olayYaz(db, batch, {
    hedefUid: hedef.uid, hedefAd: hedefAdi(hedef), olay: "rol", branchId: hedef.branchId,
    yapanUid: callerUid!, yapanAd: caller.actorName, onceki: { rol: hedef.rol }, yeni: { rol },
  });
  await batch.commit();
  return { success: true as const, rol };
}

// ───────── 3. şube taşı ─────────

export interface MoveBranchInput { targetUid?: unknown; branchId?: unknown }

export async function moveStaffBranchCore(deps: Deps, callerUid: string | undefined, data: MoveBranchInput | undefined) {
  const { auth, db } = deps;
  const { caller, hedef, nowMs } = await hazirla(deps, callerUid, data?.targetUid);
  if (caller.role !== "admin") throw new HttpsError("permission-denied", "Şube taşıma yalnızca yöneticidedir.");
  const yeniSube = str(data?.branchId);
  if (!yeniSube || yeniSube.includes("/")) throw new HttpsError("invalid-argument", "Şube seçilmelidir.");
  if (yeniSube === hedef.branchId) throw new HttpsError("invalid-argument", "Kullanıcı zaten bu şubede.");
  const subeSnap = await db.collection("branches").doc(yeniSube).get();
  if (!subeSnap.exists) throw new HttpsError("not-found", "Şube bulunamadı.");
  if ((await acikVardiyalar(db, hedef.uid)).length > 0) throw new HttpsError("failed-precondition", AKTIF_VARDIYA_TASIMA);

  const yeniKod = await subeKodu(db, yeniSube, subeSnap.get("isletmeKodu"));
  await consumeRateLimit(db, userAdminRateKey(callerUid!), nowMs, USER_ADMIN_RATE);

  let eskiEposta = "";
  let yeniEposta = "";
  const epostaDegisir = yeniKod !== hedef.isletmeKodu;
  if (epostaDegisir) {
    if (await adCakisiyor(db, hedef.kullaniciAdi, yeniKod, yeniSube, hedef.uid)) {
      throw new HttpsError("already-exists", "Hedef şubede bu kullanıcı adı zaten kullanılıyor.");
    }
    try {
      yeniEposta = eposta(hedef.kullaniciAdi, yeniKod);
    } catch {
      throw new HttpsError("failed-precondition", "Kullanıcı adı yeni giriş biçimine uygun değil; kullanıcıyı yeniden oluşturun.");
    }
    try {
      eskiEposta = (await auth.getUser(hedef.uid)).email ?? "";
      await auth.updateUser(hedef.uid, { email: yeniEposta });
    } catch (e) {
      const code = (e as { code?: string }).code ?? "";
      if (code === "auth/user-not-found") throw new HttpsError("not-found", "Kullanıcının giriş hesabı bulunamadı.");
      if (code === "auth/email-already-exists") throw new HttpsError("already-exists", "Hedef şubede bu kullanıcı adı zaten kullanılıyor.");
      console.error("moveStaffBranch: e-posta güncellenemedi", code);
      throw new HttpsError("internal", "Şube taşınamadı. Lütfen tekrar deneyin.");
    }
  }

  try {
    const batch = db.batch();
    batch.update(db.collection("users").doc(hedef.uid), {
      branchId: yeniSube,
      isletmeKodu: yeniKod ? yeniKod : FieldValue.delete(),
    });
    olayYaz(db, batch, {
      hedefUid: hedef.uid, hedefAd: hedefAdi(hedef), olay: "sube", branchId: yeniSube,
      yapanUid: callerUid!, yapanAd: caller.actorName,
      onceki: { branchId: hedef.branchId, isletmeKodu: hedef.isletmeKodu, ...(epostaDegisir ? { email: eskiEposta } : {}) },
      yeni: { branchId: yeniSube, isletmeKodu: yeniKod, ...(epostaDegisir ? { email: yeniEposta } : {}) },
    });
    await batch.commit();
  } catch (e) {
    console.error("moveStaffBranch: Firestore yazılamadı, e-posta geri alınıyor", e);
    if (epostaDegisir && eskiEposta) {
      try { await auth.updateUser(hedef.uid, { email: eskiEposta }); } catch (e2) {
        console.error("moveStaffBranch: GERİ ALMA BAŞARISIZ", hedef.uid, e2);
      }
    }
    throw new HttpsError("internal", "Şube taşınamadı. Lütfen tekrar deneyin.");
  }
  return { success: true as const, branchId: yeniSube, isletmeKodu: yeniKod, epostaDegisti: epostaDegisir };
}

// ───────── 4. tam silme ─────────

export interface DeleteUserInput { targetUid?: unknown; onayKullaniciAdi?: unknown }

/**
 * Auth hesabı → (açık vardiya + açık molaları kapat, users belgesini sil, olay) tek batch.
 * Geçmiş kayıtlar KALIR; içlerindeki ad "Silinmiş kullanıcı" olur, uid kalır (alan listesi: anonimlestir). Auth zaten yoksa sürer (yeniden deneme güvenli).
 */
export async function deleteStaffUserCore(deps: Deps, callerUid: string | undefined, data: DeleteUserInput | undefined) {
  const { auth, db } = deps;
  const { caller, hedef, nowMs } = await hazirla(deps, callerUid, data?.targetUid);
  const onay = typeof data?.onayKullaniciAdi === "string" ? data.onayKullaniciAdi.trim().toLowerCase() : "";
  if (!onay || onay !== hedef.kullaniciAdi.toLowerCase()) {
    throw new HttpsError("invalid-argument", "Onay için kullanıcı adını aynen yazın.");
  }
  await consumeRateLimit(db, userAdminRateKey(callerUid!), nowMs, USER_ADMIN_RATE);

  let authSilindi = true;
  try {
    await auth.deleteUser(hedef.uid);
  } catch (e) {
    const code = (e as { code?: string }).code ?? "";
    if (code === "auth/user-not-found") authSilindi = false;
    else {
      console.error("deleteStaffUser: Auth silinemedi", code);
      throw new HttpsError("internal", "Kullanıcı silinemedi. Lütfen tekrar deneyin.");
    }
  }

  const acik = await acikVardiyalar(db, hedef.uid);
  try {
    const batch = db.batch();
    const now = FieldValue.serverTimestamp();
    for (const v of acik) {
      const molalar = await v.ref.collection("molalar").get();
      for (const m of molalar.docs) {
        if (m.get("bitis") == null && m.get("endAt") == null) batch.update(m.ref, { bitis: now, endAt: now });
      }
      batch.update(v.ref, { durum: "kapali", bitis: now, endAt: now, molada: false, molaBaslangic: null, kapatmaNedeni: "hesap_silindi" });
    }
    batch.delete(db.collection("users").doc(hedef.uid));
    // KVKK: silme olayında ad/kullanıcı adı tutulmaz (uid kalır).
    olayYaz(db, batch, {
      hedefUid: hedef.uid, hedefAd: SILINMIS_KULLANICI, olay: "silme", branchId: hedef.branchId,
      yapanUid: callerUid!, yapanAd: caller.actorName,
      onceki: { isletmeKodu: hedef.isletmeKodu, rol: hedef.rol, branchId: hedef.branchId },
      yeni: { kapatilanVardiya: acik.length },
    });
    await batch.commit();
    await anonimlestir(db, hedef.uid, { ad: hedef.ad, branchId: hedef.branchId });
  } catch (e) {
    console.error("deleteStaffUser: Firestore yazılamadı (Auth silindi; yeniden deneme güvenli)", hedef.uid, e);
    throw new HttpsError("internal", "Giriş hesabı silindi ama kayıt silinemedi. Tekrar deneyin.");
  }
  return { success: true as const, authSilindi, kapatilanVardiya: acik.length };
}

export const SILINMIS_KULLANICI = "Silinmiş kullanıcı";

/** uid alanıyla eşleşen ad alanları: [koleksiyon, uidAlanı, adAlanı]. */
export const ANONIM_UID_ALANLARI: [string, string, string][] = [
  ["shifts", "garsonUid", "garsonAd"],
  ["calls", "onaylayanUid", "onaylayanAd"],
  ["calls", "iptalEdenUid", "iptalEdenAd"],
  ["tickets", "iptalEdenUid", "iptalEdenAd"],
  ["kullaniciOlaylari", "hedefUid", "hedefAd"],
  ["audit_logs", "actorUid", "actorName"],
  ["announcements", "senderUid", "senderName"],
  ["announcements", "targetUserUid", "targetUserName"],
];

/**
 * KVKK: silinen kullanıcının adını geçmiş kayıtlarda anonimleştirir (uid'ler kalır). Yalnız yeni silmelerde çağrılır;
 * geriye dönük toplu işlem yok. Tekrar çalıştırmak güvenli.
 * - ANONIM_UID_ALANLARI: uid ile eşleşir.
 * - calls.iptalEdenAd: v33 ve öncesi iptalde uid yazmıyordu → uid'siz eski kayıtlarda aynı şubede ad birebir eşleşir.
 * - audit_logs.details: hedef ad serbest metinde → aynı şubede ad geçen kayıtlarda metin değiştirilir.
 */
export async function anonimlestir(db: Firestore, uid: string, k: { ad?: string; branchId?: string } = {}): Promise<number> {
  let n = 0;
  const yaz = async (docs: QueryDocumentSnapshot[], guncelle: (d: QueryDocumentSnapshot) => DocumentData) => {
    for (let i = 0; i < docs.length; i += 400) {
      const b = db.batch();
      for (const d of docs.slice(i, i + 400)) b.update(d.ref, guncelle(d));
      await b.commit();
    }
    n += docs.length;
  };
  for (const [kol, uidAlani, adAlani] of ANONIM_UID_ALANLARI) {
    const q = await db.collection(kol).where(uidAlani, "==", uid).get();
    await yaz(q.docs.filter((d) => typeof d.get(adAlani) === "string" && d.get(adAlani) !== SILINMIS_KULLANICI),
      () => ({ [adAlani]: SILINMIS_KULLANICI }));
  }
  const ad = k.ad?.trim();
  if (ad && k.branchId) {
    const iptal = await db.collection("calls").where("branchId", "==", k.branchId).where("iptalEdenAd", "==", ad).get();
    await yaz(iptal.docs.filter((d) => !d.get("iptalEdenUid")), () => ({ iptalEdenAd: SILINMIS_KULLANICI }));
    const loglar = await db.collection("audit_logs").where("branchId", "==", k.branchId).get();
    // Tam kelime eşleşmesi (Unicode harf/rakam sınırı): "Ali" adı "Alican" içinde değişmez.
    const adRe = new RegExp(`(?<![\\p{L}\\p{N}])${ad.replace(/[.*+?^${}()|[\]\\]/g, "\\$&")}(?![\\p{L}\\p{N}])`, "gu");
    await yaz(loglar.docs.filter((d) => typeof d.get("details") === "string" && new RegExp(adRe.source, "u").test(d.get("details") as string)),
      (d) => ({ details: (d.get("details") as string).replace(adRe, SILINMIS_KULLANICI) }));
  }
  return n;
}

// ───────── 5. oturumları kapat ─────────

export interface RevokeInput { targetUid?: unknown }

/** revokeRefreshTokens + users.oturumKapatildi (uygulama kendi belgesini dinler, bu zamandan önceki girişte çıkar). */
export async function revokeStaffSessionsCore(deps: Deps, callerUid: string | undefined, data: RevokeInput | undefined) {
  const { auth, db } = deps;
  const { caller, hedef, nowMs } = await hazirla(deps, callerUid, data?.targetUid);
  await consumeRateLimit(db, userAdminRateKey(callerUid!), nowMs, USER_ADMIN_RATE);
  try {
    await auth.revokeRefreshTokens(hedef.uid);
  } catch (e) {
    const code = (e as { code?: string }).code ?? "";
    if (code === "auth/user-not-found") throw new HttpsError("not-found", "Kullanıcının giriş hesabı bulunamadı.");
    throw new HttpsError("internal", "Oturumlar kapatılamadı. Lütfen tekrar deneyin.");
  }
  const batch = db.batch();
  batch.update(db.collection("users").doc(hedef.uid), { oturumKapatildi: FieldValue.serverTimestamp() });
  olayYaz(db, batch, {
    hedefUid: hedef.uid, hedefAd: hedefAdi(hedef), olay: "oturum", branchId: hedef.branchId,
    yapanUid: callerUid!, yapanAd: caller.actorName,
  });
  await batch.commit();
  return { success: true as const };
}

// ───────── toplu aktif/pasif ─────────

export const TOPLU_LIMIT = 50;
export interface BulkActiveInput { uids?: unknown; aktif?: unknown }
export interface BulkActiveSatir { uid: string; ok: boolean; kod?: string; mesaj?: string; degisti?: boolean }

/**
 * Her uid için hedefYetkisi; yetkili olanlar tek tek yazılır (users.aktif + kullaniciOlaylari olay:"aktif", aynı batch).
 * Kısmi başarı: hata fırlatmaz, satır listesi döner. ≤50 uid; tekrarlar tekilleştirilir. Oran sınırı çağrı başına 1.
 */
export async function bulkSetStaffActiveCore(deps: Deps, callerUid: string | undefined, data: BulkActiveInput | undefined) {
  const { db } = deps;
  if (!callerUid) throw new HttpsError("unauthenticated", "Oturum bulunamadı. Lütfen tekrar giriş yapın.");
  const caller = await loadCaller(db, callerUid);
  const raw = Array.isArray(data?.uids) ? data!.uids as unknown[] : null;
  if (!raw || raw.length === 0 || raw.length > TOPLU_LIMIT) {
    throw new HttpsError("invalid-argument", `Bir seferde 1–${TOPLU_LIMIT} kullanıcı seçilebilir.`);
  }
  if (typeof data?.aktif !== "boolean") throw new HttpsError("invalid-argument", "Geçersiz durum.");
  const aktif = data.aktif;
  await consumeRateLimit(db, userAdminRateKey(callerUid), (deps.now ?? Date.now)(), USER_ADMIN_RATE);

  const sonuc: BulkActiveSatir[] = [];
  for (const r of [...new Set(raw.map((u) => (typeof u === "string" ? u : "")))]) {
    try {
      const hedef = await hedefYetkisi(db, caller, callerUid, hedefUidOku(r));
      const onceki = hedef.data.aktif !== false;
      if (onceki === aktif) { sonuc.push({ uid: hedef.uid, ok: true, degisti: false }); continue; }
      const batch = db.batch();
      batch.update(db.collection("users").doc(hedef.uid), { aktif });
      olayYaz(db, batch, {
        hedefUid: hedef.uid, hedefAd: hedefAdi(hedef), olay: "aktif", branchId: hedef.branchId,
        yapanUid: callerUid, yapanAd: caller.actorName, onceki: { aktif: onceki }, yeni: { aktif },
      });
      await batch.commit();
      sonuc.push({ uid: hedef.uid, ok: true, degisti: true });
    } catch (e) {
      const he = e instanceof HttpsError ? e : null;
      if (!he) console.error("bulkSetStaffActive: yazılamadı", r, e);
      sonuc.push({ uid: r, ok: false, kod: he?.code ?? "internal", mesaj: he?.message ?? "Kaydedilemedi." });
    }
  }
  return { success: true as const, basarili: sonuc.filter((x) => x.ok).length, sonuc };
}

// ───────── 6. son giriş ─────────

export interface LastSignInInput { uids?: unknown }

/** Auth metadata.lastSignInTime (ms) — admin: istenen herkes; müdür: yalnız kendi şubesinin kullanıcıları. ≤100 uid. */
export async function staffLastSignInCore(deps: Deps, callerUid: string | undefined, data: LastSignInInput | undefined) {
  const { auth, db } = deps;
  if (!callerUid) throw new HttpsError("unauthenticated", "Oturum bulunamadı. Lütfen tekrar giriş yapın.");
  const caller = await loadCaller(db, callerUid);
  const raw = Array.isArray(data?.uids) ? data!.uids as unknown[] : null;
  if (!raw || raw.length > 100) throw new HttpsError("invalid-argument", "En çok 100 kullanıcı sorgulanabilir.");
  const uids = [...new Set(raw.filter((u): u is string => typeof u === "string" && !!u && !u.includes("/")))];
  if (uids.length === 0) return { sonGiris: {} as Record<string, number | null> };

  const docs = await db.getAll(...uids.map((u) => db.collection("users").doc(u)));
  const izinli = docs
    .filter((d) => d.exists && (caller.role === "admin" || str(d.get("branchId")) === caller.branchId))
    .map((d) => d.id);
  const sonGiris: Record<string, number | null> = {};
  if (izinli.length === 0) return { sonGiris };
  const r = await auth.getUsers(izinli.map((uid) => ({ uid })));
  for (const u of r.users) {
    const t = u.metadata.lastSignInTime ? Date.parse(u.metadata.lastSignInTime) : NaN;
    sonGiris[u.uid] = Number.isFinite(t) ? t : null;
  }
  for (const uid of izinli) if (!(uid in sonGiris)) sonGiris[uid] = null;
  return { sonGiris };
}
