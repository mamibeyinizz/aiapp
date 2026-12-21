// F1 TASLAK kuralları (firestore.rules.f1-taslak) — yalnızca EMÜLATÖR (demo-qrservis).
// Çalıştırma: cd firestore-tests && npm run test:f1
import { readFileSync } from 'node:fs';
import { test, before, after, beforeEach } from 'node:test';
import assert from 'node:assert/strict';
import { initializeTestEnvironment, assertFails, assertSucceeds } from '@firebase/rules-unit-testing';
import {
  doc, getDoc, getDocs, setDoc, updateDoc, collection, query, where, writeBatch, serverTimestamp, Timestamp, deleteDoc,
} from 'firebase/firestore';

let env;
const RULES = process.env.RULES_FILE ?? '../firestore.rules.f1-taslak';

before(async () => {
  env = await initializeTestEnvironment({
    projectId: 'demo-qrservis',
    firestore: { rules: readFileSync(new URL(RULES, import.meta.url), 'utf8') },
  });
});
after(async () => { await env.cleanup(); });

const USERS = {
  admin: { rol: 'admin', branchId: '' },
  m1: { rol: 'mudur', branchId: 'b1' },
  g1: { rol: 'garson', branchId: 'b1' },
  g2: { rol: 'garson', branchId: 'b2' },
  k1: { rol: 'mutfak', branchId: 'b1' },
  k2: { rol: 'mutfak', branchId: 'b2' },
  bar1: { rol: 'bar', branchId: 'b1' },
  komi1: { rol: 'komi', branchId: 'b1' },
  pasif: { rol: 'mutfak', branchId: 'b1', aktif: false },
};
const T0 = Timestamp.fromMillis(Date.UTC(2026, 0, 1, 8));
const kalem = (i = 0, adet = 1) => ({ itemId: `item${i}`, ad: `Ürün ${i}`, adet });

// Sunucu tarafında hazır fiş/sipariş (kurallar kapalı) — durum geçişi testleri için.
async function seedTicket(id, data) {
  await env.withSecurityRulesDisabled(async (ctx) => {
    await setDoc(doc(ctx.firestore(), 'tickets', id), {
      orderId: 'o_seed_0001', branchId: 'b1', masa: '5', istasyon: 'mutfak', kalemler: [kalem()],
      durum: 'yeni', createdAt: T0, olusturanUid: 'g1', olusturanAd: 'Garson 1', ...data,
    });
  });
}

async function seedOrder(id = 'o_seed_0001', data = {}) {
  await env.withSecurityRulesDisabled(async (ctx) => {
    await setDoc(doc(ctx.firestore(), 'orders', id), {
      branchId: 'b1', masa: '5', kaynak: 'garson', olusturanUid: 'g1', olusturanAd: 'Garson 1',
      createdAt: T0, durum: 'acik', ...data,
    });
  });
}

beforeEach(async () => {
  await env.clearFirestore();
  await env.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    for (const [uid, u] of Object.entries(USERS)) await setDoc(doc(db, 'users', uid), u);
    await setDoc(doc(db, 'branches', 'b1', 'menu', 'item0'), { ad: 'Köfte', istasyon: 'mutfak', aktif: true, tukendi: false });
    await setDoc(doc(db, 'branches', 'b2', 'menu', 'item0'), { ad: 'Köfte', istasyon: 'mutfak', aktif: true, tukendi: false });
    await setDoc(doc(db, 'branches', 'b1'), { ad: 'Şube 1' });
    await setDoc(doc(db, 'rate_limits', 'm1'), { sayac: 1 });
    await setDoc(doc(db, 'calls', 'callSip01'), { branchId: 'b1', tip: 'siparis', durum: 'bekliyor', masaNo: '7', createdAt: T0 });
    await setDoc(doc(db, 'calls', 'callGar01'), { branchId: 'b1', tip: 'garson', durum: 'bekliyor', masaNo: '7', createdAt: T0 });
    await setDoc(doc(db, 'announcements', 'a1'), {
      senderUid: 'm1', branchId: 'b1', targetBranchId: 'b1', targetType: 'branch',
      title: 't', message: 'm', active: true, readUids: [],
    });
  });
});

const as = (uid) => env.authenticatedContext(uid).firestore();

// Uygulamanın göndereceği batch: order + istasyon başına fiş.
function orderBatch(db, uid, { orderId = 'o_test_0001', branchId = 'b1', masa = '5', stations = { mutfak: [kalem()] },
  orderExtra = {}, ticketExtra = {}, kaynak = 'manuel', callId } = {}) {
  const b = writeBatch(db);
  const order = { branchId, masa, kaynak, olusturanUid: uid, olusturanAd: `Ad ${uid}`, createdAt: serverTimestamp(), durum: 'acik', ...orderExtra };
  if (callId) order.callId = callId;
  b.set(doc(db, 'orders', orderId), order);
  for (const [ist, kalemler] of Object.entries(stations)) {
    b.set(doc(db, 'tickets', `${orderId}_${ist}`), {
      orderId, branchId, masa, istasyon: ist, kalemler, durum: 'yeni', createdAt: serverTimestamp(),
      olusturanUid: uid, olusturanAd: `Ad ${uid}`, ...ticketExtra,
    });
  }
  return b;
}

// ───────── Sipariş oluşturma: İSTEMCİ YAPAMAZ (KARAR 1; F2'de createOrder fonksiyonu) ─────────
test('hiçbir rol (admin dahil) istemciden sipariş + fiş oluşturamaz', async () => {
  for (const uid of ['admin', 'm1', 'g1', 'k1', 'bar1', 'komi1']) {
    await assertFails(orderBatch(as(uid), uid, { orderId: `o_${uid}_00001`, branchId: uid === 'admin' ? 'b2' : 'b1' }).commit());
  }
});

test('tek başına sipariş veya tek başına fiş de oluşturulamaz', async () => {
  const db = as('g1');
  await assertFails(setDoc(doc(db, 'orders', 'o_bos_00001'), {
    branchId: 'b1', masa: '5', kaynak: 'garson', olusturanUid: 'g1', olusturanAd: 'G', createdAt: serverTimestamp(), durum: 'acik',
  }));
  await assertFails(setDoc(doc(db, 'tickets', 'o_x_00001_mutfak'), {
    orderId: 'o_x_00001', branchId: 'b1', masa: '5', istasyon: 'mutfak', kalemler: [kalem()], durum: 'yeni',
    createdAt: serverTimestamp(), olusturanUid: 'g1', olusturanAd: 'G',
  }));
});

test('QR çağrı onayı + sipariş batch\'i de istemciden yapılamaz (F5: sunucu)', async () => {
  const db = as('g1');
  const b = orderBatch(db, 'g1', { orderId: 'qr_callSip01', kaynak: 'qr', callId: 'callSip01' });
  b.update(doc(db, 'calls', 'callSip01'), { durum: 'onaylandi', onaylayanUid: 'g1' });
  await assertFails(b.commit());
});

test('mevcut sipariş/fiş silinemez', async () => {
  await seedOrder();
  await seedTicket('o_seed_0001_mutfak', {});
  for (const uid of ['admin', 'm1', 'g1']) {
    await assertFails(deleteDoc(doc(as(uid), 'orders', 'o_seed_0001')));
    await assertFails(deleteDoc(doc(as(uid), 'tickets', 'o_seed_0001_mutfak')));
  }
});

// ───────── Okuma ─────────
test('mutfak yalnızca kendi istasyonunun fişini okur; başka şube hiç', async () => {
  await seedTicket('t_m', { istasyon: 'mutfak' });
  await seedTicket('t_b', { istasyon: 'bar' });
  await seedTicket('t_m_b2', { istasyon: 'mutfak', branchId: 'b2' });
  const db = as('k1');
  await assertSucceeds(getDoc(doc(db, 'tickets', 't_m')));
  await assertFails(getDoc(doc(db, 'tickets', 't_b')));
  await assertFails(getDoc(doc(db, 'tickets', 't_m_b2')));
  await assertSucceeds(getDocs(query(collection(db, 'tickets'),
    where('branchId', '==', 'b1'), where('istasyon', '==', 'mutfak'), where('durum', 'in', ['yeni', 'hazirlaniyor']))));
  await assertFails(getDocs(query(collection(db, 'tickets'), where('branchId', '==', 'b1'))));
  await assertFails(getDocs(query(collection(db, 'tickets'), where('branchId', '==', 'b2'), where('istasyon', '==', 'mutfak'))));
});

test('bar yalnızca bar fişini okur', async () => {
  await seedTicket('t_m', { istasyon: 'mutfak' });
  await seedTicket('t_b', { istasyon: 'bar' });
  await assertSucceeds(getDoc(doc(as('bar1'), 'tickets', 't_b')));
  await assertFails(getDoc(doc(as('bar1'), 'tickets', 't_m')));
});

test('komi/garson/müdür şubenin tüm fişlerini okur; başka şubeyi okuyamaz', async () => {
  await seedTicket('t_m', { istasyon: 'mutfak' });
  await seedTicket('t_b2', { istasyon: 'bar', branchId: 'b2' });
  for (const uid of ['komi1', 'g1', 'm1']) {
    await assertSucceeds(getDocs(query(collection(as(uid), 'tickets'), where('branchId', '==', 'b1'), where('durum', '==', 'yeni'))));
    await assertFails(getDoc(doc(as(uid), 'tickets', 't_b2')));
  }
});

test('pasif kullanıcı hiçbir fişi okuyamaz', async () => {
  await seedTicket('t_m', { istasyon: 'mutfak' });
  await assertFails(getDoc(doc(as('pasif'), 'tickets', 't_m')));
});

