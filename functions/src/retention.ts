/**
 * KVKK — saklama süreleri (TEK yapılandırma). İki uygulama yolu:
 *  - "ttl": sunucu yazımında `expireAt` alanı konur; Firestore TTL politikası (README) belgeyi siler.
 *    Süpürücü ayrıca `zamanAlani` eskiyse siler (TTL politikası yokken / expireAt'siz eski veya WP yazımı belgeler için yedek).
 *  - "supurme": istemci (Android) yazdığı için expireAt güvenilmez → yalnız zamanlanmış süpürücü.
 * Süpürücü: sayfalı (400), çalışma süresi bütçeli, kaldığı koleksiyondan devam (sistem/saklamaSupurme.sira).
 */
import { FieldValue, Timestamp, type Firestore, type QueryDocumentSnapshot } from "firebase-admin/firestore";

export const GUN_MS = 24 * 60 * 60 * 1000;
export const TEMIZLIK_BATCH = 400;
export const EXPIRE_ALANI = "expireAt";

export interface Politika {
  koleksiyon: string;
  gun: number;
  yontem: "ttl" | "supurme";
  /** Süpürücünün yaşı ölçtüğü alan (Timestamp). */
  zamanAlani: string;
  /** Silinirken birlikte silinecek alt koleksiyonlar. */
  altKoleksiyonlar?: string[];
  not?: string;
}

export const POLITIKALAR: Politika[] = [
  { koleksiyon: "calls", gun: 90, yontem: "ttl", zamanAlani: "createdAt" },
  { koleksiyon: "orders", gun: 365, yontem: "ttl", zamanAlani: "createdAt", not: "Muhasebe: VUK 213 md. 253 defter/belge 5 yıl; asıl kayıt işletmenin POS/e-Arşiv'inde olmalı." },
  { koleksiyon: "tickets", gun: 365, yontem: "ttl", zamanAlani: "createdAt" },
  { koleksiyon: "table_closes", gun: 365, yontem: "supurme", zamanAlani: "kapandiAt", not: "Listede yoktu; hesap kapanışı siparişle aynı süre." },
  { koleksiyon: "shifts", gun: 730, yontem: "supurme", zamanAlani: "baslangic", altKoleksiyonlar: ["molalar", "breaks"] },
  { koleksiyon: "kullaniciOlaylari", gun: 730, yontem: "ttl", zamanAlani: "zaman" },
  { koleksiyon: "siteAnahtarOlaylari", gun: 730, yontem: "ttl", zamanAlani: "zaman" },
  { koleksiyon: "pairings", gun: 1, yontem: "ttl", zamanAlani: "expiresAt", not: "Süre dolumu (15 dk) veya kullanım + 1 gün." },
  { koleksiyon: "call_dedup", gun: 1, yontem: "ttl", zamanAlani: "createdAt" },
  { koleksiyon: "rate_limits", gun: 1, yontem: "ttl", zamanAlani: "pencereBaslangic" },
  { koleksiyon: "announcements", gun: 365, yontem: "supurme", zamanAlani: "createdAt", altKoleksiyonlar: ["reads"], not: "İstemci yazar." },
  { koleksiyon: "audit_logs", gun: 730, yontem: "supurme", zamanAlani: "createdAt", not: "İstemci + sunucu yazar; tek yol süpürme." },
  { koleksiyon: "daily_tasks", gun: 365, yontem: "supurme", zamanAlani: "createdAt", not: "Uygulamada yazım yok (kuralda var); eski belgeler için." },
  { koleksiyon: "silmeKayitlari", gun: 5 * 365, yontem: "ttl", zamanAlani: "bitis" },
];

export function politika(koleksiyon: string): Politika {
  const p = POLITIKALAR.find((x) => x.koleksiyon === koleksiyon);
  if (!p) throw new Error(`Saklama politikası yok: ${koleksiyon}`);
  return p;
}

/** Yazım anında konacak `expireAt` (başlangıç = olay anı, ms). */
export function expireAt(koleksiyon: string, baslangicMs: number): Timestamp {
  return Timestamp.fromMillis(baslangicMs + politika(koleksiyon).gun * GUN_MS);
}

/** README'de listelenen TTL alanları (deploy edilmez). */
export const TTL_ALANLARI = POLITIKALAR.filter((p) => p.yontem === "ttl").map((p) => `${p.koleksiyon}.${EXPIRE_ALANI}`);

export interface SupurmeSonucu { silinen: Record<string, number>; bitti: boolean; sira: number }

/**
 * Süpürücü. Her koleksiyon için `zamanAlani < şimdi - gün` en eski önce, 400'lük sayfalar. [butceMs] dolarsa durur,
 * sırayı sistem/saklamaSupurme belgesine yazar; sonraki çalışma oradan devam eder. Belge silmek idempotent.
 */
export async function saklamaSupur(db: Firestore, nowMs: number, butceMs = 90_000, saat: () => number = Date.now): Promise<SupurmeSonucu> {
  const t0 = saat();
  const durumRef = db.collection("sistem").doc("saklamaSupurme");
  const bas = Number((await durumRef.get()).get("sira") ?? 0) % POLITIKALAR.length;
  const silinen: Record<string, number> = {};
  for (let i = 0; i < POLITIKALAR.length; i++) {
    const idx = (bas + i) % POLITIKALAR.length;
    const p = POLITIKALAR[idx];
    const sinir = Timestamp.fromMillis(nowMs - p.gun * GUN_MS);
    for (;;) {
      if (saat() - t0 > butceMs) {
        await durumRef.set({ sira: idx, guncellenme: FieldValue.serverTimestamp(), sonSilinen: silinen });
        return { silinen, bitti: false, sira: idx };
      }
      const q = await db.collection(p.koleksiyon).where(p.zamanAlani, "<", sinir).orderBy(p.zamanAlani).limit(TEMIZLIK_BATCH).get();
      if (q.empty) break;
      silinen[p.koleksiyon] = (silinen[p.koleksiyon] ?? 0) + await belgeleriSil(db, q.docs, p.altKoleksiyonlar);
      if (q.size < TEMIZLIK_BATCH) break;
    }
  }
  await durumRef.set({ sira: 0, guncellenme: FieldValue.serverTimestamp(), sonSilinen: silinen });
  return { silinen, bitti: true, sira: 0 };
}

/** Belgeleri (ve verilen alt koleksiyonlarını) ≤400'lük batch'lerle siler; silinen ÜST belge sayısını döner. */
export async function belgeleriSil(db: Firestore, docs: QueryDocumentSnapshot[], altKoleksiyonlar: string[] = []): Promise<number> {
  let batch = db.batch();
  let n = 0;
  const flush = async () => { if (n > 0) { await batch.commit(); batch = db.batch(); n = 0; } };
  for (const d of docs) {
    for (const alt of altKoleksiyonlar) {
      for (const a of (await d.ref.collection(alt).get()).docs) {
        batch.delete(a.ref);
        if (++n >= TEMIZLIK_BATCH) await flush();
      }
    }
    batch.delete(d.ref);
    if (++n >= TEMIZLIK_BATCH) await flush();
  }
  await flush();
  return docs.length;
}
