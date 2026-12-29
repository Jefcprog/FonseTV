package com.minimaltv.launcher.data.system

import android.app.ActivityManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.TrafficStats
import android.os.Environment
import android.os.Process
import android.os.StatFs
import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

data class SystemStatsSnapshot(
    val ramTotalBytes: Long = 0L,
    val ramAvailableBytes: Long = 0L,
    val ramUsedBytes: Long = 0L,
    val ramUsedPercent: Int = 0,
    val appRamBytes: Long = 0L,
    val storageTotalBytes: Long = 0L,
    val storageFreeBytes: Long = 0L,
    val storageUsedBytes: Long = 0L,
    val storageUsedPercent: Int = 0,
    val downloadMbps: Double = 0.0,
    val uploadMbps: Double = 0.0,
    val networkLabel: String = "Red"
)

/**
 * Muestreador continuo global iniciado desde el arranque de la app.
 * Lee directamente los contadores reales del kernel (/proc/net/dev para eth0/wlan0)
 * con respaldo a TrafficStats, de modo que Ethernet y Wi-Fi varíen en vivo desde el primer instante.
 */
object LiveNetworkMonitor {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var started = false

    @Volatile
    var downloadMbps: Double = 0.0
        private set

    @Volatile
    var uploadMbps: Double = 0.0
        private set

    private var lastRxBytes: Long = -1L
    private var lastTxBytes: Long = -1L
    private var lastSampleMs: Long = 0L

    fun start() {
        if (started) return
        started = true
        scope.launch {
            while (true) {
                sampleOnce()
                delay(1500L)
            }
        }
    }

    private fun sampleOnce() {
        val nowMs = SystemClock.elapsedRealtime()
        val (rx, tx) = readKernelNetBytes() ?: readTrafficStatsBytes() ?: return

        if (lastSampleMs == 0L || lastRxBytes < 0L || lastTxBytes < 0L) {
            lastRxBytes = rx
            lastTxBytes = tx
            lastSampleMs = nowMs
            return
        }

        val elapsedSec = ((nowMs - lastSampleMs).coerceAtLeast(250L)) / 1000.0
        val deltaRx = (rx - lastRxBytes).coerceAtLeast(0L)
        val deltaTx = (tx - lastTxBytes).coerceAtLeast(0L)

        lastRxBytes = rx
        lastTxBytes = tx
        lastSampleMs = nowMs

        downloadMbps = (deltaRx * 8.0) / (elapsedSec * 1_000_000.0)
        uploadMbps = (deltaTx * 8.0) / (elapsedSec * 1_000_000.0)
    }

    private fun readKernelNetBytes(): Pair<Long, Long>? {
        return runCatching {
            val file = File("/proc/net/dev")
            if (!file.canRead()) return null
            var totalRx = 0L
            var totalTx = 0L
            var foundAny = false

            file.forEachLine { rawLine ->
                val colon = rawLine.indexOf(':')
                if (colon <= 0) return@forEachLine
                val iface = rawLine.substring(0, colon).trim()
                // Sumar solo interfaces físicas reales (Ethernet / Wi-Fi)
                val isPhysical = iface.startsWith("eth") ||
                    iface.startsWith("wlan") ||
                    iface.startsWith("en")
                if (!isPhysical) return@forEachLine

                val cols = rawLine.substring(colon + 1).trim().split(Regex("\\s+"))
                if (cols.size >= 9) {
                    val rx = cols[0].toLongOrNull() ?: 0L
                    val tx = cols[8].toLongOrNull() ?: 0L
                    totalRx += rx
                    totalTx += tx
                    foundAny = true
                }
            }
            if (foundAny) totalRx to totalTx else null
        }.getOrNull()
    }

    private fun readTrafficStatsBytes(): Pair<Long, Long>? {
        val rx = TrafficStats.getTotalRxBytes()
        val tx = TrafficStats.getTotalTxBytes()
        return if (rx != TrafficStats.UNSUPPORTED.toLong() && tx != TrafficStats.UNSUPPORTED.toLong()) {
            rx to tx
        } else {
            null
        }
    }
}

object SystemStatsProvider {

    fun capture(context: Context): SystemStatsSnapshot {
        LiveNetworkMonitor.start()

        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(memInfo)

        val ramTotal = memInfo.totalMem.coerceAtLeast(1L)
        val ramAvail = memInfo.availMem.coerceIn(0L, ramTotal)
        val ramUsed = (ramTotal - ramAvail).coerceAtLeast(0L)
        val ramPct = ((ramUsed * 100L) / ramTotal).toInt().coerceIn(0, 100)

        val appPssKb = runCatching {
            am?.getProcessMemoryInfo(intArrayOf(Process.myPid()))?.firstOrNull()?.totalPss ?: 0
        }.getOrDefault(0)
        val appRamBytes = appPssKb.toLong() * 1024L

        val statFs = runCatching { StatFs(Environment.getDataDirectory().path) }.getOrNull()
        val storageTotal = (statFs?.totalBytes ?: 1L).coerceAtLeast(1L)
        val storageFree = (statFs?.availableBytes ?: 0L).coerceIn(0L, storageTotal)
        val storageUsed = (storageTotal - storageFree).coerceAtLeast(0L)
        val storagePct = ((storageUsed * 100L) / storageTotal).toInt().coerceIn(0, 100)

        val netLabel = resolveNetworkLabel(context)

        return SystemStatsSnapshot(
            ramTotalBytes = ramTotal,
            ramAvailableBytes = ramAvail,
            ramUsedBytes = ramUsed,
            ramUsedPercent = ramPct,
            appRamBytes = appRamBytes,
            storageTotalBytes = storageTotal,
            storageFreeBytes = storageFree,
            storageUsedBytes = storageUsed,
            storageUsedPercent = storagePct,
            downloadMbps = LiveNetworkMonitor.downloadMbps,
            uploadMbps = LiveNetworkMonitor.uploadMbps,
            networkLabel = netLabel
        )
    }

    private fun resolveNetworkLabel(context: Context): String {
        return runCatching {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return "Red"
            val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return "Sin conexión"
            when {
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
                else -> "Red activa"
            }
        }.getOrDefault("Red")
    }

    fun formatSize(bytes: Long): String {
        val mb = bytes / (1024.0 * 1024.0)
        return if (mb >= 1024.0) {
            String.format(Locale.US, "%.2f GB", mb / 1024.0)
        } else {
            String.format(Locale.US, "%.0f MB", mb)
        }
    }

    fun formatMbps(mbps: Double): String {
        return when {
            mbps >= 100.0 -> String.format(Locale.US, "%.0f Mbps", mbps)
            mbps >= 10.0 -> String.format(Locale.US, "%.1f Mbps", mbps)
            else -> String.format(Locale.US, "%.2f Mbps", mbps)
        }
    }
}
