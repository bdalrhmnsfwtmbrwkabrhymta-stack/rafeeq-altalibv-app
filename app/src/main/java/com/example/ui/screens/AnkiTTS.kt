package com.example.ui.screens

import android.content.Context
import android.speech.tts.TextToSpeech
import com.example.domain.ai.FahimAudioEngine

object AnkiTTS : TextToSpeech.OnInitListener {
    private var appContext: Context? = null

    fun init(context: Context) {
        appContext = context.applicationContext
        FahimAudioEngine.getShared(context.applicationContext)
    }

    override fun onInit(status: Int) = Unit

    fun speak(text: String) {
        val ctx = appContext ?: return
        FahimAudioEngine.getShared(ctx).speakSingleText(text)
    }

    fun stop() {
        val ctx = appContext ?: return
        FahimAudioEngine.getShared(ctx).stop()
    }
}
