import { createHash } from "node:crypto";
import { expireAt } from "./retention";
import { FieldValue, Timestamp, type Firestore } from "firebase-admin/firestore";
import { QR_KEY_PREFIX } from "./siteKey";
import { BRANCH_ID_RE, MemoryRateLimiter, verifySiteRequest, type SyncResponse } from "./siteAuth";
import { TABLE_SLUG_RE } from "./tables";

// ═════════ createCall / callStatus (WP sitesi → Firestore, siteKey "qr:" + keyEpoch) ═════════
// Amaç: sitelerin proje geneli servis hesabıyla calls'a doğrudan yazmasını kaldırmak.

/** createCall gövde üst sınırı (bayt; UTF-8). */
export const CREATE_CALL_BODY_MAX = 2048;
/** callStatus gövde üst sınırı. */
export const CALL_STATUS_BODY_MAX = 1024;
export const CALL_TIPS = ["garson", "hesap"] as const;
export type CallTip = (typeof CALL_TIPS)[number];
/** Yalnız tip=hesap; Android PaymentLabel nakit/kart/diğer olarak etiketler. */
export const ODEME_YONTEMLERI = ["nakit", "kart", "diger"] as const;
/** Aynı şube+masa+tip için bekleyen çağrı bu süreden yeniyse yenisi yazılmaz. */
export const CALL_DEDUP_WINDOW_MS = 2 * 60 * 60 * 1000;
/** İstemci kimliği (idempotency): WP her çağrı denemesi için üretir, yeniden denemede AYNI değeri gönderir. */
export const CLIENT_ID_RE = /^[A-Za-z0-9_-]{8,64}$/;
export const CALL_ID_RE = /^[A-Za-z0-9_-]{1,128}$/;
export const CALL_SOURCE = "site";

const CREATE_KEYS = new Set(["branchId", "masaNo", "masaSlug", "tip", "odemeYontemi", "istemciKimligi"]);
const STATUS_KEYS = new Set(["branchId", "callId"]);

/**
 * Bellek içi sınırlar (örnek başına; maxInstances ile çarpılır). IP sınırı şube OKUMASINDAN önce uygulanır:
 * imzasız/sahte istek Firestore okumasını ancak bu sınır kadar tetikleyebilir. Paylaşımlı barındırmada birçok site
 * aynı IP'den gelebileceği için IP sınırı cömerttir; şube sınırı imza doğrulandıktan sonradır.
 */
export const SITE_IP_LIMITER = new MemoryRateLimiter(600, 60_000, 5000);
export const CREATE_CALL_BRANCH_LIMITER = new MemoryRateLimiter(120, 60_000, 5000);
export const CALL_STATUS_BRANCH_LIMITER = new MemoryRateLimiter(600, 60_000, 5000);

/** Çağrı belge kimliği: şube + istemci kimliğinden (ayraç belirsizliği olmasın diye özet). */
export const siteCallId = (branchId: string, istemciKimligi: string) =>
  "site_" + createHash("sha256").update(`${branchId}\n${istemciKimligi}`).digest("hex").slice(0, 40);
/** Tekilleştirme kilidi: masa slug'ı ve tip "_" içermez → kimlik belirsiz değil. */
export const callDedupId = (branchId: string, masaNo: string, tip: string) => `${branchId}__${masaNo}__${tip}`;
export const CALL_DEDUP_COLLECTION = "call_dedup";

const fail = (status: number, hata: string, extra: Record<string, unknown> = {}): SyncResponse =>
  ({ status, body: { ok: false, hata, ...extra } });

export interface SiteRequestContext {
  masterSecret: string; rawBody: string; signatureHeader: string | undefined; nowMs: number; method: string;
  ip?: string;
  ipLimiter?: MemoryRateLimiter;
  branchLimiter?: MemoryRateLimiter;
}

/** Ortak ön kontroller: yöntem → boyut → JSON nesnesi → branchId. İmzadan ÖNCE yalnız bunlar (okumasız). */
function parseEnvelope(c: SiteRequestContext, maxBytes: number): { payload: Record<string, unknown>; branchId: string } | SyncResponse {
  if (c.method !== "POST") return fail(405, "Yalnızca POST.");
  if (Buffer.byteLength(c.rawBody, "utf8") > maxBytes) return fail(413, `Gövde en fazla ${maxBytes} bayt.`);
  let payload: Record<string, unknown>;
  try {
    const p = JSON.parse(c.rawBody);
    if (!p || typeof p !== "object" || Array.isArray(p)) throw new Error("obj");
    payload = p;
  } catch {
    return fail(400, "Gövde JSON nesnesi değil.");
  }
  const branchId = typeof payload.branchId === "string" ? payload.branchId : "";
  if (!BRANCH_ID_RE.test(branchId)) return fail(400, "branchId gerekli.");
  return { payload, branchId };
}