test('menü: tüm roller kendi şubesini okur, kimse yazamaz, başka şube yok', async () => {
  for (const uid of ['g1', 'k1', 'bar1', 'komi1', 'm1']) {
    await assertSucceeds(getDoc(doc(as(uid), 'branches', 'b1', 'menu', 'item0')));
    await assertFails(getDoc(doc(as(uid), 'branches', 'b2', 'menu', 'item0')));
  }
  await assertSucceeds(getDoc(doc(as('admin'), 'branches', 'b2', 'menu', 'item0')));
  await assertFails(updateDoc(doc(as('m1'), 'branches', 'b1', 'menu', 'item0'), { tukendi: true }));
  await assertFails(updateDoc(doc(as('admin'), 'branches', 'b1', 'menu', 'item0'), { tukendi: true }));
  await assertFails(setDoc(doc(as('g1'), 'branches', 'b1', 'menu', 'yeni'), { ad: 'x' }));
});

test('mutfak/bar/komi çağrıları göremez; duyuruları görür ve okundu işaretler', async () => {
  for (const uid of ['k1', 'bar1', 'komi1']) {
    await assertFails(getDoc(doc(as(uid), 'calls', 'callSip01')));
    await assertSucceeds(getDoc(doc(as(uid), 'announcements', 'a1')));
  }
  const { arrayUnion } = await import('firebase/firestore');
  await assertSucceeds(updateDoc(doc(as('k1'), 'announcements', 'a1'), { readUids: arrayUnion('k1') }));
});

test('sipariş okuma: garson/müdür/admin evet; komi (KARAR 11), mutfak, bar, başka şube hayır', async () => {
  await seedOrder();
  for (const uid of ['g1', 'm1', 'admin']) await assertSucceeds(getDoc(doc(as(uid), 'orders', 'o_seed_0001')));
  for (const uid of ['komi1', 'k1', 'bar1', 'g2']) await assertFails(getDoc(doc(as(uid), 'orders', 'o_seed_0001')));
});

// ───────── Durum geçişleri ─────────
const adv = (uid, id, data) => updateDoc(doc(as(uid), 'tickets', id), data);
const toPrep = (uid) => ({ durum: 'hazirlaniyor', hazirlaniyorAt: serverTimestamp(), hazirlayanUid: uid, hazirlayanAd: 'Ad' });
const toReady = (uid) => ({ durum: 'hazir', hazirAt: serverTimestamp(), hazirEdenUid: uid, hazirEdenAd: 'Ad' });
const toDone = (uid) => ({ durum: 'teslim', teslimAt: serverTimestamp(), teslimEdenUid: uid, teslimEdenAd: 'Ad' });
const toCancel = (uid) => ({ durum: 'iptal', iptalAt: serverTimestamp(), iptalEdenUid: uid, iptalEdenAd: 'Ad', iptalNedeni: 'test' });

test('tam akış: mutfak yeni→hazirlaniyor→hazir, komi hazir→teslim', async () => {
  await seedTicket('t1', {});
  await assertSucceeds(adv('k1', 't1', toPrep('k1')));
  await assertSucceeds(adv('k1', 't1', toReady('k1')));
  await assertSucceeds(adv('komi1', 't1', toDone('komi1')));
});

test('yanlış istasyon ve başka şube mutfağı fişi ilerletemez', async () => {
  await seedTicket('t1', { istasyon: 'mutfak' });
  await assertFails(adv('bar1', 't1', toPrep('bar1')));
  await assertFails(adv('k2', 't1', toPrep('k2')));
  await assertFails(adv('g1', 't1', toPrep('g1')));
  await assertFails(adv('komi1', 't1', toPrep('komi1')));
});

test('geri geçiş ve atlama yok (geri al istisnası ayrı testte)', async () => {
  await seedTicket('t1', { durum: 'hazir', hazirlaniyorAt: T0, hazirAt: T0, hazirEdenUid: 'k1' });
  await assertFails(adv('k1', 't1', toPrep('k1')));                       // hazir → hazirlaniyor (eski biçimle)
  await assertFails(adv('k1', 't1', { durum: 'yeni' }));
  await seedTicket('t2', {});
  await assertFails(adv('k1', 't2', toReady('k1')));                      // mutfak: yeni → hazir (atlama) YOK
  await assertFails(adv('komi1', 't2', toDone('komi1')));                 // yeni → teslim
  await seedTicket('t3', { durum: 'teslim' });
  await assertFails(adv('m1', 't3', toCancel('m1')));                     // teslim → iptal
});

test('geçişte fazladan alan, istemci saati, başkası adına reddedilir', async () => {
  await seedTicket('t1', {});
  await assertFails(adv('k1', 't1', { ...toPrep('k1'), kalemler: [kalem(0, 9)] }));
  await assertFails(adv('k1', 't1', { ...toPrep('k1'), hazirlaniyorAt: Timestamp.now() }));
  await assertFails(adv('k1', 't1', toPrep('bar1')));
  await assertFails(adv('k1', 't1', { ...toPrep('k1'), istasyon: 'bar' }));
});

test('komi fişi hazırlayamaz/iptal edemez; teslim alanında yalnızca kendisi', async () => {
  await seedTicket('t1', { durum: 'hazir' });
  await assertFails(adv('komi1', 't1', toCancel('komi1')));
  await assertFails(adv('komi1', 't1', toDone('g1')));
  await assertSucceeds(adv('g1', 't1', toDone('g1')));
});

test('iptal: garson yalnızca yeni fişi; hazirlaniyor fişi garson iptal EDEMEZ, müdür eder', async () => {
  await seedTicket('t_yeni', {});
  await assertSucceeds(adv('g1', 't_yeni', toCancel('g1')));
  await seedTicket('t_prep', { durum: 'hazirlaniyor' });
  await assertFails(adv('g1', 't_prep', toCancel('g1')));
  await assertFails(adv('k1', 't_prep', toCancel('k1')));
  await assertSucceeds(adv('m1', 't_prep', toCancel('m1')));
  await seedTicket('t_hazir', { durum: 'hazir' });
  await assertSucceeds(adv('admin', 't_hazir', toCancel('admin')));
  await seedTicket('t_b2', { branchId: 'b2' });
  await assertFails(adv('m1', 't_b2', toCancel('m1')));
});

test('KARAR 6: bar yeni→hazir doğrudan geçer; mutfakta hazirlaniyor zorunlu', async () => {
  await seedTicket('tb', { istasyon: 'bar' });
  await assertSucceeds(adv('bar1', 'tb', toReady('bar1')));
  await seedTicket('tm', { istasyon: 'mutfak' });
  await assertFails(adv('k1', 'tm', toReady('k1')));
  await assertFails(adv('m1', 'tm', toReady('m1')));
  await assertFails(adv('admin', 'tm', toReady('admin')));
  await seedTicket('tb2', { istasyon: 'bar' });
  await assertFails(adv('k1', 'tb2', toReady('k1')));      // mutfak rolü bar fişine dokunamaz
  await assertFails(adv('g1', 'tb2', toReady('g1')));
});

test('KARAR 5: müdür (kendi şubesi) ve admin istasyon adına ilerletir; uid kaydedilir, başka şube/başkası adına hayır', async () => {
  await seedTicket('t1', {});
  await assertSucceeds(adv('m1', 't1', toPrep('m1')));
  await assertSucceeds(adv('admin', 't1', toReady('admin')));
  await seedTicket('t2', { istasyon: 'bar' });
  await assertSucceeds(adv('m1', 't2', toReady('m1')));
  await seedTicket('t3', {});
  await assertFails(adv('m1', 't3', toPrep('k1')));        // uid, işlemi yapanla aynı olmalı
  await seedTicket('t4', { branchId: 'b2' });
  await assertFails(adv('m1', 't4', toPrep('m1')));        // başka şube
  await assertSucceeds(adv('admin', 't4', toPrep('admin')));
});

test('KARAR 7: garson şubedeki başkasının yeni fişini de iptal eder (uid kayıtlı); başka şubede hayır', async () => {
  await seedTicket('t1', { olusturanUid: 'm1', olusturanAd: 'Müdür' });
  await assertFails(adv('g1', 't1', toCancel('k1')));      // iptal eden uid sahte
  await assertSucceeds(adv('g1', 't1', toCancel('g1')));
  await seedTicket('t2', { branchId: 'b2' });
  await assertFails(adv('g1', 't2', toCancel('g1')));
});

test('F5a QR fişi (kaynak qr, müşteri notu, uyarılı kalem; olusturan = onaylayan garson): akış, iptal ve teslim kuralları değişmeden çalışır', async () => {
  const qr = { kaynak: 'qr', musteriNotu: 'Acısız', olusturanUid: 'g1', olusturanAd: 'Garson 1', kalemler: [{ ...kalem(), uyari: 'tukendi' }] };
  await seedTicket('q1', qr);
  await assertSucceeds(adv('k1', 'q1', toPrep('k1')));
  await assertSucceeds(adv('k1', 'q1', toReady('k1')));
  await assertFails(adv('bar1', 'q1', toDone('bar1')));
  await assertSucceeds(adv('g1', 'q1', toDone('g1')));              // garson teslim eder (onaylayan olmayan da)
  await seedTicket('q2', qr);
  await assertFails(adv('g2', 'q2', toCancel('g2')));               // başka şubenin garsonu hayır
  await seedTicket('q3', { ...qr, olusturanUid: 'm1' });
  await assertSucceeds(adv('g1', 'q3', toCancel('g1')));            // başka garson (onaylayan değil) yeni QR fişini iptal eder
  await seedTicket('q4', { ...qr, durum: 'hazirlaniyor' });
  await assertFails(adv('g1', 'q4', toCancel('g1')));               // hazirlaniyor: yalnızca müdür/admin
  await assertSucceeds(adv('m1', 'q4', toCancel('m1')));
  await seedTicket('q5', { ...qr, durum: 'hazir' });
  await assertSucceeds(adv('komi1', 'q5', toDone('komi1')));
  // istemci QR fişi/siparişi oluşturamaz
  await assertFails(setDoc(doc(as('g1'), 'tickets', 'qx_mutfak'), { ...qr, orderId: 'qx', branchId: 'b1', istasyon: 'mutfak', durum: 'yeni', createdAt: serverTimestamp() }));
  // mutfak kendi istasyonunun QR fişini sorgular
  const q = query(collection(as('k1'), 'tickets'), where('branchId', '==', 'b1'), where('istasyon', '==', 'mutfak'));
  await assertSucceeds(getDocs(q));
});

