package com.godeck.launcher.system

import android.accessibilityservice.AccessibilityService
import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * "GoDeck power controls": an accessibility service whose only job is to open Android's power
 * menu or lock the screen on request. Apps can't power off or restart a device themselves; this
 * is the standard way for a launcher to offer those buttons without root.
 */
class PowerService : AccessibilityService() {
    override fun onServiceConnected() { instance = this }
    override fun onUnbind(intent: Intent?): Boolean { instance = null; return super.onUnbind(intent) }
    override fun onDestroy() { instance = null; super.onDestroy() }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit

    companion object {
        @Volatile var instance: PowerService? = null
            private set
    }
}

enum class PowerResult { Done, PowerMenuShown, NeedsSetup }

object Power {
    /** True when the "GoDeck power controls" accessibility service is switched on. */
    fun serviceEnabled(ctx: Context): Boolean {
        if (PowerService.instance != null) return true
        val enabled = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
        val me = ComponentName(ctx, PowerService::class.java).flattenToString()
        return enabled.split(':').any { it.equals(me, ignoreCase = true) }
    }

    fun openServiceSettings(ctx: Context) {
        runCatching {
            ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    private fun hasSu(): Boolean = listOf("/system/bin/su", "/system/xbin/su", "/sbin/su", "/debug_ramdisk/su", "/data/adb/magisk")
        .any { File(it).exists() }

    private suspend fun root(cmd: String): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val p = Runtime.getRuntime().exec(arrayOf("su", "-c", cmd))
            p.waitFor(15, TimeUnit.SECONDS) && p.exitValue() == 0
        }.getOrDefault(false)
    }

    private fun powerMenu(): Boolean =
        PowerService.instance?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_POWER_DIALOG) == true

    suspend fun shutDown(): PowerResult = when {
        hasSu() && root("reboot -p") -> PowerResult.Done
        powerMenu() -> PowerResult.PowerMenuShown
        else -> PowerResult.NeedsSetup
    }

    suspend fun restart(): PowerResult = when {
        hasSu() && root("reboot") -> PowerResult.Done
        powerMenu() -> PowerResult.PowerMenuShown
        else -> PowerResult.NeedsSetup
    }

    suspend fun sleep(): PowerResult = when {
        PowerService.instance?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN) == true -> PowerResult.Done
        hasSu() && root("input keyevent 26") -> PowerResult.Done
        else -> PowerResult.NeedsSetup
    }

    fun isDefaultHome(ctx: Context): Boolean =
        ctx.getSystemService(RoleManager::class.java)?.isRoleHeld(RoleManager.ROLE_HOME) == true

    /** The device's own home app (Quickstep / Launcher3 / the vendor launcher), not GoDeck. */
    fun stockHome(ctx: Context): ComponentName? {
        val pm = ctx.packageManager
        val homes = pm.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
            PackageManager.MATCH_ALL,
        ).map { it.activityInfo }
            .filter { it.packageName != ctx.packageName && it.packageName != "com.android.settings" }
        val pick = homes.firstOrNull { a -> listOf("quickstep", "launcher3", "nexuslauncher").any { it in a.name.lowercase() || it in a.packageName.lowercase() } }
            ?: homes.firstOrNull()
        return pick?.let { ComponentName(it.packageName, it.name) }
    }

    fun openStockHome(ctx: Context): Boolean {
        val c = stockHome(ctx) ?: return false
        return runCatching {
            ctx.startActivity(
                Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setComponent(c)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }.isSuccess
    }

    fun restartGoDeck(ctx: Context) {
        val i = ctx.packageManager.getLaunchIntentForPackage(ctx.packageName)!!
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        ctx.startActivity(i)
        Runtime.getRuntime().exit(0)
    }
}
