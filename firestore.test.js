const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const HOST_UID = "host_alice";
const GUEST_UID = "guest_bob";
const OUTSIDER_UID = "outsider_eve";
const ROOM_CODE = "MQH482";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function baseRoomPayload(now) {
  return {
    code: ROOM_CODE,
    hostUid: HOST_UID,
    memberUids: [HOST_UID],
    maxPlayers: 3,
    groupMode: "THREE",
    handSize: 8,
    totalRounds: 8,
    carryRule: "ACCUMULATE",
    controlPolicy: "HOST",
    roundNumber: 1,
    potCount: 0,
    phase: "WAITING",
    revealVotes: [],
    nextVotes: [],
    winnerSlot: -1,
    lastResultTitle: "",
    lastResultDetail: "",
    createdAt: now,
    updatedAt: now,
  };
}

function basePlayerPayload(uid, name, slot, memberUids, now) {
  return {
    uid,
    displayName: name,
    slot,
    team: slot % 2,
    status: "DRAWN",
    handRemaining: 8,
    wins: 0,
    flipped: false,
    revealedCard: 0,
    memberUids,
    updatedAt: now,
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

test("Unauthenticated users cannot read or write rooms", async () => {
  const db = testEnv.unauthenticatedContext().firestore();
  const now = new Date(Date.now() - 1000);
  await assertFails(db.collection("rooms").doc(ROOM_CODE).get());
  await assertFails(db.collection("rooms").where("memberUids", "array-contains", HOST_UID).get());
  await assertFails(db.collection("rooms").doc(ROOM_CODE).set(baseRoomPayload(now)));
});

test("Host creates room, guest joins by invite code, outsider cannot list or hijack", async () => {
  const hostDb = testEnv.authenticatedContext(HOST_UID).firestore();
  const guestDb = testEnv.authenticatedContext(GUEST_UID).firestore();
  const outsiderDb = testEnv.authenticatedContext(OUTSIDER_UID).firestore();
  const now = new Date(Date.now() - 5000);

  await assertSucceeds(hostDb.collection("rooms").doc(ROOM_CODE).set(baseRoomPayload(now)));

  // Reject extra @DocumentId 'id' key
  await assertFails(
    hostDb.collection("rooms").doc("BAD999").set({
      ...baseRoomPayload(now),
      code: "BAD999",
      id: "BAD999",
    })
  );

  // Guest can fetch room by code and join while waiting
  await assertSucceeds(guestDb.collection("rooms").doc(ROOM_CODE).get());
  await assertSucceeds(
    guestDb.collection("rooms").doc(ROOM_CODE).update({
      memberUids: [HOST_UID, GUEST_UID],
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Guest cannot alter host-only settings
  await assertFails(
    guestDb.collection("rooms").doc(ROOM_CODE).update({
      handSize: 12,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Filtered query matches Kotlin repository
  await assertSucceeds(
    guestDb.collection("rooms").where("memberUids", "array-contains", GUEST_UID).get()
  );

  // Unfiltered list query denied
  await assertFails(outsiderDb.collection("rooms").get());

  // Outsider cannot delete host's room
  await assertFails(outsiderDb.collection("rooms").doc(ROOM_CODE).delete());

  // Immutable createdAt cannot be mutated
  await assertFails(
    hostDb.collection("rooms").doc(ROOM_CODE).update({
      createdAt: new Date(Date.now() - 200),
      updatedAt: new Date(Date.now() - 200),
    })
  );
});

test("PrivateHands isolate hidden card values strictly to the owner", async () => {
  const hostDb = testEnv.authenticatedContext(HOST_UID).firestore();
  const guestDb = testEnv.authenticatedContext(GUEST_UID).firestore();
  const now = new Date(Date.now() - 5000);

  await assertSucceeds(hostDb.collection("rooms").doc(ROOM_CODE).set(baseRoomPayload(now)));
  await assertSucceeds(
    guestDb.collection("rooms").doc(ROOM_CODE).update({
      memberUids: [HOST_UID, GUEST_UID],
      updatedAt: new Date(Date.now() - 3000),
    })
  );

  // Host creates own player doc & secret hand
  await assertSucceeds(
    hostDb
      .collection("rooms")
      .doc(ROOM_CODE)
      .collection("players")
      .doc(HOST_UID)
      .set(basePlayerPayload(HOST_UID, "أحمد", 0, [HOST_UID, GUEST_UID], now))
  );
  await assertSucceeds(
    hostDb
      .collection("rooms")
      .doc(ROOM_CODE)
      .collection("privateHands")
      .doc(HOST_UID)
      .set({
        uid: HOST_UID,
        currentCard: 1,
        flipped: false,
        deckValues: [9, 7, 4, 12, 6, 3, 11],
        roundNumber: 1,
        updatedAt: now,
      })
  );

  // Guest can read host's public seat doc, but NEVER host's privateHand
  await assertSucceeds(
    guestDb.collection("rooms").doc(ROOM_CODE).collection("players").doc(HOST_UID).get()
  );
  await assertFails(
    guestDb.collection("rooms").doc(ROOM_CODE).collection("privateHands").doc(HOST_UID).get()
  );
  await assertFails(
    guestDb.collection("rooms").doc(ROOM_CODE).collection("privateHands").doc(HOST_UID).update({
      currentCard: 2,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Filtered players list query matches Kotlin repository
  await assertSucceeds(
    guestDb
      .collection("rooms")
      .doc(ROOM_CODE)
      .collection("players")
      .where("memberUids", "array-contains", GUEST_UID)
      .get()
  );

  // Guest cannot create seat doc with non-zero wins
  await assertFails(
    guestDb
      .collection("rooms")
      .doc(ROOM_CODE)
      .collection("players")
      .doc(GUEST_UID)
      .set({ ...basePlayerPayload(GUEST_UID, "سالم", 1, [HOST_UID, GUEST_UID], now), wins: 50 })
  );

  // Guest creates own seat doc, then verify non-host cannot cheat by modifying wins
  await assertSucceeds(
    guestDb
      .collection("rooms")
      .doc(ROOM_CODE)
      .collection("players")
      .doc(GUEST_UID)
      .set(basePlayerPayload(GUEST_UID, "سالم", 1, [HOST_UID, GUEST_UID], now))
  );
  await assertFails(
    guestDb
      .collection("rooms")
      .doc(ROOM_CODE)
      .collection("players")
      .doc(GUEST_UID)
      .update({
        wins: 99,
        updatedAt: new Date(Date.now() - 500),
      })
  );
  // Host can legitimately update wins after showdown
  await assertSucceeds(
    hostDb
      .collection("rooms")
      .doc(ROOM_CODE)
      .collection("players")
      .doc(GUEST_UID)
      .update({
        wins: 1,
        updatedAt: new Date(Date.now() - 400),
      })
  );
});

test("User matchHistory enforces strict per-user isolation and past timestamps", async () => {
  const hostDb = testEnv.authenticatedContext(HOST_UID).firestore();
  const guestDb = testEnv.authenticatedContext(GUEST_UID).firestore();
  const now = new Date(Date.now() - 2000);

  await assertSucceeds(
    hostDb.collection("users").doc(HOST_UID).collection("matchHistory").doc("match_1").set({
      userId: HOST_UID,
      roomCode: ROOM_CODE,
      groupMode: "THREE",
      winnerLabel: "أحمد",
      roundsPlayed: 8,
      createdAt: now,
    })
  );

  // Reject future timestamp
  await assertFails(
    hostDb.collection("users").doc(HOST_UID).collection("matchHistory").doc("match_future").set({
      userId: HOST_UID,
      roomCode: ROOM_CODE,
      groupMode: "THREE",
      winnerLabel: "أحمد",
      roundsPlayed: 8,
      createdAt: new Date(Date.now() + 60000),
    })
  );

  // Guest cannot read or list host's matchHistory
  await assertFails(
    guestDb.collection("users").doc(HOST_UID).collection("matchHistory").doc("match_1").get()
  );
  await assertFails(
    guestDb.collection("users").doc(HOST_UID).collection("matchHistory").get()
  );

  // Host can list own matchHistory
  await assertSucceeds(
    hostDb.collection("users").doc(HOST_UID).collection("matchHistory").get()
  );
});
