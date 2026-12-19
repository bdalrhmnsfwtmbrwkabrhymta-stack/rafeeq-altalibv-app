// اختبارات قواعد Firestore لدفعاتي — بتشتغل على الemulator مش على المشروع الحقيقي.
// التشغيل: firebase emulators:exec --only firestore --project demo-mutaalim "node --test tools/rules_test.mjs"
import { readFileSync } from 'node:fs';
import test from 'node:test';
import {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} from '@firebase/rules-unit-testing';
import {
  doc,
  setDoc,
  getDoc,
  updateDoc,
  serverTimestamp,
  collection,
  getDocs,
  deleteDoc,
} from 'firebase/firestore';

const BATCH = 'b1';
const CODE = '12345678';

let env;

test.before(async () => {
  env = await initializeTestEnvironment({
    projectId: 'demo-mutaalim',
    firestore: {
      host: '127.0.0.1',
      port: 8085,
      rules: readFileSync('firestore.rules', 'utf8'),
    },
  });
});

test.beforeEach(async () => {
  await env.clearFirestore();
  await seedBatch('admin1');
});

test.after(async () => {
  if (env) await env.cleanup();
});

function db(uid) {
  return uid ? env.authenticatedContext(uid).firestore() : env.unauthenticatedContext().firestore();
}

const cohortDoc = (uid) => ({
  cohortId: BATCH,
  title: 'دفعة تجريبية',
  educationalStage: 'ثانوي',
  gradeYear: 'الصف الثالث الثانوي',
  creatorUid: uid,
  code: CODE,
  pinnedNotice: '',
  visibility: 'PUBLIC_COHORT',
  createdAt: serverTimestamp(),
  updatedAt: serverTimestamp(),
});

const indexDoc = (uid) => ({
  cohortId: BATCH,
  title: 'دفعة تجريبية',
  code: CODE,
  educationalStage: 'ثانوي',
  gradeYear: 'الصف الثالث الثانوي',
  creatorUid: uid,
  creatorName: 'المشرف',
  studentsCount: 1,
});

async function seedBatch(adminUid) {
  await env.withSecurityRulesDisabled(async (ctx) => {
    const fs = ctx.firestore();
    await setDoc(doc(fs, 'cohorts', BATCH), {
      ...cohortDoc(adminUid),
      createdAt: new Date(),
      updatedAt: new Date(),
    });
    await setDoc(doc(fs, 'batch_index', BATCH), indexDoc(adminUid));
    await setDoc(doc(fs, 'cohort_codes', CODE), {
      cohortId: BATCH,
      createdBy: adminUid,
      createdAt: new Date(),
    });
    await setDoc(doc(fs, `cohorts/${BATCH}/members/${adminUid}`), {
      userId: adminUid,
      cohortId: BATCH,
      displayName: 'المشرف',
      gradeYear: 'الصف الثالث الثانوي',
      role: 'SUPERVISOR',
      joinedAt: new Date(),
    });
    await setDoc(doc(fs, `cohorts/${BATCH}/subjects/sub1`), {
      subjectId: 'sub1',
      cohortId: BATCH,
      name: 'فيزياء',
      order: 0,
    });
  });
}

test('a signed-out user cannot read the search index', async () => {
  await assertFails(getDoc(doc(db(null), 'batch_index', BATCH)));
});

test('any signed-in user can search the index and look up a code', async () => {
  await assertSucceeds(getDoc(doc(db('student1'), 'batch_index', BATCH)));
  await assertSucceeds(getDoc(doc(db('student1'), 'cohort_codes', CODE)));
});

test('a non-member cannot read batch subjects or chat', async () => {
  await assertFails(getDoc(doc(db('student1'), 'cohorts', BATCH, 'subjects', 'sub1')));
  await assertFails(getDocs(collection(db('student1'), 'cohorts', BATCH, 'messages')));
});

test('a student can file a PENDING request but cannot approve himself', async () => {
  const fs = db('student1');
  await assertSucceeds(
    setDoc(doc(fs, `cohorts/${BATCH}/requests/student1`), {
      userId: 'student1',
      displayName: 'طالب',
      status: 'PENDING',
      requestedAt: serverTimestamp(),
    })
  );
  await assertFails(
    updateDoc(doc(fs, `cohorts/${BATCH}/requests/student1`), {
      status: 'APPROVED',
      decidedBy: 'student1',
      decidedAt: serverTimestamp(),
    })
  );
});

