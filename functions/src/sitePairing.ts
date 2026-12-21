import { createHash, randomBytes } from "node:crypto";
import { expireAt } from "./retention";
import { FieldValue, Timestamp, type DocumentReference, type Firestore } from "firebase-admin/firestore";
import { HttpsError } from "firebase-functions/v2/https";
import * as logger from "firebase-functions/logger";
import { BRANCH_ID_RE, MemoryRateLimiter, acceptedEpochs, type SyncResponse } from "./siteAuth";
import { deriveSiteKey, MENU_KEY_PREFIX, QR_KEY_PREFIX } from "./siteKey";
import { consumeRateLimit, loadActor, type Actor, type Deps, type RateLimit } from "./staffUser";

// ═════════ Faz B2: site eşleştirme kodu + site anahtarı yenileme ═════════
// Anahtar (siteKey) YALNIZ pairSite yanıtında, tek kullanımlık kodla teslim edilir; hiçbir yerde saklanmaz/loglanmaz.

export const PAIRINGS = "pairings";
export const SITE_KEY_EVENTS = "siteAnahtarOlaylari";
/** Crockford base32 (I, L, O, U yok). 256 % 32 == 0 → bayt & 31 sapmasız. */
export const CROCKFORD = "0123456789ABCDEFGHJKMNPQRSTVWXYZ";
export const PAIRING_CODE_LEN = 8;
export const PAIRING_TTL_MS = 15 * 60 * 1000;
export const ROTATE_GRACE_MS = 24 * 60 * 60 * 1000;
export const SITE_URL_MAX = 200;
export const PAIR_BODY_MAX = 1024;
export const PAIR_FAIL_MAX = 10;
export const PAIR_LOCK_MS = 15 * 60 * 1000;
export const REGION = "europe-west1";

/**
 * Site anahtarı/eşleştirme yetkisi. Faz D: "sahip" eklenecek → [SITE_ADMIN_ROLES]'a "sahip" + [canManageSite]'ta
 * kendi şubesi (veya sahip olduğu şubeler) denetimi. Bugün yalnız admin.
 */
export const SITE_ADMIN_ROLES = ["admin"] as const;
export function canManageSite(actor: Actor, _branchId: string): boolean {
  return actor.role === "admin";
}

const SITE_RATE: RateLimit = {
  max: 20, windowMs: 10 * 60 * 1000, message: "Çok fazla site işlemi. Lütfen birkaç dakika sonra tekrar deneyin.",
};

export const pairingHash = (kod: string) => createHash("sha256").update(kod, "utf8").digest("hex");

/** CSPRNG ile 8 karakter Crockford base32 (40 bit). */
export function generatePairingCode(rand: (n: number) => Buffer = randomBytes): string {
  const b = rand(PAIRING_CODE_LEN);
  let s = "";
  for (let i = 0; i < PAIRING_CODE_LEN; i++) s += CROCKFORD[b[i] & 31];
  return s;
}

/**
 * Kullanıcının yazdığı kodu kanonik biçime çevirir: büyük harf, tire/boşluk atılır, Crockford eşlemesi (O→0, I/L→1).
 * Geçersizse null.
 */
export function normalizePairingCode(raw: unknown): string | null {
  if (typeof raw !== "string" || raw.length > 32) return null;
  const s = raw.toUpperCase().replace(/[\s-]/g, "").replace(/O/g, "0").replace(/[IL]/g, "1");
  return new RegExp(`^[${CROCKFORD}]{${PAIRING_CODE_LEN}}$`).test(s) ? s : null;
}

/** https zorunlu; kullanıcı adı/şifre, port dışı tuhaflık yok; sorgu/parça atılır; sondaki "/" kırpılır. */
export function normalizeSiteUrl(raw: unknown): string | null {
  if (typeof raw !== "string" || raw.length === 0 || raw.length > SITE_URL_MAX) return null;
  let u: URL;
  try { u = new URL(raw.trim()); } catch { return null; }
  if (u.protocol !== "https:" || !u.hostname || u.username || u.password) return null;
  const out = `${u.origin}${u.pathname.replace(/\/+$/, "")}`;
  return out.length <= SITE_URL_MAX ? out : null;
}

const PLUGIN_VERSION_RE = /^[0-9A-Za-z.+-]{1,32}$/;

function branchIdOf(data: unknown): string {
  const b = (data as Record<string, unknown> | undefined)?.branchId;
  if (typeof b !== "string" || !BRANCH_ID_RE.test(b.trim())) throw new HttpsError("invalid-argument", "Geçersiz şube.");
  return b.trim();
}

