package com.example.data.email

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.ClearTokenRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

sealed class GmailAuthResult {
  data class Authorized(
    val accessToken: String,
    val grantedScopes: List<String>,
  ) : GmailAuthResult()

  data class NeedsResolution(
    val pendingIntent: PendingIntent,
  ) : GmailAuthResult()

  data class Error(
    val message: String,
  ) : GmailAuthResult()
}

class GmailAuthManager(private val context: Context) {
  private val appContext = context.applicationContext
  private val authClient by lazy { Identity.getAuthorizationClient(appContext) }

  private val revokeClient = OkHttpClient.Builder()
    .connectTimeout(15, TimeUnit.SECONDS)
    .readTimeout(15, TimeUnit.SECONDS)
    .build()

  suspend fun requestAuthorization(): GmailAuthResult = suspendCancellableCoroutine { cont ->
    val request = AuthorizationRequest.builder()
      .setRequestedScopes(GMAIL_SCOPES.map { Scope(it) })
      .build()

    authClient.authorize(request)
      .addOnSuccessListener { result ->
        if (!cont.isActive) return@addOnSuccessListener
        when {
          result.hasResolution() && result.pendingIntent != null -> {
            cont.resume(GmailAuthResult.NeedsResolution(result.pendingIntent!!))
          }
          !result.accessToken.isNullOrBlank() -> {
            cont.resume(
              GmailAuthResult.Authorized(
                accessToken = result.accessToken!!,
                grantedScopes = result.grantedScopes.orEmpty(),
              )
            )
          }
          else -> {
            cont.resume(
              GmailAuthResult.Error("Gmail authorization did not return an access token. Please try again.")
            )
          }
        }
      }
      .addOnFailureListener { e ->
        if (!cont.isActive) return@addOnFailureListener
        val detail = e.localizedMessage?.takeIf { it.isNotBlank() } ?: "Google authorization failed."
        cont.resume(
          GmailAuthResult.Error(
            "$detail Ensure this Android app's SHA-1 fingerprint and package name are registered in Google Cloud OAuth."
          )
        )
      }
  }

  fun parseResolutionIntent(data: Intent?): GmailAuthResult {
    if (data == null) {
      return GmailAuthResult.Error("Gmail sign-in was cancelled.")
    }
    return runCatching {
      val result = authClient.getAuthorizationResultFromIntent(data)
      val token = result.accessToken
      if (!token.isNullOrBlank()) {
        GmailAuthResult.Authorized(
          accessToken = token,
          grantedScopes = result.grantedScopes.orEmpty(),
        )
      } else {
        GmailAuthResult.Error("No Gmail access token returned. Please approve the requested permissions.")
      }
    }.getOrElse { e ->
      GmailAuthResult.Error(e.localizedMessage ?: "Failed to complete Gmail authorization.")
    }
  }

  suspend fun clearCachedToken(accessToken: String?) {
    if (accessToken.isNullOrBlank()) return
    suspendCancellableCoroutine { cont ->
      runCatching {
        val clearRequest = ClearTokenRequest.builder().setToken(accessToken).build()
        authClient.clearToken(clearRequest)
          .addOnCompleteListener {
            if (cont.isActive) cont.resume(Unit)
          }
      }.onFailure {
        if (cont.isActive) cont.resume(Unit)
      }
    }
  }

  suspend fun revokeTokenBestEffort(accessToken: String?): Boolean = withContext(Dispatchers.IO) {
    if (accessToken.isNullOrBlank()) return@withContext false
    runCatching {
      val body = FormBody.Builder()
        .add("token", accessToken)
        .build()
      val request = Request.Builder()
        .url("https://oauth2.googleapis.com/revoke")
        .post(body)
        .build()
      revokeClient.newCall(request).execute().use { response ->
        response.isSuccessful
      }
    }.getOrDefault(false)
  }

  companion object {
    const val SCOPE_GMAIL_READONLY = "https://www.googleapis.com/auth/gmail.readonly"
    const val SCOPE_GMAIL_COMPOSE = "https://www.googleapis.com/auth/gmail.compose"
    val GMAIL_SCOPES = listOf(SCOPE_GMAIL_READONLY, SCOPE_GMAIL_COMPOSE)
    const val GOOGLE_PERMISSIONS_URL = "https://myaccount.google.com/permissions"
  }
}
