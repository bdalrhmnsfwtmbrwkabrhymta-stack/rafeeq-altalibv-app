package com.example.domain.whatsapp

import android.content.Context
import android.content.Intent

internal object StudyPlanShare {
    fun open(context: Context, text: String) {
        val share = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(share, "مشاركة الخطة الدراسية").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        })
    }
}
