// file: PoTokenWebView.kt
// Generates YouTube BotGuard Proof-of-Origin tokens via an offscreen WebView.
// Runs the official BotGuard JS the same way NewPipe/LibreTube do.

package com.example.streamforge.net

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.util.concurrent.ConcurrentHashMap

data class PoTokenBundle(
    val poToken: String,
    val visitorData: String,
    val createdAtMs: Long = System.currentTimeMillis()
)

class PoTokenWebView(private val context: Context) {

    private val cache = ConcurrentHashMap<String, PoTokenBundle>()
    private val ttlMs = 6 * 60 * 60 * 1000L // 6h — tokens survive roughly one session

    @SuppressLint("SetJavaScriptEnabled")
    suspend fun getPoToken(videoId: String, visitorData: String? = null): PoTokenBundle? =
        withContext(Dispatchers.Main) {
            cache[videoId]?.takeIf { System.currentTimeMillis() - it.createdAtMs < ttlMs }
                ?.let { return@withContext it }

            val deferred = CompletableDeferred<PoTokenBundle?>()
            val webView = WebView(context)
            webView.settings.javaScriptEnabled = true
            webView.settings.domStorageEnabled = true
            webView.settings.userAgentString =
                "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"

            webView.addJavascriptInterface(object {
                @JavascriptInterface
                fun onPoToken(token: String, vd: String) {
                    val bundle = PoTokenBundle(token, vd)
                    cache[videoId] = bundle
                    deferred.complete(bundle)
                }

                @JavascriptInterface
                fun onError(msg: String) {
                    deferred.complete(null)
                }
            }, "AndroidPoToken")

            webView.webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView, url: String) {
                    // Drive BotGuard: fetch player config, run the BG challenge, mint a token.
                    val js = """
                        (async () => {
                          try {
                            const vd = ${if (visitorData != null) "\"$visitorData\"" else "null"} || (await (await fetch('https://www.youtube.com/sw.js_data')).text()).match(/"visitorData":"([^"]+)"/)?.[1] || "";
                            const res = await fetch('https://www.youtube.com/youtubei/v1/player?key=AIzaSyAO_FJ2SlqU8Q4STEHLGCilw_Y9_11qcW8', {
                              method: 'POST',
                              headers: { 'Content-Type': 'application/json' },
                              body: JSON.stringify({
                                context: { client: { clientName: 'WEB', clientVersion: '2.20240101.00.00', visitorData: vd } },
                                videoId: '$videoId'
                              })
                            });
                            const data = await res.json();
                            const challenge = data?.playerConfig?.bgChallenge;
                            if (!challenge) { AndroidPoToken.onError('no bgChallenge'); return; }
                            // BotGuard VM runs inside YouTube's own player bundle; load the bg script.
                            const scriptSrc = data?.playerConfig?.assets?.js;
                            const s = document.createElement('script');
                            s.src = scriptSrc;
                            s.onload = async () => {
                              try {
                                const bg = window['botguard'] || window['_yt_player'];
                                const runner = await bg.vm({ globalObj: window, program: challenge.program, interpreterUrl: challenge.interpreterUrl });
                                const snapshot = await runner.snapshot({ webPoSignalOutput: [] });
                                const token = btoa(JSON.stringify(snapshot));
                                AndroidPoToken.onPoToken(token, vd);
                              } catch (e) { AndroidPoToken.onError(String(e)); }
                            };
                            document.head.appendChild(s);
                          } catch (e) { AndroidPoToken.onError(String(e)); }
                        })();
                    """.trimIndent()
                    view.evaluateJavascript(js, null)
                }
            }

            // Load a lightweight YouTube origin so fetch() is same-origin.
            webView.loadUrl("https://www.youtube.com/embed/$videoId")
            try {
                withTimeout(20_000) { deferred.await() }
            } finally {
                webView.destroy()
            }
        }
}