async function authorize(deps: Deps, uid: string | undefined, branchId: string): Promise<Actor> {
  if (!uid) throw new HttpsError("unauthenticated", "Oturum bulunamadı. Lütfen tekrar giriş yapın.");
  const actor = await loadActor(deps.db, uid, SITE_ADMIN_ROLES, "Yönetici");
  if (!canManageSite(actor, branchId)) throw new HttpsError("permission-denied", "Bu işlem için yetkiniz yok.");
  return actor;
}

/** Şubenin güncel keyEpoch'u; geçersizse failed-precondition (sessizce 0 sayılmaz). */
function currentEpoch(data: FirebaseFirestore.DocumentData | undefined): number {
  const e = acceptedEpochs(data, 0);
  if (!e) throw new HttpsError("failed-precondition", "Şube anahtar dönemi bozuk. Destek ile iletişime geçin.");
  return e[0];
}

const eventDoc = (p: { branchId: string | null; olay: string; epoch: number | null; yapanUid: string | null; [k: string]: unknown }) =>
  ({ ...p, zaman: FieldValue.serverTimestamp(), expireAt: expireAt("siteAnahtarOlaylari", Date.now()) });

// ───────── rotateSiteKey (callable) ─────────

export interface RotateSiteKeyInput { branchId?: string; hemen?: boolean }

/**
 * keyEpoch +1. hemen=false: önceki dönem 24 sa daha geçerli (keyEpochOncekiBitis). hemen=true: önceki dönem anında
 * geçersiz (alan silinir). Yeni anahtar DÖNDÜRÜLMEZ: site yeniden eşleştirilir (createPairingCode → pairSite).
 * Not: 24 sa dolmadan ikinci yenileme, ilk önceki dönemi (epoch-2) düşürür; yalnız bir önceki dönem tanınır.
 */
export async function rotateSiteKeyCore(deps: Deps, uid: string | undefined, data: RotateSiteKeyInput | undefined) {
  const branchId = branchIdOf(data);
  const hemen = data?.hemen === undefined ? false : data.hemen;
  if (typeof hemen !== "boolean") throw new HttpsError("invalid-argument", "hemen true/false olmalı.");
  await authorize(deps, uid, branchId);
  const nowMs = deps.now?.() ?? Date.now();
  await consumeRateLimit(deps.db, `site_${uid}`, nowMs, SITE_RATE);

  const ref = deps.db.collection("branches").doc(branchId);
  const yeni = await deps.db.runTransaction(async (tx) => {
    const snap = await tx.get(ref);
    if (!snap.exists) throw new HttpsError("not-found", "Şube bulunamadı.");
    const epoch = currentEpoch(snap.data()) + 1;
    tx.update(ref, {
      keyEpoch: epoch,
      keyEpochOncekiBitis: hemen ? FieldValue.delete() : Timestamp.fromMillis(nowMs + ROTATE_GRACE_MS),
      sonAnahtarYenileme: FieldValue.serverTimestamp(),
    });
    tx.create(deps.db.collection(SITE_KEY_EVENTS).doc(), eventDoc({
      branchId, olay: hemen ? "anahtar-yenilendi-hemen" : "anahtar-yenilendi-24s", epoch, yapanUid: uid!,
    }));
    return epoch;
  });
  return {
    success: true, branchId, epoch: yeni,
    oncekiGecerliBitis: hemen ? null : new Date(nowMs + ROTATE_GRACE_MS).toISOString(),
  };
}

// ───────── createPairingCode (callable) ─────────

export interface CreatePairingCodeInput { branchId?: string }

/**
 * Tek kullanımlık 15 dk'lık kod. Belge kimliği sha256(kod); kod düz metin SAKLANMAZ, yalnız bu yanıtta döner.
 * Aynı şubenin kullanılmamış eski kodları silinir (geçersiz). Şube zaten bağlıysa `uyari: "zaten-bagli"`.
 */
