import { createHmac, timingSafeEqual } from "node:crypto";
import { HttpsError } from "firebase-functions/v2/https";
import { FieldValue, Timestamp, type Firestore } from "firebase-admin/firestore";
import { buildAuditDoc, consumeRateLimit, loadActor, str, type Deps, type RateLimit } from "./staffUser";
import { deriveSiteKey, MENU_KEY_PREFIX } from "./siteKey";
import { MAX_TABLES, TABLE_SOURCE_WP, isTableActive, parseTables, tableDocId } from "./tables";
import { effectiveSoldOut, parseOptions, MAX_EKSTRA, MAX_PORSIYON, type MenuOption } from "./menuOptions";

// ═════════ syncMenu (WP → Firestore, HMAC) ═════════

export const SIGNATURE_HEADER = "x-qrs-signature";
export const MAX_SKEW_MS = 5 * 60 * 1000;
export const MAX_ITEMS = 2000;
const BATCH_LIMIT = 450;

/** HTTP cevabı (onRequest sarmalayıcısı yazar). */
export interface SyncResponse { status: number; body: Record<string, unknown> }

export interface SyncCounts { eklenen: number; guncellenen: number; pasiflesen: number; degismeyen: number }

/** İmza başlığı: `t=<unix saniye>,v1=<hex HMAC-SHA256(secret, "<t>.<ham gövde>")>`. */
export function signBody(secret: string, rawBody: string, tSeconds: number): string {
  const v1 = createHmac("sha256", secret).update(`${tSeconds}.${rawBody}`).digest("hex");
  return `t=${tSeconds},v1=${v1}`;
}

/** İmza doğrulama: biçim, ±5 dk zaman penceresi, sabit zamanlı karşılaştırma. Hata metni döner, geçerliyse null. */
export function verifySignature(secret: string, rawBody: string, header: string | undefined, nowMs: number): string | null {
  if (!secret) return "Sunucu yapılandırılmamış.";
  if (!header) return "İmza yok.";
  const parts = Object.fromEntries(
    header.split(",").map((p) => p.trim().split("=", 2)).filter((kv) => kv.length === 2) as [string, string][],
  );
  const t = Number(parts.t);
  const v1 = parts.v1 ?? "";
  if (!Number.isInteger(t) || !/^[0-9a-f]{64}$/.test(v1)) return "İmza biçimi geçersiz.";
  if (Math.abs(nowMs - t * 1000) > MAX_SKEW_MS) return "İmza zaman damgası geçersiz (±5 dk).";
  const expected = createHmac("sha256", secret).update(`${t}.${rawBody}`).digest();
  const given = Buffer.from(v1, "hex");
  if (given.length !== expected.length || !timingSafeEqual(given, expected)) return "İmza geçersiz.";
  return null;
}

interface MenuRow {
  id: string; ad: string; fiyatKurus: number; istasyon: "mutfak" | "bar";
  kategori: string; aktif: boolean; sira: number; wpUpdatedAt: Timestamp | null;
  /** F5c: WP'nin kendi tükendisi (_rma_tukendi). Uygulamadaki `tukendi`'ye DOKUNULMAZ. */
  wpTukendi: boolean;
  /** MUTLAK fiyatlı porsiyonlar (WP taban+fark hesaplayıp gönderir). undefined → alan silinir. */
  porsiyonlar?: MenuOption[];
  ekstralar?: MenuOption[];
  /** Yalnızca ekstralar varken; ekstralar.length ile sınırlanır. */
  ekstraMaks?: number;
}

