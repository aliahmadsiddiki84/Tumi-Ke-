package com.tumike.applock

import android.content.Intent
import android.os.Bundle
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
    private var isAlertState by mutableStateOf(false)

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
                isAlert = isAlertState,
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
        isAlertState = false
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
            isAlertState = true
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
                    statusMessage = "Oi! Wrong finger! Tumi ke?!"
                    isAlertState = true
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    if (errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON) {
                        onNotMePressed()
                    } else if (errorCode == BiometricPrompt.ERROR_USER_CANCELED ||
                        errorCode == BiometricPrompt.ERROR_CANCELED
                    ) {
                        statusMessage = "Fingerprint required to open $appLabel"
                        isAlertState = false
                    } else {
                        statusMessage = errString.toString()
                        isAlertState = true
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
            LockState.activateHideAndSeek(
                context = this,
                lockedPackages = prefs.getLockedPackages(),
                durationMs = 60_000L
            )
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
fun LockScreenUI(
    appLabel: String,
    statusMessage: String,
    isAlert: Boolean,
    onScanAgain: () -> Unit,
    onNotMe: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF120709))
            .safeDrawingPadding()
            .padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        AnimatedSpyMascot(
            isAlert = isAlert,
            modifier = Modifier.size(140.dp)
        )

        Spacer(modifier = Modifier.height(10.dp))

        Text(
            text = "TUMI KE?",
            color = Color(0xFFFFF1F2),
            fontSize = 32.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 1.5.sp
        )

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = appLabel,
            color = Color(0xFFEF4444),
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold
        )

        Spacer(modifier = Modifier.height(10.dp))

        Text(
            text = statusMessage,
            color = Color(0xFFD6A3AA),
            fontSize = 14.sp,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(34.dp))

        Button(
            onClick = onScanAgain,
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = Color(0xFFB91C1C),
                contentColor = Color(0xFFFFF1F2)
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
        ) {
            Text("Scan Fingerprint", fontWeight = FontWeight.Bold, fontSize = 15.sp)
        }

        Spacer(modifier = Modifier.height(18.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            AnimatedNotMePeeker(modifier = Modifier.size(46.dp))
            Spacer(modifier = Modifier.width(8.dp))
            OutlinedButton(
                onClick = onNotMe,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.5.dp, Color(0xFF7F1D1D)),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = Color(0xFF210D12),
                    contentColor = Color(0xFFFCA5A5)
                ),
                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp)
            ) {
                Text("Not me", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            }
        }
    }
}
