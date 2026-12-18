import { initializeApp } from "firebase-admin/app";
import { getAuth } from "firebase-admin/auth";
import { getFirestore } from "firebase-admin/firestore";
import { onCall } from "firebase-functions/v2/https";
import { createStaffUserCore, type CreateStaffUserInput } from "./staffUser";
import { updateStaffPasswordCore, type UpdateStaffPasswordInput } from "./staffPassword";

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

/**
 * updateStaffPassword (callable, europe-west1): admin herkesin, müdür yalnızca kendi şubesindeki
 * saha rollerinin şifresini değiştirir; kendi şifresini değil.
 */
export const updateStaffPassword = onCall(
  { region: "europe-west1", maxInstances: 5, memory: "256MiB", timeoutSeconds: 30 },
  (request) =>
    updateStaffPasswordCore(
      { auth: getAuth(), db: getFirestore() },
      request.auth?.uid,
      request.data as UpdateStaffPasswordInput | undefined,
    ),
);