/** Tek ürünü doğrular; hatada neden metni döner. */
export function parseMenuRow(raw: unknown): MenuRow | string {
  const o = (raw ?? {}) as Record<string, unknown>;
  const id = typeof o.id === "string" ? o.id.trim() : typeof o.id === "number" && Number.isInteger(o.id) ? String(o.id) : "";
  if (!id || id.length > 128 || id.includes("/") || id === "." || id === "..") return "geçersiz id";
  const ad = typeof o.ad === "string" ? o.ad.trim() : "";
  if (!ad || ad.length > 120) return "ad 1-120 karakter olmalı";
  if (typeof o.fiyatKurus !== "number" || !Number.isInteger(o.fiyatKurus) || o.fiyatKurus < 0 || o.fiyatKurus > 10_000_000) {
    return "fiyatKurus 0-10.000.000 tam sayı olmalı";
  }
  if (o.istasyon !== "mutfak" && o.istasyon !== "bar") return "istasyon atanmamış (mutfak|bar)";
  const kategori = typeof o.kategori === "string" ? o.kategori.trim() : "";
  if (!kategori || kategori.length > 60) return "kategori 1-60 karakter olmalı";
  if (o.aktif !== undefined && typeof o.aktif !== "boolean") return "aktif boolean olmalı";
  if (o.sira !== undefined && (typeof o.sira !== "number" || !Number.isInteger(o.sira))) return "sira tam sayı olmalı";
  let wpUpdatedAt: Timestamp | null = null;
  if (o.wpUpdatedAt !== undefined && o.wpUpdatedAt !== null) {
    const ms = typeof o.wpUpdatedAt === "number" ? o.wpUpdatedAt * 1000 : Date.parse(String(o.wpUpdatedAt));
    if (!Number.isFinite(ms)) return "wpUpdatedAt geçersiz";
    wpUpdatedAt = Timestamp.fromMillis(ms);
  }
  if (o.wpTukendi !== undefined && o.wpTukendi !== null && typeof o.wpTukendi !== "boolean") return "wpTukendi boolean olmalı";
  const porsiyonlar = parseOptions(o.porsiyonlar, MAX_PORSIYON, "porsiyon");
  if (typeof porsiyonlar === "string") return porsiyonlar;
  const ekstralar = parseOptions(o.ekstralar, MAX_EKSTRA, "ekstra");
  if (typeof ekstralar === "string") return ekstralar;
  let ekstraMaks: number | undefined;
  if (ekstralar) {
    const em = o.ekstraMaks;
    if (em === undefined || em === null) ekstraMaks = ekstralar.length;
    else if (typeof em !== "number" || !Number.isInteger(em) || em < 0) return "ekstraMaks 0 veya pozitif tam sayı olmalı";
    else ekstraMaks = Math.min(em, ekstralar.length); // site geneli AZAMI_SECIM üründeki ekstra sayısını aşabilir
  }
  const row: MenuRow = {
    id, ad, fiyatKurus: o.fiyatKurus, istasyon: o.istasyon, kategori,
    aktif: o.aktif ?? true, sira: (o.sira as number | undefined) ?? 0, wpUpdatedAt,
    wpTukendi: o.wpTukendi === true,
  };
  if (porsiyonlar) row.porsiyonlar = porsiyonlar;
  if (ekstralar) { row.ekstralar = ekstralar; row.ekstraMaks = ekstraMaks; }
  return row;
}

const SYNC_FIELDS = ["ad", "fiyatKurus", "istasyon", "kategori", "aktif", "sira", "wpTukendi"] as const;
/** Yoksa belgeden SİLİNEN alanlar (tam eşitleme). */
const OPTION_FIELDS = ["porsiyonlar", "ekstralar", "ekstraMaks"] as const;

const deepEqual = (a: unknown, b: unknown) => JSON.stringify(a ?? null) === JSON.stringify(b ?? null);

function sameValue(a: unknown, b: unknown): boolean {
  if (a instanceof Timestamp && b instanceof Timestamp) return a.isEqual(b);
  return a === b;
}

/**
 * İmza: `siteKey = HMAC-SHA256(MENU_SYNC_SECRET, "menu:" + branchId)`; WP yalnızca kendi şubesinin siteKey'ini bilir.
 * Tam eşitleme: listede olan eklenir/güncellenir, olmayan aktif=false yapılır (silme yok).
 * `tukendi`, `tukendiAt`, `tukendiUid` alanlarına DOKUNULMAZ (merge + yalnızca SYNC alanları).
 * Geçersiz ürün atlanır ve cevaba yazılır (WP müdüre uyarı gösterir); atlanan ürün listede yok sayılır.
 * Başarılı senkron audit_logs'a TEK kayıt yazar.
 */
