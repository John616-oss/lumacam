const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_lumacam_1";
const BOB_UID = "bob_lumacam_2";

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
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

function validProfilePayload(uid, ts) {
  return {
    userId: uid,
    displayName: "Amalda",
    email: "amalda@example.com",
    autoBackupEnabled: true,
    preferredExportFormat: "JPEG",
    preferredLmcProfile: "Leica Natural",
    backupCount: 0,
    createdAt: ts,
    updatedAt: ts,
  };
}

function validBackupPayload(uid, ts) {
  return {
    userId: uid,
    title: "IMG_20261210_013000.jpg",
    mediaType: "PHOTO",
    captureMode: "NIGHT_SIGHT",
    filterName: "Leica Chrome",
    resolutionLabel: "4000x3000",
    fileSizeBytes: 4250120,
    hasRawDng: true,
    aiEnhanced: true,
    aiSummary: "Balanced shadow recovery and warm skin tones.",
    cameraTelemetry: "ISO 320 • 1/15s • Night Sight",
    previewBase64: "ZmFrZV9wcmV2aWV3",
    localUri: "content://media/external/images/media/101",
    createdAt: ts,
    updatedAt: ts,
  };
}

test("Unauthenticated user cannot read or write profiles or backups", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const ts = new Date(Date.now() - 1000);
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).set(validProfilePayload(ALICE_UID, ts)));
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("backups").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("backups").doc("b1").set(validBackupPayload(ALICE_UID, ts))
  );
});

test("Authenticated owner can create, read, update, list, and delete backups", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set(validProfilePayload(ALICE_UID, created))
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      backupCount: 1,
      autoBackupEnabled: false,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("backups").doc("backup_1").set(validBackupPayload(ALICE_UID, created))
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("backups").get()
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("backups").doc("backup_1").update({
      aiEnhanced: true,
      aiSummary: "Refined contrast and noise reduction",
      filterName: "Cine Teal",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("backups").doc("backup_1").delete()
  );
});

test("Cross-user isolation: Bob cannot read or mutate Alice profile or backups", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("backups").doc("backup_alice").set(validBackupPayload(ALICE_UID, created))
  );

  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("backups").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("backups").doc("backup_alice").get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("backups").doc("backup_alice").update({
      title: "Hijacked",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("backups").doc("backup_alice").delete());
});

test("Rejects @DocumentId id field, ghost fields, future timestamps, and immutable field mutation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 5000);

  // Reject extra id field
  const withId = { ...validBackupPayload(ALICE_UID, created), id: "backup_bad" };
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("backups").doc("backup_bad").set(withId)
  );

  // Reject ghost field
  const withGhost = { ...validBackupPayload(ALICE_UID, created), isAdmin: true };
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("backups").doc("backup_ghost").set(withGhost)
  );

  // Reject future timestamp
  const futureTs = new Date(Date.now() + 120000);
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("backups").doc("backup_future").set(validBackupPayload(ALICE_UID, futureTs))
  );

  // Create valid doc then reject immutable createdAt update
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("backups").doc("backup_valid").set(validBackupPayload(ALICE_UID, created))
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("backups").doc("backup_valid").update({
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});
