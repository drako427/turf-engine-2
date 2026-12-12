const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");
const pastTimestamp = () => new Date(Date.now() - 1000);

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_123";
const BOB_UID = "bob_456";
const CHARLIE_UID = "charlie_321";
const OWNER_UID = "owner_789";
const ADMIN_UID = "admin_001";
const ADMIN_EMAIL = "mustaphasaboogie@gmail.com";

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

test("Unauthenticated user: cannot read or write profiles, config, turfs, or bookings", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("app_config").doc("owner_membership").get());
  await assertFails(unauthDb.collection("turfs").where("verificationStatus", "==", "verified").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("bookings").get());
  await assertFails(unauthDb.collection("challenges").where("status", "==", "open").get());
  await assertFails(unauthDb.collection("challenge_quotas").doc(ALICE_UID).get());
});

test("Role escalation blocked: player cannot self-assign owner/admin or read admin config", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("app_config").doc("owner_membership").set({
      code: "TURF-GM-2026",
      active: true,
      updatedAt: pastTimestamp(),
    });
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: "alice@example.com", email_verified: true }).firestore();
  const aliceRef = aliceDb.collection("users").doc(ALICE_UID);

  // Player cannot read admin-only membership code
  await assertFails(aliceDb.collection("app_config").doc("owner_membership").get());
  await assertFails(aliceDb.collection("app_config").get());

  // Player cannot create account directly as owner or admin
  await assertFails(aliceRef.set({
    userId: ALICE_UID,
    role: "owner",
    displayName: "Drako",
    handle: "@drako427",
    city: "Banjul",
    matchesPlayed: 24,
    wins: 16,
    trophies: 4,
    createdAt: pastTimestamp(),
  }));

  await assertFails(aliceRef.set({
    userId: ALICE_UID,
    role: "admin",
    displayName: "Drako",
    handle: "@drako427",
    city: "Banjul",
    matchesPlayed: 24,
    wins: 16,
    trophies: 4,
    createdAt: pastTimestamp(),
  }));

  // Player cannot claim owner_pending with a wrong membership code
  await assertFails(aliceRef.set({
    userId: ALICE_UID,
    role: "owner_pending",
    membershipCode: "WRONG-CODE",
    displayName: "Drako",
    handle: "@drako427",
    city: "Banjul",
    matchesPlayed: 24,
    wins: 16,
    trophies: 4,
    createdAt: pastTimestamp(),
  }));

  // Normal player profile creation succeeds
  await assertSucceeds(aliceRef.set({
    userId: ALICE_UID,
    role: "player",
    displayName: "Drako",
    handle: "@drako427",
    city: "Banjul",
    position: "Forward",
    favoriteTeamId: "brikama_warriors",
    onboardingCompleted: true,
    matchesPlayed: 24,
    wins: 16,
    trophies: 4,
    createdAt: pastTimestamp(),
    updatedAt: pastTimestamp(),
  }));

  // Player cannot escalate their existing role on update
  await assertFails(aliceRef.update({
    role: "owner",
    updatedAt: pastTimestamp(),
  }));
  await assertFails(aliceRef.update({
    role: "admin",
    updatedAt: pastTimestamp(),
  }));
  await assertFails(aliceRef.update({
    role: "owner_pending",
    updatedAt: pastTimestamp(),
  }));

  // Regular profile updates remain allowed
  await assertSucceeds(aliceRef.update({
    city: "Serrekunda",
    position: "Midfielder",
    updatedAt: pastTimestamp(),
  }));
});

test("Owner onboarding & turf verification: valid code creates pending owner+turf, admin verifies, players see only verified", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("app_config").doc("owner_membership").set({
      code: "GAMBIA-TURF-99",
      active: true,
      updatedAt: pastTimestamp(),
    });
  });

  const ownerDb = testEnv.authenticatedContext(OWNER_UID, { email: "owner@turf.gm", email_verified: true }).firestore();
  const playerDb = testEnv.authenticatedContext(ALICE_UID, { email: "player@gm.com", email_verified: true }).firestore();
  const spoofedAdminDb = testEnv.authenticatedContext("spoof", { email: ADMIN_EMAIL, email_verified: false }).firestore();
  const realAdminDb = testEnv.authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: true }).firestore();

  // Spoofed unverified admin email cannot read config
  await assertFails(spoofedAdminDb.collection("app_config").doc("owner_membership").get());
  // Real admin can read config
  await assertSucceeds(realAdminDb.collection("app_config").doc("owner_membership").get());

  // Atomic batch: owner creates owner_pending user doc + pending turf
  const batch = ownerDb.batch();
  batch.set(ownerDb.collection("users").doc(OWNER_UID), {
    userId: OWNER_UID,
    role: "owner_pending",
    membershipCode: "GAMBIA-TURF-99",
    primaryTurfId: "turf_kotu_1",
    contactPhone: "+220 777 1234",
    displayName: "Lamin",
    handle: "@lamin_turf",
    city: "Kotu",
    onboardingCompleted: true,
    matchesPlayed: 0,
    wins: 0,
    trophies: 0,
    createdAt: pastTimestamp(),
    updatedAt: pastTimestamp(),
  });
  batch.set(ownerDb.collection("turfs").doc("turf_kotu_1"), {
    ownerId: OWNER_UID,
    name: "Kotu Night Arena",
    area: "Kotu",
    city: "Kotu, The Gambia",
    latitude: 13.455,
    longitude: -16.705,
    pricePerHour: 450,
    primaryFormat: "7-a-side",
    amenities: ["7-a-side", "Floodlights"],
    timeSlots: ["17:00-18:00", "19:00-20:00"],
    description: "New 7-a-side pitch",
    contactPhone: "+220 777 1234",
    verificationStatus: "pending",
    isOpen: true,
    createdAt: pastTimestamp(),
    updatedAt: pastTimestamp(),
  });
  await assertSucceeds(batch.commit());

  // Player CANNOT create a turf
  await assertFails(playerDb.collection("turfs").doc("turf_fake").set({
    ownerId: ALICE_UID,
    name: "Fake Turf",
    area: "Banjul",
    city: "Banjul, The Gambia",
    latitude: 13.45,
    longitude: -16.57,
    pricePerHour: 300,
    primaryFormat: "5-a-side",
    amenities: ["5-a-side"],
    timeSlots: ["10:00-11:00"],
    verificationStatus: "pending",
    isOpen: true,
    createdAt: pastTimestamp(),
  }));

  // Player CANNOT read the pending turf directly or via unfiltered list
  await assertFails(playerDb.collection("turfs").doc("turf_kotu_1").get());
  await assertFails(playerDb.collection("turfs").get());

  // Player verified query returns empty while turf is pending
  const verifiedBefore = await assertSucceeds(
    playerDb.collection("turfs").where("verificationStatus", "==", "verified").get()
  );
  if (verifiedBefore.size !== 0) {
    throw new Error(`Expected 0 verified turfs before approval, got ${verifiedBefore.size}`);
  }

  // Owner CAN view own pending turf, CANNOT self-verify it
  await assertSucceeds(ownerDb.collection("turfs").doc("turf_kotu_1").get());
  await assertFails(ownerDb.collection("turfs").doc("turf_kotu_1").update({
    verificationStatus: "verified",
    updatedAt: pastTimestamp(),
  }));

  // Admin verifies turf and promotes owner_pending -> owner
  await assertSucceeds(realAdminDb.collection("turfs").doc("turf_kotu_1").update({
    verificationStatus: "verified",
    updatedAt: pastTimestamp(),
  }));
  await assertSucceeds(realAdminDb.collection("users").doc(OWNER_UID).update({
    role: "owner",
    updatedAt: pastTimestamp(),
  }));

  // Now players CAN see the verified turf
  const verifiedAfter = await assertSucceeds(
    playerDb.collection("turfs").where("verificationStatus", "==", "verified").get()
  );
  if (verifiedAfter.size !== 1) {
    throw new Error(`Expected 1 verified turf after approval, got ${verifiedAfter.size}`);
  }
});

test("Authenticated user: cannot read or write another user's profile or bookings", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  await assertSucceeds(bobDb.collection("users").doc(BOB_UID).collection("bookings").doc("b1").set({
    userId: BOB_UID,
    turfId: "paradise_turf",
    turfName: "Paradise Turf",
    turfLocation: "Serrekunda, The Gambia",
    pricePerHour: 400,
    dateLabel: "Sat Nov 22",
    timeSlot: "11:00-12:00",
    pitchFormat: "7-a-side",
    status: "confirmed",
    createdAt: pastTimestamp(),
    updatedAt: pastTimestamp(),
  }));

  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("bookings").get());
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("bookings").doc("b1").get());
});

test("Shadow update & terminal state lock on bookings", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bookingRef = aliceDb.collection("users").doc(ALICE_UID).collection("bookings").doc("b1");

  await assertSucceeds(bookingRef.set({
    userId: ALICE_UID,
    turfId: "paradise_turf",
    turfName: "Paradise Turf",
    turfLocation: "Serrekunda, The Gambia",
    pricePerHour: 400,
    dateLabel: "Sat Nov 22",
    timeSlot: "11:00-12:00",
    pitchFormat: "7-a-side",
    status: "confirmed",
    createdAt: pastTimestamp(),
    updatedAt: pastTimestamp(),
  }));

  await assertFails(bookingRef.update({
    status: "cancelled",
    isAdmin: true,
    updatedAt: pastTimestamp(),
  }));

  await assertSucceeds(bookingRef.update({
    status: "cancelled",
    updatedAt: pastTimestamp(),
  }));

  await assertFails(bookingRef.update({
    status: "confirmed",
    updatedAt: pastTimestamp(),
  }));
});

test("Membership code check doc: succeeds only on active exact code, never readable or updatable", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("app_config").doc("owner_membership").set({
      code: "TURF-GM-2026",
      active: true,
      updatedAt: pastTimestamp(),
    });
  });

  const unauthDb = testEnv.unauthenticatedContext().firestore();

  // Wrong code rejected
  await assertFails(unauthDb.collection("code_checks").doc("chk_wrong").set({
    code: "WRONG-CODE",
    createdAt: pastTimestamp(),
  }));

  // Extra ghost field rejected
  await assertFails(unauthDb.collection("code_checks").doc("chk_ghost").set({
    code: "TURF-GM-2026",
    extra: true,
    createdAt: pastTimestamp(),
  }));

  // Matching active code succeeds
  await assertSucceeds(unauthDb.collection("code_checks").doc("chk_valid").set({
    code: "TURF-GM-2026",
    createdAt: pastTimestamp(),
  }));

  // Read/list/update/delete strictly forbidden
  await assertFails(unauthDb.collection("code_checks").doc("chk_valid").get());
  await assertFails(unauthDb.collection("code_checks").get());
  await assertFails(unauthDb.collection("code_checks").doc("chk_valid").update({ code: "TURF-GM-2026" }));
  await assertFails(unauthDb.collection("code_checks").doc("chk_valid").delete());

  // Inactive code rejected
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("app_config").doc("owner_membership").set({
      code: "TURF-GM-2026",
      active: false,
      updatedAt: pastTimestamp(),
    });
  });

  await assertFails(unauthDb.collection("code_checks").doc("chk_inactive").set({
    code: "TURF-GM-2026",
    createdAt: pastTimestamp(),
  }));
});

test("Turf slots & walk-in bookings: verified owner transitions work, players read-only, invalid jumps fail", async () => {
  const TURF_ID = "turf_verified_1";
  const PENDING_TURF_ID = "turf_pending_2";
  const OTHER_OWNER = "other_owner_999";
  const SLOT_ID = "2026-11-15_16:00";

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(OWNER_UID).set({
      userId: OWNER_UID,
      role: "owner",
      primaryTurfId: TURF_ID,
      displayName: "Lamin",
      handle: "@lamin_turf",
      city: "Kotu",
      matchesPlayed: 0,
      wins: 0,
      trophies: 0,
      createdAt: pastTimestamp(),
    });
    await db.collection("users").doc(OTHER_OWNER).set({
      userId: OTHER_OWNER,
      role: "owner_pending",
      primaryTurfId: PENDING_TURF_ID,
      displayName: "Other",
      handle: "@other_turf",
      city: "Bakau",
      matchesPlayed: 0,
      wins: 0,
      trophies: 0,
      createdAt: pastTimestamp(),
    });
    await db.collection("turfs").doc(TURF_ID).set({
      ownerId: OWNER_UID,
      name: "Kotu Night Arena",
      area: "Kotu",
      city: "Kotu, The Gambia",
      latitude: 13.455,
      longitude: -16.705,
      pricePerHour: 500,
      primaryFormat: "7-a-side",
      amenities: ["7-a-side", "Floodlights"],
      timeSlots: ["16:00-17:00"],
      openTime: "08:00",
      closeTime: "23:00",
      slotMinutes: 60,
      verificationStatus: "verified",
      isOpen: true,
      createdAt: pastTimestamp(),
    });
    await db.collection("turfs").doc(PENDING_TURF_ID).set({
      ownerId: OTHER_OWNER,
      name: "Bakau Pending Arena",
      area: "Bakau",
      city: "Bakau, The Gambia",
      latitude: 13.47,
      longitude: -16.68,
      pricePerHour: 400,
      primaryFormat: "5-a-side",
      amenities: ["5-a-side"],
      timeSlots: ["16:00-17:00"],
      openTime: "08:00",
      closeTime: "23:00",
      slotMinutes: 60,
      verificationStatus: "pending",
      isOpen: true,
      createdAt: pastTimestamp(),
    });
  });

  const ownerDb = testEnv.authenticatedContext(OWNER_UID, { email: "owner@turf.gm", email_verified: true }).firestore();
  const otherOwnerDb = testEnv.authenticatedContext(OTHER_OWNER, { email: "other@turf.gm", email_verified: true }).firestore();
  const playerDb = testEnv.authenticatedContext(ALICE_UID, { email: "alice@gm.com", email_verified: true }).firestore();
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: true }).firestore();

  const slotRef = ownerDb.collection("turfs").doc(TURF_ID).collection("slots").doc(SLOT_ID);
  const bookingRef = ownerDb.collection("turfs").doc(TURF_ID).collection("bookings").doc("walkin_1");

  // Pending owner / pending turf CANNOT create slots
  await assertFails(otherOwnerDb.collection("turfs").doc(PENDING_TURF_ID).collection("slots").doc(SLOT_ID).set({
    date: "2026-11-15",
    startTime: "16:00",
    endTime: "17:00",
    status: "available",
    bookingId: null,
    startedAt: null,
    endsAt: null,
    createdAt: pastTimestamp(),
    updatedAt: pastTimestamp(),
  }));

  // Non-matching slot ID rejected
  await assertFails(ownerDb.collection("turfs").doc(TURF_ID).collection("slots").doc("wrong_id").set({
    date: "2026-11-15",
    startTime: "16:00",
    endTime: "17:00",
    status: "available",
    createdAt: pastTimestamp(),
    updatedAt: pastTimestamp(),
  }));

  // Verified owner creates slot batch
  await assertSucceeds(slotRef.set({
    date: "2026-11-15",
    startTime: "16:00",
    endTime: "17:00",
    status: "available",
    bookingId: null,
    startedAt: null,
    endsAt: null,
    createdAt: pastTimestamp(),
    updatedAt: pastTimestamp(),
  }));

  // Player CAN read verified turf slots, CANNOT write slots or read venue bookings
  await assertSucceeds(playerDb.collection("turfs").doc(TURF_ID).collection("slots").where("date", "==", "2026-11-15").get());
  await assertFails(playerDb.collection("turfs").doc(TURF_ID).collection("slots").doc(SLOT_ID).update({
    status: "blocked",
    updatedAt: pastTimestamp(),
  }));
  await assertFails(playerDb.collection("turfs").doc(TURF_ID).collection("bookings").get());

  // Player CANNOT read pending turf slots
  await assertFails(playerDb.collection("turfs").doc(PENDING_TURF_ID).collection("slots").get());

  // Invalid transition: available -> completed directly is REJECTED
  await assertFails(slotRef.update({
    status: "completed",
    updatedAt: pastTimestamp(),
  }));

  // Slot documents NEVER allow customerName or phone fields
  await assertFails(slotRef.update({
    status: "booked",
    customerName: "Young Stars FC",
    updatedAt: pastTimestamp(),
  }));

  // Valid transition: available -> blocked -> available
  await assertSucceeds(slotRef.update({ status: "blocked", updatedAt: pastTimestamp() }));
  await assertSucceeds(slotRef.update({ status: "available", updatedAt: pastTimestamp() }));

  // Valid multi-slot booking + Start Timer directly from available -> in_progress
  const SLOT_2_ID = "2026-11-15_17:00";
  const slot2Ref = ownerDb.collection("turfs").doc(TURF_ID).collection("slots").doc(SLOT_2_ID);
  await assertSucceeds(slot2Ref.set({
    date: "2026-11-15",
    startTime: "17:00",
    endTime: "18:00",
    status: "available",
    bookingId: null,
    startedAt: null,
    endsAt: null,
    createdAt: pastTimestamp(),
    updatedAt: pastTimestamp(),
  }));

  const futureEnd = new Date(Date.now() + 7200 * 1000);
  const startTimerBatch = ownerDb.batch();
  startTimerBatch.set(bookingRef, {
    source: "walk_in",
    customerName: "Young Stars FC",
    phone: "+220 7012345",
    date: "2026-11-15",
    startTime: "16:00",
    endTime: "18:00",
    hours: 2,
    totalPrice: 900,
    paymentMethod: "cash",
    paid: true,
    slotId: SLOT_ID,
    slotIds: [SLOT_ID, SLOT_2_ID],
    turfId: TURF_ID,
    ownerId: OWNER_UID,
    status: "in_progress",
    createdAt: pastTimestamp(),
    updatedAt: pastTimestamp(),
  });
  startTimerBatch.update(slotRef, {
    status: "in_progress",
    bookingId: "walkin_1",
    startedAt: pastTimestamp(),
    endsAt: futureEnd,
    updatedAt: pastTimestamp(),
  });
  startTimerBatch.update(slot2Ref, {
    status: "in_progress",
    bookingId: "walkin_1",
    startedAt: pastTimestamp(),
    endsAt: futureEnd,
    updatedAt: pastTimestamp(),
  });
  await assertSucceeds(startTimerBatch.commit());

  // End session: mark booking completed and free both slots back to available
  const endBatch = ownerDb.batch();
  endBatch.update(bookingRef, {
    status: "completed",
    updatedAt: pastTimestamp(),
  });
  endBatch.update(slotRef, {
    status: "available",
    bookingId: null,
    startedAt: null,
    endsAt: null,
    updatedAt: pastTimestamp(),
  });
  endBatch.update(slot2Ref, {
    status: "available",
    bookingId: null,
    startedAt: null,
    endsAt: null,
    updatedAt: pastTimestamp(),
  });
  await assertSucceeds(endBatch.commit());

  // Owner can save up to 6 photos and 24:00 closing time while verificationStatus stays unchanged
  await assertSucceeds(ownerDb.collection("turfs").doc(TURF_ID).update({
    closeTime: "24:00",
    photos: ["data:image/jpeg;base64,abc123"],
    updatedAt: pastTimestamp(),
  }));

  // Admin can update anything on slots
  await assertSucceeds(adminDb.collection("turfs").doc(TURF_ID).collection("slots").doc(SLOT_ID).update({
    status: "available",
    bookingId: null,
    startedAt: null,
    endsAt: null,
    updatedAt: pastTimestamp(),
  }));

  // Extend + overlap restoration transitions: blocked -> in_progress -> booked & booking time/slotIds update
  await assertSucceeds(slot2Ref.update({ status: "blocked", updatedAt: pastTimestamp() }));
  await assertSucceeds(slot2Ref.update({
    status: "in_progress",
    bookingId: "walkin_extend",
    startedAt: pastTimestamp(),
    endsAt: futureEnd,
    updatedAt: pastTimestamp(),
  }));
  // Valid restoration of overlapped slot back to booked
  await assertSucceeds(slot2Ref.update({
    status: "booked",
    bookingId: "next_booked_session",
    startedAt: null,
    endsAt: null,
    updatedAt: pastTimestamp(),
  }));
  // Reset back cleanly
  await assertSucceeds(slot2Ref.update({
    status: "available",
    bookingId: null,
    updatedAt: pastTimestamp(),
  }));

  // Verified owner can update startTime, endTime, hours, and slotIds when extending or adjusting a booking
  await assertSucceeds(bookingRef.update({
    startTime: "16:20",
    endTime: "17:50",
    hours: 1.5,
    slotIds: [SLOT_ID, SLOT_2_ID],
    updatedAt: pastTimestamp(),
  }));

  // Player cannot update venue booking even with valid fields
  await assertFails(playerDb.collection("turfs").doc(TURF_ID).collection("bookings").doc("walkin_1").update({
    endTime: "18:00",
    updatedAt: pastTimestamp(),
  }));
});

