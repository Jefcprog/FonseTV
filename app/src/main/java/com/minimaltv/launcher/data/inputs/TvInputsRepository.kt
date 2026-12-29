package com.minimaltv.launcher.data.inputs

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.media.tv.TvContract
import android.media.tv.TvInputInfo
import android.media.tv.TvInputManager
import com.minimaltv.launcher.data.model.TvInputItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Descubre únicamente las entradas útiles del televisor (HDMI y TV; excluye AV/compuesto)
 * y cambia directamente usando la app nativa de TV del sistema para evitar el diálogo "Abrir con".
 */
class TvInputsRepository(private val context: Context) {

    suspend fun loadInputs(): List<TvInputItem> = withContext(Dispatchers.IO) {
        val manager = context.getSystemService(Context.TV_INPUT_SERVICE) as? TvInputManager
            ?: return@withContext emptyList()

        val inputs = runCatching { manager.tvInputList }.getOrDefault(emptyList())
        inputs
            .filter { info ->
                // Solo HDMI y sintonizador TV (excluimos AV / compuesto / componente)
                info.type == TvInputInfo.TYPE_HDMI || info.type == TvInputInfo.TYPE_TUNER
            }
            .mapNotNull { info ->
                val customLabel = runCatching { info.loadCustomLabel(context)?.toString() }.getOrNull()
                val baseLabel = runCatching { info.loadLabel(context)?.toString() }.getOrNull()
                val label = when {
                    !customLabel.isNullOrBlank() && !baseLabel.isNullOrBlank() && customLabel != baseLabel ->
                        "$baseLabel ($customLabel)"
                    !customLabel.isNullOrBlank() -> customLabel
                    !baseLabel.isNullOrBlank() -> baseLabel
                    info.type == TvInputInfo.TYPE_HDMI -> "HDMI"
                    else -> "TV"
                }

                // Descartar explícitamente cualquier entrada etiquetada como AV
                if (label.startsWith("AV", ignoreCase = true) || label.contains("AV (", ignoreCase = true)) {
                    return@mapNotNull null
                }

                val state = runCatching { manager.getInputState(info.id) }
                    .getOrDefault(TvInputManager.INPUT_STATE_CONNECTED)

                TvInputItem(
                    id = info.id,
                    label = label,
                    isHdmi = info.type == TvInputInfo.TYPE_HDMI,
                    isConnected = state == TvInputManager.INPUT_STATE_CONNECTED
                )
            }
            .sortedWith(
                compareBy<TvInputItem>(
                    { if (it.isHdmi) 0 else 1 },
                    { it.label.lowercase() }
                )
            )
    }

    fun switchToInput(inputId: String): Boolean {
        val uri = TvContract.buildChannelUriForPassthroughInput(inputId)
        val baseIntent = Intent(Intent.ACTION_VIEW, uri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }

        // Resolver explícitamente la app de TV del sistema (ej. com.tcl.tv) para que Android
        // NUNCA muestre el diálogo "Abrir con" cuando existen apps IPTV de terceros como Netlife Play.
        val pm = context.packageManager
        val handlers = runCatching {
            pm.queryIntentActivities(baseIntent, PackageManager.MATCH_DEFAULT_ONLY)
        }.getOrDefault(emptyList())

        val preferredSystemHandler = handlers.firstOrNull {
            it.activityInfo?.packageName in PREFERRED_SYSTEM_TV_PACKAGES
        } ?: handlers.firstOrNull { info ->
            val appFlags = info.activityInfo?.applicationInfo?.flags ?: 0
            (appFlags and ApplicationInfo.FLAG_SYSTEM) != 0
        }

        if (preferredSystemHandler?.activityInfo != null) {
            baseIntent.component = ComponentName(
                preferredSystemHandler.activityInfo.packageName,
                preferredSystemHandler.activityInfo.name
            )
        }

        return runCatching {
            context.startActivity(baseIntent)
            true
        }.getOrDefault(false)
    }

    companion object {
        private val PREFERRED_SYSTEM_TV_PACKAGES = setOf(
            "com.tcl.tv",
            "com.google.android.tv",
            "com.android.tv",
            "com.mediatek.wwtv.tvcenter"
        )
    }
}