export async function syncMenuCore(
  db: Firestore, masterSecret: string, rawBody: string, signatureHeader: string | undefined, nowMs: number, method = "POST",
): Promise<SyncResponse> {
  if (method !== "POST") return { status: 405, body: { ok: false, hata: "Yalnızca POST." } };

  // İmza anahtarı gövdedeki branchId'den türetilir (şube başına siteKey); bu yüzden önce branchId okunur.
  // İmza doğrulanmadan hiçbir veri yazılmaz/okunmaz (şube okuması dahil).
  let payload: Record<string, unknown>;
  try {
    payload = JSON.parse(rawBody);
  } catch {
    return { status: 400, body: { ok: false, hata: "Gövde JSON değil." } };
  }
  const branchId = typeof payload?.branchId === "string" ? payload.branchId.trim() : "";
  if (!branchId || branchId.includes("/")) return { status: 400, body: { ok: false, hata: "branchId gerekli." } };
  const sigErr = masterSecret
    ? verifySignature(deriveSiteKey(masterSecret, MENU_KEY_PREFIX, branchId), rawBody, signatureHeader, nowMs)
    : "Sunucu yapılandırılmamış.";
  if (sigErr) return { status: 401, body: { ok: false, hata: sigErr } };
  if (!Array.isArray(payload.items)) return { status: 400, body: { ok: false, hata: "items listesi gerekli." } };
  if (payload.items.length > MAX_ITEMS) return { status: 400, body: { ok: false, hata: `En fazla ${MAX_ITEMS} ürün.` } };

  // Masalar opsiyonel: alan yoksa masalara hiç dokunulmaz (null da "yok" sayılmaz: yanlış tip → 400).
  if (payload.masalar !== undefined && !Array.isArray(payload.masalar)) {
    return { status: 400, body: { ok: false, hata: "masalar liste olmalı." } };
  }
  if (Array.isArray(payload.masalar) && payload.masalar.length > MAX_TABLES) {
    return { status: 400, body: { ok: false, hata: `En fazla ${MAX_TABLES} masa.` } };
  }

  const branchRef = db.collection("branches").doc(branchId);
  if (!(await branchRef.get()).exists) return { status: 404, body: { ok: false, hata: "Şube bulunamadı." } };

  const rows = new Map<string, MenuRow>();
  const atlanan: Array<{ sira: number; id: string; neden: string }> = [];
  payload.items.forEach((raw: unknown, i: number) => {
    const r = parseMenuRow(raw);
    const rid = String(((raw ?? {}) as Record<string, unknown>).id ?? "");
    if (typeof r === "string") atlanan.push({ sira: i, id: rid, neden: r });
    else if (rows.has(r.id)) atlanan.push({ sira: i, id: r.id, neden: "tekrarlanan id" });
    else rows.set(r.id, r);
  });

  const menuCol = branchRef.collection("menu");
  const existing = await menuCol.get();
  const writes: Array<{ ref: FirebaseFirestore.DocumentReference; data: Record<string, unknown> }> = [];
  const counts: SyncCounts = { eklenen: 0, guncellenen: 0, pasiflesen: 0, degismeyen: 0 };
  const seen = new Set<string>();

  for (const doc of existing.docs) {
    const cur = doc.data();
    const row = rows.get(doc.id);
    seen.add(doc.id);
    if (!row) {
      if (cur.aktif !== false) {
        writes.push({ ref: doc.ref, data: { aktif: false } });
        counts.pasiflesen++;
      } else counts.degismeyen++;
      continue;
    }
    const patch: Record<string, unknown> = {};
    for (const f of SYNC_FIELDS) if (!sameValue(cur[f], row[f])) patch[f] = row[f];
    for (const f of OPTION_FIELDS) {
      if (row[f] === undefined) { if (cur[f] !== undefined) patch[f] = FieldValue.delete(); }
      else if (!deepEqual(cur[f], row[f])) patch[f] = row[f];
    }
    if (row.wpUpdatedAt && !sameValue(cur.wpUpdatedAt, row.wpUpdatedAt)) patch.wpUpdatedAt = row.wpUpdatedAt;
    if (Object.keys(patch).length) {
      writes.push({ ref: doc.ref, data: patch });
      counts.guncellenen++;
    } else counts.degismeyen++;
  }
  for (const row of rows.values()) {
    if (seen.has(row.id)) continue;
    const data: Record<string, unknown> = {};
    for (const f of SYNC_FIELDS) data[f] = row[f];
    for (const f of OPTION_FIELDS) if (row[f] !== undefined) data[f] = row[f];
    if (row.wpUpdatedAt) data.wpUpdatedAt = row.wpUpdatedAt;
    writes.push({ ref: menuCol.doc(row.id), data });
    counts.eklenen++;
  }

  // Masa tam eşitlemesi (yalnızca `masalar` gönderildiyse). Silme yok: listede olmayan kaynak:"wp" masa aktif=false.
  // kaynak'ı olmayan (elle eklenmiş) masalara dokunulmaz.
  let masalarSonuc: Record<string, unknown> | undefined;
  // F6/F7 koruması: boş liste + şubede aktif WP masası + onay yok → masa eşitlemesi atlanır (ürünler işlenir).
  let masalarAtlandi = false;
  if (Array.isArray(payload.masalar) && payload.masalar.length === 0 && payload.masalarBosOnay !== true) {
    const aktifWp = await db.collection("tables").where("branchId", "==", branchId).where("kaynak", "==", TABLE_SOURCE_WP)
      .where("aktif", "==", true).limit(1).get();
    if (!aktifWp.empty) { masalarAtlandi = true; masalarSonuc = { atlandi: "bos-liste-onaysiz" }; }
  }
  if (Array.isArray(payload.masalar) && !masalarAtlandi) {
    const parsed = parseTables(payload.masalar);
    const tc: SyncCounts = { eklenen: 0, guncellenen: 0, pasiflesen: 0, degismeyen: 0 };
    const tatlanan: Array<{ sira: number; slug: string; neden: string }> = [...parsed.atlanan];
    const stamp = Timestamp.fromMillis(nowMs);
    const tablesCol = db.collection("tables");
    const curTables = new Map<string, FirebaseFirestore.DocumentData>();
    (await tablesCol.where("branchId", "==", branchId).get()).docs.forEach((d) => curTables.set(d.id, d.data()));
    const wanted = new Set<string>();
    for (const row of parsed.rows.values()) {
      const id = tableDocId(branchId, row.slug);
      wanted.add(id);
      const cur = curTables.get(id);
      const ref = tablesCol.doc(id);
      if (!cur) {
        // Kimlik branchId önekli ve slug'da "_" olamaz → başka şubenin belgesiyle çakışma imkânsız.
        writes.push({ ref, data: { branchId, masaNo: row.slug, ad: row.ad, aktif: true, kaynak: TABLE_SOURCE_WP, wpUpdatedAt: stamp, createdAt: stamp } });
        tc.eklenen++;
      } else if (cur.kaynak !== TABLE_SOURCE_WP) {
        tatlanan.push({ sira: -1, slug: row.slug, neden: "aynı kimlikli elle eklenmiş masa var; dokunulmadı" });
      } else if (cur.ad !== row.ad || cur.masaNo !== row.slug || cur.aktif !== true) {
        writes.push({ ref, data: { masaNo: row.slug, ad: row.ad, aktif: true, wpUpdatedAt: stamp } });
        tc.guncellenen++;
      } else tc.degismeyen++;
    }
    for (const [id, cur] of curTables) {
      if (wanted.has(id) || cur.kaynak !== TABLE_SOURCE_WP) continue;
      if (isTableActive(cur)) {
        writes.push({ ref: tablesCol.doc(id), data: { aktif: false, wpUpdatedAt: stamp } });
        tc.pasiflesen++;
      } else tc.degismeyen++;
    }
    masalarSonuc = { ...tc, atlanan: tatlanan };
  }

  // 500 yazma sınırı: parçalı batch. (Tam atomik değil; yarıda kalırsa WP'nin yeniden göndermesi aynı sonuca ulaşır: idempotent.)
  for (let i = 0; i < writes.length; i += BATCH_LIMIT) {
    const batch = db.batch();
    for (const w of writes.slice(i, i + BATCH_LIMIT)) batch.set(w.ref, w.data, { merge: true });
    await batch.commit();
  }

  // Tükendi listesi uzlaştırması (geri doldurma dahil): menuStatus'un tek okuduğu belge.
  const status = await reconcileMenuStatus(db, branchId);

  await db.collection("audit_logs").add(buildAuditDoc({
    branchId,
    actorUid: "wp-sync",
    actorName: "WP Menü Senkronu",
    action: "Menü Senkronlandı",
    details: `eklenen: ${counts.eklenen}, güncellenen: ${counts.guncellenen}, pasifleşen: ${counts.pasiflesen}` +
      (atlanan.length ? `, atlanan: ${atlanan.length}` : "") +
      (masalarAtlandi ? "; masalar: boş liste onaysız, atlandı" : masalarSonuc ? `; masalar eklenen: ${masalarSonuc.eklenen}, güncellenen: ${masalarSonuc.guncellenen}, pasifleşen: ${masalarSonuc.pasiflesen}` : ""),
  }));

  return { status: 200, body: { ok: true, branchId, ...counts, atlanan, menuSurum: status.surum, ...(masalarSonuc ? { masalar: masalarSonuc } : {}) } };
}