test("Tournaments: verified owner/turf gating, draft invisibility, post-registration fee/maxTeams lock, cancel, and captain phone privacy", async () => {
  const TURF_ID = "turf_serrekunda_tour";
  const PENDING_TURF_ID = "turf_pending_tour";
  const TOURNAMENT_ID = "tour_champ_2026";
  const PENDING_OWNER_UID = "pending_owner_555";

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(OWNER_UID).set({
      userId: OWNER_UID,
      role: "owner",
      primaryTurfId: TURF_ID,
      displayName: "Modou",
      handle: "@modou",
      city: "Serrekunda",
      matchesPlayed: 0,
      wins: 0,
      trophies: 0,
      createdAt: pastTimestamp(),
    });
    await db.collection("users").doc(PENDING_OWNER_UID).set({
      userId: PENDING_OWNER_UID,
      role: "owner_pending",
      primaryTurfId: PENDING_TURF_ID,
      displayName: "Pending",
      handle: "@pending",
      city: "Banjul",
      matchesPlayed: 0,
      wins: 0,
      trophies: 0,
      createdAt: pastTimestamp(),
    });
    await db.collection("turfs").doc(TURF_ID).set({
      ownerId: OWNER_UID,
      name: "Gambia Sports Arena",
      area: "Serrekunda",
      city: "Serrekunda, The Gambia",
      latitude: 13.438,
      longitude: -16.678,
      pricePerHour: 500,
      primaryFormat: "7-a-side",
      amenities: ["Floodlights"],
      timeSlots: ["16:00-17:00"],
      verificationStatus: "verified",
      isOpen: true,
      createdAt: pastTimestamp(),
    });
    await db.collection("turfs").doc(PENDING_TURF_ID).set({
      ownerId: OWNER_UID,
      name: "Unverified Arena",
      area: "Brikama",
      city: "Brikama, The Gambia",
      latitude: 13.271,
      longitude: -16.649,
      pricePerHour: 400,
      primaryFormat: "7-a-side",
      amenities: ["Floodlights"],
      timeSlots: ["16:00-17:00"],
      verificationStatus: "pending",
      isOpen: true,
      createdAt: pastTimestamp(),
    });
  });

  const ownerDb = testEnv.authenticatedContext(OWNER_UID, { email: "owner@gm.com", email_verified: true }).firestore();
  const pendingOwnerDb = testEnv.authenticatedContext(PENDING_OWNER_UID, { email: "p@gm.com", email_verified: true }).firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: "alice@gm.com", email_verified: true }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, { email: "bob@gm.com", email_verified: true }).firestore();

  const futureStartDate = new Date(Date.now() + 10 * 86400 * 1000).toISOString().slice(0, 10);
  const futureEndDate = new Date(Date.now() + 14 * 86400 * 1000).toISOString().slice(0, 10);
  const futureDeadline = new Date(Date.now() + 8 * 86400 * 1000).toISOString().slice(0, 10);

  const baseTournamentPayload = {
    ownerId: OWNER_UID,
    turfId: TURF_ID,
    turfName: "Gambia Sports Arena",
    turfArea: "Serrekunda",
    name: "Gambia Champions Cup",
    bannerPhoto: "",
    format: "knockout",
    startDate: futureStartDate,
    endDate: futureEndDate,
    registrationDeadline: futureDeadline,
    maxTeams: 16,
    entryFee: 500,
    prizeText: "D15,000",
    rules: "7-a-side knockout, 20 min halves.",
    status: "draft",
    approvedCount: 0,
    pendingCount: 0,
    registeredTeamsCount: 0,
    approvedTeamNames: [],
    createdAt: pastTimestamp(),
    updatedAt: pastTimestamp(),
  };

  // Player & unverified owner CANNOT create tournaments
  await assertFails(aliceDb.collection("tournaments").doc(TOURNAMENT_ID).set({
    ...baseTournamentPayload,
    ownerId: ALICE_UID,
  }));
  await assertFails(pendingOwnerDb.collection("tournaments").doc("t_pending").set({
    ...baseTournamentPayload,
    ownerId: PENDING_OWNER_UID,
    turfId: PENDING_TURF_ID,
  }));
  // Verified owner CANNOT attach tournament to unverified turf
  await assertFails(ownerDb.collection("tournaments").doc("t_unverified_turf").set({
    ...baseTournamentPayload,
    turfId: PENDING_TURF_ID,
  }));
  // Verified owner CANNOT create unsupported format (and CAN create league / groups_knockout)
  await assertFails(ownerDb.collection("tournaments").doc("t_bad_format_blocked").set({
    ...baseTournamentPayload,
    format: "swiss",
  }));
  await assertFails(ownerDb.collection("tournaments").doc("t_bad_gk_1x1").set({
    ...baseTournamentPayload,
    format: "groups_knockout",
    groupCount: 1,
    advancePerGroup: 1,
  }));

  // Verified owner creates DRAFT tournament
  await assertSucceeds(ownerDb.collection("tournaments").doc(TOURNAMENT_ID).set(baseTournamentPayload));

  // Draft is INVISIBLE to players (both get and unfiltered/draft queries fail)
  await assertFails(aliceDb.collection("tournaments").doc(TOURNAMENT_ID).get());
  await assertFails(aliceDb.collection("tournaments").where("status", "==", "draft").get());
  const publicBeforePublish = await assertSucceeds(
    aliceDb.collection("tournaments").where("status", "in", ["open", "ongoing", "completed"]).get()
  );
  if (publicBeforePublish.size !== 0) {
    throw new Error(`Expected 0 visible tournaments while draft, got ${publicBeforePublish.size}`);
  }

  // While 0 teams registered, owner CAN change entryFee and maxTeams
  await assertSucceeds(ownerDb.collection("tournaments").doc(TOURNAMENT_ID).update({
    entryFee: 600,
    maxTeams: 8,
    updatedAt: pastTimestamp(),
  }));

  // Publish updates ONLY status from draft -> open on the same doc
  await assertSucceeds(ownerDb.collection("tournaments").doc(TOURNAMENT_ID).update({
    status: "open",
    updatedAt: pastTimestamp(),
  }));

  // Players can now read the published tournament
  const publicAfterPublish = await assertSucceeds(
    aliceDb.collection("tournaments").where("status", "in", ["open", "ongoing", "completed"]).get()
  );
  if (publicAfterPublish.size !== 1) {
    throw new Error(`Expected 1 open tournament, got ${publicAfterPublish.size}`);
  }

  // Player registers atomically (creates registration doc + increments pendingCount ONLY)
  const regBatch = aliceDb.batch();
  regBatch.set(aliceDb.collection("tournaments").doc(TOURNAMENT_ID).collection("registrations").doc(ALICE_UID), {
    userId: ALICE_UID,
    tournamentId: TOURNAMENT_ID,
    turfId: TURF_ID,
    ownerId: OWNER_UID,
    teamName: "Brikama Warriors",
    captainName: "Drako",
    captainPhone: "+220 770 1122",
    status: "pending",
    paid: false,
    createdAt: pastTimestamp(),
    updatedAt: pastTimestamp(),
  });
  regBatch.update(aliceDb.collection("tournaments").doc(TOURNAMENT_ID), {
    pendingCount: 1,
    updatedAt: pastTimestamp(),
  });
  await assertSucceeds(regBatch.commit());

  // Captain phone privacy: Bob (another player) CANNOT list registrations or get Alice's registration
  await assertFails(bobDb.collection("tournaments").doc(TOURNAMENT_ID).collection("registrations").get());
  await assertFails(bobDb.collection("tournaments").doc(TOURNAMENT_ID).collection("registrations").doc(ALICE_UID).get());

  // Alice can read her own registration; owner can list all registrations
  await assertSucceeds(aliceDb.collection("tournaments").doc(TOURNAMENT_ID).collection("registrations").doc(ALICE_UID).get());
  await assertSucceeds(ownerDb.collection("tournaments").doc(TOURNAMENT_ID).collection("registrations").get());

  // Owner CANNOT change entryFee or maxTeams after a team has registered
  await assertFails(ownerDb.collection("tournaments").doc(TOURNAMENT_ID).update({
    entryFee: 800,
    updatedAt: pastTimestamp(),
  }));
  await assertFails(ownerDb.collection("tournaments").doc(TOURNAMENT_ID).update({
    maxTeams: 16,
    updatedAt: pastTimestamp(),
  }));

  // Owner CAN approve & toggle paid on registration and update approvedCount, pendingCount & approvedTeamNames
  const approveBatch = ownerDb.batch();
  approveBatch.update(ownerDb.collection("tournaments").doc(TOURNAMENT_ID).collection("registrations").doc(ALICE_UID), {
    status: "approved",
    paid: true,
    updatedAt: pastTimestamp(),
  });
  approveBatch.update(ownerDb.collection("tournaments").doc(TOURNAMENT_ID), {
    approvedCount: 1,
    pendingCount: 0,
    registeredTeamsCount: 1,
    approvedTeamNames: ["Brikama Warriors"],
    updatedAt: pastTimestamp(),
  });
  await assertSucceeds(approveBatch.commit());

  // Cancelling IS allowed even after registrations exist, and hides it from player public queries
  await assertSucceeds(ownerDb.collection("tournaments").doc(TOURNAMENT_ID).update({
    status: "cancelled",
    updatedAt: pastTimestamp(),
  }));
  const publicAfterCancel = await assertSucceeds(
    aliceDb.collection("tournaments").where("status", "in", ["open", "ongoing", "completed"]).get()
  );
  if (publicAfterCancel.size !== 0) {
    throw new Error(`Expected 0 public tournaments after cancel, got ${publicAfterCancel.size}`);
  }
});

test("Flexible availability (day_schedules): atomic player booking, no PII, cross-player immutability, pricing/duration/past/closing bounds, and owner delay", async () => {
  const TURF_ID = "turf_flex_arena";
  const tomorrowMs = Date.now() + 2 * 86400 * 1000;
  const tomorrowUtc = new Date(tomorrowMs);
  const FUTURE_DATE = tomorrowUtc.toISOString().slice(0, 10);
  const DAY_START_MS = Date.UTC(
    tomorrowUtc.getUTCFullYear(),
    tomorrowUtc.getUTCMonth(),
    tomorrowUtc.getUTCDate(),
    0,
    0,
    0,
    0
  );

  const yesterdayMs = Date.now() - 2 * 86400 * 1000;
  const YESTERDAY_DATE = new Date(yesterdayMs).toISOString().slice(0, 10);
  const YESTERDAY_START_MS = Date.parse(`${YESTERDAY_DATE}T00:00:00Z`);

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(OWNER_UID).set({
      userId: OWNER_UID,
      role: "owner",
      primaryTurfId: TURF_ID,
      displayName: "Ebrima",
      handle: "@ebrima_turf",
      city: "Serrekunda",
      matchesPlayed: 0,
      wins: 0,
      trophies: 0,
      createdAt: pastTimestamp(),
    });
    // Odd hourly rate (451) + open 08:00..23:00 + maxBookingMinutes = 180 (3h)
    await db.collection("turfs").doc(TURF_ID).set({
      ownerId: OWNER_UID,
      name: "Serrekunda Flex Turf",
      area: "Serrekunda",
      city: "Serrekunda, The Gambia",
      latitude: 13.44,
      longitude: -16.68,
      pricePerHour: 451,
      primaryFormat: "7-a-side",
      amenities: ["7-a-side", "Floodlights"],
      timeSlots: ["08:00-09:00"],
      openTime: "08:00",
      closeTime: "23:00",
      slotMinutes: 60,
      maxBookingMinutes: 180,
      verificationStatus: "verified",
      isOpen: true,
      createdAt: pastTimestamp(),
    });
  });

  const ownerDb = testEnv.authenticatedContext(OWNER_UID, { email: "owner@gm.com", email_verified: true }).firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: "alice@gm.com", email_verified: true }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, { email: "bob@gm.com", email_verified: true }).firestore();

  const aliceScheduleRef = aliceDb.collection("turfs").doc(TURF_ID).collection("day_schedules").doc(FUTURE_DATE);
  const bobScheduleRef = bobDb.collection("turfs").doc(TURF_ID).collection("day_schedules").doc(FUTURE_DATE);
  const ownerScheduleRef = ownerDb.collection("turfs").doc(TURF_ID).collection("day_schedules").doc(FUTURE_DATE);

  // Helper to attempt atomic player booking (day_schedule + turf private booking + user booking + quota doc)
  async function attemptPlayerBook(
    dbClient,
    uid,
    bookingId,
    startMin,
    endMin,
    price,
    extraRangeFields = {},
    overrideDate = FUTURE_DATE,
    overrideDayStart = DAY_START_MS,
    phoneOverride = "+220 711 0001",
    userBookingExtra = {}
  ) {
    const batch = dbClient.batch();
    const durationMin = endMin - startMin;
    const startMs = overrideDayStart + startMin * 60000;
    const endMs = overrideDayStart + endMin * 60000;
    const schedRef = dbClient.collection("turfs").doc(TURF_ID).collection("day_schedules").doc(overrideDate);
    const quotaRef = dbClient.collection("users").doc(uid).collection("quotas").doc("bookings");
    const [snap, quotaSnap] = await Promise.all([schedRef.get(), quotaRef.get()]);
    const existingRanges = snap.exists ? (snap.data().ranges || {}) : {};
    const existingActive = quotaSnap.exists ? (quotaSnap.data().activeBookings || {}) : {};
    const rangeObj = {
      id: bookingId,
      kind: "player",
      status: "booked",
      startMinute: startMin,
      endMinute: endMin,
      startAtMillis: startMs,
      endAtMillis: endMs,
      durationMinutes: durationMin,
      ...extraRangeFields,
    };
    const nextRanges = { ...existingRanges, [bookingId]: rangeObj };
    const schedPayload = {
      date: overrideDate,
      ranges: nextRanges,
      lastChangedRangeId: bookingId,
      updatedAt: pastTimestamp(),
    };
    if (snap.exists) {
      batch.update(schedRef, schedPayload);
    } else {
      batch.set(schedRef, schedPayload);
    }
    const hhMm = (m) => `${String(Math.floor(m / 60)).padStart(2, "0")}:${String(m % 60).padStart(2, "0")}`;
    batch.set(dbClient.collection("turfs").doc(TURF_ID).collection("bookings").doc(bookingId), {
      source: "player",
      playerUserId: uid,
      customerName: uid === ALICE_UID ? "Alice Team" : "Bob Team",
      phone: phoneOverride,
      date: overrideDate,
      startTime: hhMm(startMin),
      endTime: hhMm(endMin),
      hours: durationMin / 60,
      totalPrice: price,
      paymentMethod: "cash",
      paid: false,
      rangeId: bookingId,
      startAtMillis: startMs,
      endAtMillis: endMs,
      durationMinutes: durationMin,
      turfId: TURF_ID,
      ownerId: OWNER_UID,
      status: "confirmed",
      createdAt: pastTimestamp(),
      updatedAt: pastTimestamp(),
    });
    batch.set(dbClient.collection("users").doc(uid).collection("bookings").doc(bookingId), {
      userId: uid,
      turfId: TURF_ID,
      turfName: "Serrekunda Flex Turf",
      turfLocation: "Serrekunda, The Gambia",
      pricePerHour: 451,
      totalPrice: price,
      dateLabel: overrideDate,
      dateIso: overrideDate,
      timeSlot: `${hhMm(startMin)}-${hhMm(endMin)}`,
      startAtMillis: startMs,
      endAtMillis: endMs,
      durationMinutes: durationMin,
      rangeId: bookingId,
      pitchFormat: "7-a-side",
      status: "confirmed",
      createdAt: pastTimestamp(),
      updatedAt: pastTimestamp(),
      ...userBookingExtra,
    });
    const nextQuotaPayload = {
      activeBookings: { ...existingActive, [bookingId]: endMs },
      lastBookingId: bookingId,
      updatedAt: pastTimestamp(),
    };
    if (quotaSnap.exists) {
      batch.update(quotaRef, nextQuotaPayload);
    } else {
      batch.set(quotaRef, nextQuotaPayload);
    }
    return batch.commit();
  }

  // 1. PII guard: customerName or phone inside day_schedules MUST be rejected
  await assertFails(attemptPlayerBook(aliceDb, ALICE_UID, "bk_pii_name", 1020, 1110, 677, { customerName: "Alice" }));
  await assertFails(attemptPlayerBook(aliceDb, ALICE_UID, "bk_pii_phone", 1020, 1110, 677, { phone: "+220 711 0001" }));

  // 2. Wrong price MUST be rejected (90 min * D451/hr = D676.5 -> rounded whole dalasi is D677)
  await assertFails(attemptPlayerBook(aliceDb, ALICE_UID, "bk_wrong_price", 1020, 1110, 676));
  await assertFails(attemptPlayerBook(aliceDb, ALICE_UID, "bk_wrong_price2", 1020, 1110, 100));

  // 3. Too-long duration (> 180 min), too-short (< 60 min), non-30-min step MUST be rejected
  await assertFails(attemptPlayerBook(aliceDb, ALICE_UID, "bk_too_long", 600, 840, 1804)); // 240 min > max 180
  await assertFails(attemptPlayerBook(aliceDb, ALICE_UID, "bk_too_short", 600, 630, 226)); // 30 min < 60
  await assertFails(attemptPlayerBook(aliceDb, ALICE_UID, "bk_bad_step", 615, 675, 451)); // 10:15 start not 30-min step

  // 4. Booking past closing time (23:00 = 1380 min) or past midnight MUST be rejected
  await assertFails(attemptPlayerBook(aliceDb, ALICE_UID, "bk_past_close", 1320, 1410, 677)); // 22:00-23:30 > 23:00
  await assertFails(attemptPlayerBook(aliceDb, ALICE_UID, "bk_past_midnight", 1380, 1470, 677)); // 23:00-24:30 > 24:00

  // 5. Past start time MUST be rejected
  await assertFails(attemptPlayerBook(aliceDb, ALICE_UID, "bk_past_time", 600, 660, 451, {}, YESTERDAY_DATE, YESTERDAY_START_MS));

  // 6. Valid atomic player booking (17:00-18:30, 90 min @ D451/hr = D677) SUCCEEDS
  await assertSucceeds(attemptPlayerBook(aliceDb, ALICE_UID, "bk_alice_1", 1020, 1110, 677));

  // 7. Players CAN read day_schedules (no PII), CANNOT list or get /turfs/{turfId}/bookings
  const bobReadSched = await assertSucceeds(bobScheduleRef.get());
  const aliceEntry = bobReadSched.data().ranges["bk_alice_1"];
  if (!aliceEntry || aliceEntry.customerName !== undefined || aliceEntry.phone !== undefined) {
    throw new Error("day_schedules must exist without customerName or phone");
  }
  await assertFails(bobDb.collection("turfs").doc(TURF_ID).collection("bookings").get());
  await assertFails(bobDb.collection("turfs").doc(TURF_ID).collection("bookings").doc("bk_alice_1").get());
  await assertFails(aliceDb.collection("turfs").doc(TURF_ID).collection("bookings").doc("bk_alice_1").get());

  // 8. Bob CANNOT modify or delete Alice's range in day_schedules
  const rangesWithAliceModified = {
    ...bobReadSched.data().ranges,
    bk_alice_1: {
      ...aliceEntry,
      status: "cancelled",
    },
  };
  await assertFails(bobScheduleRef.update({
    date: FUTURE_DATE,
    ranges: rangesWithAliceModified,
    lastChangedRangeId: "bk_alice_1",
    updatedAt: pastTimestamp(),
  }));
  await assertFails(bobScheduleRef.update({
    date: FUTURE_DATE,
    ranges: {},
    lastChangedRangeId: "bk_alice_1",
    updatedAt: pastTimestamp(),
  }));
  // Even when adding Bob's own booking, modifying Alice's existing range alongside it MUST fail
  await assertFails(bobScheduleRef.update({
    date: FUTURE_DATE,
    ranges: {
      ...rangesWithAliceModified,
      bk_bob_sneaky: {
        id: "bk_bob_sneaky",
        kind: "player",
        status: "booked",
        startMinute: 1140,
        endMinute: 1200,
        startAtMillis: DAY_START_MS + 1140 * 60000,
        endAtMillis: DAY_START_MS + 1200 * 60000,
        durationMinutes: 60,
      },
    },
    lastChangedRangeId: "bk_bob_sneaky",
    updatedAt: pastTimestamp(),
  }));

  // 9. Bob CAN cleanly add his own non-overlapping booking (18:30-19:30, 60 min @ D451 = D451)
  await assertSucceeds(attemptPlayerBook(bobDb, BOB_UID, "bk_bob_1", 1110, 1170, 451));

  // 10. Verified owner CAN read private /turfs/{turfId}/bookings AND delay Bob's booking when extending/starting Alice's session
  await assertSucceeds(ownerDb.collection("turfs").doc(TURF_ID).collection("bookings").get());
  const ownerSchedSnap = await assertSucceeds(ownerScheduleRef.get());
  const ownerRanges = ownerSchedSnap.data().ranges;
  const delayBatch = ownerDb.batch();
  delayBatch.update(ownerScheduleRef, {
    date: FUTURE_DATE,
    ranges: {
      ...ownerRanges,
      bk_alice_1: {
        ...ownerRanges["bk_alice_1"],
        status: "in_progress",
        startMinute: 1020,
        endMinute: 1140,
        startAtMillis: DAY_START_MS + 1020 * 60000,
        endAtMillis: DAY_START_MS + 1140 * 60000,
        durationMinutes: 120,
        startedAt: pastTimestamp(),
        endsAt: new Date(DAY_START_MS + 1140 * 60000),
      },
      bk_bob_1: {
        ...ownerRanges["bk_bob_1"],
        startMinute: 1140,
        endMinute: 1200,
        startAtMillis: DAY_START_MS + 1140 * 60000,
        endAtMillis: DAY_START_MS + 1200 * 60000,
        durationMinutes: 60,
        delayedFromMillis: DAY_START_MS + 1110 * 60000,
      },
    },
    lastChangedRangeId: "bk_alice_1",
    secondaryChangedRangeId: "bk_bob_1",
    updatedAt: pastTimestamp(),
  });
  delayBatch.update(ownerDb.collection("turfs").doc(TURF_ID).collection("bookings").doc("bk_bob_1"), {
    startTime: "19:00",
    endTime: "20:00",
    startAtMillis: DAY_START_MS + 1140 * 60000,
    endAtMillis: DAY_START_MS + 1200 * 60000,
    originalStartAtMillis: DAY_START_MS + 1110 * 60000,
    wasDelayed: true,
    delayReason: "Previous match ran overtime; shifted from 18:30 to 19:00 GMT.",
    updatedAt: pastTimestamp(),
  });
  delayBatch.update(ownerDb.collection("users").doc(BOB_UID).collection("bookings").doc("bk_bob_1"), {
    timeSlot: "19:00-20:00",
    startAtMillis: DAY_START_MS + 1140 * 60000,
    endAtMillis: DAY_START_MS + 1200 * 60000,
    originalStartAtMillis: DAY_START_MS + 1110 * 60000,
    wasDelayed: true,
    delayReason: "Previous match ran overtime; shifted from 18:30 to 19:00 GMT.",
    updatedAt: pastTimestamp(),
  });
  await assertSucceeds(delayBatch.commit());

  // Verify Bob sees the delay on his /users/{bob}/bookings doc without accessing /turfs/{id}/bookings
  const bobOwnBooking = await assertSucceeds(bobDb.collection("users").doc(BOB_UID).collection("bookings").doc("bk_bob_1").get());
  if (!bobOwnBooking.data().wasDelayed || bobOwnBooking.data().timeSlot !== "19:00-20:00") {
    throw new Error("Expected Bob to see delayed booking update in his own bookings doc");
  }

  // 11. Owner CANNOT push a range past closeTime (23:00) either
  await assertFails(ownerScheduleRef.update({
    date: FUTURE_DATE,
    ranges: {
      ...ownerRanges,
      walkin_late: {
        id: "walkin_late",
        kind: "walk_in",
        status: "booked",
        startMinute: 1350,
        endMinute: 1410,
        startAtMillis: DAY_START_MS + 1350 * 60000,
        endAtMillis: DAY_START_MS + 1410 * 60000,
        durationMinutes: 60,
      },
    },
    lastChangedRangeId: "walkin_late",
    updatedAt: pastTimestamp(),
  }));

  // 12. Bob CAN self-cancel ONLY his own booked range atomically (and frees quota in the same batch)
  const bobSnapAfterDelay = await assertSucceeds(bobScheduleRef.get());
  const bobQuotaRef = bobDb.collection("users").doc(BOB_UID).collection("quotas").doc("bookings");
  const bobCancelBatch = bobDb.batch();
  bobCancelBatch.update(bobScheduleRef, {
    date: FUTURE_DATE,
    ranges: {
      ...bobSnapAfterDelay.data().ranges,
      bk_bob_1: {
        ...bobSnapAfterDelay.data().ranges["bk_bob_1"],
        status: "cancelled",
      },
    },
    lastChangedRangeId: "bk_bob_1",
    updatedAt: pastTimestamp(),
  });
  bobCancelBatch.update(bobDb.collection("turfs").doc(TURF_ID).collection("bookings").doc("bk_bob_1"), {
    status: "cancelled",
    cancelledBy: "player",
    cancelReason: "Cancelled by player",
    updatedAt: pastTimestamp(),
  });
  bobCancelBatch.update(bobDb.collection("users").doc(BOB_UID).collection("bookings").doc("bk_bob_1"), {
    status: "cancelled",
    cancelledBy: "player",
    cancelReason: "Cancelled by player",
    updatedAt: pastTimestamp(),
  });
  bobCancelBatch.update(bobQuotaRef, {
    activeBookings: {},
    lastBookingId: "none",
    updatedAt: pastTimestamp(),
  });
  await assertSucceeds(bobCancelBatch.commit());
});

