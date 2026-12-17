package com.mutebutton.overlay

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.activity.result.ActivityResultLauncher

/**
 * Opens overlay / “draw over other apps” settings for **this** package.
 *
 * Preference order (OEM deep-links + coach):
 * 1. OEM **single-app** overlay / permission screens
 * 2. AOSP package-specific overlay screens
 * 3. List / app-details only as last resort
 *
 * Android 11+ `<queries>` + try/catch fallbacks keep Continue from silently no-op’ing.
 */
object OverlayPermission {

    private const val TAG = "OverlayPermission"
    const val APP_PACKAGE = "com.mutebutton.overlay"

    enum class Strategy {
        /** Single-app toggle — coach: turn on for Mute Button. */
        APP_SPECIFIC,
        /** Full apps list — coach: find Mute Button, then allow. */
        LIST_WITH_GUIDANCE
    }

    data class OpenPlan(
        val intent: Intent,
        val strategy: Strategy,
        val label: String
    ) {
        val needsListGuidance: Boolean get() = strategy == Strategy.LIST_WITH_GUIDANCE
    }

    data class LaunchResult(
        val started: Boolean,
        val plan: OpenPlan?,
        val errorMessage: String? = null
    )

    fun appOverlayIntent(context: Context): Intent {
        val pkg = context.packageName
        return Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.fromParts("package", pkg, null)
        ).apply {
            putExtra("android.provider.extra.APP_PACKAGE", pkg)
            putExtra("package", pkg)
            putExtra("packageName", pkg)
            putExtra("extra_pkgname", pkg)
        }
    }

    fun overlayListIntent(): Intent =
        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)

    fun appDetailsIntent(context: Context): Intent =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
        }

    /**
     * Ordered candidates for launch + coach copy.
     * OEM single-app → AOSP package-specific → list last.
     */
    fun candidates(context: Context): List<OpenPlan> {
        val pkg = context.packageName
        val manufacturer = Build.MANUFACTURER.orEmpty().lowercase()
        val brand = Build.BRAND.orEmpty().lowercase()
        val out = mutableListOf<OpenPlan>()

        // 1) OEM single-app deep-links (preferred).
        for (intent in oemSingleAppCandidates(pkg, manufacturer, brand)) {
            out += OpenPlan(intent, Strategy.APP_SPECIFIC, "OEM:" + describe(intent))
        }

        // 2) AOSP package-specific overlay activities / manage-overlay + package URI.
        for (intent in aospSpecificCandidates(pkg)) {
            out += OpenPlan(intent, Strategy.APP_SPECIFIC, "AOSP:" + describe(intent))
        }
        out += OpenPlan(
            appOverlayIntent(context),
            // Many OEMs still dump into a list even with package: — coach for list to be safe.
            Strategy.LIST_WITH_GUIDANCE,
            "MANAGE_OVERLAY+package"
        )

        // 3) List / last-resort only.
        for (intent in oemListCandidates(pkg, manufacturer, brand)) {
            out += OpenPlan(intent, Strategy.LIST_WITH_GUIDANCE, "OEM_LIST:" + describe(intent))
        }
        out += OpenPlan(
            overlayListIntent(),
            Strategy.LIST_WITH_GUIDANCE,
            "MANAGE_OVERLAY"
        )
        out += OpenPlan(
            appDetailsIntent(context),
            Strategy.LIST_WITH_GUIDANCE,
            "APPLICATION_DETAILS"
        )

        return out.distinctBy { describe(it.intent) }
    }

    /** Preferred plan for coach UI (first candidate in preference order). */
    fun plan(context: Context): OpenPlan {
        val all = candidates(context)
        // Prefer a resolvable OEM/AOSP single-app plan for copy when visible.
        all.firstOrNull {
            it.strategy == Strategy.APP_SPECIFIC && canResolve(context, it.intent)
        }?.let { return it }
        return all.first()
    }

    fun launchWithFallbacks(
        activity: Activity,
        launcher: ActivityResultLauncher<Intent>
    ): LaunchResult {
        val plans = candidates(activity)
        var lastError: String? = null

        for (plan in plans) {
            val launch = forActivityResult(plan.intent)
            val systemAction = isKnownSystemSettingsAction(launch)
            // Always attempt system settings actions; OEM/AOSP components only if resolved
            // OR try anyway for OEM single-app (ActivityNotFound skips).
            if (!systemAction && !canResolve(activity, launch) && plan.strategy != Strategy.APP_SPECIFIC) {
                Log.i(TAG, "Skip unresolved list candidate ${plan.label}")
                continue
            }
            try {
                Log.i(TAG, "Launching ${plan.label}: ${describe(launch)}")
                launcher.launch(launch)
                return LaunchResult(started = true, plan = plan)
            } catch (e: ActivityNotFoundException) {
                lastError = e.message
                Log.w(TAG, "ActivityNotFound for ${plan.label}", e)
            } catch (t: Throwable) {
                lastError = t.message
                Log.w(TAG, "Launch failed for ${plan.label}", t)
            }
        }

        for (plan in plans) {
            try {
                activity.startActivity(
                    Intent(plan.intent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
                Log.i(TAG, "Fallback startActivity OK: ${plan.label}")
                return LaunchResult(started = true, plan = plan)
            } catch (t: Throwable) {
                lastError = t.message
                Log.w(TAG, "startActivity failed for ${plan.label}", t)
            }
        }

        Log.e(TAG, "All overlay-settings launches failed: $lastError")
        return LaunchResult(
            started = false,
            plan = null,
            errorMessage = lastError ?: "No settings activity available"
        )
    }

    fun openForThisApp(context: Context): Boolean {
        for (plan in candidates(context)) {
            try {
                context.startActivity(
                    Intent(plan.intent).addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    )
                )
                return true
            } catch (t: Throwable) {
                Log.w(TAG, "openForThisApp failed for ${plan.label}", t)
            }
        }
        return false
    }

    private fun isKnownSystemSettingsAction(intent: Intent): Boolean {
        val action = intent.action ?: return false
        return action == Settings.ACTION_MANAGE_OVERLAY_PERMISSION ||
            action == Settings.ACTION_APPLICATION_DETAILS_SETTINGS ||
            action == Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS
    }

    private fun forActivityResult(intent: Intent): Intent =
        Intent(intent).apply {
            flags = flags and Intent.FLAG_ACTIVITY_NEW_TASK.inv()
        }

    private fun oemSingleAppCandidates(
        pkg: String,
        manufacturer: String,
        brand: String
    ): List<Intent> {
        val out = mutableListOf<Intent>()
        val isXiaomi = listOf("xiaomi", "redmi", "poco", "blackshark").any {
            manufacturer.contains(it) || brand.contains(it)
        }
        val isSamsung = manufacturer.contains("samsung") || brand.contains("samsung")
        val isVivo = listOf("vivo", "iqoo").any {
            manufacturer.contains(it) || brand.contains(it)
        }
        val isMeizu = manufacturer.contains("meizu") || brand.contains("meizu")
        val isHuawei = listOf("huawei", "honor").any {
            manufacturer.contains(it) || brand.contains(it)
        }

        if (isXiaomi) {
            out += miuiPermEditor(pkg, "com.miui.permcenter.permissions.PermissionsEditorActivity")
            out += miuiPermEditor(pkg, "com.miui.permcenter.permissions.AppPermissionsEditorActivity")
            out += Intent("miui.intent.action.APP_PERM_EDITOR").apply {
                putExtra("extra_pkgname", pkg)
            }
        }
        if (isSamsung) {
            out += componentIntent(
                "com.android.settings",
                "com.android.settings.Settings\$AppDrawOverlayDetailsActivity",
                pkg
            )
        }
        if (isVivo) {
            out += Intent().apply {
                setClassName(
                    "com.vivo.permissionmanager",
                    "com.vivo.permissionmanager.activity.SoftPermissionDetailActivity"
                )
                putExtra("packagename", pkg)
                putExtra("packageName", pkg)
            }
            out += componentIntent(
                "com.iqoo.secure",
                "com.iqoo.secure.ui.phoneoptimize.FloatWindowManager",
                pkg
            )
        }
        if (isMeizu) {
            out += Intent("com.meizu.safe.security.SHOW_APPSEC").apply {
                addCategory(Intent.CATEGORY_DEFAULT)
                putExtra("packageName", pkg)
            }
        }
        if (isHuawei) {
            // Best-effort single-app entry when present on device.
            out += Intent().apply {
                setClassName(
                    "com.huawei.systemmanager",
                    "com.huawei.permissionmanager.ui.MainActivity"
                )
                putExtra("packageName", pkg)
                putExtra("package", pkg)
            }
        }

        // Custom ROMs / mismatched manufacturer strings — still try MIUI editor lightly.
        if (!isXiaomi) {
            out += Intent("miui.intent.action.APP_PERM_EDITOR").apply {
                putExtra("extra_pkgname", pkg)
            }
        }
        return out
    }

    private fun oemListCandidates(
        pkg: String,
        manufacturer: String,
        brand: String
    ): List<Intent> {
        val out = mutableListOf<Intent>()
        val isHuawei = listOf("huawei", "honor").any {
            manufacturer.contains(it) || brand.contains(it)
        }
        val isOppo = listOf("oppo", "realme", "oneplus").any {
            manufacturer.contains(it) || brand.contains(it)
        }

        if (isHuawei) {
            out += componentIntent(
                "com.huawei.systemmanager",
                "com.huawei.systemmanager.addviewmonitor.AddViewMonitorActivity",
                pkg
            )
        }
        if (isOppo) {
            out += componentIntent(
                "com.coloros.safecenter",
                "com.coloros.safecenter.sysfloatwindow.FloatWindowListActivity",
                pkg
            )
            out += componentIntent(
                "com.oppo.safe",
                "com.oppo.safe.permission.floatwindow.FloatWindowListActivity",
                pkg
            )
        }
        return out
    }

    private fun aospSpecificCandidates(pkg: String): List<Intent> {
        val packageUri = Uri.fromParts("package", pkg, null)
        return listOf(
            Intent().apply {
                component = ComponentName(
                    "com.android.settings",
                    "com.android.settings.Settings\$AppDrawOverlaySettingsActivity"
                )
                data = packageUri
                putExtra("package", pkg)
            },
            Intent().apply {
                component = ComponentName(
                    "com.android.settings",
                    "com.android.settings.Settings\$AppDrawOverlayDetailsActivity"
                )
                data = packageUri
                putExtra("package", pkg)
            }
        )
    }

    private fun miuiPermEditor(pkg: String, activity: String): Intent {
        return Intent("miui.intent.action.APP_PERM_EDITOR").apply {
            setClassName("com.miui.securitycenter", activity)
            putExtra("extra_pkgname", pkg)
        }
    }

    private fun componentIntent(pkg: String, cls: String, appPkg: String): Intent {
        return Intent().apply {
            component = ComponentName(pkg, cls)
            data = Uri.fromParts("package", appPkg, null)
            putExtra("package", appPkg)
            putExtra("packageName", appPkg)
            putExtra("extra_pkgname", appPkg)
        }
    }

    private fun canResolve(context: Context, intent: Intent): Boolean {
        return try {
            val pm = context.packageManager
            val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.resolveActivity(
                    intent,
                    PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong())
                )
            } else {
                @Suppress("DEPRECATION")
                pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
            }
            resolved != null
        } catch (_: Throwable) {
            false
        }
    }

    private fun describe(intent: Intent): String {
        return "action=${intent.action} component=${intent.component} data=${intent.data}"
    }
}