export async function createPairingCodeCore(deps: Deps, uid: string | undefined, data: CreatePairingCodeInput | undefined) {
  const branchId = branchIdOf(data);
  await authorize(deps, uid, branchId);
  const nowMs = deps.now?.() ?? Date.now();
  await consumeRateLimit(deps.db, `site_${uid}`, nowMs, SITE_RATE);

  const db = deps.db;
  const branchRef = db.collection("branches").doc(branchId);
  const r = await db.runTransaction(async (tx) => {
    const branch = await tx.get(branchRef);
    if (!branch.exists) throw new HttpsError("not-found", "Şube bulunamadı.");
    const epoch = currentEpoch(branch.data());
    // Çakışma (2^40 uzayda ihmal edilebilir) → yeni kod; başka şubenin kodunun üstüne asla yazılmaz.
    let kod = "";
    let ref: DocumentReference | null = null;
    for (let i = 0; i < 3 && !ref; i++) {
      kod = generatePairingCode();
      const cand = db.collection(PAIRINGS).doc(pairingHash(kod));
      if (!(await tx.get(cand)).exists) ref = cand;
    }
    if (!ref) throw new HttpsError("internal", "Kod üretilemedi, tekrar deneyin.");
    const eski = await tx.get(db.collection(PAIRINGS).where("branchId", "==", branchId));
    for (const d of eski.docs) if (d.data().used !== true) tx.delete(d.ref);
    tx.create(ref, {
      branchId, expiresAt: Timestamp.fromMillis(nowMs + PAIRING_TTL_MS), used: false,
      expireAt: expireAt("pairings", nowMs + PAIRING_TTL_MS),
      createdBy: uid!, createdAt: FieldValue.serverTimestamp(),
    });
    tx.create(db.collection(SITE_KEY_EVENTS).doc(), eventDoc({ branchId, olay: "kod-olusturuldu", epoch, yapanUid: uid! }));
    const siteUrl = branch.data()?.siteUrl;
    return { kod, bagliSite: typeof siteUrl === "string" && siteUrl ? siteUrl : null };
  });
  return {
    success: true, branchId, kod: r.kod, expiresAt: new Date(nowMs + PAIRING_TTL_MS).toISOString(),
    gecerlilikSn: PAIRING_TTL_MS / 1000,
    ...(r.bagliSite ? { uyari: "zaten-bagli", bagliSite: r.bagliSite } : {}),
  };
}

// ───────── pairSite (HTTPS POST, kimliksiz) ─────────

/**
 * IP başına başarısız deneme sayacı + kilit (bellek içi, örnek başına; soğuk başlatmada sıfırlanır).
 * [PAIR_FAIL_MAX] hata (kilit penceresi içinde) → [PAIR_LOCK_MS] kilit.
 */
export class PairingFailureTracker {
  private m = new Map<string, { start: number; count: number; lockedUntil: number }>();
  constructor(public max = PAIR_FAIL_MAX, public lockMs = PAIR_LOCK_MS, private maxKeys = 5000) {}
  locked(ip: string, nowMs: number): boolean {
    const e = this.m.get(ip);
    return !!e && e.lockedUntil > nowMs;
  }
  fail(ip: string, nowMs: number): void {
    if (this.m.size >= this.maxKeys) this.m.clear();
    let e = this.m.get(ip);
    if (!e || nowMs - e.start >= this.lockMs) e = { start: nowMs, count: 0, lockedUntil: 0 };
    e.count++;
    if (e.count >= this.max) { e.lockedUntil = nowMs + this.lockMs; e.start = nowMs; e.count = 0; }
    this.m.set(ip, e);
  }
}

export const PAIR_IP_LIMITER = new MemoryRateLimiter(20, 60_000, 5000);
export const PAIR_FAILURES = new PairingFailureTracker();

export interface PairSiteContext {
  projectId: string;
  qrMaster: string;
  menuMaster: string;
  rawBody: string;
  method: string;
  nowMs: number;
  ip?: string;
  ipLimiter?: MemoryRateLimiter;
  failures?: PairingFailureTracker;
}

const fail = (status: number, hata: string, mesaj: string): SyncResponse => ({ status, body: { ok: false, hata, mesaj } });
const INVALID = () => fail(401, "gecersiz-kod", "Eşleştirme kodu geçersiz veya süresi dolmuş.");

export const siteEndpoints = (projectId: string) => {
  const u = (n: string) => `https://${REGION}-${projectId}.cloudfunctions.net/${n}`;
  return { createCall: u("createCall"), callStatus: u("callStatus"), createQrOrder: u("createQrOrder"), syncMenu: u("syncMenu"), menuStatus: u("menuStatus") };
};

class InvalidCode extends Error {
  constructor(public neden: string, public branchId: string | null) { super(neden); }
}

/**
 * Sıra: yöntem → yapılandırma → gövde boyutu → IP sınırı → IP kilidi (hepsi okumasız) → JSON/siteUrl/sürüm (400) →
 * kod biçimi → transaction (var + used=false + süresi dolmamış + şube var) → used=true + şube siteUrl/sonEslesme + olay.
 * Kodla ilgili HER hata tek tip 401 "gecersiz-kod" (var/yok/kullanılmış/süresi dolmuş ayırt edilmez) ve IP'nin hata
 * sayacını artırır. Olay kaydına kod da özeti de YAZILMAZ.
 */
