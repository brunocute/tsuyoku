package com.tsuyoku.account

import android.app.Activity
import android.content.Context
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.AuthCredential
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import com.tsuyoku.BuildConfig
import com.tsuyoku.data.AppJson
import com.tsuyoku.data.JsonStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

/** A way to sign in (item 27). Google only for now; Apple can be added later as another one. */
interface AuthProvider {
    val label: String
    /** Asks the person to pick an account; returns a Firebase credential, or throws. */
    suspend fun credential(activity: Activity): AuthCredential
    suspend fun signOut(context: Context) {}
}

/** Google through Android's Credential Manager (the system account sheet). */
object GoogleAuth : AuthProvider {
    override val label = "Google"
    override suspend fun credential(activity: Activity): AuthCredential {
        val option = GetSignInWithGoogleOption.Builder(BuildConfig.GOOGLEWEBCLIENTID).build()
        val res = CredentialManager.create(activity).getCredential(activity, GetCredentialRequest.Builder().addCredentialOption(option).build())
        val c = res.credential
        require(c is CustomCredential && c.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) { "Google didn't return an account." }
        return GoogleAuthProvider.getCredential(GoogleIdTokenCredential.createFrom(c.data).idToken, null)
    }
    override suspend fun signOut(context: Context) {
        runCatching { CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest()) }
    }
}

/** What to do when the phone and the account both have data on the first sign-in. */
enum class FirstSync { MERGE, KEEP_PHONE, USE_ACCOUNT }

/**
 * Optional sign-in and cloud backup (item 27). The phone stays the main copy: each data file is
 * copied to Firestore under users/{uid}/files after it changes, and the first sign-in on a phone
 * asks before mixing the two. Runs (routes, location) go up only with "Back up routes" on.
 * Never camera frames or video. Without Firebase config (local.properties) it reports
 * [configured] = false and does nothing.
 */
