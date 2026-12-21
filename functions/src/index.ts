import { initializeApp } from "firebase-admin/app";
import { getAuth } from "firebase-admin/auth";
import { getFirestore } from "firebase-admin/firestore";
import { onCall, onRequest } from "firebase-functions/v2/https";
import { onDocumentCreated, onDocumentUpdated } from "firebase-functions/v2/firestore";
import { getMessaging } from "firebase-admin/messaging";
import { onTicketCreatedCore, onTicketUpdatedCore, type PushMessenger } from "./ticketPush";
import { onSchedule } from "firebase-functions/v2/scheduler";
import * as logger from "firebase-functions/logger";
import { saklamaSupur } from "./retention";
import {
  branchDeletionSummaryCore, deleteBranchDataCore, devamEdenSilmeler, exportBranchDataCore, exportStaffDataCore,
  type DeleteBranchInput, type ExportBranchInput, type ExportStaffInput,
} from "./branchData";
import { tableBillCore, closeTableCore, cleanupOrdersCore, type TableBillInput, type CloseTableInput } from "./bill";
import { defineSecret } from "firebase-functions/params";
import { createStaffUserCore, type CreateStaffUserInput } from "./staffUser";
import {
  changeStaffRoleCore, moveStaffBranchCore, deleteStaffUserCore, revokeStaffSessionsCore, staffLastSignInCore, bulkSetStaffActiveCore, type BulkActiveInput,
  type ChangeRoleInput, type MoveBranchInput, type DeleteUserInput, type RevokeInput, type LastSignInInput,
} from "./userAdmin";
import { createOrderCore, type CreateOrderInput } from "./order";
import { syncMenuCore, setItemSoldOutCore, menuStatusCore, SIGNATURE_HEADER, MENU_IP_LIMITER, MENU_STATUS_LIMITER, type SetItemSoldOutInput } from "./menu";
import {
  callStatusCore, createCallCore, CALL_STATUS_BRANCH_LIMITER, CREATE_CALL_BRANCH_LIMITER, SITE_IP_LIMITER,
} from "./siteCalls";
import { createQrOrderCore, onCallUpdatedCore } from "./qrOrder";
import { updateStaffPasswordCore, type UpdateStaffPasswordInput } from "./staffPassword";
import {
  createPairingCodeCore, pairSiteCore, rotateSiteKeyCore, PAIR_IP_LIMITER,
  type CreatePairingCodeInput, type RotateSiteKeyInput,
} from "./sitePairing";

initializeApp();

/**
 * createStaffUser (callable, europe-west1): yalnızca admin ve mudur çağırır.
 * Müdür yalnızca kendi şubesine garson/mutfak/bar/komi; admin müdür de oluşturabilir.
 */
export const createStaffUser = onCall(
  { region: "europe-west1", maxInstances: 5, memory: "256MiB", timeoutSeconds: 30 },
  (request) =>
    createStaffUserCore(
      { auth: getAuth(), db: getFirestore() },
      request.auth?.uid,
      request.data as CreateStaffUserInput | undefined,
    ),
);

/**
 * updateStaffPassword (callable, europe-west1): admin herkesin, müdür yalnızca kendi şubesindeki
 * saha rollerinin şifresini değiştirir; kendi şifresini değil.
 */
export const updateStaffPassword = onCall(
  { region: "europe-west1", maxInstances: 5, memory: "256MiB", timeoutSeconds: 30 },
  (request) =>
    updateStaffPasswordCore(
      { auth: getAuth(), db: getFirestore() },
      request.auth?.uid,
      request.data as UpdateStaffPasswordInput | undefined,
    ),
);

const OPTS = { region: "europe-west1", maxInstances: 5, memory: "256MiB", timeoutSeconds: 30 } as const;

