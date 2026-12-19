package com.miweight

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.miweight.ui.MiWeightRoot
import com.miweight.ui.theme.MiWeightTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MiWeightTheme {
                MiWeightRoot()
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
