package com.example

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableIntStateOf
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.firebase.configureAppCheck
import com.example.ui.JarvisAppShell
import com.example.ui.theme.JarvisHudTheme
import com.example.viewmodel.JarvisViewModel

class MainActivity : ComponentActivity() {

    private val externalVoiceTriggerCounter = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure Firebase App Check with launch intent before any UI or ViewModel init.
        configureAppCheck(this, intent)

        if (intent?.action == ACTION_TRIGGER_VOICE) {
            externalVoiceTriggerCounter.intValue += 1
        }

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )

        setContent {
            JarvisHudTheme {
                val jarvisViewModel: JarvisViewModel = viewModel()
                JarvisAppShell(
                    viewModel = jarvisViewModel,
                    externalVoiceTrigger = externalVoiceTriggerCounter.intValue
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.action == ACTION_TRIGGER_VOICE) {
            externalVoiceTriggerCounter.intValue += 1
        }
    }

    companion object {
        const val ACTION_TRIGGER_VOICE = "com.example.jarvis.ACTION_TRIGGER_VOICE"
    }
}
