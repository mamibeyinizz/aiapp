/**
 * KVKK — işletme (şube) verisinin tamamen silinmesi ve dışa aktarma.
 *
 * deleteBranchData: yalnız admin; onayMetni = şubenin işletme kodu VEYA adı (birebir). Adımlar sırayla ve idempotent:
 *   pasif   → branches.aktif=false + keyEpoch+1 "hemen" (önceki dönem anında geçersiz, siteUrl düşer)
 *   auth    → users.branchId == şube olan tüm Auth hesapları silinir
 *   veri    → KAPSAM listesindeki koleksiyonlar (branchId süzgeci; alt koleksiyonlarıyla) silinir; users EN SON
 *   kod     → isletmeKodlari/{kod} SİLİNMEZ: {silindi:true, silinmeZamani} (kod yeniden kullanılamaz)
 *   sube    → branches/{id} (alt menu/meta dahil) en son silinir
 *   bitti   → silmeKayitlari/{otoId} (kişisel veri YOK; expireAt 5 yıl)
 * İlerleme: silmeIsleri/{branchId} {adim, sayilar, hata?, guncellenme}. Süre bütçesi dolarsa adım kaydedilir ve
 * `continueBranchDeletions` (5 dk'da bir) veya aynı callable'ın tekrar çağrısı kaldığı yerden sürer.
 */
import { HttpsError } from "firebase-functions/v2/https";
import { FieldValue, Timestamp, type DocumentData, type Firestore, type Query } from "firebase-admin/firestore";
import { loadActor, str, type Deps } from "./staffUser";
import { belgeleriSil, expireAt, TEMIZLIK_BATCH } from "./retention";
import { hedefYetkisi } from "./userAdmin";
import { loadCaller } from "./staffUser";

export const SILME_ADIMLARI = ["pasif", "auth", "veri", "kod", "sube", "bitti"] as const;
export type SilmeAdimi = typeof SILME_ADIMLARI[number];
export const SILME_ISLERI = "silmeIsleri";
export const SILME_KAYITLARI = "silmeKayitlari";

const BRANCH_RE = /^[A-Za-z0-9_-]{1,128}$/;

/** Silme kapsamı (sıra önemli: users EN SON — announcements hedef uid'leri ondan okunur). */
interface Kapsam { koleksiyon: string; alan: string; alt?: string[] }
export const KAPSAM: Kapsam[] = [
  { koleksiyon: "shifts", alan: "branchId", alt: ["molalar", "breaks"] },
  { koleksiyon: "calls", alan: "branchId" },
  { koleksiyon: "orders", alan: "branchId" },
  { koleksiyon: "tickets", alan: "branchId" },
  { koleksiyon: "table_closes", alan: "branchId" },
  { koleksiyon: "tables", alan: "branchId" },
  { koleksiyon: "call_dedup", alan: "branchId" },
  { koleksiyon: "pairings", alan: "branchId" },
  { koleksiyon: "kullaniciOlaylari", alan: "branchId" },
  { koleksiyon: "siteAnahtarOlaylari", alan: "branchId" },
  { koleksiyon: "audit_logs", alan: "branchId" },
  { koleksiyon: "announcements", alan: "branchId", alt: ["reads"] },
  { koleksiyon: "users", alan: "branchId" },
];
/** branches/{id} altında: syncMenu'nün menü ve menuStatus (meta) belgeleri. */
export const SUBE_ALT = ["menu", "meta"];

export interface SilmeIsi {
  adim: SilmeAdimi;
  sayilar: Record<string, number>;
  isletmeKodu: string;
  yapanUid: string;
  baslangic: Timestamp;
  hata?: string;
}

export interface DeleteBranchInput { branchId?: unknown; onayMetni?: unknown }
export interface Butce { butceMs?: number; saat?: () => number }

function branchIdOku(raw: unknown): string {
  const b = typeof raw === "string" ? raw.trim() : "";
  if (!BRANCH_RE.test(b)) throw new HttpsError("invalid-argument", "Geçersiz şube.");
  return b;
}

async function adminOl(deps: Deps, uid: string | undefined) {
  if (!uid) throw new HttpsError("unauthenticated", "Oturum bulunamadı. Lütfen tekrar giriş yapın.");
  return loadActor(deps.db, uid, ["admin"], "Yönetici");
}

