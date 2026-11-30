package com.example

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableStateOf
import com.example.payment.CashfreePaymentBridge
import com.example.payment.CashfreePaymentManager
import com.example.ui.screens.EduSangamApp
import com.example.ui.screens.PendingNotificationDestination
import com.example.ui.theme.EduSangamTheme

class MainActivity : ComponentActivity() {
    private val pendingNotificationDestination = mutableStateOf<PendingNotificationDestination?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        extractNotificationDeepLink(intent)
        extractPaymentReturnDeepLink(intent)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        )
        setContent {
            EduSangamTheme {
                EduSangamApp(
                    pendingNotificationDestination = pendingNotificationDestination.value,
                    onConsumeNotificationDestination = { pendingNotificationDestination.value = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractNotificationDeepLink(intent)
        extractPaymentReturnDeepLink(intent)
    }

    /**
     * Handles `edusangam://payment-return?order_id=<TXN_ID>` deep links returned after
     * Cashfree Hosted Web Checkout finishes in the browser.
     *
     * SECURITY RULE:
     * NEVER treats the return deep link or any query parameter as proof of payment.
     * It ONLY forwards the validated orderId so the ViewModel triggers authoritative
     * server-side verification via Cloudflare Worker `POST /api/payments/verify-order`.
     */
    private fun extractPaymentReturnDeepLink(intent: Intent?) {
        val data = intent?.data ?: return
        if (!data.scheme.equals("edusangam", ignoreCase = true)) return
        if (!data.host.equals("payment-return", ignoreCase = true)) return
        val orderId = (data.getQueryParameter("order_id")
            ?: data.getQueryParameter("orderId"))
            ?.trim()
            .orEmpty()
        if (CashfreePaymentManager.isValidReturnOrderId(orderId)) {
            CashfreePaymentBridge.emitPaymentVerify(orderId)
        }
        intent.data = null
    }

    private fun extractNotificationDeepLink(intent: Intent?) {
        val destType = (intent?.getStringExtra("edusangam_dest_type")
            ?: intent?.getStringExtra("destinationType"))
            ?.trim()
            .orEmpty()
        val destId = (intent?.getStringExtra("edusangam_dest_id")
            ?: intent?.getStringExtra("destinationId"))
            ?.trim()
            .orEmpty()
        if (destType.isNotBlank() && !destType.equals("NONE", ignoreCase = true)) {
            pendingNotificationDestination.value = PendingNotificationDestination(
                destinationType = destType,
                destinationId = destId
            )
            intent?.removeExtra("edusangam_dest_type")
            intent?.removeExtra("edusangam_dest_id")
            intent?.removeExtra("destinationType")
            intent?.removeExtra("destinationId")
        }
    }
}
