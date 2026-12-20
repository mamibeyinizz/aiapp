import { createHmac, timingSafeEqual } from "node:crypto";
import { Timestamp, type DocumentSnapshot, type Firestore } from "firebase-admin/firestore";
import * as logger from "firebase-functions/logger";
import { deriveSiteKey } from "./siteKey";

// ═════════ WP sitesi → Cloud Functions imza doğrulaması (TEK yardımcı) ═════════
// createQrOrder, syncMenu, menuStatus, createCall, callStatus bu dosyayı kullanır.

export const SIGNATURE_HEADER = "x-qrs-signature";
export const MAX_SKEW_MS = 5 * 60 * 1000;
export const BRANCH_ID_RE = /^[A-Za-z0-9_-]{1,128}$/;

/** HTTP cevabı (onRequest sarmalayıcısı yazar). */
export interface SyncResponse { status: number; body: Record<string, unknown> }

/** Bellek içi sabit pencereli sayaç (örnek başına; Firestore'a yazmaz). */
export class MemoryRateLimiter {
  private hits = new Map<string, { start: number; count: number }>();
  constructor(public max = 30, public windowMs = 60_000, private maxKeys = 2000) {}
  take(key: string, nowMs: number): boolean {
    if (this.hits.size > this.maxKeys) this.hits.clear();
    const h = this.hits.get(key);
    if (!h || nowMs - h.start >= this.windowMs) { this.hits.set(key, { start: nowMs, count: 1 }); return true; }
    if (h.count >= this.max) return false;
    h.count++;
    return true;
  }
}

/** İmza başlığı: `t=<unix saniye>,v1=<hex HMAC-SHA256(secret, "<t>.<imzalanan dizgi>")>`. */
export function signBody(secret: string, rawBody: string, tSeconds: number): string {
  const v1 = createHmac("sha256", secret).update(`${tSeconds}.${rawBody}`).digest("hex");
  return `t=${tSeconds},v1=${v1}`;
}

interface ParsedSignature { t: number; mac: Buffer }

/** Biçim + ±5 dk zaman penceresi (anahtarsız, okumasız). Hata metni veya ayrıştırılmış imza. */
export function parseSignatureHeader(header: string | undefined, nowMs: number): ParsedSignature | string {
  if (!header) return "İmza yok.";
  const parts = Object.fromEntries(
    header.split(",").map((p) => p.trim().split("=", 2)).filter((kv) => kv.length === 2) as [string, string][],
  );
  const t = Number(parts.t);
  const v1 = parts.v1 ?? "";
  if (!Number.isInteger(t) || !/^[0-9a-f]{64}$/.test(v1)) return "İmza biçimi geçersiz.";
  if (Math.abs(nowMs - t * 1000) > MAX_SKEW_MS) return "İmza zaman damgası geçersiz (±5 dk).";
  return { t, mac: Buffer.from(v1, "hex") };
}

/** Sabit zamanlı karşılaştırma; adayların HEPSİ hesaplanır (erken çıkış yok). */
function macMatchesAny(keys: string[], signed: string, sig: ParsedSignature): boolean {
  let ok = false;
  for (const k of keys) {
    const expected = createHmac("sha256", k).update(`${sig.t}.${signed}`).digest();
    if (expected.length === sig.mac.length && timingSafeEqual(expected, sig.mac)) ok = true;
  }
  return ok;
}

/** Eski tekil doğrulayıcı (davranış aynı): biçim, ±5 dk, sabit zamanlı karşılaştırma. Geçerliyse null. */
export function verifySignature(secret: string, rawBody: string, header: string | undefined, nowMs: number): string | null {
  if (!secret) return "Sunucu yapılandırılmamış.";
  const sig = parseSignatureHeader(header, nowMs);
  if (typeof sig === "string") return sig;
  return macMatchesAny([secret], rawBody, sig) ? null : "İmza geçersiz.";
}

