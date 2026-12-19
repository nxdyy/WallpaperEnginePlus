package io.wallpaper.soundfix

import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.method.LinkMovementMethod
import android.text.util.Linkify
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/**
 * 模块首页：
 * 深色顶栏（名称 / 版本 / 激活状态）+ 浅灰画布上的信息卡片。
 * 视觉规范：1px 细边框、8dp 圆角、单一雾蓝强调色、留白分层，不使用重阴影。
 */
class MainActivity : AppCompatActivity() {

    private val medium = Typeface.create("sans-serif-medium", Typeface.NORMAL)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val p = Palette()
        // targetSdk 35+ 强制 edge-to-edge：状态栏颜色会被忽略，
        // 改为把系统栏内边距加到顶栏/内容上，并让状态栏图标保持浅色
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView)
            .isAppearanceLightStatusBars = false

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        val header = buildHeader(p, isModuleActivated())
        root.addView(header)

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(24))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        // 顶部优先展示：免费声明 → 作者 → 场景音频，其余按使用方法/功能/原理排列
        content.addView(buildFreeNotice(p))
        content.addView(buildAuthorCard(p))
        content.addView(buildSceneAudioCard(p))
        content.addView(buildStepsCard(p))
        content.addView(buildFeatureCard(p))
        content.addView(buildPrincipleCard(p))

        // 顶栏固定，只有内容区滚动
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            setBackgroundColor(p.pageBg)
            addView(content)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        root.addView(scroll)

        setContentView(root)

        // 顶栏背景延伸到状态栏，导航栏高度补到内容底部
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            header.setPadding(dp(24), bars.top + dp(20), dp(24), dp(20))
            scroll.setPadding(0, 0, 0, bars.bottom)
            insets
        }

        // 页面进入：淡入 + 上移 14dp，250ms ease-out
        content.alpha = 0f
        content.translationY = dp(14).toFloat()
        content.animate()
            .alpha(1f)
            .translationY(0f)
            .setDuration(250L)
            .setInterpolator(DecelerateInterpolator())
            .start()
    }

    // ------------------------------------------------------------ 顶栏

    private fun buildHeader(p: Palette, activated: Boolean): LinearLayout {
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(20), dp(24), dp(20))
            background = GradientDrawable().apply {
                setColor(p.topBar)
                // 底边 8dp 圆角，与下方画布形成层次
                cornerRadii = floatArrayOf(
                    0f, 0f, 0f, 0f,
                    dp(8).toFloat(), dp(8).toFloat(),
                    dp(8).toFloat(), dp(8).toFloat()
                )
            }
        }

        header.addView(TextView(this).apply {
            text = getString(R.string.app_name)
            textSize = 22f
            typeface = medium
            setTextColor(p.onTopBar)
        })

        header.addView(TextView(this).apply {
            text = "v${BuildConfig.VERSION_NAME} · ${BuildConfig.VERSION_CODE}"
            textSize = 12f
            setTextColor(p.onTopBarSecondary)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(4) }
        })

        header.addView(TextView(this).apply {
            // 状态用胶囊底色区分，去掉字符串里的 ✓/✗ 符号，避免与彩色胶囊重复表达
            text = getString(
                if (activated) R.string.status_activated else R.string.status_not_activated)
                .trim().trimStart('✓', '✗', '√', '×').trim()
            textSize = 12f
            typeface = medium
            setTextColor(if (activated) p.success else p.danger)
            setPadding(dp(10), dp(4), dp(10), dp(4))
            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(if (activated) p.successLight else p.dangerLight)
                setStroke(dp(1), if (activated) p.success else p.danger)
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(12) }
        })

        return header
    }

    // ------------------------------------------------------------ 卡片

    private fun buildStepsCard(p: Palette): LinearLayout {
        val card = newCard(p)
        addCardTitle(card, p, sectionTitle(R.string.instr_header))
        val steps = intArrayOf(
            R.string.instr_step1,
            R.string.instr_step2,
            R.string.instr_step3,
            R.string.instr_step4,
            R.string.instr_step5
        )
        steps.forEachIndexed { index, resId ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { if (index > 0) topMargin = dp(12) }
            }
            row.addView(TextView(this).apply {
                text = (index + 1).toString()
                textSize = 11f
                typeface = medium
                gravity = Gravity.CENTER
                setTextColor(p.primary)
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(p.primaryLight)
                }
                layoutParams = LinearLayout.LayoutParams(dp(20), dp(20))
            })
            row.addView(TextView(this).apply {
                text = getString(resId)
                textSize = 14f
                setTextColor(p.textPrimary)
                setLineSpacing(0f, 1.4f)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    .apply { leftMargin = dp(10) }
            })
            card.addView(row)
        }
        return card
    }

    private fun buildFeatureCard(p: Palette): LinearLayout {
        val card = newCard(p)
        addCardTitle(card, p, sectionTitle(R.string.instr_scope_header))
        val items = intArrayOf(
            R.string.instr_scope_web_import,
            R.string.instr_scope_web_size,
            R.string.instr_scope_web_props,
            R.string.instr_scope_video,
            R.string.instr_scope_scene_video,
            R.string.instr_scope_scene_sound
        )
        addBodyLines(card, p, items, p.textSecondary, 14f)
        return card
    }

    private fun buildPrincipleCard(p: Palette): LinearLayout {
        val card = newCard(p)
        addCardTitle(card, p, sectionTitle(R.string.instr_principle_header))
        val items = intArrayOf(
            R.string.instr_principle_web,
            R.string.instr_principle_video,
            R.string.instr_principle_scene
        )
        addBodyLines(card, p, items, p.textSecondary, 13f)
        return card
    }

    private fun buildSceneAudioCard(p: Palette): LinearLayout {
        val card = newCard(p)

        card.addView(TextView(this).apply {
            text = getString(R.string.scene_export_notice)
            textSize = 13f
            setTextColor(p.textSecondary)
            setLineSpacing(0f, 1.4f)
        })

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10) }
        }
        row.addView(TextView(this).apply {
            text = getString(R.string.pkg2mpkg_url)
            textSize = 13f
            setTextColor(p.primary)
            Linkify.addLinks(this, Linkify.WEB_URLS)
            movementMethod = LinkMovementMethod.getInstance()
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        row.addView(TextView(this).apply {
            text = getString(R.string.copy)
            textSize = 13f
            typeface = medium
            gravity = Gravity.CENTER
            setTextColor(p.primary)
            setPadding(dp(12), dp(5), dp(12), dp(5))
            background = GradientDrawable().apply {
                cornerRadius = dp(4).toFloat()
                setColor(p.cardBg)
                setStroke(dp(1), p.primary)
            }
            isClickable = true
            isFocusable = true
            contentDescription = getString(R.string.copy)
            setOnClickListener {
                val clip = android.content.ClipData.newPlainText(
                    "url", getString(R.string.pkg2mpkg_url))
                (getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager)
                    .setPrimaryClip(clip)
                text = getString(R.string.copied)
                postDelayed({ text = getString(R.string.copy) }, 1500L)
            }
        })
        card.addView(row)
        return card
    }

    private fun buildAuthorCard(p: Palette): LinearLayout {
        val card = newCard(p)
        addCardTitle(card, p, getString(R.string.author_info, "nxdyy"))
        val links = arrayOf(
            "https://github.com/nxdyy/WallpaperEnginePlus",
            getString(R.string.author_website, "https://www.nxdyy.cn"),
            getString(R.string.author_bilibili, "https://space.bilibili.com/660595349")
        )
        links.forEachIndexed { index, text ->
            card.addView(TextView(this).apply {
                this.text = text
                textSize = 13f
                setTextColor(p.primary)
                Linkify.addLinks(this, Linkify.WEB_URLS)
                movementMethod = LinkMovementMethod.getInstance()
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { if (index > 0) topMargin = dp(8) }
            })
        }
        return card
    }

    private fun buildFreeNotice(p: Palette): LinearLayout {
        val banner = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = GradientDrawable().apply {
                cornerRadius = dp(6).toFloat()
                setColor(p.dangerLight)
                setStroke(dp(1), p.danger)
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        }
        banner.addView(View(this).apply {
            setBackgroundColor(p.danger)
            layoutParams = LinearLayout.LayoutParams(dp(3), ViewGroup.LayoutParams.MATCH_PARENT)
        })
        banner.addView(TextView(this).apply {
            text = getString(R.string.free_notice)
            textSize = 13f
            setTextColor(p.danger)
            setLineSpacing(0f, 1.4f)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                .apply { leftMargin = dp(10) }
        })
        return banner
    }

    // ------------------------------------------------------------ 通用组件

    private fun newCard(p: Palette): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(16), dp(16), dp(16))
        background = GradientDrawable().apply {
            cornerRadius = dp(8).toFloat()
            setColor(p.cardBg)
            setStroke(dp(1), p.border)
        }
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(12) }
    }

    /** 卡片标题：3dp 主色竖条 + 15sp 标题。 */
    private fun addCardTitle(card: LinearLayout, p: Palette, title: String) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(12) }
        }
        row.addView(View(this).apply {
            background = GradientDrawable().apply {
                cornerRadius = dp(2).toFloat()
                setColor(p.primary)
            }
            layoutParams = LinearLayout.LayoutParams(dp(3), dp(14)).apply { rightMargin = dp(8) }
        })
        row.addView(TextView(this).apply {
            text = title
            textSize = 15f
            typeface = medium
            setTextColor(p.textPrimary)
        })
        card.addView(row)
    }

    private fun addBodyLines(
        card: LinearLayout,
        p: Palette,
        items: IntArray,
        color: Int,
        size: Float
    ) {
        items.forEachIndexed { index, resId ->
            card.addView(TextView(this).apply {
                // 卡片内每行独立成段，去掉字符串里用于纯文本排版的“• ”前缀
                text = getString(resId).trim().removePrefix("•").trim()
                textSize = size
                setTextColor(color)
                setLineSpacing(0f, 1.45f)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { if (index > 0) topMargin = dp(6) }
            })
        }
    }

    /** 去掉字符串末尾的冒号，作为卡片标题。 */
    private fun sectionTitle(resId: Int): String =
        getString(resId).trim().trimEnd('：', ':').trim()

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics
        ).toInt()

    // ------------------------------------------------------------ 状态

    /**
     * 激活状态检测：StatusProvider 在 HookEntry 于目标应用进程中运行时
     * （即 LSPosed 已启用并加载模块）写入激活时间戳标记。
     * 标记在 TTL 内视为已激活；模块被停用后不再上报，标记过期显示未激活。
     */
    private fun isModuleActivated(): Boolean = try {
        val ts = java.io.File(filesDir, "activated_at").readText().trim().toLongOrNull()
            ?: return false
        System.currentTimeMillis() - ts <= ACTIVATION_TTL_MS
    } catch (_: Throwable) {
        false
    }

    private inner class Palette {
        val pageBg = color(R.color.nx_page_bg)
        val cardBg = color(R.color.nx_card_bg)
        val border = color(R.color.nx_border)
        val textPrimary = color(R.color.nx_text_primary)
        val textSecondary = color(R.color.nx_text_secondary)
        val primary = color(R.color.nx_primary)
        val primaryLight = color(R.color.nx_primary_light)
        val topBar = color(R.color.nx_topbar)
        val onTopBar = color(R.color.nx_on_topbar)
        val onTopBarSecondary = color(R.color.nx_on_topbar_secondary)
        val success = color(R.color.nx_success)
        val successLight = color(R.color.nx_success_light)
        val danger = color(R.color.nx_danger)
        val dangerLight = color(R.color.nx_danger_light)

        private fun color(resId: Int): Int = ContextCompat.getColor(this@MainActivity, resId)
    }

    companion object {
        /** 激活标记有效期：目标应用 3 天未刷新则视为未激活。 */
        private const val ACTIVATION_TTL_MS = 3 * 24 * 60 * 60 * 1000L
    }
}