test("Booking quota (max 2), atomic cancel quota free, owner cancel unlock, cross-player/turf isolation, and phone privacy", async () => {
  const TURF_ID = "turf_quota_1";
  const OTHER_TURF_ID = "turf_quota_2";
  const OTHER_OWNER_UID = "other_turf_owner_777";

  const futureDate = new Date(Date.now() + 3 * 86400 * 1000).toISOString().slice(0, 10);
  const dayStartMs = Date.parse(`${futureDate}T00:00:00Z`);

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(OWNER_UID).set({
      userId: OWNER_UID,
      role: "owner",
      primaryTurfId: TURF_ID,
      displayName: "Main Owner",
      handle: "@main_owner",
      city: "Serrekunda",
      matchesPlayed: 0,
      wins: 0,
      trophies: 0,
      createdAt: pastTimestamp(),
    });
    await db.collection("users").doc(OTHER_OWNER_UID).set({
      userId: OTHER_OWNER_UID,
      role: "owner",
      primaryTurfId: OTHER_TURF_ID,
      displayName: "Other Owner",
      handle: "@other_owner",
      city: "Bakau",
      matchesPlayed: 0,
      wins: 0,
      trophies: 0,
      createdAt: pastTimestamp(),
    });
    await db.collection("turfs").doc(TURF_ID).set({
      ownerId: OWNER_UID,
      name: "Quota Arena",
      area: "Serrekunda",
      city: "Serrekunda, The Gambia",
      latitude: 13.44,
      longitude: -16.68,
      pricePerHour: 500,
      primaryFormat: "7-a-side",
      amenities: ["Floodlights"],
      timeSlots: ["08:00-09:00"],
      openTime: "08:00",
      closeTime: "23:00",
      slotMinutes: 60,
      maxBookingMinutes: 180,
      verificationStatus: "verified",
      isOpen: true,
      createdAt: pastTimestamp(),
    });
    await db.collection("turfs").doc(OTHER_TURF_ID).set({
      ownerId: OTHER_OWNER_UID,
      name: "Bakau Turf",
      area: "Bakau",
      city: "Bakau, The Gambia",
      latitude: 13.47,
      longitude: -16.68,
      pricePerHour: 400,
      primaryFormat: "5-a-side",
      amenities: ["Floodlights"],
      timeSlots: ["08:00-09:00"],
      openTime: "08:00",
      closeTime: "23:00",
      slotMinutes: 60,
      maxBookingMinutes: 180,
      verificationStatus: "verified",
      isOpen: true,
      createdAt: pastTimestamp(),
    });
  });

  const ownerDb = testEnv.authenticatedContext(OWNER_UID, { email: "owner@gm.com", email_verified: true }).firestore();
  const otherOwnerDb = testEnv.authenticatedContext(OTHER_OWNER_UID, { email: "other@gm.com", email_verified: true }).firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: "alice@gm.com", email_verified: true }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, { email: "bob@gm.com", email_verified: true }).firestore();

  const hhMm = (m) => `${String(Math.floor(m / 60)).padStart(2, "0")}:${String(m % 60).padStart(2, "0")}`;

  async function bookSlot(dbClient, uid, bookingId, startMin, endMin, options = {}) {
    const { phone = "+220 777 8899", rangeExtra = {}, userBookingExtra = {}, skipQuotaUpdate = false } = options;
    const batch = dbClient.batch();
    const startMs = dayStartMs + startMin * 60000;
    const endMs = dayStartMs + endMin * 60000;
    const durationMin = endMin - startMin;
    const price = Math.round((durationMin * 500) / 60);
    const schedRef = dbClient.collection("turfs").doc(TURF_ID).collection("day_schedules").doc(futureDate);
    const quotaRef = dbClient.collection("users").doc(uid).collection("quotas").doc("bookings");
    const [schedSnap, quotaSnap] = await Promise.all([schedRef.get(), quotaRef.get()]);
    const existingRanges = schedSnap.exists ? (schedSnap.data().ranges || {}) : {};
    const existingActive = quotaSnap.exists ? (quotaSnap.data().activeBookings || {}) : {};

    const schedPayload = {
      date: futureDate,
      ranges: {
        ...existingRanges,
        [bookingId]: {
          id: bookingId,
          kind: "player",
          status: "booked",
          startMinute: startMin,
          endMinute: endMin,
          startAtMillis: startMs,
          endAtMillis: endMs,
          durationMinutes: durationMin,
          ...rangeExtra,
        },
      },
      lastChangedRangeId: bookingId,
      updatedAt: pastTimestamp(),
    };
    if (schedSnap.exists) batch.update(schedRef, schedPayload);
    else batch.set(schedRef, schedPayload);

    batch.set(dbClient.collection("turfs").doc(TURF_ID).collection("bookings").doc(bookingId), {
      source: "player",
      playerUserId: uid,
      customerName: "Alice FC",
      phone,
      date: futureDate,
      startTime: hhMm(startMin),
      endTime: hhMm(endMin),
      hours: durationMin / 60,
      totalPrice: price,
      paymentMethod: "cash",
      paid: false,
      rangeId: bookingId,
      startAtMillis: startMs,
      endAtMillis: endMs,
      durationMinutes: durationMin,
      turfId: TURF_ID,
      ownerId: OWNER_UID,
      status: "confirmed",
      createdAt: pastTimestamp(),
      updatedAt: pastTimestamp(),
    });

    batch.set(dbClient.collection("users").doc(uid).collection("bookings").doc(bookingId), {
      userId: uid,
      turfId: TURF_ID,
      turfName: "Quota Arena",
      turfLocation: "Serrekunda, The Gambia",
      pricePerHour: 500,
      totalPrice: price,
      dateLabel: futureDate,
      dateIso: futureDate,
      timeSlot: `${hhMm(startMin)}-${hhMm(endMin)}`,
      startAtMillis: startMs,
      endAtMillis: endMs,
      durationMinutes: durationMin,
      rangeId: bookingId,
      pitchFormat: "7-a-side",
      status: "confirmed",
      createdAt: pastTimestamp(),
      updatedAt: pastTimestamp(),
      ...userBookingExtra,
    });

    if (!skipQuotaUpdate) {
      const nextQuota = {
        activeBookings: { ...existingActive, [bookingId]: endMs },
        lastBookingId: bookingId,
        updatedAt: pastTimestamp(),
      };
      if (quotaSnap.exists) batch.update(quotaRef, nextQuota);
      else batch.set(quotaRef, nextQuota);
    }

    return batch.commit();
  }

  // 1. Phone privacy & requirement checks:
  // Missing / too-short phone in private booking rejected
  await assertFails(bookSlot(aliceDb, ALICE_UID, "bk_short_phone", 600, 660, { phone: "12" }));
  // Phone in day_schedules rejected
  await assertFails(bookSlot(aliceDb, ALICE_UID, "bk_sched_phone", 600, 660, { rangeExtra: { phone: "+220 777 8899" } }));
  // Phone in users/{uid}/bookings rejected
  await assertFails(bookSlot(aliceDb, ALICE_UID, "bk_user_phone", 600, 660, { userBookingExtra: { phone: "+220 777 8899" } }));

  // 2. Alice makes 2 active confirmed bookings (both succeed)
  await assertSucceeds(bookSlot(aliceDb, ALICE_UID, "bk_a1", 600, 660));
  await assertSucceeds(bookSlot(aliceDb, ALICE_UID, "bk_a2", 720, 780));

  // Verify phone is only in private turf booking, NOT in day_schedules or users/{uid}/bookings
  const schedCheck = await assertSucceeds(aliceDb.collection("turfs").doc(TURF_ID).collection("day_schedules").doc(futureDate).get());
  const userBkCheck = await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("bookings").doc("bk_a1").get());
  if (schedCheck.data().ranges["bk_a1"].phone !== undefined || userBkCheck.data().phone !== undefined) {
    throw new Error("Phone must never appear in day_schedules or users/{uid}/bookings");
  }

  // 3. A 3rd active booking for Alice MUST be rejected (quota cap = 2; also bypassing quota write rejected)
  await assertFails(bookSlot(aliceDb, ALICE_UID, "bk_a3_over_quota", 840, 900));
  await assertFails(bookSlot(aliceDb, ALICE_UID, "bk_a3_bypass", 840, 900, { skipQuotaUpdate: true }));

  // 4. Cross-player & cross-turf isolation:
  // Bob CANNOT alter Alice's quota doc or cancel Alice's booking
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("quotas").doc("bookings").update({
    activeBookings: {},
    lastBookingId: "none",
    updatedAt: pastTimestamp(),
  }));
  await assertFails(bobDb.collection("turfs").doc(TURF_ID).collection("bookings").doc("bk_a1").update({
    status: "cancelled",
    cancelledBy: "player",
    updatedAt: pastTimestamp(),
  }));
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("bookings").doc("bk_a1").update({
    status: "cancelled",
    cancelledBy: "player",
    updatedAt: pastTimestamp(),
  }));

  // Owner of a DIFFERENT turf CANNOT cancel or mark no-show at TURF_ID
  await assertFails(otherOwnerDb.collection("turfs").doc(TURF_ID).collection("bookings").doc("bk_a1").update({
    status: "cancelled",
    cancelledBy: "owner",
    cancelReason: "Fake cancel",
    updatedAt: pastTimestamp(),
  }));
  await assertFails(otherOwnerDb.collection("users").doc(ALICE_UID).collection("bookings").doc("bk_a1").update({
    status: "cancelled",
    cancelledBy: "owner",
    cancelReason: "Fake cancel",
    updatedAt: pastTimestamp(),
  }));
  await assertFails(otherOwnerDb.collection("turfs").doc(TURF_ID).collection("day_schedules").doc(futureDate).update({
    date: futureDate,
    ranges: {
      ...schedCheck.data().ranges,
      bk_a1: { ...schedCheck.data().ranges["bk_a1"], status: "cancelled" },
    },
    lastChangedRangeId: "bk_a1",
    updatedAt: pastTimestamp(),
  }));

  // 5. Alice cancelling bk_a1 MUST free quota in the same batch (and fails if quota is NOT updated)
  const badCancelBatch = aliceDb.batch();
  badCancelBatch.update(aliceDb.collection("turfs").doc(TURF_ID).collection("day_schedules").doc(futureDate), {
    date: futureDate,
    ranges: {
      ...schedCheck.data().ranges,
      bk_a1: { ...schedCheck.data().ranges["bk_a1"], status: "cancelled" },
    },
    lastChangedRangeId: "bk_a1",
    updatedAt: pastTimestamp(),
  });
  badCancelBatch.update(aliceDb.collection("turfs").doc(TURF_ID).collection("bookings").doc("bk_a1"), {
    status: "cancelled",
    cancelledBy: "player",
    cancelReason: "Changed plans",
    updatedAt: pastTimestamp(),
  });
  badCancelBatch.update(aliceDb.collection("users").doc(ALICE_UID).collection("bookings").doc("bk_a1"), {
    status: "cancelled",
    cancelledBy: "player",
    cancelReason: "Changed plans",
    updatedAt: pastTimestamp(),
  });
  await assertFails(badCancelBatch.commit());

  const aliceQuotaSnap = await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("quotas").doc("bookings").get());
  const remainingAfterPlayerCancel = { ...aliceQuotaSnap.data().activeBookings };
  delete remainingAfterPlayerCancel["bk_a1"];

  const goodPlayerCancelBatch = aliceDb.batch();
  goodPlayerCancelBatch.update(aliceDb.collection("turfs").doc(TURF_ID).collection("day_schedules").doc(futureDate), {
    date: futureDate,
    ranges: {
      ...schedCheck.data().ranges,
      bk_a1: { ...schedCheck.data().ranges["bk_a1"], status: "cancelled" },
    },
    lastChangedRangeId: "bk_a1",
    updatedAt: pastTimestamp(),
  });
  goodPlayerCancelBatch.update(aliceDb.collection("turfs").doc(TURF_ID).collection("bookings").doc("bk_a1"), {
    status: "cancelled",
    cancelledBy: "player",
    cancelReason: "Changed plans",
    updatedAt: pastTimestamp(),
  });
  goodPlayerCancelBatch.update(aliceDb.collection("users").doc(ALICE_UID).collection("bookings").doc("bk_a1"), {
    status: "cancelled",
    cancelledBy: "player",
    cancelReason: "Changed plans",
    updatedAt: pastTimestamp(),
  });
  goodPlayerCancelBatch.update(aliceDb.collection("users").doc(ALICE_UID).collection("quotas").doc("bookings"), {
    activeBookings: remainingAfterPlayerCancel,
    lastBookingId: "none",
    updatedAt: pastTimestamp(),
  });
  await assertSucceeds(goodPlayerCancelBatch.commit());

  // Now Alice can immediately book bk_a3 (bringing active count back to 2: bk_a2 + bk_a3)
  await assertSucceeds(bookSlot(aliceDb, ALICE_UID, "bk_a3", 840, 900));

  // 6. Owner cancels bk_a2 (day_schedule + turf private booking + user's booking in ONE batch);
  //    Alice prunes bk_a2 from her quota and can book again!
  const schedBeforeOwnerCancel = await assertSucceeds(ownerDb.collection("turfs").doc(TURF_ID).collection("day_schedules").doc(futureDate).get());
  const ownerCancelBatch = ownerDb.batch();
  ownerCancelBatch.update(ownerDb.collection("turfs").doc(TURF_ID).collection("day_schedules").doc(futureDate), {
    date: futureDate,
    ranges: {
      ...schedBeforeOwnerCancel.data().ranges,
      bk_a2: { ...schedBeforeOwnerCancel.data().ranges["bk_a2"], status: "cancelled" },
    },
    lastChangedRangeId: "bk_a2",
    updatedAt: pastTimestamp(),
  });
  ownerCancelBatch.update(ownerDb.collection("turfs").doc(TURF_ID).collection("bookings").doc("bk_a2"), {
    status: "cancelled",
    cancelledBy: "owner",
    cancelReason: "Heavy rain",
    updatedAt: pastTimestamp(),
  });
  ownerCancelBatch.update(ownerDb.collection("users").doc(ALICE_UID).collection("bookings").doc("bk_a2"), {
    status: "cancelled",
    cancelledBy: "owner",
    cancelReason: "Heavy rain",
    updatedAt: pastTimestamp(),
  });
  await assertSucceeds(ownerCancelBatch.commit());

  // Alice sees "Cancelled by the turf" metadata on her booking
  const aliceCancelledView = await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("bookings").doc("bk_a2").get());
  if (aliceCancelledView.data().cancelledBy !== "owner" || aliceCancelledView.data().cancelReason !== "Heavy rain") {
    throw new Error("Expected player to see owner cancelReason and cancelledBy");
  }

  // Alice cleans freed quota entry (simulating cleanupFreedBookingQuota) and books bk_a4
  const aliceQuotaBeforePrune = await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("quotas").doc("bookings").get());
  const prunedActive = { ...aliceQuotaBeforePrune.data().activeBookings };
  delete prunedActive["bk_a2"];
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("quotas").doc("bookings").update({
    activeBookings: prunedActive,
    lastBookingId: "none",
    updatedAt: pastTimestamp(),
  }));

  await assertSucceeds(bookSlot(aliceDb, ALICE_UID, "bk_a4", 960, 1020));
});

