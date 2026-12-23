package com.velvetaudio.player.util

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileWriter
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Toggleable, async file logger writing timestamped app events and uncaught crashes
 * to external app-specific storage (readable both via In-App Log Viewer / Share and `adb pull`).
 */
object AppLogger {
    private const val MAX_LOG_BYTES = 4L * 1024L * 1024L
    private const val LOG_FILE_NAME = "velvetaudio.log"
    private const val PREV_LOG_FILE_NAME = "velvetaudio.prev.log"

    @Volatile
    var enabled: Boolean = true
        private set

    @Volatile
    private var logDir: File? = null

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var crashHandlerInstalled = false

    private val writerExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "VelvetFileLogger").apply { isDaemon = true }
    }

    private val timestampFormat = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat =
            SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)
    }

    private const val PREF_FILE = "velvet_logger_boot"
    private const val PREF_KEY_ENABLED = "enabled"

    fun init(context: Context, initialEnabled: Boolean) {
        appContext = context.applicationContext
        val dir = File(context.getExternalFilesDir(null) ?: context.filesDir, "logs")
        runCatching { dir.mkdirs() }
        logDir = dir
        val bootEnabled = runCatching {
            context.applicationContext.getSharedPreferences(PREF_FILE, Context.MODE_PRIVATE)
                .getBoolean(PREF_KEY_ENABLED, initialEnabled)
        }.getOrDefault(initialEnabled)
        enabled = bootEnabled
        installCrashHandler()
        if (bootEnabled) {
            i("AppLogger", "Session initialized -> ${File(dir, LOG_FILE_NAME).absolutePath}")
        }
    }

    fun setEnabled(newEnabled: Boolean) {
        appContext?.let { ctx ->
            runCatching {
                ctx.getSharedPreferences(PREF_FILE, Context.MODE_PRIVATE)
                    .edit()
                    .putBoolean(PREF_KEY_ENABLED, newEnabled)
                    .apply()
            }
        }
        val prev = enabled
        enabled = newEnabled
        if (newEnabled && !prev) {
            i("AppLogger", "App file logging turned ON")
        } else if (!newEnabled && prev) {
            appendLineSync("I", "AppLogger", "App file logging turned OFF")
        }
    }

    fun d(tag: String, message: String) {
        log("D", tag, message, null)
    }

    fun i(tag: String, message: String) {
        log("I", tag, message, null)
    }

    fun w(tag: String, message: String, throwable: Throwable? = null) {
        log("W", tag, message, throwable)
    }

    fun e(tag: String, message: String, throwable: Throwable? = null) {
        log("E", tag, message, throwable)
    }

    fun getCurrentLogFile(): File? {
        val dir = logDir ?: return null
        return File(dir, LOG_FILE_NAME)
    }

    fun getLogPathDisplay(): String =
        getCurrentLogFile()?.absolutePath ?: "Android/data/<package>/files/logs/$LOG_FILE_NAME"

    fun getTotalLogBytes(): Long {
        val dir = logDir ?: return 0L
        val cur = File(dir, LOG_FILE_NAME).takeIf { it.exists() }?.length() ?: 0L
        val prev = File(dir, PREV_LOG_FILE_NAME).takeIf { it.exists() }?.length() ?: 0L
        return cur + prev
    }

    fun readRecentLogs(maxChars: Int = 120_000): String {
        val dir = logDir ?: return "Logger not initialized."
        val prev = File(dir, PREV_LOG_FILE_NAME).takeIf { it.exists() }
        val cur = File(dir, LOG_FILE_NAME).takeIf { it.exists() }
        if (cur == null && prev == null) {
            return if (enabled) "No log entries recorded yet." else "App logging is currently turned off."
        }
        val combined = buildString {
            if (prev != null && (cur?.length() ?: 0L) < maxChars) {
                runCatching { append(prev.readText()) }
            }
            if (cur != null) {
                runCatching { append(cur.readText()) }
            }
        }
        return if (combined.length > maxChars) {
            "... (truncated)\n" + combined.takeLast(maxChars)
        } else {
            combined.ifBlank { "Log file is empty." }
        }
    }

    fun clearLogs() {
        val dir = logDir ?: return
        writerExecutor.execute {
            runCatching { File(dir, LOG_FILE_NAME).delete() }
            runCatching { File(dir, PREV_LOG_FILE_NAME).delete() }
        }
    }

    fun buildShareIntent(context: Context): Intent? {
        val file = getCurrentLogFile()?.takeIf { it.exists() && it.length() > 0L } ?: return null
        val uri = runCatching {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        }.getOrNull() ?: return null
        return Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "VelvetAudio Diagnostic Log")
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    private fun log(level: String, tag: String, message: String, throwable: Throwable?) {
        runCatching {
            when (level) {
                "D" -> if (throwable != null) android.util.Log.d(tag, message, throwable) else android.util.Log.d(tag, message)
                "I" -> if (throwable != null) android.util.Log.i(tag, message, throwable) else android.util.Log.i(tag, message)
                "W" -> if (throwable != null) android.util.Log.w(tag, message, throwable) else android.util.Log.w(tag, message)
                else -> if (throwable != null) android.util.Log.e(tag, message, throwable) else android.util.Log.e(tag, message)
            }
        }
        if (!enabled || logDir == null) return
        val fullMsg = if (throwable != null) {
            val sw = StringWriter()
            throwable.printStackTrace(PrintWriter(sw))
            "$message\n${sw.toString().trimEnd()}"
        } else {
            message
        }
        val ts = timestampFormat.get()?.format(Date()) ?: ""
        val formatted = "$ts $level/$tag: $fullMsg"
        writerExecutor.execute {
            writeLineToDisk(formatted)
        }
    }

    private fun appendLineSync(level: String, tag: String, message: String) {
        if (logDir == null) return
        val ts = timestampFormat.get()?.format(Date()) ?: ""
        val formatted = "$ts $level/$tag: $message"
        runCatching {
            writerExecutor.submit { writeLineToDisk(formatted) }.get()
        }
    }

    @Synchronized
    private fun writeLineToDisk(line: String) {
        val dir = logDir ?: return
        runCatching {
            if (!dir.exists()) dir.mkdirs()
            val file = File(dir, LOG_FILE_NAME)
            if (file.exists() && file.length() > MAX_LOG_BYTES) {
                val backup = File(dir, PREV_LOG_FILE_NAME)
                if (backup.exists()) backup.delete()
                file.renameTo(backup)
            }
            FileWriter(file, true).use { fw ->
                fw.append(line)
                fw.append('\n')
                fw.flush()
            }
        }
    }

    private fun installCrashHandler() {
        if (crashHandlerInstalled) return
        crashHandlerInstalled = true
        val prevHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            if (enabled) {
                val sw = StringWriter()
                throwable.printStackTrace(PrintWriter(sw))
                val ts = timestampFormat.get()?.format(Date()) ?: ""
                val entry = "$ts E/CRASH: Uncaught exception on thread '${thread.name}':\n${sw.toString().trimEnd()}"
                runCatching {
                    writeLineToDisk(entry)
                }
            }
            prevHandler?.uncaughtException(thread, throwable)
        }
    }
}
