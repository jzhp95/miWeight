package com.miweight

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.compose.runtime.mutableStateOf
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.miweight.ui.MiWeightRoot
import com.miweight.ui.theme.MiWeightTheme

private const val TODAY_ACTION = "com.miweight.OPEN_TODAY"

internal fun openToday(context: Context): PendingIntent = PendingIntent.getActivity(
    context, 0, Intent(context, MainActivity::class.java).setAction(TODAY_ACTION)
        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
    PendingIntent.FLAG_IMMUTABLE,
)

class MainActivity : ComponentActivity() {
    private val todayRequested = mutableStateOf(false)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == TODAY_ACTION) todayRequested.value = true
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        todayRequested.value = savedInstanceState == null && intent.action == TODAY_ACTION
        enableEdgeToEdge()
        setContent {
            MiWeightTheme {
                MiWeightRoot(todayRequested.value) { todayRequested.value = false }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        (application as MiWeightApplication).onActivityForeground()
    }

    override fun onStop() {
        (application as MiWeightApplication).onActivityBackground()
        super.onStop()
    }
}
