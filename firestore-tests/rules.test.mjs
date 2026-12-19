// Firestore güvenlik kuralı testleri — yalnızca EMÜLATÖRDE çalışır (proje: demo-qrservis).
// Çalıştırma: cd firestore-tests && npm install && npm test
import { readFileSync } from 'node:fs';
import { test, before, after, beforeEach } from 'node:test';
import {
  initializeTestEnvironment, assertFails, assertSucceeds,
} from '@firebase/rules-unit-testing';
import {
  doc, getDoc, setDoc, updateDoc, collection, query, where, getDocs,
  serverTimestamp, Timestamp, arrayUnion, addDoc, writeBatch,
} from 'firebase/firestore';

let env;
const T0 = Timestamp.fromMillis(Date.UTC(2026, 0, 1, 8));

before(async () => {
  env = await initializeTestEnvironment({
    projectId: 'demo-qrservis',
    firestore: { rules: readFileSync(new URL(process.env.RULES_FILE ?? '../firestore.rules', import.meta.url), 'utf8') },
  });
});
after(async () => { await env.cleanup(); });

beforeEach(async () => {
  await env.clearFirestore();
  await env.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    const users = {
      admin: { rol: 'admin', branchId: '' },
      m1: { rol: 'mudur', branchId: 'b1' },
      g1: { rol: 'garson', branchId: 'b1' },
      g2: { rol: 'garson', branchId: 'b2' },
    };
    for (const [uid, u] of Object.entries(users)) await setDoc(doc(db, 'users', uid), u);
    await setDoc(doc(db, 'shifts', 's1'), {
      garsonUid: 'g1', branchId: 'b1', durum: 'acik', baslangic: T0, startAt: T0,
      bitis: null, endAt: null, molada: false, molaBaslangic: null,
    });
    await setDoc(doc(db, 'shifts', 's2'), {
      garsonUid: 'g2', branchId: 'b2', durum: 'acik', baslangic: T0, startAt: T0,
      bitis: null, endAt: null, molada: false, molaBaslangic: null,
    });
    await setDoc(doc(db, 'announcements', 'a1'), {
      senderUid: 'm1', branchId: 'b1', targetBranchId: 'b1', targetType: 'branch',
      title: 't', message: 'm', active: true, readUids: [],
    });
    await setDoc(doc(db, 'announcements', 'a2'), {
      senderUid: 'admin', branchId: 'b2', targetBranchId: 'b2', targetType: 'branch',
      title: 't', message: 'm', active: true, readUids: [],
    });
  });
});

const as = (uid) => env.authenticatedContext(uid).firestore();

test('garson kendi vardiya saatini değiştiremez', async () => {
  const db = as('g1');
  await assertFails(updateDoc(doc(db, 'shifts', 's1'), { baslangic: Timestamp.fromMillis(0) }));
  await assertFails(updateDoc(doc(db, 'shifts', 's1'), { startAt: serverTimestamp() }));
  // Kapanış saati istemci saatiyle yazılamaz
  await assertFails(updateDoc(doc(db, 'shifts', 's1'), {
    durum: 'kapali', bitis: Timestamp.fromMillis(Date.now() + 3600e3), endAt: serverTimestamp(),
  }));
  // Kontrol: sunucu saatiyle mola başlatmak serbest
  await assertSucceeds(updateDoc(doc(db, 'shifts', 's1'), { molada: true, molaBaslangic: serverTimestamp() }));
});

test('garson kapalı vardiyayı güncelleyemez', async () => {
  const db = as('g1');
  await assertSucceeds(updateDoc(doc(db, 'shifts', 's1'), {
    durum: 'kapali', bitis: serverTimestamp(), endAt: serverTimestamp(), molada: false, molaBaslangic: null,
  }));
  await assertFails(updateDoc(doc(db, 'shifts', 's1'), { durum: 'acik', bitis: null, endAt: null }));
});

