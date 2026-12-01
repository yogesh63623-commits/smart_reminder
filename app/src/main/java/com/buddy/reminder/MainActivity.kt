package com.buddy.reminder

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.buddy.reminder.ui.JarvisApp
import com.buddy.reminder.ui.theme.JarvisTheme

/**
 * Hosts the Compose UI (Home / Calendar / Settings). All screens live in the `ui` package.
 * The Quick Settings tile and the mic button both start `VoiceInputActivity`; results land in Room
 * and appear here through the database Flow.
 */
class MainActivity : ComponentActivity() {

    /** Bumped on every resume so permission state is re-read after returning from a dialog. */
    private var resumeTick by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)
        val askMicOnOpen = intent?.getBooleanExtra(EXTRA_REQUEST_MIC, false) == true
        setContent {
            JarvisTheme {
                JarvisApp(resumeTick = resumeTick, askMicOnOpen = askMicOnOpen)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        resumeTick++
    }

    companion object {
        /** Set by the Quick Settings tile when RECORD_AUDIO is missing, so the app asks for it on open. */
        const val EXTRA_REQUEST_MIC = "request_mic"
    }
}