/** Etki özeti (Android adım 2): koleksiyon başına kayıt sayısı + kullanıcı sayısı. */
export async function branchDeletionSummaryCore(deps: Deps, uid: string | undefined, data: { branchId?: unknown } | undefined) {
  await adminOl(deps, uid);
  const branchId = branchIdOku(data?.branchId);
  const snap = await deps.db.collection("branches").doc(branchId).get();
  if (!snap.exists) throw new HttpsError("not-found", "Şube bulunamadı.");
  const sayilar: Record<string, number> = {};
  for (const k of KAPSAM) sayilar[k.koleksiyon] = (await deps.db.collection(k.koleksiyon).where(k.alan, "==", branchId).count().get()).data().count;
  sayilar.menu = (await snap.ref.collection("menu").count().get()).data().count;
  return { success: true as const, branchId, ad: str(snap.get("ad")), isletmeKodu: str(snap.get("isletmeKodu")), sayilar };
}

export async function deleteBranchDataCore(deps: Deps, uid: string | undefined, data: DeleteBranchInput | undefined, b: Butce = {}) {
  await adminOl(deps, uid);
  const branchId = branchIdOku(data?.branchId);
  const db = deps.db;
  const isRef = db.collection(SILME_ISLERI).doc(branchId);
  const is = await isRef.get();
  const branch = await db.collection("branches").doc(branchId).get();
  const onay = typeof data?.onayMetni === "string" ? data.onayMetni.trim() : "";

  if (!is.exists) {
    if (!branch.exists) throw new HttpsError("not-found", "Şube bulunamadı.");
    const kod = str(branch.get("isletmeKodu"));
    const ad = str(branch.get("ad"));
    if (!onay || !((kod && onay === kod) || (ad && onay === ad))) {
      throw new HttpsError("invalid-argument", "Onay için işletme kodunu veya şube adını birebir yazın.");
    }
    await isRef.create({
      adim: "pasif", sayilar: {}, isletmeKodu: kod, yapanUid: uid!, baslangic: FieldValue.serverTimestamp(),
      guncellenme: FieldValue.serverTimestamp(),
    });
  } else {
    // Devam: onay metni ilk çağrıdaki kodla aynı olmalı (şube adı artık okunamayabilir).
    const kod = str(is.get("isletmeKodu"));
    const ad = branch.exists ? str(branch.get("ad")) : "";
    if (is.get("adim") !== "bitti" && !((kod && onay === kod) || (ad && onay === ad))) {
      throw new HttpsError("invalid-argument", "Onay için işletme kodunu veya şube adını birebir yazın.");
    }
  }
  return silmeDevam(deps, branchId, b);
}

