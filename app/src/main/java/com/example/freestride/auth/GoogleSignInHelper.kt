package com.example.freestride.auth

import android.content.Context
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.example.freestride.BuildConfig
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException

sealed interface GoogleSignInResult {
    data class Success(
        val displayName: String,
        val email: String?
    ) : GoogleSignInResult

    data class NotConfigured(val message: String) : GoogleSignInResult
    data object Cancelled : GoogleSignInResult
    data class Error(val message: String) : GoogleSignInResult
}

object GoogleSignInHelper {
    const val DEFAULT_GOOGLE_WEB_CLIENT_ID = "YOUR_WEB_CLIENT_ID.apps.googleusercontent.com"

    /**
     * OAuth 2.0 Web Client ID from Google Cloud Console.
     * Configured via `local.properties` (`GOOGLE_WEB_CLIENT_ID`) -> `BuildConfig.GOOGLE_WEB_CLIENT_ID`,
     * falling back to [DEFAULT_GOOGLE_WEB_CLIENT_ID].
     */
    val GOOGLE_WEB_CLIENT_ID: String
        get() = BuildConfig.GOOGLE_WEB_CLIENT_ID.ifBlank { DEFAULT_GOOGLE_WEB_CLIENT_ID }

    fun isConfigured(): Boolean = GOOGLE_WEB_CLIENT_ID.isNotBlank()

    suspend fun signInWithGoogle(context: Context): GoogleSignInResult {
        if (!isConfigured()) {
            return GoogleSignInResult.NotConfigured(
                "Google Sign-In needs a Web Client ID in GoogleSignInHelper. You can continue offline anytime."
            )
        }

        val credentialManager = CredentialManager.create(context)
        return try {
            // Explicit button-triggered flow: opens native Android account picker sheet
            val signInWithGoogleOption = GetSignInWithGoogleOption.Builder(GOOGLE_WEB_CLIENT_ID)
                .build()
            val primaryRequest = GetCredentialRequest.Builder()
                .addCredentialOption(signInWithGoogleOption)
                .build()
            val response = try {
                credentialManager.getCredential(request = primaryRequest, context = context)
            } catch (e: NoCredentialException) {
                val fallbackOption = GetGoogleIdOption.Builder()
                    .setFilterByAuthorizedAccounts(false)
                    .setServerClientId(GOOGLE_WEB_CLIENT_ID)
                    .setAutoSelectEnabled(false)
                    .build()
                val fallbackRequest = GetCredentialRequest.Builder()
                    .addCredentialOption(fallbackOption)
                    .build()
                credentialManager.getCredential(request = fallbackRequest, context = context)
            }

            val credential = response.credential
            if (credential is CustomCredential &&
                credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
            ) {
                val googleCredential = GoogleIdTokenCredential.createFrom(credential.data)
                val name = googleCredential.displayName
                    ?.takeIf { it.isNotBlank() }
                    ?: googleCredential.id.substringBefore("@").ifBlank { "Athlete" }
                GoogleSignInResult.Success(
                    displayName = name,
                    email = googleCredential.id.takeIf { it.isNotBlank() }
                )
            } else {
                GoogleSignInResult.Error("Unexpected credential type returned.")
            }
        } catch (_: GetCredentialCancellationException) {
            GoogleSignInResult.Cancelled
        } catch (_: NoCredentialException) {
            GoogleSignInResult.Error("No Google account available on this device. You can continue offline.")
        } catch (e: GoogleIdTokenParsingException) {
            GoogleSignInResult.Error("Could not read Google account details: ${e.localizedMessage ?: "unknown error"}")
        } catch (e: GetCredentialException) {
            GoogleSignInResult.Error(e.localizedMessage ?: "Google Sign-In could not be completed.")
        } catch (e: Exception) {
            GoogleSignInResult.Error(e.localizedMessage ?: "Google Sign-In unavailable.")
        }
    }
}
