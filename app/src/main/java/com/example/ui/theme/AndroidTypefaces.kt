package com.example.ui.theme

import android.content.Context
import android.graphics.Typeface
import android.util.Log
import androidx.core.content.res.ResourcesCompat

/**
 * Alexandria as an android.graphics.Typeface.
 *
 * Compose text picks the family up from MaterialTheme.typography, but text drawn straight onto a
 * Canvas (the whiteboard, the exported PDFs, the habits grid, the qibla ring) builds its own Paint
 * and therefore never sees the theme - it fell back to the system font. This object hands those
 * painters the same family, initialised once from Application.onCreate().
 */
object AndroidTypefaces {

    @Volatile
    var regular: Typeface = Typeface.SANS_SERIF
        private set

    @Volatile
    var bold: Typeface = Typeface.DEFAULT_BOLD
        private set

    @Volatile
    private var initialized = false

    fun init(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            regular = load(context, com.example.R.font.alexandria_regular, Typeface.SANS_SERIF)
            bold = load(context, com.example.R.font.alexandria_bold, Typeface.DEFAULT_BOLD)
            initialized = true
        }
    }

    private fun load(context: Context, resId: Int, fallback: Typeface): Typeface =
        try {
            ResourcesCompat.getFont(context.applicationContext, resId) ?: fallback
        } catch (t: Throwable) {
            Log.w("AndroidTypefaces", "Could not load Alexandria typeface", t)
            fallback
        }
}
