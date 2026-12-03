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
import androidx.compose.ui.res.painterResource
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = LockPrefs(this)
        refreshStates()

        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    background = Color(0xFF111116),
                    surface = Color(0xFF1B1B22),
                    primary = Color(0xFF9D8CFF),
                    onPrimary = Color(0xFF111116),
                    onBackground = Color.White,
                    onSurface = Color.White
                )
            ) {
                MainScreen(
                    prefs = prefs,
                    hasUsageAccess = hasUsageAccess,
                    hasOverlayAccess = hasOverlayAccess,
                    hasNotificationAccess = hasNotificationAccess,
                    hasFingerprint = hasFingerprint,
                    hideAndSeekActive = hideAndSeekActive,
                    onStopHideAndSeek = { verifyOwnerToStopHideAndSeek() },
                    onPermissionsUpdated = { refreshStates() }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshStates()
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

    private fun verifyOwnerToStopHideAndSeek() {
        if (!hasFingerprint) {
            LockState.stopHideAndSeek()
            refreshStates()
            return
        }
        val executor = ContextCompat.getMainExecutor(this)
        val prompt = BiometricPrompt(
            this,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    LockState.stopHideAndSeek()
                    refreshStates()
                }
            }
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("TUMI KE?")
            .setSubtitle("Scan fingerprint to stop Hide & Seek")
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
            .setNegativeButtonText("Cancel")
            .setConfirmationRequired(false)
            .build()
        prompt.authenticate(info)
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
            .background(Color(0xFF111116))
            .safeDrawingPadding(),
        color = Color(0xFF111116)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp)
        ) {
            Spacer(modifier = Modifier.height(16.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_tumi_logo),
                        contentDescription = "TUMI KE Logo",
                        modifier = Modifier.size(44.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "TUMI KE?",
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        Text(
                            text = if (protectionEnabled) "${lockedPackages.size} locked - Fingerprint only" else "Paused",
                            fontSize = 12.sp,
                            color = Color(0xFFA1A1AA)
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
                        checkedThumbColor = Color(0xFF111116),
                        checkedTrackColor = Color(0xFF9D8CFF)
                    )
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (hideAndSeekActive) {
                SetupBanner(
                    title = "Hide & Seek is running!",
                    subtitle = "Apps are swapping places for 60s.",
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
                    notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
                Spacer(modifier = Modifier.height(10.dp))
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xFF1B1B22))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Hide & Seek Prank",
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Tap 'Not me' -> apps swap dress for 60s",
                        color = Color(0xFFA1A1AA),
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
                        checkedThumbColor = Color(0xFF111116),
                        checkedTrackColor = Color(0xFF9D8CFF)
                    )
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search apps...", color = Color(0xFF71717A)) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = Color(0xFF71717A)) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear", tint = Color(0xFF71717A))
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Color(0xFF9D8CFF),
                    unfocusedBorderColor = Color(0xFF272732),
                    focusedContainerColor = Color(0xFF1B1B22),
                    unfocusedContainerColor = Color(0xFF1B1B22),
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White
                ),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(12.dp))

            if (isLoading) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Color(0xFF9D8CFF))
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    items(displayedApps, key = { it.packageName }) { app ->
                        val isLocked = app.packageName in lockedPackages
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color(0xFF1B1B22))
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
                                color = Color.White,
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
                                    checkedThumbColor = Color(0xFF111116),
                                    checkedTrackColor = Color(0xFF9D8CFF)
                                )
                            )
                        }
                    }
                }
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
            .background(Color(0xFF232033))
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Text(subtitle, color = Color(0xFFB4B4C2), fontSize = 12.sp)
        }
        Spacer(modifier = Modifier.width(10.dp))
        Button(
            onClick = onClick,
            shape = RoundedCornerShape(12.dp),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = Color(0xFF9D8CFF),
                contentColor = Color(0xFF111116)
            )
        ) {
            Text(buttonText, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
    }
}