// Admin turu — kullanıcı yönetimi (yetki tablosu: userAdmin.ts başı).
export const changeStaffRole = onCall(OPTS, (request) =>
  changeStaffRoleCore({ auth: getAuth(), db: getFirestore() }, request.auth?.uid, request.data as ChangeRoleInput | undefined),
);
export const moveStaffBranch = onCall(OPTS, (request) =>
  moveStaffBranchCore({ auth: getAuth(), db: getFirestore() }, request.auth?.uid, request.data as MoveBranchInput | undefined),
);
export const deleteStaffUser = onCall(OPTS, (request) =>
  deleteStaffUserCore({ auth: getAuth(), db: getFirestore() }, request.auth?.uid, request.data as DeleteUserInput | undefined),
);
export const revokeStaffSessions = onCall(OPTS, (request) =>
  revokeStaffSessionsCore({ auth: getAuth(), db: getFirestore() }, request.auth?.uid, request.data as RevokeInput | undefined),
);
export const bulkSetStaffActive = onCall(OPTS, (request) =>
  bulkSetStaffActiveCore({ auth: getAuth(), db: getFirestore() }, request.auth?.uid, request.data as BulkActiveInput | undefined),
);
export const staffLastSignIn = onCall(OPTS, (request) =>
  staffLastSignInCore({ auth: getAuth(), db: getFirestore() }, request.auth?.uid, request.data as LastSignInInput | undefined),
);

/** createOrder (callable): garson/müdür kendi şubesi, admin her şube. Fiyat/ad/istasyon menüden. */
export const createOrder = onCall(OPTS, (request) =>
  createOrderCore({ auth: getAuth(), db: getFirestore() }, request.auth?.uid, request.data as CreateOrderInput | undefined),
);

/** setItemSoldOut (callable): müdür kendi şubesi, admin her şube, mutfak/bar kendi istasyonu (F6). */
export const setItemSoldOut = onCall(OPTS, (request) =>
  setItemSoldOutCore({ auth: getAuth(), db: getFirestore() }, request.auth?.uid, request.data as SetItemSoldOutInput | undefined),
);

const MENU_SYNC_SECRET = defineSecret("MENU_SYNC_SECRET");

/** syncMenu (HTTPS): WP, X-QRS-Signature (HMAC-SHA256) ile tam menüyü gönderir. Gizli anahtar Secret Manager'da. */
export const syncMenu = onRequest({ ...OPTS, timeoutSeconds: 120, secrets: [MENU_SYNC_SECRET] }, async (req, res) => {
  const raw = req.rawBody ? req.rawBody.toString("utf8") : "";
  const r = await syncMenuCore(getFirestore(), MENU_SYNC_SECRET.value(), raw, req.get(SIGNATURE_HEADER), Date.now(), req.method, {
    ip: req.ip, ipLimiter: MENU_IP_LIMITER,
  });
  res.status(r.status).json(r.body);
});

/** menuStatus (HTTPS GET): WP etkin tükendi listesini ÇEKER (WP hosting'i gelen POST'larda aralıklı 503 verdiği için itme yok). */
export const menuStatus = onRequest({ ...OPTS, secrets: [MENU_SYNC_SECRET] }, async (req, res) => {
  const r = await menuStatusCore(
    getFirestore(), MENU_SYNC_SECRET.value(), req.query.branchId, req.get(SIGNATURE_HEADER), Date.now(), req.method,
    MENU_STATUS_LIMITER, { ip: req.ip, ipLimiter: MENU_IP_LIMITER },
  );
  res.status(r.status).json(r.body);
});

const QR_ORDER_SECRET = defineSecret("QR_ORDER_SECRET");

/** createQrOrder (HTTPS): WP, çağrıyı yazdıktan SONRA siparişi gönderir (şube başına türetilmiş anahtarla HMAC). Fiş YAZMAZ. */
export const createQrOrder = onRequest({ ...OPTS, secrets: [QR_ORDER_SECRET] }, async (req, res) => {
  const raw = req.rawBody ? req.rawBody.toString("utf8") : "";
  const r = await createQrOrderCore(
    getFirestore(), QR_ORDER_SECRET.value(), raw, req.get(SIGNATURE_HEADER), Date.now(), req.method, req.ip, SITE_IP_LIMITER,
  );
  res.status(r.status).json(r.body);
});

