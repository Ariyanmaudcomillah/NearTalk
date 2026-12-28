import test, { before, after, beforeEach } from "node:test";
import fs from "node:fs";
import {
  initializeTestEnvironment,
  assertSucceeds,
  assertFails,
} from "@firebase/rules-unit-testing";
import {
  doc,
  getDoc,
  setDoc,
  updateDoc,
  deleteDoc,
  collection,
  query,
  where,
  getDocs,
  serverTimestamp,
  Timestamp,
} from "firebase/firestore";

const PROJECT_ID = "gen-lang-client-0141056771";
const DATABASE_ID = "ai-studio-android-shuru-203e811e-a7b2-4096-a992-dfc881974049";
const RULES = fs.readFileSync("firestore.rules", "utf8");

let testEnv;

const futureTs = () => Timestamp.fromMillis(Date.now() + 7 * 24 * 60 * 60 * 1000);
const queueExpiryTs = () => Timestamp.fromMillis(Date.now() + 5 * 60 * 1000);
const pastTs = () => Timestamp.fromMillis(Date.now() - 60 * 1000);

function validUser(uid, overrides = {}) {
  return {
    userId: uid,
    gender: "unspecified",
    nickname: "TestUser",
    ageVerified: true,
    accountStatus: "active",
    authType: "account",
    anonymousAlias: "Stranger #1024",
    createdAt: serverTimestamp(),
    lastSeen: serverTimestamp(),
    expiresAt: futureTs(),
    activeChatId: "",
    isSearching: false,
    warningCount: 0,
    rulesAccepted: true,
    ...overrides,
  };
}

function validChat(chatId, p1, p2, overrides = {}) {
  return {
    chatId,
    participants: [p1, p2],
    participantAliases: { [p1]: "Stranger #1001", [p2]: "Stranger #1002" },
    participantGenders: { [p1]: "male", [p2]: "female" },
    typing: { [p1]: false, [p2]: false },
    mood: "friendly",
    speedMode: false,
    icebreaker: "",
    status: "active",
    createdAt: serverTimestamp(),
    lastMessageAt: serverTimestamp(),
    expiresAt: futureTs(),
    ...overrides,
  };
}

before(async () => {
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules: RULES,
      host: "127.0.0.1",
      port: 8085,
    },
  });
});

after(async () => {
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  await testEnv.clearFirestore();
});

test("unauthenticated access is denied everywhere", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore(DATABASE_ID);
  await assertFails(getDoc(doc(unauth, "users", "u1")));
  await assertFails(getDoc(doc(unauth, "publicProfiles", "u1")));
  await assertFails(getDoc(doc(unauth, "settings", "global")));
  await assertFails(setDoc(doc(unauth, "users", "u1"), validUser("u1")));
});

test("users CRUD, privacy, escalation prevention, and warningCount +1 tier", async () => {
  const alice = testEnv.authenticatedContext("alice", { email: "alice@example.com", email_verified: true }).firestore(DATABASE_ID);
  const bob = testEnv.authenticatedContext("bob", { email: "bob@example.com", email_verified: true }).firestore(DATABASE_ID);

  await assertSucceeds(setDoc(doc(alice, "users", "alice"), validUser("alice")));
  await assertFails(getDoc(doc(bob, "users", "alice")));
  await assertFails(getDocs(collection(alice, "users")));

  // Cannot escalate accountStatus or warningCount arbitrarily
  await assertFails(updateDoc(doc(alice, "users", "alice"), { accountStatus: "banned" }));
  await assertFails(updateDoc(doc(alice, "users", "alice"), { warningCount: 5, lastSeen: serverTimestamp() }));

  // Heartbeat & warningCount +1 succeed
  await assertSucceeds(updateDoc(doc(alice, "users", "alice"), { lastSeen: serverTimestamp() }));
  await assertSucceeds(updateDoc(doc(alice, "users", "alice"), { warningCount: 1, lastSeen: serverTimestamp() }));
});

