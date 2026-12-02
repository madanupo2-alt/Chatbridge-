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
const CHARLIE_UID = "charlie_uid_789";
const CHAT_ID = `${ALICE_UID}_${BOB_UID}`;
const GROUP_ID = "group_team_chat";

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

test("Unauthenticated users cannot access users, directory, chats, or messages", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("directory").where("discoverable", "==", true).get());
  await assertFails(unauthDb.collection("chats").where("memberUids", "array-contains", ALICE_UID).get());
  await assertFails(unauthDb.collection("chats").doc(CHAT_ID).collection("messages").get());
});

test("Profile updates (name, avatarBase64, about): owner succeeds, cross-user or ghost fields fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      phoneNumber: "+8801712345678",
      about: "Hey there! I am using Barta Chat.",
      avatarBase64: "ZmFrZWF2YXRhcg==",
      createdAt: past,
      updatedAt: past,
    })
  );
  await assertSucceeds(
    aliceDb.collection("directory").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      about: "Hey there! I am using Barta Chat.",
      avatarBase64: "ZmFrZWF2YXRhcg==",
      discoverable: true,
      online: true,
      lastSeen: past,
      createdAt: past,
      updatedAt: past,
    })
  );

  // Profile edit
  await assertSucceeds(
    aliceDb.collection("directory").doc(ALICE_UID).update({
      displayName: "Alice R.",
      about: "Available for chat",
      avatarBase64: "ZmFrZWF2YXRhcg==",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Bob cannot read Alice's private phoneNumber doc or update Alice's directory profile
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bobDb.collection("directory").doc(ALICE_UID).update({
      about: "Hacked",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  // Bob can query discoverable directory
  await assertSucceeds(bobDb.collection("directory").where("discoverable", "==", true).get());
  await assertFails(bobDb.collection("directory").get());
});

test("Messages: receipts, replies, reactions, delete for me/everyone security rules", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const past = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("chats").doc(CHAT_ID).set({
      memberUids: [ALICE_UID, BOB_UID],
      participantNames: { [ALICE_UID]: "Alice", [BOB_UID]: "Bob" },
      groupChat: false,
      adminUids: [],
      lastMessageText: "",
      lastMessageSenderId: "",
      lastMessageAt: past,
      typingUids: [],
      createdAt: past,
      updatedAt: past,
    })
  );

  // Alice sends a message with reply fields
  await assertSucceeds(
    aliceDb.collection("chats").doc(CHAT_ID).collection("messages").doc("msg_1").set({
      chatId: CHAT_ID,
      senderId: ALICE_UID,
      senderName: "Alice",
      memberUids: [ALICE_UID, BOB_UID],
      text: "Hello Bob! কেমন আছো?",
      messageType: "text",
      replyToMessageId: "prev_0",
      replyToSenderName: "Bob",
      replyToText: "Hi!",
      deliveredTo: [ALICE_UID],
      readBy: [ALICE_UID],
      reactions: {},
      deletedFor: [],
      deletedForEveryone: false,
      createdAt: new Date(Date.now() - 2000),
    })
  );

  // Bob marks delivered and read
  await assertSucceeds(
    bobDb.collection("chats").doc(CHAT_ID).collection("messages").doc("msg_1").update({
      deliveredTo: [ALICE_UID, BOB_UID],
      readBy: [ALICE_UID, BOB_UID],
    })
  );

  // Bob adds his own reaction
  await assertSucceeds(
    bobDb.collection("chats").doc(CHAT_ID).collection("messages").doc("msg_1").update({
      reactions: { [BOB_UID]: "❤️" },
    })
  );

  // Alice cannot forge or overwrite Bob's reaction key
  await assertFails(
    aliceDb.collection("chats").doc(CHAT_ID).collection("messages").doc("msg_1").update({
      reactions: { [BOB_UID]: "😢" },
    })
  );

  // Bob deletes for himself (allowed)
  await assertSucceeds(
    bobDb.collection("chats").doc(CHAT_ID).collection("messages").doc("msg_1").update({
      deletedFor: [BOB_UID],
    })
  );

  // Bob CANNOT delete Alice's message for everyone
  await assertFails(
    bobDb.collection("chats").doc(CHAT_ID).collection("messages").doc("msg_1").update({
      deletedForEveryone: true,
      text: "",
      reactions: {},
    })
  );

  // Alice CAN delete her own message for everyone
  await assertSucceeds(
    aliceDb.collection("chats").doc(CHAT_ID).collection("messages").doc("msg_1").update({
      deletedForEveryone: true,
      text: "",
      reactions: {},
    })
  );

  // Non-member Charlie is denied
  await assertFails(charlieDb.collection("chats").doc(CHAT_ID).get());
  await assertFails(charlieDb.collection("chats").doc(CHAT_ID).collection("messages").doc("msg_1").get());
});

test("Group chat: create group, add member, sync message access", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const past = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("chats").doc(GROUP_ID).set({
      memberUids: [ALICE_UID, BOB_UID],
      participantNames: { [ALICE_UID]: "Alice", [BOB_UID]: "Bob" },
      groupChat: true,
      groupName: "Dhaka Devs",
      groupPhotoBase64: "ZmFrZWdyb3Vw",
      adminUids: [ALICE_UID],
      lastMessageText: "",
      lastMessageSenderId: "",
      lastMessageAt: past,
      typingUids: [],
      createdAt: past,
      updatedAt: past,
    })
  );

  await assertSucceeds(
    aliceDb.collection("chats").doc(GROUP_ID).collection("messages").doc("gmsg_1").set({
      chatId: GROUP_ID,
      senderId: ALICE_UID,
      senderName: "Alice",
      memberUids: [ALICE_UID, BOB_UID],
      text: "Welcome to Dhaka Devs!",
      messageType: "text",
      deliveredTo: [ALICE_UID],
      readBy: [ALICE_UID],
      reactions: {},
      deletedFor: [],
      deletedForEveryone: false,
      createdAt: new Date(Date.now() - 2000),
    })
  );

  // Add Charlie to group
  await assertSucceeds(
    aliceDb.collection("chats").doc(GROUP_ID).update({
      memberUids: [ALICE_UID, BOB_UID, CHARLIE_UID],
      participantNames: { [ALICE_UID]: "Alice", [BOB_UID]: "Bob", [CHARLIE_UID]: "Charlie" },
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Sync message memberUids so Charlie can list history
  await assertSucceeds(
    aliceDb.collection("chats").doc(GROUP_ID).collection("messages").doc("gmsg_1").update({
      memberUids: [ALICE_UID, BOB_UID, CHARLIE_UID],
    })
  );

  await assertSucceeds(
    charlieDb.collection("chats").doc(GROUP_ID).collection("messages")
      .where("memberUids", "array-contains", CHARLIE_UID)
      .get()
  );
});
