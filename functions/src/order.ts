import { createHash } from "node:crypto";
import { expireAt } from "./retention";
import { HttpsError } from "firebase-functions/v2/https";
import { FieldValue } from "firebase-admin/firestore";
import { consumeRateLimit, loadActor, str, type Deps, type RateLimit } from "./staffUser";
import { isTableActive, tableDisplayName } from "./tables";
import {
  effectiveSoldOut, findOption, normKey, readOptions, MAX_OPTION_TEXT, MAX_PRICE, type MenuOption,
} from "./menuOptions";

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

export interface Line {
  itemId: string; adet: number; not: string;
  /** "" = porsiyon seçilmedi. Kimlik = porsiyon adı (WP'de kimlik yok). */
  porsiyonId: string;
  /** normKey sırasına göre sıralı, tekrarsız. */
  ekstraIdler: string[];
  /** Yalnızca QR: WP'nin sunucu tarafında hesapladığı birim fiyat (kampanya/kombin dahil). */
  birimFiyatKurus?: number;
}

export const MAX_EXTRAS_PER_LINE = 10;

/** Girdi doğrulaması; hatada invalid-argument. [qr]: birimFiyatKurus zorunlu. */
export function parseLines(raw: unknown, opts: { qr?: boolean } = {}): Line[] {
  if (!Array.isArray(raw) || raw.length < 1 || raw.length > MAX_LINES) {
    throw new HttpsError("invalid-argument", `Sipariş 1-${MAX_LINES} kalem içermeli.`);
  }
  return raw.map((r, i) => {
    const o = (r ?? {}) as Record<string, unknown>;
    const bad = (m: string) => new HttpsError("invalid-argument", `${i + 1}. kalem: ${m}`);
    const itemId = typeof o.itemId === "string" ? o.itemId.trim() : "";
    if (!itemId || itemId.length > 128 || itemId.includes("/")) throw bad("geçersiz ürün.");
    const adet = o.adet;
    if (typeof adet !== "number" || !Number.isInteger(adet) || adet < 1 || adet > MAX_QTY) {
      throw bad(`adet 1-${MAX_QTY} arasında tam sayı olmalı.`);
    }
    const not = o.not === undefined || o.not === null ? "" : typeof o.not === "string" ? o.not.trim() : null;
    if (not === null || not.length > MAX_NOTE) throw bad(`not en fazla ${MAX_NOTE} karakter olmalı.`);
    const p = o.porsiyonId;
    const porsiyonId = p === undefined || p === null ? "" : typeof p === "string" ? p.trim() : null;
    if (porsiyonId === null || porsiyonId.length > MAX_OPTION_TEXT) throw bad("porsiyonId geçersiz.");
    const e = o.ekstraIdler ?? [];
    if (!Array.isArray(e) || e.length > MAX_EXTRAS_PER_LINE) throw bad(`ekstraIdler en fazla ${MAX_EXTRAS_PER_LINE} metin olmalı.`);
    const ekstraIdler: string[] = [];
    const seen = new Set<string>();
    for (const x of e) {
      const id = typeof x === "string" ? x.trim() : "";
      if (!id || id.length > MAX_OPTION_TEXT) throw bad("ekstra kimliği geçersiz.");
      if (seen.has(normKey(id))) throw bad(`aynı ekstra iki kez seçilmiş (${id}).`);
      seen.add(normKey(id));
      ekstraIdler.push(id);
    }
    ekstraIdler.sort((x, y) => (normKey(x) < normKey(y) ? -1 : normKey(x) > normKey(y) ? 1 : 0));
    const line: Line = { itemId, adet, not, porsiyonId, ekstraIdler };
    if (opts.qr) {
      const f = o.birimFiyatKurus;
      if (typeof f !== "number" || !Number.isInteger(f) || f < 0 || f > MAX_PRICE) {
        throw bad(`birimFiyatKurus 0-${MAX_PRICE} tam sayı olmalı.`);
      }
      line.birimFiyatKurus = f;
    }
    return line;
  });
}

/** Kalemin kanonik biçimi (özet/idempotency): porsiyon ve ekstralar büyük/küçük harf duyarsız, ekstralar sıralı. */
export const canonLine = (l: Line): unknown[] => {
  const c: unknown[] = [l.itemId, normKey(l.porsiyonId), l.ekstraIdler.map(normKey), l.adet, l.not];
  if (l.birimFiyatKurus !== undefined) c.push(l.birimFiyatKurus);
  return c;
};

/** İsteğin içerik özeti (tekrar gönderim karşılaştırması için). */
export function requestDigest(uid: string, branchId: string, tableId: string, lines: Line[]): string {
  const canon = JSON.stringify({ uid, branchId, tableId, lines: lines.map(canonLine) });
  return createHash("sha256").update(canon).digest("hex");
}

