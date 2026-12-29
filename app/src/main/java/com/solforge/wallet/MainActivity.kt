package com.solforge.wallet

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.solforge.wallet.security.ScreenShieldManager
import com.solforge.wallet.ui.SolForgeWalletApp
import com.solforge.wallet.ui.WalletViewModel

class MainActivity : FragmentActivity() {

    private val walletViewModel: WalletViewModel by viewModels()
    private lateinit var screenShield: ScreenShieldManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Apply FLAG_SECURE & Recents-blanking BEFORE setContent so zero sensitive frames leak
        screenShield = ScreenShieldManager(this, lifecycleScope)
        screenShield.enforceWindowProtection()

        enableEdgeToEdge()

        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                screenShield.startMonitoring {
                    walletViewModel.hideSecretsImmediately()
                }
            }

            override fun onResume(owner: LifecycleOwner) {
                screenShield.onAppForegrounded()
            }

            override fun onPause(owner: LifecycleOwner) {
                walletViewModel.hideSecretsImmediately()
                screenShield.onAppBackgrounded()
            }

            override fun onStop(owner: LifecycleOwner) {
                screenShield.stopMonitoring()
            }
        })

        setContent {
            SolForgeWalletApp(
                viewModel = walletViewModel,
                shieldManager = screenShield,
                onRequestBiometricUnlock = { onSuccess ->
                    promptBiometricOrProceed(onSuccess)
                }
            )
        }
    }

    private fun promptBiometricOrProceed(onSuccess: () -> Unit) {
        val manager = BiometricManager.from(this)
        val canAuth = manager.canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_STRONG or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL
        )
        if (canAuth != BiometricManager.BIOMETRIC_SUCCESS) {
            onSuccess()
            return
        }

        val prompt = BiometricPrompt(
            this,
            ContextCompat.getMainExecutor(this),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    onSuccess()
                }
            }
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Reveal Wallet Keys")
            .setSubtitle("Authenticate to unmask 12-word recovery phrase and private key")
            .setAllowedAuthenticators(
                BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL
            )
            .build()
        prompt.authenticate(info)
    }
}
