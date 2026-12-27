package com.example.streamforge.ui.screens

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Message
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.URLUtil
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPasteGo
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.streamforge.net.AdBlockInterceptor
import com.example.streamforge.net.SourceDetector
import com.example.streamforge.ui.CustomSiteBrowserState
import org.json.JSONObject
import java.io.ByteArrayInputStream

/**
 * Shared Brave-style ad, popup, click-hijack overlay, and push-spam blocker script
 * injected on third-party downloader websites and any non-YouTube page.
 */
internal fun buildBraveShieldsJs(): String {
    val css = """
        ins.adsbygoogle,
        iframe[src*="doubleclick"],
        iframe[src*="googlesyndication"],
        iframe[src*="adservice"],
        iframe[src*="adserver"],
        iframe[src*="exoclick"],
        iframe[src*="popads"],
        iframe[src*="popcash"],
        iframe[src*="propeller"],
        iframe[src*="adsterra"],
        iframe[src*="monetag"],
        iframe[src*="juicyads"],
        iframe[src*="mgid"],
        iframe[src*="taboola"],
        iframe[src*="outbrain"],
        [id^="google_ads_"],
        [id*="div-gpt-ad"],
        [id*="ad-container"],
        [id*="ad_container"],
        [id*="popunder"],
        [class*="adsbygoogle"],
        [class*="ad-banner"],
        [class*="ad-container"],
        [class*="ads-container"],
        [class*="adsbox"],
        [class*="popunder"],
        [class*="floating-ad"],
        [class*="sticky-ad"],
        [data-ad],
        [data-ad-slot],
        [data-ad-client],
        [data-ad-zone],
        [data-banner-id] {
          display: none !important;
          visibility: hidden !important;
          height: 0 !important;
          max-height: 0 !important;
          overflow: hidden !important;
          pointer-events: none !important;
        }
    """.trimIndent()
    val quotedCss = JSONObject.quote(css)
    return """
    (function() {
      if (window.__sfBraveShieldsInstalled) return;
      window.__sfBraveShieldsInstalled = true;

      try {
        const sid = 'sf-brave-shields-style';
        if (!document.getElementById(sid)) {
          const st = document.createElement('style');
          st.id = sid;
          st.textContent = $quotedCss;
          (document.head || document.documentElement).appendChild(st);
        }
      } catch (_) {}

      const reportBlock = () => {
        try {
          if (window.ShieldsBridge && window.ShieldsBridge.onShieldBlocked) {
            window.ShieldsBridge.onShieldBlocked();
          }
        } catch (_) {}
      };

      // Kill popup/popunder windows like Brave Shields
      try {
        window.open = function() {
          reportBlock();
          return null;
        };
      } catch (_) {}

      // Kill notification push-spam prompts
      try {
        if (window.Notification) {
          window.Notification.requestPermission = function() {
            reportBlock();
            return Promise.resolve('denied');
          };
        }
      } catch (_) {}

      // Block known ad/tracker popup clicks & target=_blank spam redirects
      const badHostParts = [
        'doubleclick', 'googlesyndication', 'popads', 'popcash', 'propeller',
        'adsterra', 'monetag', 'exoclick', 'juicyads', 'clickadu', 'hilltopads',
        'admaven', 'ad-maven', 'highrevenue', 'highperformanceformat',
        'effectivegate', 'topcreativeformat', 'profitablegate', 'profitabledisplay',
        'alwingulla', 'onclck', 'onclick', 'adf.ly', 'shorte.st', 'ouo.io',
        'linkvertise', 'mgid.com', 'taboola.com', 'outbrain.com', 'revcontent.com',
        'pushame', 'pushwhy', 'notifpush', 'onesignal', 'izooto'
      ];
      const isBadUrl = (u) => {
        if (!u) return false;
        const low = String(u).toLowerCase();
        return badHostParts.some((h) => low.indexOf(h) !== -1);
      };

      document.addEventListener('click', function(ev) {
        try {
          const a = ev.target && ev.target.closest ? ev.target.closest('a[href]') : null;
          if (!a) return;
          const href = a.getAttribute('href') || '';
          const target = (a.getAttribute('target') || '').toLowerCase();
          if (isBadUrl(href)) {
            ev.preventDefault();
            ev.stopImmediatePropagation();
            reportBlock();
            return false;
          }
          if (target === '_blank' && href && !href.startsWith('#')) {
            try {
              const parsed = new URL(href, location.href);
              if (parsed.hostname && parsed.hostname !== location.hostname && isBadUrl(parsed.href)) {
                ev.preventDefault();
                ev.stopImmediatePropagation();
                reportBlock();
                return false;
              }
            } catch (_) {}
          }
        } catch (_) {}
      }, true);

      // Remove invisible full-screen transparent click-hijack overlays (common on downloader sites)
      const sweepOverlays = () => {
        try {
          const vw = window.innerWidth || 360;
          const vh = window.innerHeight || 640;
          const nodes = document.querySelectorAll('div, a, section, aside, ins, iframe');
          for (let i = 0; i < nodes.length && i < 250; i++) {
            const el = nodes[i];
            if (!el || !el.style) continue;
            const cs = getComputedStyle(el);
            if (!cs) continue;
            const pos = cs.position;
            const z = parseInt(cs.zIndex, 10) || 0;
            if ((pos === 'fixed' || pos === 'absolute') && z >= 999) {
              const r = el.getBoundingClientRect ? el.getBoundingClientRect() : null;
              if (!r) continue;
              const coversScreen = r.width >= vw * 0.65 && r.height >= vh * 0.5;
              const op = parseFloat(cs.opacity);
              const bg = cs.backgroundColor || '';
              const isTransparent = op < 0.08 || bg === 'transparent' || bg === 'rgba(0, 0, 0, 0)';
              const hasText = (el.innerText || '').trim().length > 0;
              if (coversScreen && isTransparent && !hasText) {
                el.style.setProperty('display', 'none', 'important');
                el.style.setProperty('pointer-events', 'none', 'important');
                el.remove();
                reportBlock();
              }
            }
          }
        } catch (_) {}
      };
      setTimeout(sweepOverlays, 500);
      setTimeout(sweepOverlays, 1500);
      setInterval(sweepOverlays, 2500);
    })();
    """.trimIndent()
}