test('müdür başka şubenin vardiyasını okuyamaz', async () => {
  const db = as('m1');
  await assertFails(getDoc(doc(db, 'shifts', 's2')));
  await assertFails(getDocs(query(collection(db, 'shifts'), where('garsonUid', '==', 'g2'))));
  await assertFails(getDocs(collection(db, 'shifts', 's2', 'molalar')));
  // Kontrol: kendi şubesi ve uygulamanın yeni (branchId filtreli) sorgusu
  await assertSucceeds(getDoc(doc(db, 'shifts', 's1')));
  await assertSucceeds(getDocs(query(collection(db, 'shifts'),
    where('garsonUid', '==', 'g1'), where('branchId', '==', 'b1'))));
});

// AppViewModel.listenShiftForUser tüm roller için çalışır: müdür de garsonUid == kendi uid + durum == acik
// sorgusunu branchId filtresi olmadan açar. Kural bu sorguyu (yalnızca kendi vardiyaları için) kabul etmeli.
test('müdür kendi vardiya dinleyicisini (garsonUid == kendi uid) açabilir, başkasınınkini değil', async () => {
  await env.withSecurityRulesDisabled(async (ctx) => {
    await setDoc(doc(ctx.firestore(), 'shifts', 'sm1'), {
      garsonUid: 'm1', branchId: 'b2', durum: 'acik', baslangic: T0, startAt: T0,
      bitis: null, endAt: null, molada: false, molaBaslangic: null,
    });
  });
  const db = as('m1');
  await assertSucceeds(getDocs(query(collection(db, 'shifts'),
    where('garsonUid', '==', 'm1'), where('durum', '==', 'acik'))));
  await assertFails(getDocs(query(collection(db, 'shifts'),
    where('garsonUid', '==', 'g2'), where('durum', '==', 'acik'))));
});

test('gönderen duyuruyu başka şubeye taşıyamaz', async () => {
  const db = as('m1');
  await assertFails(updateDoc(doc(db, 'announcements', 'a1'), { branchId: 'b2' }));
  await assertFails(updateDoc(doc(db, 'announcements', 'a1'), { targetBranchId: 'all' }));
  await assertSucceeds(updateDoc(doc(db, 'announcements', 'a1'), { title: 'yeni', active: false }));
});

test('garson başka şubenin duyurusunu okuyamaz', async () => {
  const db = as('g1');
  await assertFails(getDoc(doc(db, 'announcements', 'a2')));
  await assertFails(getDocs(query(collection(db, 'announcements'),
    where('branchId', 'in', ['b2', 'all']), where('active', '==', true))));
  await assertFails(getDocs(collection(db, 'announcements', 'a2', 'reads')));
  // Kontrol: kendi şubesinin duyurusu ve uygulamanın sorgusu
  await assertSucceeds(getDoc(doc(db, 'announcements', 'a1')));
  await assertSucceeds(getDocs(query(collection(db, 'announcements'),
    where('branchId', 'in', ['b1', 'all']), where('active', '==', true))));
});

test('readUids: yalnızca kendi uid eklenebilir', async () => {
  const db = as('g1');
  await assertFails(updateDoc(doc(db, 'announcements', 'a1'), { readUids: ['g1', 'g2'] }));
  await assertFails(updateDoc(doc(db, 'announcements', 'a2'), { readUids: arrayUnion('g1') }));
  await assertSucceeds(updateDoc(doc(db, 'announcements', 'a1'), { readUids: arrayUnion('g1') }));
  // Zaten okunmuşsa tekrar işaretleme hata vermez (no-op)
  await assertSucceeds(updateDoc(doc(db, 'announcements', 'a1'), { readUids: arrayUnion('g1') }));
});

test('audit_logs: admin olmayan başka şubeye log yazamaz', async () => {
  await assertFails(setDoc(doc(as('m1'), 'audit_logs', 'l1'),
    { actorUid: 'm1', branchId: 'b2', createdAt: serverTimestamp() }));
  await assertSucceeds(setDoc(doc(as('m1'), 'audit_logs', 'l2'),
    { actorUid: 'm1', branchId: 'b1', createdAt: serverTimestamp() }));
});

