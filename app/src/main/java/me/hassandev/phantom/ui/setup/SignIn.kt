package me.hassandev.phantom.ui.setup

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import me.hassandev.phantom.auth.GoogleAuth
import me.hassandev.phantom.auth.SignInException
import me.hassandev.phantom.auth.SignInStep
import me.hassandev.phantom.container

/** Google sign-in for a screen: call [start]; [busy] and [error] say how it's going. */
class SignIn(private val auth: GoogleAuth, private val scope: CoroutineScope, private val onDone: () -> Unit) {
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    internal lateinit var ask: (IntentSenderRequest) -> Unit

    fun start() = run {
        when (val step = auth.startSignIn()) {
            SignInStep.Done -> finished()
            is SignInStep.AskUser -> ask(IntentSenderRequest.Builder(step.intent.intentSender).build())
        }
    }

    internal fun answered(data: android.content.Intent?) = run {
        // Google's own reader calls this an internal error, which would read as a connection problem.
        if (data == null) throw SignInException("Sign-in was cancelled.")
        auth.finishSignIn(data)
        finished()
    }

    private fun finished() {
        busy = false
        onDone()
    }

    private fun run(block: suspend () -> Unit) {
        busy = true
        error = null
        scope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                busy = false
                error = e.message ?: "Google sign-in failed."
            }
        }
    }
}

@Composable
fun rememberSignIn(onDone: () -> Unit = {}): SignIn {
    val container = LocalContext.current.container
    val scope = rememberCoroutineScope()
    val signIn = remember { SignIn(container.auth, scope, onDone) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { signIn.answered(it.data) }
    signIn.ask = launcher::launch
    return signIn
}