// ═════════ setItemSoldOut (callable) ═════════

export const MENU_RATE: RateLimit = {
  max: 60,
  windowMs: 60 * 1000,
  message: "Çok fazla menü işlemi. Lütfen bir dakika sonra tekrar deneyin.",
};
export const menuRateKey = (uid: string) => `menu_${uid}`;

export interface SetItemSoldOutInput { branchId?: unknown; itemId?: unknown; tukendi?: unknown }

/** Müdür kendi şubesi, admin her şube, mutfak/bar kendi şubesinde kendi istasyonu (F6). audit_logs'a YAZILMAZ (sık değişir). */
export async function setItemSoldOutCore(
  deps: Deps, callerUid: string | undefined, data: SetItemSoldOutInput | undefined,
): Promise<{ success: true; itemId: string; tukendi: boolean }> {
  const { db } = deps;
  const nowMs = (deps.now ?? Date.now)();
  if (!callerUid) throw new HttpsError("unauthenticated", "Oturum bulunamadı. Lütfen tekrar giriş yapın.");
  // F6: mutfak/bar yalnızca kendi istasyonunun ürünlerini (transaction içinde ürünün istasyonu denetlenir).
  const actor = await loadActor(db, callerUid, ["admin", "mudur", "mutfak", "bar"], "Personel");
  const stationRole = actor.role === "mutfak" || actor.role === "bar" ? actor.role : null;
  const reqBranch = str(data?.branchId);
  const branchId = actor.role === "admin" ? reqBranch : actor.branchId;
  if (actor.role !== "admin" && reqBranch && reqBranch !== actor.branchId) {
    throw new HttpsError("permission-denied", "Yalnızca kendi şubenizin menüsünü değiştirebilirsiniz.");
  }
  if (!branchId || branchId.includes("/")) throw new HttpsError("invalid-argument", "Şube seçilmelidir.");
  const itemId = str(data?.itemId);
  if (!itemId || itemId.includes("/")) throw new HttpsError("invalid-argument", "Geçersiz ürün.");
  if (typeof data?.tukendi !== "boolean") throw new HttpsError("invalid-argument", "tukendi true/false olmalı.");

  await consumeRateLimit(db, menuRateKey(callerUid), nowMs, MENU_RATE);

  const tukendi = data.tukendi;
  const menuCol = db.collection("branches").doc(branchId).collection("menu");
  const ref = menuCol.doc(itemId);
  const metaRef = menuStatusRef(db, branchId);
  // Ürün + meta/menuStatus TEK transaction: liste her zaman etkin tükendi (tukendi || wpTukendi) kümesiyle aynı.
  await db.runTransaction(async (tx) => {
    const snap = await tx.get(ref);
    if (!snap.exists) throw new HttpsError("not-found", "Ürün bulunamadı.");
    if (stationRole && snap.data()?.istasyon !== stationRole) {
      throw new HttpsError("permission-denied", "Yalnızca kendi istasyonunuzun ürünlerini değiştirebilirsiniz.");
    }
    const meta = await tx.get(metaRef);
    const ids = new Set<string>(meta.exists ? (meta.data()?.tukendiItemIds ?? []) : await soldOutIds(tx, menuCol));
    const before = ids.has(itemId);
    const eff = effectiveSoldOut({ ...snap.data(), tukendi });
    if (eff) ids.add(itemId); else ids.delete(itemId);
    tx.update(ref, { tukendi, tukendiAt: FieldValue.serverTimestamp(), tukendiUid: callerUid });
    if (!meta.exists || before !== eff) writeMenuStatus(tx, metaRef, ids, meta.exists ? meta.data()?.surum : 0);
  });
  return { success: true, itemId, tukendi };
}

