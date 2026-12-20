package io.wallpaper.soundfix

import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Looper
import android.os.Process
import android.util.Log
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 崩溃拦截与报告（运行在目标应用进程内）。
 *
 * 在 onModuleLoaded（Application 创建之前）安装全局 UncaughtExceptionHandler，
 * 因此启动阶段（连主界面都没加载出来）的崩溃也能被捕获。
 * 捕获后把报告通过显式 Intent 交给模块自身的 ErrorReportActivity（独立进程显示），
 * 不依赖目标应用 UI，也不依赖目标应用进程继续存活。
 *
 * native 崩溃由 libsoundfix.so 的信号处理器捕获后回调 [onNativeCrash]。
 */
object CrashReporter {

    private const val TAG = "WESoundFix"
    private const val REPORT_DIR = "wep_crash_reports"
    private const val MAX_KEEP = 10
    private const val MAX_REPORT_CHARS = 250_000
    private const val MAX_BREADCRUMBS = 40
    private const val DEFAULT_PROCESS = "unknown"

    private val installed = AtomicBoolean(false)
    private val handling = AtomicBoolean(false)
    private val breadcrumbs = ArrayDeque<String>()

    @Volatile private var previousHandler: Thread.UncaughtExceptionHandler? = null
    @Volatile private var modulePackage: String? = null
    @Volatile private var targetPackage: String? = null
    @Volatile private var targetVersionCode: Long = 0L
    @Volatile private var processName: String = DEFAULT_PROCESS

