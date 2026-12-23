package com.hawas.study.dofaati.data

import android.content.Context
import org.json.JSONObject

/**
 * بيانات وصفية لعناصر المادة (ريكورد/ملف) اللي مش موجودة في الداتابيز المحلية:
 * تاريخ الإضافة (لتجميع الريكوردات بالأسبوع)، تصنيف الملف (ملزم/مراجعات/واجبات/أخرى)،
 * عدّاد التشغيل، وآخر مرة الطالب فتح العنصر (لشارة «جديد»).
 *
 * ليه SharedPreferences مش Room: ترقية نسخة الداتابيز عندنا destructive migration،
 * فإضافة أعمدة كانت هتمسح ريكوردات وملفات المشرف المحلية. الطبقة دي كمان هي نفس
 * المكان اللي هيتبدّل ببيانات السيرفر بكرة من غير ما تتغير الشاشة.
 */
class SubjectContentMetaStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    data class Meta(
        val createdAt: Long = 0L,
        val category: String = CATEGORY_OTHER,
        val playCount: Int = 0,
        val lastSeenAt: Long = 0L
    )

    fun metaFor(itemId: String): Meta {
        val raw = prefs.getString(KEY_PREFIX + itemId, null) ?: return Meta()
        return runCatching {
            val json = JSONObject(raw)
            Meta(
                createdAt = json.optLong("createdAt"),
                category = json.optString("category", CATEGORY_OTHER),
                playCount = json.optInt("playCount"),
                lastSeenAt = json.optLong("lastSeenAt")
            )
        }.getOrDefault(Meta())
    }

    fun metaForAll(itemIds: Collection<String>): Map<String, Meta> =
        itemIds.associateWith { metaFor(it) }

    /** بيسجّل تاريخ الإضافة أول مرة بس — النداء المتكرر مش بيغيّر التاريخ. */
    fun ensureCreated(itemId: String, createdAt: Long = System.currentTimeMillis()) {
        val current = metaFor(itemId)
        if (current.createdAt > 0L) return
        write(itemId, current.copy(createdAt = createdAt))
    }

    fun setCategory(itemId: String, category: String) {
        write(itemId, metaFor(itemId).copy(category = normalizeCategory(category)))
    }

    fun recordPlay(itemId: String) {
        val current = metaFor(itemId)
        write(itemId, current.copy(playCount = current.playCount + 1, lastSeenAt = System.currentTimeMillis()))
    }

    fun markSeen(itemId: String) {
        write(itemId, metaFor(itemId).copy(lastSeenAt = System.currentTimeMillis()))
    }

    fun isNew(itemId: String): Boolean {
        val meta = metaFor(itemId)
        return meta.createdAt > 0L && meta.lastSeenAt < meta.createdAt
    }

    private fun write(itemId: String, meta: Meta) {
        val json = JSONObject()
            .put("createdAt", meta.createdAt)
            .put("category", normalizeCategory(meta.category))
            .put("playCount", meta.playCount)
            .put("lastSeenAt", meta.lastSeenAt)
        prefs.edit().putString(KEY_PREFIX + itemId, json.toString()).apply()
    }

    companion object {
        private const val PREFS_NAME = "dofaati_subject_meta"
        private const val KEY_PREFIX = "item_"

        const val CATEGORY_BUNDLE = "ملزم"
        const val CATEGORY_REVIEWS = "مراجعات"
        const val CATEGORY_HOMEWORK = "واجبات"
        const val CATEGORY_OTHER = "أخرى"

        /** التصنيفات ثابتة (قرار المستخدم ١٢). */
        val CATEGORIES = listOf(CATEGORY_BUNDLE, CATEGORY_REVIEWS, CATEGORY_HOMEWORK, CATEGORY_OTHER)

        fun normalizeCategory(raw: String): String =
            CATEGORIES.firstOrNull { it == raw.trim() } ?: CATEGORY_OTHER
    }
}
