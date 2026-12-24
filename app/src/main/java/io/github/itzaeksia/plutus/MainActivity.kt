package io.github.itzaeksia.plutus

import android.app.KeyguardManager
import android.content.Intent
import android.graphics.Color
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.content.IntentCompat
import io.github.itzaeksia.plutus.remind.ReminderCentre
import io.github.itzaeksia.plutus.theme.PlutusTheme
import io.github.itzaeksia.plutus.ui.LockCover
import io.github.itzaeksia.plutus.ui.PlutusRoot

class MainActivity : ComponentActivity() {
    private val model: MainViewModel by viewModels()
    private val confirm = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { asking = false; if (it.resultCode == RESULT_OK) model.unlock() }
    private var asking = false

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) follow(intent)
        setContent {
            val settings by model.settings.collectAsState()
            val palette = settings.palette(isSystemInDarkTheme())
            LaunchedEffect(palette.dark) {
                val bars = if (palette.dark) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                enableEdgeToEdge(bars, bars)
            }
            LaunchedEffect(settings.lock) { hideInRecents(settings.lock) }
            PlutusTheme(settings, palette) {
                PlutusRoot(model, settings)
                if (model.locked) LockCover(::askToUnlock) { moveTaskToBack(true) }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        model.returned()
    }

    override fun onResume() {
        super.onResume()
        model.refresh()
        if (model.shouldAsk()) askToUnlock()
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) model.left()
    }

    /** The phone's own fingerprint, face or PIN screen. Plutus only hears yes or no. */
    private fun askToUnlock() {
        if (asking) return
        asking = true
        if (Build.VERSION.SDK_INT >= 30) {
            val prompt = BiometricPrompt.Builder(this).setTitle("Unlock Plutus")
                .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL).build()
            prompt.authenticate(CancellationSignal(), mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    asking = false
                    model.unlock()
                }

                override fun onAuthenticationError(code: Int, message: CharSequence) {
                    asking = false
                }
            })
        } else {
            @Suppress("DEPRECATION")
            val intent = getSystemService(KeyguardManager::class.java).createConfirmDeviceCredentialIntent("Unlock Plutus", null)
            if (intent == null) {
                asking = false
                model.unlock()
            } else confirm.launch(intent)
        }
    }

    private fun hideInRecents(hide: Boolean) {
        if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(!hide)
        else if (hide) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE) else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        follow(intent)
    }

    /** Opens what a tapped notification was about. */
    private fun follow(intent: Intent) {
        val id = intent.getLongExtra(ReminderCentre.ITEM, 0)
        if (id != 0L) model.openFromReminder(id)
        val spent = intent.getLongExtra(ReminderCentre.SPENT, 0)
        if (spent != 0L) model.openFromReminder(spent, isSpending = true)
        if (intent.action == SNAP) model.askToSnap()
        // Receipts shared from another app, such as a gallery or an email.
        if (intent.type?.startsWith("image/") != true) return
        when (intent.action) {
            Intent.ACTION_SEND -> IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)?.let { model.receiveShared(listOf(it)) }
            Intent.ACTION_SEND_MULTIPLE -> model.receiveShared(IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty())
        }
    }

    companion object {
        /** From the widget: open the camera for a receipt. */
        const val SNAP = "io.github.itzaeksia.plutus.SNAP"
    }
}
