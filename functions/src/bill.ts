// F7: hesap (tableBill), masa kapanışı (closeTable), zamanlanmış temizlik (cleanupOrders).
import { createHash } from "node:crypto";
import { HttpsError } from "firebase-functions/v2/https";
import { FieldValue, Timestamp, type Firestore } from "firebase-admin/firestore";
import { consumeRateLimit, loadActor, str, type Deps, type RateLimit } from "./staffUser";
import { tableDisplayName } from "./tables";

export const MAX_ORDERS_PER_TABLE = 50;
export const MAX_PAYMENTS = 10;
export const PAYMENT_METHODS = ["nakit", "kart", "diger"] as const;
export const CLOSE_ID_RE = /^[A-Za-z0-9_-]{8,64}$/;
const OPEN_TICKET = new Set(["yeni", "hazirlaniyor", "hazir"]);

export const BILL_RATE: RateLimit = { max: 60, windowMs: 60_000, message: "Çok fazla hesap isteği. Lütfen bir dakika sonra tekrar deneyin." };
export const CLOSE_RATE: RateLimit = { max: 20, windowMs: 60_000, message: "Çok fazla kapanış denemesi. Lütfen bir dakika sonra tekrar deneyin." };

export interface BillLine {
  ad: string; adet: number; birimKurus: number; tutarKurus: number; istasyon: string;
  porsiyonAd?: string; ekstraAdlar?: string[]; not?: string; iptal: boolean;
}
export interface BillOrder {
  orderId: string; kaynak: string; olusturanAd: string; createdAt: string | null;
  fiyatFarkUyari: boolean; kampanyaUygulanmadi: boolean;
  kalemler: BillLine[]; toplamKurus: number; iptalFisler: string[]; acikFisler: string[];
}
export interface BillWarning { tip: "teslim-edilmedi" | "onay-bekleyen-qr"; orderId: string; fisId?: string; istasyon?: string; durum?: string }
export interface Bill {
  branchId: string; tableId: string; masaAd: string; masaNo: string;
  siparisler: BillOrder[]; toplamKurus: number; uyarilar: BillWarning[]; hesapOzeti: string;
}

/** Okuyucu: transaction içinde tx.get, dışında doğrudan get. */
interface Reader {
  q(query: FirebaseFirestore.Query): Promise<FirebaseFirestore.QuerySnapshot>;
  d(ref: FirebaseFirestore.DocumentReference): Promise<FirebaseFirestore.DocumentSnapshot>;
}
const direct: Reader = { q: (x) => x.get(), d: (x) => x.get() };
const txReader = (tx: FirebaseFirestore.Transaction): Reader => ({ q: (x) => tx.get(x), d: (x) => tx.get(x) });

const iso = (v: unknown): string | null => (v instanceof Timestamp ? v.toDate().toISOString() : null);
const int = (v: unknown): number => (typeof v === "number" && Number.isInteger(v) && v >= 0 ? v : 0);

function lineFrom(raw: Record<string, unknown>, istasyon: string, iptal: boolean): BillLine {
  const adet = int(raw.adet), birim = int(raw.fiyatKurus);
  const l: BillLine = { ad: str(raw.ad), adet, birimKurus: birim, tutarKurus: iptal ? 0 : adet * birim, istasyon, iptal };
  if (str(raw.porsiyonAd)) l.porsiyonAd = str(raw.porsiyonAd);
  if (Array.isArray(raw.ekstraAdlar) && raw.ekstraAdlar.length) l.ekstraAdlar = raw.ekstraAdlar.map(String);
  else if (Array.isArray(raw.ekstralar) && raw.ekstralar.length) {
    l.ekstraAdlar = raw.ekstralar.map((e) => str((e as Record<string, unknown>)?.ad)).filter(Boolean);
  }
  if (str(raw.not)) l.not = str(raw.not);
  return l;
}

/**
 * Masanın hesabı. Toplam = iptal OLMAYAN fişlerin kalemleri (orders.araToplamKurus iptali yansıtmaz).
 * Kalem kaynağı sipariş belgesindeki `kalemler` (F7'den önceki garson siparişlerinde yoksa fişlerdeki kalemler).
 */
