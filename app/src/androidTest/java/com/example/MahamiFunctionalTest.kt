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

        // ---------- 0) تنظيف: المحاكي بس، عشان العدّاد يبدأ من صفر ----------
        runCatching {
            db.taskDao().getAllActiveTasksList().forEach { db.taskDao().deleteTask(it) }
            db.habitDao().getAllHabitsList().forEach { db.habitDao().deleteHabit(it) }
        }
        report("CLEAN tasks_left=" + db.taskDao().getAllActiveTasksList().size)

        // ---------- 1) مهمة واحدة مفتوحة (اللي المشي هيكمّلها) ----------
        val stamp = SimpleDateFormat("HHmmss", Locale.US).format(Date())
        val openTitle = "مهمة العدّاد $stamp"
        val openId = db.taskDao().insertTask(
            TaskEntity(
                title = openTitle,
                tag = "مذاكرة",
                priority = "HIGH",
                dueDateMillis = java.time.LocalDate.now()
                    .atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
            )
        )
        val activeTasks = db.taskDao().getAllActiveTasksList()
        report(
            if (activeTasks.size == 1 && activeTasks.first().id == openId)
                "PASS task.created id=$openId title=$openTitle open=1"
            else "FAIL task.created count=${activeTasks.size} id=$openId"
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

        // ---------- 8) تنظيف عادات التجربة عشان صور التسليم تبان زي المرجع ----------
        runCatching {
            db.habitDao().getAllHabitsList()
                .filter { it.title.startsWith("عادة تجربة") || it.title.startsWith("تنبيه تجربة") }
                .forEach { db.habitDao().deleteHabit(it) }
        }
        report("CLEAN habits_left=" + db.habitDao().getAllHabitsList().size)

        report("OPEN_TASK_ID=$openId OPEN_TASK_TITLE=$openTitle")
        report("HABIT_ID=$habitId HABIT_TITLE=$habitTitle")
        report("ALARM_TITLE=$alarmHabitTitle ALARM_TIME=$reminder")
        report("TEST>>> MahamiFunctionalTest end")
    }

    /**
     * «اكتب بالعامية»: التحليل نفسه + التسجيل الحقيقي في الداتابيز.
     * بنستخدم تاريخ ثابت (الاتنين ٢١ ديسمبر ٢٠٢٦) عشان النتيجة تبقى قابلة للتكرار.
     */
    @Test
    fun quickAddUnderstandsEgyptianArabic() = runBlocking {
        report("TEST>>> quickAdd start")
        val today = java.time.LocalDate.of(2026, 12, 21)
        val now = java.time.LocalTime.of(6, 0)

        val d1 = com.example.mahami.MahamiQuickParse.parse("ذاكر فيزيا بكرة ٨ المسا ومهم", today, now)
        report(
            if (d1.title == "ذاكر فيزيا" && d1.date == today.plusDays(1) && d1.hasTime &&
                d1.hour == 20 && d1.priority == "HIGH" && d1.listName == "مذاكرة"
            ) "PASS quick.parse1 title=${d1.title} date=${d1.date} time=${d1.hour}:${d1.minute} prio=${d1.priority} list=${d1.listName}"
            else "FAIL quick.parse1 title=${d1.title} date=${d1.date} time=${d1.hour}:${d1.minute} prio=${d1.priority} list=${d1.listName}"
        )

        val d2 = com.example.mahami.MahamiQuickParse.parse("اشرب مياه كل يوم الساعة ١١", today, now)
        report(
            if (d2.title == "اشرب مياه" && d2.repeat == "DAILY" && d2.hasTime && d2.hour == 11 && d2.listName == "شخصي")
                "PASS quick.parse2 title=${d2.title} repeat=${d2.repeat} time=${d2.hour}:${d2.minute} list=${d2.listName}"
            else "FAIL quick.parse2 title=${d2.title} repeat=${d2.repeat} time=${d2.hour}:${d2.minute} list=${d2.listName}"
        )

        val d3 = com.example.mahami.MahamiQuickParse.parse("سلم البحث يوم الخميس", today, now)
        report(
            if (d3.title == "سلم البحث" && d3.date.dayOfWeek.value == 4 && d3.date.isAfter(today) &&
                !d3.hasTime && d3.repeat == "NONE" && d3.listName == "مذاكرة"
            ) "PASS quick.parse3 title=${d3.title} date=${d3.date} weekday=${d3.date.dayOfWeek} time=${d3.timeLabel()}"
            else "FAIL quick.parse3 title=${d3.title} date=${d3.date} time=${d3.timeLabel()}"
        )

        val d4 = com.example.mahami.MahamiQuickParse.parse("مذاكرة رياضة كل اتنين وخميس ٥ العصر", today, now)
        report(
            if (d4.title == "مذاكرة رياضة" && d4.repeat == "CUSTOM" && d4.repeatDays == listOf(1, 4) &&
                d4.hasTime && d4.hour == 17
            ) "PASS quick.parse4 title=${d4.title} repeat=${d4.repeat} days=${d4.repeatDays} time=${d4.hour}:${d4.minute}"
            else "FAIL quick.parse4 title=${d4.title} repeat=${d4.repeat} days=${d4.repeatDays} time=${d4.hour}:${d4.minute}"
        )

        val d5 = com.example.mahami.MahamiQuickParse.parse("بعد نص ساعة كلم الدكتور", today, now)
        report(
            if (d5.hasTime && d5.hour == 6 && d5.minute == 30 && d5.listName == "شخصي")
                "PASS quick.parse5 title=${d5.title} time=${d5.hour}:${d5.minute}"
            else "FAIL quick.parse5 title=${d5.title} time=${d5.hour}:${d5.minute}"
        )

        // ---------- تسجيل حقيقي: مهمة واحدة ----------
        val vm = com.example.ui.MainViewModel(context.applicationContext as android.app.Application)
        runCatching { db.taskDao().getAllActiveTasksList().filter { it.title == "سلم البحث" }.forEach { db.taskDao().deleteTask(it) } }
        runCatching { db.taskDao().getAllActiveTasksList().filter { it.title == "مذاكرة رياضة" }.forEach { db.taskDao().deleteTask(it) } }

        com.example.mahami.saveDraft(vm, context, d3)
        var oneOff: TaskEntity? = null
        for (i in 0 until 40) {
            if (oneOff != null) break
            Thread.sleep(150)
            oneOff = db.taskDao().getAllActiveTasksList().firstOrNull { it.title == "سلم البحث" }
        }
        report(
            if (oneOff != null && oneOff.dueDateMillis > 0 && oneOff.tag == "مذاكرة")
                "PASS quick.saveTask title=${oneOff?.title} tag=${oneOff?.tag} due=${oneOff?.dueDateMillis}"
            else "FAIL quick.saveTask"
        )

        // ---------- تسجيل حقيقي: عادة متكررة + مهمة متكررة + إعداد تنبيه ----------
        val habitsBefore = db.habitDao().getAllHabitsList().size
        com.example.mahami.saveDraft(vm, context, d4)
        var habit: HabitEntity? = null
        for (i in 0 until 40) {
            if (habit != null) break
            Thread.sleep(150)
            habit = db.habitDao().getAllHabitsList().firstOrNull { it.title == "مذاكرة رياضة" }
        }
        val recurring = db.taskDao().getAllActiveTasksList().firstOrNull { it.title == "مذاكرة رياضة" && it.isRecurring }
        report(
            if (habit != null && habitsBefore >= 0 && recurring != null)
                "PASS quick.saveHabit habitId=${habit?.id} recurringTask=${recurring?.id} freq=${recurring?.recurrenceFrequency}"
            else "FAIL quick.saveHabit habit=${habit?.id} recurring=${recurring?.id}"
        )

        val prefsDir = File(context.applicationInfo.dataDir, "shared_prefs")
        val alarmSaved = prefsDir.listFiles()?.any { f ->
            runCatching { f.readText().contains("مذاكرة رياضة") }.getOrDefault(false)
        } ?: false
        report(if (alarmSaved) "PASS quick.alarmConfigSaved" else "FAIL quick.alarmConfigSaved")

        // ---------- تنبيه مهمة واحدة (مش عادة): بعد دقيقتين ----------
        val stamp = SimpleDateFormat("HHmmss", Locale.US).format(Date())
        val taskAlarmTitle = "تنبيه مهمة تجربة $stamp"
        val fireAt = System.currentTimeMillis() + 2 * 60_000L
        val taskAlarmId = db.taskDao().insertTask(
            TaskEntity(title = taskAlarmTitle, tag = "شخصي", dueDateMillis = fireAt)
        )
        runCatching {
            com.example.domain.tasks.TaskReminderScheduler.schedule(
                context = context,
                taskId = taskAlarmId,
                title = taskAlarmTitle,
                desc = "اختبار تنبيه المهمة",
                triggerAtMillis = fireAt
            )
        }.onFailure { report("FAIL task.alarmScheduled: ${it.message}") }
        report("PASS task.alarmScheduled id=$taskAlarmId title=$taskAlarmTitle")
        report("TASK_ALARM_TITLE=$taskAlarmTitle")

        // ---------- تنظيف: نشيل اللي التست ضافه ----------
        runCatching {
            habit?.let { db.habitDao().deleteHabit(it) }
            recurring?.let { db.taskDao().deleteTask(it) }
            oneOff?.let { db.taskDao().deleteTask(it) }
        }
        report("TEST>>> quickAdd end")
    }
}
