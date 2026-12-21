package com.app.games.curriculum

import android.content.Context
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import java.io.File

/** تخزين تقدم الوحدات (نجوم/إتقان) محليًا. */
class UnitProgressStore(context: Context) {

    private val dir = File(context.filesDir, "curriculum_progress").apply { mkdirs() }
    private val moshi: Moshi = Moshi.Builder().add(KotlinJsonAdapterFactory()).build()
    private val adapter = moshi.adapter(UnitProgress::class.java)

    fun load(unitId: String): UnitProgress = synchronized(this) {
        runCatching {
            val f = File(dir, "$unitId.json")
            if (!f.exists()) return UnitProgress(unitId)
            adapter.fromJson(f.readText()) ?: UnitProgress(unitId)
        }.getOrElse { UnitProgress(unitId) }
    }

    fun save(progress: UnitProgress) {
        synchronized(this) {
            runCatching { File(dir, "${progress.unitId}.json").writeText(adapter.toJson(progress)) }
        }
    }

    fun recordRun(
        unitId: String,
        stageIndex: Int,
        victory: Boolean,
        correct: Int,
        wrong: Int,
        score: Int,
        skills: Map<String, Boolean> = emptyMap()
    ): UnitProgress = synchronized(this) {
        val updated = UnitProgress.applyRun(load(unitId), stageIndex, victory, correct, wrong, score, skills)
        save(updated)
        updated
    }
}
