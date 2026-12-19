import { initializeApp } from "firebase-admin/app";
import { getAuth } from "firebase-admin/auth";
import { getFirestore } from "firebase-admin/firestore";
import { onCall, onRequest } from "firebase-functions/v2/https";
import { onDocumentUpdated } from "firebase-functions/v2/firestore";
import { defineSecret } from "firebase-functions/params";
import { createStaffUserCore, type CreateStaffUserInput } from "./staffUser";
import { createOrderCore, type CreateOrderInput } from "./order";
import { syncMenuCore, setItemSoldOutCore, menuStatusCore, SIGNATURE_HEADER, type SetItemSoldOutInput } from "./menu";
import { createQrOrderCore, onCallUpdatedCore } from "./qrOrder";
import { updateStaffPasswordCore, type UpdateStaffPasswordInput } from "./staffPassword";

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

/** createOrder (callable): garson/müdür kendi şubesi, admin her şube. Fiyat/ad/istasyon menüden. */
export const createOrder = onCall(OPTS, (request) =>
  createOrderCore({ auth: getAuth(), db: getFirestore() }, request.auth?.uid, request.data as CreateOrderInput | undefined),
);

/** setItemSoldOut (callable): müdür kendi şubesi, admin her şube. */
export const setItemSoldOut = onCall(OPTS, (request) =>
  setItemSoldOutCore({ auth: getAuth(), db: getFirestore() }, request.auth?.uid, request.data as SetItemSoldOutInput | undefined),
);

const MENU_SYNC_SECRET = defineSecret("MENU_SYNC_SECRET");

/** syncMenu (HTTPS): WP, X-QRS-Signature (HMAC-SHA256) ile tam menüyü gönderir. Gizli anahtar Secret Manager'da. */
export const syncMenu = onRequest({ ...OPTS, timeoutSeconds: 120, secrets: [MENU_SYNC_SECRET] }, async (req, res) => {
  const raw = req.rawBody ? req.rawBody.toString("utf8") : "";
  const r = await syncMenuCore(getFirestore(), MENU_SYNC_SECRET.value(), raw, req.get(SIGNATURE_HEADER), Date.now(), req.method);
  res.status(r.status).json(r.body);
});

/** menuStatus (HTTPS GET): WP etkin tükendi listesini ÇEKER (WP hosting'i gelen POST'larda aralıklı 503 verdiği için itme yok). */
export const menuStatus = onRequest({ ...OPTS, secrets: [MENU_SYNC_SECRET] }, async (req, res) => {
  const r = await menuStatusCore(getFirestore(), MENU_SYNC_SECRET.value(), req.query.branchId, req.get(SIGNATURE_HEADER), Date.now(), req.method);
  res.status(r.status).json(r.body);
});

const QR_ORDER_SECRET = defineSecret("QR_ORDER_SECRET");

/** createQrOrder (HTTPS): WP, çağrıyı yazdıktan SONRA siparişi gönderir (şube başına türetilmiş anahtarla HMAC). Fiş YAZMAZ. */
export const createQrOrder = onRequest({ ...OPTS, secrets: [QR_ORDER_SECRET] }, async (req, res) => {
  const raw = req.rawBody ? req.rawBody.toString("utf8") : "";
  const r = await createQrOrderCore(getFirestore(), QR_ORDER_SECRET.value(), raw, req.get(SIGNATURE_HEADER), Date.now(), req.method);
  res.status(r.status).json(r.body);
});

/** calls/{id} bekliyor→onaylandi|iptal: bağlı QR siparişinin fişlerini oluşturur / siparişi iptal eder. */
export const onQrCallUpdated = onDocumentUpdated({ document: "calls/{callId}", region: "europe-west1", maxInstances: 5 }, async (event) => {
  await onCallUpdatedCore(getFirestore(), event.params.callId, event.data?.before.data(), event.data?.after.data());
});
