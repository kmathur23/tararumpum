package com.tararumpum.mobile.auth

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Base64
import androidx.activity.ComponentActivity
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.fragment.app.FragmentActivity
import com.facebook.AccessToken
import com.facebook.CallbackManager
import com.facebook.FacebookCallback
import com.facebook.FacebookException
import com.facebook.GraphRequest
import com.facebook.login.LoginManager
import com.facebook.login.LoginResult
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import com.tararumpum.mobile.BuildConfig
import java.util.UUID
import kotlin.coroutines.resume
import net.openid.appauth.AuthorizationException
import net.openid.appauth.AuthorizationRequest
import net.openid.appauth.AuthorizationResponse
import net.openid.appauth.AuthorizationService
import net.openid.appauth.AuthorizationServiceConfiguration
import net.openid.appauth.ResponseTypeValues
import kotlinx.coroutines.suspendCancellableCoroutine
import org.json.JSONObject

data class ProviderIdentity(
    val provider: String,
    val fullName: String,
    val email: String,
)

sealed class ProviderAuthResult {
    data class Success(val identity: ProviderIdentity) : ProviderAuthResult()
    data class Failure(val message: String) : ProviderAuthResult()
    data object Cancelled : ProviderAuthResult()
}

class ProviderAuthManager(private val context: Context) {
    private val appContext = context.applicationContext
    private val credentialManager by lazy { CredentialManager.create(appContext) }
    private val facebookCallbackManager: CallbackManager = CallbackManager.Factory.create()
    private var microsoftAuthService: AuthorizationService? = null
    private var microsoftResultHandler: ((ProviderAuthResult) -> Unit)? = null

    private companion object {
        const val MICROSOFT_AUTH_REQUEST_CODE = 8107
    }

    fun isConfigured(provider: String): Boolean = when (provider.lowercase()) {
        "google", "gmail" -> BuildConfig.GOOGLE_WEB_CLIENT_ID.isNotBlank()
        "outlook", "microsoft" -> BuildConfig.MICROSOFT_CLIENT_ID.isNotBlank() && BuildConfig.MICROSOFT_REDIRECT_URI.isNotBlank()
        "facebook" -> BuildConfig.FACEBOOK_APP_ID.isNotBlank()
        else -> false
    }

    fun configurationHint(provider: String): String = when (provider.lowercase()) {
        "google", "gmail" -> "Add GOOGLE_WEB_CLIENT_ID to Gradle properties."
        "outlook", "microsoft" -> "Add MICROSOFT_CLIENT_ID and MICROSOFT_REDIRECT_URI to Gradle properties."
        "facebook" -> "Add FACEBOOK_APP_ID and FACEBOOK_CLIENT_TOKEN to Gradle properties."
        else -> "Provider is not configured."
    }

    suspend fun signIn(provider: String, activity: ComponentActivity): ProviderAuthResult {
        return when (provider.lowercase()) {
            "google", "gmail" -> signInWithGoogle(activity)
            "outlook", "microsoft" -> signInWithMicrosoft(activity)
            "facebook" -> {
                val host = activity as? FragmentActivity
                    ?: return ProviderAuthResult.Failure("Facebook sign-in requires a FragmentActivity host.")
                signInWithFacebook(host)
            }

            else -> ProviderAuthResult.Failure("Unsupported sign-in provider.")
        }
    }

    fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?): Boolean {
        if (requestCode == MICROSOFT_AUTH_REQUEST_CODE) {
            handleMicrosoftActivityResult(resultCode, data)
            return true
        }
        return facebookCallbackManager.onActivityResult(requestCode, resultCode, data)
    }

    private suspend fun signInWithGoogle(activity: ComponentActivity): ProviderAuthResult {
        if (!isConfigured("google")) {
            return ProviderAuthResult.Failure(configurationHint("google"))
        }
        return try {
            val googleIdOption = GetGoogleIdOption.Builder()
                .setServerClientId(BuildConfig.GOOGLE_WEB_CLIENT_ID)
                .setFilterByAuthorizedAccounts(false)
                .setAutoSelectEnabled(false)
                .setNonce(UUID.randomUUID().toString())
                .build()
            val request = GetCredentialRequest.Builder()
                .addCredentialOption(googleIdOption)
                .build()
            val result = credentialManager.getCredential(
                context = activity,
                request = request,
            )
            val credential = result.credential
            val googleCredential = GoogleIdTokenCredential.createFrom(credential.data)
            val email = googleCredential.id?.trim().orEmpty()
            if (email.isBlank()) {
                ProviderAuthResult.Failure("Google account did not return an email.")
            } else {
                ProviderAuthResult.Success(
                    ProviderIdentity(
                        provider = "google",
                        fullName = googleCredential.displayName?.trim().orEmpty().ifBlank { email.substringBefore("@") },
                        email = email,
                    ),
                )
            }
        } catch (_: GetCredentialCancellationException) {
            ProviderAuthResult.Cancelled
        } catch (_: GoogleIdTokenParsingException) {
            ProviderAuthResult.Failure("Unable to read the Google sign-in response.")
        } catch (_: GetCredentialException) {
            ProviderAuthResult.Failure("Google sign-in failed on this device.")
        } catch (_: Throwable) {
            ProviderAuthResult.Failure("Google sign-in could not be completed.")
        }
    }

    private suspend fun signInWithMicrosoft(activity: ComponentActivity): ProviderAuthResult {
        if (!isConfigured("outlook")) {
            return ProviderAuthResult.Failure(configurationHint("outlook"))
        }
        return suspendCancellableCoroutine { continuation ->
            if (microsoftResultHandler != null) {
                continuation.resume(ProviderAuthResult.Failure("Another Outlook sign-in is already running."))
                return@suspendCancellableCoroutine
            }
            val serviceConfig = AuthorizationServiceConfiguration(
                Uri.parse("${BuildConfig.MICROSOFT_AUTHORITY.trimEnd('/')}/oauth2/v2.0/authorize"),
                Uri.parse("${BuildConfig.MICROSOFT_AUTHORITY.trimEnd('/')}/oauth2/v2.0/token"),
            )
            val request = AuthorizationRequest.Builder(
                serviceConfig,
                BuildConfig.MICROSOFT_CLIENT_ID,
                ResponseTypeValues.CODE,
                Uri.parse(BuildConfig.MICROSOFT_REDIRECT_URI),
            ).setScope("openid profile email offline_access User.Read")
                .setPrompt("select_account")
                .build()
            val authService = AuthorizationService(activity)
            microsoftAuthService = authService
            microsoftResultHandler = { result ->
                if (continuation.isActive) {
                    continuation.resume(result)
                }
                clearMicrosoftPending()
            }
            activity.startActivityForResult(
                authService.getAuthorizationRequestIntent(request),
                MICROSOFT_AUTH_REQUEST_CODE,
            )
            continuation.invokeOnCancellation { clearMicrosoftPending() }
        }
    }

    private suspend fun signInWithFacebook(activity: FragmentActivity): ProviderAuthResult {
        if (!isConfigured("facebook")) {
            return ProviderAuthResult.Failure(configurationHint("facebook"))
        }
        return suspendCancellableCoroutine { continuation ->
            val loginManager = LoginManager.getInstance()
            loginManager.registerCallback(
                facebookCallbackManager,
                object : FacebookCallback<LoginResult> {
                    override fun onCancel() {
                        if (continuation.isActive) continuation.resume(ProviderAuthResult.Cancelled)
                    }

                    override fun onError(error: FacebookException) {
                        if (continuation.isActive) {
                            continuation.resume(ProviderAuthResult.Failure(error.localizedMessage ?: "Facebook sign-in failed."))
                        }
                    }

                    override fun onSuccess(result: LoginResult) {
                        fetchFacebookProfile(result.accessToken) { authResult ->
                            if (continuation.isActive) continuation.resume(authResult)
                        }
                    }
                },
            )
            loginManager.logInWithReadPermissions(activity, listOf("public_profile", "email"))
        }
    }

    private fun fetchFacebookProfile(
        accessToken: AccessToken,
        onComplete: (ProviderAuthResult) -> Unit,
    ) {
        val request = GraphRequest.newMeRequest(accessToken) { obj, _ ->
            val email = obj?.optString("email").orEmpty().trim()
            val name = obj?.optString("name").orEmpty().trim()
            if (email.isBlank()) {
                onComplete(ProviderAuthResult.Failure("Facebook did not return an email."))
            } else {
                onComplete(
                    ProviderAuthResult.Success(
                        ProviderIdentity(
                            provider = "facebook",
                            fullName = name.ifBlank { email.substringBefore("@") },
                            email = email,
                        ),
                    ),
                )
            }
        }
        request.parameters = android.os.Bundle().apply {
            putString("fields", "id,name,email")
        }
        request.executeAsync()
    }

    private fun handleMicrosoftActivityResult(resultCode: Int, data: Intent?) {
        val complete = microsoftResultHandler ?: return
        if (resultCode == Activity.RESULT_CANCELED && data == null) {
            complete(ProviderAuthResult.Cancelled)
            return
        }
        val response = AuthorizationResponse.fromIntent(data ?: Intent())
        val authError = AuthorizationException.fromIntent(data ?: Intent())
        if (response == null) {
            complete(
                if (authError != null) {
                    ProviderAuthResult.Failure(authError.errorDescription ?: "Outlook sign-in failed.")
                } else {
                    ProviderAuthResult.Cancelled
                },
            )
            return
        }
        val authService = microsoftAuthService ?: AuthorizationService(appContext)
        authService.performTokenRequest(response.createTokenExchangeRequest()) { tokenResponse, tokenException ->
            if (tokenException != null) {
                complete(ProviderAuthResult.Failure(tokenException.errorDescription ?: "Outlook token exchange failed."))
                return@performTokenRequest
            }
            val claims = decodeJwtClaims(tokenResponse?.idToken)
            val email = claims?.optString("preferred_username")
                .orEmpty()
                .ifBlank { claims?.optString("email").orEmpty() }
                .ifBlank { claims?.optString("upn").orEmpty() }
                .trim()
            val name = claims?.optString("name").orEmpty().trim()
            if (email.isBlank()) {
                complete(ProviderAuthResult.Failure("Outlook did not return an email address."))
            } else {
                complete(
                    ProviderAuthResult.Success(
                        ProviderIdentity(
                            provider = "outlook",
                            fullName = name.ifBlank { email.substringBefore("@") },
                            email = email,
                        ),
                    ),
                )
            }
        }
    }

    private fun decodeJwtClaims(idToken: String?): JSONObject? {
        val payload = idToken?.split(".")?.getOrNull(1) ?: return null
        return runCatching {
            val normalized = payload
                .replace('-', '+')
                .replace('_', '/')
                .padEnd(((payload.length + 3) / 4) * 4, '=')
            JSONObject(String(Base64.decode(normalized, Base64.DEFAULT)))
        }.getOrNull()
    }

    private fun clearMicrosoftPending() {
        microsoftAuthService?.dispose()
        microsoftAuthService = null
        microsoftResultHandler = null
    }
}
