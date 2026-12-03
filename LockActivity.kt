package com.tumike.applock

import android.content.Intent
import android.os.Bundle
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

class LockActivity : FragmentActivity() {

    companion object {
        const val EXTRA_TARGET_PACKAGE = "target_package"
        const val EXTRA_APP_LABEL = "app_label"
    }

    private lateinit var prefs: LockPrefs
    private var targetPackage: String = ""
    private var appLabel: String = "this app"
    private var statusMessage by mutableStateOf("Touch your fingerprint sensor")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = LockPrefs(this)
        LockState.isLockScreenOpen = true

        targetPackage = intent.getStringExtra(EXTRA_TARGET_PACKAGE).orEmpty()
        appLabel = intent.getStringExtra(EXTRA_APP_LABEL) ?: "this app"

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                onNotMePressed()
            }
        })

        setContent {
            LockScreenUI(
                appLabel = appLabel,
                statusMessage = statusMessage,
                onScanAgain = { launchFingerprintPrompt() },
                onNotMe = { onNotMePressed() }
            )
        }

        launchFingerprintPrompt()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        targetPackage = intent.getStringExtra(EXTRA_TARGET_PACKAGE).orEmpty()
        appLabel = intent.getStringExtra(EXTRA_APP_LABEL) ?: "this app"
        statusMessage = "Touch your fingerprint sensor"
        launchFingerprintPrompt()
    }

    override fun onDestroy() {
        LockState.isLockScreenOpen = false
        super.onDestroy()
    }

    private fun launchFingerprintPrompt() {
        val biometricManager = BiometricManager.from(this)
        val canAuth = biometricManager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG)
        if (canAuth != BiometricManager.BIOMETRIC_SUCCESS) {
            statusMessage = "No fingerprint enrolled on this phone!"
            return
        }

        val executor = ContextCompat.getMainExecutor(this)
        val prompt = BiometricPrompt(
            this,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    LockState.stopHideAndSeek()
                    LockState.unlockedPackage = targetPackage
                    LockState.isLockScreenOpen = false
                    finish()
                }

                override fun onAuthenticationFailed() {
                    statusMessage = "Not recognized! Tumi ke?"
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    if (errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON) {
                        onNotMePressed()
                    } else if (errorCode == BiometricPrompt.ERROR_USER_CANCELED ||
                        errorCode == BiometricPrompt.ERROR_CANCELED
                    ) {
                        statusMessage = "Fingerprint required to open $appLabel"
                    } else {
                        statusMessage = errString.toString()
                    }
                }
            }
        )

        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle("TUMI KE?")
            .setSubtitle("Unlock $appLabel")
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
            .setNegativeButtonText("Not me")
            .setConfirmationRequired(false)
            .build()

        prompt.authenticate(promptInfo)
    }

    private fun onNotMePressed() {
        if (prefs.isHideAndSeekEnabled()) {
            LockState.activateHideAndSeek(this, durationMs = 60_000L)
        }
        LockState.isLockScreenOpen = false
        val homeIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        startActivity(homeIntent)
        finish()
    }
}

@Composable
private fun LockScreenUI(
    appLabel: String,
    statusMessage: String,
    onScanAgain: () -> Unit,
    onNotMe: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF111116))
            .safeDrawingPadding()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Image(
            painter = painterResource(id = R.drawable.ic_tumi_logo),
            contentDescription = "TUMI KE Logo",
            modifier = Modifier.size(110.dp)
        )

        Spacer(modifier = Modifier.height(16.dp))

        Text(
            text = "TUMI KE?",
            color = Color.White,
            fontSize = 30.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.5.sp
        )

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = "Opening $appLabel",
            color = Color(0xFF9D8CFF),
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium
        )

        Spacer(modifier = Modifier.height(12.dp))

        Text(
            text = statusMessage,
            color = Color(0xFFA1A1AA),
            fontSize = 14.sp,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(36.dp))

        Button(
            onClick = onScanAgain,
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = Color(0xFF9D8CFF),
                contentColor = Color(0xFF111116)
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
        ) {
            Text("Scan Fingerprint", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
        }

        Spacer(modifier = Modifier.height(12.dp))

        TextButton(onClick = onNotMe) {
            Text("Not me", color = Color(0xFFA1A1AA))
        }
    }
}
