package com.example.domain.server

/**
 * تباعد المحاولات للـpolling: ١ث، ٢ث، ٤ث، ٨ث… بحد أقصى ٦٠ ثانية.
 *
 * السبب مقيس من لوج السيرفر (٢٩ ديسمبر، ٤:٣٠–٥:٣٣): التطبيق كان بيعيد كل ٣
 * ثواني على ٥ دفعات، وكل طلب مكرر مرتين في نفس المللي ثانية → ٢١٥ طلب في
 * الدقيقة على سيرفر i3 قديم، فيتخنق ويرد ٥٠٢، والتطبيق يعيد تاني: حلقة.
 * التباعد بيقطع الحلقة من غير ما نسيب الشاشة من غير تحديث للأبد.
 */
class PollBackoff(
    private val initialMs: Long = 1_000L,
    private val maxMs: Long = 60_000L
) {
    private var currentMs = 0L

    /** المدة اللي المفروض نستناها قبل المحاولة الجاية (وبيضاعف نفسه كل مرة). */
    fun next(): Long {
        currentMs = if (currentMs <= 0L) initialMs else (currentMs * 2).coerceAtMost(maxMs)
        return currentMs
    }

    /** بعد نجاح: نرجع لأول مدة. */
    fun reset() {
        currentMs = 0L
    }
}

/**
 * ٤٠١ = الجلسة نفسها مرفوضة (مش صلاحية الدفعة).
 *
 * `ServerStorageClient` بيحاول مرة واحدة يعيد بناء الجلسة بتوكن Firebase متجدد
 * بالإجبار. لو لسه ٤٠١ واصل للـpolling يبقى المحاولة الواحدة فشلت، ومفيش فايدة
 * من إعادة المحاولة كل ٣ ثواني — بنوقف الدفعة وبنبلّغ زي ٤٠٣.
 */
fun Throwable.isSessionRejected(): Boolean =
    (this as? ServerStorageException)?.code == 401
