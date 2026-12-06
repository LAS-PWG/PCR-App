package com.example.data.auth

import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope

sealed class GoogleAuthOutcome {
    data class Authorized(val accessToken: String) : GoogleAuthOutcome()
    data class NeedsConsent(val pendingIntent: PendingIntent) : GoogleAuthOutcome()
    data class Error(val message: String) : GoogleAuthOutcome()
}

object GoogleAuthHelper {

    val REQUIRED_SCOPES: List<Scope> = listOf(
        Scope("https://www.googleapis.com/auth/spreadsheets"),
        Scope("https://www.googleapis.com/auth/drive"),
        Scope("https://www.googleapis.com/auth/userinfo.email"),
        Scope("https://www.googleapis.com/auth/userinfo.profile")
    )

    fun requestWorkspaceAuthorization(
        activity: Activity,
        onResult: (GoogleAuthOutcome) -> Unit
    ) {
        val request = AuthorizationRequest.builder()
            .setRequestedScopes(REQUIRED_SCOPES)
            .build()

        Identity.getAuthorizationClient(activity)
            .authorize(request)
            .addOnSuccessListener { result ->
                if (result.hasResolution()) {
                    val intent = result.pendingIntent
                    if (intent != null) {
                        onResult(GoogleAuthOutcome.NeedsConsent(intent))
                    } else {
                        onResult(GoogleAuthOutcome.Error("Google authorization prompt could not be launched."))
                    }
                } else {
                    val token = result.accessToken
                    if (!token.isNullOrBlank()) {
                        onResult(GoogleAuthOutcome.Authorized(token))
                    } else {
                        onResult(GoogleAuthOutcome.Error("No OAuth access token returned by Google Play Services."))
                    }
                }
            }
            .addOnFailureListener { ex ->
                val detail = if (ex is ApiException) {
                    "Google Play Services OAuth error (${ex.statusCode}). Make sure a Google account is signed in on this device, or use Manual OAuth Token in Sync Settings."
                } else {
                    ex.localizedMessage ?: "Google authorization failed."
                }
                onResult(GoogleAuthOutcome.Error(detail))
            }
    }

    fun trySilentWorkspaceAuthorization(
        activity: Activity,
        onAuthorized: (String) -> Unit
    ) {
        val request = AuthorizationRequest.builder()
            .setRequestedScopes(REQUIRED_SCOPES)
            .build()

        Identity.getAuthorizationClient(activity)
            .authorize(request)
            .addOnSuccessListener { result ->
                if (!result.hasResolution()) {
                    val token = result.accessToken
                    if (!token.isNullOrBlank()) {
                        onAuthorized(token)
                    }
                }
            }
    }

    fun parseAuthorizationIntent(context: Context, data: Intent?): GoogleAuthOutcome {
        return try {
            val result = Identity.getAuthorizationClient(context)
                .getAuthorizationResultFromIntent(data)
            val token = result.accessToken
            if (!token.isNullOrBlank()) {
                GoogleAuthOutcome.Authorized(token)
            } else {
                GoogleAuthOutcome.Error("Authorization completed without an access token.")
            }
        } catch (e: ApiException) {
            GoogleAuthOutcome.Error("Google authorization declined or failed (code ${e.statusCode}).")
        } catch (e: Exception) {
            GoogleAuthOutcome.Error(e.localizedMessage ?: "Could not process Google authorization result.")
        }
    }
}
