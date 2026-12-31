const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_123";
const BOB_UID = "bob_uid_456";
const OWNER_UID = "owner_uid_999";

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

test("Unauthenticated users cannot read or write any collection", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const now = new Date(Date.now() - 1000);

  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("favorites").get());
  await assertFails(unauthDb.collection("admins").doc(OWNER_UID).get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Anon",
      email: "anon@example.com",
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("UserAccount: owner can create and partially update preferences; shadow/ghost fields and cross-user reads fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: "alice@example.com", email_verified: true }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, { email: "bob@example.com", email_verified: true }).firestore();
  const created = new Date(Date.now() - 5000);

  // Valid Kotlin create payload
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      email: "alice@example.com",
      preferredAudioLang: "PT_AND_SUBTITLED",
      preferredQuality: "AUTO",
      onlyFunctionalDefault: true,
      autoPlayNext: true,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Valid owner read
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).get());

  // Valid partial update (preserves createdAt and userId, includes parental control sync)
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      activePlaylistKey: "custom:1",
      preferredQuality: "4K",
      parentalControlEnabled: true,
      parentalPinHash: "03ac674216f3e15c761ee1a5e255f067953623c8b388b4459e13f978d7c846f4",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject immutable createdAt mutation
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject shadow/ghost privilege escalation field (isAdmin)
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject future timestamp tampering
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      preferredQuality: "1080P",
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // Cross-user PII isolation: Bob cannot read or write Alice's user doc, nor list /users
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("users").get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({
      displayName: "Hacked",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Email spoofing attack with unverified owner email is rejected; /admins is write-protected", async () => {
  const created = new Date(Date.now() - 5000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      email: "alice@example.com",
      createdAt: created,
      updatedAt: created,
    });
  });

  // Attacker spoofs owner email with email_verified = false
  const spoofDb = testEnv
    .authenticatedContext("attacker_uid", { email: "nygames92@gmail.com", email_verified: false })
    .firestore();

  await assertFails(
    spoofDb.collection("users").doc(ALICE_UID).update({
      displayName: "Spoofed",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Nobody can write to /admins/{uid} to self-promote
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertFails(
    aliceDb.collection("admins").doc(ALICE_UID).set({
      grantedAt: new Date(Date.now() - 1000),
    })
  );
  await assertSucceeds(aliceDb.collection("admins").doc(ALICE_UID).get());
  await assertFails(aliceDb.collection("admins").doc(OWNER_UID).get());
});

test("Favorites subcollection: owner CRUD and list succeed; @DocumentId field and cross-user access fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 5000);

  // Empty subcollection list succeeds without touching existing()
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("favorites").get());

  // Valid Kotlin create payload
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("favorites").doc("fav_movie_1").set({
      itemKey: "vod_1",
      title: "Interstellar",
      mediaCategory: "MOVIE",
      posterUrl: "https://images.metahub.space/poster/medium/tt0816692/img",
      groupTitle: "Ficção Científica",
      streamUrl: "https://cdn.example.com/interstellar.mp4",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Valid partial update
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("favorites").doc("fav_movie_1").update({
      title: "Interstellar (4K)",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject extra @DocumentId 'id' field in create payload
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("favorites").doc("fav_movie_2").set({
      id: "fav_movie_2",
      itemKey: "vod_2",
      title: "Bad Doc",
      mediaCategory: "MOVIE",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Reject invalid mediaCategory enum
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("favorites").doc("fav_bad_cat").set({
      itemKey: "vod_3",
      title: "Bad Cat",
      mediaCategory: "PODCAST",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Cross-user isolation
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("favorites").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("favorites").doc("fav_movie_1").delete());

  // Owner delete succeeds
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("favorites").doc("fav_movie_1").delete());
});

test("WatchHistory, Profiles, and Playlists subcollections enforce schema and ownership", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 4000);

  // WatchHistory create & update
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("watchHistory").doc("hist_1").set({
      itemKey: "vod_1",
      title: "Dune Part Two",
      mediaCategory: "MOVIE",
      posterUrl: "https://example.com/dune.jpg",
      streamUrl: "https://example.com/dune.mp4",
      positionMs: 120000,
      durationMs: 7200000,
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("watchHistory").doc("hist_neg").set({
      itemKey: "vod_neg",
      title: "Invalid",
      mediaCategory: "MOVIE",
      positionMs: -10,
      durationMs: 1000,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Profiles create & update
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("profiles").doc("prof_kids").set({
      name: "Kids",
      avatarKey: "kids_cosmic",
      accentColorHex: "#0EA5E9",
      kidsMode: true,
      preferredPlaylistName: "Família",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Playlists create & list
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("playlists").doc("pl_1").set({
      name: "Minha Lista VIP",
      epgUrl: "https://example.com/epg.xml",
      divisionsCsv: "TV Aberta,Esportes,Filmes,Séries",
      itemCount: 42,
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("profiles").get());
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("playlists").get());

  // Cross-user isolation
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("watchHistory").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("profiles").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("playlists").get());
});
