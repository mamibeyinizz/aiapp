// "Hesabımı Sil" kuralı (users delete: kendi belgesi ve rolü admin değil). Yalnız EMÜLATÖRDE çalışır (proje: demo-qrservis).
// Her zaman yayındaki kural dosyasını okur; RULES_FILE bu dosyayı etkilemez.
import { readFileSync } from 'node:fs';
import { test, before, after, beforeEach } from 'node:test';
import { initializeTestEnvironment, assertFails, assertSucceeds } from '@firebase/rules-unit-testing';
import { doc, getDoc, setDoc, deleteDoc, runTransaction } from 'firebase/firestore';

let env;

before(async () => {
  env = await initializeTestEnvironment({
    projectId: 'demo-qrservis',
    firestore: { rules: readFileSync(new URL('../firestore.rules', import.meta.url), 'utf8') },
  });
});
after(async () => { await env.cleanup(); });

const kullanicilar = {
  admin: { rol: 'admin', branchId: '' },
  admin2: { rol: 'admin', branchId: '' },
  m1: { rol: 'mudur', branchId: 'b1' },
  m1b: { rol: 'mudur', branchId: 'b1' },
  g1: { rol: 'garson', branchId: 'b1' },
  g1b: { rol: 'garson', branchId: 'b1' },
  g2: { rol: 'garson', branchId: 'b2' },
  mutfak: { rol: 'mutfak', branchId: 'b1' },
  bar: { rol: 'bar', branchId: 'b1' },
  komi: { rol: 'komi', branchId: 'b1' },
  pasif: { rol: 'garson', branchId: 'b1', aktif: false },
  rolsuz: { ad: 'Eski kayıt' },
};

beforeEach(async () => {
  await env.clearFirestore();
  await env.withSecurityRulesDisabled(async (ctx) => {
    for (const [uid, u] of Object.entries(kullanicilar)) await setDoc(doc(ctx.firestore(), 'users', uid), u);
  });
});

const as = (uid) => env.authenticatedContext(uid).firestore();
const sil = (kim, kimi) => deleteDoc(doc(as(kim), 'users', kimi));
const varMi = async (uid) => {
  let sonuc;
  await env.withSecurityRulesDisabled(async (ctx) => { sonuc = (await getDoc(doc(ctx.firestore(), 'users', uid))).exists(); });
  return sonuc;
};

test('garson, müdür, mutfak, bar, komi kendi belgesini siler', async () => {
  for (const uid of ['g1', 'm1', 'mutfak', 'bar', 'komi']) await assertSucceeds(sil(uid, uid));
});

test('pasif ve rolü yazılmamış kullanıcı da kendi belgesini siler', async () => {
  for (const uid of ['pasif', 'rolsuz']) await assertSucceeds(sil(uid, uid));
});

test('personel başkasını silemez', async () => {
  for (const kim of ['g1', 'mutfak', 'bar', 'komi', 'pasif']) {
    for (const kimi of ['g1b', 'g2', 'm1', 'admin']) await assertFails(sil(kim, kimi));
  }
});

test('müdürün başkasını silme yetkisi değişmedi: yalnız kendi şubesinin personeli', async () => {
  for (const kimi of ['g2', 'm1b', 'admin']) await assertFails(sil('m1', kimi));
  await assertSucceeds(sil('m1', 'g1'));
});

test('girişsiz istek silemez', async () => {
  await assertFails(deleteDoc(doc(env.unauthenticatedContext().firestore(), 'users', 'g1')));
});

test('belgesi silinen kişi kaydını geri yazamaz ve başkasını okuyamaz; kendi boş kaydını okur', async () => {
  await assertSucceeds(sil('g1', 'g1'));
  const db = as('g1');
  await assertFails(setDoc(doc(db, 'users', 'g1'), { rol: 'garson', branchId: 'b1' }));
  await assertFails(setDoc(doc(db, 'users', 'g1'), { rol: 'admin', branchId: '' }));
  await assertFails(getDoc(doc(db, 'users', 'g1b')));
  // Uygulamanın "Yeniden dene" adımı belgenin gittiğini böyle anlar.
  const d = await assertSucceeds(getDoc(doc(db, 'users', 'g1')));
  if (d.exists()) throw new Error('belge duruyor');
});

test('uygulamanın yolu: işlem içinde oku, varsa sil; ikinci kez çalışınca hata vermez', async () => {
  const db = as('g1');
  const adim = () => runTransaction(db, async (t) => {
    const r = doc(db, 'users', 'g1');
    if ((await t.get(r)).exists()) t.delete(r);
  });
  await assertSucceeds(adim());
  if (await varMi('g1')) throw new Error('belge duruyor');
  await assertSucceeds(adim());
});

// Mevcut isAdmin() izni kuralda durduğu için admin kendini de silebilir; engel yalnız uygulamadadır (ios/PLAN.md, Faz 5).
test('admin: mevcut izin sürüyor, kural kendini silmesini engellemez', async () => {
  await assertSucceeds(sil('admin', 'g1'));
  await assertSucceeds(sil('admin2', 'admin2'));
});
