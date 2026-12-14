package io.wallpaper.soundfix.hotfix

import android.content.Context
import java.io.File
import java.lang.reflect.Executable
import java.lang.reflect.Method

/**
 * 热更新补丁入口类必须实现的接口。
 *
 * 补丁 DEX 中的入口类固定为 `io.wallpaper.soundfix.hotfix.HotfixEntry`，
 * 该类不能出现在模块 APK 中（否则会被父类加载器优先加载）。
 */
interface HotfixPatch {
    fun install(context: HotfixContext)
}

/**
 * 提供给补丁的稳定上下文。补丁不直接依赖 Xposed API，
 * 所有 hook/反优化/log 都通过 Bootstrap 转发，避免动态加载代码访问框架 API。
 */
interface HotfixContext {
    /** 宿主应用上下文。onPackageReady 阶段可能为 null，补丁应在运行时再获取。 */
    fun application(): Context?

    /** 壁纸引擎（宿主）的 ClassLoader。 */
    val targetClassLoader: ClassLoader

    /** 模块 APK 的 versionCode。 */
    val moduleVersionCode: Int

    /** 壁纸引擎的 versionCode；未知时为 0。 */
    val weVersionCode: Long

    /** 当前补丁标识（读取补丁目录下的 id.txt，缺失时为 unknown）。 */
    val patchId: String

    /** 宿主应用的 files 目录（补丁也存放在这里）。 */
    val filesDir: File

    fun findClass(name: String): Class<*>

    /** 以默认优先级安装 hook（默认 50）。 */
    fun hook(method: Method, hook: HotfixHook)

    /**
     * 安装 hook。
     * 优先级越高越先执行；补丁可用 [Int.MAX_VALUE] 抢在内置 hook 之前，
     * 或在回调里决定是否调用 proceed。
     */
    fun hook(method: Method, priority: Int, hook: HotfixHook)

    fun deoptimize(method: Method)

    fun log(message: String)

    /** 补丁包内 lib/arm64-v8a/libsoundfix.so 的绝对路径，没有则为 null。 */
    fun nativeLibPath(): String?
}

interface HotfixHook {
    fun intercept(chain: HotfixChain): Any?
}

interface HotfixChain {
    val thisObject: Any?
    val executable: Executable
    fun getArg(index: Int): Any?
    fun getArgs(): List<Any?>
    fun proceed(): Any?
    fun proceed(args: Array<Any?>): Any?
    fun proceedWith(thisObject: Any, args: Array<Any?>): Any?
}
