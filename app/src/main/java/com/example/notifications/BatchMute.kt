package com.example.notifications

import android.content.Context

/**
 * كتم إشعارات دفعة معيّنة — محلي بالكامل.
 * الرسايل نفسها بتوصل عادي، اللي بيتوقف هو الإشعار بس.
 */
object BatchMute {
    private const val PREFS = "batch_mute"
    private const val KEY = "muted_batch_ids"

    fun isMuted(context: Context, batchId: String): Boolean {
        if (batchId.isBlank()) return false
        return prefs(context).getStringSet(KEY, emptySet()).orEmpty().contains(batchId)
    }

    fun setMuted(context: Context, batchId: String, muted: Boolean) {
        if (batchId.isBlank()) return
        val current = prefs(context).getStringSet(KEY, emptySet()).orEmpty().toMutableSet()
        if (muted) current.add(batchId) else current.remove(batchId)
        prefs(context).edit().putStringSet(KEY, current).apply()
    }

    fun mutedCount(context: Context): Int =
        prefs(context).getStringSet(KEY, emptySet()).orEmpty().size

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
