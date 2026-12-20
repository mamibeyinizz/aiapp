/**
 * Faz D — işletme kodu ile kullanıcı adı ad alanı (Kotlin karşılığı: app/.../utils/IsletmeKodu.kt).
 * İki uygulama da shared/test-vectors/isletme-kodu.json ile test edilir.
 *
 * E-posta: kodlu şubede `<kullaniciAdi>+<kod>@qrservis.local`, kodsuzda `<kullaniciAdi>@qrservis.local`.
 * "+" ne kullanıcı adı kümesinde ([a-z0-9._-]) ne kod kümesinde ([a-z0-9-]) geçer.
 */
export const ALAN_ADI = "qrservis.local";
export const AYRAC = "+";

const KOD_RE = /^[a-z0-9][a-z0-9-]{1,18}[a-z0-9]$/;

export const AYRILMIS: ReadonlySet<string> = new Set([
  "admin", "test", "qrservis", "root", "system", "destek", "support", "api", "www", "demo",
  "null", "undefined", "yonetim", "panel", "app", "mail", "isletme", "sube",
]);

export type KodHata = "BOS" | "UZUNLUK" | "KARAKTER" | "AYRILMIS";

export const KOD_HATA_MESAJ: Record<KodHata, string> = {
  BOS: "İşletme kodu boş olamaz.",
  UZUNLUK: "İşletme kodu 3-20 karakter olmalı.",
  KARAKTER: "İşletme kodu yalnız küçük harf, rakam ve tire içerebilir; tireyle başlayıp bitemez.",
  AYRILMIS: "Bu işletme kodu ayrılmış; başka bir kod seçin.",
};

export function normalize(raw: unknown): string {
  return typeof raw === "string" ? raw.trim().toLowerCase() : "";
}

/** null = geçerli. Girdi normalize edilmeden denetlenir. */
export function dogrula(kod: string): KodHata | null {
  if (kod.length === 0) return "BOS";
  if (kod.length < 3 || kod.length > 20) return "UZUNLUK";
  if (!KOD_RE.test(kod)) return "KARAKTER";
  if (AYRILMIS.has(kod)) return "AYRILMIS";
  return null;
}

export function gecerli(kod: string): boolean {
  return dogrula(kod) === null;
}

/** Yeni hesap e-postası. Geçersiz kod / ayraç içeren ad → Error (yanlış biçimde hesap açılmaz). */
export function eposta(kullaniciAdi: string, kod: string | null | undefined): string {
  const ad = normalize(kullaniciAdi);
  if (!ad || /[+@\s]/.test(ad)) throw new Error("Geçersiz kullanıcı adı");
  const k = normalize(kod ?? "");
  if (!k) return `${ad}@${ALAN_ADI}`;
  if (!gecerli(k)) throw new Error("Geçersiz işletme kodu");
  return `${ad}${AYRAC}${k}@${ALAN_ADI}`;
}

export function gosterim(kullaniciAdi: string, kod: string | null | undefined): string {
  const k = (kod ?? "").trim();
  return k ? `${kullaniciAdi} @${k}` : kullaniciAdi;
}

export function ayristir(girdi: string): { kullaniciAdi: string; kod: string | null } {
  const s = girdi.replace(/\s+/g, "").toLowerCase();
  const at = s.indexOf("@");
  if (at < 0) return { kullaniciAdi: s, kod: null };
  const sol = s.slice(0, at);
  const sag = s.slice(at + 1);
  if (sag === ALAN_ADI) {
    const p = sol.indexOf(AYRAC);
    return p < 0 ? { kullaniciAdi: sol, kod: null } : { kullaniciAdi: sol.slice(0, p), kod: sol.slice(p + 1) || null };
  }
  return { kullaniciAdi: sol, kod: sag || null };
}
