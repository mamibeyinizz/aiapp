import { createHash } from "node:crypto";
import { expireAt } from "./retention";
import { FieldValue, type Firestore } from "firebase-admin/firestore";
import { HttpsError } from "firebase-functions/v2/https";
import * as logger from "firebase-functions/logger";
import { consumeRateLimit, str, type RateLimit } from "./staffUser";
import { verifySiteRequest, type MemoryRateLimiter, type SyncResponse } from "./siteAuth";
import { TABLE_SLUG_RE, isTableActive, tableDisplayName, tableDocId } from "./tables";
import { QR_KEY_PREFIX } from "./siteKey";
import {
  canonLine, parseLines, resolveLines, ticketIds, UnroutableError, writeTickets, type Line, type ResolvedLine,
} from "./order";

// ═════════ createQrOrder (WP → Firestore, HMAC) + çağrı onayı tetikleyicisi ═════════

export const QR_ORDER_NAME = "QR Menü";
export const QR_CUSTOMER_NOTE_MAX = 300;
export const WP_ORDER_ID_RE = /^[A-Za-z0-9-]{1,64}$/;
export const QR_RATE: RateLimit = {
  max: 60,
  windowMs: 60 * 1000,
  message: "Çok fazla QR sipariş denemesi. Lütfen bir dakika sonra tekrar deneyin.",
};
export const qrRateKey = (branchId: string) => `qr_${branchId}`;
export const qrOrderId = (branchId: string, wpOrderId: string) => `qr_${branchId}_${wpOrderId}`;
/**
 * C1b: callId gönderilmezse sunucunun yazdığı sipariş çağrısının kimliği (deterministik → tekrar denemede ikinci çağrı yok).
 * wpOrderId "_" içermez → ayrıştırma belirsiz değil. callStatus'un 128 karakter sınırını aşarsa özet biçimi.
 */
export const qrCallId = (branchId: string, wpOrderId: string): string => {
  const plain = `qr_${branchId}_${wpOrderId}_c`;
  return plain.length <= 128 ? plain : `qr_${createHash("sha256").update(`${branchId}\n${wpOrderId}`).digest("hex").slice(0, 40)}_c`;
};
export const QR_CALL_SOURCE = "site";
export const QR_NOTE_TR_MAX = 280;
export const NOTE_LANG_RE = /^[a-z]{2,3}(-[A-Za-z]{2,4})?$/;

/** Kontrol karakterleri boşluğa; baş/son boşluk kırpılır (çağrı notları; sipariş/fiş notu eskisi gibi). */
const cleanText = (v: string) => v.replace(/[\u0000-\u001F\u007F]/g, " ").trim();

/** Çağrı belgesindeki ürün adı: menü adı + porsiyon + ekstralar (hepsi menüden). */
const callItemName = (k: ResolvedLine) =>
  (k.ad || k.itemId) + (k.porsiyonAd ? ` (${k.porsiyonAd})` : "") + (k.ekstralar?.length ? ` + ${k.ekstralar.map((e) => e.ad).join(", ")}` : "");

const fail = (status: number, hata: string, extra: Record<string, unknown> = {}): SyncResponse =>
  ({ status, body: { ok: false, hata, ...extra } });

const digestOf = (branchId: string, tableId: string, callId: string, lines: Line[], note: string) =>
  createHash("sha256").update(JSON.stringify({ branchId, tableId, callId, lines: lines.map(canonLine), note })).digest("hex");

interface Warning { itemId: string; ad: string; neden: string }
const warningsOf = (kalemler: ResolvedLine[]): Warning[] =>
  kalemler.filter((k) => k.uyari).map((k) => ({ itemId: k.itemId, ad: k.ad, neden: k.uyari! }));

/**
 * createQrOrder çekirdeği. Sıra: yöntem → JSON → branchId → imza (şube anahtarıyla) → doğrulama → şube + bayrak
 * → masa → (aynı orderId: aynı içerik → 200 tekrar, farklı → 409) → oran sınırı → TEK transaction
 * (yeniden kontrol, menü çözümü "flag" modunda, orders yazımı). FİŞ YAZMAZ: sipariş `onay_bekliyor`
 * durumunda beklenir; fişler garson çağrıyı onaylayınca `onCallUpdatedCore` ile oluşur.
 */
