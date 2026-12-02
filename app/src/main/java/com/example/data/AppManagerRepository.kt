package com.example.data

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.example.model.InstalledAppInfo
import com.example.model.NodeRef
import java.io.File

class AppManagerRepository(
    private val context: Context,
    private val ops: FileOperationsHelper
) {
    private val pm: PackageManager get() = context.packageManager

    fun loadInstalledApps(): List<InstalledAppInfo> {
        val launcherIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val resolveInfos = pm.queryIntentActivities(launcherIntent, PackageManager.MATCH_ALL)
        val seenPackages = hashSetOf<String>()
        val result = mutableListOf<InstalledAppInfo>()

        for (ri in resolveInfos) {
            val pkgName = ri.activityInfo?.packageName ?: continue
            if (!seenPackages.add(pkgName)) continue
            val pkgInfo = runCatching { pm.getPackageInfo(pkgName, 0) }.getOrNull() ?: continue
            val appInfo = pkgInfo.applicationInfo ?: continue
            val label = runCatching { pm.getApplicationLabel(appInfo).toString() }.getOrDefault(pkgName)
            val apkPath = appInfo.sourceDir ?: ""
            val apkSize = if (apkPath.isNotEmpty()) runCatching { File(apkPath).length() }.getOrDefault(0L) else 0L
            val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            val vCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pkgInfo.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                pkgInfo.versionCode.toLong()
            }
            result.add(
                InstalledAppInfo(
                    label = label,
                    packageName = pkgName,
                    versionName = pkgInfo.versionName ?: "1.0",
                    versionCode = vCode,
                    apkPath = apkPath,
                    apkSizeBytes = apkSize,
                    lastUpdateTime = pkgInfo.lastUpdateTime,
                    isSystemApp = isSystem
                )
            )
        }
        return result.sortedBy { it.label.lowercase() }
    }

    fun loadAppIconBitmap(packageName: String): Bitmap? {
        return runCatching {
            val drawable = pm.getApplicationIcon(packageName)
            drawableToBitmap(drawable)
        }.getOrNull()
    }

    private fun drawableToBitmap(drawable: Drawable): Bitmap {
        if (drawable is BitmapDrawable && drawable.bitmap != null) {
            return drawable.bitmap
        }
        val w = drawable.intrinsicWidth.coerceAtLeast(96)
        val h = drawable.intrinsicHeight.coerceAtLeast(96)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, canvas.width, canvas.height)
        drawable.draw(canvas)
        return bitmap
    }

    fun launchApp(packageName: String): Boolean {
        val intent = pm.getLaunchIntentForPackage(packageName) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    fun openAppSettings(packageName: String) {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    fun exportApkToFolder(app: InstalledAppInfo, destDirRef: NodeRef): Boolean {
        if (app.apkPath.isBlank()) return false
        val srcFile = File(app.apkPath)
        if (!srcFile.exists() || !srcFile.canRead()) return false
        val cleanName = "${app.label.replace(Regex("[^a-zA-Z0-9._-]"), "_")}_${app.versionName}.apk"
        return ops.copyNodeTo(NodeRef.LocalFile(srcFile.absolutePath), destDirRef, cleanName)
    }

    fun prepareApkShareUris(apps: List<InstalledAppInfo>): ArrayList<Uri> {
        val shareDir = File(context.cacheDir, "shared_apks").apply { mkdirs() }
        // Clean up previous share batch files so cache stays tidy
        shareDir.listFiles()?.forEach { runCatching { it.delete() } }

        val uris = ArrayList<Uri>()
        val usedNames = hashSetOf<String>()
        for (app in apps) {
            if (app.apkPath.isBlank()) continue
            val src = File(app.apkPath)
            if (!src.exists() || !src.canRead()) continue
            val safeLabel = app.label.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { app.packageName }
            val safeVer = app.versionName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            var fileName = "${safeLabel}_${safeVer}.apk"
            if (!usedNames.add(fileName.lowercase())) {
                fileName = "${safeLabel}_${app.packageName}.apk"
                usedNames.add(fileName.lowercase())
            }
            val cacheApk = File(shareDir, fileName)
            val copied = runCatching { src.copyTo(cacheApk, overwrite = true); true }.getOrDefault(false)
            if (copied) {
                runCatching {
                    FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", cacheApk)
                }.getOrNull()?.let { uris.add(it) }
            }
        }
        return uris
    }

    fun launchShareIntent(uris: ArrayList<Uri>, apps: List<InstalledAppInfo>): Boolean {
        if (uris.isEmpty()) return false
        val mime = "application/vnd.android.package-archive"
        val title = if (uris.size == 1) {
            "Share ${apps.firstOrNull()?.label ?: "App"} APK"
        } else {
            "Share ${uris.size} APKs"
        }

        val clipData = android.content.ClipData.newRawUri(title, uris.first()).apply {
            for (i in 1 until uris.size) {
                addItem(android.content.ClipData.Item(uris[i]))
            }
        }

        val shareIntent = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, uris.first())
                this.clipData = clipData
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = mime
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                this.clipData = clipData
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }

        val chooser = Intent.createChooser(shareIntent, title).apply {
            this.clipData = clipData
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(chooser)
            true
        }.getOrDefault(false)
    }

    fun shareApks(apps: List<InstalledAppInfo>): Int {
        val uris = prepareApkShareUris(apps)
        if (uris.isEmpty()) return 0
        return if (launchShareIntent(uris, apps)) uris.size else 0
    }

    fun shareApk(app: InstalledAppInfo): Boolean {
        return shareApks(listOf(app)) > 0
    }
}
