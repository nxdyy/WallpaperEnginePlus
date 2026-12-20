package io.wallpaper.soundfix

/**
 * native 安装入口。由 HookEntry 在 SceneLib.initLibrary 后调用：
 * System.load(module nativeLibraryDir + "/libsoundfix.so") 之后执行 install。
 */
object SoundFixNative {
    @JvmStatic
    external fun install(bridge: Any): Boolean

    /**
     * 安装 native 崩溃信号处理器（SIGSEGV/SIGABRT/SIGBUS/SIGFPE/SIGILL）。
     * 捕获后回调 callback.onNativeCrash(String)，由 CrashReporter 拉起错误报告界面。
     */
    @JvmStatic
    external fun installCrashHandler(callback: Any): Boolean
}
