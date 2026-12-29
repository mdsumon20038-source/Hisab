const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_owner_123";
const BOB_UID = "bob_other_456";
const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  if (testEnv) await testEnv.clearFirestore();
});

test("Unauthenticated user cannot read or write pharmacy profile or backups", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauth.collection("users").doc(ALICE_UID).get());
  await assertFails(unauth.collection("users").doc(ALICE_UID).collection("backups").get());
  await assertFails(
    unauth.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      pharmacyName: "Hacker Pharmacy",
      ownerName: "Mallory",
      currency: "BDT",
      language: "bn",
      setupDone: true,
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Owner can create and update shop profile; cross-user access denied", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 5000);

  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      pharmacyName: "Bismillah Pharmacy",
      ownerName: "Sabbir",
      address: "Dhaka",
      mobile: "01700000000",
      email: "owner@example.com",
      currency: "BDT",
      language: "bn",
      openingDate: "2026-12-27",
      setupDone: true,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).update({
      pharmacyName: "Bismillah Model Pharmacy",
      language: "en",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject ghost field
  await assertFails(
    alice.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject cross-user read and write
  await assertFails(bob.collection("users").doc(ALICE_UID).get());
  await assertFails(bob.collection("users").doc(ALICE_UID).update({ pharmacyName: "Hijack" }));
});

test("Owner can create and list backups; future timestamps & cross-user writes fail", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();

  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("backups").doc("bk_1").set({
      userId: ALICE_UID,
      label: "Manual Backup",
      itemCount: 42,
      medicineCount: 15,
      invoiceCount: 10,
      sizeBytes: 2048,
      payloadJson: "{\"version\":1}",
      createdAt: new Date(Date.now() - 1000),
    })
  );

  await assertSucceeds(alice.collection("users").doc(ALICE_UID).collection("backups").get());
  await assertFails(bob.collection("users").doc(ALICE_UID).collection("backups").get());
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("backups").doc("bk_future").set({
      userId: ALICE_UID,
      label: "Tampered",
      itemCount: 1,
      medicineCount: 1,
      invoiceCount: 0,
      sizeBytes: 12,
      payloadJson: "{}",
      createdAt: new Date(Date.now() + 60000),
    })
  );
});
