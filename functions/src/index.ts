import { initializeApp } from "firebase-admin/app";
import { getAuth } from "firebase-admin/auth";
import { getFirestore } from "firebase-admin/firestore";
import { onCall } from "firebase-functions/v2/https";
import { createStaffUserCore, type CreateStaffUserInput } from "./staffUser";

initializeApp();

/**
 * createStaffUser (callable, europe-west1): yalnızca admin ve mudur çağırır.
 * Müdür yalnızca kendi şubesine garson/mutfak/bar/komi; admin müdür de oluşturabilir.
 */
export const createStaffUser = onCall(
  { region: "europe-west1", maxInstances: 5, memory: "256MiB", timeoutSeconds: 30 },
  (request) =>
    createStaffUserCore(
      { auth: getAuth(), db: getFirestore() },
      request.auth?.uid,
      request.data as CreateStaffUserInput | undefined,
    ),
);
