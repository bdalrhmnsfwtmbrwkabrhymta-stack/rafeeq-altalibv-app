package com.hawas.study.dofaati

import com.hawas.study.dofaati.models.DofaatiBatch
import com.hawas.study.dofaati.models.DofaatiBatchMember
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * الدفعة اللي هو مش عضو فيها ما بتوصلش لطبقة البيانات خالص، مش بس مخفية في الشاشة.
 */
class BatchAccessRulesTest {

    private fun batch(id: String, name: String) = DofaatiBatch(
        id = id,
        name = name,
        code = "1234 5678",
        logoColorHex = 0xFF1D4ED8,
        adminName = "مشرف الدفعة",
        studentsCount = 1,
        subjects = emptyList()
    )

    private fun member(batchId: String, name: String, admin: Boolean = false) =
        DofaatiBatchMember(
            id = "m_${batchId}_$name",
            batchId = batchId,
            name = name,
            roleLabel = if (admin) "مشرف الدفعة" else "عضو",
            isAdmin = admin
        )

    @Test
    fun `member sees only the batch he joined`() {
        val all = listOf(batch("b1", "دفعة أولى"), batch("b2", "دفعة تانية"))
        val members = listOf(member("b1", "عبد الرحمن", admin = true))

        val visible = BatchAccessRules.accessibleBatches(all, members, "عبد الرحمن")

        assertEquals(1, visible.size)
        assertEquals("b1", visible.first().id)
    }

    @Test
    fun `a student whose request is still pending sees no batch content`() {
        val all = listOf(batch("b1", "دفعة أولى"))
        // لسه مفيش عضوية — الطلب بس عند المشرف.
        val members = emptyList<DofaatiBatchMember>()

        val visible = BatchAccessRules.accessibleBatches(all, members, "عبد الرحمن")

        assertTrue(visible.isEmpty())
        assertFalse(BatchAccessRules.isMember(members, "b1", "عبد الرحمن"))
    }

    @Test
    fun `another students membership does not open the batch`() {
        val all = listOf(batch("b1", "دفعة أولى"))
        val members = listOf(member("b1", "زميل تاني"))

        val visible = BatchAccessRules.accessibleBatches(all, members, "عبد الرحمن")

        assertTrue(visible.isEmpty())
    }

    @Test
    fun `membership matching ignores surrounding spaces`() {
        val all = listOf(batch("b1", "دفعة أولى"))
        val members = listOf(member("b1", " عبد الرحمن "))

        assertTrue(BatchAccessRules.isMember(members, "b1", "عبد الرحمن"))
        assertEquals(1, BatchAccessRules.accessibleBatches(all, members, "عبد الرحمن").size)
    }

    @Test
    fun `an empty user name never matches a membership`() {
        val all = listOf(batch("b1", "دفعة أولى"))
        val members = listOf(member("b1", ""))

        assertTrue(BatchAccessRules.accessibleBatches(all, members, "  ").isEmpty())
    }
}
