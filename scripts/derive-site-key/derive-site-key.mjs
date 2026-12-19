#!/usr/bin/env node
// Şube anahtarı (siteKey) türetir: siteKey = HMAC-SHA256(ANA_SIR, "<önek>:" + branchId), hex.
// Ana sır YALNIZCA ortam değişkeninden okunur (argüman olarak verilirse kabul edilmez: shell geçmişine düşer).
// Çıktı yalnızca ekrana yazılır; dosya yazılmaz. Her WP sitesine yalnızca KENDİ şubesinin anahtarı verilir.
//
// Kullanım (sırrı komut satırına yazmadan, gizli girişle):
//   read -rs QR_ORDER_SECRET && export QR_ORDER_SECRET
//   node scripts/derive-site-key/derive-site-key.mjs qr  <branchId>     # createQrOrder anahtarı
//   read -rs MENU_SYNC_SECRET && export MENU_SYNC_SECRET
//   node scripts/derive-site-key/derive-site-key.mjs menu <branchId>    # syncMenu anahtarı
import { createHmac } from 'node:crypto';

export const KINDS = {
  qr: { env: 'QR_ORDER_SECRET', prefix: 'qr:' },
  menu: { env: 'MENU_SYNC_SECRET', prefix: 'menu:' },
};

export function deriveSiteKey(master, prefix, branchId) {
  return createHmac('sha256', master).update(prefix + branchId).digest('hex');
}

export function run(argv, env) {
  const [kind, branchId, ...extra] = argv;
  const k = KINDS[kind];
  if (!k || !branchId || extra.length > 0) return { code: 1, err: 'Kullanım: derive-site-key.mjs <qr|menu> <branchId>  (sır: QR_ORDER_SECRET / MENU_SYNC_SECRET ortam değişkeni)' };
  if (!/^[A-Za-z0-9_-]{1,128}$/.test(branchId)) return { code: 1, err: 'Geçersiz branchId.' };
  const master = env[k.env];
  if (!master) return { code: 2, err: `${k.env} ortam değişkeni tanımlı değil.` };
  return { code: 0, out: deriveSiteKey(master, k.prefix, branchId) };
}

if (import.meta.url === `file://${process.argv[1]}`) {
  const r = run(process.argv.slice(2), process.env);
  if (r.err) console.error(r.err);
  if (r.out) console.log(r.out);
  process.exit(r.code);
}
