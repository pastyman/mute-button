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
 * Android 11+ package visibility can make [Intent.resolveActivity] return null for
 * Settings / OEM screens unless `<queries>` is declared — we still **try** known
 * system intents and walk a fallback chain so Continue never becomes a silent no-op.
 */
object OverlayPermission {

    private const val TAG = "OverlayPermission"
    const val APP_PACKAGE = "com.mutebutton.overlay"

    enum class Strategy {
        /** Likely a single-app toggle page. */
        APP_SPECIFIC,
        /** Likely the full overlays list — show “find Mute Button” guidance first. */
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

    /** Primary AOSP intent targeting this package (often still a list on OEM skins). */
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

    /** Overlay list without a package URI (always resolvable on stock Settings). */
    fun overlayListIntent(): Intent =
        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)

    fun appDetailsIntent(context: Context): Intent =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
        }

    /**
     * Ordered candidates: reliable system intents first, then OEM-specific,
     * then app-details last resort. Callers should try until one starts.
     */
    fun candidates(context: Context): List<OpenPlan> {
        val pkg = context.packageName
        val manufacturer = Build.MANUFACTURER.orEmpty().lowercase()
        val brand = Build.BRAND.orEmpty().lowercase()
        val out = mutableListOf<OpenPlan>()

        // 1) System manage-overlay for this package — always try (ignore resolve).
        out += OpenPlan(
            appOverlayIntent(context),
            Strategy.LIST_WITH_GUIDANCE,
            "MANAGE_OVERLAY+package"
        )
        // 2) System manage-overlay list (no URI).
        out += OpenPlan(
            overlayListIntent(),
            Strategy.LIST_WITH_GUIDANCE,
            "MANAGE_OVERLAY"
        )

        // 3) OEM / AOSP component intents when visible.
        for (intent in oemSpecificCandidates(pkg, manufacturer, brand) + aospSpecificCandidates(pkg)) {
            if (canResolve(context, intent)) {
                out += OpenPlan(intent, Strategy.APP_SPECIFIC, describe(intent))
            }
        }

        // 4) App details — user can open permissions from there.
        out += OpenPlan(
            appDetailsIntent(context),
            Strategy.LIST_WITH_GUIDANCE,
            "APPLICATION_DETAILS"
        )

        return out.distinctBy { describe(it.intent) }
    }

    /** Best single plan for UI copy (does not mean only this intent will be tried). */
    fun plan(context: Context): OpenPlan = candidates(context).first()

    /**
     * Launch via [ActivityResultLauncher], walking fallbacks until one starts.
     * Returns whether Settings (or a fallback screen) was actually started.
     */
    fun launchWithFallbacks(
        activity: Activity,
        launcher: ActivityResultLauncher<Intent>
    ): LaunchResult {
        val plans = candidates(activity)
        var lastError: String? = null

        for (plan in plans) {
            val launch = forActivityResult(plan.intent)
            // Prefer resolve when we can see the target; always attempt known system actions.
            val systemAction = isKnownSystemSettingsAction(launch)
            if (!systemAction && !canResolve(activity, launch)) {
                Log.i(TAG, "Skip unresolved ${plan.label}")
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

        // Last ditch: startActivity without Activity Result (still better than silent no-op).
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

    private fun oemSpecificCandidates(
        pkg: String,
        manufacturer: String,
        brand: String
    ): List<Intent> {
        val out = mutableListOf<Intent>()
        val isXiaomi = listOf("xiaomi", "redmi", "poco", "blackshark").any {
            manufacturer.contains(it) || brand.contains(it)
        }
        val isSamsung = manufacturer.contains("samsung") || brand.contains("samsung")
        val isHuawei = listOf("huawei", "honor").any {
            manufacturer.contains(it) || brand.contains(it)
        }
        val isOppo = listOf("oppo", "realme", "oneplus").any {
            manufacturer.contains(it) || brand.contains(it)
        }
        val isVivo = listOf("vivo", "iqoo").any {
            manufacturer.contains(it) || brand.contains(it)
        }
        val isMeizu = manufacturer.contains("meizu") || brand.contains("meizu")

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
        if (isVivo) {
            out += Intent().apply {
                setClassName(
                    "com.vivo.permissionmanager",
                    "com.vivo.permissionmanager.activity.SoftPermissionDetailActivity"
                )
                putExtra("packagename", pkg)
                putExtra("packageName", pkg)
            }
        }
        if (isMeizu) {
            out += Intent("com.meizu.safe.security.SHOW_APPSEC").apply {
                addCategory(Intent.CATEGORY_DEFAULT)
                putExtra("packageName", pkg)
            }
        }
        if (!isXiaomi) {
            out += miuiPermEditor(pkg, "com.miui.permcenter.permissions.PermissionsEditorActivity")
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