/** Menüden çözülmüş kalem. Garson: fiyat menüden; QR: fiyat WP'nin imzalı birim fiyatı. */
export interface ResolvedLine {
  itemId: string; ad: string; adet: number;
  /** BİRİM fiyat (porsiyon/taban + ekstralar; QR'da WP'nin hesabı). */
  fiyatKurus: number;
  istasyon: "mutfak" | "bar";
  not?: string;
  porsiyonId?: string;
  porsiyonAd?: string;
  ekstralar?: MenuOption[];
  /** Yalnızca QR: menüden hesaplanan birim fiyat (karşılaştırma/denetim için). */
  menuFiyatKurus?: number;
  /** Yalnızca QR akışında: sipariş anında ürün tükendi (tukendi||wpTukendi) / pasifti. */
  uyari?: "tukendi" | "pasif";
}

export interface UnroutableProblem { id: string; mesaj: string }

/** WP birim fiyatı menü hesabından %50'den fazla saparsa true (menü 0 ise WP ≠ 0 olması yeter). */
export function priceDeviates(wp: number, menu: number): boolean {
  if (menu === 0) return wp !== 0;
  return Math.abs(wp - menu) / menu > 0.5;
}

/**
 * Kalemleri menüden çözer (transaction içinde okur; yazmaz).
 * "strict" (garson): etkin tükendi/pasif/eksik/porsiyon-ekstra HER SORUN reddedilir (failed-precondition + details.unavailableItemIds).
 * "flag" (QR): tükendi → uyari "tukendi", pasif → uyari "pasif", sipariş KABUL; yönlendirilemeyen kalem (menüde yok,
 *   istasyon-fiyat bozuk, bilinmeyen/eksik porsiyon, bilinmeyen ekstra, ekstraMaks aşımı) → UnroutableError (422).
 *   Fiyat WP'nin birimFiyatKurus'u; menü hesabından %50+ sapma → fiyatFarkUyari.
 */
export async function resolveLines(
  tx: FirebaseFirestore.Transaction, db: FirebaseFirestore.Firestore, branchId: string, lines: Line[], mode: "strict" | "flag",
): Promise<{ lines: ResolvedLine[]; araToplamKurus: number; fiyatFarkUyari: boolean }> {
  const menuCol = db.collection("branches").doc(branchId).collection("menu");
  const uniqueIds = [...new Set(lines.map((l) => l.itemId))];
  const menuSnaps = await tx.getAll(...uniqueIds.map((id) => menuCol.doc(id)));
  const menu = new Map(menuSnaps.map((s) => [s.id, s]));
  const validShape = (m: FirebaseFirestore.DocumentData) =>
    STATIONS.includes(m.istasyon) && Number.isInteger(m.fiyatKurus) && m.fiyatKurus >= 0 &&
    readOptions(m.porsiyonlar) !== null && readOptions(m.ekstralar) !== null;
  // Sorunlu TÜM kalemler tek hatada toplanır (istemci otomatik işaretler); ürün başına ilk sorunun metni.
  const problems = new Map<string, string>();
  const flag = (id: string, mesaj: string) => { if (!problems.has(id)) problems.set(id, mesaj); };
  for (const id of uniqueIds) {
    const s = menu.get(id);
    const m = s?.data();
    if (mode === "strict") {
      if (!s?.exists || !m || m.aktif === false) flag(id, `Menüde olmayan ürün: ${m?.ad ? str(m.ad) : id}`);
      else if (effectiveSoldOut(m)) flag(id, `Tükendi: ${str(m.ad) || id}`);
      else if (!validShape(m)) flag(id, `Ürün menüde eksik tanımlı: ${str(m.ad) || id}`);
    } else if (!s?.exists || !m) {
      flag(id, `Menüde olmayan ürün: ${id}`);
    } else if (!validShape(m)) {
      flag(id, `Ürün menüde eksik tanımlı: ${str(m.ad) || id}`);
    }
  }

  // Satır düzeyi: porsiyon / ekstra (yalnızca ürünü sorunsuz olanlar).
  type Picked = { porsiyon?: MenuOption; ekstralar: MenuOption[]; menuUnit: number };
  const picked: Array<Picked | null> = lines.map((l) => {
    if (problems.has(l.itemId)) return null;
    const m = menu.get(l.itemId)!.data()!;
    const ad = str(m.ad) || l.itemId;
    const porsiyonlar = readOptions(m.porsiyonlar) ?? [];
    const ekstralar = readOptions(m.ekstralar) ?? [];
    const maks = Number.isInteger(m.ekstraMaks) ? Math.min(m.ekstraMaks, ekstralar.length) : ekstralar.length;
    let porsiyon: MenuOption | undefined;
    if (porsiyonlar.length > 0) {
      if (!l.porsiyonId) { flag(l.itemId, `Porsiyon seçilmeli: ${ad}`); return null; }
      porsiyon = findOption(porsiyonlar, l.porsiyonId);
      if (!porsiyon) { flag(l.itemId, `Porsiyon menüde yok: ${ad} (${l.porsiyonId})`); return null; }
    } else if (l.porsiyonId) {
      flag(l.itemId, `Porsiyon menüde yok: ${ad} (${l.porsiyonId})`); return null;
    }
    const chosen: MenuOption[] = [];
    for (const eid of l.ekstraIdler) {
      const e = findOption(ekstralar, eid);
      if (!e) { flag(l.itemId, `Ekstra menüde yok: ${ad} (${eid})`); return null; }
      chosen.push(e);
    }
    if (chosen.length > maks) { flag(l.itemId, `En fazla ${maks} ekstra: ${ad}`); return null; }
    const menuUnit = (porsiyon ? porsiyon.fiyatKurus : m.fiyatKurus) + chosen.reduce((a, e) => a + e.fiyatKurus, 0);
    return { porsiyon, ekstralar: chosen, menuUnit };
  });

  if (problems.size > 0) {
    const list = [...problems.entries()].map(([id, mesaj]) => ({ id, mesaj }));
    if (mode === "flag") throw new UnroutableError(list);
    const message = list.length === 1
      ? list[0].mesaj
      : `Sipariş verilemeyen ürünler var (${list.length}): ${list.map((x) => x.mesaj).join("; ")}`;
    throw new HttpsError("failed-precondition", message, { unavailableItemIds: list.map((x) => x.id) });
  }

  let total = 0;
  let fiyatFarkUyari = false;
  const out: ResolvedLine[] = lines.map((l, i) => {
    const m = menu.get(l.itemId)!.data()!;
    const pk = picked[i]!;
    const unit = mode === "flag" ? l.birimFiyatKurus ?? pk.menuUnit : pk.menuUnit;
    const r: ResolvedLine = { itemId: l.itemId, ad: str(m.ad), adet: l.adet, fiyatKurus: unit, istasyon: m.istasyon };
    if (l.not) r.not = l.not;
    if (pk.porsiyon) { r.porsiyonId = pk.porsiyon.id; r.porsiyonAd = pk.porsiyon.ad; }
    if (pk.ekstralar.length) r.ekstralar = pk.ekstralar;
    if (mode === "flag") {
      r.menuFiyatKurus = pk.menuUnit;
      if (priceDeviates(unit, pk.menuUnit)) fiyatFarkUyari = true;
      if (effectiveSoldOut(m)) r.uyari = "tukendi";
      else if (m.aktif === false) r.uyari = "pasif";
    }
    total += unit * l.adet;
    return r;
  });
  return { lines: out, araToplamKurus: total, fiyatFarkUyari };
}

