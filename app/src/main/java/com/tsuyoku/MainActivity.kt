package com.tsuyoku

import android.content.Intent
import android.os.Bundle
import kotlinx.coroutines.launch
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import android.provider.Settings
import androidx.compose.runtime.mutableStateOf
import com.tsuyoku.ui.intro.IntroHost
import com.tsuyoku.ui.setup.SetupScreen
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import com.tsuyoku.ui.AppNav
import com.tsuyoku.ui.theme.TsuyokuTheme

class MainActivity : ComponentActivity() {
    companion object {
        /** Route to open on launch, e.g. from the water widget. */
        const val EXTRA_ROUTE = "route"
        /** Opened from a nudge: it wasn't ignored (NEXT2 1). */
        const val EXTRA_NUDGE = "nudge"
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
        if (savedInstanceState == null) requestedRoute.value = routeFrom(intent)
        // The logo intro plays when the app is opened fresh, not after rotation, not when a
        // widget or notification asked for a specific screen, and not with animations off.
        val animationsOff = Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        val playIntro = savedInstanceState == null && requestedRoute.value == null && !animationsOff
        setContent {
            TsuyokuTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    val settings by appContainer.settings.state.collectAsState()
                    IntroHost(play = playIntro) {
                        // First launch (also the first after updating) goes to Setup, then the app.
                        val profile by appContainer.profile.state.collectAsState()
                        val gate = com.tsuyoku.data.AgeGate.next(settings, profile)
                        Crossfade(targetState = gate ?: if (!settings.setupDone) "setup"
                            else if (!settings.accountOfferSeen && appContainer.account.configured) "account" else "app", animationSpec = tween(300), label = "setup") { step ->
                            if (step == "account") {
                                com.tsuyoku.ui.settings.AccountOffer()
                            } else if (step != "app" && step != "setup") {
                                com.tsuyoku.ui.safety.FirstGate(step)
                            } else if (step == "app") {
                                AppNav(requestedRoute = requestedRoute.value, onRouteHandled = { requestedRoute.value = null })
                            } else {
                                SetupScreen(onDone = {})
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // The "next block" shortcut changes through the day.
        runCatching { AppShortcuts.publish(this) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        routeFrom(intent)?.let { requestedRoute.value = it }
    }

    /** NEXT2 1: nothing from outside starts a run or walk; a tapped nudge resets the ignored count. */
    private fun routeFrom(intent: Intent?): String? {
        if (intent?.getBooleanExtra(EXTRA_NUDGE, false) == true) {
            val c = appContainer
            c.appScope.launch { c.settings.update { it.copy(reminders = com.tsuyoku.notify.NudgeLimits.tapped(it.reminders)) } }
        }
        return com.tsuyoku.notify.NoAutoStart.route(intent?.getStringExtra(EXTRA_ROUTE))
    }
}
