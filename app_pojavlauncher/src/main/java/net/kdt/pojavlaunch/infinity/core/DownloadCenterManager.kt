package net.kdt.pojavlaunch.infinity.core

import com.google.gson.reflect.TypeToken
import net.kdt.pojavlaunch.Tools
import net.kdt.pojavlaunch.utils.HashUtils
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/** Real resumable HTTP download queue with pause, resume (HTTP Range), cancel, retry & SHA-1 checks. */
object DownloadCenterManager {

    enum class Status { QUEUED, DOWNLOADING, PAUSED, COMPLETED, FAILED, CANCELED }
    enum class Category(val label: String) {
        MOD("Mod"),
        MODPACK("Modpack"),
        RESOURCE_PACK("Resource Pack"),
        SHADER_PACK("Shader Pack"),
        RUNTIME("Java Runtime"),
        VERSION("Game Version"),
        OTHER("File")
    }

    data class DownloadItem(
        val id: String = UUID.randomUUID().toString(),
        val title: String,
        val url: String,
        val destPath: String,
        val category: Category = Category.OTHER,
        val expectedSha1: String? = null,
        @Volatile var status: Status = Status.QUEUED,
        @Volatile var downloadedBytes: Long = 0L,
        @Volatile var totalBytes: Long = -1L,
        @Volatile var speedBytesPerSec: Long = 0L,
        @Volatile var errorMessage: String? = null,
        val createdAtMs: Long = System.currentTimeMillis(),
        @Volatile var completedAtMs: Long = 0L
    ) {
        fun progressPercent(): Int {
            if (status == Status.COMPLETED) return 100
            if (totalBytes <= 0L) return 0
            return ((downloadedBytes * 100L) / totalBytes).toInt().coerceIn(0, 100)
        }

        fun remainingBytes(): Long {
            if (totalBytes <= 0L) return -1L
            return (totalBytes - downloadedBytes).coerceAtLeast(0L)
        }
    }

    interface Listener {
        fun onDownloadsChanged(items: List<DownloadItem>)
    }

    private val executor: ExecutorService = Executors.newFixedThreadPool(2)
    private val items = CopyOnWriteArrayList<DownloadItem>()
    private val listeners = CopyOnWriteArrayList<Listener>()
    private val pauseFlags = ConcurrentHashMap<String, AtomicBoolean>()
    private val cancelFlags = ConcurrentHashMap<String, AtomicBoolean>()
    @Volatile private var loaded = false

    private fun historyFile(): File = File(Tools.DIR_DATA, "infinity_downloads.json")

    @Synchronized
    fun ensureLoaded() {
        if (loaded) return
        loaded = true
        val f = historyFile()
        if (!f.isFile) return
        try {
            val type = object : TypeToken<List<DownloadItem>>() {}.type
            val saved: List<DownloadItem> = Tools.GLOBAL_GSON.fromJson(f.readText(), type) ?: emptyList()
            for (item in saved) {
                if (item.status == Status.DOWNLOADING || item.status == Status.QUEUED) {
                    item.status = Status.PAUSED
                    item.speedBytesPerSec = 0L
                }
                items.add(item)
            }
        } catch (_: Exception) {}
    }

    private fun persist() {
        try {
            val f = historyFile()
            f.parentFile?.mkdirs()
            f.writeText(Tools.GLOBAL_GSON.toJson(items.take(80)))
        } catch (_: Exception) {}
    }

    fun addListener(l: Listener) {
        ensureLoaded()
        if (!listeners.contains(l)) listeners.add(l)
        l.onDownloadsChanged(items.toList())
    }

    fun removeListener(l: Listener) {
        listeners.remove(l)
    }

    fun snapshot(): List<DownloadItem> {
        ensureLoaded()
        return items.toList()
    }

    fun activeCount(): Int {
        ensureLoaded()
        return items.count { it.status == Status.DOWNLOADING || it.status == Status.QUEUED }
    }

    fun enqueue(
        title: String,
        url: String,
        destFile: File,
        category: Category = Category.OTHER,
        expectedSha1: String? = null,
        onComplete: ((File) -> Unit)? = null
    ): DownloadItem {
        ensureLoaded()
        val item = DownloadItem(
            title = title,
            url = url.trim(),
            destPath = destFile.absolutePath,
            category = category,
            expectedSha1 = expectedSha1?.takeIf { it.isNotBlank() },
            status = Status.QUEUED
        )
        items.add(0, item)
        persist()
        notifyListeners()
        submitItem(item, onComplete)
        return item
    }

    fun pause(id: String) {
        pauseFlags.getOrPut(id) { AtomicBoolean(false) }.set(true)
        items.firstOrNull { it.id == id }?.let {
            if (it.status == Status.QUEUED) {
                it.status = Status.PAUSED
                it.speedBytesPerSec = 0L
                persist()
                notifyListeners()
            }
        }
    }

    fun resume(id: String) {
        val item = items.firstOrNull { it.id == id } ?: return
        if (item.status != Status.PAUSED && item.status != Status.FAILED && item.status != Status.CANCELED) return
        item.status = Status.QUEUED
        item.errorMessage = null
        persist()
        notifyListeners()
        submitItem(item, null)
    }