test("admin check enforces email_verified == true and rejects spoofed email", async () => {
  const spoofAdmin = testEnv.authenticatedContext("spoof", { email: "armanhatiya24@gmail.com", email_verified: false }).firestore(DATABASE_ID);
  const realAdmin = testEnv.authenticatedContext("admin1", { email: "armanhatiya24@gmail.com", email_verified: true }).firestore(DATABASE_ID);

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore(DATABASE_ID);
    await setDoc(doc(db, "users", "alice"), validUser("alice", { createdAt: pastTs(), lastSeen: pastTs() }));
  });

  await assertFails(getDocs(collection(spoofAdmin, "users")));
  await assertSucceeds(getDocs(collection(realAdmin, "users")));
  await assertSucceeds(updateDoc(doc(realAdmin, "users", "alice"), { accountStatus: "restricted" }));
  await assertSucceeds(setDoc(doc(realAdmin, "settings", "global"), {
    retentionHours: 168,
    maxMessageLength: 500,
    queueExpiryMinutes: 10,
    rateLimitPerMinute: 30,
    updatedAt: serverTimestamp(),
    updatedBy: "admin1",
  }));
});

test("guest/anonymous blocked from history, publicProfiles, friendRequests, friends", async () => {
  const guest = testEnv.authenticatedContext("g1", { firebase: { sign_in_provider: "anonymous" } }).firestore(DATABASE_ID);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore(DATABASE_ID);
    await setDoc(doc(db, "users", "g1"), validUser("g1", { authType: "guest", createdAt: pastTs(), lastSeen: pastTs() }));
  });

  await assertFails(setDoc(doc(guest, "users", "g1", "history", "h1"), {
    historyId: "h1",
    chatId: "c1",
    partnerAlias: "Stranger #2",
    mood: "friendly",
    lastSnippet: "hi",
    messageCount: 1,
    durationSec: 12,
    vibeTitle: "Nice",
    messages: [],
    endedAt: serverTimestamp(),
  }));
  await assertFails(setDoc(doc(guest, "publicProfiles", "g1"), {
    userId: "g1",
    displayName: "Guest",
    gender: "unspecified",
    accountStatus: "active",
    lastSeen: serverTimestamp(),
  }));
  await assertFails(setDoc(doc(guest, "friendRequests", "r1"), {
    requestId: "r1",
    fromUid: "g1",
    toUid: "alice",
    fromName: "Guest",
    fromGender: "unspecified",
    toName: "Alice",
    toGender: "female",
    status: "pending",
    createdAt: serverTimestamp(),
  }));
  await assertFails(setDoc(doc(guest, "friends", "g1", "list", "alice"), {
    friendUid: "alice",
    displayName: "Alice",
    gender: "female",
    createdAt: serverTimestamp(),
  }));
});

test("atomic waitingQueue flip waiting -> matched only, and rejects expired entries", async () => {
  const alice = testEnv.authenticatedContext("alice", { email: "a@x.com", email_verified: true }).firestore(DATABASE_ID);
  const bob = testEnv.authenticatedContext("bob", { email: "b@x.com", email_verified: true }).firestore(DATABASE_ID);

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore(DATABASE_ID);
    await setDoc(doc(db, "users", "alice"), validUser("alice", { createdAt: pastTs(), lastSeen: pastTs() }));
    await setDoc(doc(db, "users", "bob"), validUser("bob", { createdAt: pastTs(), lastSeen: pastTs() }));
    await setDoc(doc(db, "waitingQueue", "expired"), {
      userId: "expired",
      anonymousAlias: "Old",
      joinedAt: pastTs(),
      status: "waiting",
      expiresAt: pastTs(),
    });
  });

  await assertSucceeds(setDoc(doc(alice, "waitingQueue", "alice"), {
    userId: "alice",
    anonymousAlias: "Stranger #1",
    gender: "female",
    joinedAt: serverTimestamp(),
    status: "waiting",
    expiresAt: queueExpiryTs(),
  }));

  // Cannot mutate alias while flipping status
  await assertFails(updateDoc(doc(bob, "waitingQueue", "alice"), { status: "matched", anonymousAlias: "Hacked" }));
  // Cannot match expired entry
  await assertFails(updateDoc(doc(bob, "waitingQueue", "expired"), { status: "matched" }));
  // Valid atomic flip
  await assertSucceeds(updateDoc(doc(bob, "waitingQueue", "alice"), { status: "matched" }));
});

