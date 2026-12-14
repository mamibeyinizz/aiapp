#!/usr/bin/env node
// QR Servis — rol migrasyonu (+ isteğe bağlı branch_secrets doldurma)
//
// VARSAYILAN: KURU ÇALIŞTIRMA. Hiçbir şey yazmaz; yalnızca rapor üretir.
// Yazmak için: --apply --project <projectId> (ikisi birden zorunlu).
//
// Kimlik: GOOGLE_APPLICATION_CREDENTIALS=/yol/servis-hesabi.json (repoya KOYMAYIN)
//
// Örnekler:
//   node migrate.mjs --project mami-af076                    # rapor
//   node migrate.mjs --project mami-af076 --apply             # users.rol düzelt
//   node migrate.mjs --project mami-af076 --apply --backfill-secrets
//
// Kurallar (firestore.rules) yalnızca users/{uid}.rol alanında tam olarak
// 'admin' | 'mudur' | 'garson' tanır. Bu script:
//   1. rol'ü bu üçünden biri olmayan her kullanıcıyı listeler,
//   2. bilinen eski yazımları (yonetici, Admin, manager, müdür, waiter...) ve
//      'rol' yoksa 'role' alanını eşler,
//   3. eşlenemeyenleri DOKUNMADAN "elle karar" listesine yazar,
//   4. --apply ile yalnızca eşlenebilenlerin 'rol' alanını günceller
//      ('role' alanı silinmez; eski değerler report-*.json dosyasında saklanır —
//      geri almak için bu dosyayı SAKLAYIN).
//   5. --backfill-secrets ile branches/{id}.apiKey -> branch_secrets/{id}.apiKey
//      (yalnızca branch_secrets'ta anahtar yoksa).
import { initializeApp, applicationDefault } from 'firebase-admin/app';
import { getFirestore, FieldValue } from 'firebase-admin/firestore';
import { writeFileSync } from 'node:fs';

const args = process.argv.slice(2);
const flag = (f) => args.includes(f);
const opt = (f) => { const i = args.indexOf(f); return i >= 0 ? args[i + 1] : undefined; };

const projectId = opt('--project');
const APPLY = flag('--apply');
const BACKFILL = flag('--backfill-secrets');
if (!projectId) { console.error('Hata: --project <projectId> zorunlu.'); process.exit(2); }

const VALID = new Set(['admin', 'mudur', 'garson']);
const ALIASES = {
  admin: ['admin', 'yonetici', 'yönetici', 'administrator', 'sistem', 'kurucu', 'patron'],
  mudur: ['mudur', 'müdür', 'manager'],
  garson: ['garson', 'waiter'],
};
const norm = (v) => (typeof v === 'string'
  ? v.trim().toLocaleLowerCase('tr-TR').replace(/i̇/g, 'i') : '');
function mapRole(raw) {
  const n = norm(raw);
  for (const [target, list] of Object.entries(ALIASES)) if (list.includes(n)) return target;
  return null;
}

initializeApp(process.env.FIRESTORE_EMULATOR_HOST ? { projectId } : { credential: applicationDefault(), projectId });
const db = getFirestore();

const report = { projectId, mode: APPLY ? 'APPLY' : 'DRY-RUN', at: new Date().toISOString(),
  ok: 0, fix: [], manual: [], secrets: { copied: [], skipped: [], noKey: [] } };

const users = await db.collection('users').get();
for (const d of users.docs) {
  const u = d.data();
  if (VALID.has(u.rol)) { report.ok++; continue; }
  const source = (u.rol !== undefined && u.rol !== null && u.rol !== '') ? 'rol' : 'role';
  const raw = source === 'rol' ? u.rol : u.role;
  const target = mapRole(raw);
  const row = { uid: d.id, kullaniciAdi: u.kullaniciAdi ?? '', branchId: u.branchId ?? '', source, raw: raw ?? null };
  if (target) report.fix.push({ ...row, target });
  else report.manual.push(row);
}

if (APPLY && report.fix.length) {
  // 500 yazma/batch sınırı
  for (let i = 0; i < report.fix.length; i += 400) {
    const batch = db.batch();
    for (const r of report.fix.slice(i, i + 400)) {
      // Yalnızca 'rol' yazılır; şemaya yeni alan eklenmez. Eski değerler rapor JSON'unda.
      batch.update(db.collection('users').doc(r.uid), { rol: r.target });
    }
    await batch.commit();
  }
}

if (BACKFILL) {
  const branches = await db.collection('branches').get();
  for (const b of branches.docs) {
    const key = b.get('apiKey');
    if (!key) { report.secrets.noKey.push(b.id); continue; }
    const secRef = db.collection('branch_secrets').doc(b.id);
    const sec = await secRef.get();
    if (sec.exists && sec.get('apiKey')) { report.secrets.skipped.push(b.id); continue; }
    if (APPLY) await secRef.set({ apiKey: key, updatedAt: FieldValue.serverTimestamp() }, { merge: true });
    report.secrets.copied.push(b.id);
  }
}

const out = `report-${projectId}-${Date.now()}.json`;
writeFileSync(out, JSON.stringify(report, null, 2));
console.log(`[${report.mode}] proje=${projectId}`);
console.log(`  geçerli rol: ${report.ok}`);
console.log(`  otomatik düzeltilecek${APPLY ? ' (YAZILDI)' : ''}: ${report.fix.length}`);
for (const r of report.fix) console.log(`    ${r.uid} ${r.kullaniciAdi} ${r.source}=${JSON.stringify(r.raw)} -> ${r.target}`);
console.log(`  ELLE KARAR GEREKEN (dokunulmadı): ${report.manual.length}`);
for (const r of report.manual) console.log(`    ${r.uid} ${r.kullaniciAdi} ${r.source}=${JSON.stringify(r.raw)}`);
if (BACKFILL) console.log(`  branch_secrets: kopyalanacak${APPLY ? '/kopyalandı' : ''}=${report.secrets.copied.length} zaten var=${report.secrets.skipped.length} anahtarsız=${report.secrets.noKey.length}`);
console.log(`  rapor: ${out}`);
if (!APPLY) console.log('  (kuru çalıştırma — hiçbir şey yazılmadı; yazmak için --apply)');
