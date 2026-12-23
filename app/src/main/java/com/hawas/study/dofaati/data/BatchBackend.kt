package com.hawas.study.dofaati.data

import com.example.BuildConfig

/**
 * مصدر بيانات الدفعات: Firestore (الحالي) أو سيرفر اللابتوب (storage/BATCH-API.md).
 *
 * الاختيار بيتحدد وقت البناء من MUTAALIM_BATCH_BACKEND (أو -PbatchBackend)،
 * والافتراضي firestore — يعني أي بناء من غير المتغير ده سلوكه زي ما هو بالحرف،
 * والرجوع لـFirestore بيبقى بناء واحد بمتغير واحد لو السيرفر عمل مشكلة.
 */
object BatchBackend {
    const val FIRESTORE = "firestore"
    const val SERVER = "server"

    /** القيمة اللي البناء اتبنى بيها. */
    val current: String = normalize(BuildConfig.BATCH_BACKEND)

    val isServer: Boolean get() = current == SERVER

    fun normalize(raw: String?): String =
        if (raw?.trim()?.lowercase() == SERVER) SERVER else FIRESTORE
}