/** QR modunda yönlendirilemeyen kalem(ler): HTTP 422. */
export class UnroutableError extends Error {
  constructor(public problems: UnroutableProblem[]) { super("Yönlendirilemeyen ürün."); }
}

export interface TicketSource {
  orderId: string; branchId: string; tableId: string; masaAd: string; kalemler: ResolvedLine[];
  olusturanUid: string; olusturanAd: string; kaynak?: string; musteriNotu?: string;
}

/** Sipariş belgesindeki kalem: fiş kalemi + istasyon (iptal fişini düşmek için) + seçenek kimlikleri. */
export const orderLine = (l: ResolvedLine): Record<string, unknown> => {
  const k = toTicketLine(l);
  k.istasyon = l.istasyon;
  if (l.porsiyonId) k.porsiyonId = l.porsiyonId;
  if (l.ekstralar?.length) k.ekstralar = l.ekstralar;
  return k;
};

const toTicketLine = (l: ResolvedLine): Record<string, unknown> => {
  const k: Record<string, unknown> = { itemId: l.itemId, ad: l.ad, adet: l.adet, fiyatKurus: l.fiyatKurus };
  if (l.porsiyonAd) k.porsiyonAd = l.porsiyonAd;
  if (l.ekstralar?.length) k.ekstraAdlar = l.ekstralar.map((e) => e.ad);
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
      expireAt: expireAt("tickets", Date.now()),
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
    if (!isTableActive(tableSnap.data())) throw new HttpsError("failed-precondition", "Masa pasif (WP listesinde yok).");
    const masaAd = tableDisplayName(tableSnap.data(), tableId);

    const { lines: resolved, araToplamKurus: total } = await resolveLines(tx, db, branchId, lines, "strict");
    const fisler = ticketIds(orderId, resolved);
    writeTickets(tx, db, {
      orderId, branchId, tableId, masaAd, kalemler: resolved, olusturanUid: callerUid, olusturanAd: actor.actorName,
    });
    tx.create(orderRef, {
      branchId, tableId, masaAd, kaynak: "garson", olusturanUid: callerUid, olusturanAd: actor.actorName,
      createdAt: FieldValue.serverTimestamp(), durum: "acik", araToplamKurus: total, fisler, istekOzeti: digest,
      // F7: gün sonu/hesap için kalem anlık görüntüsü (QR'daki gibi); temizlik sorgusu için acikKaldi:false.
      kalemler: resolved.map(orderLine), acikKaldi: false, expireAt: expireAt("orders", nowMs),
    });
    return { success: true, orderId, tekrar: false, fisler, araToplamKurus: total } as CreateOrderResult;
  });
}