    /** 在 onModuleLoaded 调用：早于 Application.onCreate 安装处理器。 */
    fun install(moduleInfo: ApplicationInfo?, process: String) {
        processName = process
        if (moduleInfo != null && !moduleInfo.packageName.isNullOrEmpty()) {
            modulePackage = moduleInfo.packageName
        }
        breadcrumb("onModuleLoaded process=$process")
        if (!installed.compareAndSet(false, true)) return
        try {
            previousHandler = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
                handleUncaught(thread, throwable)
            }
        } catch (t: Throwable) {
            Log.e(TAG, "install crash handler failed", t)
        }
    }

    /** onPackageReady 时补充目标应用信息。 */
    fun attachPackage(packageName: String, versionCode: Long = 0L) {
        targetPackage = packageName
        if (versionCode > 0) targetVersionCode = versionCode
        breadcrumb("onPackageReady $packageName vc=$versionCode")
    }

    fun setTargetVersion(versionCode: Long) {
        if (versionCode > 0) targetVersionCode = versionCode
    }

    /** 记录关键阶段，崩溃报告会带上最近若干条，便于判断崩溃发生在哪一步。 */
    fun breadcrumb(message: String) {
        val line = "${time("HH:mm:ss.SSS")} $message"
        synchronized(breadcrumbs) {
            breadcrumbs.addLast(line)
            while (breadcrumbs.size > MAX_BREADCRUMBS) {
                breadcrumbs.removeFirst()
            }
        }
    }

    /** native 信号处理器通过 JNI 回调（看门狗线程）。 */
    @Suppress("unused")
    fun onNativeCrash(nativeInfo: String) {
        if (!handling.compareAndSet(false, true)) return
        try {
            breadcrumb("NATIVE CRASH")
            val report = buildReport(null, null, nativeInfo)
            persist(report)
            launchReportActivity(report, buildNativeSummary(nativeInfo))
        } catch (t: Throwable) {
            Log.e(TAG, "native crash report failed", t)
        }
    }

    private fun handleUncaught(thread: Thread, throwable: Throwable) {
        if (!handling.compareAndSet(false, true)) {
            // 处理崩溃时再次崩溃：直接结束进程，避免递归
            killSelf()
            return
        }
        try {
            breadcrumb("UNCAUGHT in ${thread.name}")
            Log.e(TAG, "uncaught exception in ${thread.name}", throwable)
            val report = buildReport(thread, throwable, null)
            persist(report)
            launchReportActivity(report, buildJavaSummary(throwable))
        } catch (t: Throwable) {
            // 报告生成失败时退回系统默认处理器，至少保留系统崩溃提示
            Log.e(TAG, "build crash report failed", t)
            val prev = previousHandler
            if (prev != null) {
                try {
                    prev.uncaughtException(thread, throwable)
                    return
                } catch (_: Throwable) {
                }
            }
        }
        // 给错误报告界面留出启动时间后结束进程
        // （不调用系统默认处理器，避免系统“屡次停止运行”弹窗盖住错误报告）
        try {
            Thread.sleep(600)
        } catch (_: InterruptedException) {
        }
        killSelf()
    }

    private fun killSelf() {
        try {
            Process.killProcess(Process.myPid())
        } catch (_: Throwable) {
        }
        try {
            Runtime.getRuntime().halt(10)
        } catch (_: Throwable) {
        }
    }

    // ------------------------------------------------------------ 报告内容

    private fun buildJavaSummary(throwable: Throwable): String = buildString {
        append(throwable.javaClass.name)
        val msg = throwable.message?.trim().orEmpty()
        if (msg.isNotEmpty()) {
            append(": ")
            append(msg.take(300))
        }
        append("\n位置: ")
        append(crashLocation(throwable))
    }

    private fun buildNativeSummary(nativeInfo: String): String {
        val lines = nativeInfo.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        val signal = lines.firstOrNull() ?: "Native 信号崩溃"
        val frames = lines.filter { it.startsWith("#") }.take(4).joinToString("\n")
        return buildString {
            append("Native 信号崩溃\n")
            append(signal)
            if (frames.isNotEmpty()) {
                append("\n")
                append(frames)
            }
        }
    }

    private fun buildReport(
        thread: Thread?,
        throwable: Throwable?,
        nativeInfo: String?
    ): String {
        val ctx = currentApplication() ?: systemContext()
        val pkg = targetPackage
            ?: processName.substringBefore(':').takeIf { it.contains('.') }
            ?: ctx?.packageName ?: "unknown"
        val pkgInfo = queryPackageInfo(ctx, pkg)
        val appVersionName = pkgInfo?.first ?: "?"
        val appVersionCode = pkgInfo?.second?.takeIf { it > 0 } ?: targetVersionCode
        val proc = resolveProcessName()
        val isMain = thread != null && Looper.getMainLooper()?.thread === thread

        val sb = StringBuilder()
        sb.appendLine("========== Wallpaper Engine Plus 崩溃报告 ==========")
        sb.appendLine("[摘要]")
        sb.appendLine("时间: ${time("yyyy-MM-dd HH:mm:ss.SSS Z")}")
        if (throwable != null) {
            sb.appendLine("类型: ${throwable.javaClass.name}")
            sb.appendLine("消息: ${throwable.message ?: "(无)"}")
            sb.appendLine("位置: ${crashLocation(throwable)}")
        } else {
            sb.appendLine("类型: Native 信号崩溃")
            sb.appendLine("位置: 见下方 Native 崩溃信息")
        }
        if (thread != null) {
            sb.appendLine("线程: ${thread.name} (id=${thread.id}${if (isMain) ", 主线程" else ""})")
        } else {
            sb.appendLine("线程: native watchdog")
        }
        sb.appendLine()
        sb.appendLine("[环境]")
        sb.appendLine("应用: $pkg $appVersionName ($appVersionCode)")
        sb.appendLine("进程: $proc (pid=${Process.myPid()})")
        val modPkg = modulePackage?.let { " [$it]" } ?: ""
        sb.appendLine("模块: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})$modPkg")
        sb.appendLine("设备: ${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE})")
        sb.appendLine("系统: Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
        sb.appendLine("ABI: ${Build.SUPPORTED_ABIS.joinToString(", ")}")
        sb.appendLine("语言: ${Locale.getDefault().toLanguageTag()}")
        sb.appendLine("指纹: ${Build.FINGERPRINT}")
        sb.appendLine()

        val crumbs = snapshotBreadcrumbs()
        if (crumbs.isNotEmpty()) {
            sb.appendLine("[阶段记录]")
            for (line in crumbs) {
                sb.appendLine(line)
            }
            sb.appendLine()
        }
        if (throwable != null) {
            sb.appendLine("[完整堆栈]")
            sb.appendLine(stackTraceOf(throwable))
        }
        if (!nativeInfo.isNullOrEmpty()) {
            sb.appendLine("[Native 崩溃信息]")
            sb.appendLine(nativeInfo)
        }
        sb.appendLine("========== 报告结束 ==========")
        return sb.toString()
    }

    private fun stackTraceOf(throwable: Throwable): String = try {
        val sw = StringWriter()
        val pw = PrintWriter(sw)
        throwable.printStackTrace(pw)
        pw.flush()
        sw.toString()
    } catch (_: Throwable) {
        "${throwable.javaClass.name}: ${throwable.message}"
    }

    private fun crashLocation(throwable: Throwable): String {
        val frames = throwable.stackTrace
        // 优先应用自身代码（io.wallpaperengine.*）
        for (el in frames) {
            if (el.className.startsWith("io.wallpaperengine")) return formatFrame(el)
        }
        for (el in frames) {
            if (!isSystemFrame(el.className)) return formatFrame(el)
        }
        return frames.firstOrNull()?.let { formatFrame(it) } ?: "unknown"
    }

    private fun isSystemFrame(className: String): Boolean =
        className.startsWith("java.") || className.startsWith("javax.") ||
            className.startsWith("android.") || className.startsWith("androidx.") ||
            className.startsWith("kotlin.") || className.startsWith("kotlinx.") ||
            className.startsWith("com.android.") || className.startsWith("dalvik.") ||
            className.startsWith("libcore.") || className.startsWith("sun.") ||
            className.startsWith("jdk.")

    private fun formatFrame(el: StackTraceElement): String {
        val file = el.fileName ?: "Unknown Source"
        return "${el.className}.${el.methodName}($file:${el.lineNumber})"
    }

    // ------------------------------------------------------------ 保存与拉起界面

    private fun persist(report: String) {
        try {
            val app = currentApplication() ?: return
            val dir = File(app.filesDir, REPORT_DIR)
            if (!dir.exists()) dir.mkdirs()
            val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
            val file = File(dir, "crash-$stamp-${Process.myPid()}.txt")
            file.writeText(report)
            val files = dir.listFiles { f -> f.name.startsWith("crash-") && f.name.endsWith(".txt") }
                ?.sortedBy { it.name } ?: emptyList()
            if (files.size > MAX_KEEP) {
                files.take(files.size - MAX_KEEP).forEach { runCatching { it.delete() } }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "persist crash report failed", t)
        }
    }

    private fun launchReportActivity(report: String, summary: String) {
        val ctx = currentApplication() ?: systemContext()
        if (ctx == null) {
            Log.e(TAG, "crash report: no context to launch activity")
            return
        }
        val payload = if (report.length > MAX_REPORT_CHARS) {
            report.take(MAX_REPORT_CHARS) + "\n...(报告过长，已截断)"
        } else {
            report
        }
        // 并行通知模块进程：保存报告并尝试从模块进程拉起界面
        // （目标进程的 startActivity 可能被 Android 10+ 后台启动限制静默拦截）
        try {
            Thread { saveToModuleProvider(ctx, payload, summary) }.start()
        } catch (_: Throwable) {
        }

        val candidates = listOfNotNull(
            modulePackage,
            targetPackage,
            BuildConfig.APPLICATION_ID
        ).filter { it.isNotEmpty() }.distinct()

        for (pkg in candidates) {
            try {
                val intent = Intent().apply {
                    setClassName(pkg, ErrorReportActivity::class.java.name)
                    addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_ACTIVITY_CLEAR_TOP or
                            Intent.FLAG_ACTIVITY_SINGLE_TOP
                    )
                    putExtra(ErrorReportActivity.EXTRA_REPORT, payload)
                    putExtra(ErrorReportActivity.EXTRA_SUMMARY, summary)
                }
                ctx.startActivity(intent)
                Log.i(TAG, "crash report activity started via $pkg")
                return
            } catch (t: Throwable) {
                Log.w(TAG, "crash report activity start failed via $pkg", t)
            }
        }
    }

    private fun saveToModuleProvider(ctx: Context, report: String, summary: String) {
        try {
            val extras = Bundle().apply {
                putString("report", report)
                putString("summary", summary)
            }
            ctx.contentResolver.call(
                Uri.parse("content://${StatusProvider.AUTHORITY}"), "crash", null, extras)
        } catch (t: Throwable) {
            Log.w(TAG, "save crash report to module provider failed", t)
        }
    }

    // ------------------------------------------------------------ 环境信息

    private fun currentApplication(): Context? = try {
        Class.forName("android.app.ActivityThread")
            .getDeclaredMethod("currentApplication").invoke(null) as? Context
    } catch (_: Throwable) {
        null
    }

    /** Application 尚未创建时的兜底 Context，用于拉起错误报告界面。 */
    private fun systemContext(): Context? = try {
        val at = Class.forName("android.app.ActivityThread")
            .getDeclaredMethod("currentActivityThread").invoke(null)
        if (at == null) {
            null
        } else {
            val m = at.javaClass.getDeclaredMethod("getSystemContext")
            m.isAccessible = true
            m.invoke(at) as? Context
        }
    } catch (_: Throwable) {
        null
    }

    private fun queryPackageInfo(ctx: Context?, pkg: String): Pair<String?, Long>? {
        val pm = ctx?.packageManager ?: return null
        return try {
            val info = pm.getPackageInfo(pkg, 0)
            info.versionName to info.longVersionCode
        } catch (_: Throwable) {
            null
        }
    }

    private fun resolveProcessName(): String = try {
        val name = Application.getProcessName()
        if (name.isNullOrEmpty()) processName else name
    } catch (_: Throwable) {
        processName
    }

    private fun snapshotBreadcrumbs(): List<String> =
        synchronized(breadcrumbs) { breadcrumbs.toList() }

    private fun time(pattern: String): String = try {
        SimpleDateFormat(pattern, Locale.getDefault()).format(Date())
    } catch (_: Throwable) {
        ""
    }
}