export async function createQrOrderCore(
  db: Firestore, masterSecret: string, rawBody: string, signatureHeader: string | undefined, nowMs: number, method = "POST",
  ip?: string, ipLimiter?: MemoryRateLimiter,
): Promise<SyncResponse> {
  if (method !== "POST") return fail(405, "Yalnızca POST.");
  let payload: Record<string, unknown>;
  try {
    const p = JSON.parse(rawBody);
    if (!p || typeof p !== "object" || Array.isArray(p)) throw new Error("obj");
    payload = p;
  } catch {
    return fail(400, "Gövde JSON nesnesi değil.");
  }
  const branchId = str(payload.branchId);
  if (!branchId || !/^[A-Za-z0-9_-]{1,128}$/.test(branchId)) return fail(400, "branchId gerekli.");
  // Anahtar dönemi (keyEpoch) için şube belgesi imza doğrulamasında okunur; aynı anlık görüntü aşağıda yeniden kullanılır.
  // Şube yoksa epoch 0 ile doğrulanır ve eski akış korunur (geçerli imza + şube yok → 404).
  const auth = await verifySiteRequest({
    db, masterSecret, prefix: QR_KEY_PREFIX, branchId, signed: rawBody, header: signatureHeader, nowMs, epochMode: "branch", ip, ipLimiter,
  });
  if (!auth.ok) return auth.res;

  const wpOrderId = str(payload.wpOrderId);
  if (!WP_ORDER_ID_RE.test(wpOrderId)) return fail(400, "wpOrderId geçersiz (1-64 karakter; harf, rakam, tire).");
  // callId VARSA: WP çağrıyı kendisi yazmış (eski yol, birebir). YOKSA: çağrıyı bu fonksiyon siparişle aynı transaction'da yazar.
  const callIdRaw = payload.callId;
  if (callIdRaw !== undefined && callIdRaw !== null && typeof callIdRaw !== "string") return fail(400, "callId metin olmalı.");
  const givenCallId = str(callIdRaw);
  if (callIdRaw !== undefined && callIdRaw !== null && (!givenCallId || givenCallId.length > 128 || givenCallId.includes("/"))) {
    return fail(400, "callId geçersiz.");
  }
  const serverCall = !givenCallId;
  let lines: Line[];
  try {
    lines = parseLines(payload.items, { qr: true });
  } catch (e) {
    return fail(400, e instanceof HttpsError ? e.message : "items geçersiz.");
  }
  // Yalnız sunucu çağrısı modunda: satır başına notTr (isteğe bağlı) ve notDili.
  let notTrs: string[] = [];
  let notDili = "tr";
  if (serverCall) {
    const items = payload.items as Array<Record<string, unknown> | null>;
    for (let i = 0; i < items.length; i++) {
      const v = items[i]?.notTr;
      if (v !== undefined && v !== null && typeof v !== "string") return fail(400, `${i + 1}. kalem: notTr metin olmalı.`);
      const t = typeof v === "string" ? cleanText(v) : "";
      if (t.length > QR_NOTE_TR_MAX) return fail(400, `${i + 1}. kalem: notTr en fazla ${QR_NOTE_TR_MAX} karakter.`);
      notTrs.push(t);
    }
    const d = payload.notDili;
    if (d !== undefined && d !== null) {
      if (typeof d !== "string" || !NOTE_LANG_RE.test(d.trim())) return fail(400, "notDili geçersiz (ör. tr, en, de, pt-BR).");
      notDili = d.trim();
    }
  }
  const noteRaw = payload.musteriNotu;
  if (noteRaw !== undefined && noteRaw !== null && typeof noteRaw !== "string") return fail(400, "musteriNotu metin olmalı.");
  const musteriNotu = typeof noteRaw === "string" ? noteRaw.trim() : "";
  if (musteriNotu.length > QR_CUSTOMER_NOTE_MAX) return fail(400, `musteriNotu en fazla ${QR_CUSTOMER_NOTE_MAX} karakter.`);

  const branchSnap = auth.branch!;
  if (!branchSnap.exists) return fail(404, "Şube bulunamadı.");
  if (branchSnap.data()?.siparisAkisi !== "uygulama") {
    return fail(409, "Bu şubede sipariş akışı uygulamaya geçirilmemiş (siparisAkisi='uygulama' değil).", { kod: "akis-kapali" });
  }

  // Masa: tableId verilmişse o; yoksa masaNo (WP slug'ı) için önce belge kimliği `${branchId}__${masaNo}` (tek okuma),
  // bulunamazsa eski sorgu yolu (elle eklenmiş masalar): string sonra number, şubede tek eşleşme.
  const tablesCol = db.collection("tables");
  let tableId = str(payload.tableId);
  let masaAd = "";
  // Çağrı belgesinin masaNo'su: WP'nin bugün yazdığı değer = masa slug'ı = tables.masaNo (syncMenu yazar).
  let tableMasaNo = "";
  const masaNoOf = (d: FirebaseFirestore.DocumentData | undefined) =>
    typeof d?.masaNo === "number" ? String(d.masaNo) : str(d?.masaNo);
  // Pasif masa yeni siparişi reddeder; ama aynı siparişin tekrarı (idempotent) 200 dönebilsin diye hata, tekrar kontrolünden sonra verilir.
  let masaPasif = false;
  if (tableId) {
    if (tableId.includes("/")) return fail(400, "tableId geçersiz.");
    const t = await tablesCol.doc(tableId).get();
    if (!t.exists || str(t.data()?.branchId) !== branchId) return fail(404, "Masa bulunamadı.");
    if (!isTableActive(t.data())) masaPasif = true;
    masaAd = tableDisplayName(t.data(), tableId);
    tableMasaNo = masaNoOf(t.data());
    if (serverCall) {
      // Gövdede masaNo da varsa masa kaydıyla tutarlı olmalı; masa kaydında masaNo yoksa gövdedeki kullanılır.
      const bodyNo = typeof payload.masaNo === "number" ? String(payload.masaNo) : str(payload.masaNo);
      if (bodyNo && tableMasaNo && bodyNo !== tableMasaNo) return fail(400, "masaNo, tableId'nin masasıyla tutarsız.");
      if (!tableMasaNo) tableMasaNo = bodyNo;
    }
  } else {
    const rawNo = payload.masaNo;
    const masaNo = typeof rawNo === "number" ? String(rawNo) : str(rawNo);
    if (!masaNo) return fail(400, "tableId veya masaNo gerekli.");
    let byId: FirebaseFirestore.DocumentSnapshot | null = null;
    if (TABLE_SLUG_RE.test(masaNo)) {
      const s1 = await tablesCol.doc(tableDocId(branchId, masaNo)).get();
      if (s1.exists && str(s1.data()?.branchId) === branchId) byId = s1;
    }
    if (byId) {
      if (!isTableActive(byId.data())) masaPasif = true;
      tableId = byId.id;
      masaAd = tableDisplayName(byId.data(), byId.id);
      tableMasaNo = masaNo;
    } else {
      const found = new Map<string, FirebaseFirestore.DocumentData>();
      const candidates: Array<string | number> = [masaNo];
      if (/^\d+$/.test(masaNo)) candidates.push(Number(masaNo));
      for (const c of candidates) {
        const q = await tablesCol.where("branchId", "==", branchId).where("masaNo", "==", c).limit(3).get();
        q.docs.forEach((d) => found.set(d.id, d.data()));
      }
      if (found.size !== 1) return fail(404, found.size === 0 ? "Masa bulunamadı." : "masaNo birden fazla masayla eşleşiyor; tableId gönderin.");
      const [[id, data]] = [...found.entries()];
      if (!isTableActive(data)) masaPasif = true;
      tableId = id;
      masaAd = tableDisplayName(data, id);
      tableMasaNo = masaNo;
    }
  }

  if (serverCall && !tableMasaNo) return fail(400, "Masanın masaNo'su yok; gövdede masaNo gönderin.");
  const orderId = qrOrderId(branchId, wpOrderId);
  const callId = serverCall ? qrCallId(branchId, wpOrderId) : givenCallId;
  // Eski yolun özeti BİREBİR aynı (kayıtlı istekOzeti'ler geçerli kalsın); yeni yolda çağrı alanları da özete girer.
  const digest = serverCall
    ? createHash("sha256").update(JSON.stringify({
      branchId, tableId, callId: "", lines: lines.map(canonLine), note: musteriNotu, mod: "sunucu-cagri", notDili, notTrs, masaNo: tableMasaNo,
    })).digest("hex")
    : digestOf(branchId, tableId, callId, lines, musteriNotu);
  const orderRef = db.collection("orders").doc(orderId);
  const existing = (d: FirebaseFirestore.DocumentData): SyncResponse => {
    if (d.istekOzeti !== digest) {
      return fail(409, "Bu wpOrderId daha önce farklı içerikle gönderilmiş.", { kod: "farkli-icerik" });
    }
    return {
      status: 200,
      body: {
        ok: true, orderId, callId: typeof d.callId === "string" ? d.callId : callId, tekrar: true, durum: d.durum,
        araToplamKurus: d.araToplamKurus ?? 0, fiyatFarkUyari: d.fiyatFarkUyari === true,
        uyarilar: warningsOf((d.kalemler ?? []) as ResolvedLine[]),
      },
    };
  };
  const pre = await orderRef.get();
  if (pre.exists) return existing(pre.data()!);
  if (masaPasif) return fail(404, "Masa pasif (WP listesinde yok).");

  try {
    await consumeRateLimit(db, qrRateKey(branchId), nowMs, QR_RATE);
  } catch (e) {
    if (e instanceof HttpsError && e.code === "resource-exhausted") return fail(429, e.message);
    throw e;
  }

  try {
    return await db.runTransaction(async (tx) => {
      const again = await tx.get(orderRef);
      if (again.exists) return existing(again.data()!);
      const { lines: kalemler, araToplamKurus, fiyatFarkUyari } = await resolveLines(tx, db, branchId, lines, "flag");
      const doc: Record<string, unknown> = {
        branchId, tableId, masaAd, kaynak: "qr", olusturanUid: "", olusturanAd: QR_ORDER_NAME,
        createdAt: FieldValue.serverTimestamp(), durum: "onay_bekliyor", araToplamKurus, fisler: [],
        kalemler, callId, wpOrderId, istekOzeti: digest, expireAt: expireAt("orders", nowMs),
      };
      if (musteriNotu) doc.musteriNotu = musteriNotu;
      if (fiyatFarkUyari) {
        // Reddedilmez (fiyat kaynağı WP); işaretlenir ve loglanır.
        doc.fiyatFarkUyari = true;
        logger.warn("createQrOrder: WP birim fiyatı menü hesabından %50+ sapıyor", {
          orderId, branchId, kalemler: kalemler.map((k) => ({ itemId: k.itemId, wp: k.fiyatKurus, menu: k.menuFiyatKurus })),
        });
      }
      tx.create(orderRef, doc);
      if (serverCall) {
        // Alanlar: WP'nin bugün yazdığı sipariş çağrısıyla birebir (Android parseCallDoc + onQrCallUpdated) + kaynak.
        // urunAdi menüden; birimFiyat siparişle aynı (WP imzalı fiyat, kampanya dahil) → çağrı ve hesap tutarlı; adet/notlar gövdeden.
        tx.create(db.collection("calls").doc(callId), {
          branchId, masaNo: tableMasaNo, tip: "siparis", durum: "bekliyor", onaylayanUid: "", onaylayanAd: "", notDili,
          items: kalemler.map((k, i) => {
            const notOrijinal = cleanText(lines[i].not);
            const it: Record<string, unknown> = {
              urunAdi: callItemName(k), adet: k.adet, notOrijinal, notTr: notTrs[i] || notOrijinal, ceviri_hata: false,
            };
            if (typeof k.fiyatKurus === "number") it.birimFiyat = k.fiyatKurus / 100;
            return it;
          }),
          createdAt: FieldValue.serverTimestamp(), kaynak: QR_CALL_SOURCE, expireAt: expireAt("calls", nowMs),
        });
      }
      return {
        status: 200,
        body: {
          ok: true, orderId, callId, tekrar: false, durum: "onay_bekliyor", araToplamKurus, uyarilar: warningsOf(kalemler),
          fiyatFarkUyari,
        },
      };
    });
  } catch (e) {
    if (e instanceof UnroutableError) {
      return fail(422, "Menüde yönlendirilemeyen ürünler var.", {
        kod: "yonlendirilemeyen-urun", itemIdler: e.problems.map((p) => p.id), ayrinti: e.problems.map((p) => p.mesaj),
      });
    }
    throw e;
  }
}