async function readBill(db: Firestore, r: Reader, branchId: string, tableId: string): Promise<Bill> {
  const tableSnap = await r.d(db.collection("tables").doc(tableId));
  if (!tableSnap.exists || str(tableSnap.data()?.branchId) !== branchId) throw new HttpsError("not-found", "Masa bulunamadı.");
  const td = tableSnap.data()!;
  const masaNo = typeof td.masaNo === "number" ? String(td.masaNo) : str(td.masaNo);
  const orders = db.collection("orders").where("branchId", "==", branchId).where("tableId", "==", tableId);
  const open = await r.q(orders.where("durum", "==", "acik").limit(MAX_ORDERS_PER_TABLE + 1));
  if (open.size > MAX_ORDERS_PER_TABLE) throw new HttpsError("failed-precondition", `Masada ${MAX_ORDERS_PER_TABLE}'den fazla açık sipariş var.`);
  const pendingQr = await r.q(orders.where("durum", "==", "onay_bekliyor").limit(10));

  const docs = [...open.docs].sort((a, b) => (a.data().createdAt?.toMillis?.() ?? 0) - (b.data().createdAt?.toMillis?.() ?? 0) || a.id.localeCompare(b.id));
  const siparisler: BillOrder[] = [];
  const uyarilar: BillWarning[] = [];
  for (const o of docs) {
    const od = o.data();
    const fisIds: string[] = Array.isArray(od.fisler) ? od.fisler.filter((x: unknown) => typeof x === "string" && x && !x.includes("/")) : [];
    const tickets = new Map<string, Record<string, unknown>>();
    for (const id of fisIds) {
      const t = await r.d(db.collection("tickets").doc(id));
      if (t.exists) tickets.set(id, t.data()!);
    }
    const iptalIst = new Set<string>(), iptalFisler: string[] = [], acikFisler: string[] = [];
    for (const [id, t] of tickets) {
      const durum = str(t.durum);
      if (durum === "iptal") { iptalIst.add(str(t.istasyon)); iptalFisler.push(id); }
      else if (OPEN_TICKET.has(durum)) {
        acikFisler.push(id);
        uyarilar.push({ tip: "teslim-edilmedi", orderId: o.id, fisId: id, istasyon: str(t.istasyon), durum });
      }
    }
    let kalemler: BillLine[];
    if (Array.isArray(od.kalemler)) {
      kalemler = (od.kalemler as Array<Record<string, unknown>>).map((k) => lineFrom(k, str(k.istasyon), iptalIst.has(str(k.istasyon))));
    } else {
      kalemler = [];
      for (const [, t] of tickets) {
        const ist = str(t.istasyon);
        for (const k of (Array.isArray(t.kalemler) ? t.kalemler : []) as Array<Record<string, unknown>>) kalemler.push(lineFrom(k, ist, iptalIst.has(ist)));
      }
    }
    const kaynak = str(od.kaynak) || "garson";
    siparisler.push({
      orderId: o.id, kaynak, olusturanAd: str(od.olusturanAd), createdAt: iso(od.createdAt),
      fiyatFarkUyari: od.fiyatFarkUyari === true, kampanyaUygulanmadi: kaynak !== "qr",
      kalemler, toplamKurus: kalemler.reduce((s, k) => s + k.tutarKurus, 0), iptalFisler: iptalFisler.sort(), acikFisler: acikFisler.sort(),
    });
  }
  for (const p of pendingQr.docs) uyarilar.push({ tip: "onay-bekleyen-qr", orderId: p.id });

  const toplamKurus = siparisler.reduce((s, o) => s + o.toplamKurus, 0);
  const masaAd = tableDisplayName(td, tableId);
  // Özet: sipariş kimlikleri + fiş durumları + uyarılar + toplam. Ekran açıldıktan sonra değişen her şey özeti değiştirir.
  const ozet = JSON.stringify([
    siparisler.map((o) => [o.orderId, o.toplamKurus, o.iptalFisler, o.acikFisler]),
    uyarilar.filter((u) => u.tip === "onay-bekleyen-qr").map((u) => u.orderId).sort(), toplamKurus,
  ]);
  return {
    branchId, tableId, masaAd, masaNo, siparisler, toplamKurus, uyarilar,
    hesapOzeti: createHash("sha256").update(ozet).digest("hex").slice(0, 32),
  };
}

