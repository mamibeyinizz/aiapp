// F8: fiş bildirimleri (FCM, yüksek öncelikli DATA mesajı; notification bloğu YOK).
// Yeni fiş → şubenin o istasyon rolündeki aktif kullanıcıları. X→hazir (teslim→hazir HARİÇ) → oluşturan (Firebase
// kullanıcısıysa) + şubenin komileri. Geçersiz token → users/{uid}.fcmToken = "" (yalnızca token hâlâ aynıysa).
import type { Firestore } from "firebase-admin/firestore";
import * as logger from "firebase-functions/logger";
import { str } from "./staffUser";

/** firebase-admin Messaging'in kullandığımız alt kümesi (testte sahte). */
export interface PushMessage {
  token: string;
  data: Record<string, string>;
  android: { priority: "high"; ttl: number };
}
export interface PushMessenger {
  sendEach(messages: PushMessage[]): Promise<{ responses: Array<{ success: boolean; error?: { code?: string } }> }>;
}

export const PUSH_TTL_MS = 10 * 60 * 1000;
export const SUMMARY_MAX = 100;
const SEND_LIMIT = 500;
const STATION_ROLES = ["mutfak", "bar"] as const;
const READY_CREATOR_ROLES = ["garson", "mudur", "admin"];
export const INVALID_TOKEN_CODES = new Set(["messaging/registration-token-not-registered", "messaging/invalid-registration-token"]);

export interface PushResult { hedef: number; gonderilen: number; basarisiz: number; temizlenen: number }
const EMPTY: PushResult = { hedef: 0, gonderilen: 0, basarisiz: 0, temizlenen: 0 };

/** "2× Lahmacun (Duble), 1× Ayran +1" — en çok 3 kalem, ≤100 karakter. Not/müşteri notu YAZILMAZ. */
export function ticketSummary(kalemler: unknown): string {
  const list = Array.isArray(kalemler) ? kalemler : [];
  const parts = list.map((k) => {
    const o = (k ?? {}) as Record<string, unknown>;
    const adet = typeof o.adet === "number" ? o.adet : 1;
    const p = str(o.porsiyonAd);
    return `${adet}× ${str(o.ad) || "Ürün"}${p ? ` (${p})` : ""}`;
  });
  let out = parts.slice(0, 3).join(", ");
  if (parts.length > 3) out += ` +${parts.length - 3}`;
  return out.length > SUMMARY_MAX ? out.slice(0, SUMMARY_MAX - 1) + "…" : out;
}

interface Recipient { uid: string; token: string; hedef: string }

const usable = (d: FirebaseFirestore.DocumentData | undefined): string =>
  d && d.aktif !== false && typeof d.fcmToken === "string" ? d.fcmToken.trim() : "";

async function roleRecipients(db: Firestore, branchId: string, rol: string): Promise<Recipient[]> {
  const q = await db.collection("users").where("branchId", "==", branchId).where("rol", "==", rol).get();
  return q.docs.map((d) => ({ uid: d.id, token: usable(d.data()), hedef: `rol:${rol}` })).filter((r) => r.token);
}

function baseData(type: string, ticketId: string, t: Record<string, unknown>): Record<string, string> {
  return {
    type, ticketId, branchId: str(t.branchId), masaAd: str(t.masaAd), istasyon: str(t.istasyon), ozet: ticketSummary(t.kalemler),
  };
}

/** Aynı token bir kez (ilk gelen hedef kalır). */
async function send(db: Firestore, messenger: PushMessenger, recipients: Recipient[], data: Record<string, string>): Promise<PushResult> {
  const seen = new Set<string>();
  const list = recipients.filter((r) => (seen.has(r.token) ? false : (seen.add(r.token), true)));
  if (!list.length) return { ...EMPTY };
  const res: PushResult = { hedef: list.length, gonderilen: 0, basarisiz: 0, temizlenen: 0 };
  const invalid = new Set<string>();
  for (let i = 0; i < list.length; i += SEND_LIMIT) {
    const chunk = list.slice(i, i + SEND_LIMIT);
    const r = await messenger.sendEach(chunk.map((x) => ({
      token: x.token, data: { ...data, hedef: x.hedef }, android: { priority: "high", ttl: PUSH_TTL_MS },
    })));
    r.responses.forEach((resp, j) => {
      if (resp.success) res.gonderilen++;
      else {
        res.basarisiz++;
        if (INVALID_TOKEN_CODES.has(resp.error?.code ?? "")) invalid.add(chunk[j].token);
      }
    });
  }
  // Geçersiz token: o token'ı tutan kullanıcılar (aynı token birden çok kullanıcıda olabilir: ortak tablet).
  for (const token of invalid) {
    for (const uid of recipients.filter((r) => r.token === token).map((r) => r.uid)) {
      const ref = db.collection("users").doc(uid);
      const cleared = await db.runTransaction(async (tx) => {
        const s = await tx.get(ref);
        if (!s.exists || s.data()?.fcmToken !== token) return false; // bu arada yenilendiyse yeni token'ı silme
        tx.update(ref, { fcmToken: "" });
        return true;
      });
      if (cleared) res.temizlenen++;
    }
  }
  return res;
}

/** tickets/{id} oluşturuldu: durum 'yeni' ve istasyon mutfak/bar ise o istasyon rolüne. */
export async function onTicketCreatedCore(
  db: Firestore, messenger: PushMessenger, ticketId: string, t: Record<string, unknown> | undefined,
): Promise<PushResult> {
  if (!t || t.durum !== "yeni") return { ...EMPTY };
  const ist = str(t.istasyon);
  const branchId = str(t.branchId);
  if (!branchId || !(STATION_ROLES as readonly string[]).includes(ist)) return { ...EMPTY };
  try {
    return await send(db, messenger, await roleRecipients(db, branchId, ist), baseData("ticket_new", ticketId, t));
  } catch (e) {
    logger.error("onTicketCreated: bildirim gönderilemedi", { ticketId, hata: String(e) });
    return { ...EMPTY };
  }
}

/** X→hazir (teslim→hazir HARİÇ: teslimi geri alma): oluşturan (users belgesi var, aktif, garson/müdür/admin) + komiler. */
export async function onTicketUpdatedCore(
  db: Firestore, messenger: PushMessenger, ticketId: string,
  before: Record<string, unknown> | undefined, after: Record<string, unknown> | undefined,
): Promise<PushResult> {
  if (!before || !after || after.durum !== "hazir" || before.durum === "hazir" || before.durum === "teslim") return { ...EMPTY };
  const branchId = str(after.branchId);
  if (!branchId) return { ...EMPTY };
  try {
    const recipients: Recipient[] = [];
    const uid = str(after.olusturanUid);
    // WP numaralı olusturanUid'in users belgesi yoktur → gönderim yok. "/" içeren değer belge yolu olamaz.
    if (uid && !uid.includes("/")) {
      const u = await db.collection("users").doc(uid).get();
      const d = u.data();
      const token = usable(d);
      const rol = str(d?.rol);
      const sameBranch = rol === "admin" || str(d?.branchId) === branchId;
      if (u.exists && token && READY_CREATOR_ROLES.includes(rol) && sameBranch) recipients.push({ uid, token, hedef: `uid:${uid}` });
    }
    recipients.push(...await roleRecipients(db, branchId, "komi"));
    return await send(db, messenger, recipients, baseData("ticket_ready", ticketId, after));
  } catch (e) {
    logger.error("onTicketUpdated: bildirim gönderilemedi", { ticketId, hata: String(e) });
    return { ...EMPTY };
  }
}
