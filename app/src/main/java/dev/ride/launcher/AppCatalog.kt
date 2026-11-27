package dev.ride.launcher

import android.content.Context
import android.content.Intent
import android.graphics.drawable.Drawable
import android.provider.Settings

data class AppEntry(
    val packageName: String,
    val className: String?,
    val label: String,
    val icon: Drawable
)

object AppCatalog {
    const val SETTINGS_PKG = "__android_settings__"
    private const val PREFS = "ride_prefs"
    private const val KEY_LAST_DRIVER = "last_driver_pkg"
    private const val KEY_DOCK_ENABLED = "dock_enabled"
    private const val KEY_FORCE_LANDSCAPE = "force_landscape_v2"

    val PRIORITY_PACKAGES = listOf(
        "com.app99.driver",
        "com.ubercab.driver",
        "com.waze",
        "com.google.android.apps.maps",
        "com.google.android.apps.youtube.music",
        "br.com.ifood.driver.app",
        "com.shopee.spx.driver.brazil",
        "br.com.corridaboa",
        "com.soundcloud.android",
        "com.whatsapp",
        "com.whatsapp.w4b"
    )

    val DRIVER_PACKAGES = listOf(
        "com.app99.driver",
        "com.ubercab.driver",
        "br.com.ifood.driver.app",
        "com.shopee.spx.driver.brazil",
        "br.com.corridaboa"
    )

    private val NAV_PACKAGES = listOf("com.waze", "com.google.android.apps.maps")
    private val MEDIA_PACKAGES = listOf("com.google.android.apps.youtube.music", "com.soundcloud.android")

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun getLastDriverPackage(context: Context): String? {
        val saved = prefs(context).getString(KEY_LAST_DRIVER, null)
        if (saved != null && isInstalled(context, saved)) return saved
        return DRIVER_PACKAGES.firstOrNull { isInstalled(context, it) }
    }

    fun setLastDriverPackage(context: Context, pkg: String) {
        prefs(context).edit().putString(KEY_LAST_DRIVER, pkg).apply()
    }

    fun isDockEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_DOCK_ENABLED, true)

    fun setDockEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_DOCK_ENABLED, enabled).apply()
    }

    fun isForceLandscape(context: Context): Boolean =
        prefs(context).getBoolean(KEY_FORCE_LANDSCAPE, false)

    fun setForceLandscape(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_FORCE_LANDSCAPE, enabled).apply()
    }

    fun isInstalled(context: Context, pkg: String): Boolean =
        runCatching { context.packageManager.getLaunchIntentForPackage(pkg) != null }.getOrDefault(false)

    fun resolveEntry(context: Context, pkg: String): AppEntry? {
        if (pkg == SETTINGS_PKG) return settingsEntry(context)
        val pm = context.packageManager
        val intent = runCatching { pm.getLaunchIntentForPackage(pkg) }.getOrNull() ?: return null
        val label = runCatching { pm.getApplicationInfo(pkg, 0).loadLabel(pm).toString() }.getOrDefault(pkg)
        val icon = runCatching { pm.getApplicationIcon(pkg) }.getOrNull() ?: return null
        return AppEntry(pkg, intent.component?.className, label, icon)
    }

    private fun settingsEntry(context: Context): AppEntry {
        val icon = runCatching {
            val intent = Intent(Settings.ACTION_SETTINGS)
            val ri = context.packageManager.resolveActivity(intent, 0)
            ri?.loadIcon(context.packageManager)
        }.getOrNull() ?: context.getDrawable(android.R.drawable.ic_menu_preferences)!!
        return AppEntry(SETTINGS_PKG, null, "Ajustes", icon)
    }

    fun loadAllApps(context: Context): List<AppEntry> {
        val pm = context.packageManager
        val query = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = pm.queryIntentActivities(query, 0)
        val byPkg = LinkedHashMap<String, AppEntry>()
        for (ri in resolved) {
            val ai = ri.activityInfo ?: continue
            val pkg = ai.packageName
            if (pkg == context.packageName || byPkg.containsKey(pkg)) continue
            val label = runCatching { ri.loadLabel(pm).toString() }.getOrDefault(pkg)
            val icon = runCatching { ri.loadIcon(pm) }.getOrNull() ?: continue
            byPkg[pkg] = AppEntry(pkg, ai.name, label, icon)
        }

        val ordered = ArrayList<AppEntry>(byPkg.size + 1)
        for (pkg in PRIORITY_PACKAGES) {
            byPkg.remove(pkg)?.let { ordered.add(it) }
        }
        val remaining = byPkg.values.sortedBy { it.label.lowercase() }
        ordered.addAll(remaining)
        ordered.add(settingsEntry(context))
        return ordered
    }

    fun resolveSidebarPins(context: Context): List<AppEntry> {
        val pins = ArrayList<AppEntry>(3)
        val used = HashSet<String>()

        fun pickFirst(candidates: List<String>) {
            for (pkg in candidates) {
                if (used.contains(pkg)) continue
                resolveEntry(context, pkg)?.let {
                    pins.add(it)
                    used.add(pkg)
                    return
                }
            }
        }

        pickFirst(NAV_PACKAGES)
        val driverOrder = buildList {
            getLastDriverPackage(context)?.let { add(it) }
            addAll(DRIVER_PACKAGES)
        }
        pickFirst(driverOrder)
        pickFirst(MEDIA_PACKAGES)

        if (pins.size < 3) {
            for (pkg in PRIORITY_PACKAGES) {
                if (pins.size >= 3) break
                if (used.contains(pkg)) continue
                resolveEntry(context, pkg)?.let {
                    pins.add(it)
                    used.add(pkg)
                }
            }
        }
        return pins
    }

    fun resolveFloatingDockApps(context: Context): List<AppEntry> {
        val candidates = listOf(
            "com.app99.driver",
            "com.ubercab.driver",
            "com.waze",
            "com.google.android.apps.youtube.music",
            "com.google.android.apps.maps",
            "com.soundcloud.android",
            "br.com.ifood.driver.app",
            "com.shopee.spx.driver.brazil"
        )
        val result = ArrayList<AppEntry>(4)
        for (pkg in candidates) {
            if (result.size >= 4) break
            resolveEntry(context, pkg)?.let { result.add(it) }
        }
        return result
    }

    fun launchApp(context: Context, entry: AppEntry, adjacent: Boolean = false): Boolean {
        if (entry.packageName == SETTINGS_PKG) {
            return runCatching {
                val intent = Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                true
            }.getOrDefault(false)
        }
        return launchPackage(context, entry.packageName, entry.className, adjacent)
    }

    fun launchPackage(
        context: Context,
        pkg: String,
        className: String? = null,
        adjacent: Boolean = false
    ): Boolean {
        if (pkg in DRIVER_PACKAGES) {
            setLastDriverPackage(context, pkg)
        }
        return runCatching {
            val pm = context.packageManager
            val intent = if (!className.isNullOrBlank()) {
                Intent(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_LAUNCHER)
                    .setClassName(pkg, className)
            } else {
                pm.getLaunchIntentForPackage(pkg) ?: return false
            }
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (adjacent) {
                intent.addFlags(Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT or Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
            }
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }
}
