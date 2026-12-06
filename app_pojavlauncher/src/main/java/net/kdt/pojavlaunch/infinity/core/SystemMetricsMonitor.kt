package net.kdt.pojavlaunch.infinity.core

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.os.Process
import android.os.StatFs
import android.os.SystemClock
import android.view.Choreographer
import net.kdt.pojavlaunch.Tools
import java.io.File
import java.util.concurrent.CopyOnWriteArraySet
import kotlin.math.roundToInt

/**
 * Real device performance & metrics monitor.
 * - UI FPS: actual frame count over a 1-second window via Android Choreographer.
 * - CPU %: /proc/stat delta where permitted by Android SELinux, falling back to
 *   per-process /proc/self/stat CPU delta (never fabricated numbers).
 * - RAM: ActivityManager.MemoryInfo.
 * - Storage, Battery, Thermal: StatFs, BatteryManager, PowerManager.
 */
object SystemMetricsMonitor {

    data class Snapshot(
        val uiFps: Int,
        val cpuPercent: Int?, // null when blocked or warming up
        val cpuSource: String,
        val usedRamMb: Long,
        val totalRamMb: Long,
        val availRamMb: Long,
        val ramPercent: Int,
        val appHeapUsedMb: Long,
        val appHeapMaxMb: Long,
        val freeStorageMb: Long,
        val totalStorageMb: Long,
        val batteryPct: Int,
        val isCharging: Boolean,
        val thermalLabel: String,
        val cpuCores: Int
    )

    private var frameCount = 0
    private var windowStartNs = 0L
    @Volatile
    var currentFps: Int = 0
        private set

    private var fpsActive = false
    private val fpsSubscribers = CopyOnWriteArraySet<Any>()