private fun buildAutoFillJs(mediaUrl: String, clickSubmit: Boolean): String {
    val quotedUrl = JSONObject.quote(mediaUrl)
    val shouldSubmit = if (clickSubmit) "true" else "false"
    return """
    (function() {
      const target = $quotedUrl;
      const trySubmit = $shouldSubmit;
      const selectors = [
        '#sf_url',
        'input[type="url"]',
        'input[type="search"]',
        'input[placeholder*="paste" i]',
        'input[placeholder*="video" i]',
        'input[placeholder*="link" i]',
        'input[placeholder*="url" i]',
        'input[placeholder*="youtube" i]',
        'input[name*="url" i]',
        'input[id*="url" i]',
        'input[type="text"]'
      ];
      let input = null;
      for (const sel of selectors) {
        const cand = document.querySelector(sel);
        if (cand && cand.offsetParent !== null && !cand.disabled && !cand.readOnly) {
          input = cand;
          break;
        }
      }
      if (!input) return 'no_input';
      const setter = Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value')?.set;
      if (setter) {
        setter.call(input, target);
      } else {
        input.value = target;
      }
      input.dispatchEvent(new Event('input', { bubbles: true }));
      input.dispatchEvent(new Event('change', { bubbles: true }));
      if (trySubmit && !window.__sfAutoSubmittedForUrl) {
        window.__sfAutoSubmittedForUrl = target;
        setTimeout(() => {
          const btnWords = ['get download', 'download', 'start', 'fetch', 'convert', 'extract', 'go', 'search'];
          const btns = Array.from(document.querySelectorAll('button, input[type="submit"], a[role="button"]'));
          let bestBtn = document.querySelector('#sf_submit, button[type="submit"], input[type="submit"]');
          if (!bestBtn) {
            for (const b of btns) {
              if (b.offsetParent === null || b.disabled) continue;
              const txt = ((b.innerText || b.value || '') + '').trim().toLowerCase();
              if (!txt || txt.length > 36) continue;
              if (btnWords.some((w) => txt.includes(w))) {
                bestBtn = b;
                break;
              }
            }
          }
          if (bestBtn) {
            bestBtn.click();
          } else if (input.form && input.form.requestSubmit) {
            try { input.form.requestSubmit(); } catch (_) {}
          }
        }, 350);
      }
      return 'filled';
    })();
    """.trimIndent()
}

