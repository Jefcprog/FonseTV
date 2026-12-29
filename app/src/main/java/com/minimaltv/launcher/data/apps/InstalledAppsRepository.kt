package com.minimaltv.launcher.data.apps

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import com.minimaltv.launcher.data.model.AppItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class InstalledAppsRepository(private val context: Context) {

    suspend fun loadApps(
        pinnedPackages: List<String>,
        hiddenPackages: Set<String>,
        unhiddenPackages: Set<String>
    ): List<AppItem> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val selfPackage = context.packageName

        val leanbackIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER)
        }
        val standardIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }

        val resolved = LinkedHashMap<String, ResolveInfo>()
        pm.queryIntentActivities(leanbackIntent, PackageManager.MATCH_ALL).forEach { info ->
            val pkg = info.activityInfo?.packageName ?: return@forEach
            if (pkg != selfPackage) resolved.putIfAbsent(pkg, info)
        }
        pm.queryIntentActivities(standardIntent, PackageManager.MATCH_ALL).forEach { info ->
            val pkg = info.activityInfo?.packageName ?: return@forEach
            if (pkg != selfPackage) resolved.putIfAbsent(pkg, info)
        }

        val pinnedIndex = pinnedPackages.withIndex().associate { (idx, pkg) -> pkg to idx }

        resolved.map { (pkg, info) ->
            val label = runCatching { info.loadLabel(pm).toString() }.getOrNull()
                ?.takeIf { it.isNotBlank() } ?: pkg
            val appInfo = runCatching { pm.getApplicationInfo(pkg, 0) }.getOrNull()
            val isSystemApp = appInfo != null &&
                ((appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0)
            val spec = StreamingAppCatalog.findByPackage(pkg)
            val isStreamingApp = spec != null

            // Oculta por defecto todas las apps preinstaladas del sistema que no sean
            // plataformas de streaming (ej. utilidades TCL, Play Store, TV Guard, etc.).
            // El usuario puede mostrar cualquiera manualmente desde Apps -> Mostrar ocultas.
            val hiddenByDefault = isSystemApp && !isStreamingApp
            val isHidden = when {
                pkg in hiddenPackages -> true
                pkg in unhiddenPackages -> false
                else -> hiddenByDefault
            }

            // Solo cargamos banner/icono completo si la app está visible o para evitar desperdicio
            val banner = runCatching {
                info.activityInfo.loadBanner(pm) ?: pm.getApplicationBanner(pkg)
            }.getOrNull()
            val icon = if (banner == null) {
                runCatching { info.loadIcon(pm) }.getOrNull()
            } else {
                null
            }

            AppItem(
                packageName = pkg,
                label = label,
                banner = banner,
                icon = icon,
                isPinned = false,
                isHidden = isHidden,
                isSystemApp = isSystemApp,
                isStreamingApp = isStreamingApp,
                tmdbProviderIds = spec?.tmdbProviderIds.orEmpty()
            )
        }.sortedWith(
            compareBy<AppItem>(
                { pinnedIndex[it.packageName] ?: Int.MAX_VALUE },
                { if (it.isStreamingApp) 0 else 1 },
                { if (!it.isSystemApp) 0 else 1 },
                { it.label.lowercase() }
            )
        )
    }
}
