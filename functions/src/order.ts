import { createHash } from "node:crypto";
import { HttpsError } from "firebase-functions/v2/https";
import { FieldValue } from "firebase-admin/firestore";
import { consumeRateLimit, loadActor, str, type Deps, type RateLimit } from "./staffUser";

export const ORDER_ROLES = ["admin", "mudur", "garson"] as const;
export const MAX_LINES = 40;
export const MAX_QTY = 50;
export const MAX_NOTE = 140;
export const STATIONS = ["mutfak", "bar"] as const;
export const ORDER_ID_RE = /^[A-Za-z0-9_-]{8,64}$/;

export const ORDER_RATE: RateLimit = {
  max: 30,
  windowMs: 60 * 1000,
  message: "Çok fazla sipariş denemesi. Lütfen bir dakika sonra tekrar deneyin.",
};
export const orderRateKey = (uid: string) => `ord_${uid}`;

export interface CreateOrderInput {
  orderId?: unknown;
  branchId?: unknown;
  tableId?: unknown;
  items?: unknown;
}

export interface CreateOrderResult {
  success: true;
  orderId: string;
  /** true: bu orderId daha önce aynı içerikle yazılmıştı; yeni yazma yapılmadı. */
  tekrar: boolean;
  fisler: string[];
  araToplamKurus: number;
}

interface Line { itemId: string; adet: number; not: string }

/** Girdi doğrulaması; hatada invalid-argument. */
export function parseLines(raw: unknown): Line[] {
  if (!Array.isArray(raw) || raw.length < 1 || raw.length > MAX_LINES) {
    throw new HttpsError("invalid-argument", `Sipariş 1-${MAX_LINES} kalem içermeli.`);
  }
  return raw.map((r, i) => {
    const o = (r ?? {}) as Record<string, unknown>;
    const itemId = typeof o.itemId === "string" ? o.itemId.trim() : "";
    if (!itemId || itemId.length > 128 || itemId.includes("/")) {
      throw new HttpsError("invalid-argument", `${i + 1}. kalem: geçersiz ürün.`);
    }
    const adet = o.adet;
    if (typeof adet !== "number" || !Number.isInteger(adet) || adet < 1 || adet > MAX_QTY) {
      throw new HttpsError("invalid-argument", `${i + 1}. kalem: adet 1-${MAX_QTY} arasında tam sayı olmalı.`);
    }
    const not = o.not === undefined || o.not === null ? "" : typeof o.not === "string" ? o.not.trim() : null;
    if (not === null || not.length > MAX_NOTE) {
      throw new HttpsError("invalid-argument", `${i + 1}. kalem: not en fazla ${MAX_NOTE} karakter olmalı.`);
    }
    return { itemId, adet, not };
  });
}

/** İsteğin içerik özeti (tekrar gönderim karşılaştırması için). */
export function requestDigest(uid: string, branchId: string, tableId: string, lines: Line[]): string {
  const canon = JSON.stringify({ uid, branchId, tableId, lines: lines.map((l) => [l.itemId, l.adet, l.not]) });
  return createHash("sha256").update(canon).digest("hex");
}

/**
 * createOrder çekirdeği. Sıra: kimlik → çağıran → doğrulama → (aynı orderId varsa: aynı içerik → mevcut sonuç,
 * farklı → already-exists) → oran sınırı → TEK transaction (sipariş yeniden kontrol, masa, menü, yazma).
 * Fiyat/ad/istasyon menüden; istemcinin gönderdiği yok sayılır. audit_logs'a YAZILMAZ (sipariş belgesi kayıttır).
 */
