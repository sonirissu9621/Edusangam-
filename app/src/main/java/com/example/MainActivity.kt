package com.example

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableStateOf
import com.cashfree.pg.api.CFPaymentGatewayService
import com.cashfree.pg.core.api.callback.CFCheckoutResponseCallback
import com.cashfree.pg.core.api.utils.CFErrorResponse
import com.example.payment.CashfreePaymentBridge
import com.example.ui.screens.EduSangamApp
import com.example.ui.screens.PendingNotificationDestination
import com.example.ui.theme.EduSangamTheme

class MainActivity : ComponentActivity(), CFCheckoutResponseCallback {
    private val pendingNotificationDestination = mutableStateOf<PendingNotificationDestination?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        runCatching {
            CFPaymentGatewayService.getInstance().setCheckoutCallback(this)
        }.onFailure { err ->
            Log.w("MainActivity", "Cashfree checkout callback registration skipped", err)
        }
        extractNotificationDeepLink(intent)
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
    }

    /**
     * Cashfree SDK callback after checkout finishes.
     * NEVER unlocks content directly — forwards orderID so the ViewModel requests
     * authoritative server-side verification from the Cloudflare Worker.
     */
    override fun onPaymentVerify(orderID: String) {
        CashfreePaymentBridge.emitPaymentVerify(orderID)
    }

    override fun onPaymentFailure(cfErrorResponse: CFErrorResponse, orderID: String) {
        CashfreePaymentBridge.emitPaymentFailure(
            orderId = orderID,
            message = cfErrorResponse.message ?: "Cashfree payment did not complete.",
            code = cfErrorResponse.code
        )
    }

    private fun extractNotificationDeepLink(intent: Intent?) {
        val destType = intent?.getStringExtra("edusangam_dest_type")?.trim().orEmpty()
        val destId = intent?.getStringExtra("edusangam_dest_id")?.trim().orEmpty()
        if (destType.isNotBlank() && !destType.equals("NONE", ignoreCase = true)) {
            pendingNotificationDestination.value = PendingNotificationDestination(
                destinationType = destType,
                destinationId = destId
            )
            intent?.removeExtra("edusangam_dest_type")
            intent?.removeExtra("edusangam_dest_id")
        }
    }
}
