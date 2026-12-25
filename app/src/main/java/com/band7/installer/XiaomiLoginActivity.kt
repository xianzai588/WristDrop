package com.band7.installer

import android.annotation.SuppressLint
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.net.http.SslError
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import com.band7.installer.data.HuamiCloudClient

/**
 * Full-screen Xiaomi Account OAuth login Activity.
 * - Uses classic /oauth2/authorize endpoint (avoids blank React SPA shell on some WebViews)
 * - Disables Force Dark / Algorithmic Darkening (fixes HyperOS/MIUI black-on-black page)
 * - Avoids forced hardware layer glitches that render black behind cookie banners
 * - Includes a 1-tap "用浏览器登录" fallback that opens system browser and reads the
 *   redirected `hm.xiaomi.com/watch.do?code=...` URL from clipboard or manual paste.
 */
class XiaomiLoginActivity : ComponentActivity() {
    private var webView: WebView? = null
    private var handled = false
    private var openedExternalBrowser = false
    private var pasteInput: EditText? = null
    private var fallbackPanel: LinearLayout? = null
    private var statusBanner: TextView? = null

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.WHITE)
            fitsSystemWindows = true
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                isForceDarkAllowed = false
            }
        }

        // Top bar
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.WHITE)
            setPadding(dp(4), dp(6), dp(12), dp(6))
        }

        val closeBtn = ImageButton(this).apply {
            setImageResource(android.R.drawable.ic_menu_close_clear_cancel)
            setBackgroundColor(Color.TRANSPARENT)
            setColorFilter(Color.parseColor("#111827"))
            contentDescription = "关闭"
            setPadding(dp(12), dp(12), dp(12), dp(12))
            setOnClickListener { finish() }
        }

        val titleCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        titleCol.addView(TextView(this).apply {
            text = "小米账号授权"
            textSize = 16f
            setTextColor(Color.parseColor("#111827"))
            paint.isFakeBoldText = true
        })
        titleCol.addView(TextView(this).apply {
            text = "本应用不保存密码"
            textSize = 11f
            setTextColor(Color.parseColor("#6B7280"))
        })

        val browserBtn = Button(this).apply {
            text = "浏览器登录"
            textSize = 12f
            isAllCaps = false
            setTextColor(Color.parseColor("#18181B"))
            setBackgroundColor(Color.parseColor("#EEEEF1"))
            setPadding(dp(12), dp(6), dp(12), dp(6))
            setOnClickListener { openInSystemBrowser() }
        }

        topBar.addView(closeBtn)
        topBar.addView(titleCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(4) })
        topBar.addView(browserBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(36)))
        root.addView(topBar, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        val progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 10
        }
        root.addView(progressBar, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(3)))

        // Status/hint banner (visible on errors or when using external browser)
        val banner = TextView(this).apply {
            text = "若页面显示异常或黑屏，请点击右上角「浏览器登录」"
            textSize = 12f
            setTextColor(Color.parseColor("#475569"))
            setBackgroundColor(Color.parseColor("#F1F5F9"))
            setPadding(dp(16), dp(8), dp(16), dp(8))
        }
        statusBanner = banner
        root.addView(banner, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        // Browser fallback paste panel (shown when user clicks "浏览器登录")
        val fallback = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setBackgroundColor(Color.parseColor("#F8FAFC"))
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }
        fallback.addView(TextView(this).apply {
            text = "在浏览器登录并授权后，页面会跳转到 hm.xiaomi.com/watch.do?code=...；请复制浏览器地址栏完整链接，粘贴到下方："
            textSize = 12f
            setTextColor(Color.parseColor("#334155"))
        })
        val input = EditText(this).apply {
            hint = "https://hm.xiaomi.com/watch.do?code=..."
            textSize = 13f
            setSingleLine(true)
        }
        pasteInput = input
        fallback.addView(input, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6) })
        val confirmRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
        }
        val pasteClipBtn = Button(this).apply {
            text = "从剪贴板识别"
            isAllCaps = false
            setOnClickListener { tryHandleClipboard(showToastIfMissing = true) }
        }
        val submitBtn = Button(this).apply {
            text = "确认授权"
            isAllCaps = false
            setOnClickListener {
                val raw = input.text?.toString().orEmpty().trim()
                if (!tryFinishWithUrlOrCode(raw)) {
                    Toast.makeText(this@XiaomiLoginActivity, "未识别到 code 参数，请粘贴完整跳转链接", Toast.LENGTH_SHORT).show()
                }
            }
        }
        confirmRow.addView(pasteClipBtn)
        confirmRow.addView(submitBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(8) })
        fallback.addView(confirmRow, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6) })
        fallbackPanel = fallback
        root.addView(fallback, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        // WebView container
        val container = FrameLayout(this).apply {
            setBackgroundColor(Color.WHITE)
        }

        val wv = WebView(this).apply {
            setBackgroundColor(Color.WHITE)
            // Software layer avoids HyperOS/MIUI WebView black-box compositor glitch
            setLayerType(View.LAYER_TYPE_SOFTWARE, null)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                isForceDarkAllowed = false
            }
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                allowContentAccess = true
                loadsImagesAutomatically = true
                loadWithOverviewMode = true
                useWideViewPort = true
                cacheMode = WebSettings.LOAD_DEFAULT
                javaScriptCanOpenWindowsAutomatically = false
                setSupportMultipleWindows(false)
                mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    isAlgorithmicDarkeningAllowed = false
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    @Suppress("DEPRECATION")
                    forceDark = WebSettings.FORCE_DARK_OFF
                }
            }
            val selfWebView = this
            CookieManager.getInstance().apply {
                setAcceptCookie(true)
                setAcceptThirdPartyCookies(selfWebView, true)
            }
            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                    progressBar.progress = newProgress
                    progressBar.visibility = if (newProgress >= 100) View.GONE else View.VISIBLE
                }

                override fun onConsoleMessage(msg: ConsoleMessage?): Boolean {
                    if (msg?.messageLevel() == ConsoleMessage.MessageLevel.ERROR) {
                        statusBanner?.text = "页面脚本异常（可点右上角「浏览器登录」）：${msg.message().take(60)}"
                    }
                    return true
                }
            }
            webViewClient = object : WebViewClient() {
                private fun maybeFinish(url: String?): Boolean {
                    if (url.isNullOrBlank() || handled) return false
                    return tryFinishWithUrlOrCode(url)
                }

                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?
                ): Boolean {
                    val url = request?.url?.toString() ?: return false
                    if (maybeFinish(url)) return true
                    // Block custom schemes like miaccount:// from crashing WebView
                    return !(url.startsWith("http://") || url.startsWith("https://"))
                }

                override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                    maybeFinish(url)
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    maybeFinish(url)
                }

                override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                    if (request?.isForMainFrame == true && !handled) {
                        statusBanner?.text = "加载失败（${error?.description}），请点右上角「浏览器登录」"
                    }
                }

                override fun onReceivedHttpError(view: WebView?, request: WebResourceRequest?, errorResponse: WebResourceResponse?) {
                    if (request?.isForMainFrame == true && !handled && (errorResponse?.statusCode ?: 0) >= 400) {
                        statusBanner?.text = "HTTP ${errorResponse?.statusCode}，请点右上角「浏览器登录」"
                    }
                }

                override fun onReceivedSslError(view: WebView?, handler: SslErrorHandler?, error: SslError?) {
                    handler?.cancel()
                    if (!handled) {
                        statusBanner?.text = "SSL 校验失败，请检查系统时间或使用「浏览器登录」"
                    }
                }
            }
        }
        webView = wv

        container.addView(wv, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        root.addView(container, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)

        wv.loadUrl(HuamiCloudClient.XIAOMI_OAUTH_URL)
    }

    override fun onResume() {
        super.onResume()
        if (openedExternalBrowser && !handled) {
            tryHandleClipboard(showToastIfMissing = false)
        }
    }

    private fun openInSystemBrowser() {
        openedExternalBrowser = true
        fallbackPanel?.visibility = View.VISIBLE
        statusBanner?.text = "已打开系统浏览器，登录后请复制跳转链接回到此处"
        runCatching {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(HuamiCloudClient.XIAOMI_OAUTH_URL)))
        }.onFailure {
            Toast.makeText(this, "无法打开系统浏览器", Toast.LENGTH_SHORT).show()
        }
    }

    private fun tryHandleClipboard(showToastIfMissing: Boolean) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val text = cm?.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty().trim()
        if (text.contains(HuamiCloudClient.OAUTH_REDIRECT_PREFIX)) {
            pasteInput?.setText(text)
            if (tryFinishWithUrlOrCode(text)) return
        }
        if (showToastIfMissing) {
            Toast.makeText(this, "剪贴板中未检测到 hm.xiaomi.com/watch.do?code= 链接", Toast.LENGTH_SHORT).show()
        }
    }

    private fun tryFinishWithUrlOrCode(raw: String): Boolean {
        val code = HuamiCloudClient.extractOAuthCode(raw)
            ?: return false
        handled = true
        setResult(RESULT_OK, Intent().putExtra(EXTRA_OAUTH_CODE, code))
        finish()
        return true
    }

    override fun onDestroy() {
        webView?.apply {
            stopLoading()
            destroy()
        }
        webView = null
        super.onDestroy()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        const val EXTRA_OAUTH_CODE = "oauth_code"
    }
}