test('membership is refused before approval and allowed after it', async () => {

  // قبل الموافقة: الطالب مش قادر يضيف نفسه عضو
  await assertFails(
    setDoc(doc(db('student1'), `cohorts/${BATCH}/members/student1`), {
      userId: 'student1',
      cohortId: BATCH,
      displayName: 'طالب',
      gradeYear: 'الصف الثالث الثانوي',
      role: 'STUDENT',
      joinedAt: serverTimestamp(),
    })
  );

  // الطلب
  await assertSucceeds(
    setDoc(doc(db('student1'), `cohorts/${BATCH}/requests/student1`), {
      userId: 'student1',
      displayName: 'طالب',
      status: 'PENDING',
      requestedAt: serverTimestamp(),
    })
  );

  // المشرف بيوافق
  await assertSucceeds(
    updateDoc(doc(db('admin1'), `cohorts/${BATCH}/requests/student1`), {
      status: 'APPROVED',
      decidedBy: 'admin1',
      decidedAt: serverTimestamp(),
    })
  );

  // بعد الموافقة: العضوية تبقى مسموحة للطالب نفسه
  await assertSucceeds(
    setDoc(doc(db('student1'), `cohorts/${BATCH}/members/student1`), {
      userId: 'student1',
      cohortId: BATCH,
      displayName: 'طالب',
      gradeYear: 'الصف الثالث الثانوي',
      role: 'STUDENT',
      joinedAt: serverTimestamp(),
    })
  );

  // وبعد العضوية: يقدر يقرا المحتوى
  await assertSucceeds(getDoc(doc(db('student1'), 'cohorts', BATCH, 'subjects', 'sub1')));
});

test('a rejected student stays out of the content', async () => {
  await assertSucceeds(
    setDoc(doc(db('student2'), `cohorts/${BATCH}/requests/student2`), {
      userId: 'student2',
      displayName: 'طالب تاني',
      status: 'PENDING',
      requestedAt: serverTimestamp(),
    })
  );
  await assertSucceeds(
    updateDoc(doc(db('admin1'), `cohorts/${BATCH}/requests/student2`), {
      status: 'REJECTED',
      decidedBy: 'admin1',
      decidedAt: serverTimestamp(),
    })
  );
  await assertFails(
    setDoc(doc(db('student2'), `cohorts/${BATCH}/members/student2`), {
      userId: 'student2',
      cohortId: BATCH,
      displayName: 'طالب تاني',
      gradeYear: 'الصف الثالث الثانوي',
      role: 'STUDENT',
      joinedAt: serverTimestamp(),
    })
  );
  await assertFails(getDoc(doc(db('student2'), 'cohorts', BATCH, 'subjects', 'sub1')));
});

test('only the batch owner can write the search index', async () => {
  await assertFails(
    setDoc(doc(db('student1'), 'batch_index', BATCH), indexDoc('student1'))
  );
  await assertSucceeds(
    setDoc(doc(db('admin1'), 'batch_index', BATCH), { ...indexDoc('admin1'), studentsCount: 2 })
  );
});


async function seedOpenBatch(adminUid) {
  const id = 'b2';
  await env.withSecurityRulesDisabled(async (ctx) => {
    const fs = ctx.firestore();
    await setDoc(doc(fs, 'cohorts', id), {
      cohortId: id,
      title: 'دفعة مفتوحة',
      educationalStage: 'ثانوي',
      gradeYear: 'الصف الثالث الثانوي',
      creatorUid: adminUid,
      code: '87654321',
      visibility: 'PUBLIC_COHORT',
      approvalRequired: false,
      subjectNames: ['فيزياء'],
      createdAt: new Date(),
      updatedAt: new Date(),
    });
    await setDoc(doc(fs, 'batch_index', id), {
      cohortId: id,
      title: 'دفعة مفتوحة',
      code: '87654321',
      creatorUid: adminUid,
      creatorName: 'المشرف',
      studentsCount: 1,
    });
    await setDoc(doc(fs, `cohorts/${id}/members/${adminUid}`), {
      userId: adminUid,
      cohortId: id,
      displayName: 'المشرف',
      gradeYear: 'الصف الثالث الثانوي',
      role: 'SUPERVISOR',
      joinedAt: new Date(),
    });
    await setDoc(doc(fs, `cohorts/${id}/subjects/s1`), {
      subjectId: 's1',
      cohortId: id,
      name: 'فيزياء',
      order: 0,
    });
  });
  return id;
}

test('a batch with approval off lets a signed-in student join by code', async () => {
  const id = await seedOpenBatch('admin1');
  await assertSucceeds(
    setDoc(doc(db('student3'), `cohorts/${id}/members/student3`), {
      userId: 'student3',
      cohortId: id,
      displayName: 'طالب تالت',
      gradeYear: 'الصف الثالث الثانوي',
      role: 'STUDENT',
      joinedAt: serverTimestamp(),
    })
  );
  await assertSucceeds(getDoc(doc(db('student3'), 'cohorts', id, 'subjects', 's1')));
});

test('a batch with approval on refuses a direct join', async () => {
  await assertFails(
    setDoc(doc(db('student4'), `cohorts/${BATCH}/members/student4`), {
      userId: 'student4',
      cohortId: BATCH,
      displayName: 'طالب رابع',
      gradeYear: 'الصف الثالث الثانوي',
      role: 'STUDENT',
      joinedAt: serverTimestamp(),
    })
  );
});

