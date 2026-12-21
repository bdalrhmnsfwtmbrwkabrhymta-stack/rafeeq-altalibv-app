package com.app.games.curriculum

import android.content.Context
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import java.io.File

/**
 * تخزين محلي لأكياس الأسئلة المولَّدة (ملفات JSON) + أسئلة الطالب اللي اتلعب قبل كده.
 * الهدف: إعادة اللعب أوفلاين بدون توليد جديد، ومنع تكرار نفس السؤال.
 */
class QuestionPackStore(context: Context) {

    private val root = File(context.filesDir, "curriculum_packs").apply { mkdirs() }
    private val moshi: Moshi = Moshi.Builder().add(KotlinJsonAdapterFactory()).build()
    private val packAdapter = moshi.adapter(UnitPack::class.java)

    private fun stageFile(unitId: String, stageIndex: Int): File {
        val dir = File(root, unitId).apply { mkdirs() }
        return File(dir, "stage_$stageIndex.json")
    }

    fun load(unitId: String, stageIndex: Int): UnitPack = synchronized(this) {
        runCatching {
            val f = stageFile(unitId, stageIndex)
            if (!f.exists()) return UnitPack(unitId, stageIndex)
            packAdapter.fromJson(f.readText()) ?: UnitPack(unitId, stageIndex)
        }.getOrElse { UnitPack(unitId, stageIndex) }
    }

    fun save(pack: UnitPack) = synchronized(this) {
        runCatching {
            stageFile(pack.unitId, pack.stageIndex).writeText(packAdapter.toJson(pack))
        }
    }

    /** يضيف عناصر جديدة للكيس ويرجّع الكيس المحدَّث. */
    fun append(unitId: String, stageIndex: Int, items: List<PackItem>): UnitPack = synchronized(this) {
        val current = load(unitId, stageIndex)
        val existing = current.items.map { DeterministicQc.normalize(it.prompt) }.toSet()
        val fresh = items.filter { DeterministicQc.normalize(it.prompt) !in existing }
        val merged = current.copy(
            items = current.items + fresh,
            updatedAt = System.currentTimeMillis()
        )
        save(merged)
        merged
    }

    fun markUsed(unitId: String, prompts: Collection<String>) = synchronized(this) {
        runCatching {
            val f = File(File(root, unitId), "used_prompts.txt")
            val old = if (f.exists()) f.readLines().toMutableSet() else mutableSetOf()
            old += prompts.map { DeterministicQc.normalize(it) }
            f.writeText(old.toList().takeLast(400).joinToString("\n"))
        }
    }

    fun usedPrompts(unitId: String): Set<String> = synchronized(this) {
        runCatching {
            val f = File(File(root, unitId), "used_prompts.txt")
            if (!f.exists()) emptySet() else f.readLines().filter { it.isNotBlank() }.toSet()
        }.getOrElse { emptySet() }
    }
}
