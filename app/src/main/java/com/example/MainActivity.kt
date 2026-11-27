package com.example

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableStateOf
import com.example.ui.screens.EduSangamApp
import com.example.ui.screens.PendingNotificationDestination
import com.example.ui.theme.EduSangamTheme

class MainActivity : ComponentActivity() {
    private val pendingNotificationDestination = mutableStateOf<PendingNotificationDestination?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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
