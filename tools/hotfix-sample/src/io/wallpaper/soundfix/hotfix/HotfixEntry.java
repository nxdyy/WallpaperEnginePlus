package io.wallpaper.soundfix.hotfix;

import android.util.Log;

/**
 * 热更新示例入口。
 *
 * 正式补丁只需把本文件替换为修复逻辑：在 install() 里通过 context.hook()
 * 安装 hook。补丁类名固定为 io.wallpaper.soundfix.hotfix.HotfixEntry，
 * 且不能与模块 APK 中的任何类重名。
 */
public final class HotfixEntry implements HotfixPatch {

    @Override
    public void install(HotfixContext context) {
        context.log("sample hotfix installed, module=" + context.getModuleVersionCode()
            + ", patch=" + context.getPatchId());
        Log.i("WEPHotfix", "sample hotfix loaded");
    }
}
