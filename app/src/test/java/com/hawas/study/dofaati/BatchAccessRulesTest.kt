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

    private fun member(batchId: String, uid: String, name: String = "طالب", admin: Boolean = false) =
        DofaatiBatchMember(
            id = "m_${batchId}_$uid",
            batchId = batchId,
            uid = uid,
            name = name,
            roleLabel = if (admin) "مشرف الدفعة" else "عضو",
            isAdmin = admin
        )

    @Test
    fun `member sees only the batch he joined`() {
        val all = listOf(batch("b1", "دفعة أولى"), batch("b2", "دفعة تانية"))
        val members = listOf(member("b1", uid = "uid_owner_1", name = "عبد الرحمن", admin = true))

        val visible = BatchAccessRules.accessibleBatches(all, members, "uid_owner_1")

        assertEquals(1, visible.size)
        assertEquals("b1", visible.first().id)
    }

    @Test
    fun `a student whose request is still pending sees no batch content`() {
        val all = listOf(batch("b1", "دفعة أولى"))
        // لسه مفيش عضوية — الطلب بس عند المشرف.
        val members = emptyList<DofaatiBatchMember>()

        val visible = BatchAccessRules.accessibleBatches(all, members, "uid_student_1")

        assertTrue(visible.isEmpty())
        assertFalse(BatchAccessRules.isMember(members, "b1", "uid_student_1"))
    }

    @Test
    fun `another students membership with same display name does not open the batch`() {
        val all = listOf(batch("b1", "دفعة أولى"))
        val members = listOf(member("b1", uid = "uid_other_student", name = "عبد الرحمن"))

        val visible = BatchAccessRules.accessibleBatches(all, members, "uid_me")

        assertTrue(visible.isEmpty())
    }

    @Test
    fun `membership matching ignores surrounding spaces on uid`() {
        val all = listOf(batch("b1", "دفعة أولى"))
        val members = listOf(member("b1", uid = " uid_123 ", name = "عبد الرحمن"))

        assertTrue(BatchAccessRules.isMember(members, "b1", "uid_123"))
        assertEquals(1, BatchAccessRules.accessibleBatches(all, members, "uid_123").size)
    }

    @Test
    fun `an empty uid never matches a membership`() {
        val all = listOf(batch("b1", "دفعة أولى"))
        val members = listOf(member("b1", uid = "", name = "عبد الرحمن"))

        assertTrue(BatchAccessRules.accessibleBatches(all, members, "  ").isEmpty())
    }
}