/**
 * Şubenin kabul edilen anahtar dönemleri: güncel `keyEpoch` (yoksa 0); `keyEpochOncekiBitis` (Timestamp) gelecekteyse
 * bir önceki dönem de. Geçersiz keyEpoch (tam sayı değil / negatif) → null (yapılandırma hatası; sessizce 0 sayılmaz,
 * yoksa döndürülmüş eski anahtar yeniden açılırdı).
 */
export function acceptedEpochs(branch: FirebaseFirestore.DocumentData | undefined, nowMs: number): number[] | null {
  const raw = branch?.keyEpoch;
  if (raw === undefined || raw === null) return [0];
  if (typeof raw !== "number" || !Number.isInteger(raw) || raw < 0) return null;
  const out = [raw];
  const until = branch?.keyEpochOncekiBitis;
  if (raw >= 1 && until instanceof Timestamp && until.toMillis() > nowMs) out.push(raw - 1);
  return out;
}

export interface SiteAuthInput {
  db: Firestore;
  masterSecret: string;
  /** QR_KEY_PREFIX | MENU_KEY_PREFIX */
  prefix: string;
  branchId: string;
  /** İmzalanan dizgi (gövde ya da uç özel dizgi). */
  signed: string;
  header: string | undefined;
  nowMs: number;
  /**
   * "branch": şube belgesi okunur, keyEpoch uygulanır (qr uçları).
   * "none": okuma YOK, yalnız epoch 0 (menü uçları; B1'de menuStatus'un "tek okuma" sözleşmesi korunur).
   */
  epochMode: "branch" | "none";
  /** true: şube belgesi yoksa 401 (varlık sızdırmaz). false: yoksa epoch 0 (eski uçların 404 akışı korunur). */
  requireBranch?: boolean;
  /** İstemci IP'si + sınırlayıcı: verilirse şube OKUMASINDAN ÖNCE uygulanır. */
  ip?: string;
  ipLimiter?: MemoryRateLimiter;
}

export type SiteAuthResult =
  | { ok: true; branch: DocumentSnapshot | null }
  | { ok: false; res: SyncResponse };

const deny = (status: number, hata: string): SiteAuthResult => ({ ok: false, res: { status, body: { ok: false, hata } } });

/**
 * Sıra (maliyet sırası): ana sır var mı → başlık biçimi + ±5 dk (okumasız) → IP sınırı (okumasız)
 * → [epochMode=branch] şube belgesi TEK okuma → kabul edilen dönemlerin anahtarlarıyla sabit zamanlı karşılaştırma.
 * İmzasız/biçimsiz/eski istek Firestore okuması tetiklemez.
 */
export async function verifySiteRequest(i: SiteAuthInput): Promise<SiteAuthResult> {
  if (!i.masterSecret) return deny(401, "Sunucu yapılandırılmamış.");
  const sig = parseSignatureHeader(i.header, i.nowMs);
  if (typeof sig === "string") return deny(401, sig);
  if (i.ipLimiter && !i.ipLimiter.take(i.ip || "bilinmiyor", i.nowMs)) {
    return deny(429, "Çok fazla istek. Lütfen bir dakika sonra tekrar deneyin.");
  }

  let branch: DocumentSnapshot | null = null;
  let epochs = [0];
  if (i.epochMode === "branch") {
    branch = await i.db.collection("branches").doc(i.branchId).get();
    if (!branch.exists) {
      if (i.requireBranch) return deny(401, "İmza geçersiz.");
    } else {
      const e = acceptedEpochs(branch.data(), i.nowMs);
      if (!e) {
        logger.warn("siteAuth: geçersiz keyEpoch", { branchId: i.branchId });
        return deny(500, "Şube anahtar dönemi geçersiz.");
      }
      epochs = e;
    }
  }
  const keys = epochs.map((e) => deriveSiteKey(i.masterSecret, i.prefix, i.branchId, e));
  if (!macMatchesAny(keys, i.signed, sig)) return deny(401, "İmza geçersiz.");
  return { ok: true, branch };
}
