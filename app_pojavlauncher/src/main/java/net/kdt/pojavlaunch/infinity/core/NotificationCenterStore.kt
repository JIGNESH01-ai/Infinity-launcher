package net.kdt.pojavlaunch.infinity.core

import net.kdt.pojavlaunch.Tools
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Persisted launcher Notification Center storing real events (downloads, auth, backups,
 * theme actions, errors, updates) with unread counts and listener hooks.
 */
object NotificationCenterStore {
    private const val MAX_ITEMS = 80
    private val lock = Any()
    private val items = ArrayList<Entry>()
    private var loaded = false
    private val listeners = CopyOnWriteArrayList<() -> Unit>()

    data class Entry(
        val id: Long,
        val message: String,
        val level: String, // INFO, SUCCESS, WARNING, ERROR
        val timestampMs: Long,
        var read: Boolean
    ) {
        fun formattedTime(): String {
            return SimpleDateFormat("MMM d, HH:mm:ss", Locale.getDefault()).format(Date(timestampMs))
        }
    }

    private fun storeFile(): File? {
        val base = Tools.DIR_DATA ?: return null
        return File(base, "infinity_notifications.json")
    }

    private fun ensureLoaded() {
        if (loaded) return
        synchronized(lock) {
            if (loaded) return
            loaded = true
            val f = storeFile() ?: return
            if (!f.isFile) return
            try {
                val arr = JSONArray(f.readText())
                items.clear()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    items.add(
                        Entry(
                            id = o.optLong("id", System.currentTimeMillis() + i),
                            message = o.optString("msg", ""),
                            level = o.optString("lvl", "INFO"),
                            timestampMs = o.optLong("ts", System.currentTimeMillis()),
                            read = o.optBoolean("read", true)
                        )
                    )
                }
            } catch (_: Exception) {}
        }
    }

    private fun persistLocked() {
        val f = storeFile() ?: return
        try {
            f.parentFile?.mkdirs()
            val arr = JSONArray()
            for (e in items) {
                arr.put(
                    JSONObject()
                        .put("id", e.id)
                        .put("msg", e.message)
                        .put("lvl", e.level)
                        .put("ts", e.timestampMs)
                        .put("read", e.read)
                )
            }
            f.writeText(arr.toString())
        } catch (_: Exception) {}
    }

    @JvmStatic
    fun record(message: String, level: String) {
        if (message.isBlank()) return
        ensureLoaded()
        synchronized(lock) {
            // Avoid flooding duplicate identical notification within 2 seconds
            val now = System.currentTimeMillis()
            val prev = items.firstOrNull()
            if (prev != null && prev.message == message && (now - prev.timestampMs) < 2000L) {
                return
            }
            items.add(0, Entry(now, message.trim(), level, now, read = false))
            while (items.size > MAX_ITEMS) items.removeAt(items.lastIndex)
            persistLocked()
        }
        notifyListeners()
    }

    @JvmStatic
    fun snapshot(): List<Entry> {
        ensureLoaded()
        synchronized(lock) {
            return items.map { it.copy() }
        }
    }

    @JvmStatic
    fun unreadCount(): Int {
        ensureLoaded()
        synchronized(lock) {
            return items.count { !it.read }
        }
    }

    @JvmStatic
    fun markAllRead() {
        ensureLoaded()
        synchronized(lock) {
            var changed = false
            for (e in items) {
                if (!e.read) { e.read = true; changed = true }
            }
            if (changed) persistLocked()
        }
        notifyListeners()
    }

    @JvmStatic
    fun clearAll() {
        ensureLoaded()
        synchronized(lock) {
            items.clear()
            persistLocked()
        }
        notifyListeners()
    }

    private val javaListeners = java.util.concurrent.ConcurrentHashMap<Runnable, () -> Unit>()

    @JvmStatic
    fun addListener(l: Runnable) {
        val wrapper: () -> Unit = { l.run() }
        val prev = javaListeners.put(l, wrapper)
        if (prev != null) listeners.remove(prev)
        listeners.add(wrapper)
    }

    @JvmStatic
    fun removeListener(l: Runnable) {
        val prev = javaListeners.remove(l)
        if (prev != null) listeners.remove(prev)
    }

    fun addKotlinListener(l: () -> Unit) {
        listeners.add(l)
    }

    fun removeKotlinListener(l: () -> Unit) {
        listeners.remove(l)
    }

    private fun notifyListeners() {
        Tools.runOnUiThread {
            for (l in listeners) {
                try { l() } catch (_: Exception) {}
            }
        }
    }
}