// ═════════ menuStatus (WP ← Firestore, ÇEKME; tek okuma) ═════════

/** branches/{b}/meta/menuStatus = {tukendiItemIds (sıralı), surum, guncellendiAt}. İstemci kuralı YOK (yalnızca sunucu). */
export const menuStatusRef = (db: Firestore, branchId: string) =>
  db.collection("branches").doc(branchId).collection("meta").doc("menuStatus");

/** Etkin tükendi kümesi: tukendi==true ∪ wpTukendi==true (iki tek alanlı sorgu; otomatik indeks). */
async function soldOutIds(tx: FirebaseFirestore.Transaction, menuCol: FirebaseFirestore.CollectionReference): Promise<string[]> {
  const [a, b] = [await tx.get(menuCol.where("tukendi", "==", true)), await tx.get(menuCol.where("wpTukendi", "==", true))];
  return [...new Set([...a.docs, ...b.docs].map((d) => d.id))];
}

function writeMenuStatus(tx: FirebaseFirestore.Transaction, ref: FirebaseFirestore.DocumentReference, ids: Iterable<string>, prevSurum: unknown) {
  const surum = (typeof prevSurum === "number" && Number.isInteger(prevSurum) ? prevSurum : 0) + 1;
  tx.set(ref, { tukendiItemIds: [...ids].sort(), surum, guncellendiAt: FieldValue.serverTimestamp() });
  return surum;
}

