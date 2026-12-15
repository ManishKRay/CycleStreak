const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_user_001";
const BOB_UID = "bob_user_002";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validPlanPayload(uid) {
  const now = new Date(Date.now() - 2000);
  return {
    userId: uid,
    name: "500 INR Bankroll",
    currencySymbol: "₹",
    startingBalance: 500.0,
    dailyTargetPct: 3.0,
    playBalancePct: 6.0,
    cycleDays: 7,
    totalDays: 365,
    createdAt: now,
    updatedAt: now,
  };
}

function validDayEntryPayload(uid, dayNumber, outcome = "WIN", note) {
  const now = new Date(Date.now() - 2000);
  const payload = {
    userId: uid,
    dayNumber,
    outcome,
    createdAt: now,
    updatedAt: now,
  };
  if (note !== undefined) {
    payload.note = note;
  }
  return payload;
}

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

test("Unauthenticated user: denied all reads and writes on plans and dayEntries", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("plans").doc("default").get()
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("plans").doc("default").set(
      validPlanPayload(ALICE_UID)
    )
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("dayEntries").get()
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("dayEntries").doc("day_1").set(
      validDayEntryPayload(ALICE_UID, 1)
    )
  );
});

test("Owner: valid TrackerPlan create, partial update, and read succeed", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const planRef = aliceDb.collection("users").doc(ALICE_UID).collection("plans").doc("default");

  await assertSucceeds(planRef.set(validPlanPayload(ALICE_UID)));
  await assertSucceeds(planRef.get());
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("plans").get());

  // Mirror Kotlin TrackerRepository.savePlan partial update (preserves createdAt & userId)
  await assertSucceeds(
    planRef.update({
      name: "1000 INR Compounding",
      currencySymbol: "₹",
      startingBalance: 1000.0,
      dailyTargetPct: 3.5,
      playBalancePct: 6.0,
      cycleDays: 7,
      totalDays: 365,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("TrackerPlan: rejects ghost fields, immutable mutation, invalid bounds, and future timestamps", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const planRef = aliceDb.collection("users").doc(ALICE_UID).collection("plans").doc("default");

  // Ghost field / @DocumentId 'id' leakage
  await assertFails(
    planRef.set({
      ...validPlanPayload(ALICE_UID),
      id: "default",
    })
  );
  await assertFails(
    planRef.set({
      ...validPlanPayload(ALICE_UID),
      isAdmin: true,
    })
  );

  // Invalid numeric bounds
  await assertFails(
    planRef.set({
      ...validPlanPayload(ALICE_UID),
      startingBalance: 0,
    })
  );
  await assertFails(
    planRef.set({
      ...validPlanPayload(ALICE_UID),
      cycleDays: 1,
    })
  );

  // Future timestamp tampered
  await assertFails(
    planRef.set({
      ...validPlanPayload(ALICE_UID),
      createdAt: new Date(Date.now() + 60000),
    })
  );

  // Seed valid plan then test immutable createdAt & userId mutation on update
  await assertSucceeds(planRef.set(validPlanPayload(ALICE_UID)));
  await assertFails(
    planRef.update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    planRef.update({
      userId: BOB_UID,
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Owner: valid DayOutcomeEntry create, update outcome/note, list, and delete succeed", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const col = aliceDb.collection("users").doc(ALICE_UID).collection("dayEntries");

  // Empty subcollection list must succeed (no existing() access in allow list)
  await assertSucceeds(col.get());

  // Create Day 1 WIN without optional note (mirrors .filterValues { it != null })
  await assertSucceeds(col.doc("day_1").set(validDayEntryPayload(ALICE_UID, 1, "WIN")));

  // Create Day 2 BUSTED with note
  await assertSucceeds(
    col.doc("day_2").set(validDayEntryPayload(ALICE_UID, 2, "BUSTED", "Hit stop loss"))
  );

  // Partial update outcome and note on Day 1 (preserves createdAt, userId, dayNumber)
  await assertSucceeds(
    col.doc("day_1").update({
      outcome: "BUSTED",
      note: "Updated session note",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Delete Day 2 (Clear outcome)
  await assertSucceeds(col.doc("day_2").delete());
});

test("DayOutcomeEntry: rejects invalid outcome enum, mismatched doc ID, oversized note, and dayNumber mutation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const col = aliceDb.collection("users").doc(ALICE_UID).collection("dayEntries");

  // Wrong casing or invalid enum
  await assertFails(col.doc("day_1").set(validDayEntryPayload(ALICE_UID, 1, "Win")));
  await assertFails(col.doc("day_1").set(validDayEntryPayload(ALICE_UID, 1, "DRAW")));

  // Doc ID mismatch with dayNumber
  await assertFails(col.doc("day_99").set(validDayEntryPayload(ALICE_UID, 1, "WIN")));

  // Oversized note (> 200 chars)
  await assertFails(
    col.doc("day_1").set(validDayEntryPayload(ALICE_UID, 1, "WIN", "x".repeat(201)))
  );

  // Valid create, then attempt to mutate immutable dayNumber
  await assertSucceeds(col.doc("day_1").set(validDayEntryPayload(ALICE_UID, 1, "WIN")));
  await assertFails(
    col.doc("day_1").update({
      dayNumber: 2,
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Cross-user isolation: Bob cannot read, list, update, or delete Alice's data", async () => {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    const adminDb = context.firestore();
    await adminDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("plans")
      .doc("default")
      .set(validPlanPayload(ALICE_UID));
    await adminDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("dayEntries")
      .doc("day_1")
      .set(validDayEntryPayload(ALICE_UID, 1, "WIN"));
  });

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("plans").doc("default").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("plans").doc("default").update({
      startingBalance: 999999,
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("dayEntries").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("dayEntries").doc("day_1").delete()
  );
  await assertFails(
    bobDb.collection("users").doc(BOB_UID).collection("dayEntries").doc("day_1").set(
      validDayEntryPayload(ALICE_UID, 1, "WIN")
    )
  );
});
