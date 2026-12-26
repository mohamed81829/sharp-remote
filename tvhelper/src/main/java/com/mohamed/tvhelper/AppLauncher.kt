package com.mohamed.tvhelper

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo

/**
 * Finds an installed app by its launcher label and launches it.
 *
 * Why label matching: Android TV Remote v2's app_link only delivers a
 * VIEW intent for a URI, so the phone cannot start an arbitrary package
 * on the TV. This helper runs on the TV, where starting apps is normal.
 * Sideloaded apps (Yacine TV, الأسطورة) ship under many package names,
 * but the label shown in the apps row is stable, so match on that first
 * and use known packages only as a fallback.
 */
object AppLauncher {

    data class InstalledApp(val label: String, val packageName: String, val activity: String)

    /** All apps with a leanback (TV) launcher entry, plus plain launcher apps. */
    fun installedApps(context: Context): List<InstalledApp> {
        val pm = context.packageManager
        val found = LinkedHashMap<String, InstalledApp>()
        for (category in listOf(Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER)) {
            val query = Intent(Intent.ACTION_MAIN).addCategory(category)
            val results: List<ResolveInfo> = try {
                pm.queryIntentActivities(query, 0)
            } catch (_: Exception) {
                emptyList()
            }
            for (info in results) {
                val pkg = info.activityInfo.packageName
                if (pkg == context.packageName) continue
                if (!found.containsKey(pkg)) {
                    found[pkg] = InstalledApp(
                        label = info.loadLabel(pm).toString(),
                        packageName = pkg,
                        activity = info.activityInfo.name
                    )
                }
            }
        }
        return found.values.toList()
    }

    /**
     * Arabic-aware label normalization: unify alef/ya/ta-marbuta forms,
     * drop diacritics and tatweel, lowercase, strip punctuation/spaces.
     */
    fun normalize(text: String): String {
        val sb = StringBuilder()
        for (ch in text.lowercase()) {
            when (ch) {
                'أ', 'إ', 'آ', 'ٱ' -> sb.append('ا')
                'ى', 'ئ' -> sb.append('ي')
                'ة' -> sb.append('ه')
                'ؤ' -> sb.append('و')
                'ـ' -> Unit // tatweel
                in 'ً'..'ٟ', 'ٰ' -> Unit // diacritics
                else -> if (ch.isLetterOrDigit()) sb.append(ch)
            }
        }
        return sb.toString()
    }

    /** Best label match for [entry], or null. Exact beats prefix beats contains. */
    fun matchByLabel(apps: List<InstalledApp>, entry: AppEntry): InstalledApp? {
        val wanted = (listOf(entry.label) + entry.aliases).map(::normalize).filter { it.isNotEmpty() }
        var best: InstalledApp? = null
        var bestScore = Int.MAX_VALUE
        for (app in apps) {
            val label = normalize(app.label)
            if (label.isEmpty()) continue
            for (w in wanted) {
                val score = when {
                    label == w -> 0
                    label.startsWith(w) || w.startsWith(label) -> 1
                    label.contains(w) || w.contains(label) -> 2
                    else -> continue
                }
                if (score < bestScore) {
                    bestScore = score
                    best = app
                    if (score == 0) return best
                }
            }
        }
        return best
    }

    /**
     * Opens the app named by tvhelper://open/<name>.
     * Returns the label actually launched, or null if not found.
     */
    fun open(context: Context, name: String): String? {
        val entry = AppCatalog.resolve(name) ?: return null
        val pm = context.packageManager

        // 1) Match the label shown in the TV apps row.
        matchByLabel(installedApps(context), entry)?.let { app ->
            val intent = Intent(Intent.ACTION_MAIN)
                .setComponent(ComponentName(app.packageName, app.activity))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (tryStart(context, intent)) return app.label
        }

        // 2) Fallback: known package names, leanback intent first.
        for (pkg in entry.packages) {
            val intent = pm.getLeanbackLaunchIntentForPackage(pkg)
                ?: pm.getLaunchIntentForPackage(pkg)
                ?: continue
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (tryStart(context, intent)) return entry.label
        }
        return null
    }

    /**
     * Opens any installed app by the label shown on the TV
     * (tvhelper://openlabel/<label>). Bounded by construction: the label
     * must match an app actually installed, nothing else can launch.
     */
    fun openByLabel(context: Context, label: String): String? {
        val clean = label.trim()
        if (clean.isEmpty() || clean.length > 80) return null
        val entry = AppEntry(clean, listOf(clean))
        val app = matchByLabel(installedApps(context), entry) ?: return null
        val intent = Intent(Intent.ACTION_MAIN)
            .setComponent(ComponentName(app.packageName, app.activity))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return if (tryStart(context, intent)) app.label else null
    }

    private fun tryStart(context: Context, intent: Intent): Boolean = try {
        context.startActivity(intent)
        true
    } catch (_: Exception) {
        false
    }
}