test("chats, messages, and callSignals enforce participant & active parent gate", async () => {
  const alice = testEnv.authenticatedContext("alice", { email: "a@x.com", email_verified: true }).firestore(DATABASE_ID);
  const bob = testEnv.authenticatedContext("bob", { email: "b@x.com", email_verified: true }).firestore(DATABASE_ID);
  const eve = testEnv.authenticatedContext("eve", { email: "e@x.com", email_verified: true }).firestore(DATABASE_ID);

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore(DATABASE_ID);
    await setDoc(doc(db, "users", "alice"), validUser("alice", { createdAt: pastTs(), lastSeen: pastTs() }));
    await setDoc(doc(db, "users", "bob"), validUser("bob", { createdAt: pastTs(), lastSeen: pastTs() }));
    await setDoc(doc(db, "users", "eve"), validUser("eve", { createdAt: pastTs(), lastSeen: pastTs() }));
  });

  await assertSucceeds(setDoc(doc(alice, "chats", "chat_1"), validChat("chat_1", "alice", "bob")));
  await assertFails(getDoc(doc(eve, "chats", "chat_1")));

  // Messages allowed while active
  await assertSucceeds(setDoc(doc(alice, "chats", "chat_1", "messages", "m1"), {
    senderId: "alice",
    senderAlias: "Stranger #1001",
    text: "Hello there!",
    timestamp: serverTimestamp(),
    moderationStatus: "clean",
  }));

  // Call signals immutable
  await assertSucceeds(setDoc(doc(alice, "chats", "chat_1", "callSignals", "s1"), {
    type: "offer",
    senderId: "alice",
    payload: "v=0...",
    createdAt: serverTimestamp(),
  }));
  await assertFails(updateDoc(doc(alice, "chats", "chat_1", "callSignals", "s1"), { payload: "tampered" }));

  // Filtered list query matching client
  await assertSucceeds(getDocs(query(collection(bob, "chats"), where("participants", "array-contains", "bob"))));

  // End chat -> new messages & call signals rejected
  await assertSucceeds(updateDoc(doc(bob, "chats", "chat_1"), {
    status: "ended",
    endedBy: "bob",
    endedAt: serverTimestamp(),
    lastMessageAt: serverTimestamp(),
  }));

  await assertFails(setDoc(doc(alice, "chats", "chat_1", "messages", "m2"), {
    senderId: "alice",
    senderAlias: "Stranger #1001",
    text: "Still here?",
    timestamp: serverTimestamp(),
    moderationStatus: "clean",
  }));
  await assertFails(setDoc(doc(bob, "chats", "chat_1", "callSignals", "s2"), {
    type: "ice",
    senderId: "bob",
    payload: "candidate:1",
    createdAt: serverTimestamp(),
  }));
});