// Uygulama akışları (AppViewModel.startShift/startBreak/endBreak/endShift) kurallarla çalışmalı
test('uygulama akışı: vardiya aç, mola başlat/bitir, vardiyayı batch ile kapat', async () => {
  const db = as('g1');
  await env.withSecurityRulesDisabled(async (ctx) => {
    await updateDoc(doc(ctx.firestore(), 'shifts', 's1'), { durum: 'kapali' });
  });
  const ref = await assertSucceeds(addDoc(collection(db, 'shifts'), {
    branchId: 'b1', garsonUid: 'g1', garsonAd: 'G', startAt: serverTimestamp(), baslangic: serverTimestamp(),
    endAt: null, bitis: null, durum: 'acik', molada: false, molaBaslangic: null,
  }));
  await assertSucceeds(updateDoc(ref, { molada: true, molaBaslangic: serverTimestamp() }));
  const mola = await assertSucceeds(addDoc(collection(ref, 'molalar'), {
    startAt: serverTimestamp(), baslangic: serverTimestamp(), endAt: null, bitis: null, sure: null, 'süre': null,
  }));
  // Garson başka garsonun vardiyasına mola ekleyemez
  await assertFails(addDoc(collection(db, 'shifts', 's2', 'molalar'), {
    startAt: serverTimestamp(), baslangic: serverTimestamp(), endAt: null, bitis: null,
  }));
  // Mola başlangıç saati değiştirilemez
  await assertFails(updateDoc(mola, { baslangic: Timestamp.fromMillis(0) }));
  const b = writeBatch(db);
  b.update(mola, { bitis: serverTimestamp(), endAt: serverTimestamp(), sure: '5 dakika', 'süre': '5 dakika' });
  b.update(ref, { bitis: serverTimestamp(), endAt: serverTimestamp(), durum: 'kapali', molada: false, molaBaslangic: null });
  await assertSucceeds(b.commit());
  // Kapanmış vardiyanın molası artık güncellenemez
  await assertFails(updateDoc(mola, { sure: 'x' }));
  // Garson vardiya oluştururken saat uyduramaz
  await assertFails(addDoc(collection(db, 'shifts'), {
    branchId: 'b1', garsonUid: 'g1', startAt: Timestamp.fromMillis(0), baslangic: Timestamp.fromMillis(0),
    endAt: null, bitis: null, durum: 'acik', molada: false,
  }));
});