/** syncMenu sonunda: meta yoksa oluşturur (geri doldurma), küme farklıysa yazar ve surum'u artırır; aynıysa dokunmaz. */
export async function reconcileMenuStatus(db: Firestore, branchId: string): Promise<{ surum: number; degisti: boolean }> {
  const menuCol = db.collection("branches").doc(branchId).collection("menu");
  const ref = menuStatusRef(db, branchId);
  return db.runTransaction(async (tx) => {
    const meta = await tx.get(ref);
    const ids = (await soldOutIds(tx, menuCol)).sort();
    const cur: unknown = meta.data()?.tukendiItemIds;
    const curSurum = meta.data()?.surum;
    if (meta.exists && Array.isArray(cur) && JSON.stringify([...cur].sort()) === JSON.stringify(ids)) {
      return { surum: typeof curSurum === "number" ? curSurum : 0, degisti: false };
    }
    return { surum: writeMenuStatus(tx, ref, ids, curSurum), degisti: true };
  });
}

/** Bellek içi şube başına sayaç (Firestore'a yazmaz → tek okuma korunur). Instance başına; soğuk başlatmada sıfırlanır. */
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

export const MENU_STATUS_LIMITER = new MemoryRateLimiter();
export const menuStatusSignedString = (branchId: string) => `menuStatus:${branchId}`;

/**
 * menuStatus çekirdeği (GET ?branchId=). İmza: `X-QRS-Signature: t=<unix>,v1=HMAC(siteKey, "<t>.menuStatus:<branchId>")`,
 * siteKey = HMAC(MENU_SYNC_SECRET, "menu:"+branchId). Sıra: yöntem → branchId → imza → oran sınırı → TEK okuma (meta).
 * Meta yoksa (syncMenu henüz çalışmadı) şube varlığı kontrol edilir (yalnız bu durumda ikinci okuma).
 */
export async function menuStatusCore(
  db: Firestore, masterSecret: string, branchIdRaw: unknown, signatureHeader: string | undefined, nowMs: number,
  method = "GET", limiter: MemoryRateLimiter = MENU_STATUS_LIMITER,
): Promise<SyncResponse> {
  if (method !== "GET") return { status: 405, body: { ok: false, hata: "Yalnızca GET." } };
  const branchId = typeof branchIdRaw === "string" ? branchIdRaw.trim() : "";
  if (!/^[A-Za-z0-9_-]{1,128}$/.test(branchId)) return { status: 400, body: { ok: false, hata: "branchId gerekli." } };
  const sigErr = masterSecret
    ? verifySignature(deriveSiteKey(masterSecret, MENU_KEY_PREFIX, branchId), menuStatusSignedString(branchId), signatureHeader, nowMs)
    : "Sunucu yapılandırılmamış.";
  if (sigErr) return { status: 401, body: { ok: false, hata: sigErr } };
  if (!limiter.take(branchId, nowMs)) return { status: 429, body: { ok: false, hata: "Çok fazla istek. Lütfen bir dakika sonra tekrar deneyin." } };

  const meta = await menuStatusRef(db, branchId).get();
  if (!meta.exists) {
    if (!(await db.collection("branches").doc(branchId).get()).exists) return { status: 404, body: { ok: false, hata: "Şube bulunamadı." } };
    return { status: 200, body: { ok: true, branchId, tukendiItemIds: [], surum: 0, guncellendiAt: null } };
  }
  const d = meta.data()!;
  const at = d.guncellendiAt instanceof Timestamp ? d.guncellendiAt.toDate().toISOString() : null;
  return {
    status: 200,
    body: { ok: true, branchId, tukendiItemIds: Array.isArray(d.tukendiItemIds) ? d.tukendiItemIds : [], surum: d.surum ?? 0, guncellendiAt: at },
  };
}
