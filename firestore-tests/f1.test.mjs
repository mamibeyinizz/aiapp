// F1 TASLAK kuralları (firestore.rules.f1-taslak) — yalnızca EMÜLATÖR (demo-qrservis).
// Çalıştırma: cd firestore-tests && npm run test:f1
import { readFileSync } from 'node:fs';
import { test, before, after, beforeEach } from 'node:test';
import { initializeTestEnvironment, assertFails, assertSucceeds } from '@firebase/rules-unit-testing';
import {
  doc, getDoc, getDocs, setDoc, updateDoc, collection, query, where, writeBatch, serverTimestamp, Timestamp,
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

beforeEach(async () => {
  await env.clearFirestore();
  await env.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    for (const [uid, u] of Object.entries(USERS)) await setDoc(doc(db, 'users', uid), u);
    await setDoc(doc(db, 'menus', 'b1', 'items', 'item0'), { ad: 'Köfte', istasyon: 'mutfak', aktif: true, tukendi: false });
    await setDoc(doc(db, 'menus', 'b2', 'items', 'item0'), { ad: 'Köfte', istasyon: 'mutfak', aktif: true, tukendi: false });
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

// ───────── Sipariş oluşturma ─────────
test('garson: kendi şubesine sipariş + 2 fiş (batch) oluşturur', async () => {
  await assertSucceeds(orderBatch(as('g1'), 'g1', { stations: { mutfak: [kalem(0, 2)], bar: [kalem(1, 1)] } }).commit());
});

test('müdür kendi şubesine, admin her şubeye sipariş oluşturur', async () => {
  await assertSucceeds(orderBatch(as('m1'), 'm1', { orderId: 'o_mudur_001' }).commit());
  await assertSucceeds(orderBatch(as('admin'), 'admin', { orderId: 'o_admin_002', branchId: 'b2' }).commit());
});

test('garson başka şubeye sipariş oluşturamaz', async () => {
  await assertFails(orderBatch(as('g1'), 'g1', { branchId: 'b2' }).commit());
});

test('mutfak / bar / komi sipariş oluşturamaz', async () => {
  for (const uid of ['k1', 'bar1', 'komi1']) {
    await assertFails(orderBatch(as(uid), uid, { orderId: `o_${uid}_0001` }).commit());
  }
});

test('fişsiz sipariş (boş batch) reddedilir', async () => {
  const db = as('g1');
  await assertFails(setDoc(doc(db, 'orders', 'o_bos_00001'), {
    branchId: 'b1', masa: '5', kaynak: 'manuel', olusturanUid: 'g1', olusturanAd: 'G', createdAt: serverTimestamp(), durum: 'acik',
  }));
});

test('aynı orderId ile ikinci gönderim reddedilir (çift gönderim)', async () => {
  await assertSucceeds(orderBatch(as('g1'), 'g1').commit());
  await assertFails(orderBatch(as('g1'), 'g1').commit());
});

test('fazladan alan siparişte ve fişte reddedilir (kalem içi alan: bilinen boşluk)', async () => {
  await assertFails(orderBatch(as('g1'), 'g1', { orderExtra: { toplam: 120 } }).commit());
  await assertFails(orderBatch(as('g1'), 'g1', { ticketExtra: { durum: 'hazir' } }).commit());
});

// BİLİNEN BOŞLUK (bilerek belgelenir): öğe bazlı adet kontrolü kurallarda yapılamıyor (1000 ifade sınırı,
// docs/F1_TASARIM.md §5.3). Bu test kuralların adet 0/51'i KABUL ettiğini sabitler: kural ileride
// değişirse test kırılır ve doküman güncellenir. Reddetme istemcide (OrderValidation) yapılacak.
test('BİLİNEN BOŞLUK: adet 0 / 51 kurallarda reddedilmiyor (istemci doğrular); 1 ve 50 kabul', async () => {
  await assertSucceeds(orderBatch(as('g1'), 'g1', { orderId: 'o_adet_000', stations: { mutfak: [kalem(0, 0)] } }).commit());
  await assertSucceeds(orderBatch(as('g1'), 'g1', { orderId: 'o_adet_051', stations: { mutfak: [kalem(0, 51)] } }).commit());
  await assertSucceeds(orderBatch(as('g1'), 'g1', { orderId: 'o_adet_001', stations: { mutfak: [kalem(0, 1), kalem(1, 50)] } }).commit());
});

test('41 kalem reddedilir; 40 kalem (iki istasyonda) kabul', async () => {
  const k = (n) => Array.from({ length: n }, (_, i) => kalem(i, 1));
  await assertFails(orderBatch(as('g1'), 'g1', { orderId: 'o_kalem_41', stations: { mutfak: k(41) } }).commit());
  await assertSucceeds(orderBatch(as('g1'), 'g1', { orderId: 'o_kalem_40', stations: { mutfak: k(40), bar: k(40) } }).commit());
  await assertFails(orderBatch(as('g1'), 'g1', { orderId: 'o_kalem_00', stations: { mutfak: [] } }).commit());
});

test('fiş id / istasyon / zaman hileleri reddedilir', async () => {
  const db = as('g1');
  // Geçersiz istasyon
  await assertFails(orderBatch(db, 'g1', { orderId: 'o_ist_00001', stations: { tatli: [kalem()] } }).commit());
  // İstemci saatiyle createdAt
  await assertFails(orderBatch(db, 'g1', { orderId: 'o_zaman_001', ticketExtra: { createdAt: Timestamp.now() } }).commit());
  // Fiş id'si sipariş+istasyon değil
  const b = orderBatch(db, 'g1', { orderId: 'o_idhile_01' });
  b.set(doc(db, 'tickets', 'baska_id'), {
    orderId: 'o_idhile_01', branchId: 'b1', masa: '5', istasyon: 'bar', kalemler: [kalem()], durum: 'yeni',
    createdAt: serverTimestamp(), olusturanUid: 'g1', olusturanAd: 'G',
  });
  await assertFails(b.commit());
  // Başkası adına
  await assertFails(orderBatch(db, 'm1', { orderId: 'o_baskasi_1' }).commit());
});

test('başka şubenin / başkasının siparişine fiş eklenemez', async () => {
  await assertSucceeds(orderBatch(as('g1'), 'g1', { orderId: 'o_g1_000001' }).commit());
  await assertFails(setDoc(doc(as('m1'), 'tickets', 'o_g1_000001_bar'), {
    orderId: 'o_g1_000001', branchId: 'b1', masa: '5', istasyon: 'bar', kalemler: [kalem()], durum: 'yeni',
    createdAt: serverTimestamp(), olusturanUid: 'm1', olusturanAd: 'M',
  }));
});

// ───────── QR siparişi ─────────
test('QR: garson çağrıyı onaylarken aynı batch ile qr_<callId> siparişi oluşturur', async () => {
  const db = as('g1');
  const b = orderBatch(db, 'g1', { orderId: 'qr_callSip01', kaynak: 'qr', callId: 'callSip01', masa: '7' });
  b.update(doc(db, 'calls', 'callSip01'), { durum: 'onaylandi', onaylayanUid: 'g1', onaylayanAd: 'G', onaylandiAt: serverTimestamp() });
  await assertSucceeds(b.commit());
  // Aynı çağrıdan ikinci sipariş yok
  await assertFails(orderBatch(db, 'g1', { orderId: 'qr_callSip01', kaynak: 'qr', callId: 'callSip01', masa: '7' }).commit());
});

test('QR: onaysız çağrı, sipariş olmayan çağrı ve yanlış id reddedilir', async () => {
  const db = as('g1');
  await assertFails(orderBatch(db, 'g1', { orderId: 'qr_callSip01', kaynak: 'qr', callId: 'callSip01', masa: '7' }).commit());
  const b = orderBatch(db, 'g1', { orderId: 'qr_callGar01', kaynak: 'qr', callId: 'callGar01', masa: '7' });
  b.update(doc(db, 'calls', 'callGar01'), { durum: 'onaylandi', onaylayanUid: 'g1', onaylayanAd: 'G', onaylandiAt: serverTimestamp() });
  await assertFails(b.commit());
  const c = orderBatch(db, 'g1', { orderId: 'qr_baska_id', kaynak: 'qr', callId: 'callSip01', masa: '7' });
  c.update(doc(db, 'calls', 'callSip01'), { durum: 'onaylandi', onaylayanUid: 'g1', onaylayanAd: 'G', onaylandiAt: serverTimestamp() });
  await assertFails(c.commit());
  // manuel siparişte callId olamaz
  await assertFails(orderBatch(db, 'g1', { orderId: 'o_manuel_cid', callId: 'callSip01' }).commit());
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
    await assertSucceeds(getDoc(doc(as(uid), 'menus', 'b1', 'items', 'item0')));
    await assertFails(getDoc(doc(as(uid), 'menus', 'b2', 'items', 'item0')));
  }
  await assertFails(updateDoc(doc(as('m1'), 'menus', 'b1', 'items', 'item0'), { tukendi: true }));
  await assertFails(updateDoc(doc(as('admin'), 'menus', 'b1', 'items', 'item0'), { tukendi: true }));
});

test('mutfak/bar/komi çağrıları göremez; duyuruları görür ve okundu işaretler', async () => {
  for (const uid of ['k1', 'bar1', 'komi1']) {
    await assertFails(getDoc(doc(as(uid), 'calls', 'callSip01')));
    await assertSucceeds(getDoc(doc(as(uid), 'announcements', 'a1')));
  }
  const { arrayUnion } = await import('firebase/firestore');
  await assertSucceeds(updateDoc(doc(as('k1'), 'announcements', 'a1'), { readUids: arrayUnion('k1') }));
});

test('sipariş okuma: komi/garson/müdür evet, mutfak/bar hayır', async () => {
  await assertSucceeds(orderBatch(as('g1'), 'g1').commit());
  for (const uid of ['komi1', 'g1', 'm1']) await assertSucceeds(getDoc(doc(as(uid), 'orders', 'o_test_0001')));
  for (const uid of ['k1', 'bar1', 'g2']) await assertFails(getDoc(doc(as(uid), 'orders', 'o_test_0001')));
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

test('geri geçiş ve atlama yok', async () => {
  await seedTicket('t1', { durum: 'hazir', hazirlaniyorAt: T0, hazirAt: T0 });
  await assertFails(adv('k1', 't1', toPrep('k1')));                       // hazir → hazirlaniyor
  await assertFails(adv('k1', 't1', { durum: 'yeni' }));
  await seedTicket('t2', {});
  await assertFails(adv('k1', 't2', toReady('k1')));                      // yeni → hazir (atlama)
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

test('sipariş durumu: garson kapatır, iptal yalnızca müdür; geri açılamaz', async () => {
  await assertSucceeds(orderBatch(as('g1'), 'g1').commit());
  await assertFails(updateDoc(doc(as('g1'), 'orders', 'o_test_0001'),
    { durum: 'iptal', iptalAt: serverTimestamp(), iptalEdenUid: 'g1' }));
  await assertFails(updateDoc(doc(as('komi1'), 'orders', 'o_test_0001'),
    { durum: 'kapandi', kapandiAt: serverTimestamp(), kapatanUid: 'komi1' }));
  await assertSucceeds(updateDoc(doc(as('g1'), 'orders', 'o_test_0001'),
    { durum: 'kapandi', kapandiAt: serverTimestamp(), kapatanUid: 'g1' }));
  await assertFails(updateDoc(doc(as('m1'), 'orders', 'o_test_0001'), { durum: 'acik' }));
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
