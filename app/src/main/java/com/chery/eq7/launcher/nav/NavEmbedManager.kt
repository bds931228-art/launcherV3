package com.chery.eq7.launcher.nav

import android.app.Activity
import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.view.View
import android.view.ViewGroup
import com.chery.eq7.launcher.model.NavAppOption
import com.chery.eq7.launcher.util.CrashLogger
import java.lang.reflect.Method

/**
 * Embeds a REAL installed navigation app inside the center cockpit panel.
 * Keeps ActivityView alive across center-tab switches so maps do not reload.
 */
class NavEmbedManager(private val activity: Activity) {

    private var activityViewInstance: View? = null
    var embeddedPackage: String? = null
        private set

    fun isEmbeddedActive(): Boolean = activityViewInstance != null

    private val knownPackages = setOf(
        "com.waze",
        "app.organicmaps",
        "net.osmand",
        "net.osmand.plus",
        "com.google.android.apps.maps",
        "com.autonavi.amapauto",
        "com.autonavi.minimap",
        "com.baidu.BaiduMap",
        "ru.yandex.yandexnavi",
        "com.sygic.aura",
        "com.here.app.maps",
        "cz.seznam.mapy"
    )

    fun listAllLaunchableApps(): List<NavAppOption> {
        val pm = activity.packageManager
        return pm.getInstalledApplications(0)
            .filter { it.packageName != activity.packageName && pm.getLaunchIntentForPackage(it.packageName) != null }
            .map {
                val label = runCatching { pm.getApplicationLabel(it).toString() }.getOrDefault(it.packageName)
                val icon = runCatching { pm.getApplicationIcon(it) }.getOrNull()
                NavAppOption(label, it.packageName, knownPackages.contains(it.packageName), icon)
            }
            .sortedWith(compareByDescending<NavAppOption> { it.isKnownNav }.thenBy { it.label.lowercase() })
    }

    fun resolveLabel(packageName: String?): String? {
        if (packageName.isNullOrBlank()) return null
        return runCatching {
            val pm = activity.packageManager
            val info = pm.getApplicationInfo(packageName, 0)
            pm.getApplicationLabel(info).toString()
        }.getOrNull()
    }

    /**
     * Launches or reuses an embedded navigation app inside [persistentHost].
     */
    fun embedOrLaunch(packageName: String, persistentHost: ViewGroup): String {
        val launchIntent = activity.packageManager.getLaunchIntentForPackage(packageName)
            ?: return "App not installed: $packageName"

        // Reuse already-alive ActivityView for the exact same package
        if (activityViewInstance != null && embeddedPackage == packageName) {
            if (activityViewInstance?.parent !== persistentHost) {
                (activityViewInstance?.parent as? ViewGroup)?.removeView(activityViewInstance)
                persistentHost.addView(
                    activityViewInstance,
                    ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                )
            }
            persistentHost.visibility = View.VISIBLE
            return "Resumed live map: $packageName"
        }

        // Strategy 1: Try Android 9 hidden ActivityView (priv-app/system-signed builds)
        val embedded = tryActivityView(packageName, launchIntent, persistentHost)
        if (embedded) return "Embedded via ActivityView: $packageName"

        // Strategy 2: Freeform window launched onto the exact screen bounds of the center panel
        val rect = Rect()
        persistentHost.getGlobalVisibleRect(rect)
        val freeformOk = tryFreeformBoundsLaunch(launchIntent, rect)
        if (freeformOk) return "Launched in Freeform bounds (${rect.width()}x${rect.height()}): $packageName"

        // Strategy 3: Plain launch fallback so navigation still works
        return try {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            activity.startActivity(launchIntent)
            "Firmware blocked embedding; opened directly: $packageName"
        } catch (t: Throwable) {
            CrashLogger.appendMessage(activity, "NavEmbed", "Launch failed: ${t.message}")
            "Launch failed: ${t.message}"
        }
    }

    private fun tryActivityView(packageName: String, intent: Intent, hostContainer: ViewGroup): Boolean {
        return try {
            releaseActivityView()
            val avClass = Class.forName("android.app.ActivityView")
            val ctor = avClass.getConstructor(Context::class.java)
            val view = ctor.newInstance(activity) as View
            hostContainer.removeAllViews()
            hostContainer.addView(
                view,
                ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            )
            hostContainer.visibility = View.VISIBLE
            val startMethod: Method = avClass.getMethod("startActivity", Intent::class.java)
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startMethod.invoke(view, intent)
            activityViewInstance = view
            embeddedPackage = packageName
            true
        } catch (_: Throwable) {
            releaseActivityView()
            false
        }
    }

    private fun tryFreeformBoundsLaunch(intent: Intent, bounds: Rect): Boolean {
        if (bounds.width() < 100 || bounds.height() < 100) return false
        return try {
            val opts = ActivityOptions.makeBasic()
            opts.launchBounds = bounds
            runCatching {
                val m = ActivityOptions::class.java.getMethod(
                    "setLaunchWindowingMode", Int::class.javaPrimitiveType
                )
                m.invoke(opts, 5)
            }
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT)
            activity.startActivity(intent, opts.toBundle())
            true
        } catch (_: Throwable) {
            false
        }
    }

    fun releaseActivityView() {
        val av = activityViewInstance ?: return
        runCatching { av.javaClass.getMethod("release").invoke(av) }
        (av.parent as? ViewGroup)?.removeView(av)
        activityViewInstance = null
        embeddedPackage = null
    }
}