    private var lastSysTotal = -1L
    private var lastSysIdle = -1L
    private var lastProcCpuMs = -1L
    private var lastWallMs = -1L
    @Volatile
    private var lastCpuPct: Int? = null
    @Volatile
    private var lastCpuSource: String = "sampling…"

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!fpsActive) return
            if (windowStartNs == 0L) {
                windowStartNs = frameTimeNanos
                frameCount = 0
            }
            frameCount++
            val elapsedNs = frameTimeNanos - windowStartNs
            if (elapsedNs >= 1_000_000_000L) {
                currentFps = ((frameCount * 1_000_000_000.0) / elapsedNs.toDouble()).roundToInt()
                frameCount = 0
                windowStartNs = frameTimeNanos
            }
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    @JvmStatic
    fun startFps(token: Any) {
        fpsSubscribers.add(token)
        if (!fpsActive) {
            fpsActive = true
            windowStartNs = 0L
            frameCount = 0
            Tools.runOnUiThread {
                try {
                    Choreographer.getInstance().postFrameCallback(frameCallback)
                } catch (_: Exception) {}
            }
        }
    }

    @JvmStatic
    fun stopFps(token: Any) {
        fpsSubscribers.remove(token)
        if (fpsSubscribers.isEmpty() && fpsActive) {
            fpsActive = false
            Tools.runOnUiThread {
                try {
                    Choreographer.getInstance().removeFrameCallback(frameCallback)
                } catch (_: Exception) {}
            }
        }
    }

    fun sampleCpu(): Pair<Int?, String> {
        // 1. Try system-wide /proc/stat (works on older/permissive kernels)
        try {
            val firstLine = File("/proc/stat").bufferedReader().use { it.readLine() }
            if (firstLine != null && firstLine.startsWith("cpu ")) {
                val parts = firstLine.trim().split(Regex("\\s+"))
                if (parts.size >= 5) {
                    val user = parts[1].toLongOrNull() ?: 0L
                    val nice = parts[2].toLongOrNull() ?: 0L
                    val sys = parts[3].toLongOrNull() ?: 0L
                    val idle = parts[4].toLongOrNull() ?: 0L
                    val iowait = parts.getOrNull(5)?.toLongOrNull() ?: 0L
                    val irq = parts.getOrNull(6)?.toLongOrNull() ?: 0L
                    val softirq = parts.getOrNull(7)?.toLongOrNull() ?: 0L
                    val total = user + nice + sys + idle + iowait + irq + softirq
                    val idleAll = idle + iowait
                    if (lastSysTotal > 0L && total > lastSysTotal) {
                        val dt = total - lastSysTotal
                        val di = (idleAll - lastSysIdle).coerceAtLeast(0L)
                        val pct = (((dt - di) * 100.0) / dt.toDouble()).roundToInt().coerceIn(0, 100)
                        lastCpuPct = pct
                        lastCpuSource = "system"
                    }
                    lastSysTotal = total
                    lastSysIdle = idleAll
                    return lastCpuPct to lastCpuSource
                }
            }
        } catch (_: Exception) {
            // Android 8+ SELinux commonly restricts /proc/stat — fall back to launcher process CPU time
        }

        // 2. Fallback: real launcher process CPU% via Process.getElapsedCpuTime()
        return try {
            val procCpuMs = Process.getElapsedCpuTime()
            val wallMs = SystemClock.elapsedRealtime()
            val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
            if (lastProcCpuMs >= 0L && wallMs > lastWallMs + 100L) {
                val dCpu = (procCpuMs - lastProcCpuMs).coerceAtLeast(0L)
                val dWall = (wallMs - lastWallMs) * cores
                val pct = ((dCpu * 100.0) / dWall.toDouble()).roundToInt().coerceIn(0, 100)
                lastCpuPct = pct
                lastCpuSource = "app proc"
            }
            lastProcCpuMs = procCpuMs
            lastWallMs = wallMs
            lastCpuPct to lastCpuSource
        } catch (_: Exception) {
            null to "restricted"
        }
    }

    fun readSnapshot(context: Context): Snapshot {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val mi = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(mi)
        val totalRamMb = (mi.totalMem / (1024L * 1024L)).coerceAtLeast(1L)
        val availRamMb = (mi.availMem / (1024L * 1024L)).coerceAtLeast(0L)
        val usedRamMb = (totalRamMb - availRamMb).coerceAtLeast(0L)
        val ramPct = ((usedRamMb * 100.0) / totalRamMb.toDouble()).roundToInt().coerceIn(0, 100)

        val rt = Runtime.getRuntime()
        val heapUsedMb = ((rt.totalMemory() - rt.freeMemory()) / (1024L * 1024L)).coerceAtLeast(0L)
        val heapMaxMb = (rt.maxMemory() / (1024L * 1024L)).coerceAtLeast(1L)

        var freeStor = 0L
        var totalStor = 0L
        try {
            val path = File(Tools.DIR_GAME_HOME).takeIf { it.exists() } ?: Environment.getDataDirectory()
            val sf = StatFs(path.absolutePath)
            freeStor = sf.availableBytes / (1024L * 1024L)
            totalStor = sf.totalBytes / (1024L * 1024L)
        } catch (_: Exception) {}

        var batPct = -1
        var charging = false
        try {
            val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            if (intent != null) {
                val lvl = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
                if (lvl >= 0 && scale > 0) batPct = (lvl * 100) / scale
                val st = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                charging = st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL
            }
        } catch (_: Exception) {}

        val thermal = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
                when (pm?.currentThermalStatus) {
                    PowerManager.THERMAL_STATUS_NONE -> "Cool"
                    PowerManager.THERMAL_STATUS_LIGHT -> "Warm"
                    PowerManager.THERMAL_STATUS_MODERATE -> "Moderate"
                    PowerManager.THERMAL_STATUS_SEVERE -> "Hot"
                    PowerManager.THERMAL_STATUS_CRITICAL -> "Critical"
                    PowerManager.THERMAL_STATUS_EMERGENCY, PowerManager.THERMAL_STATUS_SHUTDOWN -> "Overheating"
                    else -> "Normal"
                }
            } catch (_: Exception) { "N/A" }
        } else "Normal"

        val (cpuPct, cpuSrc) = sampleCpu()
        return Snapshot(
            uiFps = currentFps,
            cpuPercent = cpuPct,
            cpuSource = cpuSrc,
            usedRamMb = usedRamMb,
            totalRamMb = totalRamMb,
            availRamMb = availRamMb,
            ramPercent = ramPct,
            appHeapUsedMb = heapUsedMb,
            appHeapMaxMb = heapMaxMb,
            freeStorageMb = freeStor,
            totalStorageMb = totalStor,
            batteryPct = batPct,
            isCharging = charging,
            thermalLabel = thermal,
            cpuCores = rt.availableProcessors().coerceAtLeast(1)
        )
    }
}