test("Challenges: server-verified turf & team flags, 30-day & future bounds, max-3 quota + atomic cancel free, contact privacy, host cancel accepted, and post-kickoff completion", async () => {
  const TURF_ID = "turf_paradise_ch";
  const PENDING_TURF_ID = "turf_pending_ch";

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(OWNER_UID).set({
      userId: OWNER_UID,
      role: "owner",
      primaryTurfId: TURF_ID,
      displayName: "Modou",
      handle: "@modou",
      city: "Serrekunda",
      matchesPlayed: 0,
      wins: 0,
      trophies: 0,
      createdAt: pastTimestamp(),
    });
    await db.collection("turfs").doc(TURF_ID).set({
      ownerId: OWNER_UID,
      name: "Paradise Turf",
      area: "Serrekunda",
      city: "Serrekunda, The Gambia",
      latitude: 13.4383,
      longitude: -16.6781,
      pricePerHour: 450,
      primaryFormat: "7-a-side",
      amenities: ["7-a-side", "Floodlights"],
      timeSlots: ["16:00-17:00"],
      verificationStatus: "verified",
      isOpen: true,
      createdAt: pastTimestamp(),
    });
    await db.collection("turfs").doc(PENDING_TURF_ID).set({
      ownerId: OWNER_UID,
      name: "Pending Pitch",
      area: "Brikama",
      city: "Brikama, The Gambia",
      latitude: 13.271,
      longitude: -16.649,
      pricePerHour: 350,
      primaryFormat: "5-a-side",
      amenities: ["5-a-side"],
      timeSlots: ["16:00-17:00"],
      verificationStatus: "pending",
      isOpen: true,
      createdAt: pastTimestamp(),
    });
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: "alice@gm.com", email_verified: true }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, { email: "bob@gm.com", email_verified: true }).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID, { email: "charlie@gm.com", email_verified: true }).firestore();

  const futureMs = Date.now() + 2 * 86400 * 1000;
  const sixtyDaysMs = Date.now() + 60 * 86400 * 1000;
  const pastMs = Date.now() - 60 * 1000;

  async function createChallenge(dbClient, uid, challengeId, overrides = {}, options = {}) {
    const {
      skipContact = false,
      skipQuota = false,
      contactOverrides = {},
    } = options;
    const batch = dbClient.batch();
    const quotaRef = dbClient.collection("challenge_quotas").doc(uid);
    const quotaSnap = await quotaRef.get();
    const existingActive = quotaSnap.exists ? (quotaSnap.data().activeChallenges || {}) : {};
    const scheduledAtMillis = overrides.scheduledAtMillis !== undefined ? overrides.scheduledAtMillis : futureMs;
    const payload = Object.fromEntries(
      Object.entries({
        hostUserId: uid,
        hostTeamName: uid === ALICE_UID ? "Young Stars FC" : "Bakau United",
        hostCaptainName: uid === ALICE_UID ? "Lamin Sarr" : "Ebrima Jallow",
        hostTeamVerified: false,
        format: "7-a-side",
        whereType: "turf",
        turfId: TURF_ID,
        turfName: "Paradise Turf",
        turfVerified: true,
        area: "Serrekunda",
        latitude: 13.4383,
        longitude: -16.6781,
        pitchPricePerHour: 450,
        feeRule: "loser_pays",
        scheduledAtMillis,
        scheduleLabel: "Today, 6:00 PM",
        note: "We are ready, who is brave enough?",
        status: "open",
        createdAt: pastTimestamp(),
        updatedAt: pastTimestamp(),
        ...overrides,
      }).filter(([, v]) => v !== undefined)
    );
    const chRef = dbClient.collection("challenges").doc(challengeId);
    batch.set(chRef, payload);

    if (!skipContact) {
      batch.set(chRef.collection("contacts").doc("host"), {
        userId: uid,
        teamName: payload.hostTeamName,
        captainName: payload.hostCaptainName,
        phone: "+220 777 1234",
        createdAt: pastTimestamp(),
        ...contactOverrides,
      });
    }

    if (!skipQuota) {
      const nextQuota = {
        activeChallenges: { ...existingActive, [challengeId]: scheduledAtMillis },
        lastChallengeId: challengeId,
        updatedAt: pastTimestamp(),
      };
      if (quotaSnap.exists) batch.update(quotaRef, nextQuota);
      else batch.set(quotaRef, nextQuota);
    }

    return batch.commit();
  }

  // 1. Spoofing & validation rejections:
  // Fake hostTeamVerified: true -> REJECTED
  await assertFails(createChallenge(aliceDb, ALICE_UID, "ch_fake_team_verified", { hostTeamVerified: true }));
  // Fake turfName -> REJECTED
  await assertFails(createChallenge(aliceDb, ALICE_UID, "ch_fake_turf_name", { turfName: "Fake Arena" }));
  // Wrong pitchPricePerHour -> REJECTED
  await assertFails(createChallenge(aliceDb, ALICE_UID, "ch_wrong_price", { pitchPricePerHour: 100 }));
  // Unverified (pending) turf -> REJECTED
  await assertFails(createChallenge(aliceDb, ALICE_UID, "ch_pending_turf", {
    turfId: PENDING_TURF_ID,
    turfName: "Pending Pitch",
    area: "Brikama",
    latitude: 13.271,
    longitude: -16.649,
    pitchPricePerHour: 350,
  }));
  // Area challenge with fake turfVerified: true -> REJECTED
  await assertFails(createChallenge(aliceDb, ALICE_UID, "ch_fake_area_verified", {
    whereType: "area",
    turfVerified: true,
    turfId: undefined,
    turfName: undefined,
    pitchPricePerHour: undefined,
  }));
  // Phone number leaked onto public /challenges doc -> REJECTED
  await assertFails(createChallenge(aliceDb, ALICE_UID, "ch_phone_leak", { phone: "+220 777 1234" }));
  // Date 60 days ahead -> REJECTED
  await assertFails(createChallenge(aliceDb, ALICE_UID, "ch_60_days", { scheduledAtMillis: sixtyDaysMs }));
  // Past scheduledAtMillis -> REJECTED
  await assertFails(createChallenge(aliceDb, ALICE_UID, "ch_past", { scheduledAtMillis: pastMs }));
  // Missing private host contact or quota -> REJECTED
  await assertFails(createChallenge(aliceDb, ALICE_UID, "ch_no_contact", {}, { skipContact: true }));
  await assertFails(createChallenge(aliceDb, ALICE_UID, "ch_no_quota", {}, { skipQuota: true }));

  // Valid area-only challenge needs explicit deletion of turf-only fields:
  const areaBatch = aliceDb.batch();
  areaBatch.set(aliceDb.collection("challenges").doc("ch_area_ok"), {
    hostUserId: ALICE_UID,
    hostTeamName: "Young Stars FC",
    hostCaptainName: "Lamin Sarr",
    hostTeamVerified: false,
    format: "5-a-side",
    whereType: "area",
    area: "Brikama",
    turfVerified: false,
    feeRule: "split",
    scheduledAtMillis: futureMs,
    scheduleLabel: "Tomorrow, 5:00 PM",
    status: "open",
    createdAt: pastTimestamp(),
    updatedAt: pastTimestamp(),
  });
  areaBatch.set(aliceDb.collection("challenges").doc("ch_area_ok").collection("contacts").doc("host"), {
    userId: ALICE_UID,
    teamName: "Young Stars FC",
    captainName: "Lamin Sarr",
    phone: "+220 777 1234",
    createdAt: pastTimestamp(),
  });
  areaBatch.set(aliceDb.collection("challenge_quotas").doc(ALICE_UID), {
    activeChallenges: { ch_area_ok: futureMs },
    lastChallengeId: "ch_area_ok",
    updatedAt: pastTimestamp(),
  });
  await assertSucceeds(areaBatch.commit());

  // 2. Max 3 open challenges quota + atomic host cancel freeing:
  await assertSucceeds(createChallenge(aliceDb, ALICE_UID, "ch_open_2"));
  await assertSucceeds(createChallenge(aliceDb, ALICE_UID, "ch_open_3"));
  // 4th open challenge REJECTED
  await assertFails(createChallenge(aliceDb, ALICE_UID, "ch_open_4_blocked"));

  // Cancelling ch_area_ok WITHOUT freeing quota MUST FAIL
  await assertFails(aliceDb.collection("challenges").doc("ch_area_ok").update({
    status: "cancelled",
    cancelledBy: "host",
    updatedAt: pastTimestamp(),
  }));

  // Cancelling ch_area_ok WITH quota free in the SAME batch SUCCEEDS and unlocks a new slot
  const quotaBeforeCancel = await assertSucceeds(aliceDb.collection("challenge_quotas").doc(ALICE_UID).get());
  const nextActiveAfterCancel = { ...quotaBeforeCancel.data().activeChallenges };
  delete nextActiveAfterCancel["ch_area_ok"];
  const cancelOpenBatch = aliceDb.batch();
  cancelOpenBatch.update(aliceDb.collection("challenges").doc("ch_area_ok"), {
    status: "cancelled",
    cancelledBy: "host",
    updatedAt: pastTimestamp(),
  });
  cancelOpenBatch.update(aliceDb.collection("challenge_quotas").doc(ALICE_UID), {
    activeChallenges: nextActiveAfterCancel,
    lastChallengeId: "none",
    updatedAt: pastTimestamp(),
  });
  await assertSucceeds(cancelOpenBatch.commit());

  // Now Alice can post a new challenge with kickoff in ~2.5s for completion timing test
  const soonKickoffMs = Date.now() + 2600;
  await assertSucceeds(createChallenge(aliceDb, ALICE_UID, "ch_soon_1", { scheduledAtMillis: soonKickoffMs }));

  // 3. Contact phone privacy BEFORE acceptance:
  // While open, Bob & Charlie CANNOT get or list contacts/host; Alice (host) CAN get contacts/host
  await assertSucceeds(aliceDb.collection("challenges").doc("ch_open_2").collection("contacts").doc("host").get());
  await assertFails(bobDb.collection("challenges").doc("ch_open_2").collection("contacts").doc("host").get());
  await assertFails(charlieDb.collection("challenges").doc("ch_open_2").collection("contacts").doc("host").get());
  await assertFails(aliceDb.collection("challenges").doc("ch_open_2").collection("contacts").get());

  // 4. Accepting flow, self-accept block, double-accept block, and post-accept contact privacy:
  // Host cannot accept own challenge
  const selfAcceptBatch = aliceDb.batch();
  selfAcceptBatch.update(aliceDb.collection("challenges").doc("ch_open_2"), {
    status: "accepted",
    acceptedByUserId: ALICE_UID,
    acceptedTeamName: "Self FC",
    acceptedCaptainName: "Lamin",
    acceptedAt: pastTimestamp(),
    updatedAt: pastTimestamp(),
  });
  selfAcceptBatch.set(aliceDb.collection("challenges").doc("ch_open_2").collection("contacts").doc("accepted"), {
    userId: ALICE_UID,
    teamName: "Self FC",
    captainName: "Lamin",
    phone: "+220 777 0000",
    createdAt: pastTimestamp(),
  });
  await assertFails(selfAcceptBatch.commit());

  async function acceptChallenge(dbClient, uid, challengeId, teamName, phone) {
    const chRef = dbClient.collection("challenges").doc(challengeId);
    const batch = dbClient.batch();
    batch.update(chRef, {
      status: "accepted",
      acceptedByUserId: uid,
      acceptedTeamName: teamName,
      acceptedCaptainName: uid === BOB_UID ? "Bob Captain" : "Charlie Captain",
      acceptedAt: pastTimestamp(),
      updatedAt: pastTimestamp(),
    });
    batch.set(chRef.collection("contacts").doc("accepted"), {
      userId: uid,
      teamName,
      captainName: uid === BOB_UID ? "Bob Captain" : "Charlie Captain",
      phone,
      createdAt: pastTimestamp(),
    });
    return batch.commit();
  }

  // Bob accepts ch_open_2, ch_open_3, and ch_soon_1
  await assertSucceeds(acceptChallenge(bobDb, BOB_UID, "ch_open_2", "Kotu Strikers", "+220 701 9988"));
  await assertSucceeds(acceptChallenge(bobDb, BOB_UID, "ch_open_3", "Kotu Strikers", "+220 701 9988"));
  await assertSucceeds(acceptChallenge(bobDb, BOB_UID, "ch_soon_1", "Kotu Strikers", "+220 701 9988"));

  // Double accept by Charlie REJECTED
  await assertFails(acceptChallenge(charlieDb, CHARLIE_UID, "ch_open_2", "Banjul Hawks", "+220 799 1111"));

  // Bounded feed queries for 3rd player (Charlie):
  // 1) Open future challenges + 2) Accepted challenges from last 10 minutes (limit 50), while old accepted (>10m ago) NEVER load
  const oldAcceptedAt = new Date(Date.now() - 15 * 60 * 1000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("challenges").doc("ch_old_accepted").set({
      hostUserId: ALICE_UID,
      hostTeamName: "Old Stars FC",
      hostCaptainName: "Lamin Sarr",
      hostTeamVerified: false,
      format: "7-a-side",
      whereType: "area",
      area: "Brikama",
      turfVerified: false,
      feeRule: "split",
      scheduledAtMillis: futureMs,
      scheduleLabel: "Tomorrow, 6:00 PM",
      status: "accepted",
      acceptedByUserId: BOB_UID,
      acceptedTeamName: "Old Opponents FC",
      acceptedCaptainName: "Bob Captain",
      acceptedAt: oldAcceptedAt,
      createdAt: pastTimestamp(),
      updatedAt: pastTimestamp(),
    });
  });

  const queryNowMs = Date.now();
  const tenMinAgo = new Date(queryNowMs - 10 * 60 * 1000);
  const charlieOpenFeed = await assertSucceeds(
    charlieDb
      .collection("challenges")
      .where("status", "==", "open")
      .where("scheduledAtMillis", ">", queryNowMs)
      .orderBy("scheduledAtMillis", "asc")
      .limit(50)
      .get()
  );
  const charlieAcceptedFeed = await assertSucceeds(
    charlieDb
      .collection("challenges")
      .where("status", "==", "accepted")
      .where("acceptedAt", ">=", tenMinAgo)
      .orderBy("acceptedAt", "desc")
      .limit(50)
      .get()
  );
  const recentAcceptedIds = charlieAcceptedFeed.docs.map((d) => d.id);
  if (!recentAcceptedIds.includes("ch_open_2") || !recentAcceptedIds.includes("ch_open_3")) {
    throw new Error(`Expected 3rd player to see recently accepted challenges in feed, got ${recentAcceptedIds}`);
  }
  if (recentAcceptedIds.includes("ch_old_accepted")) {
    throw new Error("Old accepted challenge (>10 min ago) must NOT load into the bounded feed query");
  }
  if (charlieOpenFeed.size < 0) {
    throw new Error("Unexpected open feed size");
  }

  // Host (Alice) queries Posted list independently (limit 50); Accepter (Bob) queries Accepted list independently (limit 50)
  const alicePosted = await assertSucceeds(
    aliceDb
      .collection("challenges")
      .where("hostUserId", "==", ALICE_UID)
      .orderBy("scheduledAtMillis", "desc")
      .limit(50)
      .get()
  );
  if (!alicePosted.docs.some((d) => d.id === "ch_open_2")) {
    throw new Error("Expected host to see accepted challenge under Posted");
  }
  const bobAccepted = await assertSucceeds(
    bobDb
      .collection("challenges")
      .where("acceptedByUserId", "==", BOB_UID)
      .orderBy("scheduledAtMillis", "desc")
      .limit(50)
      .get()
  );
  if (!bobAccepted.docs.some((d) => d.id === "ch_open_2") || !bobAccepted.docs.some((d) => d.id === "ch_old_accepted")) {
    throw new Error("Expected accepter to see all accepted challenges under Accepted");
  }

  // Contacts privacy AFTER acceptance:
  // Host (Alice) & Accepter (Bob) CAN read both host and accepted contacts; Charlie CANNOT read either
  await assertSucceeds(bobDb.collection("challenges").doc("ch_open_2").collection("contacts").doc("host").get());
  await assertSucceeds(aliceDb.collection("challenges").doc("ch_open_2").collection("contacts").doc("accepted").get());
  await assertFails(charlieDb.collection("challenges").doc("ch_open_2").collection("contacts").doc("host").get());
  await assertFails(charlieDb.collection("challenges").doc("ch_open_2").collection("contacts").doc("accepted").get());
  await assertFails(bobDb.collection("challenges").doc("ch_open_2").collection("contacts").get());

  // 5. Host cancels an ACCEPTED challenge (ch_open_2); Bob sees cancelledBy == 'host'
  //    Accepter (Bob) or 3rd party (Charlie) CANNOT cancel an accepted challenge
  await assertFails(bobDb.collection("challenges").doc("ch_open_2").update({
    status: "cancelled",
    cancelledBy: "host",
    updatedAt: pastTimestamp(),
  }));
  await assertSucceeds(aliceDb.collection("challenges").doc("ch_open_2").update({
    status: "cancelled",
    cancelledBy: "host",
    updatedAt: pastTimestamp(),
  }));
  const bobViewCancelled = await assertSucceeds(bobDb.collection("challenges").doc("ch_open_2").get());
  if (bobViewCancelled.data().status !== "cancelled" || bobViewCancelled.data().cancelledBy !== "host") {
    throw new Error("Expected accepting captain to see cancelledBy == 'host'");
  }
  // Unfiltered list by Charlie STILL fails once cancelled/completed docs exist
  await assertFails(charlieDb.collection("challenges").get());

  // 6. Mark completed ONLY after scheduledAtMillis has passed:
  // Before kickoff -> BOTH Alice (host) and Bob (accepter) REJECTED on ch_open_3 (far future) & ch_soon_1
  await assertFails(aliceDb.collection("challenges").doc("ch_open_3").update({
    status: "completed",
    updatedAt: pastTimestamp(),
  }));
  await assertFails(bobDb.collection("challenges").doc("ch_open_3").update({
    status: "completed",
    updatedAt: pastTimestamp(),
  }));
  await assertFails(aliceDb.collection("challenges").doc("ch_soon_1").update({
    status: "completed",
    updatedAt: pastTimestamp(),
  }));

  // Also test auto-prune of accepted challenges from Alice's quota + accepting an expired open challenge fails
  const quotaAfterAccepts = await assertSucceeds(aliceDb.collection("challenge_quotas").doc(ALICE_UID).get());
  const prunedActive = { ...quotaAfterAccepts.data().activeChallenges };
  delete prunedActive["ch_open_2"];
  delete prunedActive["ch_open_3"];
  delete prunedActive["ch_soon_1"];
  await assertSucceeds(aliceDb.collection("challenge_quotas").doc(ALICE_UID).update({
    activeChallenges: prunedActive,
    lastChallengeId: "none",
    updatedAt: pastTimestamp(),
  }));

  // Create another short-kickoff open challenge (ch_soon_accept_expired) and wait for kickoff to pass
  const shortExpireMs = Date.now() + 2600;
  await assertSucceeds(createChallenge(aliceDb, ALICE_UID, "ch_soon_2", { scheduledAtMillis: shortExpireMs }));
  await assertSucceeds(acceptChallenge(bobDb, BOB_UID, "ch_soon_2", "Kotu Strikers", "+220 701 9988"));
  await assertSucceeds(createChallenge(aliceDb, ALICE_UID, "ch_soon_expired_open", { scheduledAtMillis: shortExpireMs }));

  await new Promise((resolve) => setTimeout(resolve, 2900));

  // Expired open challenge CANNOT be accepted
  await assertFails(acceptChallenge(bobDb, BOB_UID, "ch_soon_expired_open", "Late Strikers", "+220 701 9988"));

  // After kickoff time has passed:
  // 3rd player (Charlie) CANNOT mark completed
  await assertFails(charlieDb.collection("challenges").doc("ch_soon_1").update({
    status: "completed",
    updatedAt: pastTimestamp(),
  }));
  // Host (Alice) CAN mark ch_soon_1 completed
  await assertSucceeds(aliceDb.collection("challenges").doc("ch_soon_1").update({
    status: "completed",
    updatedAt: pastTimestamp(),
  }));
  // Accepting captain (Bob) CAN mark ch_soon_2 completed
  await assertSucceeds(bobDb.collection("challenges").doc("ch_soon_2").update({
    status: "completed",
    updatedAt: pastTimestamp(),
  }));
});