private fun isDirectDownloadLink(url: String): Boolean {
    val lower = url.lowercase()
    if (lower.contains("googlevideo.com/videoplayback")) return true
    if (lower.contains("mime=video") || lower.contains("mime=audio")) return true
    if (lower.contains("download=1") || lower.contains("dl=1") || lower.contains("attachment=1")) return true
    val path = runCatching { Uri.parse(url).path.orEmpty().lowercase() }.getOrDefault(lower.substringBefore('?'))
    return path.endsWith(".mp4") ||
        path.endsWith(".m4a") ||
        path.endsWith(".webm") ||
        path.endsWith(".mkv") ||
        path.endsWith(".mp3") ||
        path.endsWith(".aac") ||
        path.endsWith(".ogg") ||
        path.endsWith(".mov")
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun CustomSiteBrowserDialog(
    state: CustomSiteBrowserState,
    adBlockInterceptor: AdBlockInterceptor,
    onAdBlocked: () -> Unit,
    onDownloadCaptured: (
        url: String,
        suggestedFileName: String?,
        referer: String?,
        cookies: String?,
        userAgent: String?,
    ) -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    var shieldsEnabled by remember { mutableStateOf(true) }
    var blockedOnSite by remember { mutableIntStateOf(0) }
    var loadProgress by remember { mutableIntStateOf(0) }
    var currentUrl by remember(state.siteUrl) { mutableStateOf(state.siteUrl) }
    var canGoBack by remember { mutableStateOf(false) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var capturedNotice by remember { mutableStateOf<String?>(null) }
    var didCopyClipboard by remember(state.mediaUrl) { mutableStateOf(false) }

    val displayHost = remember(currentUrl) {
        runCatching { Uri.parse(currentUrl).host?.removePrefix("www.").orEmpty() }
            .getOrDefault(state.siteName)
            .ifBlank { state.siteName }
    }
    val isHttps = currentUrl.startsWith("https://", ignoreCase = true)

    // Copy target video URL to clipboard once as a convenient fallback for stubborn sites
    LaunchedEffect(state.mediaUrl) {
        val media = state.mediaUrl
        if (!media.isNullOrBlank() && !didCopyClipboard) {
            didCopyClipboard = true
            runCatching {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                cm?.setPrimaryClip(ClipData.newPlainText("Video link", media))
            }
        }
    }

    fun dispatchDownload(view: WebView?, url: String, contentDisposition: String?, mimeType: String?) {
        if (!SourceDetector.isSafeWebUrl(url)) return
        val guessed = runCatching {
            URLUtil.guessFileName(url, contentDisposition, mimeType)
        }.getOrNull()
        val cookies = runCatching { CookieManager.getInstance().getCookie(url) }.getOrNull()
        val referer = view?.url ?: currentUrl
        val ua = view?.settings?.userAgentString
        onDownloadCaptured(url, guessed, referer, cookies, ua)
        capturedNotice = "Downloading: ${guessed ?: "video file"}"
    }

    fun triggerAutoFill(view: WebView?, submit: Boolean) {
        val media = state.mediaUrl ?: return
        if (!SourceDetector.isSafeWebUrl(media)) return
        view?.evaluateJavascript(buildAutoFillJs(media, submit), null)
    }

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        BackHandler {
            val wv = webViewRef
            if (wv != null && wv.canGoBack()) {
                wv.goBack()
            } else {
                onClose()
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .systemBarsPadding(),
        ) {
            // Dedicated clean browser toolbar with Brave-style Shields pill (no YouTube bar!)
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                tonalElevation = 2.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.testTag("custom_browser_close_btn"),
                    ) {
                        Icon(Icons.Filled.Close, contentDescription = "Close browser")
                    }

                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .background(
                                MaterialTheme.colorScheme.surfaceContainer,
                                RoundedCornerShape(20.dp),
                            )
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (isHttps) {
                            Icon(
                                imageVector = Icons.Filled.Lock,
                                contentDescription = "Secure HTTPS",
                                modifier = Modifier.size(14.dp),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Text(
                            text = displayHost,
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    // Brave-style Shields toggle & live blocked counter
                    Surface(
                        color = if (shieldsEnabled) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier
                            .clickable {
                                shieldsEnabled = !shieldsEnabled
                                webViewRef?.reload()
                            }
                            .testTag("custom_browser_shields_btn"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = if (shieldsEnabled) Icons.Filled.Shield else Icons.Outlined.Shield,
                                contentDescription = if (shieldsEnabled) "Shields ON" else "Shields OFF",
                                modifier = Modifier.size(16.dp),
                                tint = if (shieldsEnabled) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                            Text(
                                text = if (shieldsEnabled) blockedOnSite.toString() else "OFF",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = if (shieldsEnabled) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                    }

                    if (!state.mediaUrl.isNullOrBlank()) {
                        IconButton(
                            onClick = { triggerAutoFill(webViewRef, submit = true) },
                            modifier = Modifier.testTag("custom_browser_paste_btn"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ContentPasteGo,
                                contentDescription = "Paste video link",
                            )
                        }
                    }

                    IconButton(
                        onClick = { webViewRef?.reload() },
                        modifier = Modifier.testTag("custom_browser_reload_btn"),
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = "Reload page")
                    }
                }
            }

            if (loadProgress in 1..99) {
                LinearProgressIndicator(
                    progress = { loadProgress / 100f },
                    modifier = Modifier.fillMaxWidth().height(2.dp),
                )
            }

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT,
                            )
                            settings.apply {
                                javaScriptEnabled = true
                                domStorageEnabled = true
                                allowFileAccess = false
                                allowContentAccess = false
                                saveFormData = false
                                setGeolocationEnabled(false)
                                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                                // Enable multiple windows so onCreateWindow can hard-drop popups/popunders!
                                setSupportMultipleWindows(true)
                                javaScriptCanOpenWindowsAutomatically = false
                                loadWithOverviewMode = true
                                useWideViewPort = true
                            }
                            val wvInstance = this
                            CookieManager.getInstance().apply {
                                setAcceptCookie(true)
                                setAcceptThirdPartyCookies(wvInstance, true)
                            }
                            addJavascriptInterface(
                                object {
                                    @JavascriptInterface
                                    fun onShieldBlocked() {
                                        post {
                                            blockedOnSite += 1
                                            onAdBlocked()
                                        }
                                    }
                                },
                                "ShieldsBridge",
                            )
                            webChromeClient = object : WebChromeClient() {
                                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                    loadProgress = newProgress
                                }

                                override fun onCreateWindow(
                                    view: WebView?,
                                    isDialog: Boolean,
                                    isUserGesture: Boolean,
                                    resultMsg: Message?,
                                ): Boolean {
                                    // Hard-block all popup / popunder windows like Brave Shields
                                    if (shieldsEnabled) {
                                        blockedOnSite += 1
                                        onAdBlocked()
                                    }
                                    return false
                                }
                            }
                            webViewClient = object : WebViewClient() {
                                override fun shouldInterceptRequest(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                ): WebResourceResponse? {
                                    if (!shieldsEnabled) return null
                                    val url = request?.url?.toString().orEmpty()
                                    if (url.isBlank()) return null
                                    val (blocked, _) = adBlockInterceptor.inspectUrl(url)
                                    if (blocked) {
                                        post {
                                            blockedOnSite += 1
                                            onAdBlocked()
                                        }
                                        return WebResourceResponse(
                                            "text/plain",
                                            "utf-8",
                                            204,
                                            "Blocked by AloneTube Shields",
                                            emptyMap(),
                                            ByteArrayInputStream(ByteArray(0)),
                                        )
                                    }
                                    return null
                                }

                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                ): Boolean {
                                    val url = request?.url?.toString().orEmpty()
                                    if (!SourceDetector.isSafeWebUrl(url)) {
                                        return true
                                    }
                                    if (isDirectDownloadLink(url)) {
                                        dispatchDownload(view, url, null, null)
                                        return true
                                    }
                                    if (shieldsEnabled) {
                                        val originHost = runCatching { Uri.parse(view?.url.orEmpty()).host }.getOrNull()
                                        if (adBlockInterceptor.isKnownAdNavigation(url, originHost)) {
                                            blockedOnSite += 1
                                            onAdBlocked()
                                            return true
                                        }
                                    }
                                    return false
                                }

                                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                    if (url != null) currentUrl = url
                                    canGoBack = view?.canGoBack() == true
                                    if (shieldsEnabled) {
                                        view?.evaluateJavascript(buildBraveShieldsJs(), null)
                                    }
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    if (url != null) currentUrl = url
                                    canGoBack = view?.canGoBack() == true
                                    if (shieldsEnabled) {
                                        view?.evaluateJavascript(buildBraveShieldsJs(), null)
                                    }
                                    if (!state.mediaUrl.isNullOrBlank()) {
                                        // Retry cleanly so React/Next.js/Vue inputs finish hydrating
                                        view?.postDelayed({ triggerAutoFill(view, submit = true) }, 400L)
                                        view?.postDelayed({ triggerAutoFill(view, submit = true) }, 1200L)
                                        view?.postDelayed({ triggerAutoFill(view, submit = false) }, 2200L)
                                    }
                                }
                            }
                            setDownloadListener { downloadUrl, _, contentDisposition, mimeType, _ ->
                                dispatchDownload(this, downloadUrl, contentDisposition, mimeType)
                            }
                            if (SourceDetector.isSafeWebUrl(state.siteUrl)) {
                                loadUrl(state.siteUrl)
                            }
                            webViewRef = this
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )

                // Confirmation toast right inside the browser when a download starts
                androidx.compose.animation.AnimatedVisibility(
                    visible = capturedNotice != null,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(14.dp),
                ) {
                    capturedNotice?.let { msg ->
                        Surface(
                            color = MaterialTheme.colorScheme.inverseSurface,
                            shape = RoundedCornerShape(14.dp),
                            tonalElevation = 4.dp,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.DownloadDone,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.inversePrimary,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = msg,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.inverseOnSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(onClick = onClose) {
                                    Text("Done", color = MaterialTheme.colorScheme.inversePrimary)
                                }
                            }
                        }
                    }
                }
            }

            DisposableEffect(Unit) {
                onDispose {
                    webViewRef?.stopLoading()
                    webViewRef?.destroy()
                    webViewRef = null
                }
            }
        }
    }
}
