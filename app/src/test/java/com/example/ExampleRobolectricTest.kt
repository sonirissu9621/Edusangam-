package com.example

import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.test.core.app.ApplicationProvider
import com.example.data.NotificationChannelHelper
import com.example.model.PaymentTransaction
import com.example.model.UserPurchase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `app name matches EduSangam branding`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("EduSangam", appName)
    }

    @Test
    fun `canonical UserPurchase grants access strictly for SUCCESS paymentStatus`() {
        assertTrue(UserPurchase(materialId = "mat_1", paymentStatus = "SUCCESS").isVerifiedPurchase)
        assertFalse(UserPurchase(materialId = "mat_1", paymentStatus = "REVOKED").isVerifiedPurchase)
        assertFalse(UserPurchase(materialId = "mat_1", paymentStatus = "PENDING").isVerifiedPurchase)
        assertFalse(UserPurchase(materialId = "mat_1", paymentStatus = "FAILED").isVerifiedPurchase)
        assertFalse(UserPurchase(materialId = "mat_1", paymentStatus = "").isVerifiedPurchase)
    }

    @Test
    fun `PaymentTransaction state helpers classify SUCCESS PENDING FAILED EXPIRED accurately`() {
        assertTrue(PaymentTransaction(status = "SUCCESS").isSuccessful)
        assertTrue(PaymentTransaction(status = "PENDING").isPendingLike)
        assertTrue(PaymentTransaction(status = "VERIFICATION_SUBMITTED").isPendingLike)
        assertTrue(PaymentTransaction(status = "FAILED").isFailedLike)
        assertTrue(PaymentTransaction(status = "EXPIRED").isFailedLike)
        assertFalse(PaymentTransaction(status = "PENDING").isSuccessful)
        assertFalse(PaymentTransaction(status = "EXPIRED").isSuccessful)
    }

    @Test
    fun `Android 13+ notification channel registers and permission defaults safely without crashing`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        NotificationChannelHelper.ensureChannel(context)
        val mgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        assertNotNull(mgr.getNotificationChannel(NotificationChannelHelper.CHANNEL_ID))

        // On SDK 36 (Android 13+), ungranted POST_NOTIFICATIONS returns false cleanly without throwing
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            assertFalse(NotificationChannelHelper.hasNotificationPermission(context))
        }

        // Token document ID is deterministic and matches Firestore safe ID regex
        val docId = NotificationChannelHelper.tokenDocumentId("sample_fcm_token_abcdefghijklmnopqrstuvwxyz")
        assertTrue(docId.matches(Regex("^[a-zA-Z0-9_-]{4,128}$")))
        assertEquals(docId, NotificationChannelHelper.tokenDocumentId("sample_fcm_token_abcdefghijklmnopqrstuvwxyz"))
    }
}