async function billActor(db: Firestore, callerUid: string | undefined, data: { branchId?: unknown; tableId?: unknown } | undefined) {
  if (!callerUid) throw new HttpsError("unauthenticated", "Oturum bulunamadı. Lütfen tekrar giriş yapın.");
  const actor = await loadActor(db, callerUid, ["admin", "mudur", "garson"], "Personel");
  const reqBranch = str(data?.branchId);
  if (actor.role !== "admin" && reqBranch && reqBranch !== actor.branchId) {
    throw new HttpsError("permission-denied", "Yalnızca kendi şubenizin masalarını kapatabilirsiniz.");
  }
  const branchId = actor.role === "admin" ? reqBranch : actor.branchId;
  if (!branchId || branchId.includes("/")) throw new HttpsError("invalid-argument", "Şube seçilmelidir.");
  const tableId = str(data?.tableId);
  if (!tableId || tableId.includes("/")) throw new HttpsError("invalid-argument", "Masa seçilmelidir.");
  return { actor, branchId, tableId };
}

export interface TableBillInput { branchId?: unknown; tableId?: unknown }

/** tableBill (callable, salt okuma): garson/müdür kendi şubesi, admin her şube. */
export async function tableBillCore(deps: Deps, callerUid: string | undefined, data: TableBillInput | undefined): Promise<Bill> {
  const { db } = deps;
  const { branchId, tableId } = await billActor(db, callerUid, data);
  await consumeRateLimit(db, `bill_${callerUid}`, (deps.now ?? Date.now)(), BILL_RATE);
  return readBill(db, direct, branchId, tableId);
}

export interface Payment { yontem: (typeof PAYMENT_METHODS)[number]; tutarKurus: number }

export function parsePayments(raw: unknown): Payment[] {
  if (!Array.isArray(raw) || raw.length === 0 || raw.length > MAX_PAYMENTS) {
    throw new HttpsError("invalid-argument", `odemeler 1-${MAX_PAYMENTS} elemanlı liste olmalı.`);
  }
  return raw.map((p, i) => {
    const o = (p ?? {}) as Record<string, unknown>;
    if (!PAYMENT_METHODS.includes(o.yontem as Payment["yontem"])) throw new HttpsError("invalid-argument", `Ödeme ${i + 1}: yöntem nakit, kart veya diger olmalı.`);
    if (typeof o.tutarKurus !== "number" || !Number.isInteger(o.tutarKurus) || o.tutarKurus < 0) {
      throw new HttpsError("invalid-argument", `Ödeme ${i + 1}: tutarKurus 0 veya pozitif tam sayı olmalı.`);
    }
    return { yontem: o.yontem as Payment["yontem"], tutarKurus: o.tutarKurus };
  });
}

/**
 * Ödemeleri siparişlere sırayla dağıtır (her siparişin Σ = kendi toplamı). Tek ödemede her sipariş
 * [{yontem, tutarKurus: siparişToplamı}] alır; bölünmüş ödemede deterministik açgözlü dağıtım.
 */
export function allocatePayments(payments: Payment[], totals: number[]): Payment[][] {
  const rest = payments.map((p) => ({ ...p }));
  let pi = 0;
  return totals.map((total) => {
    const out: Payment[] = [];
    let need = total;
    while (need > 0 && pi < rest.length) {
      const take = Math.min(need, rest[pi].tutarKurus);
      if (take > 0) {
        const last = out[out.length - 1];
        if (last && last.yontem === rest[pi].yontem) last.tutarKurus += take; else out.push({ yontem: rest[pi].yontem, tutarKurus: take });
      }
      rest[pi].tutarKurus -= take; need -= take;
      if (rest[pi].tutarKurus === 0) pi++;
    }
    return out;
  });
}

export interface CloseTableInput extends TableBillInput { closeId?: unknown; hesapOzeti?: unknown; odemeler?: unknown; force?: unknown }
export type CloseTableResult =
  | { ok: true; kapanisId: string; toplamKurus: number; siparisSayisi: number; onaylananHesapCagrilari: number; tekrar: boolean }
  | { ok: false; kod: "hesap-degisti"; hesap: Bill }
  | { ok: false; kod: "onay-gerekli"; onayGerekli: true; uyarilar: BillWarning[]; hesap: Bill };

