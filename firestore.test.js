const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_123";
const BOB_UID = "bob_456";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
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

test("Unauthenticated user cannot read or write any user collection", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.doc(`users/${ALICE_UID}`).get());
  await assertFails(unauthDb.collection(`users/${ALICE_UID}/chatHistory`).get());
  await assertFails(
    unauthDb.doc(`users/${ALICE_UID}/actionLogs/log_1`).set({
      userId: ALICE_UID,
      category: "SYSTEM",
      message: "Unauthorized",
      createdAt: new Date(Date.now() - 1000),
    })
  );
});

test("User profile supports owner CRUD, blocks listing all users, ghost fields, and cross-user access", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.doc(`users/${ALICE_UID}`).set({
      userId: ALICE_UID,
      displayName: "Boss",
      voiceName: "David (Male)",
      alwaysOnMic: true,
      continuousThinking: true,
      lastExnessUrl: "https://my.exness.com/webtrading/",
      createdAt: created,
    })
  );

  await assertSucceeds(aliceDb.doc(`users/${ALICE_UID}`).get());
  await assertFails(aliceDb.collection("users").get());
  await assertFails(bobDb.doc(`users/${ALICE_UID}`).get());

  // Valid partial update
  await assertSucceeds(
    aliceDb.doc(`users/${ALICE_UID}`).update({
      alwaysOnMic: false,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject ghost field
  await assertFails(
    aliceDb.doc(`users/${ALICE_UID}`).update({
      isAdmin: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject immutable createdAt change and non-HTTPS URL
  await assertFails(
    aliceDb.doc(`users/${ALICE_UID}`).update({
      createdAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    aliceDb.doc(`users/${ALICE_UID}`).update({
      lastExnessUrl: "http://evil.example.com",
    })
  );
});

test("Tracked orders enforce OPEN creation, partial updates, and terminal-state locking", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const openedAt = new Date(Date.now() - 10000);

  // Reject creating an already-CLOSED order
  await assertFails(
    aliceDb.doc(`users/${ALICE_UID}/trackedOrders/ord_closed`).set({
      userId: ALICE_UID,
      symbol: "XAUUSD",
      side: "BUY",
      lots: 0.1,
      entryPrice: 2650.0,
      currentPrice: 2660.0,
      status: "CLOSED",
      realizedPnl: 100.0,
      openedAt,
    })
  );

  // Valid OPEN order
  await assertSucceeds(
    aliceDb.doc(`users/${ALICE_UID}/trackedOrders/ord_1`).set({
      userId: ALICE_UID,
      symbol: "XAUUSD",
      side: "BUY",
      lots: 0.1,
      entryPrice: 2650.0,
      currentPrice: 2652.0,
      stopLoss: 2640.0,
      takeProfit: 2670.0,
      status: "OPEN",
      realizedPnl: 20.0,
      strategy: "Breakout",
      notes: "Live entry",
      openedAt,
    })
  );

  // Cross-user blocked
  await assertFails(bobDb.doc(`users/${ALICE_UID}/trackedOrders/ord_1`).get());
  await assertFails(bobDb.collection(`users/${ALICE_UID}/trackedOrders`).get());

  // Update floating PnL allowed while OPEN
  await assertSucceeds(
    aliceDb.doc(`users/${ALICE_UID}/trackedOrders/ord_1`).update({
      currentPrice: 2658.0,
      realizedPnl: 80.0,
      updatedAt: new Date(Date.now() - 2000),
    })
  );

  // Close order (terminal state)
  await assertSucceeds(
    aliceDb.doc(`users/${ALICE_UID}/trackedOrders/ord_1`).update({
      currentPrice: 2665.0,
      status: "CLOSED",
      realizedPnl: 150.0,
      closedAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Subsequent edits to CLOSED order must fail
  await assertFails(
    aliceDb.doc(`users/${ALICE_UID}/trackedOrders/ord_1`).update({
      realizedPnl: 9999.0,
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Chat history, trade reports, strategies, and action logs enforce schema & bounds", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const now = new Date(Date.now() - 1000);

  await assertSucceeds(
    aliceDb.doc(`users/${ALICE_UID}/chatHistory/msg_1`).set({
      userId: ALICE_UID,
      fromUser: true,
      text: "Check gold M15 setup",
      fromVoice: true,
      category: "CHAT",
      mediaImages: [{ title: "Gold", imageUrl: "https://upload.wikimedia.org/gold.jpg" }],
      createdAt: now,
    })
  );
  await assertSucceeds(aliceDb.collection(`users/${ALICE_UID}/chatHistory`).get());
  await assertFails(
    aliceDb.doc(`users/${ALICE_UID}/chatHistory/msg_1`).update({ text: "Tampered" })
  );

  await assertSucceeds(
    aliceDb.doc(`users/${ALICE_UID}/tradeReports/rep_1`).set({
      userId: ALICE_UID,
      symbol: "XAUUSD",
      bias: "BULLISH",
      confidence: 82,
      summary: "Strong M15 breakout above resistance.",
      projectedPnl: 120.5,
      pageUrl: "https://my.exness.com/webtrading/",
      createdAt: now,
    })
  );
  await assertFails(
    aliceDb.doc(`users/${ALICE_UID}/tradeReports/rep_bad`).set({
      userId: ALICE_UID,
      symbol: "XAUUSD",
      bias: "BULLISH",
      confidence: 150, // Out of bounds
      summary: "Invalid confidence",
      projectedPnl: 10,
      pageUrl: "https://my.exness.com/webtrading/",
      createdAt: now,
    })
  );

  // Reject future timestamp
  await assertFails(
    aliceDb.doc(`users/${ALICE_UID}/actionLogs/log_future`).set({
      userId: ALICE_UID,
      category: "AI",
      message: "Future log",
      createdAt: new Date(Date.now() + 60000),
    })
  );
});
