import { createHmac } from "node:crypto";

/** syncMenu için önek (MENU_SYNC_SECRET). */
export const MENU_KEY_PREFIX = "menu:";
/** createQrOrder, createCall, callStatus için önek (QR_ORDER_SECRET). */
export const QR_KEY_PREFIX = "qr:";

/**
 * Şube anahtarı (siteKey) = HMAC-SHA256(anaSır, önek + branchId [+ ":e" + epoch]), hex.
 * Her WP sitesine YALNIZCA kendi siteKey'i verilir; sunucu imzayı gövdedeki branchId'den türettiği anahtarla doğrular.
 * Bir site sızarsa yalnızca o şube etkilenir; ana sır WP'ye hiç verilmez. Eşleme tablosu gerekmez.
 *
 * Anahtar dönemi (branches/{id}.keyEpoch): epoch 0 → ek YOK (bugünkü anahtarla birebir aynı, geriye uyumlu);
 * epoch ≥ 1 → önek + branchId + ":e" + epoch. Dönem artınca eski anahtar geçersizleşir (geçiş penceresi: siteAuth).
 * (scripts/derive-site-key aynı algoritmayı kullanır; testle eşitliği doğrulanır.)
 */
export function deriveSiteKey(masterSecret: string, prefix: string, branchId: string, epoch = 0): string {
  if (!Number.isInteger(epoch) || epoch < 0) throw new Error("epoch 0 veya pozitif tam sayı olmalı");
  const label = epoch === 0 ? prefix + branchId : `${prefix}${branchId}:e${epoch}`;
  return createHmac("sha256", masterSecret).update(label).digest("hex");
}
