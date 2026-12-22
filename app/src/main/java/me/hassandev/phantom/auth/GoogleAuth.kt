package me.hassandev.phantom.auth

import android.accounts.Account
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.ClearTokenRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import java.io.IOException
import kotlinx.coroutines.tasks.await
import me.hassandev.phantom.data.SettingsStore
import me.hassandev.phantom.data.sheet.AuthRequiredException
import me.hassandev.phantom.data.sheet.TokenSource

object GoogleScopes {
    const val SHEETS = "https://www.googleapis.com/auth/spreadsheets"
    /** Reads the rendered Shorts. If this can't open files uploaded by phantom's desktop client, use ".../auth/drive.readonly". */
    const val DRIVE = "https://www.googleapis.com/auth/drive.file"

    val all = listOf(SHEETS, DRIVE)
}

sealed interface SignInStep {
    data object Done : SignInStep
    /** Launch [intent] and pass what comes back to [GoogleAuth.finishSignIn]. */
    data class AskUser(val intent: PendingIntent) : SignInStep
}

/** Sign-in failed; [message] can be shown as is. */
class SignInException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Google authorization on the phone, with no client ID and no backend: Google recognises the app by
 * its package name and signing certificate. Play services keeps the grant and hands out a fresh
 * access token whenever one is asked for, so nothing secret is stored here.
 */
class GoogleAuth(private val app: Context, private val settings: SettingsStore) : TokenSource {
    private val client get() = Identity.getAuthorizationClient(app)

    suspend fun startSignIn(): SignInStep {
        val result = try {
            client.authorize(request(account = null, choose = true)).await()
        } catch (e: ApiException) {
            throw signInError(e)
        }
        val consent = result.pendingIntent
        if (result.hasResolution() && consent != null) return SignInStep.AskUser(consent)
        accept(result)
        return SignInStep.Done
    }

    suspend fun finishSignIn(data: Intent?) {
        val result = try {
            client.getAuthorizationResultFromIntent(data)
        } catch (e: ApiException) {
            throw signInError(e)
        }
        accept(result)
    }

    private suspend fun accept(result: AuthorizationResult) {
        if (result.accessToken == null) throw SignInException("Google didn't finish the sign-in. Try again.")
        // Tokens are asked for with every scope, so with one missing each sync would want another sign-in.
        if (GoogleScopes.all.any { it !in result.grantedScopes }) {
            throw SignInException("Phantom needs access to both Google Sheets and Google Drive. Sign in again and tick every box.")
        }
        @Suppress("DEPRECATION") // The only place the result names the account.
        val account = runCatching { result.toGoogleSignInAccount()?.account?.name }.getOrNull()
        settings.update { it.copy(signedIn = true, account = account) }
    }

    override suspend fun token(): String {
        val s = settings.get()
        if (!s.signedIn) throw AuthRequiredException("Sign in with Google first.")
        val result = try {
            client.authorize(request(s.account, choose = false)).await()
        } catch (e: ApiException) {
            if (e.statusCode in temporary) throw IOException("Google Play services is offline", e)
            throw AuthRequiredException(signInError(e).message!!)
        }
        if (result.hasResolution()) throw AuthRequiredException()
        return result.accessToken ?: throw AuthRequiredException()
    }

    override suspend fun invalidate(token: String) {
        runCatching { client.clearToken(ClearTokenRequest.builder().setToken(token).build()).await() }
    }

    /** Drops the token Play services holds. The caller clears the settings and the phone's copy of the sheet. */
    suspend fun signOut() {
        runCatching { invalidate(token()) }
    }

    private fun request(account: String?, choose: Boolean): AuthorizationRequest = AuthorizationRequest.builder()
        .setRequestedScopes(GoogleScopes.all.map(::Scope))
        .apply {
            if (account != null) setAccount(Account(account, "com.google"))
            if (choose) setPrompt(AuthorizationRequest.Prompt.SELECT_ACCOUNT)
        }
        .build()

    private fun signInError(e: ApiException) = SignInException(
        when (e.statusCode) {
            CommonStatusCodes.CANCELED -> "Sign-in was cancelled."
            CommonStatusCodes.DEVELOPER_ERROR -> "Google doesn't recognise this copy of Phantom: its signing key isn't registered."
            in temporary -> "Couldn't reach Google. Check your connection and try again."
            else -> "Google sign-in failed (code ${e.statusCode})."
        },
        e,
    )

    private companion object {
        val temporary = setOf(CommonStatusCodes.NETWORK_ERROR, CommonStatusCodes.TIMEOUT, CommonStatusCodes.INTERNAL_ERROR, CommonStatusCodes.INTERRUPTED)
    }
}