test("Step 1 Tournaments: deadline enforcement, approvedCount-only capacity, matches security/no-phones, cross-owner isolation, and tournament day_schedules", async () => {
  const TURF_A = "turf_a_owner1";
  const TURF_B = "turf_b_owner2";
  const OTHER_OWNER_UID = "other_owner_222";
  const TOUR_OPEN = "tour_open_spots";
  const TOUR_EXPIRED = "tour_expired_deadline";
  const TOUR_FULL = "tour_full_approved";
  const TOUR_DRAFT = "tour_draft_hidden";

  const yesterdayIso = new Date(Date.now() - 2 * 86400 * 1000).toISOString().slice(0, 10);
  const futureDeadlineIso = new Date(Date.now() + 5 * 86400 * 1000).toISOString().slice(0, 10);
  const matchDateObj = new Date(Date.now() + 7 * 86400 * 1000);
  const futureStartIso = matchDateObj.toISOString().slice(0, 10);
  const futureEndIso = new Date(Date.now() + 10 * 86400 * 1000).toISOString().slice(0, 10);
  const matchDayStartMs = Date.UTC(
    matchDateObj.getUTCFullYear(),
    matchDateObj.getUTCMonth(),
    matchDateObj.getUTCDate(),
    0,
    0,
    0,
    0
  );

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(OWNER_UID).set({
      userId: OWNER_UID,
      role: "owner",
      primaryTurfId: TURF_A,
      displayName: "Owner A",
      handle: "@owner_a",
      city: "Serrekunda",
      matchesPlayed: 0,
      wins: 0,
      trophies: 0,
      createdAt: pastTimestamp(),
    });
    await db.collection("users").doc(OTHER_OWNER_UID).set({
      userId: OTHER_OWNER_UID,
      role: "owner",
      primaryTurfId: TURF_B,
      displayName: "Owner B",
      handle: "@owner_b",
      city: "Banjul",
      matchesPlayed: 0,
      wins: 0,
      trophies: 0,
      createdAt: pastTimestamp(),
    });
    await db.collection("turfs").doc(TURF_A).set({
      ownerId: OWNER_UID,
      name: "Arena A",
      area: "Serrekunda",
      city: "Serrekunda, The Gambia",
      latitude: 13.438,
      longitude: -16.678,
      pricePerHour: 500,
      primaryFormat: "7-a-side",
      amenities: ["Floodlights"],
      timeSlots: ["18:00-19:00"],
      openTime: "08:00",
      closeTime: "23:00",
      verificationStatus: "verified",
      isOpen: true,
      createdAt: pastTimestamp(),
    });
    await db.collection("turfs").doc(TURF_B).set({
      ownerId: OTHER_OWNER_UID,
      name: "Arena B",
      area: "Banjul",
      city: "Banjul, The Gambia",
      latitude: 13.453,
      longitude: -16.578,
      pricePerHour: 500,
      primaryFormat: "7-a-side",
      amenities: ["Floodlights"],
      timeSlots: ["18:00-19:00"],
      openTime: "08:00",
      closeTime: "23:00",
      verificationStatus: "verified",
      isOpen: true,
      createdAt: pastTimestamp(),
    });

    const baseTour = {
      ownerId: OWNER_UID,
      turfId: TURF_A,
      turfName: "Arena A",
      turfArea: "Serrekunda",
      name: "Kings Cup",
      bannerPhoto: "",
      format: "knockout",
      startDate: futureStartIso,
      endDate: futureEndIso,
      registrationDeadline: futureDeadlineIso,
      maxTeams: 4,
      entryFee: 500,
      prizeText: "D10,000",
      rules: "7-a-side knockout",
      status: "open",
      approvedCount: 2,
      pendingCount: 4, // >= maxTeams, but spots depend ONLY on approvedCount!
      registeredTeamsCount: 2,
      approvedTeamNames: ["Young Stars FC", "Real Banjul FC"],
      createdAt: pastTimestamp(),
      updatedAt: pastTimestamp(),
    };

    await db.collection("tournaments").doc(TOUR_OPEN).set(baseTour);
    await db.collection("tournaments").doc(TOUR_EXPIRED).set({
      ...baseTour,
      name: "Expired Deadline Cup",
      registrationDeadline: yesterdayIso,
      approvedCount: 1,
      pendingCount: 0,
      registeredTeamsCount: 1,
      approvedTeamNames: ["Young Stars FC"],
    });
    await db.collection("tournaments").doc(TOUR_FULL).set({
      ...baseTour,
      name: "Full Approved Cup",
      approvedCount: 4,
      pendingCount: 0,
      registeredTeamsCount: 4,
      approvedTeamNames: ["T1", "T2", "T3", "T4"],
    });
    await db.collection("tournaments").doc(TOUR_DRAFT).set({
      ...baseTour,
      name: "Hidden Draft Cup",
      status: "draft",
      approvedCount: 0,
      pendingCount: 0,
      registeredTeamsCount: 0,
      approvedTeamNames: [],
    });
  });

  const ownerADb = testEnv.authenticatedContext(OWNER_UID, { email: "ownera@gm.com", email_verified: true }).firestore();
  const ownerBDb = testEnv.authenticatedContext(OTHER_OWNER_UID, { email: "ownerb@gm.com", email_verified: true }).firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: "alice@gm.com", email_verified: true }).firestore();

  const registerAttempt = (dbClient, uid, tourId, prevPending) => {
    const batch = dbClient.batch();
    batch.set(dbClient.collection("tournaments").doc(tourId).collection("registrations").doc(uid), {
      userId: uid,
      tournamentId: tourId,
      turfId: TURF_A,
      ownerId: OWNER_UID,
      teamName: "Serrekunda United",
      captainName: "Musa Touray",
      captainPhone: "+220 799 4455",
      status: "pending",
      paid: false,
      createdAt: pastTimestamp(),
      updatedAt: pastTimestamp(),
    });
    batch.update(dbClient.collection("tournaments").doc(tourId), {
      pendingCount: prevPending + 1,
      updatedAt: pastTimestamp(),
    });
    return batch.commit();
  };

  // Exact Android client runTransaction pattern: reads tourRef, non-existent teamRegRef, and non-existent userRegRef before writing all 3 docs
  const registerLikeAndroidTx = (dbClient, uid, tourId) => {
    const tourRef = dbClient.collection("tournaments").doc(tourId);
    const teamRegRef = tourRef.collection("registrations").doc(uid);
    const userRegRef = dbClient.collection("users").doc(uid).collection("registrations").doc(tourId);
    return dbClient.runTransaction(async (tx) => {
      const tourSnap = await tx.get(tourRef);
      const existingTeamReg = await tx.get(teamRegRef);
      const existingUserReg = await tx.get(userRegRef);
      if (existingTeamReg.exists) {
        throw new Error("Already registered");
      }
      const prevPending = tourSnap.data().pendingCount || 0;
      tx.set(teamRegRef, {
        userId: uid,
        tournamentId: tourId,
        turfId: tourSnap.data().turfId,
        ownerId: tourSnap.data().ownerId,
        teamName: "Serrekunda United",
        captainName: "Musa Touray",
        captainPhone: "+220 799 4455",
        status: "pending",
        paid: false,
        createdAt: pastTimestamp(),
        updatedAt: pastTimestamp(),
      });
      tx.update(tourRef, {
        pendingCount: prevPending + 1,
        updatedAt: pastTimestamp(),
      });
      if (!existingUserReg.exists) {
        tx.set(userRegRef, {
          userId: uid,
          tournamentId: tourId,
          tournamentTitle: tourSnap.data().name,
          teamName: "Serrekunda United",
          location: `${tourSnap.data().turfName} • ${tourSnap.data().turfArea}`,
          dateRange: "Dec 5 to Dec 8",
          prizePool: tourSnap.data().prizeText,
          status: "registered",
          createdAt: pastTimestamp(),
          updatedAt: pastTimestamp(),
        });
      }
    });
  };

  // 1. Registration AFTER registrationDeadline is REJECTED even when status == 'open' & approvedCount < maxTeams
  await assertFails(registerAttempt(aliceDb, ALICE_UID, TOUR_EXPIRED, 0));

  // 2. Registration when approvedCount == maxTeams is REJECTED
  await assertFails(registerAttempt(aliceDb, ALICE_UID, TOUR_FULL, 0));

  // 3. Player CANNOT directly touch approvedCount
  await assertFails(aliceDb.collection("tournaments").doc(TOUR_OPEN).update({
    approvedCount: 3,
    updatedAt: pastTimestamp(),
  }));

  // 3b. Privacy: Bob CANNOT get Alice's registration doc even before it exists
  await assertFails(
    testEnv.authenticatedContext(BOB_UID, { email: "bob@gm.com", email_verified: true })
      .firestore()
      .collection("tournaments")
      .doc(TOUR_OPEN)
      .collection("registrations")
      .doc(ALICE_UID)
      .get()
  );

  // 4. Exact Android runTransaction registration SUCCEEDS when open, before deadline, and approvedCount < maxTeams even though pendingCount (4) >= maxTeams (4)
  await assertSucceeds(registerLikeAndroidTx(aliceDb, ALICE_UID, TOUR_OPEN));
  const tourAfterReg = await assertSucceeds(ownerADb.collection("tournaments").doc(TOUR_OPEN).get());
  if (tourAfterReg.data().pendingCount !== 5 || tourAfterReg.data().approvedCount !== 2) {
    throw new Error(`Expected pendingCount=5, approvedCount=2, got pending=${tourAfterReg.data().pendingCount}, approved=${tourAfterReg.data().approvedCount}`);
  }
  const aliceUserReg = await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("registrations").doc(TOUR_OPEN).get()
  );
  if (!aliceUserReg.exists || aliceUserReg.data().status !== "registered") {
    throw new Error("Expected /users/{uid}/registrations/{tourId} doc to be created in the same transaction");
  }

  // Verify leading-zero 08/09 ISO deadline dates work cleanly in Firestore rules isoDateStartMillis
  await assertSucceeds(ownerADb.collection("tournaments").doc(TOUR_OPEN).update({
    registrationDeadline: "2029-08-09",
    updatedAt: pastTimestamp(),
  }));
  await assertSucceeds(registerLikeAndroidTx(
    testEnv.authenticatedContext(BOB_UID, { email: "bob@gm.com", email_verified: true }).firestore(),
    BOB_UID,
    TOUR_OPEN
  ));
  await assertSucceeds(ownerADb.collection("tournaments").doc(TOUR_OPEN).update({
    registrationDeadline: futureDeadlineIso,
    updatedAt: pastTimestamp(),
  }));

  // 4b. Owner approves Alice (pending -> approved: pendingCount 6 -> 5, approvedCount 2 -> 3, adds name),
  //     then rejects Alice from approved (approved -> rejected: approvedCount 3 -> 2, removes name),
  //     and also rejects a pending Bob registration (pendingCount 5 -> 4, approvedCount stays 2)

  const approveAliceBatch = ownerADb.batch();
  approveAliceBatch.update(ownerADb.collection("tournaments").doc(TOUR_OPEN).collection("registrations").doc(ALICE_UID), {
    status: "approved",
    updatedAt: pastTimestamp(),
  });
  approveAliceBatch.update(ownerADb.collection("tournaments").doc(TOUR_OPEN), {
    pendingCount: 5,
    approvedCount: 3,
    registeredTeamsCount: 3,
    approvedTeamNames: ["Young Stars FC", "Real Banjul FC", "Serrekunda United"],
    updatedAt: pastTimestamp(),
  });
  await assertSucceeds(approveAliceBatch.commit());

  const rejectPendingBobBatch = ownerADb.batch();
  rejectPendingBobBatch.update(ownerADb.collection("tournaments").doc(TOUR_OPEN).collection("registrations").doc(BOB_UID), {
    status: "rejected",
    updatedAt: pastTimestamp(),
  });
  rejectPendingBobBatch.update(ownerADb.collection("tournaments").doc(TOUR_OPEN), {
    pendingCount: 4,
    updatedAt: pastTimestamp(),
  });
  await assertSucceeds(rejectPendingBobBatch.commit());

  const rejectApprovedAliceBatch = ownerADb.batch();
  rejectApprovedAliceBatch.update(ownerADb.collection("tournaments").doc(TOUR_OPEN).collection("registrations").doc(ALICE_UID), {
    status: "rejected",
    updatedAt: pastTimestamp(),
  });
  rejectApprovedAliceBatch.update(ownerADb.collection("tournaments").doc(TOUR_OPEN), {
    approvedCount: 2,
    registeredTeamsCount: 2,
    approvedTeamNames: ["Young Stars FC", "Real Banjul FC"],
    updatedAt: pastTimestamp(),
  });
  await assertSucceeds(rejectApprovedAliceBatch.commit());

  const tourAfterDecisions = await assertSucceeds(ownerADb.collection("tournaments").doc(TOUR_OPEN).get());
  if (
    tourAfterDecisions.data().approvedCount !== 2 ||
    tourAfterDecisions.data().pendingCount !== 4 ||
    tourAfterDecisions.data().approvedTeamNames.includes("Serrekunda United")
  ) {
    throw new Error(`Unexpected state after approve/reject transitions: ${JSON.stringify(tourAfterDecisions.data())}`);
  }

  const validMatchPayload = {
    round: 1,
    matchNumber: 1,
    homeTeam: "Young Stars FC",
    awayTeam: "Real Banjul FC",
    status: "scheduled",
    scheduledAtMillis: matchDayStartMs + 18 * 60 * 60000,
    durationMinutes: 60,
    homeScore: null,
    awayScore: null,
    decidedOnPenalties: false,
    penaltyWinner: null,
    walkover: false,
    winner: null,
    nextMatchId: "sf_1",
    slot: "home",
    createdAt: pastTimestamp(),
    updatedAt: pastTimestamp(),
  };

  // 5. Player CANNOT write matches (create/update/delete)
  await assertFails(
    aliceDb.collection("tournaments").doc(TOUR_OPEN).collection("matches").doc("sf_1").set(validMatchPayload)
  );

  // 6. Another verified turf owner (Owner B of Turf B) CANNOT write matches on Owner A's tournament
  await assertFails(
    ownerBDb.collection("tournaments").doc(TOUR_OPEN).collection("matches").doc("sf_1").set(validMatchPayload)
  );

  // 7. Phone fields NEVER appear in matches (strictly rejected by rules even from verified owner)
  await assertFails(
    ownerADb.collection("tournaments").doc(TOUR_OPEN).collection("matches").doc("sf_1").set({
      ...validMatchPayload,
      phone: "+220 777 0000",
    })
  );
  await assertFails(
    ownerADb.collection("tournaments").doc(TOUR_OPEN).collection("matches").doc("sf_1").set({
      ...validMatchPayload,
      captainPhone: "+220 777 0000",
    })
  );

  // 8. Verified owner CAN create matches & transition tournament open -> ongoing, plus reserve 'tournament' range in day_schedules
  const genBatch = ownerADb.batch();
  const matchRef = ownerADb.collection("tournaments").doc(TOUR_OPEN).collection("matches").doc("sf_1");
  const finalRef = ownerADb.collection("tournaments").doc(TOUR_OPEN).collection("matches").doc("final_1");
  const schedRef = ownerADb.collection("turfs").doc(TURF_A).collection("day_schedules").doc(futureStartIso);
  const tourRangeId = `tour_${TOUR_OPEN}_sf_1`;

  genBatch.set(matchRef, {
    ...validMatchPayload,
    nextMatchId: "final_1",
    slot: "home",
  });
  genBatch.set(finalRef, {
    round: 2,
    matchNumber: 1,
    homeTeam: "Winner SF 1",
    awayTeam: "Winner SF 2",
    status: "scheduled",
    scheduledAtMillis: null,
    durationMinutes: null,
    homeScore: null,
    awayScore: null,
    decidedOnPenalties: false,
    penaltyWinner: null,
    walkover: false,
    winner: null,
    nextMatchId: null,
    slot: null,
    createdAt: pastTimestamp(),
    updatedAt: pastTimestamp(),
  });
  genBatch.update(ownerADb.collection("tournaments").doc(TOUR_OPEN), {
    status: "ongoing",
    updatedAt: pastTimestamp(),
  });
  genBatch.set(schedRef, {
    date: futureStartIso,
    ranges: {
      [tourRangeId]: {
        id: tourRangeId,
        kind: "tournament",
        status: "booked",
        startMinute: 18 * 60,
        endMinute: 19 * 60,
        startAtMillis: matchDayStartMs + 18 * 60 * 60000,
        endAtMillis: matchDayStartMs + 19 * 60 * 60000,
        durationMinutes: 60,
      },
    },
    lastChangedRangeId: tourRangeId,
    updatedAt: pastTimestamp(),
  });
  await assertSucceeds(genBatch.commit());

  // 9. PII in day_schedules (e.g., teamName) is REJECTED; player writing kind='tournament' is REJECTED
  await assertFails(
    ownerADb.collection("turfs").doc(TURF_A).collection("day_schedules").doc(futureEndIso).set({
      date: futureEndIso,
      ranges: {
        [`tour_${TOUR_OPEN}_final_1`]: {
          id: `tour_${TOUR_OPEN}_final_1`,
          kind: "tournament",
          status: "booked",
          startMinute: 18 * 60,
          endMinute: 19 * 60,
          startAtMillis: matchDayStartMs + 3 * 86400 * 1000 + 18 * 60 * 60000,
          endAtMillis: matchDayStartMs + 3 * 86400 * 1000 + 19 * 60 * 60000,
          durationMinutes: 60,
          teamName: "Young Stars FC",
        },
      },
      lastChangedRangeId: `tour_${TOUR_OPEN}_final_1`,
      updatedAt: pastTimestamp(),
    })
  );
  await assertFails(
    aliceDb.collection("turfs").doc(TURF_A).collection("day_schedules").doc(futureEndIso).set({
      date: futureEndIso,
      ranges: {
        player_fake_tour: {
          id: "player_fake_tour",
          kind: "tournament",
          status: "booked",
          startMinute: 18 * 60,
          endMinute: 19 * 60,
          startAtMillis: matchDayStartMs + 3 * 86400 * 1000 + 18 * 60 * 60000,
          endAtMillis: matchDayStartMs + 3 * 86400 * 1000 + 19 * 60 * 60000,
          durationMinutes: 60,
        },
      },
      lastChangedRangeId: "player_fake_tour",
      updatedAt: pastTimestamp(),
    })
  );

  // 10. Player CAN read/query matches of ongoing/open/completed tournament (composite query round ASC, matchNumber ASC)
  const playerMatchesSnap = await assertSucceeds(
    aliceDb
      .collection("tournaments")
      .doc(TOUR_OPEN)
      .collection("matches")
      .orderBy("round", "asc")
      .orderBy("matchNumber", "asc")
      .get()
  );
  if (playerMatchesSnap.size !== 2) {
    throw new Error(`Expected 2 matches for player, got ${playerMatchesSnap.size}`);
  }
  // Player CANNOT update or delete matches, and CANNOT inject phone on update
  await assertFails(
    aliceDb.collection("tournaments").doc(TOUR_OPEN).collection("matches").doc("sf_1").update({
      homeScore: 9,
      updatedAt: pastTimestamp(),
    })
  );
  await assertFails(
    aliceDb.collection("tournaments").doc(TOUR_OPEN).collection("matches").doc("sf_1").delete()
  );
  await assertFails(
    ownerADb.collection("tournaments").doc(TOUR_OPEN).collection("matches").doc("sf_1").update({
      phone: "+220 777 0000",
      updatedAt: pastTimestamp(),
    })
  );

  // 11. Owner saves Final result with penalties and completes tournament with winnerTeamName
  const finishBatch = ownerADb.batch();
  finishBatch.update(finalRef, {
    homeTeam: "Young Stars FC",
    awayTeam: "Serrekunda United",
    status: "completed",
    homeScore: 2,
    awayScore: 2,
    decidedOnPenalties: true,
    penaltyWinner: "Young Stars FC",
    walkover: false,
    winner: "Young Stars FC",
    updatedAt: pastTimestamp(),
  });
  finishBatch.update(ownerADb.collection("tournaments").doc(TOUR_OPEN), {
    status: "completed",
    winnerTeamName: "Young Stars FC",
    updatedAt: pastTimestamp(),
  });
  await assertSucceeds(finishBatch.commit());

  // Players still read completed tournament matches; draft matches remain hidden from players
  await assertSucceeds(
    aliceDb.collection("tournaments").doc(TOUR_OPEN).collection("matches").get()
  );
  await assertSucceeds(
    ownerADb.collection("tournaments").doc(TOUR_DRAFT).collection("matches").doc("m_draft").set(validMatchPayload)
  );
  await assertFails(
    aliceDb.collection("tournaments").doc(TOUR_DRAFT).collection("matches").get()
  );
  await assertFails(
    aliceDb.collection("tournaments").doc(TOUR_DRAFT).collection("matches").doc("m_draft").get()
  );
});

