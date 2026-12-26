const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_pilot_1";
const BOB_UID = "bob_pilot_2";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validProfilePayload(uid, ts) {
  return {
    userId: uid,
    displayName: "Capitana Alice",
    totalFlightMinutes: 12,
    totalLandings: 2,
    perfectLandings: 1,
    bestLandingFpm: 128,
    missionsCompleted: 1,
    distanceNm: 45,
    xp: 350,
    selectedAircraftId: "b738_commercial",
    selectedAirportId: "lemd",
    unlockedAircraftIds: ["c172_skyhawk", "at76_regional", "b738_commercial", "g650_private"],
    createdAt: ts,
    updatedAt: ts,
  };
}

function validFlightLogPayload(uid, ts) {
  return {
    userId: uid,
    aircraftId: "b738_commercial",
    airportId: "lemd",
    mode: "LANDING_TRAINING",
    durationSec: 215,
    maxAltitudeFt: 1200,
    maxSpeedKts: 175,
    distanceNm: 6,
    landingFpm: 132,
    grade: "PERFECTO",
    score: 1850,
    weather: "CLEAR",
    timeOfDay: "DAY",
    createdAt: ts,
  };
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

test("Unauthenticated users cannot read or write pilot profiles or flight logs", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const ts = new Date(Date.now() - 2000);
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).set(validProfilePayload(ALICE_UID, ts)));
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("flights").get());
});

test("Owner can create, read, and partially update own pilot profile", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set(validProfilePayload(ALICE_UID, created))
  );
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).get());

  // Partial update preserving immutable userId & createdAt
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      selectedAircraftId: "g650_private",
      selectedAirportId: "lowi",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject mutating createdAt
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject ghost field
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject future timestamp
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      updatedAt: new Date(Date.now() + 60000),
    })
  );
});

test("Owner cannot list all users or read/write another pilot's profile or flights", async () => {
  const created = new Date(Date.now() - 10000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(BOB_UID).set(validProfilePayload(BOB_UID, created));
    await db.collection("users").doc(BOB_UID).collection("flights").doc("log_1").set(
      validFlightLogPayload(BOB_UID, created)
    );
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertFails(aliceDb.collection("users").get());
  await assertFails(aliceDb.collection("users").doc(BOB_UID).get());
  await assertFails(aliceDb.collection("users").doc(BOB_UID).update({ xp: 999999, updatedAt: new Date(Date.now() - 1000) }));
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("flights").get());
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("flights").doc("log_1").delete());
});

test("Owner can create, list, and delete own flight logs; updates and invalid modes rejected", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const ts = new Date(Date.now() - 5000);
  const flightsRef = aliceDb.collection("users").doc(ALICE_UID).collection("flights");

  // Matches Kotlin query
  await assertSucceeds(flightsRef.orderBy("createdAt", "desc").limit(25).get());

  await assertSucceeds(flightsRef.doc("flight_1").set(validFlightLogPayload(ALICE_UID, ts)));
  await assertSucceeds(flightsRef.doc("flight_1").get());

  // Flight logs are immutable records
  await assertFails(flightsRef.doc("flight_1").update({ score: 99999 }));

  // Invalid mode enum rejected
  await assertFails(
    flightsRef.doc("flight_2").set({
      ...validFlightLogPayload(ALICE_UID, ts),
      mode: "HACKED_MODE",
    })
  );

  // @DocumentId `id` key rejected
  await assertFails(
    flightsRef.doc("flight_3").set({
      id: "flight_3",
      ...validFlightLogPayload(ALICE_UID, ts),
    })
  );

  await assertSucceeds(flightsRef.doc("flight_1").delete());
});
