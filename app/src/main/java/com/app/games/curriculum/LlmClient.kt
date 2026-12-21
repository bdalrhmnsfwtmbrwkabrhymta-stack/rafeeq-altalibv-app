package com.app.games.curriculum

import com.example.domain.ai.FirebaseAiLogicClient

/** واجهة صغيرة فوق محرك Gemini المستخدم أصلًا في فهيم، عشان الخدمة تتختبر بمحرك وهمي. */
interface LlmClient {
    suspend fun complete(prompt: String, systemInstruction: String, temperature: Float): Result<String>
}

object FirebaseLlmClient : LlmClient {
    override suspend fun complete(
        prompt: String,
        systemInstruction: String,
        temperature: Float
    ): Result<String> = FirebaseAiLogicClient.generateText(
        prompt = prompt,
        systemInstruction = systemInstruction,
        temperature = temperature,
        responseMimeType = "application/json"
    )
}
