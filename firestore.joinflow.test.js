// اختبار تدفق الانضمام لدفعات «متعلم» على محاكي Firestore:
// الطالب يلاقي الدفعة → يبعت طلب → المشرف يوافق → الطالب يدخل لوحده → تعدد المشرفين.
const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-mutaalim";
const COHORT = "batch_join_flow_1";
const ADMIN = "admin_creator_1";
const STUDENT = "student_1";
const STUDENT2 = "student_2";
const STUDENT3 = "student_3";
const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);
const past = () => new Date(Date.now() - 5000);

function cohortPayload(creatorUid) {
  return {
    cohortId: COHORT,
    title: "دفعة الثالث الثانوي",
    educationalStage: "HIGH_SCHOOL",
    gradeYear: "الصف الثالث الثانوي",
    creatorUid,
    visibility: "PUBLIC_COHORT",
    code: "12345678",
    approvalRequired: true,
    subjectNames: ["الفيزياء"],
    createdAt: past(),
    updatedAt: past(),
  };
}

function indexPayload(creatorUid) {
  return {
    cohortId: COHORT,
    title: "دفعة الثالث الثانوي",
    creatorUid,
    creatorName: "مستر أحمد",
    studentsCount: 0,
    code: "12345678",
    educationalStage: "HIGH_SCHOOL",
    gradeYear: "الصف الثالث الثانوي",
  };
}

function requestPayload(uid, name) {
  return { userId: uid, displayName: name, status: "PENDING", requestedAt: past() };
}

function memberPayload(uid, name, role) {
  const payload = {
    userId: uid,
    cohortId: COHORT,
    displayName: name,
    gradeYear: "الصف الثالث الثانوي",
    joinedAt: past(),
  };
  if (role) payload.role = role;
  return payload;
}

const cohortDoc = (db) => db.collection("cohorts").doc(COHORT);
const requests = (db) => cohortDoc(db).collection("requests");
const members = (db) => cohortDoc(db).collection("members");

before(async () => {
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: { rules: fs.readFileSync("./firestore.rules", "utf8"), host: emulatorHost, port: emulatorPort },
  });
});

after(async () => {
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  await testEnv.clearFirestore();
  // المشرف بينشئ الدفعة وفهرس البحث وعضويته كمشرف
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await cohortDoc(db).set(cohortPayload(ADMIN));
    await db.collection("batch_index").doc(COHORT).set(indexPayload(ADMIN));
    await members(db).doc(ADMIN).set(memberPayload(ADMIN, "مستر أحمد", "SUPERVISOR"));
  });
});

test("الطالب بيلاقي الدفعة في البحث ويشوف بياناتها العامة من الفهرس بس", async () => {
  const db = testEnv.authenticatedContext(STUDENT).firestore();
  // بيانات التعريف (اسم/صف/عدد) من فهرس البحث — من غير أي كود دخول.
  await assertSucceeds(db.collection("batch_index").doc(COHORT).get());
  await assertSucceeds(db.collection("batch_index").where("title", "==", "دفعة الثالث الثانوي").get());
  // مستند الدفعة نفسه للأعضاء بس: مشروع قبل الانضمام يقراه = ممنوع.
  await assertFails(cohortDoc(db).get());
});

test("الطالب يبعت طلب انضمام PENDING", async () => {
  const db = testEnv.authenticatedContext(STUDENT).firestore();
  await assertSucceeds(requests(db).doc(STUDENT).set(requestPayload(STUDENT, "طالب واحد")));
});

test("الطالب مش قادر يوافق على طلبه بنفسه", async () => {
  const db = testEnv.authenticatedContext(STUDENT).firestore();
  await assertSucceeds(requests(db).doc(STUDENT).set(requestPayload(STUDENT, "طالب واحد")));
  await assertFails(requests(db).doc(STUDENT).update({ status: "APPROVED", decidedAt: past() }));
});

test("الطالب مش قادر يدخل الدفعة قبل الموافقة", async () => {
  const db = testEnv.authenticatedContext(STUDENT).firestore();
  await assertSucceeds(requests(db).doc(STUDENT).set(requestPayload(STUDENT, "طالب واحد")));
  await assertFails(members(db).doc(STUDENT).set(memberPayload(STUDENT, "طالب واحد", "STUDENT")));
});

