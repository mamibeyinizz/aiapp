// Porsiyon / ekstra (F5c). WP'de porsiyon ve ekstranın kimliği YOK: kimlik = ad (metin), ürün içinde benzersiz.
// Karşılaştırma büyük/küçük harf duyarsız + trim (Türkçe yerel ayarla: "DUBLE" == "duble", "İ" == "i").

export interface MenuOption { id: string; ad: string; fiyatKurus: number }

export const MAX_PORSIYON = 10;
export const MAX_EKSTRA = 30;
export const MAX_OPTION_TEXT = 60;
export const MAX_PRICE = 10_000_000;

export const normKey = (s: string): string => s.trim().toLocaleLowerCase("tr");

/**
 * Menü satırındaki porsiyon/ekstra listesi. undefined/null/[] → undefined (alan yok).
 * Satır: `{id?, ad, fiyatKurus}`; id yoksa ad kullanılır. Hata → metin (ürün atlanır).
 */
export function parseOptions(raw: unknown, max: number, label: string): MenuOption[] | undefined | string {
  if (raw === undefined || raw === null) return undefined;
  if (!Array.isArray(raw)) return `${label} liste olmalı`;
  if (raw.length === 0) return undefined;
  if (raw.length > max) return `${label} en fazla ${max} olmalı`;
  const seen = new Set<string>();
  const out: MenuOption[] = [];
  for (const [i, r] of raw.entries()) {
    const o = (r ?? {}) as Record<string, unknown>;
    const ad = typeof o.ad === "string" ? o.ad.trim() : "";
    if (!ad || ad.length > MAX_OPTION_TEXT) return `${label} ${i + 1}: ad 1-${MAX_OPTION_TEXT} karakter olmalı`;
    const id = o.id === undefined || o.id === null ? ad : typeof o.id === "string" ? o.id.trim() : "";
    if (!id || id.length > MAX_OPTION_TEXT) return `${label} ${i + 1}: id 1-${MAX_OPTION_TEXT} karakter metin olmalı`;
    const f = o.fiyatKurus;
    if (typeof f !== "number" || !Number.isInteger(f) || f < 0 || f > MAX_PRICE) {
      return `${label} ${i + 1}: fiyatKurus 0-${MAX_PRICE} tam sayı olmalı`;
    }
    const k = normKey(id);
    if (seen.has(k)) return `${label}: tekrarlanan id "${id}"`;
    seen.add(k);
    out.push({ id, ad, fiyatKurus: f });
  }
  return out;
}

/** Menü belgesindeki listeyi güvenle okur (bozuk satır → null: ürün eksik tanımlı). */
export function readOptions(v: unknown): MenuOption[] | null {
  if (v === undefined || v === null) return [];
  if (!Array.isArray(v)) return null;
  const out: MenuOption[] = [];
  for (const r of v) {
    const o = (r ?? {}) as Record<string, unknown>;
    if (typeof o.id !== "string" || typeof o.ad !== "string" || !Number.isInteger(o.fiyatKurus) || (o.fiyatKurus as number) < 0) return null;
    out.push({ id: o.id, ad: o.ad, fiyatKurus: o.fiyatKurus as number });
  }
  return out;
}

export const findOption = (list: MenuOption[], id: string): MenuOption | undefined => {
  const k = normKey(id);
  return list.find((o) => normKey(o.id) === k);
};

/** Etkin tükendi: uygulamadaki anahtar (tukendi) VEYA WP'nin kendi tükendisi (wpTukendi). */
export const effectiveSoldOut = (m: Record<string, unknown> | undefined): boolean =>
  m?.tukendi === true || m?.wpTukendi === true;
