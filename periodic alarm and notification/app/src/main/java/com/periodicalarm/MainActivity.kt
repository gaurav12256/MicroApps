package com.periodicalarm

import android.Manifest
import android.app.AppOpsManager
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import com.periodicalarm.navigation.PeriodicAlarmNavHost
import com.periodicalarm.ui.theme.PeriodicAlarmTheme
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* Permission result handled silently; app works with or without */ }

    /** Whether the Xiaomi/MIUI permissions explainer should be visible right now. */
    private var showMiuiPrompt by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Request POST_NOTIFICATIONS permission on Android 13+
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(
                    this, Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        var redirectedForFullScreenIntent = false

        // Check if USE_FULL_SCREEN_INTENT is granted (Android 14+ denies it by default).
        // Must use NotificationManager.canUseFullScreenIntent(): checkSelfPermission()
        // always reports GRANTED because the revocation is tracked as an AppOp, so the
        // prompt would never fire and alarms would fail to appear over the lock screen.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val notificationManager = getSystemService(NotificationManager::class.java)
            if (notificationManager?.canUseFullScreenIntent() == false) {
                // Direct user to system settings to grant the permission
                val intent = Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT).apply {
                    setData(Uri.parse("package:$packageName"))
                }
                startActivity(intent)
                redirectedForFullScreenIntent = true
            }
        }

        evaluateMiuiPrompt(initialLaunch = true, redirected = redirectedForFullScreenIntent)

        setContent {
            PeriodicAlarmTheme {
                PeriodicAlarmNavHost()

                if (showMiuiPrompt) {
                    MiuiPermissionsDialog(
                        onOpenSettings = {
                            showMiuiPrompt = false
                            openMiuiPermissionEditor()
                        },
                        onDismiss = { showMiuiPrompt = false },
                        onDontAskAgain = {
                            showMiuiPrompt = false
                            prefs().edit().putBoolean(KEY_MIUI_PROMPT_SUPPRESSED, true).apply()
                        },
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Re-check when the user comes back from Settings: clear the prompt if the
        // permission is now granted, surface it again if they backed out silently.
        if (isMiuiDevice()) evaluateMiuiPrompt(initialLaunch = false, redirected = false)
    }

    private fun prefs() = getSharedPreferences(PREFS, MODE_PRIVATE)

    /**
     * Decide whether the MIUI explainer should be shown.
     *
     * MIUI's toggles have no public API, but the autostart state is readable through the
     * vendor AppOps extension. When it reads as allowed we stay quiet; when it reads as
     * denied — or cannot be read at all — we ask on every launch unless the user chose
     * "Don't ask again".
     */
    private fun evaluateMiuiPrompt(initialLaunch: Boolean, redirected: Boolean) {
        if (!isMiuiDevice()) return
        val autoStartAllowed = miuiAutoStartAllowed()
        if (autoStartAllowed == true) {
            // Everything essential is enabled — reset any earlier suppression.
            prefs().edit().putBoolean(KEY_MIUI_PROMPT_SUPPRESSED, false).apply()
            showMiuiPrompt = false
            return
        }
        if (prefs().getBoolean(KEY_MIUI_PROMPT_SUPPRESSED, false)) return
        // Avoid stacking prompts on top of the system full-screen-intent page.
        if (initialLaunch && redirected) return
        showMiuiPrompt = true
    }

    /** True/false from MIUI's AppOps; null when this ROM hides it from us. */
    private fun miuiAutoStartAllowed(): Boolean? = runCatching {
        val appOps = getSystemService(AppOpsManager::class.java) ?: return@runCatching null
        val method = appOps.javaClass.getMethod(
            "checkOpNoThrow",
            Int::class.javaPrimitiveType,
            Int::class.javaPrimitiveType,
            String::class.java,
        )
        val mode = method.invoke(
            appOps, MIUI_OP_AUTO_START, Process.myUid(), packageName,
        ) as Int
        mode == AppOpsManager.MODE_ALLOWED
    }.getOrNull()

    private fun isMiuiDevice(): Boolean =
        Build.MANUFACTURER.contains("xiaomi", ignoreCase = true) ||
                Build.MANUFACTURER.contains("redmi", ignoreCase = true)

    /**
     * Opens the MIUI security-center permission editor for this app so the user can
     * enable Autostart / pop-up windows / lock-screen display. Tries the known editor
     * activities in order (names vary across MIUI versions) and falls back to the
     * standard app-details page.
     */
    private fun openMiuiPermissionEditor() {
        val editors = listOf(
            Intent("miui.intent.action.APP_PERM_EDITOR").apply {
                setClassName(
                    "com.miui.securitycenter",
                    "com.miui.permcenter.permissions.PermissionsEditorActivity",
                )
                putExtra(EXTRA_PKG_NAME, packageName)
            },
            Intent("miui.intent.action.APP_PERM_EDITOR").apply {
                setClassName(
                    "com.miui.securitycenter",
                    "com.miui.permcenter.permissions.PermissionsActivity",
                )
                putExtra(EXTRA_PKG_NAME, packageName)
            },
            Intent().apply {
                setClassName(
                    "com.miui.securitycenter",
                    "com.miui.permcenter.autostart.AutoStartManagementActivity",
                )
            },
        )
        for (intent in editors) {
            try {
                startActivity(intent)
                return
            } catch (_: ActivityNotFoundException) {
                // Try the next known component.
            } catch (_: SecurityException) {
                break
            }
        }
        // Last resort: the ordinary app info screen, where all MIUI toggles live too.
        runCatching {
            startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).setData(
                    Uri.parse("package:$packageName")
                )
            )
        }
    }

    private companion object {
        const val PREFS = "app_settings"
        const val KEY_MIUI_PROMPT_SUPPRESSED = "miui_permissions_prompt_suppressed"
        const val EXTRA_PKG_NAME = "extra_pkgname"

        /** MIUI-specific AppOps code for the Autostart permission. */
        const val MIUI_OP_AUTO_START = 10008
    }
}

@Composable
private fun MiuiPermissionsDialog(
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit,
    onDontAskAgain: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Allow alarms over the lock screen") },
        text = {
            Text(
                "On Xiaomi/Redmi phones, permissions must be switched on manually " +
                        "or alarms will ring without appearing:\n\n" +
                        "1. Autostart\n" +
                        "2. Display pop-up windows while running in background\n" +
                        "3. Show on Lock screen\n\n" +
                        "Tap Open settings to enable them now."
            )
        },
        confirmButton = {
            TextButton(onClick = onOpenSettings) { Text("Open settings") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onDontAskAgain) { Text("Don't ask again") }
                TextButton(onClick = onDismiss) { Text("Not now") }
            }
        },
    )
}