test("Step 2.5 Tournaments: multi-format, matchday 15/120, league/group draws & 3-0 walkovers, post-knockout group lock, post-league lock, and knockout next-round lock", async () => {
  const TURF_ID = "turf_gk_arena";
  const TOUR_GK = "tour_gk_2026";
  const TOUR_LEAGUE = "tour_league_2026";

  const futureStartIso = new Date(Date.now() + 7 * 86400 * 1000).toISOString().slice(0, 10);
  const futureEndIso = new Date(Date.now() + 14 * 86400 * 1000).toISOString().slice(0, 10);
  const futureDeadlineIso = new Date(Date.now() + 5 * 86400 * 1000).toISOString().slice(0, 10);
  const kickoffMs = Date.now() + 8 * 86400 * 1000;

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(OWNER_UID).set({
      userId: OWNER_UID,
      role: "owner",
      primaryTurfId: TURF_ID,
      displayName: "GK Owner",
      handle: "@gk_owner",
      city: "Serrekunda",
      matchesPlayed: 0,
      wins: 0,
      trophies: 0,
      createdAt: pastTimestamp(),
    });
    await db.collection("turfs").doc(TURF_ID).set({
      ownerId: OWNER_UID,
      name: "Champions Turf",
      area: "Serrekunda",
      city: "Serrekunda, The Gambia",
      latitude: 13.438,
      longitude: -16.678,
      pricePerHour: 500,
      primaryFormat: "7-a-side",
      amenities: ["Floodlights"],
      timeSlots: ["18:00-19:00"],
      openTime: "08:00",
      closeTime: "23:00",
      verificationStatus: "verified",
      isOpen: true,
      createdAt: pastTimestamp(),
    });
  });

  const ownerDb = testEnv.authenticatedContext(OWNER_UID, { email: "owner@gm.com", email_verified: true }).firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: "alice@gm.com", email_verified: true }).firestore();

  const commonTour = {
    ownerId: OWNER_UID,
    turfId: TURF_ID,
    turfName: "Champions Turf",
    turfArea: "Serrekunda",
    bannerPhoto: "",
    startDate: futureStartIso,
    endDate: futureEndIso,
    registrationDeadline: futureDeadlineIso,
    maxTeams: 8,
    entryFee: 500,
    prizeText: "D20,000",
    rules: "Standard football rules",
    status: "open",
    stage: "registration",
    approvedCount: 0,
    pendingCount: 0,
    registeredTeamsCount: 0,
    approvedTeamNames: [],
    createdAt: pastTimestamp(),
    updatedAt: pastTimestamp(),
  };

  // 1. Owner creates open tournament as knockout default, then switches to groups_knockout before fixtures exist
  await assertSucceeds(ownerDb.collection("tournaments").doc(TOUR_GK).set({
    ...commonTour,
    name: "Serrekunda Champions",
    format: "knockout",
  }));

  await assertSucceeds(ownerDb.collection("tournaments").doc(TOUR_GK).update({
    format: "groups_knockout",
    groupCount: 2,
    advancePerGroup: 2,
    groups: {
      A: ["Young Stars", "Hawks", "Real Banjul"],
      B: ["Brikama", "Wallidan", "Gamtel"],
    },
    stage: "groups",
    status: "ongoing",
    updatedAt: pastTimestamp(),
  }));

  // Format/groupCount/advancePerGroup CANNOT be changed once ongoing
  await assertFails(ownerDb.collection("tournaments").doc(TOUR_GK).update({
    format: "league",
    updatedAt: pastTimestamp(),
  }));
  await assertFails(ownerDb.collection("tournaments").doc(TOUR_GK).update({
    groupCount: 4,
    updatedAt: pastTimestamp(),
  }));

  // 2. Group stage match creation, draws allowed, penalties forbidden, walkover locked to 3-0
  const grpMatchRef = ownerDb.collection("tournaments").doc(TOUR_GK).collection("matches").doc("grp_a_md1_m1");
  const baseGrpMatch = {
    round: 1,
    matchNumber: 1,
    stage: "group",
    group: "A",
    matchday: 1,
    homeTeam: "Young Stars",
    awayTeam: "Hawks",
    status: "scheduled",
    scheduledAtMillis: null,
    durationMinutes: null,
    homeScore: null,
    awayScore: null,
    decidedOnPenalties: false,
    penaltyWinner: null,
    walkover: false,
    winner: null,
    nextMatchId: null,
    slot: null,
    createdAt: pastTimestamp(),
    updatedAt: pastTimestamp(),
  };

  // Player cannot write group matches, and phones are forbidden
  await assertFails(aliceDb.collection("tournaments").doc(TOUR_GK).collection("matches").doc("grp_a_md1_m1").set(baseGrpMatch));
  await assertFails(ownerDb.collection("tournaments").doc(TOUR_GK).collection("matches").doc("grp_a_md1_m1").set({
    ...baseGrpMatch,
    captainPhone: "+220 777 0000",
  }));

  await assertSucceeds(grpMatchRef.set(baseGrpMatch));

  // Penalties in group match MUST fail
  await assertFails(grpMatchRef.update({
    status: "completed",
    homeScore: 1,
    awayScore: 1,
    decidedOnPenalties: true,
    penaltyWinner: "Young Stars",
    winner: "Young Stars",
    updatedAt: pastTimestamp(),
  }));

  // Walkover with wrong score (2-0) MUST fail; 3-0 succeeds
  await assertFails(grpMatchRef.update({
    status: "completed",
    homeScore: 2,
    awayScore: 0,
    walkover: true,
    winner: "Young Stars",
    updatedAt: pastTimestamp(),
  }));

  // Group draw (winner == null) MUST succeed
  await assertSucceeds(grpMatchRef.update({
    status: "completed",
    homeScore: 2,
    awayScore: 2,
    walkover: false,
    winner: null,
    updatedAt: pastTimestamp(),
  }));

  // While still in group stage, owner CAN correct a group match result (e.g. to 3-0 walkover)
  await assertSucceeds(grpMatchRef.update({
    status: "completed",
    homeScore: 3,
    awayScore: 0,
    walkover: true,
    winner: "Young Stars",
    updatedAt: pastTimestamp(),
  }));

  // 3. Owner confirms qualifiers -> moves tournament stage to 'knockout' and creates knockout matches
  const koSf1Ref = ownerDb.collection("tournaments").doc(TOUR_GK).collection("matches").doc("ko_r1_m1");
  const koFinalRef = ownerDb.collection("tournaments").doc(TOUR_GK).collection("matches").doc("ko_r2_m1");
  const confirmBatch = ownerDb.batch();
  confirmBatch.update(ownerDb.collection("tournaments").doc(TOUR_GK), {
    stage: "knockout",
    groupQualifiers: {
      A: ["Young Stars", "Hawks"],
      B: ["Brikama", "Wallidan"],
    },
    updatedAt: pastTimestamp(),
  });
  confirmBatch.set(koSf1Ref, {
    round: 1,
    matchNumber: 1,
    stage: "knockout",
    group: null,
    matchday: null,
    homeTeam: "Young Stars",
    awayTeam: "Wallidan",
    status: "scheduled",
    scheduledAtMillis: null,
    durationMinutes: null,
    homeScore: null,
    awayScore: null,
    decidedOnPenalties: false,
    penaltyWinner: null,
    walkover: false,
    winner: null,
    nextMatchId: "ko_r2_m1",
    slot: "home",
    createdAt: pastTimestamp(),
    updatedAt: pastTimestamp(),
  });
  confirmBatch.set(koFinalRef, {
    round: 2,
    matchNumber: 1,
    stage: "knockout",
    group: null,
    matchday: null,
    homeTeam: "Winner SF 1",
    awayTeam: "Winner SF 2",
    status: "scheduled",
    scheduledAtMillis: null,
    durationMinutes: null,
    homeScore: null,
    awayScore: null,
    decidedOnPenalties: false,
    penaltyWinner: null,
    walkover: false,
    winner: null,
    nextMatchId: null,
    slot: null,
    createdAt: pastTimestamp(),
    updatedAt: pastTimestamp(),
  });
  await assertSucceeds(confirmBatch.commit());

  // Once knockout is generated: group match edits/deletes AND qualifier edits MUST FAIL
  await assertFails(grpMatchRef.update({
    homeScore: 1,
    awayScore: 0,
    walkover: false,
    winner: "Young Stars",
    updatedAt: pastTimestamp(),
  }));
  await assertFails(grpMatchRef.delete());
  await assertFails(ownerDb.collection("tournaments").doc(TOUR_GK).update({
    groupQualifiers: {
      A: ["Hawks", "Young Stars"],
      B: ["Brikama", "Wallidan"],
    },
    updatedAt: pastTimestamp(),
  }));

  // 4. Knockout result can be edited BEFORE Final is scheduled or started
  await assertSucceeds(koSf1Ref.update({
    status: "completed",
    homeScore: 2,
    awayScore: 1,
    winner: "Young Stars",
    updatedAt: pastTimestamp(),
  }));
  // Next match (koFinalRef) has scheduledAtMillis == null and status == 'scheduled', so SF1 edit STILL succeeds
  await assertSucceeds(koSf1Ref.update({
    status: "completed",
    homeScore: 1,
    awayScore: 2,
    winner: "Wallidan",
    updatedAt: pastTimestamp(),
  }));
  // Now schedule the Final (set scheduledAtMillis) -> SF1 is LOCKED
  await assertSucceeds(koFinalRef.update({
    homeTeam: "Wallidan",
    scheduledAtMillis: kickoffMs,
    durationMinutes: 60,
    updatedAt: pastTimestamp(),
  }));
  await assertFails(koSf1Ref.update({
    homeScore: 3,
    awayScore: 1,
    winner: "Young Stars",
    updatedAt: pastTimestamp(),
  }));

  // 5. League tournament: matchday up to 15 & matchNumber up to 120 allowed; 16/121 rejected; locks on completed
  await assertSucceeds(ownerDb.collection("tournaments").doc(TOUR_LEAGUE).set({
    ...commonTour,
    name: "Gambia 16-Team League",
    format: "league",
    maxTeams: 16,
    status: "open",
    stage: "registration",
  }));
  await assertSucceeds(ownerDb.collection("tournaments").doc(TOUR_LEAGUE).update({
    status: "ongoing",
    stage: "league",
    updatedAt: pastTimestamp(),
  }));
  const lg15Ref = ownerDb.collection("tournaments").doc(TOUR_LEAGUE).collection("matches").doc("lg_md15_m8");
  const baseLgMatch = {
    round: 15,
    matchNumber: 120,
    stage: "league",
    group: null,
    matchday: 15,
    homeTeam: "Young Stars",
    awayTeam: "Real Banjul",
    status: "scheduled",
    scheduledAtMillis: null,
    durationMinutes: null,
    homeScore: null,
    awayScore: null,
    decidedOnPenalties: false,
    penaltyWinner: null,
    walkover: false,
    winner: null,
    nextMatchId: null,
    slot: null,
    createdAt: pastTimestamp(),
    updatedAt: pastTimestamp(),
  };
  await assertSucceeds(lg15Ref.set(baseLgMatch));
  await assertFails(ownerDb.collection("tournaments").doc(TOUR_LEAGUE).collection("matches").doc("lg_bad_round").set({
    ...baseLgMatch,
    round: 16,
    matchday: 16,
  }));
  await assertFails(ownerDb.collection("tournaments").doc(TOUR_LEAGUE).collection("matches").doc("lg_bad_num").set({
    ...baseLgMatch,
    matchNumber: 121,
  }));

  // Finish league atomically (draw allowed, tournament status -> completed) -> league matches locked afterward
  const lgFinishBatch = ownerDb.batch();
  lgFinishBatch.update(lg15Ref, {
    status: "completed",
    homeScore: 0,
    awayScore: 0,
    winner: null,
    updatedAt: pastTimestamp(),
  });
  lgFinishBatch.update(ownerDb.collection("tournaments").doc(TOUR_LEAGUE), {
    status: "completed",
    stage: "completed",
    winnerTeamName: "Young Stars",
    updatedAt: pastTimestamp(),
  });
  await assertSucceeds(lgFinishBatch.commit());

  // Post-completion league edit/delete MUST FAIL
  await assertFails(lg15Ref.update({
    homeScore: 1,
    awayScore: 0,
    winner: "Young Stars",
    updatedAt: pastTimestamp(),
  }));
  await assertFails(lg15Ref.delete());
});