/** Kaldığı adımdan sürdürür (callable ve zamanlanmış devam ortak). */
export async function silmeDevam(deps: Deps, branchId: string, b: Butce = {}) {
  const { db, auth } = deps;
  const saat = b.saat ?? Date.now;
  const t0 = saat();
  const butce = b.butceMs ?? 100_000;
  // İlk denetim her zaman geçer: her çalışma en az bir iş yapar (kısa bütçede bile ilerleme garanti).
  let ilk = true;
  const sureVar = () => { if (ilk) { ilk = false; return true; } return saat() - t0 < butce; };
  const isRef = db.collection(SILME_ISLERI).doc(branchId);
  const branchRef = db.collection("branches").doc(branchId);
  const d = (await isRef.get()).data() as SilmeIsi | undefined;
  if (!d) throw new HttpsError("not-found", "Silme işi bulunamadı.");
  let adim: SilmeAdimi = d.adim;
  let veriSira = Number((d as unknown as { veriSira?: number }).veriSira ?? 0);
  const sayilar: Record<string, number> = { ...d.sayilar };
  const kaydet = async (extra: Record<string, unknown> = {}) =>
    isRef.update({ adim, sayilar, veriSira, guncellenme: FieldValue.serverTimestamp(), ...extra });
  const ekle = (k: string, n: number) => { if (n) sayilar[k] = (sayilar[k] ?? 0) + n; };

  try {
    while (adim !== "bitti") {
      if (!sureVar()) { await kaydet(); return { success: true as const, branchId, adim, bitti: false, sayilar }; }
      if (adim === "pasif") {
        await db.runTransaction(async (tx) => {
          const s = await tx.get(branchRef);
          if (!s.exists) return;
          const e = Number(s.get("keyEpoch") ?? 1);
          tx.update(branchRef, {
            aktif: false, keyEpoch: (Number.isFinite(e) ? e : 1) + 1, keyEpochOncekiBitis: FieldValue.delete(),
            siteUrl: FieldValue.delete(), silmeBasladi: FieldValue.serverTimestamp(),
          });
        });
        adim = "auth";
      } else if (adim === "auth") {
        const uids = (await db.collection("users").where("branchId", "==", branchId).select().get()).docs.map((x) => x.id);
        for (let i = 0; i < uids.length; i += 1000) {
          const r = await auth.deleteUsers(uids.slice(i, i + 1000));
          // user-not-found başarı sayılır (deleteUsers). Diğer hatalar: iş durur, yeniden denenebilir.
          if (r.failureCount > 0) throw new Error(`Auth: ${r.failureCount} hesap silinemedi`);
        }
        ekle("auth", uids.length);
        adim = "veri";
      } else if (adim === "veri") {
        // Kaldığı koleksiyondan sürer (veriSira); tamamlananlar yeniden taranmaz.
        for (; veriSira < KAPSAM.length; veriSira++) {
          const k = KAPSAM[veriSira];
          // announcements: şubeye hedeflenmemiş ama şube kullanıcılarına doğrudan gönderilmiş duyurular da gider.
          if (k.koleksiyon === "announcements") {
            const uids = (await db.collection("users").where("branchId", "==", branchId).select().get()).docs.map((x) => x.id);
            for (let i = 0; i < uids.length; i += 30) {
              for (const alan of ["targetUserUid", "targetUserId", "senderUid"]) {
                const q = await db.collection("announcements").where(alan, "in", uids.slice(i, i + 30)).get();
                ekle("announcements", await belgeleriSil(db, q.docs, ["reads"]));
              }
            }
          }
          const sonuc = await sayfaSil(db, db.collection(k.koleksiyon).where(k.alan, "==", branchId), k.alt, sureVar);
          ekle(k.koleksiyon, sonuc.n);
          if (!sonuc.bitti) { await kaydet(); return { success: true as const, branchId, adim, bitti: false, sayilar }; }
        }
        adim = "kod";
      } else if (adim === "kod") {
        const kod = str(d.isletmeKodu);
        if (kod) {
          await db.collection("isletmeKodlari").doc(kod).set({ silindi: true, silinmeZamani: FieldValue.serverTimestamp() }, { merge: true });
        }
        adim = "sube";
      } else if (adim === "sube") {
        for (const alt of SUBE_ALT) {
          const sonuc = await sayfaSil(db, branchRef.collection(alt), [], sureVar);
          ekle(alt, sonuc.n);
          if (!sonuc.bitti) { await kaydet(); return { success: true as const, branchId, adim, bitti: false, sayilar }; }
        }
        if ((await branchRef.get()).exists) { await branchRef.delete(); ekle("branches", 1); }
        const bitisMs = saat();
        await db.collection(SILME_KAYITLARI).add({
          branchId, isletmeKodu: str(d.isletmeKodu), koleksiyonBasinaSayilar: sayilar, yapanUid: d.yapanUid,
          baslangic: d.baslangic ?? null, bitis: Timestamp.fromMillis(bitisMs), expireAt: expireAt(SILME_KAYITLARI, bitisMs),
        });
        adim = "bitti";
      }
      await kaydet({ hata: FieldValue.delete() });
    }
  } catch (e) {
    const mesaj = e instanceof Error ? e.message : String(e);
    console.error("deleteBranchData: adım hatası", branchId, adim, mesaj);
    await kaydet({ hata: mesaj.slice(0, 300) });
    throw new HttpsError("internal", "Silme yarıda kaldı; tekrar deneyince kaldığı yerden sürer.");
  }
  return { success: true as const, branchId, adim, bitti: true, sayilar };
}

async function sayfaSil(db: Firestore, q: Query, alt: string[] = [], sureVar: () => boolean): Promise<{ n: number; bitti: boolean }> {
  let n = 0;
  for (;;) {
    if (!sureVar()) return { n, bitti: false };
    const s = await q.limit(TEMIZLIK_BATCH).get();
    if (s.empty) return { n, bitti: true };
    n += await belgeleriSil(db, s.docs, alt);
    if (s.size < TEMIZLIK_BATCH) return { n, bitti: true };
  }
}

/** Zamanlanmış devam: bitmemiş işleri sırayla sürdürür. */
export async function devamEdenSilmeler(deps: Deps, b: Butce = {}) {
  const q = await deps.db.collection(SILME_ISLERI).where("adim", "!=", "bitti").limit(5).get();
  const out: Record<string, string> = {};
  for (const d of q.docs) {
    try { out[d.id] = (await silmeDevam(deps, d.id, b)).adim; } catch { out[d.id] = "hata"; }
  }
  return out;
}

// ───────── dışa aktarma ─────────

