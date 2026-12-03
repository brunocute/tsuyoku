package com.tsuyoku

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import android.provider.Settings
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.tsuyoku.ui.intro.IntroScreen
import androidx.compose.ui.Modifier
import com.tsuyoku.ui.AppNav
import com.tsuyoku.ui.theme.TsuyokuTheme

class MainActivity : ComponentActivity() {
    companion object {
        /** Route to open on launch, e.g. from the water widget. */
        const val EXTRA_ROUTE = "route"
    }

    /** Route requested by the launching intent (widget, notification); consumed by AppNav. */
    private val requestedRoute = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        // The app is always blue, so system bar icons are always light.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) requestedRoute.value = intent?.getStringExtra(EXTRA_ROUTE)
        // The logo intro plays when the app is opened fresh, not after rotation, not when a
        // widget or notification asked for a specific screen, and not with animations off.
        val animationsOff = Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        val playIntro = savedInstanceState == null && requestedRoute.value == null && !animationsOff
        setContent {
            TsuyokuTheme {
                var introShowing by rememberSaveable { mutableStateOf(playIntro) }
                var appShowing by rememberSaveable { mutableStateOf(!playIntro) }
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Box(Modifier.fillMaxSize()) {
                        if (appShowing) {
                            AppNav(requestedRoute = requestedRoute.value, onRouteHandled = { requestedRoute.value = null })
                        }
                        if (introShowing) {
                            IntroScreen(onReveal = { appShowing = true }, onFinished = { introShowing = false })
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra(EXTRA_ROUTE)?.let { requestedRoute.value = it }
    }
}
