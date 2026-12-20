package io.wallpaper.soundfix

import android.media.MediaDataSource
import android.media.MediaPlayer
import android.util.Log
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * 场景壁纸 Sound 对象的 Java 播放桥。
 * 由 native 层（soundfix.cpp 虚表替换）通过 JNI 调用。
 * 所有方法都在渲染线程上串行调用，无需复杂同步。
 */
object SoundBridge {

    /** 用户音量系数 (0~1)，由 HookEntry 从 SharedPreferences 同步。 */
    @Volatile
    var volumeFactor = 1f

    private const val TAG = "WESoundFix"

    private val players = ConcurrentHashMap<Long, MediaPlayer>()
    /** 引擎（场景逻辑）主动 Pause 的声音，resumeAll 不得触碰。 */
    private val pausedIds = ConcurrentHashMap<Long, Boolean>()
    /** 壁纸整体暂停（pauseAll）暂停的声音，仅由 resumeAll 恢复。 */
    private val globalPausedIds: MutableSet<Long> = ConcurrentHashMap.newKeySet()
    private val nextId = AtomicLong(1)

    /** 判断 MediaPlayer 是否由本桥创建（供 HookEntry 的 setVolume hook 排除，避免误拦截）。 */
    fun isBridgePlayer(mp: MediaPlayer?): Boolean =
        mp != null && players.containsValue(mp)