class Account(
    private val context: Context,
    private val scope: CoroutineScope,
    private val stores: List<JsonStore<*>>,
    private val routes: JsonStore<*>,
    private val backupRoutes: () -> Boolean,
) {
    data class State(
        val signedIn: Boolean = false,
        val provider: String? = null,
        val lastBackupMs: Long? = null,
        /** Signed in, but the first-sign-in choice hasn't been made yet: nothing syncs until then. */
        val needsChoice: Boolean = false,
        val busy: Boolean = false,
        val message: String? = null,
    )

    val configured: Boolean = listOf(BuildConfig.FIREBASEAPIKEY, BuildConfig.FIREBASEAPPID, BuildConfig.FIREBASEPROJECTID, BuildConfig.GOOGLEWEBCLIENTID).all { it.isNotBlank() }

    private val app: FirebaseApp? by lazy {
        if (!configured) null else runCatching {
            FirebaseApp.getApps(context).firstOrNull() ?: FirebaseApp.initializeApp(
                context,
                FirebaseOptions.Builder().setApiKey(BuildConfig.FIREBASEAPIKEY).setApplicationId(BuildConfig.FIREBASEAPPID)
                    .setProjectId(BuildConfig.FIREBASEPROJECTID).build(),
            )
        }.getOrNull()
    }
    private val auth: FirebaseAuth? get() = app?.let { FirebaseAuth.getInstance(it) }
    private val db: FirebaseFirestore? get() = app?.let { FirebaseFirestore.getInstance(it) }
    private val prefs = context.getSharedPreferences("account", Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()
    private val uploaded = HashMap<String, Int>()

    private fun refresh() {
        val u = auth?.currentUser
        _state.update {
            it.copy(
                signedIn = u != null,
                provider = if (u != null) "Google" else null,
                needsChoice = u != null && !prefs.getBoolean("chosen_${u.uid}", false),
                lastBackupMs = prefs.getLong("last_backup", 0L).takeIf { t -> t > 0 && u != null },
            )
        }
    }

    /** Starts watching the data for changes to back up. Call once at app start. */
    @OptIn(FlowPreview::class)
    fun start() {
        if (!configured) return
        scope.launch {
            refresh()
            if (_state.value.signedIn && !_state.value.needsChoice) backupNow()
            merge(*(stores + routes).map { it.data.drop(1) }.toTypedArray()).debounce(8_000).collect {
                if (_state.value.signedIn && !_state.value.needsChoice) backupNow()
            }
        }
    }

    private fun files() = auth?.currentUser?.let { u -> db?.collection("users")?.document(u.uid)?.collection("files") }

    /** Signs in, then: an empty account just gets this phone's data; otherwise the person chooses. */
    suspend fun signIn(activity: Activity, provider: AuthProvider = GoogleAuth) {
        val a = auth ?: return
        busy(true)
        try {
            a.signInWithCredential(provider.credential(activity)).await()
            val u = a.currentUser ?: error("Sign-in didn't finish.")
            val cloudEmpty = files()!!.limit(1).get(Source.SERVER).await().isEmpty
            if (cloudEmpty) prefs.edit().putBoolean("chosen_${u.uid}", true).apply()
            refresh()
            if (cloudEmpty) backupNow()
            say(null)
        } catch (e: Exception) {
            refresh()
            say(if (e is androidx.credentials.exceptions.GetCredentialCancellationException) null else "Couldn't sign in: ${e.message ?: "try again when you're online"}")
        } finally { busy(false) }
    }

    /** The first-sign-in choice. Nothing on either side is lost with [FirstSync.MERGE]. */
    suspend fun choose(choice: FirstSync) {
        val u = auth?.currentUser ?: return
        busy(true)
        try {
            if (choice != FirstSync.KEEP_PHONE) {
                for (s in syncedStores()) {
                    val cloud = read(s.name) ?: continue
                    val text = if (choice == FirstSync.USE_ACCOUNT) cloud
                    else AppJson.encodeToString(kotlinx.serialization.json.JsonElement.serializer(),
                        JsonMerge.merge(AppJson.parseToJsonElement(s.exportJson()), AppJson.parseToJsonElement(cloud)))
                    s.importJson(BackupPrivacy.keepLocal(s.name, s.exportJson(), text))
                }
            }
            prefs.edit().putBoolean("chosen_${u.uid}", true).apply()
            refresh()
            uploaded.clear()
            backupNow()
            say(null)
        } catch (e: Exception) {
            say("Couldn't sync: ${e.message ?: "try again when you're online"}")
        } finally { busy(false) }
    }

    private fun syncedStores() = if (backupRoutes()) stores + routes else stores

    private suspend fun read(name: String): String? {
        val f = files() ?: return null
        val meta = f.document(name).get(Source.SERVER).await()
        if (!meta.exists()) return null
        val parts = (meta.getLong("parts") ?: 0L).toInt()
        val sb = StringBuilder()
        for (i in 0 until parts) sb.append(f.document("$name.$i").get(Source.SERVER).await().getString("data") ?: "")
        return sb.toString()
    }

    /** Copies changed files up. Firestore queues it while offline and sends it later. */
    fun backupNow() {
        val f = files() ?: return
        val d = db ?: return
        val batch = d.batch()
        var any = false
        for (s in syncedStores()) {
            val text = BackupPrivacy.strip(s.name, s.exportJson())
            if (uploaded[s.name] == text.hashCode()) continue
            val chunks = text.chunked(CHUNK)
            chunks.forEachIndexed { i, c -> batch.set(f.document("${s.name}.$i"), mapOf("data" to c)) }
            batch.set(f.document(s.name), mapOf("parts" to chunks.size, "updatedMs" to System.currentTimeMillis()))
            uploaded[s.name] = text.hashCode()
            any = true
        }
        if (!any) return
        batch.commit()
            .addOnSuccessListener { prefs.edit().putLong("last_backup", System.currentTimeMillis()).apply(); refresh() }
            .addOnFailureListener { uploaded.clear() }
    }

    /** Turning "Back up routes" off removes the routes from the cloud. */
    fun routesChanged(on: Boolean) {
        if (on) { uploaded.remove(routes.name); backupNow(); return }
        if (files() == null) return
        scope.launch { runCatching { deleteFile(routes.name) } }
        uploaded.remove(routes.name)
    }

    private suspend fun deleteFile(name: String) {
        val f = files() ?: return
        val parts = (f.document(name).get().await().getLong("parts") ?: 0L).toInt()
        val b = db!!.batch()
        (0 until parts).forEach { b.delete(f.document("$name.$it")) }
        b.delete(f.document(name))
        b.commit().await()
    }

    /** Signs out. The phone keeps all its data. */
    suspend fun signOut() {
        auth?.signOut()
        GoogleAuth.signOut(context)
        uploaded.clear()
        refresh()
        say(null)
    }

    /**
     * Deletes the cloud copy and the account. [keepPhoneCopy] false also clears this phone's
     * data (setup then opens again). Google may ask to sign in again first if it's been a while.
     */
    suspend fun deleteAccount(keepPhoneCopy: Boolean): Boolean {
        val u = auth?.currentUser ?: return false
        busy(true)
        return try {
            val f = files()!!
            val docs = f.get(Source.SERVER).await().documents
            docs.chunked(400).forEach { chunk -> db!!.batch().apply { chunk.forEach { delete(it.reference) } }.commit().await() }
            u.delete().await()
            prefs.edit().remove("chosen_${u.uid}").remove("last_backup").apply()
            GoogleAuth.signOut(context)
            if (!keepPhoneCopy) (stores + routes).forEach { it.reset() }
            uploaded.clear()
            refresh()
            say("Account deleted.")
            true
        } catch (e: com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException) {
            say("For safety, sign out, sign in again, then delete.")
            false
        } catch (e: Exception) {
            say("Couldn't delete: ${e.message ?: "try again when you're online"}")
            false
        } finally { busy(false) }
    }

    private fun busy(b: Boolean) = _state.update { it.copy(busy = b) }
    private fun say(m: String?) = _state.update { it.copy(message = m) }

    companion object {
        /** Characters per Firestore document (well under its 1 MB limit). */
        const val CHUNK = 300_000
    }
}
