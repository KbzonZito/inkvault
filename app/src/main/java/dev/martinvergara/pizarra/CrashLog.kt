package dev.martinvergara.pizarra

import android.content.Context
import android.os.Build
import java.io.File

/**
 * When the app closes because of an error, the details stay in a local file (never sent
 * anywhere). The gallery offers to report it on GitHub, where you see the text before sending.
 * Nothing from your drawings or vault goes in it.
 */
object CrashLog {
    private fun file(context: Context) = File(context.filesDir, "last-crash.txt")

    fun install(context: Context) {
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                file(app).writeText(buildString {
                    appendLine(diagnostics(app))
                    appendLine("Time: ${java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", java.util.Locale.US).format(java.util.Date())}")
                    appendLine("Thread: ${thread.name}")
                    appendLine()
                    append(scrub(error.stackTraceToString()).take(12_000))
                })
            } catch (_: Throwable) {
            }
            previous?.uncaughtException(thread, error)
        }
    }

    /** Messages can carry file names from the vault; keep only the error types and code locations. */
    private fun scrub(trace: String): String = trace.lines().joinToString("\n") { line ->
        val t = line.trimStart()
        if (t.startsWith("at ") || t.startsWith("...")) line
        else line.substringBefore(':').let { head -> if (head.length < line.length) "$head: (message removed)" else line }
    }

    fun pending(context: Context): String? = file(context).takeIf { it.isFile }?.readText()

    fun clear(context: Context) { file(context).delete() }

    /** App and device, for bug reports. */
    fun diagnostics(context: Context): String {
        val info = try { context.packageManager.getPackageInfo(context.packageName, 0) } catch (_: Exception) { null }
        return buildString {
            appendLine("Inkvault ${info?.versionName ?: "?"} (${if (Build.VERSION.SDK_INT >= 28) info?.longVersionCode else info?.versionCode})")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
            append("Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        }
    }

    const val ISSUES_URL = "https://github.com/KbzonZito/inkvault/issues/new?template=bug_report.yml"
}

class InkvaultApplication : android.app.Application() {
    override fun onCreate() {
        super.onCreate()
        CrashLog.install(this)
        if (BuildConfig.DEBUG) {
            android.os.StrictMode.setThreadPolicy(android.os.StrictMode.ThreadPolicy.Builder().detectDiskWrites().detectNetwork().penaltyLog().build())
            android.os.StrictMode.setVmPolicy(android.os.StrictMode.VmPolicy.Builder().detectLeakedClosableObjects().detectActivityLeaks().penaltyLog().build())
        }
    }
}
