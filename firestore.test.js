const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_student_1";
const BOB_UID = "bob_student_2";
const COHORT_ID = "eg_high_school_3_science";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validProfilePayload(uid, now = new Date(Date.now() - 2000)) {
  return {
    userId: uid,
    displayName: "أحمد محمد",
    email: "ahmed@gmail.com",
    phoneNumber: "+201012345678",
    photoUrl: "https://lh3.googleusercontent.com/a/example",
    userRole: "STUDENT",
    studentAge: 17,
    country: "مصر",
    educationalStage: "HIGH_SCHOOL",
    gradeYear: "الصف الثالث الثانوي",
    studyTrack: "علمي علوم",
    studyGoal: "عندي امتحان قريب",
    focusSubject: "الفيزياء",
    examStressLevel: 65,
    examConcern: "الوقت ضيق جداً",
    dailyMinutes: 60,
    preferredStudySlot: "في المساء (6-9 م)",
    tutorPersona: "NEIL",
    themePreference: "DARK",
    cohortId: COHORT_ID,
    planSummary: "خطة مكثفة لمدة 60 دقيقة يومياً",
    studySubjects: ["الفيزياء", "الكيمياء", "الأحياء"],
    selectedCurriculumScope: "المنهج كامل",
    emailVerified: true,
    authProvider: "GOOGLE",
    onboardingCompleted: true,
    createdAt: now,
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

test("Unauthenticated users cannot read or write any collection", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).set(validProfilePayload(ALICE_UID)));
  await assertFails(unauthDb.collection("cohorts").where("visibility", "==", "PUBLIC_COHORT").get());
  await assertFails(
    unauthDb.collection("cohorts").doc(COHORT_ID).collection("messages").where("cohortId", "==", COHORT_ID).get()
  );
});

test("User profile: owner create, partial update, cross-user denial, ghost field & future timestamp rejection", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).set(validProfilePayload(ALICE_UID)));

  // Partial update allowed fields (including EMAIL_PASSWORD authProvider)
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      dailyMinutes: 90,
      tutorPersona: "SALLY",
      authProvider: "EMAIL_PASSWORD",
      emailVerified: false,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Valid phone number without leading + (11 digits) succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      phoneNumber: "01012345678",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Invalid phone numbers (too short, non-digits, too long) rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      phoneNumber: "12345",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      phoneNumber: "01012abc678",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Invalid authProvider rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      authProvider: "ANONYMOUS",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Cross-user read & write denied (PII isolation)
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({
      displayName: "Hacked",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Immutable createdAt cannot change
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Ghost / shadow field rejected
  await assertFails(
    bobDb.collection("users").doc(BOB_UID).set({
      ...validProfilePayload(BOB_UID),
      isAdmin: true,
    })
  );

  // Future timestamp tampered rejected
  await assertFails(
    bobDb.collection("users").doc(BOB_UID).set(validProfilePayload(BOB_UID, new Date(Date.now() + 60000)))
  );
});

