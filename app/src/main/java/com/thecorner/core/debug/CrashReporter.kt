package com.thecorner.core.debug

import android.content.Context
import android.os.Build
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.time.Instant

/**
 * Capture des plantages, pour les versions de développement uniquement.
 *
 * Raison d'être : sur le poste de développement, `adb` est inutilisable (le
 * réseau d'entreprise bloque tout TCP direct). Sans ce filet, un plantage sur
 * l'appareil ne laisse aucune trace exploitable et le diagnostic se réduit à
 * des hypothèses.
 *
 * Le rapport est écrit dans le stockage **interne** de l'application, affiché au
 * lancement suivant, puis effacé dès que l'utilisateur l'a consulté.
 *
 * Une pile d'appels Java ne contient pas la valeur des variables : aucun numéro
 * de carte ni code PIN ne peut s'y retrouver. Le mécanisme n'est de toute façon
 * installé qu'en build debug.
 */
object CrashReporter {

    private const val FILE_NAME = "last_crash.txt"

    fun install(context: Context, versionName: String) {
        val appContext = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()

        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            // Si l'écriture échoue, on laisse malgré tout le gestionnaire
            // d'origine faire son travail : masquer un plantage serait pire.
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
