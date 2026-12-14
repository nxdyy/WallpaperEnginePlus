package io.wallpaper.soundfix

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import dalvik.system.InMemoryDexClassLoader
import io.github.libxposed.api.XposedInterface
import io.wallpaper.soundfix.hotfix.HotfixChain
import io.wallpaper.soundfix.hotfix.HotfixContext
import io.wallpaper.soundfix.hotfix.HotfixHook
import io.wallpaper.soundfix.hotfix.HotfixPatch
import java.io.File
import java.lang.reflect.Executable
import java.lang.reflect.Method
import java.nio.ByteBuffer

/**
 * 热更新加载器（Bootstrap 的一部分，随模块 APK 发布）。
 *
 * 在 onPackageReady 安装完内置 hook 后调用：如果 files/wep_hotfix/current/classes.dex
 * 存在，就用 InMemoryDexClassLoader 加载补丁 DEX，并调用其中的
 * io.wallpaper.soundfix.hotfix.HotfixEntry。
 *
 * 补丁 DEX 的父 ClassLoader 是模块 ClassLoader，因此补丁可以引用模块里的
 * WebWallpaper / SoundBridge / HotfixContext 等类；补丁类名不能与模块已有类重名。
 */
object HotfixLoader {

    const val TAG = "WEPHotfix"
    const val ROOT_DIR = "wep_hotfix"

    /** 补丁入口类固定名称，不能出现在模块 APK 中。 */
    private const val ENTRY_CLASS = "io.wallpaper.soundfix.hotfix.HotfixEntry"

    /** 连续启动失败达到该次数后禁用补丁，避免启动崩溃循环。 */
    private const val MAX_BOOT_FAILURES = 3

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var patchNativeLib: String? = null

    fun setAppContext(context: Context?) {
        if (context != null) {
            appContext = context.applicationContext ?: context
        }
    }

    fun currentNativeLib(): String? = patchNativeLib

    fun patchRoot(filesDir: File): File = File(filesDir, ROOT_DIR)

    /** 进程存活一段时间或 UI 正常启动后调用，清除启动失败计数。 */
    fun markHealthy(filesDir: File) {
        try {
            File(patchRoot(filesDir), "attempts").delete()
        } catch (_: Throwable) {
        }
    }

    /**
     * 尝试加载并安装补丁。
     * @return true 表示补丁已成功执行 install；false 表示没有补丁或加载失败。
     */
    fun install(
        module: XposedInterface,
        filesDir: File,
        targetClassLoader: ClassLoader,
        moduleVersionCode: Int
    ): Boolean {
        val root = patchRoot(filesDir)
        val current = File(root, "current")
        val dex = File(current, "classes.dex")
        if (!dex.isFile || dex.length() <= 0L) return false
        if (dex.length() > 20L * 1024 * 1024) {
            Log.e(TAG, "hotfix dex too large: ${dex.length()}")
            return false
        }

        val attemptsFile = File(root, "attempts")
        val attempts = try {
            if (attemptsFile.isFile) attemptsFile.readText().trim().toIntOrNull() ?: 0 else 0
        } catch (_: Throwable) {
            0
        }
        if (attempts >= MAX_BOOT_FAILURES) {
            Log.e(TAG, "hotfix disabled after $attempts failed starts: ${current.absolutePath}")
            try {
                current.renameTo(File(root, "broken-${System.currentTimeMillis()}"))
                attemptsFile.delete()
            } catch (_: Throwable) {
            }
            return false
        }
        try {
            attemptsFile.writeText((attempts + 1).toString())
        } catch (_: Throwable) {
        }

        return try {
            val bytes = dex.readBytes()
            val dexLoader = InMemoryDexClassLoader(
                ByteBuffer.wrap(bytes), HotfixLoader::class.java.classLoader)
            val entryClass = Class.forName(ENTRY_CLASS, true, dexLoader)
            val context = HotfixContextImpl(
                module, filesDir, targetClassLoader, moduleVersionCode, current)

            val instance = entryClass.getDeclaredConstructor().newInstance()
            if (instance is HotfixPatch) {
                instance.install(context)
            } else {
                val staticInstall = entryClass.getDeclaredMethod(
                    "install", HotfixContext::class.java)
                staticInstall.isAccessible = true
                staticInstall.invoke(null, context)
            }

            patchNativeLib = context.nativeLibPath()
            try {
                File(current, "loaded.txt").writeText(
                    "pid=${android.os.Process.myPid()} time=${System.currentTimeMillis()}")
            } catch (_: Throwable) {
            }
            Log.i(TAG, "hotfix installed: id=${context.patchId}, native=$patchNativeLib")
            scheduleHealthyMarker(root)
            true
        } catch (t: Throwable) {
            Log.e(TAG, "hotfix install failed", t)
            false
        }
    }

