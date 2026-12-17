package com.mutebutton.overlay

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log

/**
 * Opens overlay / “draw over other apps” settings for **this** package
 * (`com.mutebutton.overlay`), preferring OEM per-app screens.
 *
 * Many OEMs ignore [Settings.ACTION_MANAGE_OVERLAY_PERMISSION] + `package:` and
 * still show the full apps list — [OverlayOnboardingActivity] always shows in-app
 * guidance before opening Settings, with stronger copy when
 * [OpenPlan.needsListGuidance] is true.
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
        val strategy: Strategy
    ) {
        val needsListGuidance: Boolean get() = strategy == Strategy.LIST_WITH_GUIDANCE
    }

    /** Standard AOSP-style intent (often still a list on OEM skins). */
    fun appOverlayIntent(context: Context): Intent {
        val pkg = context.packageName
        val packageUri = Uri.fromParts("package", pkg, null)
        return Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, packageUri).apply {
            putExtra("android.provider.extra.APP_PACKAGE", pkg)
            putExtra("package", pkg)
            putExtra("packageName", pkg)
            putExtra("extra_pkgname", pkg)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
    }

    /**
     * Pick the best resolvable intent for this device, OEM-first.
     * Prefer app-specific activities; fall back to manage-overlay / app details
     * marked as [Strategy.LIST_WITH_GUIDANCE].
     */
    fun plan(context: Context): OpenPlan {
        val pkg = context.packageName
        val manufacturer = Build.MANUFACTURER.orEmpty().lowercase()
        val brand = Build.BRAND.orEmpty().lowercase()

        val specific = oemSpecificCandidates(pkg, manufacturer, brand) + aospSpecificCandidates(pkg)
        for (intent in specific) {
            if (canResolve(context, intent)) {
                Log.i(TAG, "Plan APP_SPECIFIC via ${describe(intent)}")
                return OpenPlan(intent.withoutNewTaskIfNeeded(), Strategy.APP_SPECIFIC)
            }
        }

        // package: URI — still often a list on Samsung/Xiaomi/etc.
        val manage = appOverlayIntent(context)
        if (canResolve(context, manage)) {
            Log.i(TAG, "Plan LIST_WITH_GUIDANCE via MANAGE_OVERLAY + package URI")
            return OpenPlan(manage.withoutNewTaskIfNeeded(), Strategy.LIST_WITH_GUIDANCE)
        }

        val details = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", pkg, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        Log.i(TAG, "Plan LIST_WITH_GUIDANCE via APPLICATION_DETAILS")
        return OpenPlan(details.withoutNewTaskIfNeeded(), Strategy.LIST_WITH_GUIDANCE)
    }

    fun openForThisApp(context: Context) {
        val plan = plan(context)
        try {
            context.startActivity(plan.intent.apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to open overlay settings", t)
        }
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
                addFlags(defaultFlags())
            }
        }
        if (isSamsung) {
            // One UI sometimes hosts a dedicated draw-overlay details page.
            out += componentIntent(
                "com.android.settings",
                "com.android.settings.Settings\$AppDrawOverlayDetailsActivity",
                pkg
            )
            out += componentIntent(
                "com.samsung.android.lool",
                "com.samsung.android.sm.ui.battery.AppPowerManagementActivity",
                pkg
            )
        }
        if (isHuawei) {
            out += componentIntent(
                "com.huawei.systemmanager",
                "com.huawei.systemmanager.addviewmonitor.AddViewMonitorActivity",
                pkg
            )
            out += componentIntent(
                "com.huawei.systemmanager",
                "com.huawei.notificationmanager.ui.NotificationManagmentActivity",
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
            out += componentIntent(
                "com.coloros.safecenter",
                "com.coloros.privacypermissionsentry.PermissionTopActivity",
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
                addFlags(defaultFlags())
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
                addFlags(defaultFlags())
            }
        }

        // Also try common OEM intents regardless of manufacturer string (custom ROMs).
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
                putExtra(":settings:show_fragment_args", packageExtras(pkg))
                addFlags(defaultFlags())
            },
            Intent().apply {
                component = ComponentName(
                    "com.android.settings",
                    "com.android.settings.Settings\$AppDrawOverlayDetailsActivity"
                )
                data = packageUri
                putExtra("package", pkg)
                addFlags(defaultFlags())
            }
        )
    }

    private fun miuiPermEditor(pkg: String, activity: String): Intent {
        return Intent("miui.intent.action.APP_PERM_EDITOR").apply {
            setClassName("com.miui.securitycenter", activity)
            putExtra("extra_pkgname", pkg)
            addFlags(defaultFlags())
        }
    }

    private fun componentIntent(pkg: String, cls: String, appPkg: String): Intent {
        return Intent().apply {
            component = ComponentName(pkg, cls)
            data = Uri.fromParts("package", appPkg, null)
            putExtra("package", appPkg)
            putExtra("packageName", appPkg)
            putExtra("extra_pkgname", appPkg)
            addFlags(defaultFlags())
        }
    }

    private fun packageExtras(pkg: String) = android.os.Bundle().apply {
        putString("package", pkg)
        putString(":settings:extra_fragment_arg_key", pkg)
    }

    private fun defaultFlags(): Int =
        Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP

    private fun Intent.withoutNewTaskIfNeeded(): Intent = apply {
        // Activity Result launches from an Activity should not force NEW_TASK.
        flags = flags and Intent.FLAG_ACTIVITY_NEW_TASK.inv()
    }

    private fun canResolve(context: Context, intent: Intent): Boolean {
        return try {
            intent.resolveActivity(context.packageManager) != null
        } catch (_: Throwable) {
            false
        }
    }

    private fun describe(intent: Intent): String {
        return "action=${intent.action} component=${intent.component} data=${intent.data}"
    }
}