test('KARAR 10: garson şubenin tüm fişlerini okuyabilir (kendi fişleri sorgusu da); komi/müdür şubenin tamamını', async () => {
  await seedTicket('t_g1', { olusturanUid: 'g1' });
  await seedTicket('t_m1', { olusturanUid: 'm1' });
  const own = query(collection(as('g1'), 'tickets'), where('branchId', '==', 'b1'), where('olusturanUid', '==', 'g1'), where('durum', '==', 'hazir'));
  await assertSucceeds(getDocs(own));
  await assertSucceeds(getDoc(doc(as('g1'), 'tickets', 't_m1')));
  await assertFails(getDoc(doc(as('g2'), 'tickets', 't_g1')));
});

test('sipariş durumu: yalnızca müdür/admin iptal eder; garson/komi iptal ve kapatma (F7) yapamaz; geri açılamaz', async () => {
  await seedOrder();
  const iptal = (uid) => ({ durum: 'iptal', iptalAt: serverTimestamp(), iptalEdenUid: uid });
  await assertFails(updateDoc(doc(as('g1'), 'orders', 'o_seed_0001'), iptal('g1')));
  await assertFails(updateDoc(doc(as('komi1'), 'orders', 'o_seed_0001'), iptal('komi1')));
  await assertFails(updateDoc(doc(as('g1'), 'orders', 'o_seed_0001'),
    { durum: 'kapandi', kapandiAt: serverTimestamp(), kapatanUid: 'g1' }));        // F7'ye kadar kapalı
  await assertFails(updateDoc(doc(as('m1'), 'orders', 'o_seed_0001'), iptal('g1'))); // başkası adına
  await assertSucceeds(updateDoc(doc(as('m1'), 'orders', 'o_seed_0001'), iptal('m1')));
  await assertFails(updateDoc(doc(as('m1'), 'orders', 'o_seed_0001'), { durum: 'acik' }));
});

// ───────── Vardiya / mola (KARAR 2): mutfak, bar, komi, garson ─────────
const shiftData = (uid, branchId = 'b1') => ({
  garsonUid: uid, garsonAd: 'Ad', branchId, durum: 'acik', molada: false,
  baslangic: serverTimestamp(), startAt: serverTimestamp(), bitis: null, endAt: null,
});

test('mutfak/bar/komi/garson kendi şubesinde vardiya açar, mola alır ve bitirir', async () => {
  for (const uid of ['k1', 'bar1', 'komi1', 'g1']) {
    const db = as(uid);
    const ref = doc(db, 'shifts', `s_${uid}`);
    await assertSucceeds(setDoc(ref, shiftData(uid)));
    await assertSucceeds(updateDoc(ref, { molada: true, molaBaslangic: serverTimestamp() }));
    await assertSucceeds(setDoc(doc(db, 'shifts', `s_${uid}`, 'molalar', 'm1'),
      { baslangic: serverTimestamp(), startAt: serverTimestamp(), endAt: null, bitis: null }));
    await assertSucceeds(updateDoc(ref, { molada: false, molaBaslangic: null }));
    await assertSucceeds(updateDoc(ref, { durum: 'kapali', bitis: serverTimestamp(), endAt: serverTimestamp() }));
    await assertSucceeds(getDoc(ref));
  }
});

test('vardiya: başka şube / başkası adına / müdür-admin açamaz; müdür kendi şubesini görür', async () => {
  await assertFails(setDoc(doc(as('k1'), 'shifts', 's_x1'), shiftData('k1', 'b2')));
  await assertFails(setDoc(doc(as('k1'), 'shifts', 's_x2'), shiftData('bar1')));
  await assertFails(setDoc(doc(as('m1'), 'shifts', 's_x3'), shiftData('m1')));
  await assertSucceeds(setDoc(doc(as('k1'), 'shifts', 's_k1'), shiftData('k1')));
  await assertSucceeds(getDoc(doc(as('m1'), 'shifts', 's_k1')));
  await assertFails(getDoc(doc(as('k2'), 'shifts', 's_k1')));
  await assertFails(updateDoc(doc(as('bar1'), 'shifts', 's_k1'), { molada: true, molaBaslangic: serverTimestamp() }));
});

test('pasif kullanıcı vardiya açamaz', async () => {
  await assertFails(setDoc(doc(as('pasif'), 'shifts', 's_p'), shiftData('pasif')));
});

// ───────── Unutulmuş vardiyayı müdür kapatır (f1-taslak: managerClosesForgottenShift / managerClosesBreak) ─────────
const H = 3600_000;
async function seedOpenShift(id, { branchId = 'b1', garsonUid = 'g1', startAgoMs = 14 * H, ...extra } = {}) {
  const start = Timestamp.fromMillis(Date.now() - startAgoMs);
  await env.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await setDoc(doc(db, 'shifts', id), {
      garsonUid, garsonAd: 'Ad', branchId, durum: 'acik', molada: true,
      baslangic: start, startAt: start, bitis: null, endAt: null,
      molaBaslangic: Timestamp.fromMillis(Date.now() - 13 * H), ...extra,
    });
    await setDoc(doc(db, 'shifts', id, 'molalar', 'm1'), {
      baslangic: Timestamp.fromMillis(Date.now() - 13 * H), startAt: Timestamp.fromMillis(Date.now() - 13 * H), bitis: null, endAt: null,
    });
  });
}
const closePayload = (uid = 'm1', endMs = Date.now() - 6 * H) => {
  const t = Timestamp.fromMillis(endMs);
  return { bitis: t, endAt: t, durum: 'kapali', molada: false, molaBaslangic: null, kapatanUid: uid, kapatanAd: 'Müdür', duzeltildi: true };
};
function closeBatch(db, shiftId, payload, breakEnd = payload.bitis) {
  const b = writeBatch(db);
  b.update(doc(db, 'shifts', shiftId, 'molalar', 'm1'), { bitis: breakEnd, endAt: breakEnd, sure: '7 sa', 'süre': '7 sa' });
  b.update(doc(db, 'shifts', shiftId), payload);
  return b;
}

test('müdür kendi şubesindeki açık vardiyayı geçmiş saatle kapatır; açık mola aynı saatle kapanır', async () => {
  await seedOpenShift('s_f1');
  await assertSucceeds(closeBatch(as('m1'), 's_f1', closePayload()).commit());
  let data;
  await env.withSecurityRulesDisabled(async (ctx) => { data = (await getDoc(doc(ctx.firestore(), 'shifts', 's_f1'))).data(); });
  assert.equal(data.duzeltildi, true);
  assert.equal(data.kapatanUid, 'm1');
  assert.equal(data.durum, 'kapali');
  // "şimdi" seçilirse sunucu saati yazılır (cihaz saati ileride olabilir)
  await seedOpenShift('s_f2');
  const now = { ...closePayload(), bitis: serverTimestamp(), endAt: serverTimestamp() };
  await assertSucceeds(closeBatch(as('m1'), 's_f2', now, serverTimestamp()).commit());
});

test('vardiya kapatma: 12 saati geçmemiş vardiyayı müdür kapatamaz; 12 saati geçeni kapatabilir', async () => {
  // Mola yok: başlangıcı 12 saatten yakın vardiyalarda mola saatleri başlangıçtan önce kalmasın.
  const sade = { molada: false, molaBaslangic: null };
  const kapat = (id) => updateDoc(doc(as('m1'), 'shifts', id), closePayload('m1', Date.now() - 30 * 60_000));
  await seedOpenShift('s_11h', { startAgoMs: 11 * H, ...sade });
  await assertFails(kapat('s_11h'));
  await seedOpenShift('s_1159', { startAgoMs: 12 * H - 5 * 60_000, ...sade }); // eşikten 5 dk önce
  await assertFails(kapat('s_1159'));
  await seedOpenShift('s_12h05', { startAgoMs: 12 * H + 5 * 60_000, ...sade }); // eşiği 5 dk geçmiş
  await assertSucceeds(kapat('s_12h05'));
  await seedOpenShift('s_14h', { startAgoMs: 14 * H, ...sade });
  await assertSucceeds(kapat('s_14h'));
  // Kısa vardiya "şimdi" ile de kapatılamaz.
  await seedOpenShift('s_11h_now', { startAgoMs: 11 * H, ...sade });
  await assertFails(updateDoc(doc(as('m1'), 'shifts', 's_11h_now'),
    { ...closePayload(), bitis: serverTimestamp(), endAt: serverTimestamp() }));
  // Garsonun kendi vardiyasını normal kapatması bu eşikten etkilenmez.
  await seedOpenShift('s_kisa_garson', { startAgoMs: 2 * H, ...sade });
  await assertSucceeds(updateDoc(doc(as('g1'), 'shifts', 's_kisa_garson'),
    { durum: 'kapali', bitis: serverTimestamp(), endAt: serverTimestamp() }));
});

test('vardiya kapatma: başka şubenin vardiyası reddedilir', async () => {
  await seedOpenShift('s_b2', { branchId: 'b2', garsonUid: 'g2' });
  await assertFails(updateDoc(doc(as('m1'), 'shifts', 's_b2'), closePayload()));
  await assertFails(closeBatch(as('m1'), 's_b2', closePayload()).commit());
});

