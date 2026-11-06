package com.thecorner.core.debug

import android.content.Context
import android.os.Build
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.time.Instant

/**
 * Captures crashes, in development builds only.
 *
 * Reason for existing: on the development machine `adb` is unusable, because
 * the corporate network blocks all direct TCP. Without this safety net a crash
 * on the device leaves no usable trace and diagnosis is reduced to guesswork.
 *
 * The report is written to the app's **internal** storage, shown on the next
 * launch, then deleted as soon as the user has read it.
 *
 * A Java stack trace does not contain variable values: no card number or PIN
 * can end up in it. The mechanism is installed in debug builds only anyway.
 */
object CrashReporter {

    private const val FILE_NAME = "last_crash.txt"

    fun install(context: Context, versionName: String) {
        val appContext = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()

        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            // If writing fails we still let the original handler do its job:
            // hiding a crash would be worse.
            runCatching { write(appContext, versionName, thread, throwable) }
            previous?.uncaughtException(thread, throwable)
        }
    }

    fun read(context: Context): String? {
        val file = File(context.applicationContext.filesDir, FILE_NAME)
        return if (file.exists()) file.readText().takeIf { it.isNotBlank() } else null
    }

    fun clear(context: Context) {
        runCatching { File(context.applicationContext.filesDir, FILE_NAME).delete() }
    }

    private fun write(
        context: Context,
        versionName: String,
        thread: Thread,
        throwable: Throwable,
    ) {
        val stack = StringWriter().also { writer ->
            PrintWriter(writer).use(throwable::printStackTrace)
        }.toString()

        val report = buildString {
            appendLine("The Corner $versionName")
            appendLine("date      : ${Instant.now()}")
            appendLine("appareil  : ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("Android   : ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine("thread    : ${thread.name}")
            appendLine()
            append(stack)
        }
        File(context.filesDir, FILE_NAME).writeText(report)
    }
}