test("Exam attempts subcollection: owner create/list/delete succeeds; cross-user denied", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 2000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("exam_attempts").doc("exam_1").set({
      userId: ALICE_UID,
      subject: "الفيزياء",
      gradeYear: "الصف الثالث الثانوي",
      targetScorePercent: 95,
      achievedScorePercent: 88,
      totalQuestions: 10,
      correctAnswers: 9,
      teacherStyleNote: "يركز على المسائل المركبة",
      aiFeedbackSummary: "أداء ممتاز مع مراجعة قانون كيرشوف",
      weakTopics: ["كيرشوف", "الحث الكهرومغناطيسي"],
      createdAt: now,
      updatedAt: now,
    })
  );

  // Unfiltered owner subcollection list succeeds
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("exam_attempts").get());
  // Cross-user list denied
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("exam_attempts").get());
  // Invalid score > 100 rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("exam_attempts").doc("exam_bad").set({
      userId: ALICE_UID,
      subject: "الفيزياء",
      gradeYear: "الصف الثالث الثانوي",
      targetScorePercent: 120,
      achievedScorePercent: 88,
      totalQuestions: 10,
      correctAnswers: 9,
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("Dofaati cohort chat: join gate, messaging, emoji reactions, author-only delete, and query filter parity", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 2000);

  // 1. Alice creates the cohort room
  await assertSucceeds(
    aliceDb.collection("cohorts").doc(COHORT_ID).set({
      cohortId: COHORT_ID,
      title: "دفعة الصف الثالث الثانوي - علمي علوم",
      educationalStage: "HIGH_SCHOOL",
      gradeYear: "الصف الثالث الثانوي",
      creatorUid: ALICE_UID,
      pinnedNotice: "أهلاً بكم في شات الدفعة",
      visibility: "PUBLIC_COHORT",
      createdAt: now,
      updatedAt: now,
    })
  );

  // 2. Posting before joining fails (Parent Gate!)
  await assertFails(
    aliceDb.collection("cohorts").doc(COHORT_ID).collection("messages").doc("msg_early").set({
      cohortId: COHORT_ID,
      senderUid: ALICE_UID,
      senderName: "أحمد",
      senderInitial: "أ",
      text: "سلام عليكم",
      attachmentType: "NONE",
      reactions: {},
      createdAt: now,
      updatedAt: now,
    })
  );

  // 3. Alice & Bob join the cohort room
  await assertSucceeds(
    aliceDb.collection("cohorts").doc(COHORT_ID).collection("members").doc(ALICE_UID).set({
      userId: ALICE_UID,
      cohortId: COHORT_ID,
      displayName: "أحمد",
      gradeYear: "الصف الثالث الثانوي",
      joinedAt: now,
    })
  );
  await assertSucceeds(
    bobDb.collection("cohorts").doc(COHORT_ID).collection("members").doc(BOB_UID).set({
      userId: BOB_UID,
      cohortId: COHORT_ID,
      displayName: "سارة",
      gradeYear: "الصف الثالث الثانوي",
      joinedAt: now,
    })
  );

  // 4. Alice sends a message (with optional reply & attachment omitted cleanly)
  await assertSucceeds(
    aliceDb.collection("cohorts").doc(COHORT_ID).collection("messages").doc("msg_1").set({
      cohortId: COHORT_ID,
      senderUid: ALICE_UID,
      senderName: "أحمد",
      senderInitial: "أ",
      text: "يا شباب حد حل مسألة كيرشوف رقم 5؟",
      attachmentType: "NONE",
      reactions: {},
      createdAt: now,
      updatedAt: now,
    })
  );

  // 5. Bob queries cohort messages with aligned filter (succeeds); unfiltered query fails
  await assertSucceeds(
    bobDb.collection("cohorts").doc(COHORT_ID).collection("messages").where("cohortId", "==", COHORT_ID).get()
  );
  await assertFails(
    bobDb.collection("cohorts").doc(COHORT_ID).collection("messages").get()
  );

  // 6. Bob adds an emoji reaction (allowed via Action 2), but CANNOT edit Alice's text or delete Alice's message!
  await assertSucceeds(
    bobDb.collection("cohorts").doc(COHORT_ID).collection("messages").doc("msg_1").update({
      reactions: { "👍": 1, "🔥": 1 },
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    bobDb.collection("cohorts").doc(COHORT_ID).collection("messages").doc("msg_1").update({
      text: "تم التعديل من بوب",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    bobDb.collection("cohorts").doc(COHORT_ID).collection("messages").doc("msg_1").delete()
  );

  // 7. Alice deletes her own message (succeeds)
  await assertSucceeds(
    aliceDb.collection("cohorts").doc(COHORT_ID).collection("messages").doc("msg_1").delete()
  );
});

test("Dofaat groups: creation, invite-code join, member-only read/write, anti-spoofing, and 800KB size limit", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const carolDb = testEnv.authenticatedContext("carol_outsider_3").firestore();
  const now = new Date(Date.now() - 2000);
  const GROUP_ID = "grp_physics_2026";
  const INVITE_CODE = "K7M9P2";

  const groupPayload = {
    name: "دفعة الفيزياء 2026",
    description: "مراجعة شاملة وحل امتحانات",
    emoji: "⚡",
    accentColorHex: "#1A6FE3",
    ownerUid: ALICE_UID,
    inviteCode: INVITE_CODE,
    members: {
      [ALICE_UID]: {
        name: "أحمد محمد",
        joinedAt: now,
      },
    },
    memberUids: [ALICE_UID],
    createdAt: now,
  };

  // 1. Unauthenticated access denied
  await assertFails(unauthDb.collection("groups").doc(GROUP_ID).set(groupPayload));
  await assertFails(unauthDb.collection("group_invites").doc(INVITE_CODE).get());

  // 2. Alice creates the group + invite code lookup doc; cannot spoof ownerUid
  await assertFails(
    aliceDb.collection("groups").doc("grp_spoof").set({
      ...groupPayload,
      ownerUid: BOB_UID,
      members: { [BOB_UID]: { name: "بوب", joinedAt: now } },
      memberUids: [BOB_UID],
    })
  );
  await assertSucceeds(aliceDb.collection("groups").doc(GROUP_ID).set(groupPayload));
  await assertSucceeds(
    aliceDb.collection("group_invites").doc(INVITE_CODE).set({
      inviteCode: INVITE_CODE,
      groupId: GROUP_ID,
      ownerUid: ALICE_UID,
      createdAt: now,
    })
  );

  // 3. Non-member Bob CANNOT read/list group, CANNOT list group_invites, CANNOT read/send messages
  await assertFails(bobDb.collection("groups").doc(GROUP_ID).get());
  await assertFails(bobDb.collection("groups").get());
  await assertFails(bobDb.collection("group_invites").get());
  await assertFails(bobDb.collection("groups").doc(GROUP_ID).collection("messages").get());
  await assertFails(
    bobDb.collection("groups").doc(GROUP_ID).collection("messages").doc("m_unauth").set({
      senderUid: BOB_UID,
      senderName: "سارة",
      type: "text",
      text: "محاولة دخول غير مصرح بها",
      createdAt: now,
    })
  );

  // 4. Bob CANNOT join with a wrong invite code or tamper with group name/owner
  await assertFails(
    bobDb.collection("groups").doc(GROUP_ID).update({
      [`members.${BOB_UID}`]: { name: "سارة", joinedAt: now },
      memberUids: [ALICE_UID, BOB_UID],
      lastJoinInviteCode: "WRONG1",
    })
  );
  await assertFails(
    bobDb.collection("groups").doc(GROUP_ID).update({
      name: "اسم مزور",
      [`members.${BOB_UID}`]: { name: "سارة", joinedAt: now },
      memberUids: [ALICE_UID, BOB_UID],
      lastJoinInviteCode: INVITE_CODE,
    })
  );

  // 5. Bob looks up exact 6-char invite code (get succeeds) and joins the group with valid code
  await assertSucceeds(bobDb.collection("group_invites").doc(INVITE_CODE).get());
  await assertSucceeds(
    bobDb.collection("groups").doc(GROUP_ID).update({
      [`members.${BOB_UID}`]: { name: "سارة", joinedAt: now },
      memberUids: [ALICE_UID, BOB_UID],
      lastJoinInviteCode: INVITE_CODE,
    })
  );

  // 6. Now Bob CAN read the group, list his own groups via array-contains, and read/send text + voice messages
  await assertSucceeds(bobDb.collection("groups").doc(GROUP_ID).get());
  await assertSucceeds(
    bobDb.collection("groups").where("memberUids", "array-contains", BOB_UID).get()
  );
  await assertSucceeds(
    bobDb.collection("groups").doc(GROUP_ID).collection("messages").doc("msg_text_1").set({
      senderUid: BOB_UID,
      senderName: "سارة",
      type: "text",
      text: "السلام عليكم يا دفعة!",
      createdAt: now,
    })
  );
  await assertSucceeds(
    bobDb.collection("groups").doc(GROUP_ID).collection("messages").doc("msg_voice_1").set({
      senderUid: BOB_UID,
      senderName: "سارة",
      type: "voice",
      audioBase64: "AAAAIGZ0eXBNNEEgAAACAGlzb21pc28y",
      durationMs: 12500,
      createdAt: now,
    })
  );
  await assertSucceeds(
    aliceDb.collection("groups").doc(GROUP_ID).collection("messages").get()
  );

  // 7. Anti-spoofing: Bob CANNOT send a message pretending to be Alice
  await assertFails(
    bobDb.collection("groups").doc(GROUP_ID).collection("messages").doc("msg_spoof").set({
      senderUid: ALICE_UID,
      senderName: "أحمد محمد",
      type: "text",
      text: "رسالة منتحلة",
      createdAt: now,
    })
  );

  // 8. Size & duration caps: voice > 800KB (819200 bytes) or > 62s rejected, text > 4000 chars rejected
  await assertFails(
    bobDb.collection("groups").doc(GROUP_ID).collection("messages").doc("msg_too_big").set({
      senderUid: BOB_UID,
      senderName: "سارة",
      type: "voice",
      audioBase64: "A".repeat(819201),
      durationMs: 30000,
      createdAt: now,
    })
  );
  await assertFails(
    bobDb.collection("groups").doc(GROUP_ID).collection("messages").doc("msg_too_long").set({
      senderUid: BOB_UID,
      senderName: "سارة",
      type: "voice",
      audioBase64: "AAAAIGZ0eXBNNEE=",
      durationMs: 75000,
      createdAt: now,
    })
  );
  await assertFails(
    bobDb.collection("groups").doc(GROUP_ID).collection("messages").doc("msg_text_huge").set({
      senderUid: BOB_UID,
      senderName: "سارة",
      type: "text",
      text: "ش".repeat(4001),
      createdAt: now,
    })
  );

  // 9. Outsider Carol STILL cannot read group or messages
  await assertFails(carolDb.collection("groups").doc(GROUP_ID).get());
  await assertFails(carolDb.collection("groups").doc(GROUP_ID).collection("messages").get());
});

test("Afkar Mutallim publicChat: signed-in read/write, anti-spoofing, text-only, 1000-char limit, author-only edit & delete", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 2000);

  const validMsg = {
    senderUid: ALICE_UID,
    senderName: "أحمد محمد",
    senderPhotoUrl: "https://lh3.googleusercontent.com/a/alice",
    text: "فكرة رائعة: نلخص كل وحدة في خريطة ذهنية من صفحة واحدة قبل الامتحان!",
    createdAt: now,
  };

  // 1. Unauthenticated read/write strictly denied
  await assertFails(unauthDb.collection("publicChat").get());
  await assertFails(unauthDb.collection("publicChat").doc("pub_unauth").set(validMsg));

  // 2. Alice creates a message with optional photoUrl, and Bob creates one without photoUrl
  await assertSucceeds(aliceDb.collection("publicChat").doc("pub_msg_1").set(validMsg));
  await assertSucceeds(
    bobDb.collection("publicChat").doc("pub_msg_2").set({
      senderUid: BOB_UID,
      senderName: "سارة علي",
      text: "فعلاً طريقة الخرائط الذهنية بتفرق جداً في المراجعة!",
      createdAt: new Date(Date.now() - 1000),
    })
  );

  // 3. Any signed-in user can read the latest 100 messages ordered chronologically
  await assertSucceeds(
    bobDb.collection("publicChat").orderBy("createdAt", "asc").limitToLast(100).get()
  );

  // 4. Anti-spoofing: Bob cannot post with Alice's senderUid
  await assertFails(
    bobDb.collection("publicChat").doc("pub_spoof").set({
      senderUid: ALICE_UID,
      senderName: "أحمد محمد",
      text: "انتحال شخصية",
      createdAt: now,
    })
  );

  // 5. Text-only enforcement: media/audio/extra fields strictly rejected
  await assertFails(
    bobDb.collection("publicChat").doc("pub_audio").set({
      senderUid: BOB_UID,
      senderName: "سارة علي",
      text: "رسالة بصوت",
      audioBase64: "AAAA",
      createdAt: now,
    })
  );
  await assertFails(
    bobDb.collection("publicChat").doc("pub_image").set({
      senderUid: BOB_UID,
      senderName: "سارة علي",
      text: "رسالة بصورة",
      imageUrl: "https://example.com/pic.jpg",
      createdAt: now,
    })
  );

  // 6. Length bounds: empty text and > 1000 chars rejected; exactly 1000 chars accepted
  await assertFails(
    bobDb.collection("publicChat").doc("pub_empty").set({
      senderUid: BOB_UID,
      senderName: "سارة علي",
      text: "",
      createdAt: now,
    })
  );
  await assertFails(
    bobDb.collection("publicChat").doc("pub_over_1000").set({
      senderUid: BOB_UID,
      senderName: "سارة علي",
      text: "أ".repeat(1001),
      createdAt: now,
    })
  );
  await assertSucceeds(
    bobDb.collection("publicChat").doc("pub_exact_1000").set({
      senderUid: BOB_UID,
      senderName: "سارة علي",
      text: "أ".repeat(1000),
      createdAt: now,
    })
  );

  // 7. Author-only edit & delete: Bob CANNOT edit or delete Alice's message
  await assertFails(
    bobDb.collection("publicChat").doc("pub_msg_1").update({
      text: "تعديل من شخص آخر",
    })
  );
  await assertFails(
    bobDb.collection("publicChat").doc("pub_msg_1").delete()
  );

  // 8. Author Alice CAN edit her own text (<= 1000 chars), cannot change senderUid/createdAt or exceed 1000 chars
  await assertSucceeds(
    aliceDb.collection("publicChat").doc("pub_msg_1").update({
      text: "فكرة محدّثة: خريطة ذهنية + حل 10 أسئلة يومياً!",
    })
  );
  await assertFails(
    aliceDb.collection("publicChat").doc("pub_msg_1").update({
      text: "ش".repeat(1001),
    })
  );
  await assertFails(
    aliceDb.collection("publicChat").doc("pub_msg_1").update({
      senderUid: BOB_UID,
    })
  );
  await assertFails(
    aliceDb.collection("publicChat").doc("pub_msg_1").update({
      createdAt: new Date(Date.now() - 500),
    })
  );

  // 9. Author Alice CAN delete her own message
  await assertSucceeds(
    aliceDb.collection("publicChat").doc("pub_msg_1").delete()
  );
});