test('vardiya kapatma: garson kendi (veya başkasının) bitiş saatini seçemez', async () => {
  await seedOpenShift('s_g1');
  await assertFails(updateDoc(doc(as('g1'), 'shifts', 's_g1'), closePayload('g1')));
  await assertFails(updateDoc(doc(as('g1'), 'shifts', 's_g1'), { bitis: Timestamp.fromMillis(Date.now() - H), endAt: Timestamp.fromMillis(Date.now() - H), durum: 'kapali' }));
  await assertFails(updateDoc(doc(as('komi1'), 'shifts', 's_g1'), closePayload('komi1')));
});

test('vardiya kapatma: izinli alanlar dışı, eksik/yanlış işaret ve başkası adına reddedilir', async () => {
  await seedOpenShift('s_x');
  const db = as('m1');
  await assertFails(updateDoc(doc(db, 'shifts', 's_x'), { ...closePayload(), garsonAd: 'Başka' }));
  await assertFails(updateDoc(doc(db, 'shifts', 's_x'), { ...closePayload(), baslangic: Timestamp.fromMillis(Date.now() - 20 * H) }));
  await assertFails(updateDoc(doc(db, 'shifts', 's_x'), { ...closePayload(), not: 'x' }));
  await assertFails(updateDoc(doc(db, 'shifts', 's_x'), { ...closePayload(), duzeltildi: false }));
  await assertFails(updateDoc(doc(db, 'shifts', 's_x'), { ...closePayload(), kapatanUid: 'admin' }));
  await assertFails(updateDoc(doc(db, 'shifts', 's_x'), { ...closePayload(), durum: 'acik' }));
  await assertFails(updateDoc(doc(db, 'shifts', 's_x'), { ...closePayload(), endAt: Timestamp.fromMillis(Date.now() - 2 * H) }));
  await assertFails(updateDoc(doc(db, 'shifts', 's_x'), { molada: false, molaBaslangic: null })); // kapatmadan başka güncelleme yok
  // Mola: izinli alanlar dışı reddedilir
  await assertFails(updateDoc(doc(db, 'shifts', 's_x', 'molalar', 'm1'), { bitis: Timestamp.fromMillis(Date.now() - H), endAt: Timestamp.fromMillis(Date.now() - H), not: 'x' }));
});

test('vardiya kapatma: gelecek saat ve başlangıçtan önceki saat reddedilir', async () => {
  await seedOpenShift('s_t');
  await assertFails(updateDoc(doc(as('m1'), 'shifts', 's_t'), closePayload('m1', Date.now() + H)));
  await assertFails(updateDoc(doc(as('m1'), 'shifts', 's_t'), closePayload('m1', Date.now() - 15 * H)));
  await assertFails(updateDoc(doc(as('m1'), 'shifts', 's_t', 'molalar', 'm1'), { bitis: Timestamp.fromMillis(Date.now() + H), endAt: Timestamp.fromMillis(Date.now() + H) }));
  // mola başlangıcından önceki bitiş reddedilir
  await assertFails(updateDoc(doc(as('m1'), 'shifts', 's_t', 'molalar', 'm1'), { bitis: Timestamp.fromMillis(Date.now() - 13.5 * H), endAt: Timestamp.fromMillis(Date.now() - 13.5 * H) }));
});

test('vardiya kapatma: kapalı vardiya yeniden kapatılamaz', async () => {
  await seedOpenShift('s_c');
  await assertSucceeds(updateDoc(doc(as('m1'), 'shifts', 's_c'), closePayload()));
  await assertFails(updateDoc(doc(as('m1'), 'shifts', 's_c'), closePayload('m1', Date.now() - 5 * H)));
  // bitis'i dolu ama durum'u acik kalmış bozuk kayıt da kapatılamaz
  await seedOpenShift('s_bad', { bitis: Timestamp.fromMillis(Date.now() - 2 * H) });
  await assertFails(updateDoc(doc(as('m1'), 'shifts', 's_bad'), closePayload()));
});

test('gün sonu raporu: müdür tek gün + kendi şube süzgeciyle çağrı/vardiya/mola okur; başka şube hayır', async () => {
  await seedOpenShift('s_r1');
  const db = as('m1');
  const from = Timestamp.fromMillis(Date.now() - 54 * H), to = Timestamp.fromMillis(Date.now() + H);
  await assertSucceeds(getDocs(query(collection(db, 'calls'), where('branchId', '==', 'b1'),
    where('createdAt', '>=', from), where('createdAt', '<', to))));
  await assertSucceeds(getDocs(query(collection(db, 'shifts'), where('branchId', '==', 'b1'),
    where('baslangic', '>=', from), where('baslangic', '<', to))));
  await assertSucceeds(getDocs(collection(db, 'shifts', 's_r1', 'molalar')));
  await assertFails(getDocs(query(collection(db, 'shifts'), where('branchId', '==', 'b2'),
    where('baslangic', '>=', from), where('baslangic', '<', to))));
});

// ───────── rate_limits: istemciye tamamen kapalı ─────────
test('rate_limits: hiçbir rol okuyamaz/yazamaz (admin dahil), kendi sayacını da', async () => {
  for (const uid of ['admin', 'm1', 'g1', 'k1', 'bar1', 'komi1']) {
    await assertFails(getDoc(doc(as(uid), 'rate_limits', 'm1')));
    await assertFails(getDoc(doc(as(uid), 'rate_limits', uid)));
    await assertFails(setDoc(doc(as(uid), 'rate_limits', uid), { sayac: 0 }));
    await assertFails(updateDoc(doc(as(uid), 'rate_limits', 'm1'), { sayac: 0 }));
    await assertFails(deleteDoc(doc(as(uid), 'rate_limits', 'm1')));
  }
  await assertFails(getDocs(collection(as('admin'), 'rate_limits')));
});

// ───────── Kullanıcı yönetimi ─────────
test('müdür kendi şubesinde garson/mutfak/bar/komi oluşturur; müdür ve başka şube hayır', async () => {
  const db = as('m1');
  for (const rol of ['garson', 'mutfak', 'bar', 'komi']) {
    await assertSucceeds(setDoc(doc(db, 'users', `yeni_${rol}`), { rol, branchId: 'b1', ad: rol }));
  }
  await assertFails(setDoc(doc(db, 'users', 'yeni_mudur'), { rol: 'mudur', branchId: 'b1' }));
  await assertFails(setDoc(doc(db, 'users', 'yeni_admin'), { rol: 'admin', branchId: 'b1' }));
  await assertFails(setDoc(doc(db, 'users', 'yeni_b2'), { rol: 'mutfak', branchId: 'b2' }));
  // Rol değiştirilemez (mutfak → mudur)
  await assertFails(updateDoc(doc(db, 'users', 'k1'), { rol: 'mudur' }));
  await assertSucceeds(updateDoc(doc(db, 'users', 'k1'), { aktif: false }));
  await assertSucceeds(setDoc(doc(as('admin'), 'users', 'yeni_mudur2'), { rol: 'mudur', branchId: 'b2' }));
});

// ───────── F2: garsonun "Siparişlerim" sorgusu ve iptali (createOrder'ın yazdığı biçim) ─────────
test('F2: garson kendi fişlerini branchId+olusturanUid+createdAt desc+limit ile dinler; başka şube/filtresiz sorgu reddedilir', async () => {
  const { orderBy, limit } = await import('firebase/firestore');
  await seedTicket('o_f2_00001_mutfak', { orderId: 'o_f2_00001', tableId: 't1', masaAd: '5', olusturanUid: 'g1',
    kalemler: [{ itemId: 'kofte', ad: 'Köfte', adet: 2, fiyatKurus: 32000 }] });
  await seedTicket('o_f2_00002_bar', { orderId: 'o_f2_00002', istasyon: 'bar', olusturanUid: 'm1' });
  const mine = (uid, branchId = 'b1') => query(collection(as(uid), 'tickets'), where('branchId', '==', branchId),
    where('olusturanUid', '==', uid), orderBy('createdAt', 'desc'), limit(50));
  const snap = await assertSucceeds(getDocs(mine('g1')));
  if (snap.size !== 1) throw new Error(`beklenen 1 fiş, gelen ${snap.size}`);
  await assertFails(getDocs(mine('g1', 'b2')));
  await assertFails(getDocs(query(collection(as('g1'), 'tickets'), where('olusturanUid', '==', 'g1'), limit(50))));
  // Garson kendi yeni fişini iptal eder (iptal eden uid kayıtlı)
  await assertSucceeds(adv('g1', 'o_f2_00001_mutfak', toCancel('g1')));
});

test('F2: menüde fiyatKurus/tukendi alanları istemciden yazılamaz (müdür/admin dahil); okuma şube rolleri', async () => {
  await env.withSecurityRulesDisabled(async (ctx) => {
    await setDoc(doc(ctx.firestore(), 'branches', 'b1', 'menu', '101'),
      { ad: 'Çorba', fiyatKurus: 12000, istasyon: 'mutfak', kategori: 'Çorbalar', aktif: true, sira: 1 });
  });
  for (const uid of ['g1', 'm1', 'k1', 'bar1', 'komi1']) await assertSucceeds(getDoc(doc(as(uid), 'branches', 'b1', 'menu', '101')));
  for (const uid of ['m1', 'admin']) {
    await assertFails(updateDoc(doc(as(uid), 'branches', 'b1', 'menu', '101'), { tukendi: true }));
    await assertFails(updateDoc(doc(as(uid), 'branches', 'b1', 'menu', '101'), { fiyatKurus: 1 }));
  }
  await assertSucceeds(getDocs(query(collection(as('g1'), 'branches', 'b1', 'menu'))));
  await assertFails(getDocs(query(collection(as('g2'), 'branches', 'b1', 'menu'))));
});


// ───────── F3: GERİ AL + istasyon sorguları ─────────
const undo = (uid) => ({ durum: 'hazirlaniyor', geriAlmaAt: serverTimestamp(), geriAlanUid: uid });
const justNow = () => Timestamp.fromMillis(Date.now() - 5000);