const closedResult = (d: FirebaseFirestore.DocumentData, id: string, tekrar: boolean): CloseTableResult => ({
  ok: true, kapanisId: id, toplamKurus: int(d.toplamKurus), siparisSayisi: (d.siparisIdler ?? []).length,
  onaylananHesapCagrilari: (d.hesapCagrilari ?? []).length, tekrar,
});

/**
 * closeTable: masanın tüm `acik` siparişleri TEK transaction'da `kapandi`. İdempotent (`table_closes/{closeId}`).
 * Sıra: kimlik/çağıran → girdi → (closeId varsa önceki sonuç; başka masa/kişi → already-exists) → oran sınırı →
 * transaction: hesap yeniden okunur → özet farklıysa `hesap-degisti` → uyarı var ve force yoksa `onay-gerekli` →
 * Σ ödeme == toplam → yazma. Force'ta açık fişler OLDUĞU GİBİ kalır (ödeme onları kapsar; iptal ayrı akış).
 */
export async function closeTableCore(deps: Deps, callerUid: string | undefined, data: CloseTableInput | undefined): Promise<CloseTableResult> {
  const { db } = deps;
  const nowMs = (deps.now ?? Date.now)();
  const { actor, branchId, tableId } = await billActor(db, callerUid, data);
  const closeId = str(data?.closeId);
  if (!CLOSE_ID_RE.test(closeId)) throw new HttpsError("invalid-argument", "Geçersiz kapanış kimliği.");
  const hesapOzeti = str(data?.hesapOzeti);
  if (!hesapOzeti) throw new HttpsError("invalid-argument", "hesapOzeti gerekli (önce tableBill).");
  const odemeler = parsePayments(data?.odemeler);
  const force = data?.force === true;

  const closeRef = db.collection("table_closes").doc(closeId);
  const existing = (d: FirebaseFirestore.DocumentData): CloseTableResult => {
    if (d.branchId !== branchId || d.tableId !== tableId || d.kapatanUid !== callerUid) {
      throw new HttpsError("already-exists", "Bu kapanış kimliği başka bir kapanışa ait.");
    }
    return closedResult(d, closeId, true);
  };
  const pre = await closeRef.get();
  if (pre.exists) return existing(pre.data()!);

  await consumeRateLimit(db, `close_${callerUid}`, nowMs, CLOSE_RATE);

  return db.runTransaction(async (tx): Promise<CloseTableResult> => {
    const again = await tx.get(closeRef);
    if (again.exists) return existing(again.data()!);
    const r = txReader(tx);
    const bill = await readBill(db, r, branchId, tableId);
    if (bill.siparisler.length === 0) throw new HttpsError("failed-precondition", "Masada açık sipariş yok.");
    if (bill.hesapOzeti !== hesapOzeti) return { ok: false, kod: "hesap-degisti", hesap: bill };
    if (bill.uyarilar.length && !force) return { ok: false, kod: "onay-gerekli", onayGerekli: true, uyarilar: bill.uyarilar, hesap: bill };
    const sum = odemeler.reduce((s, p) => s + p.tutarKurus, 0);
    if (sum !== bill.toplamKurus) {
      throw new HttpsError("invalid-argument", `Ödeme toplamı (${sum}) hesapla (${bill.toplamKurus}) uyuşmuyor.`);
    }

    // Bekleyen hesap çağrıları (masaNo = tables.masaNo; WP slug'ı). Okumalar yazmalardan önce.
    const callRefs: FirebaseFirestore.DocumentReference[] = [];
    if (bill.masaNo) {
      const cands: Array<string | number> = [bill.masaNo];
      if (/^\d+$/.test(bill.masaNo)) cands.push(Number(bill.masaNo));
      for (const c of cands) {
        const q = await tx.get(db.collection("calls").where("branchId", "==", branchId).where("tip", "==", "hesap")
          .where("durum", "==", "bekliyor").where("masaNo", "==", c).limit(20));
        q.docs.forEach((d) => { if (!callRefs.some((x) => x.id === d.id)) callRefs.push(d.ref); });
      }
    }

    const now = FieldValue.serverTimestamp();
    const shares = allocatePayments(odemeler, bill.siparisler.map((o) => o.toplamKurus));
    bill.siparisler.forEach((o, i) => {
      tx.update(db.collection("orders").doc(o.orderId), {
        durum: "kapandi", odendiAt: now, odemeAlanUid: callerUid, odemeAlanAd: actor.actorName,
        odemeler: shares[i], toplamKurus: o.toplamKurus, iptalFisler: o.iptalFisler, acikFislerleKapandi: o.acikFisler,
        kapanisId: closeId,
      });
    });
    for (const ref of callRefs) {
      tx.update(ref, { durum: "onaylandi", onaylayanUid: callerUid, onaylayanAd: actor.actorName, onaylandiAt: now });
    }
    tx.create(closeRef, {
      branchId, tableId, masaAd: bill.masaAd, siparisIdler: bill.siparisler.map((o) => o.orderId), toplamKurus: bill.toplamKurus,
      odemeler, kapatanUid: callerUid, kapatanAd: actor.actorName, kapandiAt: now, hesapCagrilari: callRefs.map((x) => x.id),
      acikFisler: bill.siparisler.flatMap((o) => o.acikFisler), force: force && bill.uyarilar.length > 0,
    });
    return {
      ok: true, kapanisId: closeId, toplamKurus: bill.toplamKurus, siparisSayisi: bill.siparisler.length,
      onaylananHesapCagrilari: callRefs.length, tekrar: false,
    };
  });
}

