// siteKey türetimi: sunucu (TS) ile scripts/derive-site-key (mjs) aynı çıktıyı verir; betik dosya yazmaz.
import { test } from "node:test";
import assert from "node:assert/strict";
import { spawnSync } from "node:child_process";
import { mkdtempSync, readdirSync } from "node:fs";
import { tmpdir } from "node:os";
import { join, resolve } from "node:path";
import { deriveSiteKey, MENU_KEY_PREFIX, QR_KEY_PREFIX } from "../src/siteKey";

const SCRIPT = resolve(__dirname, "../../../scripts/derive-site-key/derive-site-key.mjs");
const run = (args: string[], env: Record<string, string>, cwd?: string) =>
  spawnSync("node", [SCRIPT, ...args], { env: { PATH: process.env.PATH ?? "", ...env }, encoding: "utf8", cwd });

test("farklı şube / farklı önek / farklı ana sır → farklı anahtar; aynı girdi → aynı", () => {
  const a = deriveSiteKey("m", QR_KEY_PREFIX, "b1");
  assert.match(a, /^[0-9a-f]{64}$/);
  assert.equal(a, deriveSiteKey("m", QR_KEY_PREFIX, "b1"));
  assert.notEqual(a, deriveSiteKey("m", QR_KEY_PREFIX, "b2"));
  assert.notEqual(a, deriveSiteKey("m", MENU_KEY_PREFIX, "b1"));
  assert.notEqual(a, deriveSiteKey("x", QR_KEY_PREFIX, "b1"));
});

test("betik: sunucuyla aynı çıktı; sır yalnızca ortam değişkeninden; dosya yazmaz", () => {
  const dir = mkdtempSync(join(tmpdir(), "dsk-"));
  const q = run(["qr", "b1"], { QR_ORDER_SECRET: "ana" }, dir);
  assert.equal(q.status, 0);
  assert.equal(q.stdout.trim(), deriveSiteKey("ana", QR_KEY_PREFIX, "b1"));
  const m = run(["menu", "b1"], { MENU_SYNC_SECRET: "ana" }, dir);
  assert.equal(m.stdout.trim(), deriveSiteKey("ana", MENU_KEY_PREFIX, "b1"));
  assert.deepEqual(readdirSync(dir), [], "çalışma dizinine dosya yazılmamalı");
  // sır yok → hata, çıktıda anahtar yok
  const none = run(["qr", "b1"], {}, dir);
  assert.equal(none.status, 2);
  assert.equal(none.stdout, "");
  // sır argüman olarak kabul edilmez (fazladan argüman = kullanım hatası)
  const arg = run(["qr", "b1", "ana"], { QR_ORDER_SECRET: "ana" }, dir);
  assert.equal(arg.status, 1);
  assert.equal(arg.stdout, "");
  assert.equal(run(["qr", "b/1"], { QR_ORDER_SECRET: "ana" }, dir).status, 1);
});

test("betik --epoch: sunucuyla aynı çıktı; epoch 0 = eski anahtar; geçersiz epoch / ikinci bayrak → kullanım hatası", () => {
  const dir = mkdtempSync(join(tmpdir(), "dsk-"));
  const e0 = run(["qr", "b1", "--epoch=0"], { QR_ORDER_SECRET: "ana" }, dir);
  assert.equal(e0.stdout.trim(), deriveSiteKey("ana", QR_KEY_PREFIX, "b1"));
  const e1 = run(["qr", "b1", "--epoch=1"], { QR_ORDER_SECRET: "ana" }, dir);
  assert.equal(e1.status, 0);
  assert.equal(e1.stdout.trim(), deriveSiteKey("ana", QR_KEY_PREFIX, "b1", 1));
  assert.notEqual(e1.stdout.trim(), e0.stdout.trim());
  const m3 = run(["menu", "b1", "--epoch=3"], { MENU_SYNC_SECRET: "ana" }, dir);
  assert.equal(m3.stdout.trim(), deriveSiteKey("ana", MENU_KEY_PREFIX, "b1", 3));
  for (const bad of [["qr", "b1", "--epoch=-1"], ["qr", "b1", "--epoch=x"], ["qr", "b1", "--epoch=01"], ["qr", "b1", "--epoch=1", "--epoch=2"], ["qr", "b1", "--sir=ana"]]) {
    const r = run(bad, { QR_ORDER_SECRET: "ana" }, dir);
    assert.equal(r.status, 1, bad.join(" "));
    assert.equal(r.stdout, "");
  }
  assert.deepEqual(readdirSync(dir), []);
});