test('F3 geri al: "hazır" diyen 60 sn içinde alır; sonra yeniden hazır diyebilir', async () => {
  await seedTicket('t1', { durum: 'hazir', hazirlaniyorAt: T0, hazirAt: justNow(), hazirEdenUid: 'k1', hazirEdenAd: 'Ad' });
  await assertSucceeds(adv('k1', 't1', undo('k1')));
  await assertSucceeds(adv('k1', 't1', toReady('k1')));
});

test('F3 geri al: bar doğrudan hazır dediği fişi geri alır (hazirlaniyor\'a döner)', async () => {
  await seedTicket('t1', { istasyon: 'bar', durum: 'hazir', hazirAt: justNow(), hazirEdenUid: 'bar1', hazirEdenAd: 'Ad' });
  await assertSucceeds(adv('bar1', 't1', undo('bar1')));
});

test('F3 geri al: müdür kendi "hazır"ını geri alır; başkasının hazırını alamaz', async () => {
  await seedTicket('t1', { durum: 'hazir', hazirAt: justNow(), hazirEdenUid: 'm1', hazirEdenAd: 'Müdür' });
  await assertSucceeds(adv('m1', 't1', undo('m1')));
  await seedTicket('t2', { durum: 'hazir', hazirAt: justNow(), hazirEdenUid: 'k1', hazirEdenAd: 'Ad' });
  await assertFails(adv('m1', 't2', undo('m1')));
  await assertFails(adv('admin', 't2', undo('admin')));
});

test('F3 geri al: başka kişi, 60 sn sonrası, teslim sonrası ve yanlış alanlar reddedilir', async () => {
  await seedTicket('t1', { durum: 'hazir', hazirAt: justNow(), hazirEdenUid: 'k1', hazirEdenAd: 'Ad' });
  await assertFails(adv('bar1', 't1', undo('bar1')));                          // yanlış istasyon rolü
  await assertFails(adv('k1', 't1', { ...undo('k1'), geriAlanUid: 'baskasi' })); // sahte uid
  await assertFails(adv('k1', 't1', { ...undo('k1'), hazirAt: serverTimestamp() })); // ek alan
  await assertFails(adv('k1', 't1', { durum: 'hazirlaniyor' }));                // zaman/uid alanları yok
  await assertFails(adv('k1', 't1', { ...undo('k1'), geriAlmaAt: T0 }));         // sunucu zamanı değil
  await assertFails(adv('k1', 't1', { durum: 'yeni', geriAlmaAt: serverTimestamp(), geriAlanUid: 'k1' })); // yeni'ye dönüş yok
  await seedTicket('t2', { durum: 'hazir', hazirAt: Timestamp.fromMillis(Date.now() - 90_000), hazirEdenUid: 'k1', hazirEdenAd: 'Ad' });
  await assertFails(adv('k1', 't2', undo('k1')));                               // 90 sn → süre doldu
  await seedTicket('t3', { durum: 'teslim', hazirAt: justNow(), hazirEdenUid: 'k1', teslimAt: T0 });
  await assertFails(adv('k1', 't3', undo('k1')));                               // teslim edilmiş
  await seedTicket('t4', { durum: 'hazir', hazirAt: justNow(), hazirEdenUid: 'k1', hazirEdenAd: 'Ad' });
  await assertFails(adv('g1', 't4', undo('g1')));                               // garson geri alamaz
  await assertFails(adv('komi1', 't4', undo('komi1')));
  await assertFails(adv('k2', 't4', undo('k2')));                               // başka şubenin mutfağı
});

test('F3 geri al: hazirAt olmayan hazir fiş geri alınamaz', async () => {
  await seedTicket('t1', { durum: 'hazir', hazirEdenUid: 'k1', hazirEdenAd: 'Ad' });
  await assertFails(adv('k1', 't1', undo('k1')));
});

test('F3 istasyon dinleyicileri: kendi istasyonu + şube filtresiyle izinli; başka istasyon/süzgeçsiz hayır', async () => {
  const q = (uid, ...c) => getDocs(query(collection(as(uid), 'tickets'), ...c));
  const active = ['yeni', 'hazirlaniyor'];
  const { orderBy, limit } = await import('firebase/firestore');
  await assertSucceeds(q('k1', where('branchId', '==', 'b1'), where('istasyon', '==', 'mutfak'), where('durum', 'in', active), orderBy('createdAt', 'asc'), limit(60)));
  await assertSucceeds(q('k1', where('branchId', '==', 'b1'), where('istasyon', '==', 'mutfak'), where('durum', '==', 'hazir'), where('hazirAt', '>=', T0), orderBy('hazirAt', 'desc'), limit(30)));
  await assertSucceeds(q('bar1', where('branchId', '==', 'b1'), where('istasyon', '==', 'bar'), where('durum', 'in', active), orderBy('createdAt', 'asc'), limit(60)));
  await assertSucceeds(q('m1', where('branchId', '==', 'b1'), where('istasyon', '==', 'bar'), where('durum', 'in', active), orderBy('createdAt', 'asc'), limit(60)));
  await assertSucceeds(q('admin', where('branchId', '==', 'b2'), where('istasyon', '==', 'mutfak'), where('durum', 'in', active), orderBy('createdAt', 'asc'), limit(60)));
  await assertFails(q('k1', where('branchId', '==', 'b1'), where('istasyon', '==', 'bar'), where('durum', 'in', active), orderBy('createdAt', 'asc'), limit(60)));
  await assertFails(q('k1', where('branchId', '==', 'b1'), where('durum', 'in', active), orderBy('createdAt', 'asc'), limit(60)));
  await assertFails(q('k1', where('branchId', '==', 'b2'), where('istasyon', '==', 'mutfak'), where('durum', 'in', active), orderBy('createdAt', 'asc'), limit(60)));
  await assertFails(q('m1', where('branchId', '==', 'b2'), where('istasyon', '==', 'bar'), where('durum', 'in', active), orderBy('createdAt', 'asc'), limit(60)));
});

// ───────── F4: teslim, TESLİMİ GERİ AL, şube dinleyicisi, onay bekleyen QR ─────────
const undoDone = (uid) => ({ durum: 'hazir', teslimGeriAlmaAt: serverTimestamp(), teslimGeriAlanUid: uid });
const doneAt = (ms = 5000) => Timestamp.fromMillis(Date.now() - ms);
const WP_UID = '4821'; // WP panelinden onaylanan QR fişinin olusturanUid'i (Firebase uid değil)

test('F4 teslim: komi/garson/müdür/admin teslim eder; WP numaralı QR fişi de; istasyon rolleri, sahte uid, fazla alan, çift teslim hayır', async () => {
  for (const [i, uid] of ['komi1', 'g1', 'm1', 'admin'].entries()) {
    await seedTicket(`d${i}`, { durum: 'hazir', kaynak: 'qr', olusturanUid: WP_UID, olusturanAd: 'WP' });
    await assertSucceeds(adv(uid, `d${i}`, toDone(uid)));
  }
  await seedTicket('x1', { durum: 'hazir' });
  await assertFails(adv('k1', 'x1', toDone('k1')));
  await assertFails(adv('bar1', 'x1', toDone('bar1')));
  await assertFails(adv('komi1', 'x1', toDone('g1')));                                   // başkası adına
  await assertFails(adv('komi1', 'x1', { ...toDone('komi1'), teslimAt: T0 }));            // istemci saati
  await assertFails(adv('komi1', 'x1', { ...toDone('komi1'), hazirAt: serverTimestamp() })); // fazla alan
  await assertFails(adv('g2', 'x1', toDone('g2')));                                      // başka şube
  await assertSucceeds(adv('komi1', 'x1', toDone('komi1')));
  await assertFails(adv('g1', 'x1', toDone('g1')));                                      // zaten teslim
  await seedTicket('x2', { durum: 'yeni' });
  await assertFails(adv('komi1', 'x2', toDone('komi1')));                                // hazır olmayan fiş
});

test('F4 teslimi geri al: aynı uid 60 sn içinde alır; sonra yeniden teslim edilebilir', async () => {
  await seedTicket('t1', { durum: 'teslim', teslimAt: doneAt(), teslimEdenUid: 'komi1', teslimEdenAd: 'Ad', hazirAt: T0 });
  await assertSucceeds(adv('komi1', 't1', undoDone('komi1')));
  await assertSucceeds(adv('g1', 't1', toDone('g1')));
});

test('F4 teslimi geri al: garson ve müdür kendi teslimini alır; müdür/admin başkasınınkini alamaz', async () => {
  await seedTicket('t1', { durum: 'teslim', teslimAt: doneAt(), teslimEdenUid: 'g1', teslimEdenAd: 'Ad' });
  await assertFails(adv('m1', 't1', undoDone('m1')));
  await assertFails(adv('admin', 't1', undoDone('admin')));
  await assertSucceeds(adv('g1', 't1', undoDone('g1')));
  await seedTicket('t2', { durum: 'teslim', teslimAt: doneAt(), teslimEdenUid: 'm1', teslimEdenAd: 'Müdür' });
  await assertSucceeds(adv('m1', 't2', undoDone('m1')));
});