test("Step 3a Repository Methods: generateFixtures (3 formats), shuffleDraw, and cancelTournament freeing day_schedules ranges", async () => {
  const TURF_ID = "turf_step3a";
  const TOUR_KO = "tour_3a_ko";
  const TOUR_LG = "tour_3a_lg";
  const TOUR_GK = "tour_3a_gk";

  const futureDateA = new Date(Date.now() + 8 * 86400 * 1000).toISOString().slice(0, 10);
  const futureDateB = new Date(Date.now() + 9 * 86400 * 1000).toISOString().slice(0, 10);
  const dayAStartMs = Date.parse(`${futureDateA}T00:00:00Z`);
  const dayBStartMs = Date.parse(`${futureDateB}T00:00:00Z`);
  const futureStartIso = new Date(Date.now() + 7 * 86400 * 1000).toISOString().slice(0, 10);
  const futureEndIso = new Date(Date.now() + 14 * 86400 * 1000).toISOString().slice(0, 10);
  const futureDeadlineIso = new Date(Date.now() + 5 * 86400 * 1000).toISOString().slice(0, 10);

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(OWNER_UID).set({
      userId: OWNER_UID,
      role: "owner",
      primaryTurfId: TURF_ID,
      displayName: "Step3a Owner",
      handle: "@step3a_owner",
      city: "Serrekunda",
      matchesPlayed: 0,
      wins: 0,
      trophies: 0,
      createdAt: pastTimestamp(),
    });
    await db.collection("turfs").doc(TURF_ID).set({
      ownerId: OWNER_UID,
      name: "Step3a Arena",
      area: "Serrekunda",
      city: "Serrekunda, The Gambia",
      latitude: 13.44,
      longitude: -16.68,
      pricePerHour: 500,
      primaryFormat: "7-a-side",
      amenities: ["Floodlights"],
      timeSlots: ["18:00-19:00"],
      openTime: "08:00",
      closeTime: "23:00",
      verificationStatus: "verified",
      isOpen: true,
      createdAt: pastTimestamp(),
    });
  });

  const ownerDb = testEnv.authenticatedContext(OWNER_UID, { email: "owner@gm.com", email_verified: true }).firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: "alice@gm.com", email_verified: true }).firestore();
  const teams6 = ["Young Stars", "Hawks", "Real Banjul", "Brikama", "Wallidan", "Gamtel"];

  const makeTourDoc = (name, defaultFormat = "knockout") => ({
    ownerId: OWNER_UID,
    turfId: TURF_ID,
    turfName: "Step3a Arena",
    turfArea: "Serrekunda",
    name,
    bannerPhoto: "",
    format: defaultFormat,
    stage: "registration",
    startDate: futureStartIso,
    endDate: futureEndIso,
    registrationDeadline: futureDeadlineIso,
    maxTeams: 8,
    entryFee: 500,
    prizeText: "D15,000",
    rules: "Standard rules",
    status: "open",
    approvedCount: 6,
    pendingCount: 0,
    registeredTeamsCount: 6,
    approvedTeamNames: teams6,
    createdAt: pastTimestamp(),
    updatedAt: pastTimestamp(),
  });

  const matchPayload = ({ round, matchNumber, stage, group = null, matchday = null, homeTeam, awayTeam, status = "scheduled", winner = null, nextMatchId = null, slot = null, createdAt = pastTimestamp() }) => ({
    round,
    matchNumber,
    stage,
    group,
    matchday,
    homeTeam,
    awayTeam,
    status,
    scheduledAtMillis: null,
    durationMinutes: null,
    homeScore: null,
    awayScore: null,
    decidedOnPenalties: false,
    penaltyWinner: null,
    walkover: false,
    winner,
    nextMatchId,
    slot,
    createdAt,
    updatedAt: pastTimestamp(),
  });

  // --- 1. generateFixtures: KNOCKOUT (6 teams -> 4 QF incl 2 BYEs + 2 SF + 1 Final) ---
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("tournaments").doc(TOUR_KO).set(makeTourDoc("KO Cup", "knockout"));
  });

  const koBatch = ownerDb.batch();
  const koMatches = [
    { id: "r1_m1", round: 1, matchNumber: 1, stage: "knockout", homeTeam: "Young Stars", awayTeam: "Wallidan", status: "scheduled", nextMatchId: "r2_m1", slot: "home" },
    { id: "r1_m2", round: 1, matchNumber: 2, stage: "knockout", homeTeam: "Hawks", awayTeam: "Gamtel", status: "scheduled", nextMatchId: "r2_m1", slot: "away" },
    { id: "r1_m3", round: 1, matchNumber: 3, stage: "knockout", homeTeam: "Real Banjul", awayTeam: "BYE", status: "completed", winner: "Real Banjul", nextMatchId: "r2_m2", slot: "home" },
    { id: "r1_m4", round: 1, matchNumber: 4, stage: "knockout", homeTeam: "Brikama", awayTeam: "BYE", status: "completed", winner: "Brikama", nextMatchId: "r2_m2", slot: "away" },
    { id: "r2_m1", round: 2, matchNumber: 1, stage: "knockout", homeTeam: "Winner QF 1", awayTeam: "Winner QF 2", status: "scheduled", nextMatchId: "r3_m1", slot: "home" },
    { id: "r2_m2", round: 2, matchNumber: 2, stage: "knockout", homeTeam: "Real Banjul", awayTeam: "Brikama", status: "scheduled", nextMatchId: "r3_m1", slot: "away" },
    { id: "r3_m1", round: 3, matchNumber: 1, stage: "knockout", homeTeam: "Winner SF 1", awayTeam: "Winner SF 2", status: "scheduled" },
  ];
  koMatches.forEach((m) => koBatch.set(ownerDb.collection("tournaments").doc(TOUR_KO).collection("matches").doc(m.id), matchPayload(m)));
  koBatch.update(ownerDb.collection("tournaments").doc(TOUR_KO), {
    format: "knockout",
    stage: "knockout",
    groupCount: null,
    advancePerGroup: null,
    groups: {},
    groupQualifiers: {},
    status: "ongoing",
    updatedAt: pastTimestamp(),
  });
  await assertSucceeds(koBatch.commit());

  // Player cannot generate/overwrite fixtures
  await assertFails(aliceDb.collection("tournaments").doc(TOUR_KO).collection("matches").doc("r1_m1").set(matchPayload(koMatches[0])));

  // --- 2. shuffleDraw on unscheduled KNOCKOUT (incl. BYE match while r2_m2 is unscheduled) ---
  const r1m1Before = await ownerDb.collection("tournaments").doc(TOUR_KO).collection("matches").doc("r1_m1").get();
  const r1m3Before = await ownerDb.collection("tournaments").doc(TOUR_KO).collection("matches").doc("r1_m3").get();
  const koShuffleBatch = ownerDb.batch();
  koShuffleBatch.set(
    ownerDb.collection("tournaments").doc(TOUR_KO).collection("matches").doc("r1_m1"),
    matchPayload({ ...koMatches[0], homeTeam: "Gamtel", awayTeam: "Brikama", createdAt: r1m1Before.data().createdAt }),
  );
  koShuffleBatch.set(
    ownerDb.collection("tournaments").doc(TOUR_KO).collection("matches").doc("r1_m3"),
    matchPayload({ ...koMatches[2], homeTeam: "Wallidan", winner: "Wallidan", createdAt: r1m3Before.data().createdAt }),
  );
  await assertSucceeds(koShuffleBatch.commit());

  // --- 3. generateFixtures: LEAGUE (switch format from knockout default to league on generate) ---
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("tournaments").doc(TOUR_LG).set(makeTourDoc("League Cup", "knockout"));
  });
  const lgBatch = ownerDb.batch();
  lgBatch.set(
    ownerDb.collection("tournaments").doc(TOUR_LG).collection("matches").doc("lg_md1_m1"),
    matchPayload({ round: 1, matchNumber: 1, stage: "league", matchday: 1, homeTeam: "Young Stars", awayTeam: "Gamtel" }),
  );
  lgBatch.update(ownerDb.collection("tournaments").doc(TOUR_LG), {
    format: "league",
    stage: "league",
    groupCount: null,
    advancePerGroup: null,
    groups: {},
    groupQualifiers: {},
    status: "ongoing",
    updatedAt: pastTimestamp(),
  });
  await assertSucceeds(lgBatch.commit());

  // --- 4. generateFixtures & shuffleDraw: GROUPS + KNOCKOUT ---
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("tournaments").doc(TOUR_GK).set(makeTourDoc("Groups Cup", "knockout"));
  });
  const gkBatch = ownerDb.batch();
  gkBatch.set(
    ownerDb.collection("tournaments").doc(TOUR_GK).collection("matches").doc("grp_a_md1_m1"),
    matchPayload({ round: 1, matchNumber: 1, stage: "group", group: "A", matchday: 1, homeTeam: "Young Stars", awayTeam: "Hawks" }),
  );
  gkBatch.set(
    ownerDb.collection("tournaments").doc(TOUR_GK).collection("matches").doc("grp_b_md1_m1"),
    matchPayload({ round: 1, matchNumber: 2, stage: "group", group: "B", matchday: 1, homeTeam: "Brikama", awayTeam: "Wallidan" }),
  );
  gkBatch.update(ownerDb.collection("tournaments").doc(TOUR_GK), {
    format: "groups_knockout",
    stage: "groups",
    groupCount: 2,
    advancePerGroup: 2,
    groups: { A: ["Young Stars", "Hawks", "Real Banjul"], B: ["Brikama", "Wallidan", "Gamtel"] },
    groupQualifiers: {},
    status: "ongoing",
    updatedAt: pastTimestamp(),
  });
  await assertSucceeds(gkBatch.commit());

  // Shuffle Groups + Knockout (updates match docs + groups map cleanly)
  const gkM1Before = await ownerDb.collection("tournaments").doc(TOUR_GK).collection("matches").doc("grp_a_md1_m1").get();
  const gkShuffleBatch = ownerDb.batch();
  gkShuffleBatch.set(
    ownerDb.collection("tournaments").doc(TOUR_GK).collection("matches").doc("grp_a_md1_m1"),
    matchPayload({
      round: 1,
      matchNumber: 1,
      stage: "group",
      group: "A",
      matchday: 1,
      homeTeam: "Gamtel",
      awayTeam: "Real Banjul",
      createdAt: gkM1Before.data().createdAt,
    }),
  );
  gkShuffleBatch.update(ownerDb.collection("tournaments").doc(TOUR_GK), {
    groups: { A: ["Gamtel", "Real Banjul", "Hawks"], B: ["Young Stars", "Wallidan", "Brikama"] },
    updatedAt: pastTimestamp(),
  });
  await assertSucceeds(gkShuffleBatch.commit());

  // --- 5. cancelTournament: frees ALL reserved tournament ranges across days without touching player/walk_in ranges ---
  const rId1 = `tour_${TOUR_GK}_grp_a_md1_m1`;
  const rId2 = `tour_${TOUR_GK}_grp_b_md1_m1`;
  const rId3 = `tour_${TOUR_GK}_grp_a_md2_m1`;

  await assertSucceeds(
    ownerDb.collection("tournaments").doc(TOUR_GK).collection("matches").doc("grp_a_md1_m1").update({
      scheduledAtMillis: dayAStartMs + 960 * 60000,
      durationMinutes: 60,
      updatedAt: pastTimestamp(),
    }),
  );
  await assertSucceeds(
    ownerDb.collection("tournaments").doc(TOUR_GK).collection("matches").doc("grp_b_md1_m1").update({
      scheduledAtMillis: dayAStartMs + 1080 * 60000,
      durationMinutes: 60,
      updatedAt: pastTimestamp(),
    }),
  );
  await assertSucceeds(
    ownerDb.collection("tournaments").doc(TOUR_GK).collection("matches").doc("grp_a_md2_m1").set({
      ...matchPayload({ round: 2, matchNumber: 1, stage: "group", group: "A", matchday: 2, homeTeam: "Hawks", awayTeam: "Real Banjul" }),
      scheduledAtMillis: dayBStartMs + 1020 * 60000,
      durationMinutes: 60,
    }),
  );

  // Seed day_schedules on futureDateA (with an unrelated player booking + 2 tournament ranges) & futureDateB (walk_in + 1 tournament range)
  const schedARef = ownerDb.collection("turfs").doc(TURF_ID).collection("day_schedules").doc(futureDateA);
  const schedBRef = ownerDb.collection("turfs").doc(TURF_ID).collection("day_schedules").doc(futureDateB);
  const playerRange = {
    id: "bk_unrelated_player",
    kind: "player",
    status: "booked",
    startMinute: 600,
    endMinute: 660,
    startAtMillis: dayAStartMs + 600 * 60000,
    endAtMillis: dayAStartMs + 660 * 60000,
    durationMinutes: 60,
  };
  const walkinRange = {
    id: "wk_unrelated",
    kind: "walk_in",
    status: "booked",
    startMinute: 720,
    endMinute: 780,
    startAtMillis: dayBStartMs + 720 * 60000,
    endAtMillis: dayBStartMs + 780 * 60000,
    durationMinutes: 60,
  };
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("turfs").doc(TURF_ID).collection("day_schedules").doc(futureDateA).set({
      date: futureDateA,
      ranges: {
        bk_unrelated_player: playerRange,
        [rId1]: { id: rId1, kind: "tournament", status: "booked", startMinute: 960, endMinute: 1020, startAtMillis: dayAStartMs + 960 * 60000, endAtMillis: dayAStartMs + 1020 * 60000, durationMinutes: 60 },
        [rId2]: { id: rId2, kind: "tournament", status: "booked", startMinute: 1080, endMinute: 1140, startAtMillis: dayAStartMs + 1080 * 60000, endAtMillis: dayAStartMs + 1140 * 60000, durationMinutes: 60 },
      },
      lastChangedRangeId: rId2,
      updatedAt: pastTimestamp(),
    });
    await db.collection("turfs").doc(TURF_ID).collection("day_schedules").doc(futureDateB).set({
      date: futureDateB,
      ranges: {
        wk_unrelated: walkinRange,
        [rId3]: { id: rId3, kind: "tournament", status: "booked", startMinute: 1020, endMinute: 1080, startAtMillis: dayBStartMs + 1020 * 60000, endAtMillis: dayBStartMs + 1080 * 60000, durationMinutes: 60 },
      },
      lastChangedRangeId: rId3,
      updatedAt: pastTimestamp(),
    });
  });

  // Execute cancelTournament steps: mark cancelled, then free each tournament range per schedule transaction
  await assertSucceeds(
    ownerDb.collection("tournaments").doc(TOUR_GK).update({
      status: "cancelled",
      updatedAt: pastTimestamp(),
    }),
  );

  for (const [schedRef, dateIso, rKey] of [
    [schedARef, futureDateA, rId1],
    [schedARef, futureDateA, rId2],
    [schedBRef, futureDateB, rId3],
  ]) {
    const snap = await assertSucceeds(schedRef.get());
    const nextRanges = { ...snap.data().ranges };
    delete nextRanges[rKey];
    await assertSucceeds(
      schedRef.update({
        date: dateIso,
        ranges: nextRanges,
        lastChangedRangeId: rKey,
        updatedAt: pastTimestamp(),
      }),
    );
  }

  const finalSchedA = await assertSucceeds(schedARef.get());
  const finalSchedB = await assertSucceeds(schedBRef.get());
  if (Object.keys(finalSchedA.data().ranges).length !== 1 || !finalSchedA.data().ranges["bk_unrelated_player"]) {
    throw new Error("Expected only bk_unrelated_player to remain on futureDateA after cancelTournament");
  }
  if (Object.keys(finalSchedB.data().ranges).length !== 1 || !finalSchedB.data().ranges["wk_unrelated"]) {
    throw new Error("Expected only wk_unrelated to remain on futureDateB after cancelTournament");
  }
});

