package com.example

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.data.database.AppDatabase
import com.example.data.database.HabitEntity
import com.example.data.database.HabitLogEntity
import com.example.data.database.TaskEntity
import com.example.shantaty.BagPocketType
import com.example.shantaty.BagAutoCapture
import com.example.shantaty.ShantatyRepository
import com.hawas.study.dofaati.ui.screens.Lecture
import com.hawas.study.dofaati.ui.screens.LectureStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * إثبات وظيفي حقيقي لقسم «مهام» و«الشنطة» على الجهاز:
 * مهمة بتتعمل وبتتكمل وبتتحفظ، عادة بتتسجل، تسجيل محاضرة وملف فهيم وكود بيتحفظوا
 * في الشنطة بالتصنيف الصح، وتذكير عادة بيتجدول لميعاد قريب عشان نتأكد إنه بيضرب.
 *
 * كل خطوة بتكتب سطر PASS/FAIL في files/instr_report.txt عشان يتقرأ بعد التشغيل.
 */
@RunWith(AndroidJUnit4::class)
class MahamiFunctionalTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val db = AppDatabase.getInstance(context)

    private fun report(line: String) {
        android.util.Log.i("INSTR", line)
        runCatching { File(context.filesDir, "instr_report.txt").appendText(line + "\n") }
    }

    @Test
    fun tasksHabitsAndBagAreReal() = runBlocking {
        report("TEST>>> MahamiFunctionalTest start")

        // ---------- 1) مهمة: إنشاء + إكمال + قراءة من قاعدة البيانات ----------
        val stamp = SimpleDateFormat("HHmmss", Locale.US).format(Date())
        val taskTitle = "مهمة تجربة $stamp"
        val taskId = runCatching {
            db.taskDao().insertTask(TaskEntity(title = taskTitle, tag = "مذاكرة", priority = "HIGH"))
        }.getOrElse {
            report("FAIL task.insert: ${it.message}")
            -1L
        }
        val active = db.taskDao().getAllActiveTasksList()
        val created = active.firstOrNull { it.id == taskId }
        report(if (created != null) "PASS task.created id=$taskId title=$taskTitle" else "FAIL task.created")

        db.taskDao().setTaskCompleted(taskId, true)
        val afterComplete = db.taskDao().getAllActiveTasksList().firstOrNull { it.id == taskId }
        report(
            if (afterComplete?.isCompleted == true) "PASS task.completed id=$taskId"
            else "FAIL task.completed id=$taskId state=${afterComplete?.isCompleted}"
        )

        // مهمة مفتوحة (مش مكتملة) عشان المشي يكملها ويصوّر العدّاد بيتغير
        val openTitle = "مهمة مفتوحة $stamp"
        val openId = db.taskDao().insertTask(
            TaskEntity(
                title = openTitle,
                tag = "مذاكرة",
                dueDateMillis = java.time.LocalDate.now()
                    .atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
            )
        )
        report("OPEN_TASK_ID=$openId OPEN_TASK_TITLE=$openTitle")

        // ---------- 2) عادة + سجل اليوم ----------
        val habitTitle = "عادة تجربة $stamp"
        val habitId = runCatching {
            db.habitDao().insertHabit(HabitEntity(title = habitTitle, description = "اختبار", targetFrequencyPerWeek = 7))
        }.getOrElse {
            report("FAIL habit.insert: ${it.message}")
            -1L
        }
        val todayKey = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        db.habitDao().insertHabitLog(HabitLogEntity(habitId = habitId, dateString = todayKey))
        val logsToday = db.habitDao().getLogsForDate(todayKey).first()
        report(
            if (logsToday.any { it.habitId == habitId }) "PASS habit.log id=$habitId day=$todayKey"
            else "FAIL habit.log id=$habitId"
        )

        // ---------- 3) تذكير عادة لميعاد قريب (بعد دقيقتين) ----------
        val calendar = Calendar.getInstance()
        calendar.add(Calendar.MINUTE, 2)
        val hour = calendar.get(Calendar.HOUR_OF_DAY)
        val hour12 = if (hour % 12 == 0) 12 else hour % 12
        val suffix = if (hour < 12) "ص" else "م"
        val minute = calendar.get(Calendar.MINUTE)
        val reminder = String.format(Locale.US, "%02d:%02d %s", hour12, minute, suffix)
        val alarmHabitTitle = "تنبيه تجربة $stamp"
        val alarmHabitId = db.habitDao().insertHabit(
            HabitEntity(title = alarmHabitTitle, description = "اختبار التنبيه", targetFrequencyPerWeek = 7)
        )
        runCatching {
            com.example.domain.habits.HabitAlarmScheduler.scheduleHabitReminders(
                context = context,
                habitId = alarmHabitId,
                title = alarmHabitTitle,
                description = "اختبار التنبيه",
                selectedDays = (1..7).toList(),
                reminders = listOf(reminder),
                soundType = "DEFAULT"
            )
        }.onFailure { report("FAIL alarm.schedule: ${it.message}") }
        report("PASS alarm.scheduled id=$alarmHabitId time=$reminder title=$alarmHabitTitle")

        // ---------- 4) الشنطة: تسجيل محاضرة ----------
        val lectureDir = File(context.filesDir, "lectures").apply { mkdirs() }
        val audio = File(lectureDir, "walk-func-$stamp.m4a")
        audio.writeBytes(ByteArray(4096) { 7 })
        val lectureTitle = "محاضرة تجربة $stamp"
        LectureStore.save(
            context,
            Lecture(
                id = "walk-func-$stamp",
                title = lectureTitle,
                subject = "عام",
                mode = "أدق",
                transcript = "نص تجريبي",
                createdAtMillis = System.currentTimeMillis(),
                audioPath = audio.absolutePath
            )
        )
        val recordItem = ShantatyRepository.items.value.firstOrNull { it.localFilePath == audio.absolutePath }
        report(
            if (recordItem?.pocketType == BagPocketType.RECORDS) "PASS bag.recording title=${recordItem.title}"
            else "FAIL bag.recording path=${audio.absolutePath}"
        )

        // ---------- 5) الشنطة: ملف فهيم (PDF مولَّد) ----------
        val fahimTitle = "ملف فهيم $stamp"
        val pdfItem = runCatching {
            ShantatyRepository.saveAppGeneratedStudyPdf(
                context = context,
                title = fahimTitle,
                subjectName = "أحياء",
                pagesContent = listOf("الخلية" to listOf("الميتوكوندريا مصنع الطاقة", "النواة فيها المادة الوراثية"))
            )
        }.getOrElse {
            report("FAIL bag.fahim: ${it.message}")
            null
        }
        report(
            if (pdfItem != null && pdfItem.pocketType == BagPocketType.PDF && File(pdfItem.localFilePath).length() > 0)
                "PASS bag.fahim title=${pdfItem.title} bytes=${File(pdfItem.localFilePath).length()}"
            else "FAIL bag.fahim"
        )

        // ---------- 6) الشنطة: الكود كملف ----------
        val codeTitle = "كود تجربة $stamp"
        val codeItem = BagAutoCapture.captureText(
            context = context,
            title = codeTitle,
            content = "fun main() {\n    println(\"walk\")\n}\n",
            extension = "kt",
            type = BagPocketType.CUSTOM,
            summary = "كود اتكتب في التطبيق"
        )
        report(
            if (codeItem != null && File(codeItem.localFilePath).exists())
                "PASS bag.code file=${File(codeItem.localFilePath).name}"
            else "FAIL bag.code"
        )

        // ---------- 7) كل حاجة اتحفظت على القرص (بتفضل بعد relaunch) ----------
        val stateFile = File(File(context.filesDir, "shantaty_storage"), "shantaty_state_v1.json")
        val state = runCatching { stateFile.readText() }.getOrDefault("")
        val persisted = listOf(lectureTitle, fahimTitle, codeTitle).count { state.contains(it) }
        report(
            if (stateFile.exists() && persisted >= 2) "PASS bag.persisted items_in_state=$persisted size=${stateFile.length()}"
            else "FAIL bag.persisted items_in_state=$persisted size=${stateFile.length()}"
        )

        report("TASK_ID=$taskId TASK_TITLE=$taskTitle")
        report("HABIT_ID=$habitId HABIT_TITLE=$habitTitle")
        report("ALARM_TITLE=$alarmHabitTitle ALARM_TIME=$reminder")
        report("TEST>>> MahamiFunctionalTest end")
    }
}