export async function pairSiteCore(db: Firestore, c: PairSiteContext): Promise<SyncResponse> {
  if (c.method !== "POST") return fail(405, "yalnizca-post", "Yalnızca POST.");
  if (!c.qrMaster || !c.menuMaster || !c.projectId) return fail(500, "sunucu-yapilandirilmamis", "Sunucu yapılandırılmamış.");
  if (Buffer.byteLength(c.rawBody, "utf8") > PAIR_BODY_MAX) return fail(413, "govde-cok-buyuk", "Gövde çok büyük.");
  const ip = c.ip || "bilinmiyor";
  if (c.ipLimiter && !c.ipLimiter.take(ip, c.nowMs)) return fail(429, "cok-fazla-istek", "Çok fazla istek. Biraz sonra tekrar deneyin.");
  const failures = c.failures ?? PAIR_FAILURES;
  if (failures.locked(ip, c.nowMs)) return fail(429, "cok-fazla-deneme", "Çok fazla hatalı deneme. 15 dakika sonra tekrar deneyin.");

  let p: Record<string, unknown>;
  try {
    const v = JSON.parse(c.rawBody);
    if (!v || typeof v !== "object" || Array.isArray(v)) throw new Error("nesne değil");
    p = v;
  } catch {
    return fail(400, "govde-gecersiz", "Gövde JSON nesnesi olmalı.");
  }
  const siteUrl = normalizeSiteUrl(p.siteUrl);
  if (!siteUrl) return fail(400, "site-adresi-gecersiz", `siteUrl https olmalı ve en çok ${SITE_URL_MAX} karakter.`);
  const surum = p.eklentiSurumu === undefined ? "" : p.eklentiSurumu;
  if (surum !== "" && (typeof surum !== "string" || !PLUGIN_VERSION_RE.test(surum))) {
    return fail(400, "eklenti-surumu-gecersiz", "eklentiSurumu geçersiz.");
  }

  const logFail = async (neden: string, branchId: string | null) => {
    failures.fail(ip, c.nowMs);
    logger.warn("pairSite: geçersiz kod", { neden, branchId });
    try {
      await db.collection(SITE_KEY_EVENTS).add(eventDoc({ branchId, olay: "eslesme-basarisiz", neden, epoch: null, yapanUid: null, siteUrl }));
    } catch (e) {
      logger.error("pairSite: olay yazılamadı", { hata: String(e) });
    }
    return INVALID();
  };

  const kod = normalizePairingCode(p.kod);
  if (!kod) return logFail("bicim", null);
  const ref = db.collection(PAIRINGS).doc(pairingHash(kod));

  let out: { branchId: string; epoch: number };
  try {
    out = await db.runTransaction(async (tx) => {
      const snap = await tx.get(ref);
      if (!snap.exists) throw new InvalidCode("yok", null);
      const d = snap.data()!;
      const branchId = typeof d.branchId === "string" ? d.branchId : "";
      if (d.used !== false) throw new InvalidCode("kullanilmis", branchId || null);
      if (!(d.expiresAt instanceof Timestamp) || d.expiresAt.toMillis() <= c.nowMs) throw new InvalidCode("suresi-dolmus", branchId || null);
      if (!BRANCH_ID_RE.test(branchId)) throw new InvalidCode("sube-gecersiz", null);
      const branchRef = db.collection("branches").doc(branchId);
      const branch = await tx.get(branchRef);
      if (!branch.exists) throw new InvalidCode("sube-yok", branchId);
      const epochs = acceptedEpochs(branch.data(), c.nowMs);
      if (!epochs) throw new Error("keyEpoch geçersiz");
      const epoch = epochs[0];
      tx.update(ref, { used: true, usedAt: FieldValue.serverTimestamp(), siteUrl, eklentiSurumu: surum, expireAt: expireAt("pairings", c.nowMs) });
      tx.update(branchRef, { siteUrl, sonEslesme: FieldValue.serverTimestamp() });
      tx.create(db.collection(SITE_KEY_EVENTS).doc(), eventDoc({
        branchId, olay: "eslesme-basarili", epoch, yapanUid: null, siteUrl, eklentiSurumu: surum,
      }));
      return { branchId, epoch };
    });
  } catch (e) {
    if (e instanceof InvalidCode) return logFail(e.neden, e.branchId);
    logger.error("pairSite: beklenmeyen hata", { hata: e instanceof Error ? e.message : String(e) });
    return fail(500, "sunucu-hatasi", "Sunucu hatası. Biraz sonra tekrar deneyin.");
  }

  return {
    status: 200,
    body: {
      ok: true, projectId: c.projectId, branchId: out.branchId, epoch: out.epoch,
      qrSiteKey: deriveSiteKey(c.qrMaster, QR_KEY_PREFIX, out.branchId, out.epoch),
      menuSiteKey: deriveSiteKey(c.menuMaster, MENU_KEY_PREFIX, out.branchId, out.epoch),
      uclar: siteEndpoints(c.projectId),
    },
  };
}
