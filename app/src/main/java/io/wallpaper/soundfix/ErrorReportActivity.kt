package io.wallpaper.soundfix

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/**
 * 崩溃报告界面。
 *
 * 由目标应用进程中的 CrashReporter 在捕获到崩溃后通过显式 Intent 拉起。
 * 运行在模块自身的独立进程（AndroidManifest 中 android:process=":crashreport"），
 * 因此即使壁纸引擎主界面还没加载、或壁纸引擎进程随后退出，本界面仍能正常显示。
 */
class ErrorReportActivity : AppCompatActivity() {

    private val medium = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    private lateinit var header: LinearLayout
    private lateinit var bottomBar: LinearLayout
    private lateinit var summaryView: TextView
    private lateinit var reportView: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView)
            .isAppearanceLightStatusBars = false

        setContentView(buildUi())

        ViewCompat.setOnApplyWindowInsetsListener(window.decorView) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            header.setPadding(dp(24), bars.top + dp(18), dp(24), dp(16))
            bottomBar.setPadding(dp(12), dp(10), dp(12), bars.bottom + dp(12))
            insets
        }

        render(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        render(intent)
    }

    private fun render(intent: Intent?) {
        val report = intent?.getStringExtra(EXTRA_REPORT)?.takeIf { it.isNotBlank() }
            ?: "没有收到崩溃报告内容。"
        val summary = intent?.getStringExtra(EXTRA_SUMMARY)?.takeIf { it.isNotBlank() }
            ?: "已捕获到壁纸引擎崩溃"
        summaryView.text = summary
        reportView.text = report
    }

    // ------------------------------------------------------------ 界面

    private fun buildUi(): LinearLayout {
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
        val danger = color(R.color.nx_danger)
        val dangerLight = color(R.color.nx_danger_light)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(pageBg)
        }

        header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(topBar)
                cornerRadii = floatArrayOf(
                    0f, 0f, 0f, 0f,
                    dp(8).toFloat(), dp(8).toFloat(),
                    dp(8).toFloat(), dp(8).toFloat()
                )
            }
        }
        header.addView(TextView(this).apply {
            text = "壁纸引擎崩溃报告"
            textSize = 20f
            typeface = medium
            setTextColor(onTopBar)
        })
        header.addView(TextView(this).apply {
            text = "已捕获到崩溃，报告已生成，可复制或分享给作者"
            textSize = 12f
            setTextColor(onTopBarSecondary)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(4) }
        })
        root.addView(header)

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }

        val summaryCard = newCard(cardBg, border)
        summaryCard.addView(cardTitle("崩溃摘要", primary, textPrimary))
        summaryView = TextView(this).apply {
            textSize = 14f
            setTextColor(textPrimary)
            setLineSpacing(0f, 1.4f)
        }
        summaryCard.addView(summaryView)
        column.addView(summaryCard)

        val reportCard = newCard(cardBg, border)
        reportCard.addView(cardTitle("完整报告", primary, textPrimary))
        reportView = TextView(this).apply {
            textSize = 11f
            typeface = Typeface.MONOSPACE
            setTextColor(textSecondary)
            setLineSpacing(0f, 1.25f)
            setTextIsSelectable(true)
        }
        reportCard.addView(reportView)
        column.addView(reportCard)

        scroll.addView(column)
        root.addView(scroll)

        bottomBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(pageBg)
        }
        bottomBar.addView(actionButton("复制报告", primary, primaryLight, primary) { copyReport() })
        bottomBar.addView(actionButton("分享", primary, cardBg, primary) { shareReport() })
        bottomBar.addView(actionButton("关闭", danger, dangerLight, danger) { finish() })
        root.addView(bottomBar)

        return root
    }

    private fun newCard(bg: Int, border: Int): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(14), dp(14), dp(14), dp(14))
        background = GradientDrawable().apply {
            cornerRadius = dp(8).toFloat()
            setColor(bg)
            setStroke(dp(1), border)
        }
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(12) }
    }

    private fun cardTitle(title: String, primary: Int, textColor: Int): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) }
        }
        row.addView(View(this).apply {
            background = GradientDrawable().apply {
                cornerRadius = dp(2).toFloat()
                setColor(primary)
            }
            layoutParams = LinearLayout.LayoutParams(dp(3), dp(14)).apply { rightMargin = dp(8) }
        })
        row.addView(TextView(this).apply {
            text = title
            textSize = 15f
            typeface = medium
            setTextColor(textColor)
        })
        return row
    }

    private fun actionButton(
        text: String,
        textColor: Int,
        bg: Int,
        stroke: Int,
        onClick: () -> Unit
    ): TextView = TextView(this).apply {
        this.text = text
        textSize = 14f
        typeface = medium
        gravity = Gravity.CENTER
        setTextColor(textColor)
        setPadding(dp(8), dp(10), dp(8), dp(10))
        background = GradientDrawable().apply {
            cornerRadius = dp(6).toFloat()
            setColor(bg)
            setStroke(dp(1), stroke)
        }
        isClickable = true
        isFocusable = true
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            .apply { leftMargin = dp(4); rightMargin = dp(4) }
    }

    // ------------------------------------------------------------ 操作

    private fun copyReport() {
        try {
            val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("crash_report", reportView.text.toString()))
            Toast.makeText(this, "报告已复制", Toast.LENGTH_SHORT).show()
        } catch (_: Throwable) {
        }
    }

    private fun shareReport() {
        try {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, "Wallpaper Engine Plus 崩溃报告")
                putExtra(Intent.EXTRA_TEXT, reportView.text.toString())
            }
            startActivity(Intent.createChooser(intent, "分享崩溃报告"))
        } catch (_: Throwable) {
        }
    }

    private fun color(resId: Int): Int = ContextCompat.getColor(this, resId)

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics
        ).toInt()

    companion object {
        const val EXTRA_REPORT = "wep_crash_report"
        const val EXTRA_SUMMARY = "wep_crash_summary"
    }
}
