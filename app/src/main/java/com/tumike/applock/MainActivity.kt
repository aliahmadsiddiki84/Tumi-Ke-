package com.tumike.applock

import android.Manifest
import android.app.AppOpsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class AppItem(
    val packageName: String,
    val name: String,
    val icon: ImageBitmap
)

class MainActivity : FragmentActivity() {

    private lateinit var prefs: LockPrefs
    private var hasUsageAccess by mutableStateOf(false)
    private var hasOverlayAccess by mutableStateOf(false)
    private var hasNotificationAccess by mutableStateOf(true)
    private var hasFingerprint by mutableStateOf(false)
    private var hideAndSeekActive by mutableStateOf(false)

    // Always fingerprint-locked until owner verifies
    private var isAppUnlocked by mutableStateOf(false)
    private var gateStatus by mutableStateOf("Verify your fingerprint to manage locks")
    private var gateAlert by mutableStateOf(false)
    private var isPromptShowing = false
    private var skipNextStopLock = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = LockPrefs(this)
        refreshStates()

        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    background = Color(0xFF120709),
                    surface = Color(0xFF210D12),
                    primary = Color(0xFFB91C1C),
                    onPrimary = Color(0xFFFFF1F2),
                    onBackground = Color(0xFFFFF1F2),
                    onSurface = Color(0xFFFFF1F2)
                )
            ) {
                if (!isAppUnlocked && hasFingerprint) {
                    LockScreenUI(
                        appLabel = "TUMI KE? Settings",
                        statusMessage = gateStatus,
                        isAlert = gateAlert,
                        onScanAgain = { promptOwnerUnlock() },
                        onNotMe = { onGateNotMe() }
                    )
                } else {
                    MainScreen(
                        prefs = prefs,
                        hasUsageAccess = hasUsageAccess,
                        hasOverlayAccess = hasOverlayAccess,
                        hasNotificationAccess = hasNotificationAccess,
                        hasFingerprint = hasFingerprint,
                        hideAndSeekActive = hideAndSeekActive,
                        onLaunchingPermissionScreen = { skipNextStopLock = true },
                        onStopHideAndSeek = {
                            LockState.stopHideAndSeek()
                            refreshStates()
                        },
                        onPermissionsUpdated = { refreshStates() }
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshStates()
        if (!isAppUnlocked && hasFingerprint && !isPromptShowing) {
            promptOwnerUnlock()
        }
    }

    override fun onStop() {
        super.onStop()
        if (!skipNextStopLock) {
            isAppUnlocked = false
            gateStatus = "Verify your fingerprint to manage locks"
            gateAlert = false
        }
        skipNextStopLock = false
    }

    private fun promptOwnerUnlock() {
        if (!hasFingerprint) {
            isAppUnlocked = true
            return
        }
        isPromptShowing = true
        val executor = ContextCompat.getMainExecutor(this)
        val prompt = BiometricPrompt(
            this,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    isPromptShowing = false
                    isAppUnlocked = true
                    gateAlert = false
                    LockState.stopHideAndSeek()
                    refreshStates()
                }

                override fun onAuthenticationFailed() {
                    gateStatus = "Oi! Wrong finger! Tumi ke?!"
                    gateAlert = true
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    isPromptShowing = false
                    if (errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON) {
                        onGateNotMe()
                    } else if (errorCode == BiometricPrompt.ERROR_USER_CANCELED ||
                        errorCode == BiometricPrompt.ERROR_CANCELED
                    ) {
                        gateStatus = "Fingerprint needed to open TUMI KE?"
                        gateAlert = false
                    } else {
                        gateStatus = errString.toString()
                        gateAlert = true
                    }
                }
            }
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("TUMI KE?")
            .setSubtitle("Unlock app lock settings")
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
            .setNegativeButtonText("Not me")
            .setConfirmationRequired(false)
            .build()
        prompt.authenticate(info)
    }

    private fun onGateNotMe() {
        isPromptShowing = false
        if (prefs.isHideAndSeekEnabled()) {
            LockState.activateHideAndSeek(
                context = this,
                lockedPackages = prefs.getLockedPackages(),
                durationMs = 60_000L
            )
        }
        val homeIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        startActivity(homeIntent)
        finish()
    }

    private fun refreshStates() {
        hasUsageAccess = checkUsageStatsPermission(this)
        hasOverlayAccess = Settings.canDrawOverlays(this)
        hasNotificationAccess = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else true

        val bioStatus = BiometricManager.from(this)
            .canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG)
        hasFingerprint = (bioStatus == BiometricManager.BIOMETRIC_SUCCESS)
        hideAndSeekActive = LockState.isHideAndSeekActive()

        syncGuardService()
    }

    private fun syncGuardService() {
        val intent = Intent(this, AppLockService::class.java)
        if (prefs.isProtectionEnabled() && hasUsageAccess && hasOverlayAccess) {
            ContextCompat.startForegroundService(this, intent)
        } else {
            stopService(intent)
        }
    }

    private fun checkUsageStatsPermission(context: Context): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }
}