test('F4 teslimi geri al: başka uid, 60 sn sonrası, fazladan alan, sahte uid, istemci saati, yanlış durum reddedilir', async () => {
  await seedTicket('t1', { durum: 'teslim', teslimAt: doneAt(), teslimEdenUid: 'komi1', teslimEdenAd: 'Ad' });
  await assertFails(adv('g1', 't1', undoDone('g1')));                                       // başka uid
  await assertFails(adv('komi1', 't1', { ...undoDone('komi1'), teslimGeriAlanUid: 'baskasi' })); // sahte uid
  await assertFails(adv('komi1', 't1', { ...undoDone('komi1'), hazirAt: serverTimestamp() }));    // fazladan alan
  await assertFails(adv('komi1', 't1', { ...undoDone('komi1'), teslimGeriAlmaAt: T0 }));           // sunucu zamanı değil
  await assertFails(adv('komi1', 't1', { durum: 'hazir' }));                                       // zaman/uid yok
  await assertFails(adv('komi1', 't1', { ...undoDone('komi1'), durum: 'hazirlaniyor' }));          // hazir dışına dönüş yok
  await assertFails(adv('komi1', 't1', { ...undoDone('komi1'), durum: 'yeni' }));
  await assertFails(adv('g2', 't1', undoDone('g2')));                                       // başka şube
  await assertFails(adv('k1', 't1', undoDone('k1')));                                       // istasyon rolü
  await seedTicket('t2', { durum: 'teslim', teslimAt: Timestamp.fromMillis(Date.now() - 90_000), teslimEdenUid: 'komi1', teslimEdenAd: 'Ad' });
  await assertFails(adv('komi1', 't2', undoDone('komi1')));                                  // 90 sn
  await seedTicket('t3', { durum: 'teslim', teslimEdenUid: 'komi1', teslimEdenAd: 'Ad' });
  await assertFails(adv('komi1', 't3', undoDone('komi1')));                                  // teslimAt yok
  await seedTicket('t4', { durum: 'hazir' });
  await assertFails(adv('komi1', 't4', undoDone('komi1')));                                  // teslim değil
});

test('F4 şube dinleyicisi: komi/garson/müdür aktif fişleri şube süzgeciyle okur; mutfak/bar/başka şube/süzgeçsiz hayır', async () => {
  const { orderBy, limit } = await import('firebase/firestore');
  const q = (uid, b = 'b1') => getDocs(query(collection(as(uid), 'tickets'), where('branchId', '==', b),
    where('durum', 'in', ['yeni', 'hazirlaniyor', 'hazir']), where('createdAt', '>=', T0), orderBy('createdAt', 'desc'), limit(200)));
  for (const uid of ['komi1', 'g1', 'm1']) await assertSucceeds(q(uid));
  await assertSucceeds(q('admin', 'b2'));
  for (const uid of ['k1', 'bar1']) await assertFails(q(uid));
  await assertFails(q('g2'));
  await assertFails(q('pasif'));
  await assertFails(getDocs(query(collection(as('komi1'), 'tickets'), where('durum', '==', 'hazir')))); // şube süzgeci yok
});

test('F4 onay bekleyen QR siparişleri: müdür/garson/admin kendi şubesinde okur; komi, mutfak, bar, başka şube hayır', async () => {
  const { orderBy, limit } = await import('firebase/firestore');
  await seedOrder('qr_b1_1001', { kaynak: 'qr', durum: 'onay_bekliyor', callId: 'callSip01', olusturanUid: '', olusturanAd: 'QR Menü', createdAt: justNow() });
  const q = (uid, b = 'b1') => getDocs(query(collection(as(uid), 'orders'), where('branchId', '==', b), where('durum', '==', 'onay_bekliyor'),
    where('createdAt', '>=', T0), orderBy('createdAt', 'desc'), limit(50)));
  for (const uid of ['m1', 'g1']) assert.equal((await assertSucceeds(q(uid))).size, 1);
  await assertSucceeds(q('admin', 'b1'));
  for (const uid of ['komi1', 'k1', 'bar1', 'g2']) await assertFails(q(uid));
  // müdür onay_bekliyor siparişi iptal edemez (yalnızca acik→iptal); istemci durumu da değiştiremez
  await assertFails(updateDoc(doc(as('m1'), 'orders', 'qr_b1_1001'), { durum: 'iptal', iptalAt: serverTimestamp(), iptalEdenUid: 'm1', iptalNedeni: 'x' }));
  await assertFails(updateDoc(doc(as('g1'), 'orders', 'qr_b1_1001'), { durum: 'acik' }));
});

// ───────── F5d: masalar (WP kaynaklı belgeler istemciden yazılamaz) ─────────
test('F5d tables: wp kaynaklı masayı istemci oluşturamaz/silemez/güncelleyemez; elle masa eskisi gibi; okuma şube süzgeciyle', async () => {
  await env.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await setDoc(doc(db, 'tables', 'b1__bahce-6'), { branchId: 'b1', masaNo: 'bahce-6', ad: 'Bahçe 6', aktif: true, kaynak: 'wp', wpUpdatedAt: T0 });
    await setDoc(doc(db, 'tables', 'b2__a'), { branchId: 'b2', masaNo: 'a', ad: 'A', aktif: true, kaynak: 'wp', wpUpdatedAt: T0 });
    await setDoc(doc(db, 'tables', 'elle1'), { branchId: 'b1', masaNo: '99' });
  });
  const wpDoc = { branchId: 'b1', masaNo: 'x', ad: 'X', aktif: true, kaynak: 'wp' };
  // oluşturma: kaynak alanı hiç yazılamaz (müdür/admin dahil)
  await assertFails(setDoc(doc(as('m1'), 'tables', 'b1__x'), wpDoc));
  await assertFails(setDoc(doc(as('admin'), 'tables', 'b1__x'), wpDoc));
  await assertFails(setDoc(doc(as('m1'), 'tables', 'yeni'), { branchId: 'b1', masaNo: '1', kaynak: 'elle' }));
  // elle masa: müdür kendi şubesine ekler, başka şubeye hayır; garson/komi hayır
  await assertSucceeds(setDoc(doc(as('m1'), 'tables', 'yeni'), { branchId: 'b1', masaNo: '1' }));
  await assertFails(setDoc(doc(as('m1'), 'tables', 'yeni2'), { branchId: 'b2', masaNo: '1' }));
  await assertFails(setDoc(doc(as('g1'), 'tables', 'yeni3'), { branchId: 'b1', masaNo: '1' }));
  await assertSucceeds(setDoc(doc(as('admin'), 'tables', 'yeni4'), { branchId: 'b2', masaNo: '1' }));
  // silme: wp masası kimse silemez (admin dahil); elle masa müdür (kendi şubesi) / admin siler
  await assertFails(deleteDoc(doc(as('m1'), 'tables', 'b1__bahce-6')));
  await assertFails(deleteDoc(doc(as('admin'), 'tables', 'b1__bahce-6')));
  await assertFails(deleteDoc(doc(as('g1'), 'tables', 'elle1')));
  await assertSucceeds(deleteDoc(doc(as('m1'), 'tables', 'elle1')));
  // güncelleme: hiç kimse (aktif=false'u istemci veremez)
  await assertFails(updateDoc(doc(as('m1'), 'tables', 'b1__bahce-6'), { aktif: false }));
  await assertFails(updateDoc(doc(as('admin'), 'tables', 'b1__bahce-6'), { ad: 'Y' }));
  // okuma: şube süzgeciyle kendi şubesi (komi/garson/müdür), başka şube ve süzgeçsiz hayır
  for (const uid of ['g1', 'm1', 'komi1']) {
    const snap = await assertSucceeds(getDocs(query(collection(as(uid), 'tables'), where('branchId', '==', 'b1'))));
    assert.ok(snap.docs.some((d) => d.id === 'b1__bahce-6'));
  }
  await assertFails(getDocs(query(collection(as('g1'), 'tables'), where('branchId', '==', 'b2'))));
  await assertFails(getDocs(collection(as('g1'), 'tables')));
});

// ───────── F7: kapanış yalnızca fonksiyondan ─────────
test('F7 orders: istemci kapandi/zaman_asimi/acikKaldi yazamaz (müdür/admin dahil); kapanmış sipariş okunur; table_closes kapalı', async () => {
  await seedOrder('o_f7_00001', { tableId: 't1' });
  await seedOrder('qr_b1_f7', { kaynak: 'qr', durum: 'onay_bekliyor', callId: 'callSip01', createdAt: T0 });
  const kapat = { durum: 'kapandi', odendiAt: serverTimestamp(), odemeAlanUid: 'm1', odemeAlanAd: 'M', toplamKurus: 100,
    odemeler: [{ yontem: 'nakit', tutarKurus: 100 }], kapanisId: 'close_x_1234' };
  for (const uid of ['g1', 'm1', 'admin']) {
    await assertFails(updateDoc(doc(as(uid), 'orders', 'o_f7_00001'), kapat));
    await assertFails(updateDoc(doc(as(uid), 'orders', 'o_f7_00001'), { acikKaldi: true }));
    await assertFails(updateDoc(doc(as(uid), 'orders', 'qr_b1_f7'), { durum: 'zaman_asimi', zamanAsimiAt: serverTimestamp() }));
  }
  await env.withSecurityRulesDisabled(async (ctx) => {
    await updateDoc(doc(ctx.firestore(), 'orders', 'o_f7_00001'), { durum: 'kapandi', toplamKurus: 100, kapanisId: 'close_x_1234' });
    await setDoc(doc(ctx.firestore(), 'table_closes', 'close_x_1234'), { branchId: 'b1', toplamKurus: 100 });
  });
  for (const uid of ['g1', 'm1', 'admin']) await assertSucceeds(getDoc(doc(as(uid), 'orders', 'o_f7_00001')));
  await assertFails(getDoc(doc(as('komi1'), 'orders', 'o_f7_00001')));
  // kapandi → acik geri alınamaz; iptal de edilemez
  await assertFails(updateDoc(doc(as('m1'), 'orders', 'o_f7_00001'), { durum: 'acik' }));
  await assertFails(updateDoc(doc(as('m1'), 'orders', 'o_f7_00001'), { durum: 'iptal', iptalAt: serverTimestamp(), iptalEdenUid: 'm1' }));
  for (const uid of ['g1', 'm1', 'admin']) {
    await assertFails(getDoc(doc(as(uid), 'table_closes', 'close_x_1234')));
    await assertFails(setDoc(doc(as(uid), 'table_closes', 'close_y_1234'), { branchId: 'b1' }));
  }
});

