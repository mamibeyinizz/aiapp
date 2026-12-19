// Masa senkronu (F5d). WP masa kimliği = slug ("bahce-6", "masa-2", "31"); belge kimliği `${branchId}__${slug}`.

export const TABLE_SLUG_RE = /^[a-z0-9-]{1,64}$/;
export const MAX_TABLES = 300;
export const MAX_TABLE_AD = 60;
/** Belge kaynağı: WP senkronunun yazdığı masalar. Elle eklenenlerde alan yoktur ve senkron onlara dokunmaz. */
export const TABLE_SOURCE_WP = "wp";

export interface TableRow { slug: string; ad: string }

export const tableDocId = (branchId: string, slug: string): string => `${branchId}__${slug}`;

/**
 * `masalar` gövde alanı. Dönüş: geçerli satırlar + atlananlar (geçersiz slug/ad, tekrar).
 * Atlanan satır listede yok sayılır (tam eşitlemede o masa pasifleşir) — ürünlerdeki kuralla aynı.
 */
export function parseTables(raw: unknown[]): { rows: Map<string, TableRow>; atlanan: Array<{ sira: number; slug: string; neden: string }> } {
  const rows = new Map<string, TableRow>();
  const atlanan: Array<{ sira: number; slug: string; neden: string }> = [];
  raw.forEach((r, i) => {
    const o = (r ?? {}) as Record<string, unknown>;
    const slug = typeof o.slug === "string" ? o.slug : "";
    if (!TABLE_SLUG_RE.test(slug)) {
      atlanan.push({ sira: i, slug: String(o.slug ?? ""), neden: "slug geçersiz (a-z, 0-9, tire; 1-64 karakter)" });
      return;
    }
    let ad = slug;
    if (o.ad !== undefined && o.ad !== null) {
      if (typeof o.ad !== "string") { atlanan.push({ sira: i, slug, neden: "ad metin olmalı" }); return; }
      const t = o.ad.trim();
      if (t.length > MAX_TABLE_AD) { atlanan.push({ sira: i, slug, neden: `ad en fazla ${MAX_TABLE_AD} karakter` }); return; }
      if (t) ad = t;
    }
    if (rows.has(slug)) { atlanan.push({ sira: i, slug, neden: "tekrarlanan slug" }); return; }
    rows.set(slug, { slug, ad });
  });
  return { rows, atlanan };
}

/** `aktif` alanı olmayan (elle eklenmiş) masa aktiftir. */
export const isTableActive = (d: Record<string, unknown> | undefined): boolean => d?.aktif !== false;

/** Gösterim adı: ad → masaNo (metin/sayı) → belge kimliği. */
export function tableDisplayName(d: Record<string, unknown> | undefined, fallbackId: string): string {
  const ad = typeof d?.ad === "string" ? d.ad.trim() : "";
  if (ad) return ad;
  const no = d?.masaNo;
  if (typeof no === "string" && no.trim()) return no.trim();
  if (typeof no === "number") return String(no);
  return fallbackId;
}
