package com.etelevizor.iptv.util

import android.content.Context
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Records the last uncaught crash stacktrace locally so users can inspect
 * or share it from Settings -> Diagnostics if an error ever occurs.
 */
object CrashLogger {

    private const val FILE_NAME = "last_crash.txt"

    fun install(context: Context) {
        val appCtx = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                val sw = StringWriter()
                throwable.printStackTrace(PrintWriter(sw))
                val ts = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
                val text = "Time: $ts\nThread: ${thread.name}\n\n$sw"
                File(appCtx.filesDir, FILE_NAME).writeText(text, Charsets.UTF_8)
            } catch (_: Throwable) {
                // Ignore logging errors
            }
            previous?.uncaughtException(thread, throwable)
        }
    }

    fun readLastCrash(context: Context): String {
        val file = File(context.applicationContext.filesDir, FILE_NAME)
        return if (file.exists()) file.readText(Charsets.UTF_8) else ""
    }

    fun clearLastCrash(context: Context) {
        File(context.applicationContext.filesDir, FILE_NAME).delete()
    }
}
