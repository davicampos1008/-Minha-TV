package com.example.ui.auth

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.example.R
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/**
 * Unwraps Compose ContextWrappers safely to obtain the Activity needed by CredentialManager.
 */
tailrec fun Context?.findActivity(): Activity? =
    when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }

object GoogleSignInHelper {
    private const val TAG = "GoogleSignInHelper"

    private fun resolveWebClientId(context: Context): String =
        runCatching { context.getString(R.string.default_web_client_id) }.getOrDefault("")

    /**
     * Silent startup auto sign-in using authorized Google accounts (single option per request).
     */
    suspend fun attemptAutoSignIn(context: Context): FirebaseUser? {
        val activity = context.findActivity() ?: return null
        val webClientId = resolveWebClientId(context)
        if (webClientId.isBlank()) return null

        val credentialManager = CredentialManager.create(context)
        val googleIdOption =
            GetGoogleIdOption.Builder()
                .setFilterByAuthorizedAccounts(true)
                .setServerClientId(webClientId)
                .setAutoSelectEnabled(true)
                .build()
        val request = GetCredentialRequest.Builder().addCredentialOption(googleIdOption).build()

        return try {
            val result = credentialManager.getCredential(activity, request)
            val credential = result.credential
            if (credential is CustomCredential &&
                credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
            ) {
                val googleIdToken = GoogleIdTokenCredential.createFrom(credential.data).idToken
                val authResult =
                    Firebase.auth.signInWithCredential(
                        GoogleAuthProvider.getCredential(googleIdToken, null),
                    ).await()
                authResult.user
            } else {
                null
            }
        } catch (_: NoCredentialException) {
            null
        } catch (_: GetCredentialCancellationException) {
            null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.d(TAG, "Silent auto sign-in skipped: ${e.message}")
            null
        }
    }

    /**
     * Interactive "Entrar com Google" sign-in flow using GetSignInWithGoogleOption.
     */
    suspend fun signInWithGoogle(context: Context): Result<FirebaseUser> {
        val activity =
            context.findActivity()
                ?: return Result.failure(IllegalStateException("Não foi possível abrir a janela do Google neste contexto."))
        val webClientId = resolveWebClientId(context)
        if (webClientId.isBlank()) {
            return Result.failure(IllegalStateException("Configuração OAuth do Firebase ausente."))
        }

        val credentialManager = CredentialManager.create(context)
        val signInOption =
            GetSignInWithGoogleOption.Builder(webClientId)
                .build()
        val request = GetCredentialRequest.Builder().addCredentialOption(signInOption).build()

        return try {
            val result = credentialManager.getCredential(activity, request)
            val credential = result.credential
            if (credential is CustomCredential &&
                credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
            ) {
                val googleIdToken = GoogleIdTokenCredential.createFrom(credential.data).idToken
                val authResult =
                    Firebase.auth.signInWithCredential(
                        GoogleAuthProvider.getCredential(googleIdToken, null),
                    ).await()
                val user = authResult.user
                if (user != null) {
                    Result.success(user)
                } else {
                    Result.failure(IllegalStateException("Login Google não retornou conta ativa."))
                }
            } else {
                Result.failure(IllegalStateException("Tipo de credencial inesperado recebido."))
            }
        } catch (e: GetCredentialCancellationException) {
            Result.failure(e)
        } catch (e: GoogleIdTokenParsingException) {
            Log.e(TAG, "Invalid Google ID token", e)
            Result.failure(IllegalStateException("Token Google inválido. Tente novamente."))
        } catch (e: GetCredentialException) {
            Log.e(TAG, "CredentialManager error", e)
            Result.failure(IllegalStateException("Falha ao entrar com Google: ${e.errorMessage ?: e.message}"))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Firebase sign-in failed", e)
            Result.failure(IllegalStateException("Erro ao autenticar com o Firebase: ${e.message}"))
        }
    }

    /**
     * Signs out from Firebase and clears CredentialManager auto-select state safely.
     */
    suspend fun signOutWithCleanup(context: Context) {
        withContext(NonCancellable) {
            runCatching { Firebase.auth.signOut() }
            runCatching {
                CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest())
            }
        }
    }
}