const unknownKey = (payload: Record<string, unknown>, allowed: Set<string>) => Object.keys(payload).find((k) => !allowed.has(k));

export interface CreateCallInput { masaNo: string; tip: CallTip; odemeYontemi?: string; istemciKimligi: string }

/** İmza SONRASI gövde doğrulaması; hata metni veya normalize girdi. */
export function parseCreateCall(payload: Record<string, unknown>): CreateCallInput | string {
  const bad = unknownKey(payload, CREATE_KEYS);
  if (bad !== undefined) return `Bilinmeyen alan: ${bad.slice(0, 40)}`;
  if (payload.masaNo !== undefined && payload.masaSlug !== undefined) return "masaNo ve masaSlug birlikte gönderilemez.";
  const rawMasa = payload.masaNo ?? payload.masaSlug;
  const masaNo = typeof rawMasa === "number" && Number.isInteger(rawMasa) && rawMasa >= 0 ? String(rawMasa)
    : typeof rawMasa === "string" ? rawMasa : "";
  if (!TABLE_SLUG_RE.test(masaNo)) return "masaNo/masaSlug gerekli (1-64; küçük harf, rakam, tire).";
  const tip = payload.tip;
  if (typeof tip !== "string" || !(CALL_TIPS as readonly string[]).includes(tip)) return "tip garson veya hesap olmalı.";
  let odemeYontemi: string | undefined;
  if (payload.odemeYontemi !== undefined && payload.odemeYontemi !== null) {
    if (tip !== "hesap") return "odemeYontemi yalnız hesap çağrısında gönderilir.";
    if (typeof payload.odemeYontemi !== "string" || !(ODEME_YONTEMLERI as readonly string[]).includes(payload.odemeYontemi)) {
      return "odemeYontemi nakit, kart veya diger olmalı.";
    }
    odemeYontemi = payload.odemeYontemi;
  }
  const istemciKimligi = payload.istemciKimligi;
  if (typeof istemciKimligi !== "string" || !CLIENT_ID_RE.test(istemciKimligi)) {
    return "istemciKimligi gerekli (8-64; harf, rakam, _ veya -).";
  }
  return { masaNo, tip: tip as CallTip, odemeYontemi, istemciKimligi };
}

/**
 * createCall çekirdeği. Sıra: yöntem → boyut → JSON → branchId → [imza: biçim/zaman → IP sınırı → şube okuması (keyEpoch)
 * → HMAC] → gövde doğrulaması → şube aktif mi → şube sınırı → TEK transaction:
 *   1) aynı istemciKimligi daha önce yazıldıysa (aynı içerik) → {id, yeni:false}; farklı içerik → 409
 *   2) şube+masa+tip kilidi bekleyen ve 2 saatten yeni bir çağrıyı gösteriyorsa → o çağrı {yeni:false}
 *   3) aksi halde calls/{siteCallId} + kilit yazılır → {yeni:true}
 * Eşzamanlı iki istek kilit belgesinde çakışır; Firestore transaction'ı yeniden dener → tek belge.
 */
