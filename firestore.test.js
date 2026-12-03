const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE = "alice_uid";
const BOB = "bob_uid";
const CHARLIE = "charlie_uid";
const DAVE = "dave_uid";
const EVE = "eve_uid";
const FRANK = "frank_uid";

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

test("Unauthenticated user cannot read or write players, rooms, or announcements", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauth.collection("players").doc(ALICE).get());
  await assertFails(unauth.collection("rooms").where("visibility", "==", "PUBLIC").get());
  await assertFails(unauth.collection("announcements").where("scope", "==", "GLOBAL").get());
});

test("Player profile, bag, and fishdex allow owner and block cross-user access", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE).firestore();
  const bobDb = testEnv.authenticatedContext(BOB).firestore();
  const now = new Date(Date.now() - 1000);

  await assertSucceeds(
    aliceDb.collection("players").doc(ALICE).set({
      userId: ALICE,
      displayName: "Pemancing Alice",
      coins: 250,
      equippedRodId: "rod_bambu",
      ownedRodIds: ["rod_bambu"],
      currentLocationId: "SUWUK",
      heaviestCatchKg: 4.5,
      heaviestCatchName: "Kakap Karang",
      totalCatches: 3,
      spinTokens: 2,
      lastSpinEpochMs: 0,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    aliceDb.collection("players").doc(ALICE).update({
      coins: 500,
      currentLocationId: "SEMPOR",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Cross-user read & write must fail
  await assertFails(bobDb.collection("players").doc(ALICE).get());
  await assertFails(bobDb.collection("players").doc(ALICE).update({ coins: 999999 }));

  // Bag & Fishdex subcollections
  await assertSucceeds(
    aliceDb.collection("players").doc(ALICE).collection("bag").doc("fish_1").set({
      userId: ALICE,
      speciesId: "sempor_lele",
      fishName: "Lele Sempor",
      locationId: "SEMPOR",
      rarity: "EPIC",
      mutation: "ELECTRIC",
      weightKg: 12.4,
      valueCoins: 3200,
      oddsDenominator: 570,
      createdAt: now,
    })
  );
  await assertFails(bobDb.collection("players").doc(ALICE).collection("bag").get());

  await assertSucceeds(
    aliceDb.collection("players").doc(ALICE).collection("fishdex").doc("sempor_lele").set({
      userId: ALICE,
      speciesId: "sempor_lele",
      bestWeightKg: 12.4,
      catchCount: 1,
      mutations: ["ELECTRIC"],
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("5-player room enforces max 5 players, public query alignment, avatar state, and chat", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE).firestore();
  const bobDb = testEnv.authenticatedContext(BOB).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE).firestore();
  const daveDb = testEnv.authenticatedContext(DAVE).firestore();
  const eveDb = testEnv.authenticatedContext(EVE).firestore();
  const frankDb = testEnv.authenticatedContext(FRANK).firestore();
  const now = new Date(Date.now() - 2000);

  await assertSucceeds(
    aliceDb.collection("rooms").doc("room_ABCD12").set({
      roomCode: "ABCD12",
      roomName: "Dermaga Suwuk",
      hostUid: ALICE,
      visibility: "PUBLIC",
      maxPlayers: 5,
      memberUids: [ALICE],
      locationId: "SUWUK",
      weather: "CERAH",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Filtered public query succeeds; unfiltered query fails
  await assertSucceeds(aliceDb.collection("rooms").where("visibility", "==", "PUBLIC").get());
  await assertFails(aliceDb.collection("rooms").get());

  // Join up to 5 players
  await assertSucceeds(
    bobDb.collection("rooms").doc("room_ABCD12").update({
      memberUids: [ALICE, BOB],
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertSucceeds(
    charlieDb.collection("rooms").doc("room_ABCD12").update({
      memberUids: [ALICE, BOB, CHARLIE],
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertSucceeds(
    daveDb.collection("rooms").doc("room_ABCD12").update({
      memberUids: [ALICE, BOB, CHARLIE, DAVE],
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertSucceeds(
    eveDb.collection("rooms").doc("room_ABCD12").update({
      memberUids: [ALICE, BOB, CHARLIE, DAVE, EVE],
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // 6th player must be rejected
  await assertFails(
    frankDb.collection("rooms").doc("room_ABCD12").update({
      memberUids: [ALICE, BOB, CHARLIE, DAVE, EVE, FRANK],
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Avatar state & chat inside room
  await assertSucceeds(
    bobDb.collection("rooms").doc("room_ABCD12").collection("players").doc(BOB).set({
      userId: BOB,
      displayName: "Bob",
      roomMemberUids: [ALICE, BOB, CHARLIE, DAVE, EVE],
      posX: -2.2,
      posZ: 1.75,
      yawDeg: 180,
      fishingState: "WAITING",
      rodId: "rod_bambu",
      locationId: "SUWUK",
      coins: 300,
      heaviestCatchKg: 2.1,
      heaviestCatchName: "Kembung",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertSucceeds(
    aliceDb.collection("rooms").doc("room_ABCD12").collection("players")
      .where("roomMemberUids", "array-contains", ALICE)
      .get()
  );
  await assertFails(
    frankDb.collection("rooms").doc("room_ABCD12").collection("players")
      .where("roomMemberUids", "array-contains", FRANK)
      .get()
  );

  await assertSucceeds(
    bobDb.collection("rooms").doc("room_ABCD12").collection("messages").doc("msg_1").set({
      userId: BOB,
      senderName: "Bob",
      text: "Halo semua, cuaca sedang badai!",
      roomMemberUids: [ALICE, BOB, CHARLIE, DAVE, EVE],
      createdAt: new Date(Date.now() - 500),
    })
  );
  await assertSucceeds(
    aliceDb.collection("rooms").doc("room_ABCD12").collection("messages")
      .where("roomMemberUids", "array-contains", ALICE)
      .get()
  );
});

test("Global announcement accepts Legendary+ and rejects Common", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE).firestore();
  const now = new Date(Date.now() - 1000);

  await assertSucceeds(
    aliceDb.collection("announcements").doc("ann_1").set({
      userId: ALICE,
      playerName: "Alice",
      fishName: "Penunggu Palung Wadas",
      rarity: "SECRET",
      mutation: "ABYSSAL",
      weightKg: 142.5,
      oddsDenominator: 7200,
      locationName: "Wadaslintang",
      scope: "GLOBAL",
      createdAt: now,
    })
  );

  await assertFails(
    aliceDb.collection("announcements").doc("ann_common").set({
      userId: ALICE,
      playerName: "Alice",
      fishName: "Kembung Selatan",
      rarity: "COMMON",
      mutation: "NORMAL",
      weightKg: 0.4,
      oddsDenominator: 3,
      locationName: "Pantai Suwuk",
      scope: "GLOBAL",
      createdAt: now,
    })
  );

  await assertSucceeds(
    aliceDb.collection("announcements").where("scope", "==", "GLOBAL").get()
  );
});
