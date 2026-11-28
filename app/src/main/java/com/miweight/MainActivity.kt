package com.miweight

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.miweight.ui.MiWeightRoot
import com.miweight.ui.theme.MiWeightTheme

class MainActivity : ComponentActivity() {
    private val repository by lazy { (application as MiWeightApplication).repository }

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
        repository.onAppForeground()
    }

    override fun onStop() {
        repository.onAppBackground()
        super.onStop()
    }
}