export async function createOrderCore(
  deps: Deps, callerUid: string | undefined, data: CreateOrderInput | undefined,
): Promise<CreateOrderResult> {
  const { db } = deps;
  const nowMs = (deps.now ?? Date.now)();
  if (!callerUid) throw new HttpsError("unauthenticated", "Oturum bulunamadı. Lütfen tekrar giriş yapın.");
  const actor = await loadActor(db, callerUid, ORDER_ROLES);

  const orderId = typeof data?.orderId === "string" ? data.orderId : "";
  if (!ORDER_ID_RE.test(orderId)) throw new HttpsError("invalid-argument", "Geçersiz sipariş kimliği.");
  const reqBranch = str(data?.branchId);
  let branchId: string;
  if (actor.role === "admin") {
    branchId = reqBranch;
    if (!branchId || branchId.includes("/")) throw new HttpsError("invalid-argument", "Şube seçilmelidir.");
  } else {
    if (reqBranch && reqBranch !== actor.branchId) {
      throw new HttpsError("permission-denied", "Yalnızca kendi şubenize sipariş girebilirsiniz.");
    }
    branchId = actor.branchId;
  }
  const tableId = str(data?.tableId);
  if (!tableId || tableId.includes("/")) throw new HttpsError("invalid-argument", "Masa seçilmelidir.");
  const lines = parseLines(data?.items);
  const digest = requestDigest(callerUid, branchId, tableId, lines);

  const orderRef = db.collection("orders").doc(orderId);
  const existingResult = (d: FirebaseFirestore.DocumentData): CreateOrderResult => {
    if (d.istekOzeti !== digest) {
      throw new HttpsError("already-exists", "Bu sipariş daha önce farklı içerikle gönderilmiş. Siparişlerim'i kontrol edin.");
    }
    return { success: true, orderId, tekrar: true, fisler: d.fisler ?? [], araToplamKurus: d.araToplamKurus ?? 0 };
  };
  const pre = await orderRef.get();
  if (pre.exists) return existingResult(pre.data()!);

  await consumeRateLimit(db, orderRateKey(callerUid), nowMs, ORDER_RATE);

  const menuCol = db.collection("branches").doc(branchId).collection("menu");
  const uniqueIds = [...new Set(lines.map((l) => l.itemId))];

  return db.runTransaction(async (tx) => {
    const again = await tx.get(orderRef);
    if (again.exists) return existingResult(again.data()!);

    const tableSnap = await tx.get(db.collection("tables").doc(tableId));
    if (!tableSnap.exists || str(tableSnap.data()?.branchId) !== branchId) {
      throw new HttpsError("failed-precondition", "Masa bulunamadı.");
    }
    const masaAd = str(tableSnap.data()?.masaNo) || tableId;

    const menuSnaps = await tx.getAll(...uniqueIds.map((id) => menuCol.doc(id)));
    const menu = new Map(menuSnaps.map((s) => [s.id, s]));
    // Sorunlu TÜM kalemler tek hatada toplanır (istemci otomatik işaretler); ilk sorunun metni korunur.
    const problems: Array<{ id: string; mesaj: string }> = [];
    for (const id of uniqueIds) {
      const s = menu.get(id);
      const m = s?.data();
      if (!s?.exists || !m || m.aktif === false) {
        problems.push({ id, mesaj: `Menüde olmayan ürün: ${m?.ad ? str(m.ad) : id}` });
      } else if (m.tukendi === true) {
        problems.push({ id, mesaj: `Tükendi: ${str(m.ad) || id}` });
      } else if (!STATIONS.includes(m.istasyon) || !Number.isInteger(m.fiyatKurus) || m.fiyatKurus < 0) {
        problems.push({ id, mesaj: `Ürün menüde eksik tanımlı: ${str(m.ad) || id}` });
      }
    }
    if (problems.length > 0) {
      const message = problems.length === 1
        ? problems[0].mesaj
        : `Sipariş verilemeyen ürünler var (${problems.length}): ${problems.map((x) => x.mesaj).join("; ")}`;
      throw new HttpsError("failed-precondition", message, { unavailableItemIds: problems.map((x) => x.id) });
    }

    const byStation: Record<string, Array<Record<string, unknown>>> = { mutfak: [], bar: [] };
    let total = 0;
    for (const l of lines) {
      const m = menu.get(l.itemId)!.data()!;
      const kalem: Record<string, unknown> = { itemId: l.itemId, ad: str(m.ad), adet: l.adet, fiyatKurus: m.fiyatKurus };
      if (l.not) kalem.not = l.not;
      byStation[m.istasyon].push(kalem);
      total += m.fiyatKurus * l.adet;
    }

    const now = FieldValue.serverTimestamp();
    const fisler: string[] = [];
    for (const ist of STATIONS) {
      const kalemler = byStation[ist];
      if (kalemler.length === 0) continue;
      const ticketId = `${orderId}_${ist}`;
      fisler.push(ticketId);
      // create(): belge varsa transaction tümüyle başarısız olur (geri alma).
      tx.create(db.collection("tickets").doc(ticketId), {
        orderId, branchId, tableId, masaAd, istasyon: ist, kalemler, durum: "yeni",
        createdAt: now, olusturanUid: callerUid, olusturanAd: actor.actorName,
      });
    }
    tx.create(orderRef, {
      branchId, tableId, masaAd, kaynak: "manuel", olusturanUid: callerUid, olusturanAd: actor.actorName,
      createdAt: now, durum: "acik", araToplamKurus: total, fisler, istekOzeti: digest,
    });
    return { success: true, orderId, tekrar: false, fisler, araToplamKurus: total } as CreateOrderResult;
  });
}
