package com.example.util

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.core.content.ContextCompat

data class AppAccessStatus(
    val allFilesAccess: Boolean,
    val notificationsGranted: Boolean,
    val nearbyWifiGranted: Boolean,
    val legacyStorageGranted: Boolean,
    val linkedSafCount: Int = 0,
    val autoLinkedSdCount: Int = 0
) {
    val allRequiredGranted: Boolean
        get() = allFilesAccess && notificationsGranted && nearbyWifiGranted

    val missingCount: Int
        get() = listOf(allFilesAccess, notificationsGranted, nearbyWifiGranted).count { !it }
}

object PermissionHelper {

    fun hasAllFilesAccess(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching { Environment.isExternalStorageManager() }.getOrDefault(false)
        } else {
            hasLegacyStorageAccess(context)
        }
    }

    fun hasLegacyStorageAccess(context: Context): Boolean {
        val readGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_EXTERNAL_STORAGE
        ) == PackageManager.PERMISSION_GRANTED
        val writeGranted = if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.Q) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        return readGranted && writeGranted
    }

    fun hasNotificationAccess(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun hasNearbyWifiAccess(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.NEARBY_WIFI_DEVICES
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun checkAccessStatus(
        context: Context,
        linkedSafCount: Int = 0,
        autoLinkedSdCount: Int = 0
    ): AppAccessStatus {
        return AppAccessStatus(
            allFilesAccess = hasAllFilesAccess(context),
            notificationsGranted = hasNotificationAccess(context),
            nearbyWifiGranted = hasNearbyWifiAccess(context),
            legacyStorageGranted = hasLegacyStorageAccess(context),
            linkedSafCount = linkedSafCount,
            autoLinkedSdCount = autoLinkedSdCount
        )
    }

    fun getMissingRuntimePermissions(context: Context): Array<String> {
        val needed = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (!hasNotificationAccess(context)) {
                needed.add(Manifest.permission.POST_NOTIFICATIONS)
            }
            if (!hasNearbyWifiAccess(context)) {
                needed.add(Manifest.permission.NEARBY_WIFI_DEVICES)
            }
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            if (ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.READ_EXTERNAL_STORAGE
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                needed.add(Manifest.permission.READ_EXTERNAL_STORAGE)
            }
            if (ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                needed.add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            }
        } else if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.S_V2 && !hasAllFilesAccess(context)) {
            if (ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.READ_EXTERNAL_STORAGE
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                needed.add(Manifest.permission.READ_EXTERNAL_STORAGE)
            }
        }
        return needed.toTypedArray()
    }

    /**
     * Ordered candidate intents to open the "All files access" toggle on Android 11+.
     * Never gates on resolveActivity(), which returns null on Android 11+ when package
     * visibility filters Settings activities.
     */
    fun buildAllFilesAccessIntents(context: Context): List<Intent> {
        val intents = mutableListOf<Intent>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            intents.add(
                Intent(
                    Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    Uri.fromParts("package", context.packageName, null)
                )
            )
            intents.add(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
        }
        intents.add(buildAppSettingsIntent(context))
        return intents
    }

    fun buildAllFilesAccessIntent(context: Context): Intent {
        return buildAllFilesAccessIntents(context).first()
    }

    fun buildAppSettingsIntent(context: Context): Intent {
        return Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", context.packageName, null)
        )
    }

    /**
     * Launches Android's per-app "All files access" Settings screen directly from the host
     * Activity (avoiding StartActivityForResult + singleTask conflicts), automatically
     * falling back to the global All Files Access list and then App Info on OEM devices.
     */
    fun launchAllFilesAccessSettings(context: Context): Boolean {
        return launchFirstSupportedIntent(context, buildAllFilesAccessIntents(context))
    }

    fun launchAppSettings(context: Context): Boolean {
        return launchFirstSupportedIntent(context, listOf(buildAppSettingsIntent(context)))
    }

    fun launchUnknownAppSourcesSettings(context: Context): Boolean {
        val intents = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                add(
                    Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.fromParts("package", context.packageName, null)
                    )
                )
            }
            add(buildAppSettingsIntent(context))
        }
        return launchFirstSupportedIntent(context, intents)
    }

    private fun launchFirstSupportedIntent(context: Context, intents: List<Intent>): Boolean {
        val hostActivity = context.findActivity()
        for (rawIntent in intents) {
            val intent = Intent(rawIntent).apply {
                if (hostActivity == null) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            val launched = runCatching {
                if (hostActivity != null) {
                    hostActivity.startActivity(intent)
                } else {
                    context.startActivity(intent)
                }
                true
            }.getOrDefault(false)
            if (launched) return true
        }
        return false
    }

    private tailrec fun Context.findActivity(): Activity? = when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }
}
