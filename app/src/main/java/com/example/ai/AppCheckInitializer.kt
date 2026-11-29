package com.example.ai

import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.BuildConfig
import com.example.R
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory
import java.util.concurrent.atomic.AtomicBoolean

private const val TAG = "AppCheckInit"

private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val TOKEN_STORE_PREFIX = "com.google.firebase.appcheck.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"
private const val HARNESS_PREFS_NAME = "ms_appcheck_harness_state"
private const val KEY_HARNESS_TOKEN_SAVED = "harness_debug_token_saved"

private val appCheckInitialized = AtomicBoolean(false)
private val harnessDebugTokenActive = AtomicBoolean(false)

fun isUsingRegisteredHarnessToken(): Boolean = harnessDebugTokenActive.get()

/**
 * Configures Firebase App Check reliably across BOTH environments:
 * 1. AI Studio Emulator / Automated Test Harness: receives a pre-registered `FIREBASE_APPCHECK_DEBUG_TOKEN`
 *    via launch Intent extra -> persisted synchronously with `.commit()` + `DebugAppCheckProviderFactory`.
 * 2. Real Android Phones (direct APK install or Release build): no harness debug token is passed ->
 *    clears any stale unregistered debug secrets / cached error tokens from prior installs,
 *    installs `RecaptchaAppCheckProviderFactory` with auto-refresh enabled using the provisioned
 *    `recaptcha_site_key`, and pre-warms attestation asynchronously at launch.
 */
fun configureAppCheck(context: Context, intent: Intent?) {
    try {
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }

        val appContext = context.applicationContext
        val persistenceKey = FirebaseApp.getInstance().persistenceKey
        val debugStore = appContext.getSharedPreferences(
            "$DEBUG_STORE_PREFIX$persistenceKey",
            Context.MODE_PRIVATE
        )
        val tokenStore = appContext.getSharedPreferences(
            "$TOKEN_STORE_PREFIX$persistenceKey",
            Context.MODE_PRIVATE
        )
        val harnessPrefs = appContext.getSharedPreferences(HARNESS_PREFS_NAME, Context.MODE_PRIVATE)
        val intentDebugToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)?.trim()

        if (BuildConfig.DEBUG && !intentDebugToken.isNullOrEmpty()) {
            // Harness-injected registered debug token: MUST commit() synchronously before factory init
            debugStore.edit()
                .putString(DEBUG_SECRET_KEY, intentDebugToken)
                .commit()
            harnessPrefs.edit()
                .putBoolean(KEY_HARNESS_TOKEN_SAVED, true)
                .commit()
            FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                DebugAppCheckProviderFactory.getInstance(),
                true
            )
            appCheckInitialized.set(true)
            harnessDebugTokenActive.set(true)
            Log.d(TAG, "DebugAppCheckProviderFactory installed with harness debug token.")
            return
        }

        // Prevent tearing down an already-initialized provider on Activity recreation
        if (appCheckInitialized.get()) {
            return
        }

        val hasSavedHarnessToken = BuildConfig.DEBUG &&
            harnessPrefs.getBoolean(KEY_HARNESS_TOKEN_SAVED, false) &&
            !debugStore.getString(DEBUG_SECRET_KEY, null).isNullOrBlank()

        if (hasSavedHarnessToken) {
            FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                DebugAppCheckProviderFactory.getInstance(),
                true
            )
            appCheckInitialized.set(true)
            harnessDebugTokenActive.set(true)
            Log.d(TAG, "DebugAppCheckProviderFactory installed with persisted harness debug token.")
            return
        }

        // Real physical phone (direct APK install) or Release build:
        // Wipe any stale unregistered debug secret or cached token from older debug builds
        // before installing RecaptchaAppCheckProviderFactory.
        debugStore.edit().clear().commit()
        tokenStore.edit().clear().commit()

        val siteKey = resolveRecaptchaSiteKey(appContext)
        if (!siteKey.isNullOrBlank()) {
            val appCheck = FirebaseAppCheck.getInstance()
            appCheck.installAppCheckProviderFactory(
                RecaptchaAppCheckProviderFactory.getInstance(siteKey),
                true
            )
            appCheckInitialized.set(true)
            Log.d(TAG, "RecaptchaAppCheckProviderFactory installed for on-device attestation.")

            // Pre-warm reCAPTCHA Enterprise attestation asynchronously so token is ready when user taps AI Subtitles
            appCheck.getAppCheckToken(false)
                .addOnSuccessListener { token ->
                    Log.d(TAG, "App Check pre-warm succeeded (expiresAt=${token.expireTimeMillis}).")
                }
                .addOnFailureListener { err ->
                    Log.w(TAG, "App Check pre-warm deferred/failed: ${err.message}", err)
                }
        } else if (BuildConfig.DEBUG) {
            FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                DebugAppCheckProviderFactory.getInstance(),
                true
            )
            appCheckInitialized.set(true)
            Log.w(TAG, "No recaptcha_site_key found; fell back to DebugAppCheckProviderFactory.")
        } else {
            Log.e(TAG, "recaptcha_site_key string resource not found in package.")
        }
    } catch (e: Exception) {
        Log.e(TAG, "Failed to initialize Firebase App Check", e)
    }
}

private fun resolveRecaptchaSiteKey(context: Context): String? {
    // 1. Direct compiled R.string lookup (immune to namespace vs applicationId differences)
    val direct = runCatching { context.getString(R.string.recaptcha_site_key).trim() }
        .getOrNull()
        ?.takeIf { it.isNotBlank() }
    if (direct != null) return direct

    // 2. Fallback dynamic lookup via getIdentifier
    val resId = context.resources.getIdentifier(
        RECAPTCHA_SITE_KEY_RES,
        "string",
        context.packageName
    )
    if (resId == 0) return null
    return runCatching { context.getString(resId).trim() }
        .getOrNull()
        ?.takeIf { it.isNotBlank() }
}
