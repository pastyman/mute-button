package com.mutebutton.overlay

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.util.Log

/**
 * Opens the **per-app** “Display over other apps” screen for this package.
 *
 * Always includes `package:<applicationId>` data. Never launches
 * [Settings.ACTION_MANAGE_OVERLAY_PERMISSION] without a package URI — that shows
 * the generic list of apps, which is what we must avoid.
 */
object OverlayPermission {

    private const val TAG = "OverlayPermission"

    /** Build the canonical deep-link intent for [context]'s overlay toggle. */
    fun appOverlayIntent(context: Context): Intent {
        val pkg = context.packageName
        val packageUri = Uri.fromParts("package", pkg, null)
        return Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, packageUri).apply {
            // Belt-and-suspenders for OEMs that read extras instead of data.
            putExtra("android.provider.extra.APP_PACKAGE", pkg)
            putExtra("package", pkg)
            putExtra("packageName", pkg)
            putExtra("extra_pkgname", pkg)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
    }

    /**
     * Try stock Settings components that host the single-app draw-overlay page,
     * then the standard action+package URI, then app details as last resort.
     */
    fun openForThisApp(context: Context) {
        val pkg = context.packageName
        val packageUri = Uri.fromParts("package", pkg, null)

        val candidates = buildList {
            // AOSP single-app draw-overlay settings (when present).
            add(
                Intent().apply {
                    component = ComponentName(
                        "com.android.settings",
                        "com.android.settings.Settings\$AppDrawOverlaySettingsActivity"
                    )
                    data = packageUri
                    putExtra(":settings:show_fragment_args", packageExtras(pkg))
                    putExtra("package", pkg)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                }
            )
            add(appOverlayIntent(context))
            // Explicit setData form (some OEM Intent filters are picky).
            add(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION).apply {
                    data = packageUri
                    putExtra("android.provider.extra.APP_PACKAGE", pkg)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                }
            )
            // Last resort: app info (user can open “Display over other apps” from there).
            add(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                }
            )
        }

        for (intent in candidates) {
            // Never fire manage-overlay without package data (generic list).
            if (intent.action == Settings.ACTION_MANAGE_OVERLAY_PERMISSION &&
                intent.data?.scheme != "package"
            ) {
                Log.w(TAG, "Skipping overlay intent without package data")
                continue
            }
            try {
                if (intent.resolveActivity(context.packageManager) != null) {
                    Log.i(TAG, "Opening overlay settings via $intent data=${intent.data}")
                    context.startActivity(intent)
                    return
                }
            } catch (e: ActivityNotFoundException) {
                Log.w(TAG, "Activity not found for $intent", e)
            } catch (t: Throwable) {
                Log.w(TAG, "Failed to start $intent", t)
            }
        }
        Log.e(TAG, "No activity could open overlay settings for $pkg")
    }

    private fun packageExtras(pkg: String) = android.os.Bundle().apply {
        putString("package", pkg)
        putString(":settings:extra_fragment_arg_key", pkg)
    }
}
