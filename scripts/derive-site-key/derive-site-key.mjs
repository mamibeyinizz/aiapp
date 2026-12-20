#!/usr/bin/env node
// Şube anahtarı (siteKey) türetir: siteKey = HMAC-SHA256(ANA_SIR, "<önek>:" + branchId [+ ":e" + epoch]), hex.
// epoch 0 (varsayılan) → ek yok (eski anahtarla birebir aynı); epoch ≥ 1 → branches/{id}.keyEpoch değerine karşılık gelen anahtar.
// Ana sır YALNIZCA ortam değişkeninden okunur (argüman olarak verilirse kabul edilmez: shell geçmişine düşer).
// Çıktı yalnızca ekrana yazılır; dosya yazılmaz. Her WP sitesine yalnızca KENDİ şubesinin anahtarı verilir.
//
// Kullanım (sırrı komut satırına yazmadan, gizli girişle):
//   read -rs QR_ORDER_SECRET && export QR_ORDER_SECRET
//   node scripts/derive-site-key/derive-site-key.mjs qr  <branchId>     # createQrOrder anahtarı
//   read -rs MENU_SYNC_SECRET && export MENU_SYNC_SECRET
//   node scripts/derive-site-key/derive-site-key.mjs menu <branchId>    # syncMenu anahtarı
//   node scripts/derive-site-key/derive-site-key.mjs qr <branchId> --epoch=1   # keyEpoch=1 için anahtar
import { createHmac } from 'node:crypto';

export const KINDS = {
  qr: { env: 'QR_ORDER_SECRET', prefix: 'qr:' },
  menu: { env: 'MENU_SYNC_SECRET', prefix: 'menu:' },
};

export function deriveSiteKey(master, prefix, branchId, epoch = 0) {
  const label = epoch === 0 ? prefix + branchId : `${prefix}${branchId}:e${epoch}`;
  return createHmac('sha256', master).update(label).digest('hex');
}

const USAGE = 'Kullanım: derive-site-key.mjs <qr|menu> <branchId> [--epoch=N]  (sır: QR_ORDER_SECRET / MENU_SYNC_SECRET ortam değişkeni)';

export function run(argv, env) {
  // Yalnızca "--epoch=N" biçimi kabul edilir; başka her fazladan argüman (ör. sır) kullanım hatasıdır.
  const flags = argv.filter((a) => a.startsWith('--'));
  const [kind, branchId, ...extra] = argv.filter((a) => !a.startsWith('--'));
  const k = KINDS[kind];
  if (!k || !branchId || extra.length > 0 || flags.length > 1) return { code: 1, err: USAGE };
  let epoch = 0;
  if (flags.length === 1) {
    const m = /^--epoch=(0|[1-9][0-9]{0,5})$/.exec(flags[0]);
    if (!m) return { code: 1, err: USAGE };
    epoch = Number(m[1]);
  }
  if (!/^[A-Za-z0-9_-]{1,128}$/.test(branchId)) return { code: 1, err: 'Geçersiz branchId.' };
  const master = env[k.env];
  if (!master) return { code: 2, err: `${k.env} ortam değişkeni tanımlı değil.` };
  return { code: 0, out: deriveSiteKey(master, k.prefix, branchId, epoch) };
}

if (import.meta.url === `file://${process.argv[1]}`) {
  const r = run(process.argv.slice(2), process.env);
  if (r.err) console.error(r.err);
  if (r.out) console.log(r.out);
  process.exit(r.code);
}
