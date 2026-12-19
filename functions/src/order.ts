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

export interface Line { itemId: string; adet: number; not: string }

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

/** Menüden çözülmüş kalem (fiyat/ad/istasyon sunucu tarafında menüden; istemciden gelen yok sayılır). */
export interface ResolvedLine {
  itemId: string; ad: string; adet: number; fiyatKurus: number; istasyon: "mutfak" | "bar";
  not?: string;
  /** Yalnızca QR akışında: sipariş anında ürün tükendi/pasifti. Fiş kalemine taşınır, istasyon ekranında vurgulanır. */
  uyari?: "tukendi" | "pasif";
}

export interface UnroutableProblem { id: string; mesaj: string }

/**
 * Kalemleri menüden çözer (transaction içinde okur; yazmaz).
 * "strict" (garson): tükendi/pasif/eksik HER SORUN reddedilir (failed-precondition + details.unavailableItemIds).
 * "flag" (QR): tükendi → uyari "tukendi", pasif (geçerli istasyon/fiyatlı ama aktif=false) → uyari "pasif", sipariş KABUL;
 *   yalnızca yönlendirilemeyen kalem (menüde belge yok / istasyon-fiyat bozuk) reddedilir → UnroutableError.
 */
export async function resolveLines(
  tx: FirebaseFirestore.Transaction, db: FirebaseFirestore.Firestore, branchId: string, lines: Line[], mode: "strict" | "flag",
): Promise<{ lines: ResolvedLine[]; araToplamKurus: number }> {
  const menuCol = db.collection("branches").doc(branchId).collection("menu");
  const uniqueIds = [...new Set(lines.map((l) => l.itemId))];
  const menuSnaps = await tx.getAll(...uniqueIds.map((id) => menuCol.doc(id)));
  const menu = new Map(menuSnaps.map((s) => [s.id, s]));
  const validShape = (m: FirebaseFirestore.DocumentData) =>
    STATIONS.includes(m.istasyon) && Number.isInteger(m.fiyatKurus) && m.fiyatKurus >= 0;
  const problems: UnroutableProblem[] = [];
  for (const id of uniqueIds) {
    const s = menu.get(id);
    const m = s?.data();
    if (mode === "strict") {
      // Sorunlu TÜM kalemler tek hatada toplanır (istemci otomatik işaretler); ilk sorunun metni korunur.
      if (!s?.exists || !m || m.aktif === false) {
        problems.push({ id, mesaj: `Menüde olmayan ürün: ${m?.ad ? str(m.ad) : id}` });
      } else if (m.tukendi === true) {
        problems.push({ id, mesaj: `Tükendi: ${str(m.ad) || id}` });
      } else if (!validShape(m)) {
        problems.push({ id, mesaj: `Ürün menüde eksik tanımlı: ${str(m.ad) || id}` });
      }
    } else if (!s?.exists || !m) {
      problems.push({ id, mesaj: `Menüde olmayan ürün: ${id}` });
    } else if (!validShape(m)) {
      problems.push({ id, mesaj: `Ürün menüde eksik tanımlı: ${str(m.ad) || id}` });
    }
  }
  if (problems.length > 0) {
    if (mode === "flag") throw new UnroutableError(problems);
    const message = problems.length === 1
      ? problems[0].mesaj
      : `Sipariş verilemeyen ürünler var (${problems.length}): ${problems.map((x) => x.mesaj).join("; ")}`;
    throw new HttpsError("failed-precondition", message, { unavailableItemIds: problems.map((x) => x.id) });
  }

  let total = 0;
  const out: ResolvedLine[] = lines.map((l) => {
    const m = menu.get(l.itemId)!.data()!;
    const r: ResolvedLine = { itemId: l.itemId, ad: str(m.ad), adet: l.adet, fiyatKurus: m.fiyatKurus, istasyon: m.istasyon };
    if (l.not) r.not = l.not;
    if (mode === "flag") {
      if (m.tukendi === true) r.uyari = "tukendi";
      else if (m.aktif === false) r.uyari = "pasif";
    }
    total += m.fiyatKurus * l.adet;
    return r;
  });
  return { lines: out, araToplamKurus: total };
}

