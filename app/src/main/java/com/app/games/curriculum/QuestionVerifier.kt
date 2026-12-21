package com.app.games.curriculum

import android.util.Log
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory

/**
 * مدقق مستقل: يحل الأسئلة من نطاق الوحدة بدون ما يشوف مفتاح الإجابة،
 * ويقبل السؤال فقط لو اختياره هو نفسه المفتاح وكل البدائل خطأ.
 */
class QuestionVerifier(
    private val llm: LlmClient = FirebaseLlmClient
) {
    private val moshi: Moshi = Moshi.Builder().add(KotlinJsonAdapterFactory()).build()
    private val dtoAdapter = moshi.adapter(VerifyResponseDto::class.java)

    fun parse(raw: String): List<VerifyResultDto> {
        val cleaned = QuestionPackGenerator.extractJson(raw) ?: return emptyList()
        return runCatching { dtoAdapter.fromJson(cleaned)?.results.orEmpty() }
            .getOrElse {
                Log.w(TAG, "verify parse failed: ${it.message}")
                emptyList()
            }
    }

    /** الدمج النقي: يقبل فقط الأسئلة اللي المدقق اتفق معاها. */
    fun keep(items: List<PackItem>, verdicts: List<VerifyResultDto>): Pair<List<PackItem>, List<String>> {
        val byId = verdicts.associateBy { it.id }
        val kept = mutableListOf<PackItem>()
        val rejected = mutableListOf<String>()
        items.forEach { item ->
            val verdict = byId[item.id]
            val agrees = verdict != null &&
                verdict.chosenIndex == item.correctIndex &&
                verdict.optionVerdicts.size == 3 &&
                verdict.optionVerdicts.getOrNull(item.correctIndex) == "good" &&
                verdict.optionVerdicts.filterIndexed { i, _ -> i != item.correctIndex }.all { it == "bad" }
            if (agrees) kept += item else rejected += item.id
        }
        return kept to rejected
    }

    suspend fun verify(items: List<PackItem>, scope: UnitScope, band: GradeBand): Result<List<PackItem>> {
        if (items.isEmpty()) return Result.success(emptyList())
        val prompt = QuestionPromptBuilder.verificationPrompt(items, scope, band)
        val raw = llm.complete(prompt, "أنت مدقق أسئلة دقيق. ممنوع تخمين. رجّع JSON فقط.", 0.0f)
        return raw.mapCatching { body ->
            val (kept, rejected) = keep(items, parse(body))
            if (rejected.isNotEmpty()) Log.i(TAG, "verifier rejected ${rejected.size}/${items.size}")
            kept
        }
    }

    companion object { private const val TAG = "QuestionVerifier" }
}
