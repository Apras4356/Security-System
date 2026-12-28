package com.securitysystem.v2.ui.webview

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.HttpAuthHandler
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.securitysystem.v2.SecuritySystemApp
import com.securitysystem.v2.data.network.CloudApiClient
import com.securitysystem.v2.data.network.LanApiClient
import com.securitysystem.v2.ui.theme.LocalNordicColors
import com.securitysystem.v2.ui.theme.SecuritySystemTheme

class PortalWebViewActivity : ComponentActivity() {
    private var fileCallback: ValueCallback<Array<Uri>>? = null
    private var webViewRef: WebView? = null
    private var pageTitle by mutableStateOf("Portal")

    private val fileChooserLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val uris = WebChromeClient.FileChooserParams.parseResult(result.resultCode, result.data)
        fileCallback?.onReceiveValue(uris)
        fileCallback = null
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as SecuritySystemApp
        val settings = app.repository.settings.value

        val mode = intent.getStringExtra(EXTRA_MODE) ?: MODE_LOCAL
        val path = intent.getStringExtra(EXTRA_PATH) ?: "/"
        pageTitle = intent.getStringExtra(EXTRA_TITLE) ?: "Security System V2"

        val url = if (mode == MODE_LOCAL && settings.effectiveLocalHost.isNotBlank()) {
            LanApiClient.normalizeBaseUrl(settings.effectiveLocalHost) + path
        } else if (settings.cloudUrl.isNotBlank()) {
            CloudApiClient.normalizeBaseUrl(settings.cloudUrl) + if (path == "/sounds") "/" else path
        } else {
            ""
        }

        // Inject Cloud session cookie when opening the remote portal
        if (mode == MODE_CLOUD && settings.cloudUrl.isNotBlank() && settings.cloudSessionCookie.isNotBlank()) {
            val cm = CookieManager.getInstance()
            cm.setAcceptCookie(true)
            val cookieVal = if (settings.cloudSessionCookie.contains("Path=", ignoreCase = true)) {
                settings.cloudSessionCookie
            } else {
                "${settings.cloudSessionCookie}; Path=/"
            }
            cm.setCookie(CloudApiClient.normalizeBaseUrl(settings.cloudUrl), cookieVal)
            cm.flush()
        }

        setContent {
            SecuritySystemTheme(themeMode = settings.themeMode) {
                val c = LocalNordicColors.current
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(c.bg)
                        .safeDrawingPadding()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(c.surface)
                            .padding(horizontal = 4.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = { finish() }) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = c.ink)
                        }
                        Text(
                            text = pageTitle,
                            color = c.ink,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { webViewRef?.reload() }) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Reload", tint = c.ink)
                        }
                    }
                    HorizontalDivider(color = c.border)

                    if (url.isBlank()) {
                        Text(
                            text = "No Local Brain IP or Cloud URL configured.",
                            color = c.muted,
                            modifier = Modifier.padding(24.dp)
                        )
                    } else {
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = { ctx ->
                                WebView(ctx).apply {
                                    webViewRef = this
                                    this.settings.apply {
                                        javaScriptEnabled = true
                                        domStorageEnabled = true
                                        allowFileAccess = true
                                        useWideViewPort = true
                                        loadWithOverviewMode = true
                                    }
                                    webViewClient = object : WebViewClient() {
                                        private var authAttempts = 0

                                        override fun onReceivedHttpAuthRequest(
                                            view: WebView?,
                                            handler: HttpAuthHandler?,
                                            host: String?,
                                            realm: String?
                                        ) {
                                            if (mode == MODE_LOCAL && authAttempts++ == 0) {
                                                val s = app.repository.settings.value
                                                handler?.proceed(s.localUser, s.localPass)
                                            } else if (mode == MODE_LOCAL) {
                                                handler?.cancel()
                                            } else {
                                                super.onReceivedHttpAuthRequest(view, handler, host, realm)
                                            }
                                        }
                                    }
                                    webChromeClient = object : WebChromeClient() {
                                        override fun onShowFileChooser(
                                            webView: WebView?,
                                            filePathCallback: ValueCallback<Array<Uri>>?,
                                            fileChooserParams: FileChooserParams?
                                        ): Boolean {
                                            fileCallback?.onReceiveValue(null)
                                            fileCallback = filePathCallback
                                            return runCatching {
                                                val i = fileChooserParams?.createIntent()
                                                    ?: Intent(Intent.ACTION_GET_CONTENT).apply {
                                                        type = "audio/*"
                                                        addCategory(Intent.CATEGORY_OPENABLE)
                                                    }
                                                fileChooserLauncher.launch(i)
                                                true
                                            }.getOrElse {
                                                fileCallback = null
                                                false
                                            }
                                        }
                                    }
                                    loadUrl(url)
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        webViewRef?.destroy()
        webViewRef = null
        super.onDestroy()
    }

    companion object {
        const val EXTRA_MODE = "extra_mode"
        const val EXTRA_PATH = "extra_path"
        const val EXTRA_TITLE = "extra_title"
        const val MODE_LOCAL = "local"
        const val MODE_CLOUD = "cloud"

        fun open(
            context: Context,
            mode: String,
            path: String,
            title: String
        ) {
            val intent = Intent(context, PortalWebViewActivity::class.java).apply {
                putExtra(EXTRA_MODE, mode)
                putExtra(EXTRA_PATH, path)
                putExtra(EXTRA_TITLE, title)
            }
            context.startActivity(intent)
        }
    }
}