/** QR modunda yönlendirilemeyen kalem(ler): HTTP 422. */
export class UnroutableError extends Error {
  constructor(public problems: UnroutableProblem[]) { super("Yönlendirilemeyen ürün."); }
}

export interface TicketSource {
  orderId: string; branchId: string; tableId: string; masaAd: string; kalemler: ResolvedLine[];
  olusturanUid: string; olusturanAd: string; kaynak?: string; musteriNotu?: string;
}

const toTicketLine = (l: ResolvedLine): Record<string, unknown> => {
  const k: Record<string, unknown> = { itemId: l.itemId, ad: l.ad, adet: l.adet, fiyatKurus: l.fiyatKurus };
  if (l.not) k.not = l.not;
  if (l.uyari) k.uyari = l.uyari;
  return k;
};

/** Fiş kimlikleri: `${orderId}_${istasyon}` (kalemi olan istasyonlar, STATIONS sırasıyla). */
export function ticketIds(orderId: string, kalemler: ResolvedLine[]): string[] {
  return STATIONS.filter((ist) => kalemler.some((k) => k.istasyon === ist)).map((ist) => `${orderId}_${ist}`);
}

/**
 * Fişleri istasyona bölüp yazar (createOrder ve QR onay tetikleyicisi ortak). create(): belge varsa transaction
 * tümüyle başarısız olur. kaynak/musteriNotu yalnızca QR için yazılır (istasyon `orders` okuyamaz; fişte taşınır).
 */
export function writeTickets(tx: FirebaseFirestore.Transaction, db: FirebaseFirestore.Firestore, src: TicketSource): void {
  const now = FieldValue.serverTimestamp();
  for (const ist of STATIONS) {
    const kalemler = src.kalemler.filter((k) => k.istasyon === ist).map(toTicketLine);
    if (kalemler.length === 0) continue;
    const doc: Record<string, unknown> = {
      orderId: src.orderId, branchId: src.branchId, tableId: src.tableId, masaAd: src.masaAd, istasyon: ist, kalemler,
      durum: "yeni", createdAt: now, olusturanUid: src.olusturanUid, olusturanAd: src.olusturanAd,
    };
    if (src.kaynak) doc.kaynak = src.kaynak;
    if (src.musteriNotu) doc.musteriNotu = src.musteriNotu;
    tx.create(db.collection("tickets").doc(`${src.orderId}_${ist}`), doc);
  }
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

  return db.runTransaction(async (tx) => {
    const again = await tx.get(orderRef);
    if (again.exists) return existingResult(again.data()!);

    const tableSnap = await tx.get(db.collection("tables").doc(tableId));
    if (!tableSnap.exists || str(tableSnap.data()?.branchId) !== branchId) {
      throw new HttpsError("failed-precondition", "Masa bulunamadı.");
    }
    const masaAd = str(tableSnap.data()?.masaNo) || tableId;

    const { lines: resolved, araToplamKurus: total } = await resolveLines(tx, db, branchId, lines, "strict");
    const fisler = ticketIds(orderId, resolved);
    writeTickets(tx, db, {
      orderId, branchId, tableId, masaAd, kalemler: resolved, olusturanUid: callerUid, olusturanAd: actor.actorName,
    });
    tx.create(orderRef, {
      branchId, tableId, masaAd, kaynak: "garson", olusturanUid: callerUid, olusturanAd: actor.actorName,
      createdAt: FieldValue.serverTimestamp(), durum: "acik", araToplamKurus: total, fisler, istekOzeti: digest,
    });
    return { success: true, orderId, tekrar: false, fisler, araToplamKurus: total } as CreateOrderResult;
  });
}