export async function createCallCore(db: Firestore, c: SiteRequestContext): Promise<SyncResponse> {
  const env = parseEnvelope(c, CREATE_CALL_BODY_MAX);
  if ("status" in env) return env;
  const { payload, branchId } = env;
  const auth = await verifySiteRequest({
    db, masterSecret: c.masterSecret, prefix: QR_KEY_PREFIX, branchId, signed: c.rawBody, header: c.signatureHeader,
    nowMs: c.nowMs, epochMode: "branch", requireBranch: true, ip: c.ip, ipLimiter: c.ipLimiter,
  });
  if (!auth.ok) return auth.res;
  const input = parseCreateCall(payload);
  if (typeof input === "string") return fail(400, input);
  if (auth.branch!.data()?.aktif === false) return fail(409, "Şube pasif; çağrı alınmıyor.", { kod: "sube-pasif" });
  if (c.branchLimiter && !c.branchLimiter.take(branchId, c.nowMs)) {
    return fail(429, "Çok fazla çağrı. Lütfen bir dakika sonra tekrar deneyin.");
  }

  const callsCol = db.collection("calls");
  const callRef = callsCol.doc(siteCallId(branchId, input.istemciKimligi));
  const lockRef = db.collection(CALL_DEDUP_COLLECTION).doc(callDedupId(branchId, input.masaNo, input.tip));
  return db.runTransaction(async (tx) => {
    // Firestore: tüm okumalar yazmalardan önce.
    const [own, lock] = await Promise.all([tx.get(callRef), tx.get(lockRef)]);
    if (own.exists) {
      const d = own.data()!;
      if (d.branchId === branchId && d.masaNo === input.masaNo && d.tip === input.tip && (d.odemeYontemi ?? undefined) === input.odemeYontemi) {
        return { status: 200, body: { id: own.id, yeni: false } };
      }
      return fail(409, "Bu istemciKimligi farklı içerikle kullanılmış.", { kod: "farkli-icerik" });
    }
    const l = lock.data();
    const lockedId = typeof l?.callId === "string" && CALL_ID_RE.test(l.callId) ? l.callId : "";
    const lockedAt = l?.createdAt instanceof Timestamp ? l.createdAt.toMillis() : -Infinity;
    if (lockedId && c.nowMs - lockedAt < CALL_DEDUP_WINDOW_MS) {
      const prev = await tx.get(callsCol.doc(lockedId));
      const p = prev.data();
      if (prev.exists && p?.durum === "bekliyor" && p.branchId === branchId) {
        return { status: 200, body: { id: prev.id, yeni: false } };
      }
    }
    // Alanlar: Android Call modeli (AppViewModel.parseCallDoc / CallsForegroundService) ile birebir.
    const doc: Record<string, unknown> = {
      branchId, masaNo: input.masaNo, tip: input.tip, durum: "bekliyor", createdAt: FieldValue.serverTimestamp(),
      istemciKimligi: input.istemciKimligi, kaynak: CALL_SOURCE, expireAt: expireAt("calls", c.nowMs),
    };
    if (input.odemeYontemi) doc.odemeYontemi = input.odemeYontemi;
    tx.create(callRef, doc);
    tx.set(lockRef, { branchId, masaNo: input.masaNo, tip: input.tip, callId: callRef.id, createdAt: Timestamp.fromMillis(c.nowMs), expireAt: expireAt("call_dedup", c.nowMs) });
    return { status: 200, body: { id: callRef.id, yeni: true } };
  });
}

/**
 * callStatus çekirdeği: {branchId, callId} → yalnız {durum, tip, guncellenme}. Belge yoksa veya başka şubeninse
 * {durum:"yok"} (ayrım yapılmaz: başka şubenin çağrı kimliğinin varlığı sızmaz). guncellenme = belgenin son yazım
 * zamanı (Firestore updateTime, ISO-8601).
 */
export async function callStatusCore(db: Firestore, c: SiteRequestContext): Promise<SyncResponse> {
  const env = parseEnvelope(c, CALL_STATUS_BODY_MAX);
  if ("status" in env) return env;
  const { payload, branchId } = env;
  const auth = await verifySiteRequest({
    db, masterSecret: c.masterSecret, prefix: QR_KEY_PREFIX, branchId, signed: c.rawBody, header: c.signatureHeader,
    nowMs: c.nowMs, epochMode: "branch", requireBranch: true, ip: c.ip, ipLimiter: c.ipLimiter,
  });
  if (!auth.ok) return auth.res;
  const bad = unknownKey(payload, STATUS_KEYS);
  if (bad !== undefined) return fail(400, `Bilinmeyen alan: ${bad.slice(0, 40)}`);
  const callId = typeof payload.callId === "string" ? payload.callId : "";
  if (!CALL_ID_RE.test(callId)) return fail(400, "callId gerekli.");
  if (c.branchLimiter && !c.branchLimiter.take(branchId, c.nowMs)) {
    return fail(429, "Çok fazla istek. Lütfen bir dakika sonra tekrar deneyin.");
  }
  const snap = await db.collection("calls").doc(callId).get();
  const d = snap.data();
  if (!snap.exists || d?.branchId !== branchId) return { status: 200, body: { durum: "yok" } };
  return {
    status: 200,
    body: {
      durum: typeof d.durum === "string" ? d.durum : "",
      tip: typeof d.tip === "string" ? d.tip : "",
      guncellenme: snap.updateTime ? snap.updateTime.toDate().toISOString() : null,
    },
  };
}