    /** native: CreateSound。用内存数据源创建 MediaPlayer，返回 0 表示失败。 */
    fun createSound(data: ByteArray): Long = try {
        val mp = MediaPlayer()
        // 显式指定媒体用途，避免个别 ROM 默认走通话/通知通道导致无声
        mp.setAudioAttributes(
            android.media.AudioAttributes.Builder()
                .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC)
                .build())
        mp.setDataSource(object : MediaDataSource() {
            override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
                if (position >= data.size) return -1
                val n = minOf(size.toLong(), data.size - position).toInt()
                System.arraycopy(data, position.toInt(), buffer, offset, n)
                return n
            }
            override fun getSize(): Long = data.size.toLong()
            override fun close() {}
        })
        mp.isLooping = true
        mp.prepare()
        val id = nextId.getAndIncrement()
        players[id] = mp
        Log.i(TAG, "sound created: id=$id format=${sniffFormat(data)} " +
            "size=${data.size} duration=${mp.duration}ms")
        id
    } catch (t: Throwable) {
        // 记录格式与大小，便于区分“壁纸本身没有音频 / 编解码不支持”
        Log.e(TAG, "createSound failed: format=${sniffFormat(data)} size=${data.size}", t)
        0L
    }

    /** 识别常见音频容器，仅用于日志诊断。 */
    private fun sniffFormat(data: ByteArray): String {
        fun at(i: Int) = if (i < data.size) data[i].toInt() and 0xFF else -1
        return when {
            at(0) == 0x49 && at(1) == 0x44 && at(2) == 0x33 -> "mp3(ID3)"
            at(0) == 0xFF && (at(1) and 0xE0) == 0xE0 -> "mp3"
            at(0) == 0x4F && at(1) == 0x67 && at(2) == 0x67 && at(3) == 0x53 -> {
                if (at(28) == 0x4F && at(29) == 0x70 && at(30) == 0x75 && at(31) == 0x73) {
                    "ogg/opus"
                } else {
                    "ogg"
                }
            }
            at(0) == 0x66 && at(1) == 0x4C && at(2) == 0x61 && at(3) == 0x43 -> "flac"
            at(0) == 0x52 && at(1) == 0x49 && at(2) == 0x46 && at(3) == 0x46 -> "wav"
            at(4) == 0x66 && at(5) == 0x74 && at(6) == 0x79 && at(7) == 0x70 -> "m4a/aac"
            else -> "unknown"
        }
    }

    /** native: Play。清除两类暂停标记。 */
    fun play(id: Long) {
        try {
            pausedIds.remove(id)
            globalPausedIds.remove(id)
            players[id]?.takeIf { !it.isPlaying }?.start()
        } catch (t: Throwable) {
            Log.w(TAG, "play failed: id=$id", t)
        }
    }

    /** native: Pause。 */
    fun pause(id: Long) {
        try {
            players[id]?.takeIf { it.isPlaying }?.let {
                it.pause()
                pausedIds[id] = true
            }
        } catch (t: Throwable) {
            Log.w(TAG, "pause failed: id=$id", t)
        }
    }

    /** native: Stop。用 pause+seekTo(0) 实现，规避 MediaPlayer stop 后需重新 prepare 的状态机。 */
    fun stop(id: Long) {
        try {
            pausedIds.remove(id)
            globalPausedIds.remove(id)
            players[id]?.let {
                if (it.isPlaying) it.pause()
                it.seekTo(0)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "stop failed: id=$id", t)
        }
    }

    /** native: SetVolume。vol 为引擎计算的最终音量 (sound² × global)，再乘用户系数。 */
    fun setVolume(id: Long, vol: Float) {
        try {
            val v = vol.coerceIn(0f, 1f) * volumeFactor
            players[id]?.setVolume(v, v)
        } catch (t: Throwable) {
            Log.w(TAG, "setVolume failed: id=$id", t)
        }
    }

    /** native: GetDuration，返回秒。 */
    fun getDuration(id: Long): Double =
        try {
            players[id]?.let { it.duration / 1000.0 } ?: 0.0
        } catch (_: Throwable) {
            0.0
        }

    /** native: IsPlaying。 */
    fun isPlaying(id: Long): Boolean =
        try {
            players[id]?.isPlaying == true
        } catch (_: Throwable) {
            false
        }

    /** native: IsPaused。 */
    fun isPaused(id: Long): Boolean =
        try {
            pausedIds[id] == true
        } catch (_: Throwable) {
            false
        }

    /** native: IsStopped。 */
    fun isStopped(id: Long): Boolean =
        try {
            players[id]?.let { !it.isPlaying && !pausedIds.contains(id) } ?: true
        } catch (_: Throwable) {
            true
        }

    /** native: DestroySound。 */
    fun destroy(id: Long) {
        players.remove(id)?.let {
            pausedIds.remove(id)
            globalPausedIds.remove(id)
            try {
                it.release()
            } catch (_: Throwable) {
            }
        }
    }

    /**
     * 切换壁纸（例如场景壁纸 → 网页壁纸）时停止所有场景声音。
     * 只暂停并回到开头，不销毁 MediaPlayer，避免 native 层仍持有 id 时出现野指针。
     */
    fun stopAll() {
        pausedIds.clear()
        globalPausedIds.clear()
        for ((_, mp) in players) {
            try {
                if (mp.isPlaying) mp.pause()
                mp.seekTo(0)
            } catch (_: Throwable) {
            }
        }
    }

    /**
     * 壁纸整体暂停（离开桌面/省电）：暂停所有播放中的声音。
     * 标记记入 globalPausedIds（与引擎主动 Pause 的 pausedIds 互不干扰），
     * 恢复时只重启这些声音，不触碰引擎自己暂停的声音。
     */
    fun pauseAll() {
        for ((id, mp) in players) {
            try {
                if (mp.isPlaying) {
                    mp.pause()
                    globalPausedIds.add(id)
                }
            } catch (_: Throwable) {
            }
        }
    }

    /** 壁纸整体恢复（回到桌面）：仅恢复被 pauseAll 暂停的声音。幂等。 */
    fun resumeAll() {
        if (globalPausedIds.isEmpty()) return
        for (id in globalPausedIds.toList()) {
            try {
                players[id]?.start()
            } catch (_: Throwable) {
            }
        }
        globalPausedIds.clear()
    }
}