// Çağrılar: Android'in approveCall / cancelCall yükleri ve WP durumları
test('calls: Android onay/iptal bekliyor durumundan çalışır; teslim/ödeme ve WP durumları istemciye kapalı', async () => {
  await env.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await setDoc(doc(db, 'calls', 'c1'), { branchId: 'b1', masaNo: '1', tip: 'garson', durum: 'bekliyor' });
    await setDoc(doc(db, 'calls', 'c2'), { branchId: 'b1', masaNo: '2', tip: 'siparis', durum: 'bekliyor' });
    await setDoc(doc(db, 'calls', 'c3'), { branchId: 'b1', masaNo: '3', tip: 'siparis', durum: 'hazirlaniyor', onaylayanUid: 17 });
    await setDoc(doc(db, 'calls', 'c4'), { branchId: 'b1', masaNo: '4', tip: 'hesap', durum: 'onaylandi' });
  });
  const db = as('g1');
  // AppViewModel.approveCall
  await assertSucceeds(updateDoc(doc(db, 'calls', 'c1'), {
    durum: 'onaylandi', onaylayanUid: 'g1', onaylayanAd: 'G', onaylandiAt: serverTimestamp(),
  }));
  // AppViewModel.cancelCall
  await assertSucceeds(updateDoc(doc(db, 'calls', 'c2'), {
    durum: 'iptal', iptalNedeni: 'x', iptalEdenAd: 'G', iptalAt: serverTimestamp(),
  }));
  // WP'nin işlediği sipariş: garson onaylayamaz / iptal edemez
  await assertFails(updateDoc(doc(db, 'calls', 'c3'), {
    durum: 'onaylandi', onaylayanUid: 'g1', onaylayanAd: 'G', onaylandiAt: serverTimestamp(),
  }));
  await assertFails(updateDoc(doc(db, 'calls', 'c3'), {
    durum: 'iptal', iptalNedeni: 'x', iptalEdenAd: 'G', iptalAt: serverTimestamp(),
  }));
  // Kaldırılan dallar: teslim/ödeme alanları ve WP durumları istemciden yazılamaz
  await assertFails(updateDoc(doc(db, 'calls', 'c3'), { teslimDurumu: 'teslim', teslimAt: serverTimestamp() }));
  await assertFails(updateDoc(doc(db, 'calls', 'c4'), { odemeYontemi: 'nakit', odemeAt: serverTimestamp() }));
  await assertFails(updateDoc(doc(db, 'calls', 'c3'), { durum: 'serviste' }));
  // Onay saati istemciden uydurulamaz
  await env.withSecurityRulesDisabled(async (ctx) => {
    await setDoc(doc(ctx.firestore(), 'calls', 'c5'), { branchId: 'b1', tip: 'garson', durum: 'bekliyor' });
  });
  await assertFails(updateDoc(doc(db, 'calls', 'c5'), {
    durum: 'onaylandi', onaylayanUid: 'g1', onaylayanAd: 'G', onaylandiAt: Timestamp.fromMillis(0),
  }));
});

test('config: aktif personel okur, yalnızca admin yazar', async () => {
  await env.withSecurityRulesDisabled(async (ctx) => {
    await setDoc(doc(ctx.firestore(), 'config', 'app'), { adminSiteUrl: 'https://yonetim.qrmenuofficial.com' });
    await setDoc(doc(ctx.firestore(), 'users', 'pasif'), { rol: 'garson', branchId: 'b1', aktif: false });
  });
  const c = (uid) => doc(env.authenticatedContext(uid).firestore(), 'config', 'app');
  await assertSucceeds(getDoc(c('g1')));
  await assertSucceeds(getDoc(c('m1')));
  await assertSucceeds(getDoc(c('admin')));
  await assertFails(getDoc(c('pasif')));
  await assertFails(getDoc(doc(env.unauthenticatedContext().firestore(), 'config', 'app')));
  await assertFails(setDoc(c('m1'), { adminSiteUrl: 'https://kotu.example' }));
  await assertFails(setDoc(c('g1'), { adminSiteUrl: 'https://kotu.example' }));
  await assertSucceeds(setDoc(c('admin'), { adminSiteUrl: 'https://yonetim.qrmenuofficial.com' }));
});

// F8: fcmToken — girişte yazım, onNewToken güncellemesi, çıkışta "" (gerçek kurallar ve taslak).
test('F8 fcmToken: kişi kendi token\'ını yazar ve boşaltır; başkasınınkini yazamaz; rol ile birlikte yazamaz', async () => {
  await assertSucceeds(updateDoc(doc(as('g1'), 'users', 'g1'), { fcmToken: 'tok-yeni' }));
  await assertSucceeds(updateDoc(doc(as('g1'), 'users', 'g1'), { fcmToken: '' }));
  await assertFails(updateDoc(doc(as('g1'), 'users', 'g2'), { fcmToken: 'x' }));
  await assertFails(updateDoc(doc(as('g1'), 'users', 'g1'), { fcmToken: 'x', rol: 'mudur' }));
  await assertFails(updateDoc(doc(as('g1'), 'users', 'g1'), { fcmToken: 'x', branchId: 'b2' }));
  await assertFails(updateDoc(doc(env.unauthenticatedContext().firestore(), 'users', 'g1'), { fcmToken: '' }));
});