@Composable
private fun MainScreen(
    prefs: LockPrefs,
    hasUsageAccess: Boolean,
    hasOverlayAccess: Boolean,
    hasNotificationAccess: Boolean,
    hasFingerprint: Boolean,
    hideAndSeekActive: Boolean,
    onLaunchingPermissionScreen: () -> Unit,
    onStopHideAndSeek: () -> Unit,
    onPermissionsUpdated: () -> Unit
) {
    val context = LocalContext.current
    var protectionEnabled by remember { mutableStateOf(prefs.isProtectionEnabled()) }
    var hideAndSeekEnabled by remember { mutableStateOf(prefs.isHideAndSeekEnabled()) }
    var lockedPackages by remember { mutableStateOf(prefs.getLockedPackages()) }
    var searchQuery by remember { mutableStateOf("") }
    var installedApps by remember { mutableStateOf<List<AppItem>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }

    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { onPermissionsUpdated() }

    LaunchedEffect(Unit) {
        installedApps = withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val mainIntent = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            }
            pm.queryIntentActivities(mainIntent, 0)
                .mapNotNull { info ->
                    val pkg = info.activityInfo.packageName
                    if (pkg == context.packageName) return@mapNotNull null
                    val label = info.loadLabel(pm).toString()
                    val icon = info.loadIcon(pm).toBitmap(96, 96).asImageBitmap()
                    AppItem(pkg, label, icon)
                }
                .distinctBy { it.packageName }
                .sortedBy { it.name.lowercase() }
        }
        isLoading = false
    }

    val displayedApps = remember(installedApps, lockedPackages, searchQuery) {
        installedApps
            .filter {
                searchQuery.isBlank() || it.name.contains(searchQuery, ignoreCase = true)
            }
            .sortedWith(
                compareByDescending<AppItem> { it.packageName in lockedPackages }
                    .thenBy { it.name.lowercase() }
            )
    }

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF120709))
            .safeDrawingPadding(),
        color = Color(0xFF120709)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp)
        ) {
            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AnimatedSpyMascot(
                        isAlert = false,
                        modifier = Modifier.size(54.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "TUMI KE?",
                            fontSize = 22.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color(0xFFFFF1F2)
                        )
                        Text(
                            text = if (protectionEnabled) "${lockedPackages.size} locked - Fingerprint only" else "Paused",
                            fontSize = 12.sp,
                            color = Color(0xFFD6A3AA)
                        )
                    }
                }

                Switch(
                    checked = protectionEnabled,
                    onCheckedChange = { enabled ->
                        protectionEnabled = enabled
                        prefs.setProtectionEnabled(enabled)
                        onPermissionsUpdated()
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color(0xFFFFF1F2),
                        checkedTrackColor = Color(0xFFB91C1C),
                        uncheckedThumbColor = Color(0xFFD6A3AA),
                        uncheckedTrackColor = Color(0xFF38161E)
                    )
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (hideAndSeekActive) {
                SetupBanner(
                    title = "Hide & Seek is running!",
                    subtitle = "Unlocked apps are playing hide & seek.",
                    buttonText = "Stop"
                ) {
                    onStopHideAndSeek()
                }
                Spacer(modifier = Modifier.height(10.dp))
            }

            if (!hasFingerprint) {
                SetupBanner(
                    title = "No fingerprint found",
                    subtitle = "Add a fingerprint in phone Settings first.",
                    buttonText = "Settings"
                ) {
                    onLaunchingPermissionScreen()
                    context.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS))
                }
                Spacer(modifier = Modifier.height(10.dp))
            }

            if (!hasUsageAccess) {
                SetupBanner(
                    title = "1. Allow Usage Access",
                    subtitle = "Needed to detect which app is opened.",
                    buttonText = "Grant"
                ) {
                    onLaunchingPermissionScreen()
                    context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                }
                Spacer(modifier = Modifier.height(10.dp))
            }

            if (!hasOverlayAccess) {
                SetupBanner(
                    title = "2. Allow Display Over Apps",
                    subtitle = "Needed to show lock and swap apps.",
                    buttonText = "Grant"
                ) {
                    onLaunchingPermissionScreen()
                    context.startActivity(
                        Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:${context.packageName}")
                        )
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
            }

            if (!hasNotificationAccess && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                SetupBanner(
                    title = "3. Allow Notification",
                    subtitle = "Keeps TUMI KE? active in background.",
                    buttonText = "Allow"
                ) {
                    onLaunchingPermissionScreen()
                    notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
                Spacer(modifier = Modifier.height(10.dp))
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xFF210D12))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AnimatedHideSeekBuddy(modifier = Modifier.size(42.dp))
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Hide & Seek Prank",
                        color = Color(0xFFFFF1F2),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Unlocked apps swap places for 60s",
                        color = Color(0xFFD6A3AA),
                        fontSize = 12.sp
                    )
                }
                Switch(
                    checked = hideAndSeekEnabled,
                    onCheckedChange = { enabled ->
                        hideAndSeekEnabled = enabled
                        prefs.setHideAndSeekEnabled(enabled)
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color(0xFFFFF1F2),
                        checkedTrackColor = Color(0xFFB91C1C),
                        uncheckedThumbColor = Color(0xFFD6A3AA),
                        uncheckedTrackColor = Color(0xFF38161E)
                    )
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search apps...", color = Color(0xFFA87078)) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = Color(0xFFA87078)) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear", tint = Color(0xFFA87078))
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Color(0xFFDC2626),
                    unfocusedBorderColor = Color(0xFF3F1821),
                    focusedContainerColor = Color(0xFF210D12),
                    unfocusedContainerColor = Color(0xFF210D12),
                    focusedTextColor = Color(0xFFFFF1F2),
                    unfocusedTextColor = Color(0xFFFFF1F2)
                ),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(12.dp))

            if (isLoading) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Color(0xFFDC2626))
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 16.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    items(displayedApps, key = { it.packageName }) { app ->
                        val isLocked = app.packageName in lockedPackages
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(if (isLocked) Color(0xFF2E1017) else Color(0xFF210D12))
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Image(
                                bitmap = app.icon,
                                contentDescription = app.name,
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(10.dp))
                            )
                            Spacer(modifier = Modifier.width(14.dp))
                            Text(
                                text = app.name,
                                color = Color(0xFFFFF1F2),
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.weight(1f)
                            )
                            Switch(
                                checked = isLocked,
                                onCheckedChange = { checked ->
                                    prefs.setPackageLocked(app.packageName, checked)
                                    lockedPackages = prefs.getLockedPackages()
                                    onPermissionsUpdated()
                                },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color(0xFFFFF1F2),
                                    checkedTrackColor = Color(0xFFB91C1C),
                                    uncheckedThumbColor = Color(0xFFD6A3AA),
                                    uncheckedTrackColor = Color(0xFF38161E)
                                )
                            )
                        }
                    }
                }
            }

            // Cute animated footer buddy peeking at the bottom
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                AnimatedNotMePeeker(modifier = Modifier.size(34.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Only your finger knows the truth!",
                    color = Color(0xFFA87078),
                    fontSize = 12.sp
                )
            }
        }
    }
}

@Composable
private fun SetupBanner(
    title: String,
    subtitle: String,
    buttonText: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF331118))
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = Color(0xFFFFF1F2), fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Text(subtitle, color = Color(0xFFFCA5A5), fontSize = 12.sp)
        }
        Spacer(modifier = Modifier.width(10.dp))
        Button(
            onClick = onClick,
            shape = RoundedCornerShape(12.dp),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = Color(0xFFB91C1C),
                contentColor = Color(0xFFFFF1F2)
            )
        ) {
            Text(buttonText, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
    }
}
