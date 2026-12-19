import { createHmac } from "node:crypto";

/** syncMenu için önek (MENU_SYNC_SECRET). */
export const MENU_KEY_PREFIX = "menu:";
/** createQrOrder için önek (QR_ORDER_SECRET). */
export const QR_KEY_PREFIX = "qr:";

/**
 * Şube anahtarı (siteKey) = HMAC-SHA256(anaSır, önek + branchId), hex.
 * Her WP sitesine YALNIZCA kendi siteKey'i verilir; sunucu imzayı gövdedeki branchId'den türettiği anahtarla doğrular.
 * Bir site sızarsa yalnızca o şube etkilenir; ana sır WP'ye hiç verilmez. Eşleme tablosu gerekmez.
 * (scripts/derive-site-key aynı algoritmayı kullanır; testle eşitliği doğrulanır.)
 */
export function deriveSiteKey(masterSecret: string, prefix: string, branchId: string): string {
  return createHmac("sha256", masterSecret).update(prefix + branchId).digest("hex");
}
