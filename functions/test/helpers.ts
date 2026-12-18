import assert from "node:assert/strict";
import { initializeApp, getApps } from "firebase-admin/app";

export const PROJECT = "demo-qrservis";
export const fsHost = process.env.FIRESTORE_EMULATOR_HOST;
export const authHost = process.env.FIREBASE_AUTH_EMULATOR_HOST;

export function initEmulatorApp() {
  assert.ok(fsHost && authHost, "Emülatör ortam değişkenleri yok: npm test ile çalıştırın (canlıya bağlanmaz).");
  if (!getApps().length) initializeApp({ projectId: PROJECT });
}

export async function clearEmulators() {
  await fetch(`http://${fsHost}/emulator/v1/projects/${PROJECT}/databases/(default)/documents`, { method: "DELETE" });
  await fetch(`http://${authHost}/emulator/v1/projects/${PROJECT}/accounts`, { method: "DELETE" });
}

export async function rejects(p: Promise<unknown>, code: string, msg?: RegExp) {
  await assert.rejects(p, (e: { code?: string; message?: string }) => {
    assert.equal(e.code, code, `beklenen ${code}, gelen ${e.code}: ${e.message}`);
    if (msg) assert.match(e.message ?? "", msg);
    return true;
  });
}
