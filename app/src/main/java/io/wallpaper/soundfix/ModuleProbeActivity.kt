package io.wallpaper.soundfix

import android.app.Activity
import android.os.Bundle

/**
 * 模块本体存在性探测入口（无界面，启动后立即结束）。
 *
 * 集成版壁纸引擎受 Android 11+ 包可见性限制，无法通过 PackageManager 查询
 * 模块本体，ContentResolver 也找不到模块的 StatusProvider；
 * 但显式 startActivity 不受包可见性限制：组件存在则启动本 Activity 并立即结束，
 * 不存在则抛 ActivityNotFoundException。
 */
class ModuleProbeActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        finish()
        overridePendingTransition(0, 0)
    }
}
