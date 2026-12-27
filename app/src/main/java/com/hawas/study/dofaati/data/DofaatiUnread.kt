package com.hawas.study.dofaati.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * عدّاد الرسايل اللي لسه مقروتش في الدفعات — مصدر واحد للرقم اللي بيظهر
 * على أيقونة «دفعات» في شريط التنقل السفلي.
 *
 * ليه object وليس حقل في DofaatiViewModel: شريط التنقل بيتعمله render في
 * MainActivity برّه شجرة شاشات الدفعات، ومفيش ViewModel مشترك بينهم.
 * الرقم نفسه بييجي من `/batch` (حقل `unread` لكل دفعة) — نداء واحد، مش نداء لكل دفعة.
 */
object DofaatiUnread {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _byBatch = MutableStateFlow<Map<String, Int>>(emptyMap())

    val byBatch: StateFlow<Map<String, Int>> = _byBatch

    val total: StateFlow<Int> = _byBatch
        .map { it.values.sum() }
        .stateIn(scope, SharingStarted.Eagerly, 0)

    /** بيستبدل الخريطة كلها بعد استرجاع قائمة الدفعات. */
    fun setAll(map: Map<String, Int>) {
        _byBatch.value = map.filterValues { it > 0 }
    }

    /** بعد ما المستخدم يقرا شات دفعة: الرقم اللي رجع من السيرفر هو الحقيقة. */
    fun setOne(batchId: String, unread: Int) {
        if (batchId.isBlank()) return
        val current = _byBatch.value.toMutableMap()
        if (unread > 0) current[batchId] = unread else current.remove(batchId)
        _byBatch.value = current
    }

    fun clear() {
        _byBatch.value = emptyMap()
    }
}