// F8: sipariş rolleri (mutfak/bar/komi) de kendi fcmToken'ını yazar/boşaltır; pasif kullanıcı çıkışta boşaltabilir.
test('F8 fcmToken: mutfak/komi kendi token\'ı; pasif kullanıcı boşaltır; başkasınınki ve aktif alanı hayır', async () => {
  for (const uid of ['k1', 'bar1', 'komi1', 'pasif']) {
    await assertSucceeds(updateDoc(doc(as(uid), 'users', uid), { fcmToken: `tok-${uid}` }));
    await assertSucceeds(updateDoc(doc(as(uid), 'users', uid), { fcmToken: '' }));
  }
  await assertFails(updateDoc(doc(as('k1'), 'users', 'komi1'), { fcmToken: 'x' }));
  await assertFails(updateDoc(doc(as('pasif'), 'users', 'pasif'), { fcmToken: '', aktif: true }));
});

// ───────── Faz B2: site eşleştirme / anahtar dönemi ─────────
test('B2 pairings, call_dedup: hiçbir rol (admin dahil) okuyamaz/yazamaz; siteAnahtarOlaylari yalnız admin okur, kimse yazamaz', async () => {
  await env.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await setDoc(doc(db, 'pairings', 'h1'), { branchId: 'b1', used: false, expiresAt: T0, createdBy: 'admin', createdAt: T0 });
    await setDoc(doc(db, 'call_dedup', 'b1__7__garson'), { callId: 'c1', createdAt: T0 });
    await setDoc(doc(db, 'siteAnahtarOlaylari', 'e1'), { branchId: 'b1', olay: 'kod-olusturuldu', epoch: 0, yapanUid: 'admin', zaman: T0 });
  });
  for (const uid of ['admin', 'm1', 'g1', 'k1', 'bar1', 'komi1']) {
    for (const [col, id] of [['pairings', 'h1'], ['call_dedup', 'b1__7__garson']]) {
      await assertFails(getDoc(doc(as(uid), col, id)));
      await assertFails(getDocs(collection(as(uid), col)));
      await assertFails(setDoc(doc(as(uid), col, `yeni_${uid}`), { branchId: 'b1' }));
      await assertFails(updateDoc(doc(as(uid), col, id), { used: true }));
      await assertFails(deleteDoc(doc(as(uid), col, id)));
    }
    await assertFails(setDoc(doc(as(uid), 'siteAnahtarOlaylari', `e_${uid}`), { branchId: 'b1', olay: 'sahte' }));
    await assertFails(updateDoc(doc(as(uid), 'siteAnahtarOlaylari', 'e1'), { olay: 'sahte' }));
    await assertFails(deleteDoc(doc(as(uid), 'siteAnahtarOlaylari', 'e1')));
  }
  await assertSucceeds(getDoc(doc(as('admin'), 'siteAnahtarOlaylari', 'e1')));
  await assertSucceeds(getDocs(collection(as('admin'), 'siteAnahtarOlaylari')));
  for (const uid of ['m1', 'g1', 'k1', 'pasif']) await assertFails(getDoc(doc(as(uid), 'siteAnahtarOlaylari', 'e1')));
  await assertFails(getDoc(doc(env.unauthenticatedContext().firestore(), 'pairings', 'h1')));
});

test('B2 branches: keyEpoch/keyEpochOncekiBitis/siteUrl/sonEslesme/sonAnahtarYenileme istemciden yazılamaz (admin dahil; oluşturmada da)', async () => {
  await env.withSecurityRulesDisabled(async (ctx) => {
    await updateDoc(doc(ctx.firestore(), 'branches', 'b1'), { keyEpoch: 1, siteUrl: 'https://a.example', sonEslesme: T0 });
  });
  const T1 = Timestamp.fromMillis(T0.toMillis() + 1000); // mevcut değerden FARKLI (aynı değer değişiklik sayılmaz)
  const yasak = { keyEpoch: 2, keyEpochOncekiBitis: T1, siteUrl: 'https://kotu.example', sonEslesme: T1, sonAnahtarYenileme: T1 };
  for (const [k, v] of Object.entries(yasak)) {
    await assertFails(updateDoc(doc(as('admin'), 'branches', 'b1'), { [k]: v }));
    await assertFails(updateDoc(doc(as('m1'), 'branches', 'b1'), { [k]: v }));
    await assertFails(setDoc(doc(as('admin'), 'branches', `yeni_${k}`), { ad: 'Yeni', [k]: v }));
  }
  const { deleteField } = await import('firebase/firestore');
  await assertFails(updateDoc(doc(as('admin'), 'branches', 'b1'), { keyEpoch: deleteField() }));
  await assertFails(updateDoc(doc(as('admin'), 'branches', 'b1'), { siteUrl: deleteField() }));
  // Korunan alanlar dururken diğer alanlar eskisi gibi
  await assertSucceeds(updateDoc(doc(as('admin'), 'branches', 'b1'), { ad: 'Şube 1 yeni', aktif: false }));
  await assertSucceeds(updateDoc(doc(as('m1'), 'branches', 'b1'), { radius: 200, locationCheckEnabled: false }));
  await assertSucceeds(setDoc(doc(as('admin'), 'branches', 'b9'), { ad: 'Şube 9', slug: 'sube-9', aktif: true }));
});

test('B2 siparisAkisi: yalnız admin, yalnız wp|uygulama; müdür/garson hayır; geçersiz değer/silme hayır', async () => {
  await assertSucceeds(updateDoc(doc(as('admin'), 'branches', 'b1'), { siparisAkisi: 'uygulama' }));
  await assertSucceeds(updateDoc(doc(as('admin'), 'branches', 'b1'), { siparisAkisi: 'wp' }));
  for (const v of ['UYGULAMA', '', 'baska', 1, true, null]) {
    await assertFails(updateDoc(doc(as('admin'), 'branches', 'b1'), { siparisAkisi: v }));
  }
  const { deleteField } = await import('firebase/firestore');
  await assertFails(updateDoc(doc(as('admin'), 'branches', 'b1'), { siparisAkisi: deleteField() }));
  await assertFails(updateDoc(doc(as('m1'), 'branches', 'b1'), { siparisAkisi: 'uygulama' }));
  await assertFails(updateDoc(doc(as('g1'), 'branches', 'b1'), { siparisAkisi: 'uygulama' }));
  await assertFails(updateDoc(doc(as('pasif'), 'branches', 'b1'), { siparisAkisi: 'uygulama' }));
  await assertSucceeds(setDoc(doc(as('admin'), 'branches', 'b8'), { ad: 'Şube 8', siparisAkisi: 'wp' }));
  await assertFails(setDoc(doc(as('admin'), 'branches', 'b7'), { ad: 'Şube 7', siparisAkisi: 'x' }));
});

// ───────── Faz D: işletme kodu ─────────
function kodAta(db, branchId, kod, { yeniSube = null, kayitBranchId = branchId, kayitEk = {} } = {}) {
  const b = writeBatch(db);
  if (yeniSube) b.set(doc(db, 'branches', branchId), { ...yeniSube, isletmeKodu: kod });
  else b.update(doc(db, 'branches', branchId), { isletmeKodu: kod });
  b.set(doc(db, 'isletmeKodlari', kod), { branchId: kayitBranchId, createdAt: serverTimestamp(), ...kayitEk });
  return b.commit();
}

test('Faz D kod atama: admin mevcut şubeye ve yeni şubeye (sihirbaz) kodu kod kaydıyla aynı batch\'te atar', async () => {
  await assertSucceeds(kodAta(as('admin'), 'b1', 'kafe-a'));
  await assertSucceeds(kodAta(as('admin'), 'bYeni', 'kafe-yeni', { yeniSube: { ad: 'Yeni', slug: 'yeni', aktif: true } }));
  await assertSucceeds(getDoc(doc(as('admin'), 'isletmeKodlari', 'kafe-a')));
  // kod atanmış şubede diğer alanlar eskisi gibi
  await assertSucceeds(updateDoc(doc(as('admin'), 'branches', 'b1'), { ad: 'Şube 1 yeni' }));
  await assertSucceeds(updateDoc(doc(as('m1'), 'branches', 'b1'), { radius: 120 }));
});

test('Faz D kod benzersizliği: alınmış kod başka şubeye verilemez; kod kaydı olmadan/yanlış branchId ile atanamaz', async () => {
  await assertSucceeds(kodAta(as('admin'), 'b1', 'kafe-a'));
  await env.withSecurityRulesDisabled(async (ctx) => { await setDoc(doc(ctx.firestore(), 'branches', 'b2'), { ad: 'Şube 2' }); });
  await assertFails(kodAta(as('admin'), 'b2', 'kafe-a'));
  await assertFails(updateDoc(doc(as('admin'), 'branches', 'b2'), { isletmeKodu: 'kafe-b' }));
  await assertFails(setDoc(doc(as('admin'), 'isletmeKodlari', 'kafe-c'), { branchId: 'b2' }));
  await assertFails(kodAta(as('admin'), 'b2', 'kafe-d', { kayitBranchId: 'b1' }));
  await assertFails(kodAta(as('admin'), 'b2', 'kafe-e', { kayitEk: { fazla: 1 } }));
  await assertFails(setDoc(doc(as('admin'), 'branches', 'bX'), { ad: 'X', isletmeKodu: 'kafe-x' }));
});

test('Faz D kod biçimi ve ayrılmış kodlar kurallarda da reddedilir', async () => {
  for (const kod of ['ab', '-kafe', 'kafe-', 'Kafe', 'kafe_a', 'a'.repeat(21), 'admin', 'qrservis', 'test', 'sube']) {
    await assertFails(kodAta(as('admin'), 'b1', kod));
  }
  await assertSucceeds(kodAta(as('admin'), 'b1', 'abc'));
});