// ═════════ Zamanlanmış temizlik (saatte bir) ═════════

export const CLEANUP_BATCH = 400;
export const PENDING_TIMEOUT_MS = 12 * 3600_000;
export const FORGOTTEN_MS = 24 * 3600_000;

/**
 * 1) createdAt > 12 sa `onay_bekliyor` → `zaman_asimi`; bağlı calls/siparis YALNIZCA hâlâ `bekliyor` ise `iptal`
 *    (iptalNedeni "zaman aşımı", iptalAt) — sipariş başına transaction, durum kontrolüyle.
 * 2) createdAt > 24 sa `acik` ve `acikKaldi == false` → `acikKaldi: true` (kapatılmaz; müdür panosu uyarısı).
 * Çalışma başına toplam en çok 400 belge.
 */
export async function cleanupOrdersCore(db: Firestore, nowMs: number): Promise<{ zamanAsimi: number; cagriIptal: number; acikKaldi: number }> {
  const orders = db.collection("orders");
  const pending = await orders.where("durum", "==", "onay_bekliyor")
    .where("createdAt", "<", Timestamp.fromMillis(nowMs - PENDING_TIMEOUT_MS)).orderBy("createdAt").limit(CLEANUP_BATCH).get();
  let zamanAsimi = 0, cagriIptal = 0;
  for (const doc of pending.docs) {
    const res = await db.runTransaction(async (tx) => {
      const o = await tx.get(doc.ref);
      if (!o.exists || o.data()?.durum !== "onay_bekliyor") return { order: false, call: false };
      const callId = str(o.data()?.callId);
      const callRef = callId && !callId.includes("/") ? db.collection("calls").doc(callId) : null;
      const call = callRef ? await tx.get(callRef) : null;
      const now = FieldValue.serverTimestamp();
      tx.update(doc.ref, { durum: "zaman_asimi", zamanAsimiAt: now });
      if (callRef && call?.exists && call.data()?.durum === "bekliyor" && call.data()?.tip === "siparis") {
        tx.update(callRef, { durum: "iptal", iptalNedeni: "zaman aşımı", iptalAt: now });
        return { order: true, call: true };
      }
      return { order: true, call: false };
    });
    if (res.order) zamanAsimi++;
    if (res.call) cagriIptal++;
  }
  const left = CLEANUP_BATCH - pending.size;
  let acikKaldi = 0;
  if (left > 0) {
    const old = await orders.where("durum", "==", "acik").where("acikKaldi", "==", false)
      .where("createdAt", "<", Timestamp.fromMillis(nowMs - FORGOTTEN_MS)).orderBy("createdAt").limit(left).get();
    if (!old.empty) {
      const batch = db.batch();
      for (const d of old.docs) batch.update(d.ref, { acikKaldi: true, acikKaldiAt: FieldValue.serverTimestamp() });
      await batch.commit();
      acikKaldi = old.size;
    }
  }
  return { zamanAsimi, cagriIptal, acikKaldi };
}
