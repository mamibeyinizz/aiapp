import { HttpsError } from "firebase-functions/v2/https";
import { FieldValue } from "firebase-admin/firestore";
import { consumeRateLimit, loadCaller, str, buildAuditDoc, MANAGER_CREATABLE, type Deps } from "./staffUser";
import { olayYaz } from "./userAdmin";

export interface UpdateStaffPasswordInput {
  targetUid?: unknown;
  sifre?: unknown;
}

export interface UpdateStaffPasswordResult {
  success: true;
  /** false: şifre değişti ama passwordUpdatedAt/audit kaydı yazılamadı (hata günlüğe düştü). */
  kayitYazildi: boolean;
}

/** Şifre oran sınırı sayacı: createStaffUser ile aynı yapı ({pencereBaslangic, sayac}), ayrı belge. */
export const passwordRateKey = (uid: string) => `pwd_${uid}`;

/**
 * Yetki: admin herkesin; müdür yalnızca kendi şubesindeki garson/mutfak/bar/komi'nin.
 * Kendi şifresini DEĞİŞTİREMEZ (o istemci akışında). Şifre 6..128.
 * Sıra: kimlik → çağıran → doğrulama → hedef → oran sınırı → Auth şifre → (users.passwordUpdatedAt + audit) batch.
 */
export async function updateStaffPasswordCore(
  deps: Deps,
  callerUid: string | undefined,
  data: UpdateStaffPasswordInput | undefined,
): Promise<UpdateStaffPasswordResult> {
  const { auth, db } = deps;
  const nowMs = (deps.now ?? Date.now)();
  if (!callerUid) throw new HttpsError("unauthenticated", "Oturum bulunamadı. Lütfen tekrar giriş yapın.");

  const caller = await loadCaller(db, callerUid);

  const targetUid = typeof data?.targetUid === "string" ? data.targetUid.trim() : "";
  const sifre = typeof data?.sifre === "string" ? data.sifre : "";
  if (!targetUid || targetUid.includes("/")) throw new HttpsError("invalid-argument", "Geçersiz kullanıcı.");
  if (sifre.length < 6 || sifre.length > 128) throw new HttpsError("invalid-argument", "Şifre en az 6 karakter olmalı.");
  if (targetUid === callerUid) {
    throw new HttpsError("permission-denied", "Kendi şifrenizi bu ekrandan değiştiremezsiniz.");
  }

  const targetSnap = await db.collection("users").doc(targetUid).get();
  if (!targetSnap.exists) throw new HttpsError("not-found", "Kullanıcı bulunamadı.");
  const target = targetSnap.data() ?? {};
  const targetRole = typeof target.rol === "string" ? target.rol : "";
  const targetBranch = str(target.branchId);
  if (caller.role === "mudur") {
    if (targetBranch !== caller.branchId || !MANAGER_CREATABLE.includes(targetRole)) {
      throw new HttpsError("permission-denied", "Yalnızca kendi şubenizdeki personelin şifresini değiştirebilirsiniz.");
    }
  }

  await consumeRateLimit(db, passwordRateKey(callerUid), nowMs);

  try {
    await auth.updateUser(targetUid, { password: sifre });
  } catch (e) {
    const code = (e as { code?: string }).code ?? "";
    if (code === "auth/user-not-found") throw new HttpsError("not-found", "Kullanıcının giriş hesabı bulunamadı.");
    if (code === "auth/invalid-password" || code === "auth/weak-password") {
      throw new HttpsError("invalid-argument", "Şifre kabul edilmedi. Daha uzun bir şifre deneyin.");
    }
    console.error("updateStaffPassword: Auth güncelleme hatası", code);
    throw new HttpsError("internal", "Şifre güncellenemedi. Lütfen tekrar deneyin.");
  }

  try {
    const batch = db.batch();
    batch.update(db.collection("users").doc(targetUid), { passwordUpdatedAt: FieldValue.serverTimestamp() });
    batch.set(
      db.collection("audit_logs").doc(),
      buildAuditDoc({
        branchId: targetBranch,
        actorUid: callerUid,
        actorName: caller.actorName,
        action: "Şifre Güncellendi",
        details: `${str(target.ad) || str(target.kullaniciAdi) || targetUid} (${str(target.kullaniciAdi)}) — rol: ${targetRole}`,
      }),
    );
    // Admin turu: kullaniciOlaylari (şifre DEĞERİ yazılmaz; yalnız olay).
    olayYaz(db, batch, {
      hedefUid: targetUid, hedefAd: str(target.ad) || str(target.kullaniciAdi) || targetUid, olay: "sifre",
      branchId: targetBranch, yapanUid: callerUid, yapanAd: caller.actorName,
    });
    await batch.commit();
  } catch (e) {
    // Şifre ZATEN değişti (geri alınamaz); başarısız saymak kullanıcıyı yanıltır.
    console.error("updateStaffPassword: şifre değişti, kayıt yazılamadı", targetUid, e);
    return { success: true, kayitYazildi: false };
  }
  return { success: true, kayitYazildi: true };
}
