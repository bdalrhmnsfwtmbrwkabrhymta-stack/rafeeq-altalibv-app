package com.app.games.curriculum

import android.util.Log
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import java.util.UUID

/** يولّد أسئلة من نطاق الوحدة عبر Gemini (نفس عميل فهيم). */
class QuestionPackGenerator(
    private val llm: LlmClient = FirebaseLlmClient,
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    private val moshi: Moshi = Moshi.Builder().add(KotlinJsonAdapterFactory()).build()
    private val dtoAdapter = moshi.adapter(GeneratedPackDto::class.java)

    fun parse(raw: String): List<GeneratedQuestionDto> {
        val cleaned = extractJson(raw) ?: return emptyList()
        return runCatching { dtoAdapter.fromJson(cleaned)?.questions.orEmpty() }
            .getOrElse {
                Log.w(TAG, "generation parse failed: ${it.message}")
                emptyList()
            }
    }

    suspend fun generate(
        unit: UnitRef,
        scope: UnitScope,
        kind: StageKind,
        band: GradeBand,
        count: Int,
        avoidPrompts: List<String> = emptyList()
    ): Result<List<PackItem>> {
        val prompt = QuestionPromptBuilder.build(unit, scope, kind, band, count, avoidPrompts)
        val raw = llm.complete(prompt, QuestionPromptBuilder.systemInstruction(band), 0.65f)
        return raw.mapCatching { body ->
            parse(body).mapIndexed { index, dto ->
                PackItem(
                    id = "${unit.unitId}-${kind.index}-${index}-${UUID.randomUUID().toString().take(6)}",
                    prompt = dto.prompt.trim(),
                    options = dto.options.map { it.trim() },
                    correctIndex = dto.correctIndex,
                    explanation = dto.explanation.trim(),
                    skill = dto.skill.ifBlank { kind.focusSkill },
                    difficulty = dto.difficulty.ifBlank { "recall" },
                    sourceRef = dto.sourceRef.trim(),
                    boss = dto.isBoss || kind.boss,
                    createdAt = clock()
                )
            }
        }
    }

    companion object {
        private const val TAG = "QuestionPackGenerator"

        fun extractJson(raw: String): String? {
            val text = raw.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
            val start = text.indexOf('{')
            val end = text.lastIndexOf('}')
            if (start < 0 || end <= start) return null
            return text.substring(start, end + 1)
        }
    }
}