test("Moderation reports: duplicate prevention, exact Arabic reasons, anti-spoofing, and admin resolution", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ADMIN_UID = "admin_verified_1";
  const adminDb = testEnv.authenticatedContext(ADMIN_UID).firestore();
  const now = new Date(Date.now() - 2000);

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("admins").doc(ADMIN_UID).set({ role: "admin" });
  });

  const chatId = "publicChat";
  const msgId1 = "pub_msg_10";
  const msgId2 = "pub_msg_11";
  const msgId3 = "pub_msg_12";

  const makeReport = (messageId, reason) => ({
    messageId,
    chatId,
    chatName: "أفكار متعلم",
    messageCollection: "publicChat",
    messageText: "رسالة مخالفة للتجربة",
    reportedUid: BOB_UID,
    reportedName: "سارة",
    reporterUid: ALICE_UID,
    reporterName: "أحمد",
    reason,
    status: "open",
    createdAt: now,
  });

  const repId1 = `${chatId}_${msgId1}_${ALICE_UID}`;
  const repId2 = `${chatId}_${msgId2}_${ALICE_UID}`;
  const repId3 = `${chatId}_${msgId3}_${ALICE_UID}`;

  // 1. Unauthenticated cannot create or read reports
  await assertFails(unauthDb.collection("reports").doc(repId1).set(makeReport(msgId1, "إساءة")));
  await assertFails(unauthDb.collection("reports").get());

  // 2. Alice submits valid reports for all 3 exact Arabic reasons
  await assertSucceeds(aliceDb.collection("reports").doc(repId1).set(makeReport(msgId1, "إساءة")));
  await assertSucceeds(aliceDb.collection("reports").doc(repId2).set(makeReport(msgId2, "محتوى غير مناسب")));
  await assertSucceeds(aliceDb.collection("reports").doc(repId3).set(makeReport(msgId3, "رسائل مزعجة")));

  // 3. Duplicate report for the SAME message by the SAME user is strictly rejected
  await assertFails(aliceDb.collection("reports").doc(repId1).set(makeReport(msgId1, "إساءة")));
  // Attempting to bypass duplicate check with a random doc ID is also strictly rejected
  await assertFails(aliceDb.collection("reports").doc("rep_random_bypass").set(makeReport(msgId1, "إساءة")));

  // 4. Invalid reason, spoofed reporterUid, or pre-resolved status rejected
  await assertFails(
    aliceDb.collection("reports").doc(`${chatId}_pub_msg_99_${ALICE_UID}`).set(makeReport("pub_msg_99", "سبب عشوائي"))
  );
  await assertFails(
    bobDb.collection("reports").doc(`${chatId}_pub_msg_99_${ALICE_UID}`).set(makeReport("pub_msg_99", "إساءة"))
  );
  await assertFails(
    aliceDb.collection("reports").doc(`${chatId}_pub_msg_98_${ALICE_UID}`).set({
      ...makeReport("pub_msg_98", "إساءة"),
      status: "resolved",
    })
  );

  // 5. Normal user cannot read others' reports, update status, or delete reports
  await assertFails(bobDb.collection("reports").doc(repId1).get());
  await assertFails(bobDb.collection("reports").get());
  await assertFails(aliceDb.collection("reports").doc(repId1).update({ status: "dismissed" }));
  await assertFails(aliceDb.collection("reports").doc(repId1).delete());

  // 6. Verified admin CAN list all reports and update status to dismissed/resolved
  await assertSucceeds(adminDb.collection("reports").get());
  await assertSucceeds(
    adminDb.collection("reports").doc(repId1).update({
      status: "dismissed",
      reviewedBy: ADMIN_UID,
      reviewedAt: new Date(Date.now() - 500),
    })
  );
  await assertSucceeds(
    adminDb.collection("reports").doc(repId2).update({
      status: "resolved",
      reviewedBy: ADMIN_UID,
      reviewedAt: new Date(Date.now() - 500),
    })
  );
});

