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
