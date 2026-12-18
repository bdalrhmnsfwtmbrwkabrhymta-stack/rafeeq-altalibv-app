package com.hawas.study.dofaati

import com.hawas.study.dofaati.data.CloudErrorMessages
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * أي خطأ من السيرفر لازم يوصل للمستخدم عربي ومفهوم، مهما كان نصه الأصلي إنجليزي.
 */
class CloudErrorMessagesTest {

    @Test
    fun permissionDeniedWhileSignedOutAsksToSignIn() {
        val raw = "PERMISSION_DENIED: Missing or insufficient permissions."
        assertEquals(CloudErrorMessages.NOT_SIGNED_IN, CloudErrorMessages.fromRaw(raw, signedIn = false))
    }

    @Test
    fun permissionDeniedWhileSignedInIsNotAllowed() {
        val raw = "PERMISSION_DENIED: Missing or insufficient permissions."
        assertEquals(CloudErrorMessages.NOT_ALLOWED, CloudErrorMessages.fromRaw(raw, signedIn = true))
    }

    @Test
    fun networkErrorsSayOffline() {
        assertEquals(CloudErrorMessages.OFFLINE, CloudErrorMessages.fromRaw("UNAVAILABLE: Unable to resolve host", true))
        assertEquals(CloudErrorMessages.OFFLINE, CloudErrorMessages.fromRaw("DEADLINE_EXCEEDED", true))
    }

    @Test
    fun unknownErrorsNeverLeakTheRawEnglish() {
        val raw = "INTERNAL: something exploded"
        val message = CloudErrorMessages.fromRaw(raw, true)
        assertEquals(CloudErrorMessages.UNKNOWN, message)
        assertFalse(message.contains("INTERNAL"))
    }

    @Test
    fun everyMessageIsArabicOnly() {
        val all = listOf(
            CloudErrorMessages.NOT_SIGNED_IN,
            CloudErrorMessages.NOT_ALLOWED,
            CloudErrorMessages.OFFLINE,
            CloudErrorMessages.NOT_FOUND,
            CloudErrorMessages.ALREADY_EXISTS,
            CloudErrorMessages.UNKNOWN
        )
        all.forEach { message ->
            // «Google» مسموح لأنه اسم حساب المستخدم، أي حاجة تانية إنجليزي ممنوعة.
            val withoutBrand = message.replace("Google", "")
            assertTrue(message, withoutBrand.none { it in 'a'..'z' || it in 'A'..'Z' })
        }
    }

    @Test
    fun permissionDetectionIgnoresCase() {
        assertTrue(CloudErrorMessages.isPermissionDenied("permission_denied: nope"))
        assertTrue(CloudErrorMessages.isPermissionDenied("Missing or insufficient permissions"))
        assertFalse(CloudErrorMessages.isPermissionDenied("UNAVAILABLE"))
    }
}
