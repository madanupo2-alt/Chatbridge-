package com.example.ui.auth

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseException
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.PhoneAuthCredential
import com.google.firebase.auth.PhoneAuthOptions
import com.google.firebase.auth.PhoneAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

private const val TAG = "PhoneAuth"

/**
 * Unwraps ContextWrapper layers to retrieve the hosting Activity required by PhoneAuthOptions.
 */
tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * Initiates or resends Firebase Phone Authentication SMS OTP verification.
 */
fun sendPhoneVerificationCode(
    context: Context,
    e164PhoneNumber: String,
    resendToken: PhoneAuthProvider.ForceResendingToken?,
    scope: CoroutineScope,
    onCodeSent: (verificationId: String, token: PhoneAuthProvider.ForceResendingToken) -> Unit,
    onVerificationSuccess: () -> Unit,
    onVerificationError: (String) -> Unit,
) {
    val activity = context.findActivity()
    if (activity == null || activity.isFinishing || activity.isDestroyed) {
        val msg = "Unable to launch phone verification without an active screen."
        Log.e(TAG, "sendPhoneVerificationCode aborted: $msg (phone=$e164PhoneNumber)")
        onVerificationError(msg)
        return
    }

    val cleanPhone = e164PhoneNumber.trim()
    val appOptions = runCatching { FirebaseApp.getInstance().options }.getOrNull()
    Log.i(
        TAG,
        "Starting verifyPhoneNumber | phone=$cleanPhone | projectId=${appOptions?.projectId} | " +
            "appId=${appOptions?.applicationId} | package=${context.packageName}",
    )

    val callbacks = object : PhoneAuthProvider.OnVerificationStateChangedCallbacks() {
        override fun onVerificationCompleted(credential: PhoneAuthCredential) {
            scope.launch {
                signInWithPhoneCredential(
                    credential = credential,
                    phone = cleanPhone,
                    onSuccess = onVerificationSuccess,
                    onError = onVerificationError,
                )
            }
        }

        override fun onVerificationFailed(e: FirebaseException) {
            logAuthFailure(contextLabel = "onVerificationFailed", phone = cleanPhone, error = e)
            onVerificationError(mapPhoneAuthError(e))
        }

        override fun onCodeSent(
            verificationId: String,
            token: PhoneAuthProvider.ForceResendingToken,
        ) {
            Log.d(TAG, "SMS OTP sent successfully to $cleanPhone")
            onCodeSent(verificationId, token)
        }
    }

    val builder = PhoneAuthOptions.newBuilder(Firebase.auth)
        .setPhoneNumber(cleanPhone)
        .setTimeout(60L, TimeUnit.SECONDS)
        .setActivity(activity)
        .setCallbacks(callbacks)

    if (resendToken != null) {
        builder.setForceResendingToken(resendToken)
    }

    try {
        PhoneAuthProvider.verifyPhoneNumber(builder.build())
    } catch (e: Exception) {
        logAuthFailure(contextLabel = "verifyPhoneNumber_sync", phone = cleanPhone, error = e)
        onVerificationError(mapPhoneAuthError(e))
    }
}

/**
 * Verifies the 6-digit OTP entered by the user against Firebase Phone Authentication.
 */
suspend fun verifyOtpCode(
    verificationId: String,
    otpCode: String,
    onSuccess: () -> Unit,
    onError: (String) -> Unit,
) {
    val cleanCode = otpCode.filter { it.isDigit() }
    if (cleanCode.length != 6) {
        onError("Please enter the full 6-digit OTP code.")
        return
    }
    if (verificationId.isBlank()) {
        onError("Verification session not found. Please request a new OTP.")
        return
    }

    val credential = PhoneAuthProvider.getCredential(verificationId, cleanCode)
    signInWithPhoneCredential(
        credential = credential,
        phone = null,
        onSuccess = onSuccess,
        onError = onError,
    )
}

private suspend fun signInWithPhoneCredential(
    credential: PhoneAuthCredential,
    phone: String?,
    onSuccess: () -> Unit,
    onError: (String) -> Unit,
) {
    try {
        Firebase.auth.signInWithCredential(credential).await()
        onSuccess()
    } catch (e: Exception) {
        logAuthFailure(contextLabel = "signInWithCredential", phone = phone, error = e)
        onError(mapPhoneAuthError(e))
    }
}

private fun logAuthFailure(contextLabel: String, phone: String?, error: Throwable) {
    val appOptions = runCatching { FirebaseApp.getInstance().options }.getOrNull()
    val errorCode = (error as? FirebaseAuthException)?.errorCode ?: error::class.java.simpleName
    Log.e(
        TAG,
        "PhoneAuth $contextLabel failed | phone=$phone | code=$errorCode | message=${error.message} | " +
            "localizedMessage=${error.localizedMessage} | projectId=${appOptions?.projectId} | " +
            "appId=${appOptions?.applicationId}",
        error,
    )
}

/**
 * Surfaces the actual Firebase error code and message returned by the Auth SDK
 * without replacing them with hardcoded console instructions.
 */
fun mapPhoneAuthError(error: Throwable): String {
    if (error is FirebaseAuthException) {
        val code = error.errorCode
        val rawMessage = error.localizedMessage?.takeIf { it.isNotBlank() }
            ?: error.message?.takeIf { it.isNotBlank() }
            ?: error.toString()

        return when (code) {
            "ERROR_INVALID_VERIFICATION_CODE" -> "Wrong OTP [$code]: $rawMessage"
            "ERROR_SESSION_EXPIRED", "ERROR_CODE_EXPIRED" -> "OTP expired [$code]: $rawMessage"
            else -> "[$code] $rawMessage"
        }
    }

    val typeName = error::class.java.simpleName
    val rawMessage = error.localizedMessage?.takeIf { it.isNotBlank() }
        ?: error.message?.takeIf { it.isNotBlank() }
        ?: error.toString()
    return "$typeName: $rawMessage"
}

/**
 * Marks user offline and signs out of Firebase Auth safely under NonCancellable.
 */
fun signOutSafely(
    scope: CoroutineScope,
    beforeFirebaseSignOut: suspend () -> Unit = {},
    onSignOutComplete: () -> Unit = {},
) {
    scope.launch {
        withContext(NonCancellable) {
            try {
                beforeFirebaseSignOut()
            } catch (e: Exception) {
                Log.w(TAG, "Pre-signout cleanup warning: ${e.message}")
            } finally {
                Firebase.auth.signOut()
                onSignOutComplete()
            }
        }
    }
}
