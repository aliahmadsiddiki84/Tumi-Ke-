package com.tumike.applock

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import androidx.core.app.NotificationCompat

class AppLockService : Service() {

    private lateinit var prefs: LockPrefs
    private lateinit var usageStatsManager: UsageStatsManager
    private val handler = Handler(Looper.getMainLooper())
    private var lastQueryTime = System.currentTimeMillis()
    private var currentForegroundPkg: String? = null

    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_OFF) {
                LockState.unlockedPackage = null
            }
        }
    }

    private val pollRunnable = object : Runnable {
        override fun run() {
            checkForegroundApp()
            val delay = if (LockState.isHideAndSeekActive()) 180L else 320L
            handler.postDelayed(this, delay)
        }
    }

    override fun onCreate() {
        super.onCreate()
        prefs = LockPrefs(this)
        usageStatsManager = getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager

        createNotificationChannel()
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(101, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(101, notification)
        }

        registerReceiver(screenOffReceiver, IntentFilter(Intent.ACTION_SCREEN_OFF))
        handler.post(pollRunnable)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(101, buildNotification())
        return START_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacks(pollRunnable)
        try {
            unregisterReceiver(screenOffReceiver)
        } catch (_: Exception) {}
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun getDefaultLauncherPackage(): String? {
        val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        return packageManager.resolveActivity(homeIntent, PackageManager.MATCH_DEFAULT_ONLY)
            ?.activityInfo?.packageName
    }

    private fun checkForegroundApp() {
        if (!prefs.isProtectionEnabled()) return
        if (!Settings.canDrawOverlays(this)) return

        val now = System.currentTimeMillis()
        val events = usageStatsManager.queryEvents(lastQueryTime - 500L, now)
        val event = UsageEvents.Event()
        var latestPkg: String? = null

        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            if (event.eventType == UsageEvents.Event.ACTIVITY_RESUMED) {
                latestPkg = event.packageName
            }
        }
        lastQueryTime = now

        if (latestPkg != null) {
            currentForegroundPkg = latestPkg
        }

        val activePkg = currentForegroundPkg ?: return
        val launcherPkg = getDefaultLauncherPackage()

        if (activePkg == packageName || activePkg == "com.android.systemui" || activePkg == "android") {
            return
        }

        if (activePkg == launcherPkg) {
            LockState.lastRedirectSource = null
            LockState.lastRedirectTarget = null
            LockState.unlockedPackage = null
            return
        }

        val lockedPackages = prefs.getLockedPackages()

        // 1. Always protect lock-enabled apps first (never let Hide & Seek open them!)
        if (activePkg in lockedPackages) {
            if (activePkg != LockState.unlockedPackage && !LockState.isLockScreenOpen) {
                val appLabel = try {
                    val info = packageManager.getApplicationInfo(activePkg, 0)
                    packageManager.getApplicationLabel(info).toString()
                } catch (_: Exception) {
                    "this app"
                }

                LockState.isLockScreenOpen = true
                val lockIntent = Intent(this, LockActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    putExtra(LockActivity.EXTRA_TARGET_PACKAGE, activePkg)
                    putExtra(LockActivity.EXTRA_APP_LABEL, appLabel)
                }
                startActivity(lockIntent)
            }
            return
        }

        if (LockState.unlockedPackage != null && activePkg != LockState.unlockedPackage) {
            LockState.unlockedPackage = null
        }

        // 2. Hide & Seek plays ONLY among unlocked apps
        if (LockState.isHideAndSeekActive()) {
            if (activePkg == LockState.lastRedirectTarget) {
                return
            }
            if (activePkg == LockState.lastRedirectSource && now < LockState.redirectCooldownUntilMs) {
                return
            }

            val disguisedPkg = LockState.hideAndSeekMap[activePkg]
            if (disguisedPkg != null && disguisedPkg !in lockedPackages) {
                val launchIntent = packageManager.getLaunchIntentForPackage(disguisedPkg)
                if (launchIntent != null) {
                    LockState.lastRedirectSource = activePkg
                    LockState.lastRedirectTarget = disguisedPkg
                    LockState.redirectCooldownUntilMs = now + 1500L
                    launchIntent.addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_ACTIVITY_CLEAR_TOP or
                            Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
                    )
                    startActivity(launchIntent)
                }
            }
        }
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            "tumike_guard",
            "TUMI KE? Guard",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Keeps fingerprint app lock active"
        }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val count = prefs.getLockedPackages().size
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, "tumike_guard")
            .setSmallIcon(R.drawable.ic_tumi_logo)
            .setColor(0xFFB91C1C.toInt())
            .setContentTitle("TUMI KE? is watching")
            .setContentText("Fingerprint lock active for $count app(s)")
            .setContentIntent(openAppIntent)
            .setOngoing(true)
            .build()
    }
}