    private fun scheduleHealthyMarker(root: File) {
        try {
            Handler(Looper.getMainLooper()).postDelayed({
                try {
                    File(root, "attempts").delete()
                } catch (_: Throwable) {
                }
            }, 15_000L)
        } catch (_: Throwable) {
        }
    }

    private class HotfixContextImpl(
        private val module: XposedInterface,
        override val filesDir: File,
        override val targetClassLoader: ClassLoader,
        override val moduleVersionCode: Int,
        private val patchDir: File
    ) : HotfixContext {

        override fun application(): Context? {
            appContext?.let { return it }
            return try {
                Class.forName("android.app.ActivityThread")
                    .getDeclaredMethod("currentApplication")
                    .invoke(null) as? Context
            } catch (_: Throwable) {
                null
            }
        }

        @Volatile
        private var cachedWeVersion = -1L

        override val weVersionCode: Long
            get() {
                cachedWeVersion.takeIf { it >= 0L }?.let { return it }
                val value = try {
                    val app = application() ?: return 0L
                    app.packageManager.getPackageInfo(app.packageName, 0).longVersionCode
                } catch (_: Throwable) {
                    0L
                }
                cachedWeVersion = value
                return value
            }

        override val patchId: String = try {
            val idFile = File(patchDir, "id.txt")
            if (idFile.isFile) idFile.readText().trim() else "unknown"
        } catch (_: Throwable) {
            "unknown"
        }

        override fun findClass(name: String): Class<*> = targetClassLoader.loadClass(name)

        override fun hook(method: Method, hook: HotfixHook) {
            hook(method, XposedInterface.PRIORITY_DEFAULT, hook)
        }

        override fun hook(method: Method, priority: Int, hook: HotfixHook) {
            module.hook(method).setPriority(priority).intercept { chain ->
                hook.intercept(HotfixChainImpl(chain))
            }
        }

        override fun deoptimize(method: Method) {
            module.deoptimize(method)
        }

        override fun log(message: String) {
            Log.i(TAG, message)
            module.log(Log.INFO, TAG, message)
        }

        override fun nativeLibPath(): String? {
            val candidates = listOf(
                File(patchDir, "lib/arm64-v8a/libsoundfix.so"),
                File(patchDir, "lib/${android.os.Build.SUPPORTED_ABIS.firstOrNull() ?: "arm64-v8a"}/libsoundfix.so")
            )
            return candidates.firstOrNull { it.isFile }?.absolutePath
        }
    }

    private class HotfixChainImpl(
        private val chain: XposedInterface.Chain
    ) : HotfixChain {

        override val thisObject: Any? = chain.thisObject
        override val executable: Executable = chain.executable

        override fun getArg(index: Int): Any? = chain.getArg(index)

        override fun getArgs(): List<Any?> = chain.getArgs().map { it }

        override fun proceed(): Any? = chain.proceed()

        override fun proceed(args: Array<Any?>): Any? = chain.proceed(args)

        override fun proceedWith(thisObject: Any, args: Array<Any?>): Any? =
            chain.proceedWith(thisObject, args)
    }
}
