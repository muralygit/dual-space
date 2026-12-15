package com.muraly.dualspace

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.net.Uri
import top.niunaijun.blackbox.BlackBoxCore
import java.io.File

data class AppRow(val pkg: String, val label: String, val icon: Drawable?)

/**
 * Every call into the BlackBox engine lives in this file (plus DualApp.kt),
 * so if the engine's API differs from what is assumed here, this is the only
 * place to adjust.
 */
object Engine {

    private const val PREFS = "spaces"
    private const val KEY_COUNT = "count"
    private const val KEY_CURRENT = "current"

    /** Spaces are virtual users 0..count-1. */
    fun spaceCount(ctx: Context): Int =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY_COUNT, 1).coerceAtLeast(1)

    fun currentSpace(ctx: Context): Int {
        val cur = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY_CURRENT, 0)
        return if (cur in 0 until spaceCount(ctx)) cur else 0
    }

    fun setCurrentSpace(ctx: Context, id: Int) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(KEY_CURRENT, id).apply()
    }

    fun spaceName(id: Int): String = "Space ${id + 1}"

    /** Creates the next virtual user and returns its id. */
    fun addSpace(ctx: Context): Int {
        val id = spaceCount(ctx)
        try {
            val exists = BlackBoxCore.get().getUsers().any { it.id == id }
            if (!exists) BlackBoxCore.get().createUser(id)
        } catch (t: Throwable) {
            t.printStackTrace()
        }
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putInt(KEY_COUNT, id + 1).putInt(KEY_CURRENT, id).apply()
        return id
    }

    fun clones(ctx: Context, userId: Int): List<AppRow> {
        val pm = ctx.packageManager
        val infos: List<ApplicationInfo> = try {
            BlackBoxCore.get().getInstalledApplications(0, userId) ?: emptyList()
        } catch (t: Throwable) {
            emptyList()
        }
        return infos.map { ai ->
            val pkg = ai.packageName
            try {
                val real = pm.getApplicationInfo(pkg, 0)
                AppRow(pkg, pm.getApplicationLabel(real).toString(), pm.getApplicationIcon(real))
            } catch (e: PackageManager.NameNotFoundException) {
                AppRow(pkg, pkg, null)
            }
        }.sortedBy { it.label.lowercase() }
    }

    /** Launchable apps on the phone that are not cloned yet. */
    fun deviceApps(ctx: Context, userId: Int): List<AppRow> {
        val pm = ctx.packageManager
        val cloned = clones(ctx, userId).map { it.pkg }.toSet()
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(launcher, 0)
            .map { it.activityInfo.packageName }
            .distinct()
            .filter { it != ctx.packageName && it !in cloned }
            .mapNotNull { pkg ->
                try {
                    val info = pm.getApplicationInfo(pkg, 0)
                    AppRow(pkg, pm.getApplicationLabel(info).toString(), pm.getApplicationIcon(info))
                } catch (e: PackageManager.NameNotFoundException) {
                    null
                }
            }
            .sortedBy { it.label.lowercase() }
    }

    fun isCloned(ctx: Context, pkg: String, userId: Int): Boolean =
        clones(ctx, userId).any { it.pkg == pkg }

    fun install(ctx: Context, pkg: String, userId: Int): Boolean {
        return try {
            BlackBoxCore.get().installPackageAsUser(pkg, userId)
            isCloned(ctx, pkg, userId)
        } catch (t: Throwable) {
            t.printStackTrace()
            false
        }
    }

    /** Installs an APK picked from storage straight into the space. Returns an error message, or null on success. */
    fun installApk(ctx: Context, uri: Uri, userId: Int): String? {
        val tmp = File(ctx.cacheDir, "install_${System.currentTimeMillis()}.apk")
        return try {
            val input = ctx.contentResolver.openInputStream(uri) ?: return "Cannot read the file"
            input.use { src -> tmp.outputStream().use { dst -> src.copyTo(dst) } }
            val info = ctx.packageManager.getPackageArchiveInfo(tmp.absolutePath, 0)
                ?: return "This is not a valid APK (split bundles like .apkm/.xapk are not supported)"
            val result = BlackBoxCore.get().installPackageAsUser(tmp, userId)
            if (result.success) null else (result.msg ?: "Install failed")
        } catch (t: Throwable) {
            t.printStackTrace()
            t.message ?: "Install failed"
        } finally {
            tmp.delete()
        }
    }

    fun launch(pkg: String, userId: Int): Boolean {
        return try {
            val result: Any? = BlackBoxCore.get().launchApk(pkg, userId)
            (result as? Boolean) ?: true
        } catch (t: Throwable) {
            t.printStackTrace()
            false
        }
    }

    fun remove(ctx: Context, pkg: String, userId: Int): Boolean {
        return try {
            BlackBoxCore.get().uninstallPackageAsUser(pkg, userId)
            !isCloned(ctx, pkg, userId)
        } catch (t: Throwable) {
            t.printStackTrace()
            false
        }
    }
}