/**
 * Site uçları (sunucudan sunucuya): yalnız POST, CORS KAPALI (tarayıcıdan çağrılmaz), gövde sınırı çekirdekte.
 * maxInstances 10: gen2'de 256MiB → CPU < 1 → örnek başına eşzamanlılık 1; 10 örnek ≈ 10 eşzamanlı istek. Bir şubenin
 * tepe yükü (dakikada onlarca çağrı / birkaç yüz durum sorgusu) için yeterli; kötüye kullanımda maliyet ve bellek içi
 * sınırlayıcıların toplamı (örnek × sınır) bununla tavanlanır.
 */
const SITE_OPTS = { region: "europe-west1", maxInstances: 10, memory: "256MiB", timeoutSeconds: 15, cors: false } as const;

/** createCall (HTTPS POST, imzalı "qr:" anahtarı): garson/hesap çağrısı; sunucu tarafı tekilleştirme + idempotency. */
export const createCall = onRequest({ ...SITE_OPTS, secrets: [QR_ORDER_SECRET] }, async (req, res) => {
  const r = await createCallCore(getFirestore(), {
    masterSecret: QR_ORDER_SECRET.value(), rawBody: req.rawBody ? req.rawBody.toString("utf8") : "",
    signatureHeader: req.get(SIGNATURE_HEADER), nowMs: Date.now(), method: req.method, ip: req.ip,
    ipLimiter: SITE_IP_LIMITER, branchLimiter: CREATE_CALL_BRANCH_LIMITER,
  });
  res.status(r.status).json(r.body);
});

/** callStatus (HTTPS POST, imzalı): çağrının yalnız durum/tip/güncellenme bilgisi. */
export const callStatus = onRequest({ ...SITE_OPTS, secrets: [QR_ORDER_SECRET] }, async (req, res) => {
  const r = await callStatusCore(getFirestore(), {
    masterSecret: QR_ORDER_SECRET.value(), rawBody: req.rawBody ? req.rawBody.toString("utf8") : "",
    signatureHeader: req.get(SIGNATURE_HEADER), nowMs: Date.now(), method: req.method, ip: req.ip,
    ipLimiter: SITE_IP_LIMITER, branchLimiter: CALL_STATUS_BRANCH_LIMITER,
  });
  res.status(r.status).json(r.body);
});

/** rotateSiteKey (callable, yalnız admin; Faz D'de "sahip"): keyEpoch +1, 24 sa geçişli ya da hemen. Anahtar DÖNMEZ. */
export const rotateSiteKey = onCall(OPTS, (request) =>
  rotateSiteKeyCore({ auth: getAuth(), db: getFirestore() }, request.auth?.uid, request.data as RotateSiteKeyInput | undefined),
);

/** createPairingCode (callable, yalnız admin): 15 dk'lık tek kullanımlık kod; yalnız yanıtta döner (sha256 saklanır). */
export const createPairingCode = onCall(OPTS, (request) =>
  createPairingCodeCore({ auth: getAuth(), db: getFirestore() }, request.auth?.uid, request.data as CreatePairingCodeInput | undefined),
);

/**
 * pairSite (HTTPS POST, kimliksiz; WP eklentisi sunucudan çağırır): kod → {qrSiteKey, menuSiteKey, uçlar}.
 * maxInstances 5 (kaba kuvvet maliyet tavanı; bellek içi IP kilidi örnek başına), CORS KAPALI, yanıt önbelleğe alınmaz.
 */
export const pairSite = onRequest(
  { region: "europe-west1", maxInstances: 5, memory: "256MiB", timeoutSeconds: 15, cors: false, secrets: [QR_ORDER_SECRET, MENU_SYNC_SECRET] },
  async (req, res) => {
    const r = await pairSiteCore(getFirestore(), {
      projectId: process.env.GCLOUD_PROJECT ?? "", qrMaster: QR_ORDER_SECRET.value(), menuMaster: MENU_SYNC_SECRET.value(),
      rawBody: req.rawBody ? req.rawBody.toString("utf8") : "", method: req.method, nowMs: Date.now(),
      ip: req.ip, ipLimiter: PAIR_IP_LIMITER,
    });
    res.set("Cache-Control", "no-store");
    res.status(r.status).json(r.body);
  },
);