    fun retry(id: String) {
        val item = items.firstOrNull { it.id == id } ?: return
        File(item.destPath + ".part").delete()
        item.downloadedBytes = 0L
        item.totalBytes = -1L
        item.errorMessage = null
        item.status = Status.QUEUED
        persist()
        notifyListeners()
        submitItem(item, null)
    }

    fun cancel(id: String) {
        cancelFlags.getOrPut(id) { AtomicBoolean(false) }.set(true)
        items.firstOrNull { it.id == id }?.let {
            if (it.status == Status.QUEUED || it.status == Status.PAUSED) {
                File(it.destPath + ".part").delete()
                it.status = Status.CANCELED
                it.speedBytesPerSec = 0L
                persist()
                notifyListeners()
            }
        }
    }

    fun removeItem(id: String) {
        cancel(id)
        items.removeAll { it.id == id }
        persist()
        notifyListeners()
    }

    fun clearFinished() {
        items.removeAll { it.status == Status.COMPLETED || it.status == Status.CANCELED }
        persist()
        notifyListeners()
    }

    private fun submitItem(item: DownloadItem, onComplete: ((File) -> Unit)?) {
        val pFlag = AtomicBoolean(false)
        val cFlag = AtomicBoolean(false)
        pauseFlags[item.id] = pFlag
        cancelFlags[item.id] = cFlag

        executor.execute {
            if (cFlag.get()) {
                item.status = Status.CANCELED
                notifyListeners()
                return@execute
            }
            if (pFlag.get()) {
                item.status = Status.PAUSED
                notifyListeners()
                return@execute
            }

            item.status = Status.DOWNLOADING
            item.errorMessage = null
            notifyListeners()

            val destFile = File(item.destPath)
            val partFile = File(item.destPath + ".part")
            destFile.parentFile?.mkdirs()

            var conn: HttpURLConnection? = null
            try {
                val existingBytes = if (partFile.isFile) partFile.length() else 0L
                conn = (URL(item.url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 15000
                    readTimeout = 20000
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", "InfinityLauncher/${InfinityBranding.SEMVER}")
                    if (existingBytes > 0L) {
                        setRequestProperty("Range", "bytes=$existingBytes-")
                    }
                }
                val code = conn.responseCode
                val append = code == HttpURLConnection.HTTP_PARTIAL && existingBytes > 0L
                if (code != HttpURLConnection.HTTP_OK && code != HttpURLConnection.HTTP_PARTIAL) {
                    throw IOException("HTTP $code: ${conn.responseMessage}")
                }
                val contentLen = conn.contentLengthLong
                item.downloadedBytes = if (append) existingBytes else 0L
                item.totalBytes = if (contentLen > 0L) {
                    if (append) existingBytes + contentLen else contentLen
                } else -1L

                val buf = ByteArray(16384)
                var lastTickMs = System.currentTimeMillis()
                var bytesSinceTick = 0L

                conn.inputStream.use { input ->
                    FileOutputStream(partFile, append).use { fos ->
                        while (true) {
                            if (cFlag.get()) {
                                item.status = Status.CANCELED
                                item.speedBytesPerSec = 0L
                                break
                            }
                            if (pFlag.get()) {
                                item.status = Status.PAUSED
                                item.speedBytesPerSec = 0L
                                break
                            }
                            val read = input.read(buf)
                            if (read == -1) break
                            fos.write(buf, 0, read)
                            item.downloadedBytes += read
                            bytesSinceTick += read
                            val now = System.currentTimeMillis()
                            val elapsed = now - lastTickMs
                            if (elapsed >= 350L) {
                                item.speedBytesPerSec = (bytesSinceTick * 1000L) / elapsed
                                bytesSinceTick = 0L
                                lastTickMs = now
                                notifyListeners()
                            }
                        }
                    }
                }

                when (item.status) {
                    Status.CANCELED -> {
                        partFile.delete()
                    }
                    Status.PAUSED -> {
                        // Keep .part file for Range resume
                    }
                    else -> {
                        if (!item.expectedSha1.isNullOrBlank()) {
                            val ok = HashUtils.compareSHA1(partFile, item.expectedSha1)
                            if (!ok) {
                                partFile.delete()
                                throw IOException("SHA-1 integrity check failed")
                            }
                        }
                        if (destFile.exists()) destFile.delete()
                        if (!partFile.renameTo(destFile)) {
                            partFile.copyTo(destFile, overwrite = true)
                            partFile.delete()
                        }
                        item.status = Status.COMPLETED
                        item.totalBytes = destFile.length()
                        item.downloadedBytes = destFile.length()
                        item.speedBytesPerSec = 0L
                        item.completedAtMs = System.currentTimeMillis()
                        onComplete?.invoke(destFile)
                    }
                }
            } catch (e: Exception) {
                if (cFlag.get()) {
                    partFile.delete()
                    item.status = Status.CANCELED
                } else if (pFlag.get()) {
                    item.status = Status.PAUSED
                } else {
                    item.status = Status.FAILED
                    item.errorMessage = e.message ?: e.javaClass.simpleName
                }
                item.speedBytesPerSec = 0L
            } finally {
                conn?.disconnect()
                pauseFlags.remove(item.id)
                cancelFlags.remove(item.id)
                persist()
                notifyListeners()
            }
        }
    }

    private fun notifyListeners() {
        val snap = items.toList()
        Tools.runOnUiThread {
            for (l in listeners) {
                l.onDownloadsChanged(snap)
            }
        }
    }
}