test("الطالب مش قادر يرقّي نفسه لمشرف", async () => {
  const db = testEnv.authenticatedContext(STUDENT).firestore();
  await assertSucceeds(requests(db).doc(STUDENT).set(requestPayload(STUDENT, "طالب واحد")));
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await requests(ctx.firestore()).doc(STUDENT).update({ status: "APPROVED", decidedAt: past() });
  });
  await assertFails(members(db).doc(STUDENT).set(memberPayload(STUDENT, "طالب واحد", "SUPERVISOR")));
});

test("المشرف بيشوف الطلبات ويوافق، والطالب يدخل أوتوماتيك", async () => {
  const studentDb = testEnv.authenticatedContext(STUDENT).firestore();
  const adminDb = testEnv.authenticatedContext(ADMIN).firestore();
  await assertSucceeds(requests(studentDb).doc(STUDENT).set(requestPayload(STUDENT, "طالب واحد")));
  await assertSucceeds(requests(adminDb).where("status", "==", "PENDING").get());
  await assertSucceeds(
    requests(adminDb).doc(STUDENT).update({ status: "APPROVED", decidedAt: past(), decidedBy: ADMIN })
  );
  // الطالب بيقرا حالته ويشوف APPROVED
  await assertSucceeds(requests(studentDb).doc(STUDENT).get());
  // وبعدها بيكمّل عضويته لوحده
  await assertSucceeds(members(studentDb).doc(STUDENT).set(memberPayload(STUDENT, "طالب واحد", "STUDENT")));
});

test("طالب تاني مش قادر يوافق على طلب حد غير نفسه", async () => {
  const studentDb = testEnv.authenticatedContext(STUDENT).firestore();
  const otherDb = testEnv.authenticatedContext(STUDENT2).firestore();
  await assertSucceeds(requests(studentDb).doc(STUDENT).set(requestPayload(STUDENT, "طالب واحد")));
  await assertFails(requests(otherDb).doc(STUDENT).update({ status: "APPROVED", decidedAt: past() }));
});

test("تعدد المشرفين: مشرف بيرقّي عضو، والعضو الجديد يقدر يقرر الطلبات", async () => {
  const student2Db = testEnv.authenticatedContext(STUDENT2).firestore();
  const adminDb = testEnv.authenticatedContext(ADMIN).firestore();
  // الطالب التاني بينضم بالطريق العادي
  await assertSucceeds(requests(student2Db).doc(STUDENT2).set(requestPayload(STUDENT2, "طالب اتنين")));
  await assertSucceeds(
    requests(adminDb).doc(STUDENT2).update({ status: "APPROVED", decidedAt: past(), decidedBy: ADMIN })
  );
  await assertSucceeds(members(student2Db).doc(STUDENT2).set(memberPayload(STUDENT2, "طالب اتنين", "STUDENT")));
  // المشرف بيرقّيه لمشرف
  await assertSucceeds(members(adminDb).doc(STUDENT2).update({ role: "SUPERVISOR" }));
  // المشرف الجديد بقى يشوف الطلبات ويوافق
  const student3Db = testEnv.authenticatedContext(STUDENT3).firestore();
  await assertSucceeds(requests(student3Db).doc(STUDENT3).set(requestPayload(STUDENT3, "طالب تلاتة")));
  await assertSucceeds(requests(student2Db).where("status", "==", "PENDING").get());
  await assertSucceeds(
    requests(student2Db).doc(STUDENT3).update({ status: "APPROVED", decidedAt: past(), decidedBy: STUDENT2 })
  );
  await assertSucceeds(members(student3Db).doc(STUDENT3).set(memberPayload(STUDENT3, "طالب تلاتة", "STUDENT")));
});

