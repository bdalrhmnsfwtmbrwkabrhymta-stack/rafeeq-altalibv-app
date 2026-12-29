package com.example.domain.call

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * «مكالمة جماعية جاية» من إشعار Push.
 *
 * السيرفر بيبعت `call_ring` بحمولة فيها `groupCall:"1"` و`callId` لكل مدعو
 * (من `notify_room_ring`). الإشعار بيفتح التطبيق، والتطبيق لازم يعرف أي قعدة —
 * فبنسجّل الرنة هنا، وشاشة الشات بتقراها وتعرض «انضم / تجاهل».
 *
 * ليه StateFlow مش SharedFlow: لو الإشعار فتح التطبيق من قافل، الشاشة بتتركّب
 * بعد الإشعار بثواني؛ StateFlow بيرجّع آخر قيمة فالرنة مش بتضيع.
 */
object GroupCallBus {

    data class Ring(
        val callId: String,
        val batchId: String,
        val room: String,
        val fromUid: String,
        val fromName: String,
        val members: Int
    )

    private val _ring = MutableStateFlow<Ring?>(null)
    val ring: StateFlow<Ring?> = _ring.asStateFlow()

    fun incoming(ring: Ring) {
        if (ring.callId.isNotBlank()) _ring.value = ring
    }

    /** null = اقفل أي رنة، أو اقفل رنة الـcallId ده بس. */
    fun clear(callId: String? = null) {
        val current = _ring.value ?: return
        if (callId == null || current.callId == callId) _ring.value = null
    }
}
