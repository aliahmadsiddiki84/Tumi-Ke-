package com.tumike.applock

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager

object LockState {
    @Volatile var unlockedPackage: String? = null
    @Volatile var isLockScreenOpen: Boolean = false

    @Volatile var hideAndSeekUntilMs: Long = 0L
    @Volatile var hideAndSeekMap: Map<String, String> = emptyMap()
    @Volatile var lastRedirectSource: String? = null
    @Volatile var lastRedirectTarget: String? = null
    @Volatile var redirectCooldownUntilMs: Long = 0L

    fun isHideAndSeekActive(): Boolean {
        return System.currentTimeMillis() < hideAndSeekUntilMs && hideAndSeekMap.isNotEmpty()
    }

    fun stopHideAndSeek() {
        hideAndSeekUntilMs = 0L
        hideAndSeekMap = emptyMap()
        lastRedirectSource = null
        lastRedirectTarget = null
        redirectCooldownUntilMs = 0L
    }

    fun activateHideAndSeek(
        context: Context,
        lockedPackages: Set<String>,
        durationMs: Long = 60_000L
    ) {
        val pm = context.packageManager
        val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val launcherPkg = pm.resolveActivity(homeIntent, PackageManager.MATCH_DEFAULT_ONLY)
            ?.activityInfo?.packageName

        val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        // Strictly exclude TUMI KE?, the launcher, and ALL lock-enabled apps!
        val safeUnlockedPkgs = pm.queryIntentActivities(mainIntent, 0)
            .map { it.activityInfo.packageName }
            .distinct()
            .filter {
                it != context.packageName &&
                    it != launcherPkg &&
                    it !in lockedPackages &&
                    pm.getLaunchIntentForPackage(it) != null
            }

        if (safeUnlockedPkgs.size < 2) return

        val shuffled = safeUnlockedPkgs.shuffled().toMutableList()
        for (i in safeUnlockedPkgs.indices) {
            if (shuffled[i] == safeUnlockedPkgs[i]) {
                val next = (i + 1) % safeUnlockedPkgs.size
                val tmp = shuffled[i]
                shuffled[i] = shuffled[next]
                shuffled[next] = tmp
            }
        }

        val map = HashMap<String, String>(safeUnlockedPkgs.size)
        for (i in safeUnlockedPkgs.indices) {
            map[safeUnlockedPkgs[i]] = shuffled[i]
        }

        hideAndSeekMap = map
        hideAndSeekUntilMs = System.currentTimeMillis() + durationMs
        lastRedirectSource = null
        lastRedirectTarget = null
        redirectCooldownUntilMs = 0L
    }
}

class LockPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("tumi_ke_prefs", Context.MODE_PRIVATE)

    fun getLockedPackages(): Set<String> {
        return prefs.getStringSet("locked_packages", emptySet())?.toSet() ?: emptySet()
    }

    fun setPackageLocked(packageName: String, locked: Boolean) {
        val updated = getLockedPackages().toMutableSet()
        if (locked) updated.add(packageName) else updated.remove(packageName)
        prefs.edit().putStringSet("locked_packages", updated).apply()
    }

    fun isProtectionEnabled(): Boolean {
        return prefs.getBoolean("protection_enabled", true)
    }

    fun setProtectionEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("protection_enabled", enabled).apply()
    }

    fun isHideAndSeekEnabled(): Boolean {
        return prefs.getBoolean("hide_and_seek_enabled", true)
    }

    fun setHideAndSeekEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("hide_and_seek_enabled", enabled).apply()
    }
}
