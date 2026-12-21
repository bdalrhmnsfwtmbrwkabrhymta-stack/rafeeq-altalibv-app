package com.app.games.curriculum

import com.squareup.moshi.Json

/** سؤال مولَّد ومراجَع. لا يُعرض للطالب قبل أن يمر على الفحص الحتمي والمدقق المستقل. */
data class PackItem(
    val id: String,
    val prompt: String,
    val options: List<String>,
    val correctIndex: Int,
    val explanation: String = "",
    val skill: String = "vocab",
    val difficulty: String = "recall",
    val sourceRef: String = "",
    @Json(name = "boss") val boss: Boolean = false,
    val createdAt: Long = 0L
)

data class UnitPack(
    val unitId: String,
    val stageIndex: Int,
    val version: Int = 1,
    val items: List<PackItem> = emptyList(),
    val updatedAt: Long = 0L
)

/** رد المولّد كما يصل من Gemini (JSON مُهيكل). */
data class GeneratedPackDto(val questions: List<GeneratedQuestionDto> = emptyList())

data class GeneratedQuestionDto(
    val prompt: String = "",
    val options: List<String> = emptyList(),
    val correctIndex: Int = -1,
    val explanation: String = "",
    val skill: String = "",
    val difficulty: String = "",
    val sourceRef: String = "",
    @Json(name = "isBoss") val isBoss: Boolean = false
)

/** رد المدقق المستقل. */
data class VerifyResponseDto(val results: List<VerifyResultDto> = emptyList())

data class VerifyResultDto(
    val id: String = "",
    val chosenIndex: Int = -1,
    val optionVerdicts: List<String> = emptyList(),
    val reason: String = ""
)
