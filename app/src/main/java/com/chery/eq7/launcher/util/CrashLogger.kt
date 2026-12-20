package com.chery.eq7.launcher.util

import android.content.Context
import android.os.Build
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object CrashLogger {
    private const val FILE_NAME = "chery_eq7_crash_log.txt"
    private const val MAX_BYTES = 64 * 1024

    @Volatile
    private var installed = false
    private var appContext: Context? = null
    private var previousHandler: Thread.UncaughtExceptionHandler? = null

    fun install(context: Context) {
        appContext = context.applicationContext
        if (installed) return
        installed = true
        previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                appendCrash(thread.name, throwable)
            } catch (_: Throwable) {
            }
            previousHandler?.uncaughtException(thread, throwable)
        }
    }

    private fun logFile(context: Context? = appContext): File? {
        val ctx = context ?: return null
        val dir = ctx.getExternalFilesDir(null) ?: ctx.filesDir
        return File(dir, FILE_NAME)
    }

    fun logFilePath(context: Context): String = logFile(context)?.absolutePath ?: FILE_NAME

    fun appendCrash(threadName: String, throwable: Throwable) {
        val file = logFile() ?: return
        val sw = StringWriter()
        throwable.printStackTrace(PrintWriter(sw))
        val ts = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        val entry = buildString {
            appendLine("=== CRASH $ts | Thread: $threadName ===")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} | Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine(sw.toString())
            appendLine("--------------------------------------------")
        }
        val existing = if (file.exists()) runCatching { file.readText() }.getOrDefault("") else ""
        val combined = existing + entry
        val trimmed = if (combined.length > MAX_BYTES) combined.takeLast(MAX_BYTES) else combined
        file.writeText(trimmed)
    }

    fun appendMessage(context: Context, tag: String, message: String) {
        runCatching {
            val file = logFile(context) ?: return
            val ts = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
            val line = "[$ts] [$tag] $message\n"
            val existing = if (file.exists()) runCatching { file.readText() }.getOrDefault("") else ""
            val combined = existing + line
            file.writeText(if (combined.length > MAX_BYTES) combined.takeLast(MAX_BYTES) else combined)
        }
    }

    fun readLog(context: Context): String {
        val file = logFile(context) ?: return ""
        return if (!file.exists()) "" else runCatching { file.readText() }.getOrDefault("")
    }

    fun clearLog(context: Context) {
        runCatching {
            val file = logFile(context)
            if (file != null && file.exists()) file.delete()
        }
    }
}