test('Faz D yalnız admin: müdür/garson/pasif kod atayamaz, kod kaydı okuyamaz', async () => {
  for (const uid of ['m1', 'g1', 'k1', 'komi1', 'pasif']) {
    await assertFails(kodAta(as(uid), 'b1', `kafe-${uid}`));
    await assertFails(updateDoc(doc(as(uid), 'branches', 'b1'), { isletmeKodu: `kafe-${uid}` }));
  }
  await assertSucceeds(kodAta(as('admin'), 'b1', 'kafe-a'));
  for (const uid of ['m1', 'g1']) {
    await assertFails(getDoc(doc(as(uid), 'isletmeKodlari', 'kafe-a')));
    await assertFails(getDocs(collection(as(uid), 'isletmeKodlari')));
  }
  await assertFails(getDoc(doc(env.unauthenticatedContext().firestore(), 'isletmeKodlari', 'kafe-a')));
});

test('Faz D değiştirilemez: şubenin kodu değiştirilemez/silinemez; kod kaydı güncellenemez/silinemez (admin dahil)', async () => {
  await assertSucceeds(kodAta(as('admin'), 'b1', 'kafe-a'));
  const { deleteField } = await import('firebase/firestore');
  await assertFails(kodAta(as('admin'), 'b1', 'kafe-b'));
  await assertFails(updateDoc(doc(as('admin'), 'branches', 'b1'), { isletmeKodu: 'kafe-b' }));
  await assertFails(updateDoc(doc(as('admin'), 'branches', 'b1'), { isletmeKodu: deleteField() }));
  await assertFails(setDoc(doc(as('admin'), 'branches', 'b1'), { ad: 'Şube 1' }));
  await assertFails(updateDoc(doc(as('admin'), 'isletmeKodlari', 'kafe-a'), { branchId: 'b2' }));
  await assertFails(setDoc(doc(as('admin'), 'isletmeKodlari', 'kafe-a'), { branchId: 'b1' }));
  await assertFails(deleteDoc(doc(as('admin'), 'isletmeKodlari', 'kafe-a')));
});

test('Faz D users.isletmeKodu: istemci (admin/müdür/kendisi) yazamaz/değiştiremez; diğer alanlar eskisi gibi', async () => {
  await env.withSecurityRulesDisabled(async (ctx) => {
    await setDoc(doc(ctx.firestore(), 'users', 'g9'), { rol: 'garson', branchId: 'b1', kullaniciAdi: 'mehmet', isletmeKodu: 'kafe-a' });
  });
  await assertFails(updateDoc(doc(as('admin'), 'users', 'g9'), { isletmeKodu: 'kafe-b' }));
  await assertFails(updateDoc(doc(as('m1'), 'users', 'g9'), { isletmeKodu: 'kafe-b' }));
  await assertFails(updateDoc(doc(as('g1'), 'users', 'g1'), { isletmeKodu: 'kafe-b' }));
  await assertFails(setDoc(doc(as('admin'), 'users', 'yeni1'), { rol: 'garson', branchId: 'b1', isletmeKodu: 'kafe-a' }));
  await assertFails(setDoc(doc(as('m1'), 'users', 'yeni2'), { rol: 'garson', branchId: 'b1', isletmeKodu: 'kafe-a' }));
  await assertSucceeds(updateDoc(doc(as('m1'), 'users', 'g9'), { ad: 'Mehmet Y' }));
  await assertSucceeds(updateDoc(doc(as('admin'), 'users', 'g9'), { aktif: false }));
  await assertSucceeds(setDoc(doc(as('admin'), 'users', 'yeni3'), { rol: 'garson', branchId: 'b1' }));
});

// ───────── Admin turu: kullaniciOlaylari ─────────
test('kullaniciOlaylari: admin tümünü, müdür yalnız kendi şubesini (süzgeçli) okur; saha rolleri okumaz; istemci (admin dahil) yazamaz', async () => {
  await env.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await setDoc(doc(db, 'kullaniciOlaylari', 'o1'), { hedefUid: 'g1', olay: 'rol', onceki: { rol: 'garson' }, yeni: { rol: 'komi' }, yapanUid: 'admin', yapanAd: 'Y', branchId: 'b1', zaman: T0 });
    await setDoc(doc(db, 'kullaniciOlaylari', 'o2'), { hedefUid: 'g2', olay: 'oturum', onceki: null, yeni: null, yapanUid: 'admin', yapanAd: 'Y', branchId: 'b2', zaman: T0 });
  });
  await assertSucceeds(getDoc(doc(as('admin'), 'kullaniciOlaylari', 'o2')));
  await assertSucceeds(getDocs(collection(as('admin'), 'kullaniciOlaylari')));
  await assertSucceeds(getDoc(doc(as('m1'), 'kullaniciOlaylari', 'o1')));
  await assertSucceeds(getDocs(query(collection(as('m1'), 'kullaniciOlaylari'), where('branchId', '==', 'b1'), where('hedefUid', '==', 'g1'))));
  await assertFails(getDoc(doc(as('m1'), 'kullaniciOlaylari', 'o2')));
  await assertFails(getDocs(collection(as('m1'), 'kullaniciOlaylari')));
  await assertFails(getDocs(query(collection(as('m1'), 'kullaniciOlaylari'), where('hedefUid', '==', 'g1'))));
  for (const uid of ['g1', 'k1', 'bar1', 'komi1', 'pasif']) {
    await assertFails(getDoc(doc(as(uid), 'kullaniciOlaylari', 'o1')));
  }
  await assertFails(getDoc(doc(env.unauthenticatedContext().firestore(), 'kullaniciOlaylari', 'o1')));
  for (const uid of ['admin', 'm1', 'g1']) {
    await assertFails(setDoc(doc(as(uid), 'kullaniciOlaylari', `x_${uid}`), { hedefUid: 'g1', olay: 'rol', branchId: 'b1', yapanUid: uid }));
    await assertFails(updateDoc(doc(as(uid), 'kullaniciOlaylari', 'o1'), { olay: 'sahte' }));
    await assertFails(deleteDoc(doc(as(uid), 'kullaniciOlaylari', 'o1')));
  }
});

test('users.oturumKapatildi: istemci (admin, müdür, kendisi) yazamaz; oluştururken de eklenemez', async () => {
  await assertFails(updateDoc(doc(as('admin'), 'users', 'g1'), { oturumKapatildi: T0 }));
  await assertFails(updateDoc(doc(as('m1'), 'users', 'g1'), { oturumKapatildi: T0 }));
  await assertFails(updateDoc(doc(as('g1'), 'users', 'g1'), { oturumKapatildi: T0 }));
  await assertFails(setDoc(doc(as('admin'), 'users', 'yeniO'), { rol: 'garson', branchId: 'b1', oturumKapatildi: T0 }));
  await assertSucceeds(updateDoc(doc(as('g1'), 'users', 'g1'), { fcmToken: 'x' }));
  await assertSucceeds(updateDoc(doc(as('admin'), 'users', 'g1'), { aktif: false }));
});

// ───────── KVKK: silmeKayitlari / silmeIsleri / sistem ─────────
test('silmeKayitlari + silmeIsleri: yalnız admin okur; istemci (admin dahil) yazamaz; sistem kapalı', async () => {
  await env.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await setDoc(doc(db, 'silmeKayitlari', 'k1'), { branchId: 'b1', isletmeKodu: 'kafe-a', koleksiyonBasinaSayilar: { users: 2 }, yapanUid: 'admin', bitis: T0 });
    await setDoc(doc(db, 'silmeIsleri', 'b1'), { adim: 'veri', sayilar: {}, guncellenme: T0 });
    await setDoc(doc(db, 'sistem', 'saklamaSupurme'), { sira: 0 });
  });
  for (const [kol, id] of [['silmeKayitlari', 'k1'], ['silmeIsleri', 'b1']]) {
    await assertSucceeds(getDoc(doc(as('admin'), kol, id)));
    await assertSucceeds(getDocs(collection(as('admin'), kol)));
    for (const uid of ['m1', 'g1', 'k1', 'pasif']) await assertFails(getDoc(doc(as(uid), kol, id)));
    await assertFails(getDoc(doc(env.unauthenticatedContext().firestore(), kol, id)));
    for (const uid of ['admin', 'm1', 'g1']) {
      await assertFails(setDoc(doc(as(uid), kol, `x_${uid}`), { branchId: 'b1' }));
      await assertFails(updateDoc(doc(as(uid), kol, id), { adim: 'bitti' }));
      await assertFails(deleteDoc(doc(as(uid), kol, id)));
    }
  }
  await assertFails(getDoc(doc(as('admin'), 'sistem', 'saklamaSupurme')));
  await assertFails(setDoc(doc(as('admin'), 'sistem', 'saklamaSupurme'), { sira: 3 }));
});

test('calls iptal: iptalEdenUid isteğe bağlı, yazılırsa yalnız kendi uid', async () => {
  await env.withSecurityRulesDisabled(async (ctx) => {
    for (const id of ['iu1', 'iu2']) {
      await setDoc(doc(ctx.firestore(), 'calls', id), { branchId: 'b1', masaNo: '2', tip: 'siparis', durum: 'bekliyor' });
    }
  });
  const iptal = { durum: 'iptal', iptalNedeni: 'x', iptalEdenAd: 'G', iptalAt: serverTimestamp() };
  const ref = (id) => doc(as('g1'), 'calls', id);
  await assertFails(updateDoc(ref('iu1'), { ...iptal, iptalEdenUid: 'm1' }));
  await assertSucceeds(updateDoc(ref('iu1'), { ...iptal, iptalEdenUid: 'g1' }));
  await assertSucceeds(updateDoc(ref('iu2'), iptal));
});
