package com.shawkikjoha.finora

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.shawkikjoha.finora.ui.FinoraApp
import com.shawkikjoha.finora.ui.theme.FinoraTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            FinoraTheme {
                FinoraApp((application as FinoraApplication).accounts)
            }
        }
    }
}
