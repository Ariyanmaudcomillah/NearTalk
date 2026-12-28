package com.example.online

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import com.example.R
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

tailrec fun Context?.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

sealed class OnlineAuthResult {
    data class Success(val user: FirebaseUser) : OnlineAuthResult()
    data class Cancelled(val message: String) : OnlineAuthResult()
    data class Failure(val message: String) : OnlineAuthResult()
}

class OnlineAuthHelper(private val context: Context) {

    private val auth: FirebaseAuth by lazy { FirebaseAuth.getInstance() }
    private val credentialManager: CredentialManager by lazy { CredentialManager.create(context) }

    val currentUser: FirebaseUser?
        get() = auth.currentUser

    private fun webClientId(): String = context.getString(R.string.default_web_client_id)

    suspend fun signInWithGoogleInteractive(activityContext: Context): OnlineAuthResult {
        val activity = activityContext.findActivity()
            ?: return OnlineAuthResult.Failure("Unable to locate Activity for Google Sign-In.")
        val option = GetSignInWithGoogleOption.Builder(webClientId())
            .build()
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(option)
            .build()
        return executeCredentialRequest(activity, request)
    }

    suspend fun trySilentGoogleSignIn(activityContext: Context): OnlineAuthResult? {
        if (auth.currentUser != null) return OnlineAuthResult.Success(auth.currentUser!!)
        val activity = activityContext.findActivity() ?: return null
        val option = GetGoogleIdOption.Builder()
            .setServerClientId(webClientId())
            .setFilterByAuthorizedAccounts(true)
            .setAutoSelectEnabled(false)
            .build()
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(option)
            .build()
        return try {
            val result = executeCredentialRequest(activity, request)
            if (result is OnlineAuthResult.Success) result else null
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun executeCredentialRequest(
        activity: Activity,
        request: GetCredentialRequest,
    ): OnlineAuthResult {
        return try {
            val response = credentialManager.getCredential(
                request = request,
                context = activity,
            )
            val credential = response.credential
            if (credential is CustomCredential &&
                credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
            ) {
                val googleIdTokenCredential = GoogleIdTokenCredential.createFrom(credential.data)
                val firebaseCred = GoogleAuthProvider.getCredential(googleIdTokenCredential.idToken, null)
                val authResult = auth.signInWithCredential(firebaseCred).await()
                val user = authResult.user
                    ?: return OnlineAuthResult.Failure("Google Sign-In completed without a Firebase user.")
                OnlineAuthResult.Success(user)
            } else {
                OnlineAuthResult.Failure("Unsupported credential type returned.")
            }
        } catch (e: GetCredentialCancellationException) {
            Log.w("OnlineAuth", "Google Sign-In cancelled or credential unavailable: ${e.message}")
            OnlineAuthResult.Cancelled("Sign-in was cancelled. Please select a Google account to continue.")
        } catch (e: NoCredentialException) {
            Log.w("OnlineAuth", "No Google credentials available: ${e.message}")
            OnlineAuthResult.Failure("No Google account found on this device.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("OnlineAuth", "Google Sign-In failed", e)
            OnlineAuthResult.Failure(e.message ?: "Google Sign-In failed.")
        }
    }

    suspend fun reauthenticateWithGoogle(activityContext: Context): OnlineAuthResult {
        val user = auth.currentUser ?: return OnlineAuthResult.Failure("Not signed in.")
        val activity = activityContext.findActivity()
            ?: return OnlineAuthResult.Failure("Unable to locate Activity for re-authentication.")
        val option = GetSignInWithGoogleOption.Builder(webClientId()).build()
        val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
        return try {
            val response = credentialManager.getCredential(request = request, context = activity)
            val credential = response.credential
            if (credential is CustomCredential &&
                credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
            ) {
                val idCred = GoogleIdTokenCredential.createFrom(credential.data)
                val firebaseCred = GoogleAuthProvider.getCredential(idCred.idToken, null)
                user.reauthenticate(firebaseCred).await()
                OnlineAuthResult.Success(user)
            } else {
                OnlineAuthResult.Failure("Invalid credential for re-authentication.")
            }
        } catch (e: GetCredentialCancellationException) {
            Log.w("OnlineAuth", "Re-auth cancelled: ${e.message}")
            OnlineAuthResult.Cancelled("Re-authentication cancelled.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            OnlineAuthResult.Failure(e.message ?: "Re-authentication failed.")
        }
    }

    suspend fun signOut() {
        withContext(NonCancellable) {
            auth.signOut()
            runCatching {
                credentialManager.clearCredentialState(ClearCredentialStateRequest())
            }
        }
    }

    suspend fun deleteFirebaseUser(): Result<Unit> = runCatching {
        val user = auth.currentUser ?: error("No active user")
        user.delete().await()
        withContext(NonCancellable) {
            runCatching {
                credentialManager.clearCredentialState(ClearCredentialStateRequest())
            }
        }
    }
}