test("Admin strict verification (admins/{uid}), zero self-registration, soft-delete, chats & ban enforcement", async () => {
  const ADMIN_UID = "admin_verified_99";
  const FAKE_ADMIN_UID = "fake_admin_with_email";
  const now = new Date(Date.now() - 3000);

  // Seed a single verified admin document via privileged admin context (Console equivalent)
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const fs = ctx.firestore();
    await fs.collection("admins").doc(ADMIN_UID).set({ role: "admin" });
    await fs.collection("users").doc(ALICE_UID).set(validProfilePayload(ALICE_UID, now));
    await fs.collection("users").doc(BOB_UID).set(validProfilePayload(BOB_UID, now));
    await fs.collection("groups").doc("grp_test_admin").set({
      name: "جروب اختبار الأدمن",
      ownerUid: ALICE_UID,
      inviteCode: "ADM123",
      members: {
        [ALICE_UID]: { name: "أحمد", joinedAt: now },
        [BOB_UID]: { name: "سارة", joinedAt: now },
      },
      memberUids: [ALICE_UID, BOB_UID],
      createdAt: now,
    });
    await fs.collection("groups").doc("grp_test_admin").collection("messages").doc("gmsg_1").set({
      senderUid: BOB_UID,
      senderName: "سارة",
      type: "text",
      text: "رسالة داخل دفعات",
      createdAt: now,
    });
    await fs.collection("publicChat").doc("pmsg_1").set({
      senderUid: BOB_UID,
      senderName: "سارة",
      text: "رسالة في أفكار متعلم",
      createdAt: now,
    });
    await fs.collection("chats").doc("chat_1").set({
      name: "شات عام 1",
      ownerUid: ALICE_UID,
      memberUids: [ALICE_UID, BOB_UID],
      createdAt: now,
    });
    await fs.collection("chats").doc("chat_1").collection("messages").doc("cmsg_1").set({
      senderUid: BOB_UID,
      senderName: "سارة",
      text: "رسالة داخل chats",
      createdAt: now,
    });
  });

  const adminDb = testEnv.authenticatedContext(ADMIN_UID).firestore();
  const fakeAdminDb = testEnv
    .authenticatedContext(FAKE_ADMIN_UID, { email: "admin@mutallim.app", email_verified: true })
    .firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  // 1. Zero self-registration in admins/{uid} & zero listing of admins
  await assertFails(fakeAdminDb.collection("admins").doc(FAKE_ADMIN_UID).set({ role: "admin" }));
  await assertFails(adminDb.collection("admins").doc("new_admin").set({ role: "admin" }));
  await assertFails(fakeAdminDb.collection("admins").get());
  await assertFails(adminDb.collection("admins").get());
  await assertFails(fakeAdminDb.collection("admins").doc(ADMIN_UID).get());

  // Owner can only check their own admins/{uid} doc
  await assertSucceeds(adminDb.collection("admins").doc(ADMIN_UID).get());
  await assertSucceeds(fakeAdminDb.collection("admins").doc(FAKE_ADMIN_UID).get()); // returns non-existent doc

  // 2. Fake admin (email only, no admins/{uid} doc) CANNOT list users, groups, bans, or soft-delete
  await assertFails(fakeAdminDb.collection("users").get());
  await assertFails(fakeAdminDb.collection("groups").get());
  await assertFails(fakeAdminDb.collection("bans").get());
  await assertFails(
    fakeAdminDb.collection("publicChat").doc("pmsg_1").update({
      isDeleted: true,
      deletedBy: FAKE_ADMIN_UID,
      deletedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    fakeAdminDb.collection("bans").doc(BOB_UID).set({
      uid: BOB_UID,
      displayName: "سارة",
      reason: "اختبار",
      bannedBy: FAKE_ADMIN_UID,
      bannedAt: new Date(Date.now() - 500),
    })
  );

  // 3. Verified admin CAN list users, groups, group messages, chats, and soft-delete messages
  await assertSucceeds(adminDb.collection("users").get());
  await assertSucceeds(adminDb.collection("groups").get());
  await assertSucceeds(adminDb.collection("groups").doc("grp_test_admin").collection("messages").get());
  await assertSucceeds(adminDb.collection("chats").get());
  await assertSucceeds(adminDb.collection("chats").doc("chat_1").collection("messages").get());

  // Soft-delete in groups, publicChat, and chats succeeds for verified admin
  const delTime = new Date(Date.now() - 500);
  await assertSucceeds(
    adminDb.collection("groups").doc("grp_test_admin").collection("messages").doc("gmsg_1").update({
      isDeleted: true,
      deletedBy: ADMIN_UID,
      deletedAt: delTime,
    })
  );
  await assertSucceeds(
    adminDb.collection("publicChat").doc("pmsg_1").update({
      isDeleted: true,
      deletedBy: ADMIN_UID,
      deletedAt: delTime,
    })
  );
  await assertSucceeds(
    adminDb.collection("chats").doc("chat_1").collection("messages").doc("cmsg_1").update({
      isDeleted: true,
      deletedBy: ADMIN_UID,
      deletedAt: delTime,
    })
  );

  // Admin cannot tamper with original text or senderUid during soft-delete
  await assertFails(
    adminDb.collection("publicChat").doc("pmsg_1").update({
      text: "نص معدل من الأدمن",
      isDeleted: true,
      deletedBy: ADMIN_UID,
      deletedAt: delTime,
    })
  );

  // 4. Ban enforcement: verified admin bans Bob -> Bob is blocked from writing in ALL chats & reports
  await assertSucceeds(
    adminDb.collection("bans").doc(BOB_UID).set({
      uid: BOB_UID,
      displayName: "سارة",
      reason: "إساءة متكررة",
      bannedBy: ADMIN_UID,
      bannedAt: delTime,
    })
  );

  // Bob can check his own ban doc, but CANNOT delete or modify it
  await assertSucceeds(bobDb.collection("bans").doc(BOB_UID).get());
  await assertFails(bobDb.collection("bans").doc(BOB_UID).delete());
  await assertFails(bobDb.collection("bans").doc(BOB_UID).update({ reason: "فك" }));

  // Banned Bob CANNOT write messages in publicChat, groups, chats, or create groups/reports
  await assertFails(
    bobDb.collection("publicChat").doc("pmsg_banned").set({
      senderUid: BOB_UID,
      senderName: "سارة",
      text: "محاولة إرسال أثناء الحظر",
      createdAt: new Date(Date.now() - 200),
    })
  );
  await assertFails(
    bobDb.collection("groups").doc("grp_test_admin").collection("messages").doc("gmsg_banned").set({
      senderUid: BOB_UID,
      senderName: "سارة",
      type: "text",
      text: "محاولة إرسال أثناء الحظر",
      createdAt: new Date(Date.now() - 200),
    })
  );
  await assertFails(
    bobDb.collection("chats").doc("chat_1").collection("messages").doc("cmsg_banned").set({
      senderUid: BOB_UID,
      senderName: "سارة",
      text: "محاولة إرسال أثناء الحظر",
      createdAt: new Date(Date.now() - 200),
    })
  );
  await assertFails(
    bobDb.collection("reports").doc(`publicChat_pmsg_1_${BOB_UID}`).set({
      messageId: "pmsg_1",
      chatId: "publicChat",
      messageCollection: "publicChat",
      messageText: "رسالة",
      reportedUid: ALICE_UID,
      reporterUid: BOB_UID,
      reason: "إساءة",
      status: "open",
      createdAt: new Date(Date.now() - 200),
    })
  );

  // 5. Verified admin unbans Bob -> Bob can send messages again!
  await assertSucceeds(adminDb.collection("bans").doc(BOB_UID).delete());
  await assertSucceeds(
    bobDb.collection("publicChat").doc("pmsg_after_unban").set({
      senderUid: BOB_UID,
      senderName: "سارة",
      text: "أهلاً من جديد بعد فك الحظر",
      createdAt: new Date(Date.now() - 200),
    })
  );
});



