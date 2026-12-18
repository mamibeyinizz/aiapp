#!/usr/bin/env node
// Örnek menü + masa yükler. YALNIZCA EMÜLATÖR: proje kimliği "demo-" ile başlamalı ve
// FIRESTORE_EMULATOR_HOST tanımlı olmalı; aksi halde hiçbir şey yazmadan çıkar (kod 2).
// Kullanım (firestore-tests veya functions altından):
//   npx firebase --config ../firebase.json emulators:exec --only firestore --project demo-qrservis \
//     "node ../scripts/seed-menu/seed-menu.mjs --branch b1"
import { createRequire } from 'node:module';

const args = process.argv.slice(2);
const opt = (name, def) => { const i = args.indexOf(`--${name}`); return i >= 0 ? args[i + 1] : def; };
const projectId = opt('project', process.env.GCLOUD_PROJECT || process.env.GOOGLE_CLOUD_PROJECT || '');
const branchId = opt('branch', 'b1');

export function refuseReason(pid, emulatorHost) {
  if (!pid || !pid.startsWith('demo-')) return `Reddedildi: proje kimliği "${pid}" demo- ile başlamıyor (canlıya yazma yasak).`;
  if (!emulatorHost) return 'Reddedildi: FIRESTORE_EMULATOR_HOST tanımlı değil (yalnızca emülatör).';
  return null;
}

const reason = refuseReason(projectId, process.env.FIRESTORE_EMULATOR_HOST);
if (reason) {
  console.error(reason);
  process.exit(2);
}

const require = createRequire(new URL('../../functions/package.json', import.meta.url));
const { initializeApp } = require('firebase-admin/app');
const { getFirestore } = require('firebase-admin/firestore');

initializeApp({ projectId });
const db = getFirestore();

const MENU = [
  { id: '101', ad: 'Mercimek Çorbası', fiyatKurus: 12000, istasyon: 'mutfak', kategori: 'Çorbalar', sira: 1 },
  { id: '102', ad: 'Izgara Köfte', fiyatKurus: 32000, istasyon: 'mutfak', kategori: 'Ana Yemekler', sira: 1 },
  { id: '103', ad: 'Tavuk Şiş', fiyatKurus: 29000, istasyon: 'mutfak', kategori: 'Ana Yemekler', sira: 2 },
  { id: '104', ad: 'Sezar Salata', fiyatKurus: 21000, istasyon: 'mutfak', kategori: 'Salatalar', sira: 1 },
  { id: '201', ad: 'Türk Kahvesi', fiyatKurus: 8000, istasyon: 'bar', kategori: 'Sıcak İçecekler', sira: 1 },
  { id: '202', ad: 'Çay', fiyatKurus: 3000, istasyon: 'bar', kategori: 'Sıcak İçecekler', sira: 2 },
  { id: '203', ad: 'Limonata', fiyatKurus: 9000, istasyon: 'bar', kategori: 'Soğuk İçecekler', sira: 1 },
];

const batch = db.batch();
batch.set(db.collection('branches').doc(branchId), { ad: `Demo Şube ${branchId}` }, { merge: true });
for (const { id, ...m } of MENU) {
  batch.set(db.collection('branches').doc(branchId).collection('menu').doc(id), { ...m, aktif: true }, { merge: true });
}
for (const no of ['1', '2', '3', 'Bahçe 1']) {
  batch.set(db.collection('tables').doc(`${branchId}_masa_${no.replace(/\s+/g, '_')}`), { branchId, masaNo: no }, { merge: true });
}
await batch.commit();
console.log(`Emülatöre yüklendi: ${projectId} / ${branchId}: ${MENU.length} ürün, 4 masa.`);