test("Step 3b Repository Methods: scheduleTournamentMatch (reserve/clash/move across days), saveMatchResult (advancement/penalties/walkover/locks), confirmGroupQualifiers & league tiebreak", async () => {
  const TURF_ID = "turf_step3b";
  const TOUR_GK = "tour_3b_gk";
  const TOUR_LG = "tour_3b_lg";

  const date1 = new Date(Date.now() + 10 * 86400 * 1000).toISOString().slice(0, 10);
  const date2 = new Date(Date.now() + 11 * 86400 * 1000).toISOString().slice(0, 10);
  const date3 = new Date(Date.now() + 12 * 86400 * 1000).toISOString().slice(0, 10);
  const d1Start = Date.parse(`${date1}T00:00:00Z`);
  const d2Start = Date.parse(`${date2}T00:00:00Z`);
  const d3Start = Date.parse(`${date3}T00:00:00Z`);

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(OWNER_UID).set({
      userId: OWNER_UID,
      role: "owner",
      primaryTurfId: TURF_ID,
      displayName: "Step3b Owner",
      handle: "@step3b_owner",
      city: "Serrekunda",
      matchesPlayed: 0,
      wins: 0,
      trophies: 0,
      createdAt: pastTimestamp(),
    });
    await db.collection("turfs").doc(TURF_ID).set({
      ownerId: OWNER_UID,
      name: "Step3b Arena",
      area: "Serrekunda",
      city: "Serrekunda, The Gambia",
      latitude: 13.44,
      longitude: -16.68,
      pricePerHour: 500,
      primaryFormat: "7-a-side",
      amenities: ["Floodlights"],
      timeSlots: ["18:00-19:00"],
      openTime: "08:00",
      closeTime: "23:00",
      maxBookingMinutes: 180,
      verificationStatus: "verified",
      isOpen: true,
      createdAt: pastTimestamp(),
    });

    // Existing booking & walk-in on date1 and date2
    await db.collection("turfs").doc(TURF_ID).collection("day_schedules").doc(date1).set({
      date: date1,
      ranges: {
        bk_player_10: {
          id: "bk_player_10",
          kind: "player",
          status: "booked",
          startMinute: 600,
          endMinute: 660,
          startAtMillis: d1Start + 600 * 60000,
          endAtMillis: d1Start + 660 * 60000,
          durationMinutes: 60,
        },
        wk_walkin_14: {
          id: "wk_walkin_14",
          kind: "walk_in",
          status: "booked",
          startMinute: 840,
          endMinute: 900,
          startAtMillis: d1Start + 840 * 60000,
          endAtMillis: d1Start + 900 * 60000,
          durationMinutes: 60,
        },
      },
      lastChangedRangeId: "wk_walkin_14",
      updatedAt: pastTimestamp(),
    });
    await db.collection("turfs").doc(TURF_ID).collection("day_schedules").doc(date2).set({
      date: date2,
      ranges: {
        blk_maint_12: {
          id: "blk_maint_12",
          kind: "block",
          status: "blocked",
          startMinute: 720,
          endMinute: 780,
          startAtMillis: d2Start + 720 * 60000,
          endAtMillis: d2Start + 780 * 60000,
          durationMinutes: 60,
        },
      },
      lastChangedRangeId: "blk_maint_12",
      updatedAt: pastTimestamp(),
    });
  });

  const ownerDb = testEnv.authenticatedContext(OWNER_UID, { email: "owner@gm.com", email_verified: true }).firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: "alice@gm.com", email_verified: true }).firestore();

  const matchPayload = ({ round, matchNumber, stage, group = null, matchday = null, homeTeam, awayTeam, status = "scheduled", nextMatchId = null, slot = null }) => ({
    round,
    matchNumber,
    stage,
    group,
    matchday,
    homeTeam,
    awayTeam,
    status,
    scheduledAtMillis: null,
    durationMinutes: null,
    homeScore: null,
    awayScore: null,
    decidedOnPenalties: false,
    penaltyWinner: null,
    walkover: false,
    winner: null,
    nextMatchId,
    slot,
    createdAt: pastTimestamp(),
    updatedAt: pastTimestamp(),
  });

  // Seed Groups + Knockout tournament with 2 groups of 3 teams (top 2 advance)
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("tournaments").doc(TOUR_GK).set({
      ownerId: OWNER_UID,
      turfId: TURF_ID,
      turfName: "Step3b Arena",
      turfArea: "Serrekunda",
      name: "Step3b Champions",
      bannerPhoto: "",
      format: "groups_knockout",
      stage: "groups",
      groupCount: 2,
      advancePerGroup: 2,
      groups: {
        A: ["A1 FC", "A2 FC", "A3 FC"],
        B: ["B1 FC", "B2 FC", "B3 FC"],
      },
      groupQualifiers: {},
      startDate: date1,
      endDate: date3,
      registrationDeadline: date1,
      maxTeams: 8,
      entryFee: 500,
      prizeText: "D25,000",
      rules: "Standard rules",
      status: "ongoing",
      approvedCount: 6,
      pendingCount: 0,
      registeredTeamsCount: 6,
      approvedTeamNames: ["A1 FC", "A2 FC", "A3 FC", "B1 FC", "B2 FC", "B3 FC"],
      createdAt: pastTimestamp(),
      updatedAt: pastTimestamp(),
    });
    const mBatch = db.batch();
    mBatch.set(db.collection("tournaments").doc(TOUR_GK).collection("matches").doc("ga_1"), matchPayload({ round: 1, matchNumber: 1, stage: "group", group: "A", matchday: 1, homeTeam: "A1 FC", awayTeam: "A2 FC" }));
    mBatch.set(db.collection("tournaments").doc(TOUR_GK).collection("matches").doc("ga_2"), matchPayload({ round: 2, matchNumber: 2, stage: "group", group: "A", matchday: 2, homeTeam: "A1 FC", awayTeam: "A3 FC" }));
    mBatch.set(db.collection("tournaments").doc(TOUR_GK).collection("matches").doc("ga_3"), matchPayload({ round: 3, matchNumber: 3, stage: "group", group: "A", matchday: 3, homeTeam: "A2 FC", awayTeam: "A3 FC" }));
    mBatch.set(db.collection("tournaments").doc(TOUR_GK).collection("matches").doc("gb_1"), matchPayload({ round: 1, matchNumber: 4, stage: "group", group: "B", matchday: 1, homeTeam: "B1 FC", awayTeam: "B2 FC" }));
    mBatch.set(db.collection("tournaments").doc(TOUR_GK).collection("matches").doc("gb_2"), matchPayload({ round: 2, matchNumber: 5, stage: "group", group: "B", matchday: 2, homeTeam: "B1 FC", awayTeam: "B3 FC" }));
    mBatch.set(db.collection("tournaments").doc(TOUR_GK).collection("matches").doc("gb_3"), matchPayload({ round: 3, matchNumber: 6, stage: "group", group: "B", matchday: 3, homeTeam: "B2 FC", awayTeam: "B3 FC" }));
    await mBatch.commit();
  });

  // --- 1. scheduleTournamentMatch: reserve on date1 (16:00-17:00), verify player booking clash blocked, then move to date2 freeing date1 ---
  const rangeIdGa1 = `tour_${TOUR_GK}_ga_1`;
  const sched1Ref = ownerDb.collection("turfs").doc(TURF_ID).collection("day_schedules").doc(date1);
  const sched2Ref = ownerDb.collection("turfs").doc(TURF_ID).collection("day_schedules").doc(date2);
  const ga1Ref = ownerDb.collection("tournaments").doc(TOUR_GK).collection("matches").doc("ga_1");

  const s1Before = await sched1Ref.get();
  const reserveBatch1 = ownerDb.batch();
  reserveBatch1.update(sched1Ref, {
    date: date1,
    ranges: {
      ...s1Before.data().ranges,
      [rangeIdGa1]: {
        id: rangeIdGa1,
        kind: "tournament",
        status: "booked",
        startMinute: 960,
        endMinute: 1020,
        startAtMillis: d1Start + 960 * 60000,
        endAtMillis: d1Start + 1020 * 60000,
        durationMinutes: 60,
      },
    },
    lastChangedRangeId: rangeIdGa1,
    updatedAt: pastTimestamp(),
  });
  reserveBatch1.update(ga1Ref, {
    scheduledAtMillis: d1Start + 960 * 60000,
    durationMinutes: 60,
    updatedAt: pastTimestamp(),
  });
  await assertSucceeds(reserveBatch1.commit());

  // Players CANNOT overwrite tournament range in day_schedules
  const s1AfterReserve = await aliceDb.collection("turfs").doc(TURF_ID).collection("day_schedules").doc(date1).get();
  await assertFails(
    aliceDb.collection("turfs").doc(TURF_ID).collection("day_schedules").doc(date1).update({
      date: date1,
      ranges: {
        ...s1AfterReserve.data().ranges,
        [rangeIdGa1]: { ...s1AfterReserve.data().ranges[rangeIdGa1], status: "cancelled" },
      },
      lastChangedRangeId: rangeIdGa1,
      updatedAt: pastTimestamp(),
    }),
  );

  // Move ga_1 from date1 to date2 (17:00-18:00) atomically: removes rangeIdGa1 from date1 without touching bk_player_10/wk_walkin_14, adds rangeIdGa1 to date2 without touching blk_maint_12
  const [s1MoveSnap, s2MoveSnap] = await Promise.all([sched1Ref.get(), sched2Ref.get()]);
  const nextS1Ranges = { ...s1MoveSnap.data().ranges };
  delete nextS1Ranges[rangeIdGa1];
  const moveBatch = ownerDb.batch();
  moveBatch.update(sched1Ref, {
    date: date1,
    ranges: nextS1Ranges,
    lastChangedRangeId: rangeIdGa1,
    updatedAt: pastTimestamp(),
  });
  moveBatch.update(sched2Ref, {
    date: date2,
    ranges: {
      ...s2MoveSnap.data().ranges,
      [rangeIdGa1]: {
        id: rangeIdGa1,
        kind: "tournament",
        status: "booked",
        startMinute: 1020,
        endMinute: 1080,
        startAtMillis: d2Start + 1020 * 60000,
        endAtMillis: d2Start + 1080 * 60000,
        durationMinutes: 60,
      },
    },
    lastChangedRangeId: rangeIdGa1,
    updatedAt: pastTimestamp(),
  });
  moveBatch.update(ga1Ref, {
    scheduledAtMillis: d2Start + 1020 * 60000,
    durationMinutes: 60,
    updatedAt: pastTimestamp(),
  });
  await assertSucceeds(moveBatch.commit());

  const [d1AfterMove, d2AfterMove] = await Promise.all([sched1Ref.get(), sched2Ref.get()]);
  if (d1AfterMove.data().ranges[rangeIdGa1] || !d1AfterMove.data().ranges["bk_player_10"] || !d1AfterMove.data().ranges["wk_walkin_14"]) {
    throw new Error("Expected date1 to free tournament range while keeping existing player & walk-in ranges");
  }
  if (!d2AfterMove.data().ranges[rangeIdGa1] || !d2AfterMove.data().ranges["blk_maint_12"]) {
    throw new Error("Expected date2 to contain moved tournament range and existing block range");
  }

  // --- 2. Complete all 6 group matches (draws, normal wins, walkover 3-0) ---
  const grpResultsBatch = ownerDb.batch();
  grpResultsBatch.update(ga1Ref, { status: "completed", homeScore: 2, awayScore: 0, winner: "A1 FC", updatedAt: pastTimestamp() });
  grpResultsBatch.update(ownerDb.collection("tournaments").doc(TOUR_GK).collection("matches").doc("ga_2"), { status: "completed", homeScore: 3, awayScore: 0, walkover: true, winner: "A1 FC", updatedAt: pastTimestamp() });
  grpResultsBatch.update(ownerDb.collection("tournaments").doc(TOUR_GK).collection("matches").doc("ga_3"), { status: "completed", homeScore: 1, awayScore: 1, winner: null, updatedAt: pastTimestamp() });
  grpResultsBatch.update(ownerDb.collection("tournaments").doc(TOUR_GK).collection("matches").doc("gb_1"), { status: "completed", homeScore: 1, awayScore: 0, winner: "B1 FC", updatedAt: pastTimestamp() });
  grpResultsBatch.update(ownerDb.collection("tournaments").doc(TOUR_GK).collection("matches").doc("gb_2"), { status: "completed", homeScore: 2, awayScore: 0, winner: "B1 FC", updatedAt: pastTimestamp() });
  grpResultsBatch.update(ownerDb.collection("tournaments").doc(TOUR_GK).collection("matches").doc("gb_3"), { status: "completed", homeScore: 2, awayScore: 1, winner: "B2 FC", updatedAt: pastTimestamp() });
  await assertSucceeds(grpResultsBatch.commit());

  // --- 3. Confirm Qualifiers & Generate Knockout -> moves stage='knockout', creates ko_r1_m1, ko_r1_m2, ko_r2_m1, and LOCKS all group matches ---
  const koSf1 = ownerDb.collection("tournaments").doc(TOUR_GK).collection("matches").doc("ko_r1_m1");
  const koSf2 = ownerDb.collection("tournaments").doc(TOUR_GK).collection("matches").doc("ko_r1_m2");
  const koFinal = ownerDb.collection("tournaments").doc(TOUR_GK).collection("matches").doc("ko_r2_m1");

  const confirmQualBatch = ownerDb.batch();
  confirmQualBatch.update(ownerDb.collection("tournaments").doc(TOUR_GK), {
    stage: "knockout",
    groupQualifiers: {
      A: ["A1 FC", "A2 FC"],
      B: ["B1 FC", "B2 FC"],
    },
    updatedAt: pastTimestamp(),
  });
  confirmQualBatch.set(koSf1, matchPayload({ round: 1, matchNumber: 1, stage: "knockout", homeTeam: "A1 FC", awayTeam: "B2 FC", nextMatchId: "ko_r2_m1", slot: "home" }));
  confirmQualBatch.set(koSf2, matchPayload({ round: 1, matchNumber: 2, stage: "knockout", homeTeam: "B1 FC", awayTeam: "A2 FC", nextMatchId: "ko_r2_m1", slot: "away" }));
  confirmQualBatch.set(koFinal, matchPayload({ round: 2, matchNumber: 1, stage: "knockout", homeTeam: "Winner SF 1", awayTeam: "Winner SF 2" }));
  await assertSucceeds(confirmQualBatch.commit());

  // Group match is now permanently LOCKED
  await assertFails(ga1Ref.update({ homeScore: 0, awayScore: 2, winner: "A2 FC", updatedAt: pastTimestamp() }));

  // --- 4. saveMatchResult on Knockout SF1 (penalty draw), edit SF1 before Final scheduled, schedule Final (locks SF1), then complete Final -> tournament completed ---
  const sf1PenBatch = ownerDb.batch();
  sf1PenBatch.update(koSf1, {
    status: "completed",
    homeScore: 1,
    awayScore: 1,
    decidedOnPenalties: true,
    penaltyWinner: "A1 FC",
    winner: "A1 FC",
    updatedAt: pastTimestamp(),
  });
  sf1PenBatch.update(koFinal, { homeTeam: "A1 FC", updatedAt: pastTimestamp() });
  await assertSucceeds(sf1PenBatch.commit());

  // Complete SF2 -> Winner advances to Final awayTeam
  const sf2WinBatch = ownerDb.batch();
  sf2WinBatch.update(koSf2, {
    status: "completed",
    homeScore: 2,
    awayScore: 0,
    winner: "B1 FC",
    updatedAt: pastTimestamp(),
  });
  sf2WinBatch.update(koFinal, { awayTeam: "B1 FC", updatedAt: pastTimestamp() });
  await assertSucceeds(sf2WinBatch.commit());

  // Final not yet scheduled/started -> owner CAN edit SF1 to B2 FC advancing
  const sf1EditBatch = ownerDb.batch();
  sf1EditBatch.update(koSf1, {
    status: "completed",
    homeScore: 1,
    awayScore: 2,
    decidedOnPenalties: false,
    penaltyWinner: null,
    winner: "B2 FC",
    updatedAt: pastTimestamp(),
  });
  sf1EditBatch.update(koFinal, { homeTeam: "B2 FC", updatedAt: pastTimestamp() });
  await assertSucceeds(sf1EditBatch.commit());

  // Schedule the Final on date3 -> SF1 & SF2 become LOCKED
  const finalRangeId = `tour_${TOUR_GK}_ko_r2_m1`;
  const sched3Ref = ownerDb.collection("turfs").doc(TURF_ID).collection("day_schedules").doc(date3);
  const schedFinalBatch = ownerDb.batch();
  schedFinalBatch.set(sched3Ref, {
    date: date3,
    ranges: {
      [finalRangeId]: {
        id: finalRangeId,
        kind: "tournament",
        status: "booked",
        startMinute: 1080,
        endMinute: 1140,
        startAtMillis: d3Start + 1080 * 60000,
        endAtMillis: d3Start + 1140 * 60000,
        durationMinutes: 60,
      },
    },
    lastChangedRangeId: finalRangeId,
    updatedAt: pastTimestamp(),
  });
  schedFinalBatch.update(koFinal, {
    scheduledAtMillis: d3Start + 1080 * 60000,
    durationMinutes: 60,
    updatedAt: pastTimestamp(),
  });
  await assertSucceeds(schedFinalBatch.commit());

  // Previous round matches MUST now fail edits
  await assertFails(koSf1.update({ homeScore: 3, awayScore: 0, winner: "A1 FC", updatedAt: pastTimestamp() }));

  // Complete Final -> tournament completes & winnerTeamName set -> all matches locked
  const finalResultBatch = ownerDb.batch();
  finalResultBatch.update(koFinal, {
    status: "completed",
    homeScore: 3,
    awayScore: 1,
    winner: "B2 FC",
    updatedAt: pastTimestamp(),
  });
  finalResultBatch.update(ownerDb.collection("tournaments").doc(TOUR_GK), {
    status: "completed",
    stage: "completed",
    winnerTeamName: "B2 FC",
    updatedAt: pastTimestamp(),
  });
  await assertSucceeds(finalResultBatch.commit());
  await assertFails(koFinal.update({ homeScore: 0, awayScore: 1, winner: "B1 FC", updatedAt: pastTimestamp() }));

  // --- 5. League tournament title tiebreak resolution -> completed ---
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("tournaments").doc(TOUR_LG).set({
      ownerId: OWNER_UID,
      turfId: TURF_ID,
      turfName: "Step3b Arena",
      turfArea: "Serrekunda",
      name: "Step3b League",
      bannerPhoto: "",
      format: "league",
      stage: "league",
      startDate: date1,
      endDate: date3,
      registrationDeadline: date1,
      maxTeams: 4,
      entryFee: 200,
      prizeText: "D10,000",
      rules: "Round-robin",
      status: "ongoing",
      approvedCount: 3,
      pendingCount: 0,
      registeredTeamsCount: 3,
      approvedTeamNames: ["L1 FC", "L2 FC", "L3 FC"],
      createdAt: pastTimestamp(),
      updatedAt: pastTimestamp(),
    });
    await db.collection("tournaments").doc(TOUR_LG).collection("matches").doc("lg_1").set(
      matchPayload({ round: 1, matchNumber: 1, stage: "league", matchday: 1, homeTeam: "L1 FC", awayTeam: "L2 FC", status: "completed" }),
    );
    await db.collection("tournaments").doc(TOUR_LG).collection("matches").doc("lg_live").set(
      matchPayload({ round: 2, matchNumber: 2, stage: "league", matchday: 2, homeTeam: "L1 FC", awayTeam: "L3 FC", status: "scheduled" }),
    );
  });

  // --- 6. Live match lifecycle: Start match -> live score increments keeping updatedAt -> undo -> Finish match ---
  const lgLiveRef = ownerDb.collection("tournaments").doc(TOUR_LG).collection("matches").doc("lg_live");
  const startStamp = pastTimestamp();
  await assertSucceeds(
    lgLiveRef.update({
      status: "live",
      homeScore: 0,
      awayScore: 0,
      updatedAt: startStamp,
    }),
  );
  // Players still cannot update live match scores
  await assertFails(
    aliceDb.collection("tournaments").doc(TOUR_LG).collection("matches").doc("lg_live").update({
      homeScore: 1,
      awayScore: 0,
    }),
  );
  // Owner saves live goal increment without touching updatedAt (keeps start timestamp anchored)
  await assertSucceeds(
    lgLiveRef.update({
      homeScore: 1,
      awayScore: 0,
    }),
  );
  const afterGoalSnap = await lgLiveRef.get();
  if (
    afterGoalSnap.data().homeScore !== 1 ||
    afterGoalSnap.data().updatedAt.toMillis() !== startStamp.getTime()
  ) {
    throw new Error("Expected live goal save to preserve start updatedAt anchor");
  }
  // Undo goal reverts score cleanly
  await assertSucceeds(
    lgLiveRef.update({
      homeScore: 0,
      awayScore: 0,
    }),
  );
  // Finish match sets completed + winner
  await assertSucceeds(
    lgLiveRef.update({
      status: "completed",
      homeScore: 2,
      awayScore: 1,
      winner: "L1 FC",
      updatedAt: pastTimestamp(),
    }),
  );

  await assertSucceeds(
    ownerDb.collection("tournaments").doc(TOUR_LG).update({
      status: "completed",
      stage: "completed",
      winnerTeamName: "L2 FC",
      updatedAt: pastTimestamp(),
    }),
  );
});

test("Turf Opening hours: dedicated openingHours field (Set hours / after-midnight / 24_7), past-closing block, and keeping/completing pre-existing bookings", async () => {
  const TURF_ID = "turf_opening_hours";
  const futureDate = new Date(Date.now() + 4 * 86400 * 1000).toISOString().slice(0, 10);
  const dayStartMs = Date.parse(`${futureDate}T00:00:00Z`);

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(OWNER_UID).set({
      userId: OWNER_UID,
      role: "owner",
      primaryTurfId: TURF_ID,
      displayName: "Hours Owner",
      handle: "@hours_owner",
      city: "Serrekunda",
      matchesPlayed: 0,
      wins: 0,
      trophies: 0,
      createdAt: pastTimestamp(),
    });
    await db.collection("turfs").doc(TURF_ID).set({
      ownerId: OWNER_UID,
      name: "Night Lights Arena",
      area: "Serrekunda",
      city: "Serrekunda, The Gambia",
      latitude: 13.44,
      longitude: -16.68,
      pricePerHour: 500,
      primaryFormat: "7-a-side",
      amenities: ["Floodlights"],
      timeSlots: ["18:00-19:00"],
      openTime: "08:00",
      closeTime: "23:00",
      maxBookingMinutes: 180,
      verificationStatus: "verified",
      isOpen: true,
      createdAt: pastTimestamp(),
    });
    // Pre-existing player booking at 10:00–11:00 GMT created before hours change
    await db.collection("turfs").doc(TURF_ID).collection("day_schedules").doc(futureDate).set({
      date: futureDate,
      ranges: {
        bk_morning_existing: {
          id: "bk_morning_existing",
          kind: "player",
          status: "booked",
          startMinute: 600,
          endMinute: 660,
          startAtMillis: dayStartMs + 600 * 60000,
          endAtMillis: dayStartMs + 660 * 60000,
          durationMinutes: 60,
        },
      },
      lastChangedRangeId: "bk_morning_existing",
      updatedAt: pastTimestamp(),
    });
  });

  const ownerDb = testEnv.authenticatedContext(OWNER_UID, { email: "owner@gm.com", email_verified: true }).firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: "alice@gm.com", email_verified: true }).firestore();
  const turfRef = ownerDb.collection("turfs").doc(TURF_ID);
  const schedRef = ownerDb.collection("turfs").doc(TURF_ID).collection("day_schedules").doc(futureDate);
  const aliceSchedRef = aliceDb.collection("turfs").doc(TURF_ID).collection("day_schedules").doc(futureDate);

  const hhMm = (m) => `${String(Math.floor(m / 60)).padStart(2, "0")}:${String(m % 60).padStart(2, "0")}`;
  async function attemptAliceBook(bookingId, startMin, endMin) {
    const batch = aliceDb.batch();
    const snap = await aliceSchedRef.get();
    const quotaRef = aliceDb.collection("users").doc(ALICE_UID).collection("quotas").doc("bookings");
    const qSnap = await quotaRef.get();
    const startMs = dayStartMs + startMin * 60000;
    const endMs = dayStartMs + endMin * 60000;
    const dur = endMin - startMin;
    const price = Math.round((dur * 500) / 60);
    batch.update(aliceSchedRef, {
      date: futureDate,
      ranges: {
        ...(snap.data().ranges || {}),
        [bookingId]: {
          id: bookingId,
          kind: "player",
          status: "booked",
          startMinute: startMin,
          endMinute: endMin,
          startAtMillis: startMs,
          endAtMillis: endMs,
          durationMinutes: dur,
        },
      },
      lastChangedRangeId: bookingId,
      updatedAt: pastTimestamp(),
    });
    batch.set(aliceDb.collection("turfs").doc(TURF_ID).collection("bookings").doc(bookingId), {
      source: "player",
      playerUserId: ALICE_UID,
      customerName: "Alice FC",
      phone: "+220 711 2233",
      date: futureDate,
      startTime: hhMm(startMin),
      endTime: hhMm(endMin),
      hours: dur / 60,
      totalPrice: price,
      paymentMethod: "cash",
      paid: false,
      rangeId: bookingId,
      startAtMillis: startMs,
      endAtMillis: endMs,
      durationMinutes: dur,
      turfId: TURF_ID,
      ownerId: OWNER_UID,
      status: "confirmed",
      createdAt: pastTimestamp(),
      updatedAt: pastTimestamp(),
    });
    batch.set(aliceDb.collection("users").doc(ALICE_UID).collection("bookings").doc(bookingId), {
      userId: ALICE_UID,
      turfId: TURF_ID,
      turfName: "Night Lights Arena",
      turfLocation: "Serrekunda, The Gambia",
      pricePerHour: 500,
      totalPrice: price,
      dateLabel: futureDate,
      dateIso: futureDate,
      timeSlot: `${hhMm(startMin)}-${hhMm(endMin)}`,
      startAtMillis: startMs,
      endAtMillis: endMs,
      durationMinutes: dur,
      rangeId: bookingId,
      pitchFormat: "7-a-side",
      status: "confirmed",
      createdAt: pastTimestamp(),
      updatedAt: pastTimestamp(),
    });
    const nextQuota = {
      activeBookings: { ...(qSnap.exists ? qSnap.data().activeBookings : {}), [bookingId]: endMs },
      lastBookingId: bookingId,
      updatedAt: pastTimestamp(),
    };
    if (qSnap.exists) batch.update(quotaRef, nextQuota);
    else batch.set(quotaRef, nextQuota);
    return batch.commit();
  }

  // 1. Invalid openingHours payloads MUST be rejected
  await assertFails(turfRef.update({
    openingHours: { mode: "custom", openTime: "16:00", closeTime: "16:00" },
    updatedAt: pastTimestamp(),
  }));
  await assertFails(turfRef.update({
    openingHours: { mode: "invalid", openTime: "08:00", closeTime: "23:00" },
    updatedAt: pastTimestamp(),
  }));
  await assertFails(aliceDb.collection("turfs").doc(TURF_ID).update({
    openingHours: { mode: "24_7", openTime: "00:00", closeTime: "24:00" },
    updatedAt: pastTimestamp(),
  }));

  // 2. Owner saves dedicated after-midnight openingHours (16:00 -> 02:00) WITHOUT touching form card fields
  await assertSucceeds(turfRef.update({
    openingHours: { mode: "custom", openTime: "16:00", closeTime: "02:00" },
    updatedAt: pastTimestamp(),
  }));
  const afterHoursSnap = await assertSucceeds(turfRef.get());
  if (afterHoursSnap.data().openTime !== "08:00" || afterHoursSnap.data().openingHours.closeTime !== "02:00") {
    throw new Error("Expected legacy card openTime unchanged and openingHours stored independently");
  }

  // 3. Slots outside 16:00–02:00 or running past 02:00 closing are REJECTED (player & tournament match)
  await assertFails(attemptAliceBook("bk_day_closed", 660, 720)); // 11:00–12:00 closed
  await assertFails(attemptAliceBook("bk_past_0200", 90, 150)); // 01:30–02:30 crosses 02:00 closing
  await assertFails(attemptAliceBook("bk_before_1600", 930, 990)); // 15:30–16:30 starts before 16:00

  const preSnap = await schedRef.get();
  await assertFails(schedRef.update({
    date: futureDate,
    ranges: {
      ...preSnap.data().ranges,
      tour_past_close: {
        id: "tour_past_close",
        kind: "tournament",
        status: "booked",
        startMinute: 90,
        endMinute: 150,
        startAtMillis: dayStartMs + 90 * 60000,
        endAtMillis: dayStartMs + 150 * 60000,
        durationMinutes: 60,
      },
    },
    lastChangedRangeId: "tour_past_close",
    updatedAt: pastTimestamp(),
  }));

  // 4. Slots inside overnight bands (00:30–01:30 and 22:00–24:00) SUCCEED even with pre-existing 10:00–11:00 range kept in doc
  await assertSucceeds(attemptAliceBook("bk_after_midnight", 30, 90)); // 00:30–01:30
  await assertSucceeds(attemptAliceBook("bk_late_night", 1320, 1440)); // 22:00–24:00

  // 5. Pre-existing kept out-of-hours booking (10:00–11:00) CAN still be marked completed/cancelled by owner
  const snapWithMorning = await schedRef.get();
  await assertSucceeds(schedRef.update({
    date: futureDate,
    ranges: {
      ...snapWithMorning.data().ranges,
      bk_morning_existing: {
        ...snapWithMorning.data().ranges.bk_morning_existing,
        status: "completed",
      },
    },
    lastChangedRangeId: "bk_morning_existing",
    updatedAt: pastTimestamp(),
  }));

  // 6. Owner switches openingHours to 24/7 -> tournament match at 03:00–04:00 now SUCCEEDS
  await assertSucceeds(turfRef.update({
    openingHours: { mode: "24_7", openTime: "00:00", closeTime: "24:00" },
    updatedAt: pastTimestamp(),
  }));
  const snapBefore247 = await schedRef.get();
  await assertSucceeds(schedRef.update({
    date: futureDate,
    ranges: {
      ...snapBefore247.data().ranges,
      tour_247_early: {
        id: "tour_247_early",
        kind: "tournament",
        status: "booked",
        startMinute: 180,
        endMinute: 240,
        startAtMillis: dayStartMs + 180 * 60000,
        endAtMillis: dayStartMs + 240 * 60000,
        durationMinutes: 60,
      },
    },
    lastChangedRangeId: "tour_247_early",
    updatedAt: pastTimestamp(),
  }));
});



