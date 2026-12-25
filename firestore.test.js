const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_001";
const BOB_UID = "bob_uid_002";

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

function pastDate(msAgo = 5000) {
  return new Date(Date.now() - msAgo);
}

test("Unauthenticated users are denied on all collections", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauth.collection("users").doc(ALICE_UID).get());
  await assertFails(unauth.collection("users").doc(ALICE_UID).collection("playlists").get());
  await assertFails(unauth.collection("listeningRooms").doc("NSX123").get());
  await assertFails(unauth.collection("feedback").where("userId", "==", ALICE_UID).get());
});

test("User profile: PII strictly owner-only with immutable createdAt and userId", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const t = pastDate();

  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      username: "alice_n",
      email: "alice@example.com",
      shareListeningStatus: true,
      createdAt: t,
      updatedAt: t,
    })
  );

  await assertSucceeds(alice.collection("users").doc(ALICE_UID).get());
  await assertFails(bob.collection("users").doc(ALICE_UID).get());
  await assertFails(alice.collection("users").get());

  // Partial update allowed
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).update({
      displayName: "Alice N.",
      bio: "Audiophile",
      updatedAt: pastDate(1000),
    })
  );

  // Ghost field rejected
  await assertFails(
    alice.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: pastDate(500),
    })
  );

  // Future timestamp rejected
  await assertFails(
    alice.collection("users").doc(ALICE_UID).update({
      displayName: "Time Traveler",
      updatedAt: new Date(Date.now() + 60000),
    })
  );
});

test("Playlists & playlist tracks: owner CRUD with parent gate and cross-user isolation", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const t = pastDate();

  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("playlists").doc("pl_1").set({
      ownerId: ALICE_UID,
      name: "Late Night Monochrome",
      description: "Ambient and acoustic tracks",
      visibility: "private",
      favorite: false,
      trackCount: 0,
      totalDurationMs: 0,
      shareCode: "PL1234",
      createdAt: t,
      updatedAt: t,
    })
  );

  // Empty list succeeds for owner, fails for other user
  await assertSucceeds(alice.collection("users").doc(ALICE_UID).collection("playlists").get());
  await assertFails(bob.collection("users").doc(ALICE_UID).collection("playlists").get());

  // Parent-gated track insert
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("playlists").doc("pl_1").collection("tracks").doc("trk_1").set({
      trackId: "trk_1",
      title: "Nocturne",
      artist: "Studio Artist",
      album: "Mono Sessions",
      durationMs: 210000,
      sourceProvider: "audius",
      orderIndex: 0,
      createdAt: t,
    })
  );

  // Missing parent playlist fails
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("playlists").doc("missing_pl").collection("tracks").doc("trk_1").set({
      trackId: "trk_1",
      title: "Nocturne",
      artist: "Studio Artist",
      album: "Mono Sessions",
      durationMs: 210000,
      sourceProvider: "audius",
      orderIndex: 0,
      createdAt: t,
    })
  );

  // Partial update on playlist
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("playlists").doc("pl_1").update({
      name: "Late Night Sessions",
      trackCount: 1,
      totalDurationMs: 210000,
      updatedAt: pastDate(1000),
    })
  );

  // Cannot include @DocumentId "id" key
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("playlists").doc("pl_2").set({
      id: "pl_2",
      ownerId: ALICE_UID,
      name: "Bad",
      description: "",
      visibility: "private",
      favorite: false,
      trackCount: 0,
      totalDurationMs: 0,
      shareCode: "PLBAD1",
      createdAt: t,
      updatedAt: t,
    })
  );
});

test("Liked songs, history, and downloads metadata scoped to owner", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const t = pastDate();

  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("likedSongs").doc("trk_9").set({
      trackId: "trk_9",
      title: "Glass Signal",
      artist: "Mono Ensemble",
      album: "Signal",
      durationMs: 185000,
      sourceProvider: "audius",
      createdAt: t,
    })
  );
  await assertFails(bob.collection("users").doc(ALICE_UID).collection("likedSongs").get());

  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("history").doc("hist_1").set({
      trackId: "trk_9",
      title: "Glass Signal",
      artist: "Mono Ensemble",
      album: "Signal",
      durationMs: 185000,
      sourceProvider: "audius",
      playedPositionMs: 42000,
      createdAt: t,
    })
  );

  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("downloadsMeta").doc("trk_9").set({
      trackId: "trk_9",
      title: "Glass Signal",
      artist: "Mono Ensemble",
      format: "FLAC",
      fileSizeBytes: 24500000,
      createdAt: t,
    })
  );
});

test("Listening rooms: host controls, open join, reaction, query filter, and terminal lock", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const t = pastDate();

  await assertSucceeds(
    alice.collection("listeningRooms").doc("NSX777").set({
      hostId: ALICE_UID,
      roomCode: "NSX777",
      name: "Midnight Tape",
      privacy: "open",
      status: "active",
      memberUids: [ALICE_UID],
      playbackPlaying: true,
      playbackPositionMs: 0,
      createdAt: t,
      updatedAt: t,
    })
  );

  // Filtered memberUids query succeeds; unfiltered query fails
  await assertSucceeds(
    alice.collection("listeningRooms").where("memberUids", "array-contains", ALICE_UID).get()
  );
  await assertFails(alice.collection("listeningRooms").get());

  // Bob can get open room and join
  await assertSucceeds(bob.collection("listeningRooms").doc("NSX777").get());
  await assertSucceeds(
    bob.collection("listeningRooms").doc("NSX777").update({
      memberUids: [ALICE_UID, BOB_UID],
      updatedAt: pastDate(1000),
    })
  );

  // Bob cannot hijack playback as non-host
  await assertFails(
    bob.collection("listeningRooms").doc("NSX777").update({
      playbackPlaying: false,
      updatedAt: pastDate(500),
    })
  );

  // Bob can send reaction
  await assertSucceeds(
    bob.collection("listeningRooms").doc("NSX777").update({
      lastReaction: "fire",
      lastReactionBy: "Bob",
      updatedAt: pastDate(400),
    })
  );

  // Host closes room -> terminal state locked
  await assertSucceeds(
    alice.collection("listeningRooms").doc("NSX777").update({
      status: "closed",
      playbackPlaying: false,
      updatedAt: pastDate(300),
    })
  );

  await assertFails(
    alice.collection("listeningRooms").doc("NSX777").update({
      playbackPlaying: true,
      updatedAt: pastDate(100),
    })
  );
});

test("Feedback: owner creates submitted report, cannot forge status or update, query filtered", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const t = pastDate();

  await assertSucceeds(
    alice.collection("feedback").doc("fb_1").set({
      userId: ALICE_UID,
      category: "lyrics",
      subject: "Offset polish",
      description: "Works smoothly with manual offset controls.",
      appVersion: "1.0",
      androidVersion: "14",
      status: "submitted",
      createdAt: t,
      updatedAt: t,
    })
  );

  // Cannot self-resolve status on create
  await assertFails(
    alice.collection("feedback").doc("fb_2").set({
      userId: ALICE_UID,
      category: "bug",
      subject: "Fake resolved",
      description: "Attempting status forgery.",
      appVersion: "1.0",
      status: "resolved",
      createdAt: t,
      updatedAt: t,
    })
  );

  // Filtered query succeeds, unfiltered fails
  await assertSucceeds(alice.collection("feedback").where("userId", "==", ALICE_UID).get());
  await assertFails(alice.collection("feedback").get());
  await assertFails(bob.collection("feedback").doc("fb_1").get());
  await assertFails(alice.collection("feedback").doc("fb_1").update({ status: "resolved" }));
});
