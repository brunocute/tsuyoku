package com.tsuyoku.ui.settings

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.tsuyoku.account.FirstSync
import com.tsuyoku.appContainer
import com.tsuyoku.ui.components.PrimaryButton
import com.tsuyoku.ui.components.SecondaryButton
import com.tsuyoku.ui.theme.TsuyokuColors
import kotlinx.coroutines.launch

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private const val WHAT_IS_STORED =
    "Backs up your workouts, water, goals, timetable, badges and settings to your private space in Google's Firebase. " +
        "Runs and their routes stay on this phone unless you turn on \"Back up routes\". Camera frames and video are never uploaded."

private const val TEEN_NOTE = "You're under 18: ask a parent or guardian before signing in, since your progress will be stored online."

/**
 * Settings > Account (item 27): optional. Signed out: what it does and "Continue with Google".
 * Signed in: last backup, "Back up routes", Sign out and Delete account.
 */
@Composable
fun AccountSection() {
    val context = LocalContext.current
    val c = context.appContainer
    val account = c.account
    val scope = rememberCoroutineScope()
    val st by account.state.collectAsState()
    val settings by c.settings.state.collectAsState()
    val profile by c.profile.state.collectAsState()
    var confirmDelete by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!account.configured) {
            Text("Sign-in isn't set up in this build yet. Everything works without it.", style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Muted)
            return@Column
        }
        if (!st.signedIn) {
            Text("Back up your progress. Everything works without it.", style = MaterialTheme.typography.bodyMedium, color = TsuyokuColors.White)
            Text(WHAT_IS_STORED, style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Muted)
            if (profile.isMinor()) Text(TEEN_NOTE, style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Muted)
            PrimaryButton(if (st.busy) "Signing in…" else "Continue with Google", enabled = !st.busy, onClick = {
                context.findActivity()?.let { a -> scope.launch { account.signIn(a) } }
            }, height = 48.dp)
        } else {
            Text("Signed in with Google", style = MaterialTheme.typography.bodyMedium, color = TsuyokuColors.White)
            if (st.needsChoice) FirstSyncChoice()
            else Text(
                st.lastBackupMs?.let { "Backed up " + DateUtils.getRelativeTimeSpanString(it, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS) } ?: "Waiting to back up (needs internet).",
                style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Muted,
            )
            SwitchRow("Back up routes", "Also back up walks and runs, with their maps and location. Off: they stay on this phone.", settings.backupRoutes) { on ->
                scope.launch { c.settings.setBackupRoutes(on); account.routesChanged(on) }
            }
            if (!confirmDelete) {
                SecondaryButton("Sign out", onClick = { scope.launch { account.signOut() } }, height = 44.dp)
                SecondaryButton("Delete account", onClick = { confirmDelete = true }, height = 44.dp)
            } else {
                Text("Delete your account and its backup? This can't be undone. Keep a copy of your data on this phone?", style = MaterialTheme.typography.bodyMedium, color = TsuyokuColors.White)
                PrimaryButton("Delete, keep this phone's data", enabled = !st.busy, onClick = { scope.launch { account.deleteAccount(true); confirmDelete = false } }, height = 44.dp)
                SecondaryButton("Delete everything, here too", enabled = !st.busy, onClick = { scope.launch { account.deleteAccount(false); confirmDelete = false } }, height = 44.dp)
                SecondaryButton("Cancel", onClick = { confirmDelete = false }, height = 44.dp)
            }
        }
        st.message?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Muted) }
    }
}

/** First sign-in with data on both sides: never overwrite silently, ask. */
@Composable
private fun FirstSyncChoice() {
    val account = LocalContext.current.appContainer.account
    val scope = rememberCoroutineScope()
    val st by account.state.collectAsState()
    Text("This account already has a backup. What should happen to it and this phone's data?", style = MaterialTheme.typography.bodyMedium, color = TsuyokuColors.White)
    PrimaryButton("Combine both (recommended)", enabled = !st.busy, onClick = { scope.launch { account.choose(FirstSync.MERGE) } }, height = 44.dp)
    SecondaryButton("Keep this phone's data", enabled = !st.busy, onClick = { scope.launch { account.choose(FirstSync.KEEP_PHONE) } }, height = 44.dp)
    SecondaryButton("Use the account's data", enabled = !st.busy, onClick = { scope.launch { account.choose(FirstSync.USE_ACCOUNT) } }, height = 44.dp)
}

/** Shown once after setup (item 27), with an equally clear Skip. Never for under-13s (they can't get past the age gate). */
@Composable
fun AccountOffer() {
    val context = LocalContext.current
    val c = context.appContainer
    val account = c.account
    val scope = rememberCoroutineScope()
    val st by account.state.collectAsState()
    val profile by c.profile.state.collectAsState()
    // Done once signed in and any first-sign-in choice is made.
    LaunchedEffect(st.signedIn, st.needsChoice) { if (st.signedIn && !st.needsChoice) c.settings.dismissAccountOffer() }
    Column(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, androidx.compose.ui.Alignment.CenterVertically),
    ) {
        Text("Back up your progress?", style = MaterialTheme.typography.headlineMedium, color = TsuyokuColors.White)
        Text("Optional. Everything works without an account, and you can do this later in Settings.", style = MaterialTheme.typography.bodyMedium, color = TsuyokuColors.White)
        Text(WHAT_IS_STORED, style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Muted)
        if (profile.isMinor()) Text(TEEN_NOTE, style = MaterialTheme.typography.bodyMedium, color = TsuyokuColors.White)
        if (st.signedIn && st.needsChoice) FirstSyncChoice()
        else {
            PrimaryButton(if (st.busy) "Signing in…" else "Continue with Google", enabled = !st.busy, onClick = {
                context.findActivity()?.let { a -> scope.launch { account.signIn(a) } }
            })
            SecondaryButton("Skip", onClick = { scope.launch { c.settings.dismissAccountOffer() } })
        }
        st.message?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Muted) }
    }
}