/** calls/{id} bekliyor→onaylandi|iptal: bağlı QR siparişinin fişlerini oluşturur / siparişi iptal eder. */
export const onQrCallUpdated = onDocumentUpdated({ document: "calls/{callId}", region: "europe-west1", maxInstances: 5 }, async (event) => {
  await onCallUpdatedCore(getFirestore(), event.params.callId, event.data?.before.data(), event.data?.after.data());
});

/** tableBill (callable, F7): masanın hesabı (salt okuma). Garson/müdür kendi şubesi, admin her şube. */
export const tableBill = onCall(OPTS, (request) =>
  tableBillCore({ auth: getAuth(), db: getFirestore() }, request.auth?.uid, request.data as TableBillInput | undefined),
);

/** closeTable (callable, F7): masanın açık siparişlerini tek transaction'da kapatır; idempotent (closeId). */
export const closeTable = onCall(OPTS, (request) =>
  closeTableCore({ auth: getAuth(), db: getFirestore() }, request.auth?.uid, request.data as CloseTableInput | undefined),
);

/** cleanupOrders (zamanlanmış, saatte bir, F7): 12 sa onay_bekliyor → zaman_asimi; 24 sa açık → acikKaldi. */
export const cleanupOrders = onSchedule({ schedule: "every 60 minutes", region: "europe-west1", maxInstances: 1, timeoutSeconds: 300 }, async () => {
  const r = await cleanupOrdersCore(getFirestore(), Date.now());
  if (r.zamanAsimi || r.acikKaldi) logger.info("cleanupOrders", r);
  // KVKK: saklama süresi dolanları sil (retention.ts). Süre bütçeli; bitmezse sonraki saat kaldığı yerden sürer.
  const s = await saklamaSupur(getFirestore(), Date.now(), 240_000);
  if (Object.keys(s.silinen).length || !s.bitti) logger.info("saklamaSupur", s);
});

// ───────── KVKK: işletme verisi silme / dışa aktarma ─────────
const deps = () => ({ auth: getAuth(), db: getFirestore() });
export const branchDeletionSummary = onCall(OPTS, (request) =>
  branchDeletionSummaryCore(deps(), request.auth?.uid, request.data as { branchId?: unknown } | undefined),
);
export const deleteBranchData = onCall({ ...OPTS, maxInstances: 2, timeoutSeconds: 120 }, (request) =>
  deleteBranchDataCore(deps(), request.auth?.uid, request.data as DeleteBranchInput | undefined, { butceMs: 100_000 }),
);
/** Uzun silmeleri kaldığı adımdan sürdürür (deleteBranchData bütçesi dolduğunda). */
export const continueBranchDeletions = onSchedule({ schedule: "every 5 minutes", region: "europe-west1", maxInstances: 1, timeoutSeconds: 300 }, async () => {
  const r = await devamEdenSilmeler(deps(), { butceMs: 240_000 });
  if (Object.keys(r).length) logger.info("continueBranchDeletions", r);
});
export const exportBranchData = onCall(OPTS, (request) =>
  exportBranchDataCore(deps(), request.auth?.uid, request.data as ExportBranchInput | undefined),
);
export const exportStaffData = onCall(OPTS, (request) =>
  exportStaffDataCore(deps(), request.auth?.uid, request.data as ExportStaffInput | undefined),
);

/** F8: yeni fiş → istasyon rolüne FCM data mesajı. Hata fiş akışını bozmaz (yakalanır, loglanır). */
const messenger = (): PushMessenger => getMessaging() as unknown as PushMessenger;
export const onTicketCreated = onDocumentCreated({ document: "tickets/{ticketId}", region: "europe-west1", maxInstances: 5 }, async (event) => {
  await onTicketCreatedCore(getFirestore(), messenger(), event.params.ticketId, event.data?.data());
});

/** F8: fiş X→hazir (teslim→hazir hariç) → oluşturan + komiler. */
export const onTicketUpdated = onDocumentUpdated({ document: "tickets/{ticketId}", region: "europe-west1", maxInstances: 5 }, async (event) => {
  await onTicketUpdatedCore(getFirestore(), messenger(), event.params.ticketId, event.data?.before.data(), event.data?.after.data());
});
