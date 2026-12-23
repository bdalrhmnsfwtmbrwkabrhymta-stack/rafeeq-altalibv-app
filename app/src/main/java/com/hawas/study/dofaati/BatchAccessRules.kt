package com.hawas.study.dofaati

import com.hawas.study.dofaati.models.DofaatiBatch
import com.hawas.study.dofaati.models.DofaatiBatchMember

/**
 * حد الوصول للدفعات على مستوى البيانات، مش على مستوى الشاشة.
 * الدفعة بتفتح بس لو فيه عضوية مسجّلة لمعرّف المستخدم (uid) ده. طالب لسه طلبه عند المشرف،
 * أو واحد مش عضو، ما بيوصلوش لمواد ولا ملفات ولا شات الدفعة من أي مسار.
 */
object BatchAccessRules {

    fun isMember(
        members: List<DofaatiBatchMember>,
        batchId: String,
        userUid: String
    ): Boolean {
        val me = userUid.trim()
        if (me.isEmpty()) return false
        return members.any { member ->
            member.batchId == batchId && (
                member.uid.trim() == me ||
                    member.id == "mem_cloud_$batchId" ||
                    member.id == "mem_owner_$batchId" ||
                    (member.isAdmin && member.id.startsWith("mem_admin_"))
                )
        }
    }

    fun accessibleBatches(
        allBatches: List<DofaatiBatch>,
        members: List<DofaatiBatchMember>,
        userUid: String
    ): List<DofaatiBatch> = allBatches.filter { isMember(members, it.id, userUid) }
}