test('cohort create accepts approvalRequired and subjectNames, and rejects a wrong type', async () => {
  await assertSucceeds(
    setDoc(doc(db('admin1'), 'cohorts', 'b3'), {
      ...cohortDoc('admin1'),
      cohortId: 'b3',
      approvalRequired: false,
      subjectNames: ['فيزياء', 'كيمياء'],
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    })
  );
  await assertFails(
    setDoc(doc(db('admin1'), 'cohorts', 'b4'), {
      ...cohortDoc('admin1'),
      cohortId: 'b4',
      subjectNames: 'فيزياء',
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    })
  );
});


test('a supervisor can remove a member, and the code owner can delete their code', async () => {
  await assertSucceeds(
    setDoc(doc(db('student5'), `cohorts/${BATCH}/requests/student5`), {
      userId: 'student5',
      displayName: 'طالب خامس',
      status: 'PENDING',
      requestedAt: serverTimestamp(),
    })
  );
  await assertSucceeds(
    updateDoc(doc(db('admin1'), `cohorts/${BATCH}/requests/student5`), {
      status: 'APPROVED',
      decidedBy: 'admin1',
      decidedAt: serverTimestamp(),
    })
  );
  await assertSucceeds(
    setDoc(doc(db('student5'), `cohorts/${BATCH}/members/student5`), {
      userId: 'student5',
      cohortId: BATCH,
      displayName: 'طالب خامس',
      gradeYear: 'الصف الثالث الثانوي',
      role: 'STUDENT',
      joinedAt: serverTimestamp(),
    })
  );
  await assertSucceeds(deleteDoc(doc(db('admin1'), `cohorts/${BATCH}/members/student5`)));
  await assertFails(deleteDoc(doc(db('student1'), 'cohort_codes', CODE)));
  await assertSucceeds(deleteDoc(doc(db('admin1'), 'cohort_codes', CODE)));
});

// أي حساب مسجّل لازم يقدر يعمل دفعة — مش حساب واحد بس.
// ده اللي المستخدم اشتكى منه: «مش مسموح بالعملية دي على حسابك دلوقتي» من أي حساب تاني.
test('any signed-in account can create a batch, including with an image', async () => {
  for (const uid of ['student21', 'student22']) {
    const id = 'nb_' + uid;
    await assertSucceeds(
      setDoc(doc(db(uid), 'cohorts', id), {
        ...cohortDoc(uid),
        cohortId: id,
        approvalRequired: true,
        subjectNames: ['أحياء'],
        imageBase64: 'A'.repeat(4096),
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
      })
    );
    // والفهرس لازم يقبل الكتابة من صاحب الدفعة نفسه (مش من admin بس).
    await assertSucceeds(
      setDoc(doc(db(uid), 'batch_index', id), {
        cohortId: id,
        title: 'دفعة تجريبية',
        code: CODE,
        educationalStage: 'ثانوي',
        gradeYear: 'الصف الثالث الثانوي',
        creatorUid: uid,
        creatorName: 'المشرف',
        studentsCount: 1,
      })
    );
  }
  // وممنوع حد يعمل دفعة باسم حد تاني
  await assertFails(
    setDoc(doc(db('student23'), 'cohorts', 'nb_wrong'), {
      ...cohortDoc('student21'),
      cohortId: 'nb_wrong',
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    })
  );
});

// اختبار قبول الدفعات بحسابين: صاحب الدفعة بس اللي بيتصرف فيها، وأي حساب تاني بيتقفل.
test('a non-supervisor cannot act as a supervisor on someone elses batch', async () => {
  // student31 مش عضو ومش مشرف في BATCH
  await assertFails(
    updateDoc(doc(db('student31'), 'cohorts', BATCH), {
      pinnedNotice: 'أنا المشرف هنا',
      updatedAt: serverTimestamp(),
    })
  );
  // ومالكش حق يعدّل عنوان الدفعة كمان
  await assertFails(
    updateDoc(doc(db('student31'), 'cohorts', BATCH), {
      title: 'اسم جديد',
      updatedAt: serverTimestamp(),
    })
  );
  // المشرف الحقيقي يقدر يعدّل الإشعار
  await assertSucceeds(
    updateDoc(doc(db('admin1'), 'cohorts', BATCH), {
      pinnedNotice: 'إشعار من المشرف',
      updatedAt: serverTimestamp(),
    })
  );
  // وحساب تاني يقدر يعمل دفعة بتاعته هو (مش دفعة حد تاني)
  await assertSucceeds(
    setDoc(doc(db('student31'), 'cohorts', 'nb31'), {
      ...cohortDoc('student31'),
      cohortId: 'nb31',
      approvalRequired: true,
      subjectNames: ['فيزياء'],
      imageBase64: 'A'.repeat(2048),
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    })
  );
});