/** Timestamp → ISO; iç içe nesneler korunur (JSON). */
export function jsonla(v: unknown): unknown {
  if (v instanceof Timestamp) return v.toDate().toISOString();
  if (Array.isArray(v)) return v.map(jsonla);
  if (v && typeof v === "object") {
    const o: Record<string, unknown> = {};
    for (const [k, x] of Object.entries(v as DocumentData)) if (k !== "expireAt") o[k] = jsonla(x);
    return o;
  }
  return v;
}

export const DISA_KOLEKSIYONLAR = ["orders", "tickets", "shifts"] as const;
export const DISA_SAYFA = 200;
const SHIFT_OZET = ["garsonUid", "garsonAd", "branchId", "durum", "baslangic", "bitis", "startAt", "endAt", "kapatmaNedeni"];

export interface ExportBranchInput { branchId?: unknown; koleksiyon?: unknown; sonraki?: unknown }

/**
 * Parça parça dışa aktarma (Storage yok): {koleksiyon, sonraki} ile sayfalanır (≤200, belge kimliği sırasıyla).
 * shifts yalnız özet alanlar. Yalnız admin.
 */
export async function exportBranchDataCore(deps: Deps, uid: string | undefined, data: ExportBranchInput | undefined) {
  await adminOl(deps, uid);
  const branchId = branchIdOku(data?.branchId);
  const kol = (data?.koleksiyon ?? "orders") as string;
  if (!(DISA_KOLEKSIYONLAR as readonly string[]).includes(kol)) throw new HttpsError("invalid-argument", "Geçersiz koleksiyon.");
  let q = deps.db.collection(kol).where("branchId", "==", branchId).orderBy("__name__").limit(DISA_SAYFA);
  if (typeof data?.sonraki === "string" && data.sonraki) q = q.startAfter(data.sonraki);
  const s = await q.get();
  const kayitlar = s.docs.map((d) => {
    const x = d.data();
    const govde = kol === "shifts" ? Object.fromEntries(SHIFT_OZET.filter((k) => k in x).map((k) => [k, x[k]])) : x;
    return { id: d.id, ...(jsonla(govde) as Record<string, unknown>) };
  });
  const sonraki = s.size === DISA_SAYFA ? s.docs[s.size - 1].id : null;
  return { success: true as const, branchId, koleksiyon: kol, kayitlar, sonraki };
}

export interface ExportStaffInput { uid?: unknown }
export const PERSONEL_VARDIYA_SINIRI = 2000;

/**
 * Personel verisi (KVKK md. 11 erişim talebi): users belgesi (fcmToken hariç), vardiyalar (+molalar), onayladığı çağrı
 * SAYISI, kullaniciOlaylari. Yetki: hedefYetkisi (admin: admin olmayan herkes; müdür: kendi şubesinin saha rolleri).
 */
export async function exportStaffDataCore(deps: Deps, callerUid: string | undefined, data: ExportStaffInput | undefined) {
  if (!callerUid) throw new HttpsError("unauthenticated", "Oturum bulunamadı. Lütfen tekrar giriş yapın.");
  const db = deps.db;
  const caller = await loadCaller(db, callerUid);
  const uid = typeof data?.uid === "string" ? data.uid.trim() : "";
  if (!uid || uid.includes("/")) throw new HttpsError("invalid-argument", "Geçersiz kullanıcı.");
  const hedef = await hedefYetkisi(db, caller, callerUid, uid);
  const { fcmToken: _f, ...kullanici } = hedef.data;
  const vs = await db.collection("shifts").where("garsonUid", "==", uid).limit(PERSONEL_VARDIYA_SINIRI + 1).get();
  const vardiyalar = [];
  for (const v of vs.docs.slice(0, PERSONEL_VARDIYA_SINIRI)) {
    const molalar = (await v.ref.collection("molalar").get()).docs.map((m) => ({ id: m.id, ...(jsonla(m.data()) as object) }));
    vardiyalar.push({ id: v.id, ...(jsonla(v.data()) as object), molalar });
  }
  const onayladigiCagri = (await db.collection("calls").where("onaylayanUid", "==", uid).count().get()).data().count;
  const olaylar = (await db.collection("kullaniciOlaylari").where("hedefUid", "==", uid).get()).docs
    .map((o) => ({ id: o.id, ...(jsonla(o.data()) as object) }));
  return {
    success: true as const, uid, olusturma: new Date((deps.now ?? Date.now)()).toISOString(),
    kullanici: jsonla(kullanici), vardiyalar, vardiyaKesildi: vs.size > PERSONEL_VARDIYA_SINIRI, onayladigiCagri, olaylar,
  };
}
