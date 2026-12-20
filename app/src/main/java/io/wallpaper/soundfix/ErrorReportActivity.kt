package io.wallpaper.soundfix

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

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
    private lateinit var uploadButton: TextView
    private var hasReport = false
    private var uploading = false
    private var uploaded = false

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
        val reportExtra = intent?.getStringExtra(EXTRA_REPORT)?.takeIf { it.isNotBlank() }
        val summary = intent?.getStringExtra(EXTRA_SUMMARY)?.takeIf { it.isNotBlank() }
            ?: "已捕获到壁纸引擎崩溃"
        summaryView.text = summary
        reportView.text = reportExtra ?: "没有收到崩溃报告内容。"
        hasReport = reportExtra != null
        if (!uploading) {
            uploaded = false
            uploadButton.text = "上传报告"
            uploadButton.isEnabled = hasReport
            uploadButton.alpha = if (hasReport) 1f else 0.5f
        }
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
            text = "已捕获到崩溃，报告已生成，可上传或复制给作者"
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
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(pageBg)
        }
        uploadButton = actionButton("上传报告", color(R.color.white), primary, primary) {
            confirmAndUpload()
        }
        uploadButton.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            leftMargin = dp(4)
            rightMargin = dp(4)
            bottomMargin = dp(8)
        }
        bottomBar.addView(uploadButton)

        val actionRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        actionRow.addView(actionButton("复制报告", primary, primaryLight, primary) { copyReport() })
        actionRow.addView(actionButton("分享", primary, cardBg, primary) { shareReport() })
        actionRow.addView(actionButton("关闭", danger, dangerLight, danger) { finish() })
        bottomBar.addView(actionRow)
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

    // ------------------------------------------------------------ 上传

    private fun confirmAndUpload() {
        if (uploading || uploaded || !hasReport) return
        val report = reportView.text.toString()
        AlertDialog.Builder(this)
            .setTitle("隐私声明")
            .setMessage(PRIVACY_NOTICE)
            .setPositiveButton("同意并上传") { _, _ -> startUpload(report) }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun startUpload(report: String) {
        if (uploading) return
        uploading = true
        uploadButton.isEnabled = false
        uploadButton.alpha = 0.6f
        uploadButton.text = "正在上传…"
        Thread {
            val result = uploadReport(report)
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                uploading = false
                uploadButton.alpha = 1f
                when (result) {
                    is UploadResult.Success -> {
                        uploaded = true
                        uploadButton.text = "已上传"
                        uploadButton.isEnabled = false
                        AlertDialog.Builder(this)
                            .setTitle("上传成功")
                            .setMessage(buildString {
                                append("崩溃报告已上传，感谢反馈。\n\n")
                                append("问题编号: #${result.issueId}\n")
                                append("状态: ${if (result.isNew) "新问题" else "已聚合到已有问题"}\n")
                                if (result.title.isNotBlank()) append("标题: ${result.title}\n")
                                append("指纹: ${result.fingerprint}")
                            })
                            .setNeutralButton("打开漏洞页面") { _, _ ->
                                openIssuePage(result.softwareId, result.issueId)
                            }
                            .setPositiveButton("确定", null)
                            .show()
                    }
                    is UploadResult.Failure -> {
                        uploadButton.text = "上传报告"
                        uploadButton.isEnabled = true
                        AlertDialog.Builder(this)
                            .setTitle("上传失败")
                            .setMessage(result.message)
                            .setPositiveButton("确定", null)
                            .show()
                    }
                }
            }
        }.start()
    }

    private fun uploadReport(report: String): UploadResult {
        val message = if (report.length > MAX_MESSAGE_CHARS) {
            val suffix = "\n...(报告过长，已截断)"
            report.take(MAX_MESSAGE_CHARS - suffix.length) + suffix
        } else {
            report
        }
        val payload = JSONObject().apply {
            put("message", message)
            put("level", "fatal")
            put("platform", "android")
            put("environment", "production")
            put("release", BuildConfig.VERSION_NAME)
        }.toString().toByteArray(Charsets.UTF_8)

        var conn: HttpURLConnection? = null
        try {
            conn = (URL(REPORT_URL).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 10_000
                readTimeout = 20_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("Accept", "application/json")
                setRequestProperty("X-API-Key", API_KEY)
                setFixedLengthStreamingMode(payload.size)
            }
            conn.outputStream.use { it.write(payload) }

            val httpCode = conn.responseCode
            val text = (if (httpCode in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            val json = try {
                JSONObject(text)
            } catch (_: Throwable) {
                null
            }
            if (httpCode in 200..299 && json?.optInt("code", -1) == 0) {
                val data = json.optJSONObject("data")
                return UploadResult.Success(
                    softwareId = data?.optLong("software_id", 0L) ?: 0L,
                    issueId = data?.optLong("issue_id", 0L) ?: 0L,
                    fingerprint = data?.optString("fingerprint", "").orEmpty(),
                    title = data?.optString("title", "").orEmpty(),
                    isNew = data?.optBoolean("is_new", false) ?: false
                )
            }
            return UploadResult.Failure(describeError(httpCode, json))
        } catch (t: Throwable) {
            return UploadResult.Failure(describeNetworkError(t))
        } finally {
            conn?.disconnect()
        }
    }

    private fun openIssuePage(softwareId: Long, issueId: Long) {
        if (issueId <= 0) return
        val software = if (softwareId > 0) softwareId.toString() else SOFTWARE_SLUG
        val url = "https://bugs.nxdyy.cn/software/$software?issue=$issueId"
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: Throwable) {
            Toast.makeText(this, "无法打开浏览器：$url", Toast.LENGTH_LONG).show()
        }
    }

    private fun describeNetworkError(t: Throwable): String = when (t) {
        is java.net.UnknownHostException ->
            "无法解析服务器域名（bugs.nxdyy.cn），请检查手机网络连接；" +
                "若系统开启了“受限网络模式”也会禁止应用联网"
        is java.net.SocketTimeoutException -> "连接服务器超时，请检查网络后重试"
        is java.net.ConnectException -> "无法连接服务器，请检查网络后重试"
        else -> "网络请求失败：${t.message ?: t.javaClass.simpleName}"
    }

    private fun describeError(httpCode: Int, json: JSONObject?): String {
        val serverCode = json?.optInt("code", -1) ?: -1
        val serverMsg = json?.optString("message", "").orEmpty()
        val reason = when {
            httpCode == 401 || serverCode == 1002 -> "上传密钥缺失、无效或已停用"
            httpCode == 403 || serverCode == 1003 -> "上传密钥与目标软件不匹配"
            httpCode == 429 || serverCode == 4001 -> "请求过于频繁，请稍后再试"
            httpCode == 404 || serverCode == 1004 -> "服务器上不存在该软件或已停用"
            serverCode == 1001 -> "报告内容不符合要求" + if (serverMsg.isNotEmpty()) "（$serverMsg）" else ""
            httpCode >= 500 || serverCode == 5000 -> "服务器内部错误，请稍后再试"
            httpCode in 200..299 -> "服务器返回异常"
            else -> if (serverMsg.isNotEmpty()) serverMsg else "未知错误"
        }
        return "$reason（HTTP $httpCode${if (serverCode >= 0) "，code $serverCode" else ""}）"
    }

    private sealed class UploadResult {
        data class Success(
            val softwareId: Long,
            val issueId: Long,
            val fingerprint: String,
            val title: String,
            val isNew: Boolean
        ) : UploadResult()

        data class Failure(val message: String) : UploadResult()
    }

    private fun color(resId: Int): Int = ContextCompat.getColor(this, resId)

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics
        ).toInt()

    companion object {
        const val EXTRA_REPORT = "wep_crash_report"
        const val EXTRA_SUMMARY = "wep_crash_summary"

        private const val SOFTWARE_SLUG = "wallpaperengineplus"
        private const val REPORT_URL =
            "https://bugs.nxdyy.cn/api/public/software/$SOFTWARE_SLUG/reports"
        private const val API_KEY = "bgs_b9f58eef5b0e7eac557fbf0cb0696ed5e249d91b"
        private const val MAX_MESSAGE_CHARS = 10_000

        private const val PRIVACY_NOTICE =
            "上传前请阅读隐私声明：\n\n" +
                "本功能会将崩溃报告通过 HTTPS 发送至作者的服务器（bugs.nxdyy.cn），" +
                "仅用于分析崩溃原因、修复问题和统计问题影响范围。\n\n" +
                "上传内容包括：\n" +
                "• 崩溃摘要与完整堆栈（类名、方法名、文件名与行号）\n" +
                "• 崩溃前的阶段记录\n" +
                "• 应用与模块版本、进程名称\n" +
                "• 设备型号、Android 版本、ABI、系统语言、ROM 构建指纹\n\n" +
                "报告不包含您的账号、联系人、短信、照片、壁纸文件等个人内容。" +
                "服务器会根据崩溃内容计算匿名指纹，用于将相同崩溃聚合到同一个问题。\n\n" +
                "点击“同意并上传”即表示您同意上传以上内容；点击“取消”不会发送任何数据。"
    }
}
