package com.muraly.dualspace

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.net.Uri
import androidx.core.content.pm.ShortcutManagerCompat
import top.niunaijun.blackbox.BlackBoxCore
import java.io.File

data class AppRow(val pkg: String, val label: String, val icon: Drawable?, val version: String = "")

/**
 * Every call into the BlackBox engine lives in this file (plus DualApp.kt),
 * so if the engine's API differs from what is assumed here, this is the only
 * place to adjust.
 */
object Engine {

    private const val PREFS = "spaces"
    private const val KEY_COUNT = "count"      // v2/v3 format, only read once to migrate
    private const val KEY_IDS = "ids"          // comma separated list of space ids
    private const val KEY_NEXT = "next"        // next unused id (ids are never reused)
    private const val KEY_CURRENT = "current"

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Spaces are virtual users. Ids can have gaps once a space is deleted. */
    fun spaceIds(ctx: Context): List<Int> {
        val p = prefs(ctx)
        val raw = p.getString(KEY_IDS, null)
        if (raw != null) {
            val ids = raw.split(",").mapNotNull { it.trim().toIntOrNull() }
            if (ids.isNotEmpty()) return ids
        }
        return (0 until p.getInt(KEY_COUNT, 1).coerceAtLeast(1)).toList()
    }

    private fun saveIds(ctx: Context, ids: List<Int>) {
        val p = prefs(ctx)
        val next = maxOf(p.getInt(KEY_NEXT, 0), (ids.maxOrNull() ?: 0) + 1)
        p.edit().putString(KEY_IDS, ids.joinToString(",")).putInt(KEY_NEXT, next).apply()
    }

    fun currentSpace(ctx: Context): Int {
        val cur = prefs(ctx).getInt(KEY_CURRENT, 0)
        val ids = spaceIds(ctx)
        return if (cur in ids) cur else ids.first()
    }

    fun setCurrentSpace(ctx: Context, id: Int) {
        prefs(ctx).edit().putInt(KEY_CURRENT, id).apply()
    }

    fun spaceName(ctx: Context, id: Int): String =
        prefs(ctx).getString("name_$id", null)?.takeIf { it.isNotBlank() } ?: "Space ${id + 1}"

    fun renameSpace(ctx: Context, id: Int, name: String) {
        val clean = name.trim()
        val e = prefs(ctx).edit()
        if (clean.isEmpty()) e.remove("name_$id") else e.putString("name_$id", clean)
        e.apply()
    }

    /** Creates a new virtual user and returns its id. */
    fun addSpace(ctx: Context): Int {
        val ids = spaceIds(ctx)
        val id = maxOf(prefs(ctx).getInt(KEY_NEXT, 0), (ids.maxOrNull() ?: 0) + 1)
        try {
            val exists = BlackBoxCore.get().getUsers().any { it.id == id }
            if (!exists) BlackBoxCore.get().createUser(id)
        } catch (t: Throwable) {
            t.printStackTrace()
        }
        saveIds(ctx, ids + id)
        setCurrentSpace(ctx, id)
        return id
    }

    /**
     * Deletes a space: removes every clone in it (and their data), then forgets the space.
     * The last remaining space cannot be deleted.
     */
    fun deleteSpace(ctx: Context, id: Int) {
        val ids = spaceIds(ctx)
        if (ids.size <= 1 || id !in ids) return

        val rows = clones(ctx, id)
        for (row in rows) {
            try {
                BlackBoxCore.get().uninstallPackageAsUser(row.pkg, id)
            } catch (t: Throwable) {
                t.printStackTrace()
            }
        }
        try {
            ShortcutManagerCompat.disableShortcuts(
                ctx,
                rows.map { "clone_${id}_" + it.pkg },
                ctx.getString(R.string.space_deleted)
            )
        } catch (t: Throwable) {
            t.printStackTrace()
        }
        // Also drop the virtual user itself if this engine version has such a call.
        try {
            val core = BlackBoxCore.get()
            core.javaClass.getMethod("deleteUser", Int::class.javaPrimitiveType).invoke(core, id)
        } catch (t: Throwable) {
            // not available: the space is simply empty and hidden
        }

        val remaining = ids - id
        saveIds(ctx, remaining)
        val e = prefs(ctx).edit().remove("name_$id")
        if (prefs(ctx).getInt(KEY_CURRENT, 0) == id) e.putInt(KEY_CURRENT, remaining.first())
        e.apply()
    }

    fun clones(ctx: Context, userId: Int): List<AppRow> {
        val pm = ctx.packageManager
        val infos: List<ApplicationInfo> = try {
            BlackBoxCore.get().getInstalledApplications(0, userId) ?: emptyList()
        } catch (t: Throwable) {
            emptyList()
        }
        val versions = cloneVersions(userId)
        return infos.map { ai ->
            val pkg = ai.packageName
            // Prefer the version installed inside the space; fall back to the phone's copy.
            val ver = versions[pkg] ?: try {
                pm.getPackageInfo(pkg, 0).versionName ?: ""
            } catch (e: Exception) {
                ""
            }
            try {
                val real = pm.getApplicationInfo(pkg, 0)
                AppRow(pkg, pm.getApplicationLabel(real).toString(), pm.getApplicationIcon(real), ver)
            } catch (e: PackageManager.NameNotFoundException) {
                AppRow(pkg, pkg, null, ver)
            }
        }.sortedBy { it.label.lowercase() }
    }

    /** Version names of the apps as installed inside the space (empty map if the engine has no such call). */
    private fun cloneVersions(userId: Int): Map<String, String> {
        return try {
            val core = BlackBoxCore.get()
            val m = core.javaClass.getMethod(
                "getInstalledPackages", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType
            )
            @Suppress("UNCHECKED_CAST")
            val list = m.invoke(core, 0, userId) as? List<android.content.pm.PackageInfo> ?: emptyList()
            list.mapNotNull { pi -> pi.versionName?.let { pi.packageName to it } }.toMap()
        } catch (t: Throwable) {
            emptyMap()
        }
    }

    /** Calls the first engine method that exists from [names], with (packageName, userId). */
    private fun callEngine(names: List<String>, pkg: String, userId: Int): Boolean {
        val core = BlackBoxCore.get()
        for (n in names) {
            try {
                val m = core.javaClass.getMethod(n, String::class.java, Int::class.javaPrimitiveType)
                m.invoke(core, pkg, userId)
                return true
            } catch (e: NoSuchMethodException) {
                // try the next name
            } catch (t: Throwable) {
                t.printStackTrace()
                return false
            }
        }
        return false
    }

    fun forceStop(pkg: String, userId: Int): Boolean =
        callEngine(listOf("stopPackage", "forceStopPackage", "killPackage"), pkg, userId)

    fun clearData(pkg: String, userId: Int): Boolean {
        forceStop(pkg, userId)
        return callEngine(listOf("clearPackage", "clearPackageData", "clearAppData"), pkg, userId)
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
