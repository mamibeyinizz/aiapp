// Yeni çağrı sorgularının (canlı 24 saat, sayfalı geçmiş, analiz count()) eski
// istemci tarafı filtrelemeyle aynı sonucu verdiğini doğrular. Kurallar AÇIK (garson g1 olarak).
import { readFileSync } from 'node:fs';
import { test, before, after, beforeEach } from 'node:test';
import assert from 'node:assert/strict';
import { initializeTestEnvironment } from '@firebase/rules-unit-testing';
import {
  doc, setDoc, collection, query, where, getDocs, orderBy, limit, startAfter,
  getCountFromServer, Timestamp, writeBatch,
} from 'firebase/firestore';

let env;
const NOW = Date.UTC(2026, 11, 15, 12);
const H = 3600 * 1000;
const HANDLED = ['onaylandi', 'hazirlaniyor', 'serviste', 'tamamlandi', 'iptal'];
const DURUMLAR = ['bekliyor', ...HANDLED];
const TIPLER = ['garson', 'hesap', 'siparis'];

before(async () => {
  env = await initializeTestEnvironment({
    projectId: 'demo-qrservis',
    firestore: { rules: readFileSync(new URL(process.env.RULES_FILE ?? '../firestore.rules', import.meta.url), 'utf8') },
  });
});
after(async () => { await env.cleanup(); });

// n çağrı: deterministik dağılım, 10 gün geriye yayılmış; b2 gürültü; 1 tanesi createdAt'siz.
async function seed(n) {
  await env.clearFirestore();
  const all = [];
  await env.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await setDoc(doc(db, 'users', 'g1'), { rol: 'garson', branchId: 'b1' });
    let batch = writeBatch(db); let k = 0;
    for (let i = 0; i < n; i++) {
      const c = {
        branchId: i % 7 === 0 ? 'b2' : 'b1',
        tip: TIPLER[i % 3], durum: DURUMLAR[i % 6], masaNo: String(i % 9),
        createdAt: Timestamp.fromMillis(NOW - Math.floor((i * 37 % 240) * H) - i * 1000),
      };
      if (i === 5) delete c.createdAt;
      all.push({ id: 'c' + i, ...c });
      batch.set(doc(db, 'calls', 'c' + i), c);
      if (++k === 400) { await batch.commit(); batch = writeBatch(db); k = 0; }
    }
    await batch.commit();
  });
  return all;
}
const ms = (c) => c.createdAt ? c.createdAt.toMillis() : null;
const g1db = () => env.authenticatedContext('g1').firestore();

// --- Eski mantık (AppViewModel + AnalyticsTab, take(200) dahil) ---
function oldLiveList(all) {
  return all.filter(c => c.branchId === 'b1')
    .sort((a, b) => (ms(b) ?? Infinity) - (ms(a) ?? Infinity))
    .slice(0, 200);
}
const oldAnalyticsCount = (all, s, e) =>
  oldLiveList(all).filter(c => c.tip === 'siparis' && (ms(c) ?? 0) >= s && (ms(c) ?? 0) <= e).length;
const trueAnalyticsCount = (all, s, e) =>
  all.filter(c => c.branchId === 'b1' && c.tip === 'siparis' && ms(c) !== null && ms(c) >= s && ms(c) <= e).length;

function analyticsQuery(db, s, e) {
  return query(collection(db, 'calls'), where('branchId', '==', 'b1'), where('tip', '==', 'siparis'),
    where('createdAt', '>=', Timestamp.fromMillis(s)), where('createdAt', '<=', Timestamp.fromMillis(e)));
}

async function pagedHistory(db, s, e) {
  const out = []; let last = null;
  for (;;) {
    let q = query(collection(db, 'calls'), where('branchId', '==', 'b1'), where('durum', 'in', HANDLED),
      where('createdAt', '>=', Timestamp.fromMillis(s)), where('createdAt', '<=', Timestamp.fromMillis(e)),
      orderBy('createdAt', 'desc'), limit(50));
    if (last) q = query(q, startAfter(last));
    const snap = await getDocs(q);
    out.push(...snap.docs.map(d => d.id));
    if (snap.size < 50) return out;
    last = snap.docs[snap.docs.length - 1];
  }
}

const RANGES = [
  ['bugün', Date.UTC(2026, 11, 15, 0) - 3 * H, NOW + H],
  ['son 7 gün', NOW - 7 * 24 * H, NOW + H],
  ['özel 3-5 gün önce', NOW - 5 * 24 * H, NOW - 3 * 24 * H],
];

test('≤200 çağrı: analiz count() eski sonuçla birebir aynı', async () => {
  const all = await seed(180);
  for (const [ad, s, e] of RANGES) {
    const db = g1db();
    const cnt = (await getCountFromServer(analyticsQuery(db, s, e))).data().count;
    const docs = (await getDocs(analyticsQuery(db, s, e))).size;
    assert.equal(cnt, oldAnalyticsCount(all, s, e), ad);
    assert.equal(docs, cnt, ad + ' (liste = sayı)');
  }
});

test('>200 çağrı: eski take(200) eksik sayıyordu, yeni sorgu gerçek sayıyı veriyor', async () => {
  const all = await seed(700);
  const [, s, e] = RANGES[1];
  const cnt = (await getCountFromServer(analyticsQuery(g1db(), s, e))).data().count;
  assert.equal(cnt, trueAnalyticsCount(all, s, e));
  assert.ok(oldAnalyticsCount(all, s, e) < cnt, 'eski hesap eksikti');
});

test('geçmiş: 50\'lik sayfalar eksiksiz, tekrarsız, en yeniden eskiye', async () => {
  const all = await seed(700);
  for (const [ad, s, e] of RANGES) {
    const got = await pagedHistory(g1db(), s, e);
    const expected = all.filter(c => c.branchId === 'b1' && HANDLED.includes(c.durum) && ms(c) !== null && ms(c) >= s && ms(c) <= e)
      .sort((a, b) => ms(b) - ms(a)).map(c => c.id);
    assert.equal(new Set(got).size, got.length, ad + ' tekrarsız');
    assert.deepEqual(got, expected, ad);
  }
});

test('canlı: son 24 saat; ≤200 iken bekleyen çağrılar eskisiyle aynı', async () => {
  const all = await seed(180);
  const since = NOW - 24 * H;
  const snap = await getDocs(query(collection(g1db(), 'calls'), where('branchId', '==', 'b1'),
    where('createdAt', '>=', Timestamp.fromMillis(since))));
  const live = new Set(snap.docs.map(d => d.id));
  const oldPending24 = oldLiveList(all).filter(c => c.durum === 'bekliyor' && ms(c) !== null && ms(c) >= since).map(c => c.id);
  for (const id of oldPending24) assert.ok(live.has(id), id);
  assert.ok(!live.has('c5'), 'createdAt\'siz çağrı canlı listeye girmez (bilinen fark)');
});
