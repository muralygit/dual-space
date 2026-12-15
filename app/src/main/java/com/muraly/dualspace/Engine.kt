package com.muraly.dualspace

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import top.niunaijun.blackbox.BlackBoxCore

data class AppRow(val pkg: String, val label: String, val icon: Drawable?)

/**
 * Every call into the BlackBox engine lives in this file (plus DualApp.kt),
 * so if the engine's API differs from what is assumed here, this is the only
 * place to adjust.
 */
object Engine {

    /** Virtual user the clones live in. One space for now. */
    const val USER_ID = 0

    fun clones(ctx: Context): List<AppRow> {
        val pm = ctx.packageManager
        val infos: List<ApplicationInfo> = try {
            BlackBoxCore.get().getInstalledApplications(0, USER_ID) ?: emptyList()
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
    fun deviceApps(ctx: Context): List<AppRow> {
        val pm = ctx.packageManager
        val cloned = clones(ctx).map { it.pkg }.toSet()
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

    fun isCloned(ctx: Context, pkg: String): Boolean = clones(ctx).any { it.pkg == pkg }

    fun install(ctx: Context, pkg: String): Boolean {
        return try {
            BlackBoxCore.get().installPackageAsUser(pkg, USER_ID)
            isCloned(ctx, pkg)
        } catch (t: Throwable) {
            t.printStackTrace()
            false
        }
    }

    fun launch(pkg: String): Boolean {
        return try {
            val result: Any? = BlackBoxCore.get().launchApk(pkg, USER_ID)
            (result as? Boolean) ?: true
        } catch (t: Throwable) {
            t.printStackTrace()
            false
        }
    }

    /** Looks the method up by name because forks differ on whether it ends in "AsUser". */
    fun remove(ctx: Context, pkg: String): Boolean {
        val core = BlackBoxCore.get()
        val intType = Int::class.javaPrimitiveType!!
        for (name in arrayOf("uninstallPackageAsUser", "uninstallPackage")) {
            try {
                val method = core.javaClass.getMethod(name, String::class.java, intType)
                method.invoke(core, pkg, USER_ID)
                return !isCloned(ctx, pkg)
            } catch (e: NoSuchMethodException) {
                // try the next name
            } catch (t: Throwable) {
                t.printStackTrace()
                return false
            }
        }
        return false
    }
}