test("العضو العادي مش قادر يرقّي حد ولا يشيل حد", async () => {
  const studentDb = testEnv.authenticatedContext(STUDENT).firestore();
  const otherDb = testEnv.authenticatedContext(STUDENT2).firestore();
  await assertSucceeds(requests(studentDb).doc(STUDENT).set(requestPayload(STUDENT, "طالب واحد")));
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await requests(db).doc(STUDENT).update({ status: "APPROVED", decidedAt: past() });
    await members(db).doc(STUDENT).set(memberPayload(STUDENT, "طالب واحد", "STUDENT"));
    await members(db).doc(STUDENT2).set(memberPayload(STUDENT2, "طالب اتنين", "STUDENT"));
  });
  await assertFails(members(studentDb).doc(STUDENT2).update({ role: "SUPERVISOR" }));
  await assertFails(members(studentDb).doc(STUDENT2).delete());
});

test("إنشاء دفعة بنفس حقول التطبيق (serverTimestamp) مسموح", async () => {
  const adminDb = testEnv.authenticatedContext(ADMIN).firestore();
  const { serverTimestamp } = require("firebase/firestore");
  const ref = adminDb.collection("cohorts").doc("batch_created_by_test");
  await assertSucceeds(
    ref.set({
      cohortId: "batch_created_by_test",
      title: "دفعة جديدة",
      educationalStage: "ثانوي",
      gradeYear: "الصف الثالث الثانوي",
      creatorUid: ADMIN,
      code: "12345678",
      pinnedNotice: "",
      visibility: "PUBLIC_COHORT",
      approvalRequired: true,
      subjectNames: ["الفيزياء"],
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    })
  );
  // العضوية كمشرف بعد إنشاء الدفعة
  await assertSucceeds(
    adminDb.collection("cohorts").doc("batch_created_by_test").collection("members").doc(ADMIN).set({
      userId: ADMIN,
      cohortId: "batch_created_by_test",
      displayName: "مستر أحمد",
      gradeYear: "الصف الثالث الثانوي",
      role: "SUPERVISOR",
      joinedAt: serverTimestamp(),
    })
  );
});

test("حساب جديد مش قادر يعدّد كل الدفعات", async () => {
  const db = testEnv.authenticatedContext(STUDENT3).firestore();
  await assertFails(db.collection("cohorts").get());
});

// ── إعداد «الرفع للمشرف فقط»: يمنع المرفقات، ما يمنعش النص ────────────────
// القاعدة القديمة كانت بتمنع أي رسالة من العضو لما الإعداد ADMIN_ONLY، فالطالب
// يشوف زرار إرسال ما بيعملش حاجة والمشرف يفتكر إنه قفل الكلام على الطلبة.
function messagePayload(uid, text, attachmentType) {
  return {
    cohortId: COHORT,
    senderUid: uid,
    senderName: "طالب واحد",
    senderInitial: "ط",
    text,
    attachmentType: attachmentType || "NONE",
    reactions: {},
    createdAt: past(),
    updatedAt: past(),
  };
}

async function makeApprovedStudent(uid, name) {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await cohortDoc(db).set({ ...cohortPayload(ADMIN), uploadPermission: "ADMIN_ONLY" });
    await members(db).doc(uid).set(memberPayload(uid, name, "STUDENT"));
  });
}

test("عضو معتمد يبعت رسالة نصية والرفع مقفول للمشرف → لازم تنجح", async () => {
  await makeApprovedStudent(STUDENT, "طالب واحد");
  const db = testEnv.authenticatedContext(STUDENT).firestore();
  await assertSucceeds(
    cohortDoc(db).collection("messages").doc("m_text_1").set(messagePayload(STUDENT, "رسالة نصية عادية"))
  );
});

test("عضو معتمد يرفع صورة والرفع مقفول للمشرف → لازم تفشل", async () => {
  await makeApprovedStudent(STUDENT, "طالب واحد");
  const db = testEnv.authenticatedContext(STUDENT).firestore();
  await assertFails(
    cohortDoc(db).collection("messages").doc("m_img_1").set(messagePayload(STUDENT, "", "IMAGE"))
  );
});

test("مش عضو يحاول يبعت رسالة نصية → لازم تفشل حتى لو الرفع مفتوح", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await cohortDoc(db).set({ ...cohortPayload(ADMIN), uploadPermission: "ALL_MEMBERS" });
  });
  const db = testEnv.authenticatedContext(STUDENT2).firestore();
  await assertFails(
    cohortDoc(db).collection("messages").doc("m_out_1").set(messagePayload(STUDENT2, "أنا مش عضو"))
  );
});