test("reports, blocks, moderationEvents, admins, and friend flows", async () => {
  const alice = testEnv.authenticatedContext("alice", { email: "a@x.com", email_verified: true }).firestore(DATABASE_ID);
  const bob = testEnv.authenticatedContext("bob", { email: "b@x.com", email_verified: true }).firestore(DATABASE_ID);

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore(DATABASE_ID);
    await setDoc(doc(db, "users", "alice"), validUser("alice", { createdAt: pastTs(), lastSeen: pastTs() }));
    await setDoc(doc(db, "users", "bob"), validUser("bob", { createdAt: pastTs(), lastSeen: pastTs() }));
  });

  // Public profile & friend request flow
  await assertSucceeds(setDoc(doc(alice, "publicProfiles", "alice"), {
    userId: "alice",
    displayName: "Alice",
    gender: "female",
    accountStatus: "active",
    lastSeen: serverTimestamp(),
    expiresAt: futureTs(),
  }));
  await assertSucceeds(setDoc(doc(alice, "friendRequests", "req_1"), {
    requestId: "req_1",
    fromUid: "alice",
    toUid: "bob",
    fromName: "Alice",
    fromGender: "female",
    toName: "Bob",
    toGender: "male",
    status: "pending",
    createdAt: serverTimestamp(),
  }));
  await assertSucceeds(updateDoc(doc(bob, "friendRequests", "req_1"), { status: "accepted" }));
  await assertSucceeds(setDoc(doc(bob, "friends", "bob", "list", "alice"), {
    friendUid: "alice",
    displayName: "Alice",
    gender: "female",
    createdAt: serverTimestamp(),
  }));

  // Report (directory allowed for logged-in) & moderation event & block
  await assertSucceeds(setDoc(doc(alice, "reports", "rep_1"), {
    reporterId: "alice",
    reportedUserId: "bob",
    chatId: "directory",
    reason: "spam",
    details: "Repeated messages",
    status: "pending",
    createdAt: serverTimestamp(),
  }));
  await assertFails(getDoc(doc(alice, "reports", "rep_1")));
  await assertSucceeds(setDoc(doc(alice, "blocks", "alice", "blockedUsers", "bob"), {
    blockedUserId: "bob",
    createdAt: serverTimestamp(),
  }));
  await assertSucceeds(setDoc(doc(alice, "moderationEvents", "mod_1"), {
    userId: "alice",
    chatId: "directory",
    type: "contact_blocked",
    reason: "Blocked phone number",
    createdAt: serverTimestamp(),
  }));

  // Admins never client-writable
  await assertFails(setDoc(doc(alice, "admins", "alice"), { role: "admin", createdAt: serverTimestamp() }));
});

test("in-chat friendState and participantAuthTypes upgrade flow", async () => {
  const alice = testEnv.authenticatedContext("alice", { email: "a@x.com", email_verified: true }).firestore(DATABASE_ID);
  const bob = testEnv.authenticatedContext("bob", { email: "b@x.com", email_verified: true }).firestore(DATABASE_ID);

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore(DATABASE_ID);
    await setDoc(doc(db, "users", "alice"), validUser("alice", { authType: "guest", createdAt: pastTs(), lastSeen: pastTs() }));
    await setDoc(doc(db, "users", "bob"), validUser("bob", { authType: "guest", createdAt: pastTs(), lastSeen: pastTs() }));
  });

  await assertSucceeds(setDoc(doc(alice, "chats", "chat_friend"), validChat("chat_friend", "alice", "bob", {
    participantAuthTypes: { alice: "guest", bob: "guest" },
  })));

  // Alice upgrades to account and sends in-chat friend request
  await assertSucceeds(updateDoc(doc(alice, "users", "alice"), { authType: "account", lastSeen: serverTimestamp() }));
  await assertSucceeds(updateDoc(doc(alice, "chats", "chat_friend"), {
    participantAuthTypes: { alice: "account", bob: "guest" },
    friendState: { status: "pending", fromUid: "alice", fromName: "Alice", fromGender: "female" },
  }));

  // Guest Bob cannot write mutual friends before upgrading
  await assertFails(setDoc(doc(bob, "friends", "bob", "list", "alice"), {
    friendUid: "alice",
    displayName: "Alice",
    gender: "female",
    createdAt: serverTimestamp(),
  }));

  // Bob upgrades to account, accepts in-chat friendState, and creates mutual friend entries
  await assertSucceeds(updateDoc(doc(bob, "users", "bob"), { authType: "account", lastSeen: serverTimestamp() }));
  await assertSucceeds(updateDoc(doc(bob, "chats", "chat_friend"), {
    participantAuthTypes: { alice: "account", bob: "account" },
    friendState: { status: "accepted", fromUid: "alice" },
  }));
  await assertSucceeds(setDoc(doc(bob, "friends", "bob", "list", "alice"), {
    friendUid: "alice",
    displayName: "Alice",
    gender: "female",
    createdAt: serverTimestamp(),
  }));
  await assertSucceeds(setDoc(doc(alice, "friends", "alice", "list", "bob"), {
    friendUid: "bob",
    displayName: "Bob",
    gender: "male",
    createdAt: serverTimestamp(),
  }));
});