// ───────── çağrı onayı tetikleyicisi ─────────

export type CallOutcome = "fis-olustu" | "iptal-edildi" | "islem-yok";

const idOf = (v: unknown): string => (typeof v === "string" ? v.trim() : typeof v === "number" ? String(v) : "");

/**
 * calls/{callId} güncellendiğinde (onDocumentUpdated): yalnızca tip=="siparis" ve bekliyor→onaylandi|iptal.
 * Bağlı `onay_bekliyor` sipariş (orders where callId==, limit 1) varsa:
 *   onaylandi → fişler orders.kalemler'den yazılır (olusturanUid/Ad = onaylayan garson), order durum "acik";
 *   iptal → order durum "iptal", fiş yok.
 * İdempotent: sipariş onay_bekliyor değilse hiçbir şey yapılmaz (tetikleyici tekrar çalışabilir). Bağlı sipariş yoksa
 * sessizce geçer. `calls` belgesine YAZILMAZ.
 */
export async function onCallUpdatedCore(
  db: Firestore, callId: string, before: Record<string, unknown> | undefined, after: Record<string, unknown> | undefined,
): Promise<CallOutcome> {
  if (!before || !after || after.tip !== "siparis" || before.durum !== "bekliyor") return "islem-yok";
  const onay = after.durum === "onaylandi";
  if (!onay && after.durum !== "iptal") return "islem-yok";

  const q = await db.collection("orders").where("callId", "==", callId).limit(1).get();
  if (q.empty) return "islem-yok";
  const orderRef = q.docs[0].ref;

  return db.runTransaction(async (tx): Promise<CallOutcome> => {
    const snap = await tx.get(orderRef);
    const o = snap.data();
    if (!snap.exists || !o || o.durum !== "onay_bekliyor" || o.kaynak !== "qr") return "islem-yok";
    const callBranch = str(after.branchId);
    if (callBranch && callBranch !== o.branchId) return "islem-yok";
    if (!onay) {
      tx.update(orderRef, { durum: "iptal", iptalAt: FieldValue.serverTimestamp() });
      return "iptal-edildi";
    }
    const kalemler = (o.kalemler ?? []) as ResolvedLine[];
    const uid = idOf(after.onaylayanUid);
    const ad = str(after.onaylayanAd) || "Garson";
    writeTickets(tx, db, {
      orderId: snap.id, branchId: o.branchId, tableId: o.tableId, masaAd: o.masaAd, kalemler,
      olusturanUid: uid, olusturanAd: ad, kaynak: "qr", musteriNotu: typeof o.musteriNotu === "string" ? o.musteriNotu : undefined,
    });
    tx.update(orderRef, {
      durum: "acik", fisler: ticketIds(snap.id, kalemler), olusturanUid: uid, olusturanAd: ad, onaylandiAt: FieldValue.serverTimestamp(),
      acikKaldi: false,
    });
    return "fis-olustu";
  });
}
