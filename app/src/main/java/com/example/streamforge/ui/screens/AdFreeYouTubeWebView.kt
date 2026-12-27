package com.example.streamforge.ui.screens

import android.annotation.SuppressLint
import android.app.Activity
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.delay
import com.example.streamforge.auth.ScreenPrivacyGuard
import com.example.streamforge.model.AppFocusMode
import com.example.streamforge.model.AppPreferences
import com.example.streamforge.model.KIDS_SAFE_KEYWORDS
import com.example.streamforge.net.AdBlockInterceptor
import com.example.streamforge.net.SourceDetector
import com.example.streamforge.ui.components.BackgroundWebView
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.lang.ref.WeakReference

/**
 * Lifecycle-independent bridge so PiP RemoteActions, onPause/onStop, and onUserLeaveHint
 * execute directly on the active WebView even while Compose is paused in PiP/background.
 */
object ActiveWebViewController {
    @Volatile
    private var videoWebViewRef: WeakReference<BackgroundWebView>? = null
    @Volatile
    private var musicWebViewRef: WeakReference<BackgroundWebView>? = null
    @Volatile
    private var onDirectPlaybackCallback: ((playing: Boolean, isWatchOrShort: Boolean, isShort: Boolean) -> Unit)? = null
    @Volatile
    var extensionCssProvider: (() -> String)? = null

    fun register(isMusicMode: Boolean, webView: BackgroundWebView) {
        if (isMusicMode) musicWebViewRef = WeakReference(webView)
        else videoWebViewRef = WeakReference(webView)
    }

    fun unregister(isMusicMode: Boolean, webView: BackgroundWebView) {
        if (isMusicMode && musicWebViewRef?.get() === webView) musicWebViewRef = null
        else if (!isMusicMode && videoWebViewRef?.get() === webView) videoWebViewRef = null
    }

    fun setDirectPlaybackListener(
        listener: ((playing: Boolean, isWatchOrShort: Boolean, isShort: Boolean) -> Unit)?,
    ) {
        onDirectPlaybackCallback = listener
    }

    fun notifyPlayback(playing: Boolean, isWatchOrShort: Boolean, isShort: Boolean) {
        onDirectPlaybackCallback?.invoke(playing, isWatchOrShort, isShort)
    }

    private fun target(isMusicTab: Boolean): BackgroundWebView? =
        (if (isMusicTab) musicWebViewRef?.get() else videoWebViewRef?.get())
            ?: videoWebViewRef?.get()
            ?: musicWebViewRef?.get()

    fun setPipActive(isMusicTab: Boolean, active: Boolean) {
        val wv = target(isMusicTab) ?: return
        wv.inPipMode = active
        wv.post {
            wv.resumeTimers()
            val flag = if (active) "true" else "false"
            wv.evaluateJavascript("if (window.__sfSetPipMode) window.__sfSetPipMode($flag);", null)
        }
    }

    fun protectTransition(isMusicTab: Boolean, durationMs: Long = 1800L) {
        val wv = target(isMusicTab) ?: return
        wv.post {
            wv.resumeTimers()
            wv.evaluateJavascript(
                "if (!window.__sfUserPaused && window.__sfWasPlayingBeforeFs) { window.__sfBackgroundTransitionUntil = Date.now() + $durationMs; if (window.__sfResumeIfWasPlaying) window.__sfResumeIfWasPlaying(); }",
                null,
            )
        }
    }

    fun clearTransitionGuard(isMusicTab: Boolean) {
        val wv = target(isMusicTab) ?: return
        wv.inPipMode = false
        wv.post {
            wv.evaluateJavascript(
                "window.__sfInPipMode = false; window.__sfBackgroundTransitionUntil = 0;",
                null,
            )
        }
    }

    fun dispatchCommand(isMusicTab: Boolean, type: WebCommandType): Boolean {
        val wv = target(isMusicTab) ?: return false
        wv.post {
            wv.resumeTimers()
            when (type) {
                WebCommandType.BACK -> if (wv.canGoBack()) wv.goBack()
                WebCommandType.FORWARD -> if (wv.canGoForward()) wv.goForward()
                WebCommandType.RELOAD -> wv.reload()
                WebCommandType.HOME -> wv.loadUrl(if (isMusicTab) YOUTUBE_MUSIC_HOME_URL else YOUTUBE_MOBILE_HOME_URL)
                WebCommandType.PAUSE_MEDIA -> wv.evaluateJavascript(
                    "window.__sfUserPaused = true; window.__sfAllowPauseUntil = Date.now() + 2000; window.__sfBackgroundTransitionUntil = 0; (function(){const p=window.__sfOrigMediaPause; document.querySelectorAll('video,audio').forEach(m=>{try{ if(p) p.call(m); else m.pause(); }catch(_){}});})();",
                    null,
                )
                WebCommandType.TOGGLE_PLAY_PAUSE -> wv.evaluateJavascript(
                    "if (window.__sfTogglePlayPause) { window.__sfTogglePlayPause(); } else { (function(){const v=document.querySelector('video'); if(v){ if(v.paused) v.play().catch(()=>{}); else { window.__sfUserPaused = true; window.__sfAllowPauseUntil = Date.now() + 2000; const p=window.__sfOrigMediaPause; if(p) p.call(v); else v.pause(); } }})(); }",
                    null,
                )
                WebCommandType.NEXT_SHORT -> wv.evaluateJavascript("if (window.__sfNextShort) window.__sfNextShort();", null)
                WebCommandType.PREV_SHORT -> wv.evaluateJavascript("if (window.__sfPrevShort) window.__sfPrevShort();", null)
                WebCommandType.SEEK_BACK_5 -> wv.evaluateJavascript("if (window.__sfSeekBy) window.__sfSeekBy(-5);", null)
                WebCommandType.SEEK_BACK_10 -> wv.evaluateJavascript("if (window.__sfSeekBy) window.__sfSeekBy(-10);", null)
                WebCommandType.SEEK_BACK_15 -> wv.evaluateJavascript("if (window.__sfSeekBy) window.__sfSeekBy(-15);", null)
                WebCommandType.SEEK_FORWARD_5 -> wv.evaluateJavascript("if (window.__sfSeekBy) window.__sfSeekBy(5);", null)
                WebCommandType.SEEK_FORWARD_10 -> wv.evaluateJavascript("if (window.__sfSeekBy) window.__sfSeekBy(10);", null)
                WebCommandType.SEEK_FORWARD_15 -> wv.evaluateJavascript("if (window.__sfSeekBy) window.__sfSeekBy(15);", null)
                WebCommandType.RESUME_IF_ACTIVE -> wv.evaluateJavascript(
                    "if (!window.__sfUserPaused && window.__sfWasPlayingBeforeFs) { window.__sfBackgroundTransitionUntil = Date.now() + 2200; if (window.__sfResumeIfWasPlaying) window.__sfResumeIfWasPlaying(); }",
                    null,
                )
                WebCommandType.SCAN_RECOMMENDED -> wv.evaluateJavascript(
                    "if (window.__sfForceScanRecommended) window.__sfForceScanRecommended();",
                    null,
                )
            }
        }
        return true
    }

    fun syncAutoDownloadPrefs(enabled: Boolean, allowVideos: Boolean, allowShorts: Boolean) {
        val wv = videoWebViewRef?.get() ?: return
        wv.post {
            wv.evaluateJavascript(
                "window.__sfAutoDownloadRecommended = $enabled; window.__sfAutoDownloadVideos = $allowVideos; window.__sfAutoDownloadShorts = $allowShorts;",
                null,
            )
        }
    }

    fun triggerRecommendedScan(enabled: Boolean, allowVideos: Boolean, allowShorts: Boolean): Boolean {
        val wv = videoWebViewRef?.get() ?: return false
        wv.post {
            wv.resumeTimers()
            wv.evaluateJavascript(
                "window.__sfAutoDownloadRecommended = $enabled; window.__sfAutoDownloadVideos = $allowVideos; window.__sfAutoDownloadShorts = $allowShorts; if (window.__sfForceScanRecommended) window.__sfForceScanRecommended();",
                null,
            )
        }
        return true
    }
}

/**
 * Hosts HTML5 fullscreen custom views directly inside the Activity window (instead of a
 * secondary Dialog) so Picture-in-Picture always captures live video and immersive system
 * bar hiding works reliably on all devices.
 */
object FullscreenOverlayHost {
    var activeView by mutableStateOf<View?>(null)
        private set
    var isLocked by mutableStateOf(false)
    var showUnlockPill by mutableStateOf(true)
    var unlockRevealCounter by mutableIntStateOf(0)
    var isVideoPlaying by mutableStateOf(false)
    var isLongVideoContext by mutableStateOf(false)
    var isShortUrl by mutableStateOf(false)
    private var exitCallback: (() -> Unit)? = null

    val isActive: Boolean
        get() = activeView != null

    fun show(
        view: View,
        isLongVideo: Boolean,
        isShort: Boolean,
        playing: Boolean,
        onExit: () -> Unit,
    ) {
        activeView = view
        isLocked = false
        showUnlockPill = true
        isLongVideoContext = isLongVideo
        isShortUrl = isShort
        isVideoPlaying = playing
        exitCallback = onExit
    }

    fun clear() {
        activeView = null
        isLocked = false
        showUnlockPill = true
        exitCallback = null
    }

    fun requestExit() {
        val cb = exitCallback
        clear()
        cb?.invoke()
    }
}

const val YOUTUBE_MOBILE_HOME_URL = "https://m.youtube.com"
const val YOUTUBE_MUSIC_HOME_URL = "https://music.youtube.com"
const val YOUTUBE_SIGNIN_URL = "https://accounts.google.com/ServiceLogin?service=youtube&continue=https%3A%2F%2Fm.youtube.com%2F"

private const val DESKTOP_USER_AGENT =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

enum class WebCommandType {
    BACK,
    FORWARD,
    RELOAD,
    HOME,
    PAUSE_MEDIA,
    TOGGLE_PLAY_PAUSE,
    NEXT_SHORT,
    PREV_SHORT,
    SEEK_BACK_5,
    SEEK_BACK_10,
    SEEK_BACK_15,
    SEEK_FORWARD_5,
    SEEK_FORWARD_10,
    SEEK_FORWARD_15,
    RESUME_IF_ACTIVE,
    SCAN_RECOMMENDED,
}

data class WebCommandEvent(
    val id: Long,
    val type: WebCommandType,
)

private val YOUTUBE_AD_PATH_PATTERNS = listOf(
    "/pagead/",
    "/api/stats/ads",
    "/pcs/activeview",
    "doubleclick.net",
    "googlesyndication.com",
    "googleadservices.com",
    "adservice.google.",
    "imasdk.googleapis.com",
)

private fun buildEarlyShieldJs(prefs: AppPreferences): String {
    val adSkipFlag = if (prefs.adBlockEnabled) "true" else "false"
    val bgPlayFlag = if (prefs.backgroundPlayEnabled) "true" else "false"
    return """
    (function() {
      window.__sfBlockAds = $adSkipFlag;
      window.__sfBackgroundPlay = $bgPlayFlag;

      function stripPlayerAds(obj) {
        if (!obj || typeof obj !== 'object') return obj;
        if ('adPlacements' in obj) obj.adPlacements = [];
        if ('playerAds' in obj) obj.playerAds = [];
        if ('adSlots' in obj) obj.adSlots = [];
        if ('adBreakHeartbeatParams' in obj) delete obj.adBreakHeartbeatParams;
        if (obj.playerResponse && typeof obj.playerResponse === 'object') {
          stripPlayerAds(obj.playerResponse);
        }
        return obj;
      }

      if (!window.__sfEarlyShieldInstalled) {
        window.__sfEarlyShieldInstalled = true;

        try {
          let _ytInitResp = window.ytInitialPlayerResponse;
          if (_ytInitResp && window.__sfBlockAds) stripPlayerAds(_ytInitResp);
          Object.defineProperty(window, 'ytInitialPlayerResponse', {
            configurable: true,
            get() { return _ytInitResp; },
            set(v) { _ytInitResp = window.__sfBlockAds ? stripPlayerAds(v) : v; },
          });
        } catch (_) {}

        try {
          const origJsonParse = JSON.parse;
          JSON.parse = function(text, reviver) {
            const parsed = origJsonParse.call(this, text, reviver);
            if (window.__sfBlockAds && parsed && typeof parsed === 'object' &&
                ('adPlacements' in parsed || 'playerAds' in parsed || 'adSlots' in parsed || parsed.playerResponse)) {
              stripPlayerAds(parsed);
            }
            return parsed;
          };
        } catch (_) {}

        try {
          if (typeof window.fetch === 'function') {
            const origFetch = window.fetch;
            window.fetch = function(input, init) {
              const url = typeof input === 'string' ? input : (input && input.url ? input.url : '');
              const p = origFetch.apply(this, arguments);
              if (window.__sfBlockAds && url && url.indexOf('/youtubei/v1/player') !== -1) {
                return p.then(res => {
                  try {
                    const clone = res.clone();
                    return clone.json().then(data => {
                      stripPlayerAds(data);
                      const headers = new Headers(res.headers);
                      headers.delete('content-length');
                      return new Response(JSON.stringify(data), {
                        status: res.status,
                        statusText: res.statusText,
                        headers,
                      });
                    }).catch(() => res);
                  } catch (_) {
                    return res;
                  }
                });
              }
              return p;
            };
          }
        } catch (_) {}

        // Keep YouTube HTML5 video/audio alive in background tabs & when screen turns off
        try {
          const origHiddenDesc = Object.getOwnPropertyDescriptor(Document.prototype, 'hidden') ||
            Object.getOwnPropertyDescriptor(document, 'hidden');
          const origWebkitHiddenDesc = Object.getOwnPropertyDescriptor(Document.prototype, 'webkitHidden') ||
            Object.getOwnPropertyDescriptor(document, 'webkitHidden');
          const origVisDesc = Object.getOwnPropertyDescriptor(Document.prototype, 'visibilityState') ||
            Object.getOwnPropertyDescriptor(document, 'visibilityState');

          window.__sfOrigDocHidden = function() {
            try {
              return origHiddenDesc && origHiddenDesc.get ? !!origHiddenDesc.get.call(document) : false;
            } catch (_) {
              return false;
            }
          };

          Object.defineProperty(document, 'hidden', {
            configurable: true,
            get() {
              if (window.__sfBackgroundPlay || window.__sfInPipMode) return false;
              return origHiddenDesc && origHiddenDesc.get ? origHiddenDesc.get.call(this) : false;
            },
          });
          Object.defineProperty(document, 'webkitHidden', {
            configurable: true,
            get() {
              if (window.__sfBackgroundPlay || window.__sfInPipMode) return false;
              return origWebkitHiddenDesc && origWebkitHiddenDesc.get ? origWebkitHiddenDesc.get.call(this) : false;
            },
          });
          Object.defineProperty(document, 'visibilityState', {
            configurable: true,
            get() {
              if (window.__sfBackgroundPlay || window.__sfInPipMode) return 'visible';
              return origVisDesc && origVisDesc.get ? origVisDesc.get.call(this) : 'visible';
            },
          });
        } catch (_) {}

        const blockVisEvent = function(e) {
          if (window.__sfBackgroundPlay || window.__sfInPipMode) {
            e.stopImmediatePropagation();
            e.stopPropagation();
          }
        };
        document.addEventListener('visibilitychange', blockVisEvent, true);
        document.addEventListener('webkitvisibilitychange', blockVisEvent, true);
        document.addEventListener('freeze', blockVisEvent, true);
        window.addEventListener('pagehide', blockVisEvent, true);
        window.addEventListener('blur', blockVisEvent, true);
        document.addEventListener('blur', blockVisEvent, true);

        // Track genuine user interactions so Pause ALWAYS works immediately in foreground
        // while still blocking unsolicited pauses caused strictly by minimize/PiP/screen-off.
        const markUserTouch = function() {
          window.__sfLastUserTapAt = Date.now();
        };
        document.addEventListener('pointerdown', markUserTouch, true);
        document.addEventListener('touchstart', markUserTouch, true);
        document.addEventListener('click', markUserTouch, true);
        document.addEventListener('keydown', function(e) {
          if (!e) return;
          const k = e.key || '';
          if (k === ' ' || k === 'k' || k === 'K' || k === 'MediaPlayPause' || k === 'MediaPause') {
            window.__sfLastUserTapAt = Date.now();
            window.__sfAllowPauseUntil = Date.now() + 800;
          }
        }, true);

        // Guard HTMLMediaElement.prototype.pause ONLY against unsolicited background/PiP auto-pauses.
        // Never block a pause when the page is visible in the foreground or right after a user tap.
        try {
          const origMediaPause = HTMLMediaElement.prototype.pause;
          window.__sfOrigMediaPause = origMediaPause;
          HTMLMediaElement.prototype.pause = function() {
            if (this && this.tagName === 'VIDEO' && !this.ended) {
              const now = Date.now();
              const explicitlyAllowed = now < (window.__sfAllowPauseUntil || 0);
              const recentUserTap = (now - (window.__sfLastUserTapAt || 0)) < 1200;
              const docHidden = typeof window.__sfOrigDocHidden === 'function' ? window.__sfOrigDocHidden() : false;
              const inTransition = now < (window.__sfBackgroundTransitionUntil || 0);
              const shouldProtect = !explicitlyAllowed && !recentUserTap && !window.__sfUserPaused &&
                (window.__sfInPipMode || (window.__sfBackgroundPlay && (docHidden || inTransition)));
              if (shouldProtect) {
                return;
              }
              if (recentUserTap || explicitlyAllowed) {
                window.__sfUserPaused = true;
                window.__sfBackgroundTransitionUntil = 0;
              }
            }
            return origMediaPause.apply(this, arguments);
          };
        } catch (_) {}
      } else {
        if (window.__sfBlockAds && window.ytInitialPlayerResponse) {
          stripPlayerAds(window.ytInitialPlayerResponse);
        }
      }
    })();
    """.trimIndent()
}

private fun buildNouTubeInjectionJs(
    prefs: AppPreferences,
    isMusicMode: Boolean,
    customDownloadSites: List<com.example.streamforge.model.CustomDownloadSite> = emptyList(),
): String {
    val cssBuilder = StringBuilder()

    // Always remove annoying "Tap to unmute" overlays & mobile website app-upsell chrome
    cssBuilder.append(
        """
        .ytp-unmute,
        .ytp-unmute-inner,
        .ytp-unmute-icon,
        .ytp-unmute-text,
        .ytp-muted-autoplay-indicator,
        .ytm-unmute-button,
        .ytm-player-unmute-button,
        .player-unmute-button,
        .unmute-button,
        button[aria-label*="unmute" i],
        div[role="button"][aria-label*="unmute" i],
        [data-tooltip-target-id*="unmute" i],
        .ytp-volume-panel button.ytp-mute-button[title*="unmute" i],
        ytm-mealbar-promo-renderer,
        ytm-app-upsell-promo,
        ytm-upsell-dialog-renderer,
        ytm-open-in-app-button,
        .open-app-button,
        .smartbanner,
        ytd-popup-container tp-yt-paper-dialog:has(yt-upsell-dialog-renderer) {
          display: none !important;
          visibility: hidden !important;
          opacity: 0 !important;
          pointer-events: none !important;
        }
        /* Hide only bottom pivot bar on watch pages; keep topbar intact so no empty top/middle gap appears */
        body.sf-watch-mode ytm-pivot-bar-renderer {
          display: none !important;
        }
        /* Safe PiP CSS: never hide ancestors with :not(:has(video)) and never paint black behind/over the video surface */
        body.sf-pip-mode,
        html.sf-pip-mode {
          overflow: hidden !important;
          margin: 0 !important;
          padding: 0 !important;
          background: #000000 !important;
        }
        body.sf-pip-mode ytm-mobile-topbar-renderer,
        body.sf-pip-mode ytm-pivot-bar-renderer,
        body.sf-pip-mode ytm-watch-next-secondary-results-renderer,
        body.sf-pip-mode ytm-item-section-renderer,
        body.sf-pip-mode ytm-watch-metadata,
        body.sf-pip-mode ytm-engagement-panel-section-list-renderer,
        body.sf-pip-mode #comments,
        body.sf-pip-mode #related,
        body.sf-pip-mode .watch-below-the-player,
        body.sf-pip-mode .player-controls-content,
        body.sf-pip-mode .player-controls-background,
        body.sf-pip-mode .player-controls-middle,
        body.sf-pip-mode .player-controls-bottom,
        body.sf-pip-mode .ytp-chrome-top,
        body.sf-pip-mode .ytp-chrome-bottom,
        body.sf-pip-mode .ytp-gradient-top,
        body.sf-pip-mode .ytp-gradient-bottom,
        body.sf-pip-mode ytm-custom-control,
        body.sf-pip-mode ytm-reel-player-overlay-renderer {
          opacity: 0 !important;
          pointer-events: none !important;
        }
        body.sf-pip-mode #player-container-id,
        body.sf-pip-mode .player-container,
        body.sf-pip-mode #movie_player,
        body.sf-pip-mode .html5-video-player,
        body.sf-pip-mode .html5-video-container {
          position: fixed !important;
          top: 0 !important;
          left: 0 !important;
          right: 0 !important;
          bottom: 0 !important;
          width: 100vw !important;
          height: 100vh !important;
          max-width: 100vw !important;
          max-height: 100vh !important;
          margin: 0 !important;
          padding: 0 !important;
          transform: none !important;
          z-index: 99999 !important;
          background: transparent !important;
        }
        body.sf-pip-mode video {
          visibility: visible !important;
          opacity: 1 !important;
          position: fixed !important;
          top: 0 !important;
          left: 0 !important;
          width: 100vw !important;
          height: 100vh !important;
          max-width: 100vw !important;
          max-height: 100vh !important;
          margin: 0 !important;
          padding: 0 !important;
          object-fit: contain !important;
          background: transparent !important;
          z-index: 100000 !important;
        }
        body.sf-pip-mode.sf-pip-short video {
          object-fit: cover !important;
        }
        """.trimIndent(),
    )

    if (prefs.adBlockEnabled) {
        cssBuilder.append(
            """
            ytm-promoted-sparkles-web-renderer,
            ytm-promoted-sparkles-text-search-renderer,
            ytm-promoted-video-renderer,
            ytm-companion-ad-renderer,
            ytm-ad-slot-renderer,
            ytm-in-feed-ad-layout-renderer,
            ytm-statement-banner-renderer,
            ytm-search-pyv-renderer,
            ytm-ad-overlay-renderer,
            ytm-promoted-discovery-app-promo-renderer,
            ytm-reel-video-renderer:has(ad-slot-renderer),
            ytm-reel-video-renderer:has(ytm-ad-slot-renderer),
            ytm-reel-video-renderer:has(ad-badge-view-model),
            ytm-reel-video-renderer:has(ytm-promoted-sparkles-web-renderer),
            ytm-reel-video-renderer:has(ytm-ad-overlay-renderer),
            ytd-reel-video-renderer:has(ytd-ad-slot-renderer),
            ytd-reel-video-renderer:has(ad-slot-renderer),
            ytd-reel-video-renderer:has(ad-badge-view-model),
            ytd-promoted-sparkles-web-renderer,
            ytd-promoted-video-renderer,
            ad-slot-renderer,
            ad-badge-view-model,
            feed-ad-metadata-view-model,
            ytm-feed-nudge-renderer,
            ytd-ad-slot-renderer,
            ytd-in-feed-ad-layout-renderer,
            ytd-display-ad-renderer,
            ytd-banner-promo-renderer,
            ytmusic-mealbar-promo-renderer,
            ytmusic-statement-banner-renderer,
            ytm-rich-item-renderer:has(ad-slot-renderer),
            ytm-rich-item-renderer:has(ytm-ad-slot-renderer),
            ytm-rich-item-renderer:has(ad-badge-view-model),
            ytm-item-section-renderer:has(ad-slot-renderer),
            ytm-item-section-renderer:has(ytm-ad-slot-renderer),
            ytm-item-section-renderer:has(ytm-promoted-sparkles-web-renderer),
            ytm-item-section-renderer:has(ad-badge-view-model),
            .video-ads,
            .ytp-ad-module,
            .ytp-ad-overlay-container,
            .ytp-ad-player-overlay,
            .reel-player-header-ad-badge,
            .shorts-ad-overlay,
            #player-ads,
            .masthead-ad {
              display: none !important;
              visibility: hidden !important;
              height: 0 !important;
              max-height: 0 !important;
              pointer-events: none !important;
            }
            """.trimIndent(),
        )
    }

    if (!isMusicMode) {
        if (prefs.blockShortsEnabled) {
            cssBuilder.append(
                """
                ytm-reel-shelf-renderer,
                ytd-reel-shelf-renderer,
                ytd-rich-section-renderer:has(ytd-rich-shelf-renderer[is-shorts]),
                ytm-video-with-context-renderer:has(a[href^="/shorts/"]),
                ytm-compact-video-renderer:has(a[href^="/shorts/"]),
                a[href^="/shorts/"] {
                  display: none !important;
                }
                """.trimIndent(),
            )
        }
        if (prefs.hideShortsNavbar) {
            cssBuilder.append(
                """
                ytm-pivot-bar-item-renderer:has(a[href*="/shorts"]),
                ytm-pivot-bar-item-renderer:has(.pivot-shorts),
                ytd-mini-guide-entry-renderer:has(a[title="Shorts"]) {
                  display: none !important;
                }
                """.trimIndent(),
            )
        }
        if (prefs.hideHomeFeed) {
            cssBuilder.append(
                """
                ytm-browse[page-subtype="home"] ytm-rich-grid-renderer,
                ytm-browse[page-subtype="home"] ytm-section-list-renderer,
                ytd-browse[page-subtype="home"] #contents {
                  display: none !important;
                }
                """.trimIndent(),
            )
        }
        if (prefs.hideRelatedVideos) {
            cssBuilder.append(
                """
                ytm-item-section-renderer[section-identifier="related-items"],
                #related {
                  display: none !important;
                }
                """.trimIndent(),
            )
        }
        if (prefs.hideEndScreens) {
            cssBuilder.append(
                """
                .ytp-ce-element,
                .ytp-endscreen-content,
                .html5-endscreen,
                .ytp-autonav-endscreen-countdown-overlay {
                  display: none !important;
                }
                """.trimIndent(),
            )
        }
        if (prefs.hideMixPlaylist) {
            cssBuilder.append(
                """
                ytm-radio-renderer,
                ytm-compact-radio-renderer,
                ytd-radio-renderer,
                ytd-compact-radio-renderer {
                  display: none !important;
                }
                """.trimIndent(),
            )
        }
        if (prefs.hideCommunityPosts) {
            cssBuilder.append(
                """
                ytm-backstage-post-thread-renderer,
                ytd-backstage-post-thread-renderer,
                ytm-post-multi-image-renderer {
                  display: none !important;
                }
                """.trimIndent(),
            )
        }
        if (prefs.hideAskAiButton) {
            cssBuilder.append(
                """
                button[aria-label*="Ask" i],
                yt-button-view-model:has(button[aria-label*="Ask" i]),
                ytm-slim-owner-renderer + * button[aria-label*="Gemini" i] {
                  display: none !important;
                }
                """.trimIndent(),
            )
        }
        if (prefs.hideCommentsEnabled) {
            cssBuilder.append(
                """
                ytm-item-section-renderer[section-identifier="comment-item-section"],
                #comments,
                ytm-engagement-panel-section-list-renderer[target-id="engagement-panel-comments-section"] {
                  display: none !important;
                }
                """.trimIndent(),
            )
        }
    }

    if (prefs.customCss.isNotBlank()) {
        cssBuilder.append('\n').append(prefs.customCss)
    }
    val extensionCss = ActiveWebViewController.extensionCssProvider?.invoke().orEmpty()
    if (extensionCss.isNotBlank()) {
        cssBuilder.append('\n').append(extensionCss)
    }

    val quotedCss = JSONObject.quote(cssBuilder.toString())
    val adSkipFlag = if (prefs.adBlockEnabled) "true" else "false"
    val bgPlayFlag = if (prefs.backgroundPlayEnabled) "true" else "false"
    val disableAutoplayFlag = if (prefs.disableAutoplay) "true" else "false"
    val autoDownloadRecFlag = if (prefs.autoOfflineDownloadEnabled && !prefs.offlineModeEnabled && !isMusicMode) "true" else "false"
    val autoDlVideosFlag = if (prefs.autoDownloadVideos) "true" else "false"
    val autoDlShortsFlag = if (prefs.autoDownloadShorts) "true" else "false"
    val qualityKeyQuoted = JSONObject.quote(prefs.preferredMaxQuality.ytQualityKey)
    val effectiveKeywords = if (prefs.focusMode == AppFocusMode.KIDS) {
        (prefs.blockedKeywords + KIDS_SAFE_KEYWORDS).distinct()
    } else {
        prefs.blockedKeywords
    }
    val keywordsJson = JSONArray().apply {
        effectiveKeywords.forEach { put(it.lowercase()) }
    }.toString()

    return """
    (function() {
      const styleId = 'sf-noutube-style';
      let style = document.getElementById(styleId);
      if (!style) {
        style = document.createElement('style');
        style.id = styleId;
        (document.head || document.documentElement).appendChild(style);
      }
      style.textContent = $quotedCss;

      window.__sfBlockAds = $adSkipFlag;
      window.__sfBackgroundPlay = $bgPlayFlag;
      window.__sfDisableAutoplay = $disableAutoplayFlag;
      window.__sfAutoDownloadRecommended = $autoDownloadRecFlag;
      window.__sfAutoDownloadVideos = $autoDlVideosFlag;
      window.__sfAutoDownloadShorts = $autoDlShortsFlag;
      window.__sfBlockedKeywords = $keywordsJson;
      window.__sfMaxQuality = $qualityKeyQuoted;
      window.__sfCustomDownloadSites = ${buildCustomSitesJson(customDownloadSites)};

      function applyPreferredQuality() {
        try {
          const q = window.__sfMaxQuality;
          if (!q || q === 'auto') return;
          const exp = Date.now() + 2592000000;
          try {
            localStorage.setItem('yt-player-quality', JSON.stringify({ data: q, expiration: exp, creation: Date.now() }));
          } catch (_) {}
          const player = document.getElementById('movie_player') || document.querySelector('.html5-video-player');
          if (player && typeof player.setPlaybackQualityRange === 'function') {
            player.setPlaybackQualityRange(q, q);
          }
          if (player && typeof player.setPlaybackQuality === 'function') {
            player.setPlaybackQuality(q);
          }
        } catch (_) {}
      }

      function applyKeywordBlocklist() {
        try {
          const list = window.__sfBlockedKeywords || [];
          if (!list.length) return;
          const cards = document.querySelectorAll('ytm-video-with-context-renderer, ytm-compact-video-renderer, ytm-rich-item-renderer, ytd-video-renderer');
          for (const card of cards) {
            const text = (card.innerText || '').toLowerCase();
            if (!text) continue;
            if (list.some(kw => kw && text.includes(kw))) {
              card.style.display = 'none';
            }
          }
        } catch (_) {}
      }

      function skipSponsoredShortIfActive(reelEl) {
        try {
          if (location.pathname.indexOf('/shorts') !== 0) return;
          const now = Date.now();
          if (now - (window.__sfLastShortAdSkip || 0) < 900) return;
          const v = reelEl ? reelEl.querySelector('video') : getActiveVideo();
          if (v && !v.paused) {
            v.muted = true;
            if (isFinite(v.duration) && v.duration > 0.2) {
              v.currentTime = v.duration;
            }
          }
          const nextBtn = document.querySelector(
            '#navigation-button-down button, ytd-reel-player-overlay-renderer #navigation-button-down button, button[aria-label*="Next video"], button[aria-label*="Next Short"]'
          );
          if (nextBtn) {
            window.__sfLastShortAdSkip = now;
            nextBtn.click();
          } else {
            window.__sfLastShortAdSkip = now;
            const scroller = document.querySelector('#shorts-inner-container, ytm-shorts-page') || window;
            if (scroller === window) {
              window.scrollBy({ top: window.innerHeight, behavior: 'instant' });
            } else {
              scroller.scrollBy({ top: scroller.clientHeight || window.innerHeight, behavior: 'instant' });
            }
          }
        } catch (_) {}
      }

      function removeSponsoredAds() {
        if (!window.__sfBlockAds) return;
        try {
          const adTags = document.querySelectorAll(
            'ad-slot-renderer, ytm-ad-slot-renderer, ytd-ad-slot-renderer, ytm-promoted-sparkles-web-renderer, ytd-promoted-sparkles-web-renderer, ytm-promoted-video-renderer, ytd-promoted-video-renderer, ytm-in-feed-ad-layout-renderer, ytd-in-feed-ad-layout-renderer, ytm-companion-ad-renderer, ytm-ad-overlay-renderer, ad-badge-view-model, feed-ad-metadata-view-model'
          );
          for (const el of adTags) {
            const reel = el.closest('ytm-reel-video-renderer, ytd-reel-video-renderer, reel-item-renderer');
            if (reel) {
              reel.dataset.sfAd = '1';
              reel.style.setProperty('display', 'none', 'important');
              if (reel.hasAttribute('is-active') || reel.getBoundingClientRect().height > 100) {
                skipSponsoredShortIfActive(reel);
              }
              continue;
            }
            const tightCard = el.closest('ytm-rich-item-renderer, ytm-video-with-context-renderer, ytm-shorts-lockup-view-model, ytm-compact-video-renderer');
            let container = tightCard || el;
            if (!tightCard) {
              const section = el.closest('ytm-item-section-renderer');
              if (section && section.querySelectorAll('a[href*="/watch?"], a[href*="/shorts/"]').length <= 1) {
                container = section;
              }
            }
            container.dataset.sfAd = '1';
            container.style.setProperty('display', 'none', 'important');
          }
          // Catch mobile watch-page and Shorts Sponsored install/promo cards rendered without legacy ad tag names
          const cards = document.querySelectorAll(
            'ytm-rich-item-renderer, ytm-video-with-context-renderer, ytm-compact-video-renderer, ytm-reel-video-renderer, ytd-reel-video-renderer, ytm-shorts-lockup-view-model'
          );
          for (const card of cards) {
            if (card.style.display === 'none') continue;
            if (card.querySelector('ytm-engagement-panel-section-list-renderer, #comments, ytm-comment-thread-renderer')) continue;
            const spans = card.querySelectorAll('span, div, yt-formatted-string, badge-shape');
            let isSponsored = false;
            for (const s of spans) {
              if (s.children.length > 0) continue;
              const t = (s.textContent || '').trim();
              if (
                t === 'Sponsored' ||
                t.startsWith('Sponsored ·') ||
                t.startsWith('Sponsored•') ||
                t === 'Promoted' ||
                (card.tagName.includes('REEL') && (t === 'Ad' || t === 'Sponsored ad'))
              ) {
                isSponsored = true;
                break;
              }
            }
            if (isSponsored) {
              const isReel = card.tagName.includes('REEL');
              card.dataset.sfAd = '1';
              card.style.setProperty('display', 'none', 'important');
              if (isReel && (card.hasAttribute('is-active') || location.pathname.indexOf('/shorts') === 0)) {
                skipSponsoredShortIfActive(card);
              }
            }
          }
          // Catch active Shorts overlay showing an ad badge directly inside the player overlay
          if (location.pathname.indexOf('/shorts') === 0) {
            const overlay = document.querySelector('ytm-reel-player-overlay-renderer, ytd-reel-player-overlay-renderer, #shorts-player');
            if (overlay) {
              const badge = overlay.querySelector('ad-badge-view-model, .reel-player-header-ad-badge, .ytp-ad-badge, [aria-label="Sponsored"], [aria-label="Ad"]');
              const hasSponsoredLeaf = badge || Array.from(overlay.querySelectorAll('span, yt-formatted-string')).some(s => {
                if (s.children.length > 0) return false;
                const t = (s.textContent || '').trim();
                return t === 'Sponsored' || t.startsWith('Sponsored ·') || t.startsWith('Sponsored•');
              });
              if (hasSponsoredLeaf) {
                skipSponsoredShortIfActive(overlay.closest('ytm-reel-video-renderer, ytd-reel-video-renderer'));
              }
            }
          }
        } catch (_) {}
      }

      window.__sfEnsurePlaying = function(forceUserOverride) {
        try {
          if (forceUserOverride) window.__sfUserPaused = false;
          if (window.__sfUserPaused) return;
          const v = getActiveVideo();
          if (!v || v.ended) return;
          if (!window.__sfAdActive) {
            if (v.muted) v.muted = false;
            if (v.volume === 0) v.volume = 1;
          }
          if (v.paused) {
            v.play().catch(() => {});
          }
          reportPlayingState();
        } catch (_) {}
      };

      window.__sfSetPipMode = function(enabled) {
        try {
          const wasInPip = !!window.__sfInPipMode;
          window.__sfInPipMode = !!enabled;
          const isShort = location.pathname.indexOf('/shorts') === 0;
          if (enabled) {
            if (!wasInPip && !window.__sfUserPaused) {
              window.__sfBackgroundTransitionUntil = Date.now() + 2500;
            }
            document.documentElement.classList.add('sf-pip-mode');
            document.body.classList.add('sf-pip-mode');
            if (isShort) document.body.classList.add('sf-pip-short');
            else document.body.classList.remove('sf-pip-short');
            if (!window.__sfUserPaused) {
              [0, 140, 360, 700, 1200].forEach(ms => {
                setTimeout(() => { window.__sfEnsurePlaying(false); }, ms);
              });
            }
          } else {
            window.__sfBackgroundTransitionUntil = 0;
            document.documentElement.classList.remove('sf-pip-mode');
            document.body.classList.remove('sf-pip-mode');
            document.body.classList.remove('sf-pip-short');
          }
        } catch (_) {}
      };

      window.__sfResumeIfWasPlaying = function() {
        try {
          if (window.__sfWasPlayingBeforeFs && !window.__sfUserPaused) {
            window.__sfBackgroundTransitionUntil = Date.now() + 2500;
            window.__sfEnsurePlaying(false);
          }
        } catch (_) {}
      };

      function getActiveVideo() {
        const videos = Array.from(document.querySelectorAll('video'));
        return videos.find(v => !v.paused && !v.ended && v.readyState >= 2)
          || (window.__sfLastActiveVideo && window.__sfLastActiveVideo.isConnected ? window.__sfLastActiveVideo : null)
          || videos.find(v => v.offsetParent !== null && v.readyState >= 1)
          || videos[0]
          || null;
      }

      window.__sfTogglePlayPause = function() {
        try {
          const videos = Array.from(document.querySelectorAll('video'));
          const v = getActiveVideo();
          if (!v) return;
          const path = location.pathname || '';
          const isWatch = path.indexOf('/watch') === 0;
          const isShort = path.indexOf('/shorts') === 0;
          const isWatchOrShort = isWatch || isShort;
          let nowPlaying = false;
          if (v.paused || v.ended) {
            window.__sfUserPaused = false;
            window.__sfAllowPauseUntil = 0;
            window.__sfLastActiveVideo = v;
            v.muted = false;
            if (v.volume === 0) v.volume = 1;
            v.play().catch(() => {});
            nowPlaying = true;
          } else {
            window.__sfUserPaused = true;
            window.__sfAllowPauseUntil = Date.now() + 2000;
            window.__sfBackgroundTransitionUntil = 0;
            window.__sfLastActiveVideo = v;
            const origP = window.__sfOrigMediaPause;
            videos.forEach(m => {
              try {
                if (typeof origP === 'function') origP.call(m);
                else m.pause();
              } catch (_) {}
            });
            nowPlaying = false;
          }
          window.__sfLastPlayingKey = nowPlaying + '|' + isWatchOrShort + '|' + isShort;
          if (window.AloneTubeBridge && typeof window.AloneTubeBridge.onPlaybackContextChanged === 'function') {
            window.AloneTubeBridge.onPlaybackContextChanged(nowPlaying, isWatchOrShort, isShort);
          }
          setTimeout(reportPlayingState, 160);
        } catch (_) {}
      };

      window.__sfSeekBy = function(deltaSec) {
        try {
          const v = getActiveVideo();
          if (!v) return;
          const dur = isFinite(v.duration) && v.duration > 0 ? v.duration : 1e9;
          v.currentTime = Math.max(0, Math.min(dur, v.currentTime + deltaSec));
        } catch (_) {}
      };

      window.__sfNextShort = function() {
        try {
          const btn = document.querySelector(
            '#navigation-button-down button, ytd-reel-video-renderer[is-active] #navigation-button-down button, button[aria-label*="Next video" i], button[aria-label*="Next short" i]'
          );
          if (btn) {
            btn.click();
            return;
          }
          const scroller = document.querySelector('#shorts-inner-container, ytm-reel-player-overlay-renderer, ytm-shorts-page') || window;
          if (scroller && typeof scroller.scrollBy === 'function') {
            scroller.scrollBy({ top: window.innerHeight * 0.95, behavior: 'smooth' });
          } else {
            window.scrollBy(0, window.innerHeight * 0.95);
          }
          document.dispatchEvent(new KeyboardEvent('keydown', { key: 'ArrowDown', code: 'ArrowDown', keyCode: 40, bubbles: true }));
        } catch (_) {}
      };

      window.__sfPrevShort = function() {
        try {
          const btn = document.querySelector(
            '#navigation-button-up button, ytd-reel-video-renderer[is-active] #navigation-button-up button, button[aria-label*="Previous video" i], button[aria-label*="Previous short" i]'
          );
          if (btn) {
            btn.click();
            return;
          }
          const scroller = document.querySelector('#shorts-inner-container, ytm-reel-player-overlay-renderer, ytm-shorts-page') || window;
          if (scroller && typeof scroller.scrollBy === 'function') {
            scroller.scrollBy({ top: -window.innerHeight * 0.95, behavior: 'smooth' });
          } else {
            window.scrollBy(0, -window.innerHeight * 0.95);
          }
          document.dispatchEvent(new KeyboardEvent('keydown', { key: 'ArrowUp', code: 'ArrowUp', keyCode: 38, bubbles: true }));
        } catch (_) {}
      };

      function syncAppChromeMode() {
        try {
          const isWatch = location.pathname.indexOf('/watch') === 0;
          if (document.body) {
            if (isWatch) document.body.classList.add('sf-watch-mode');
            else document.body.classList.remove('sf-watch-mode');
          }
        } catch (_) {}
      }

      function reportPlayingState() {
        try {
          const path = location.pathname || '';
          const isWatch = path.indexOf('/watch') === 0;
          const isShort = path.indexOf('/shorts') === 0;
          const isWatchOrShort = isWatch || isShort;
          const videos = Array.from(document.querySelectorAll('video'));
          const anyPlaying = isWatchOrShort && videos.some(v => !v.paused && !v.ended && v.readyState >= 2);
          if (anyPlaying) window.__sfWasPlayingBeforeFs = true;
          const key = anyPlaying + '|' + isWatchOrShort + '|' + isShort;
          if (window.__sfLastPlayingKey !== key) {
            window.__sfLastPlayingKey = key;
            if (window.AloneTubeBridge && typeof window.AloneTubeBridge.onPlaybackContextChanged === 'function') {
              window.AloneTubeBridge.onPlaybackContextChanged(anyPlaying, isWatchOrShort, isShort);
            } else if (window.AloneTubeBridge && typeof window.AloneTubeBridge.onPlaybackStateChanged === 'function') {
              window.AloneTubeBridge.onPlaybackStateChanged(anyPlaying);
            }
          }
        } catch (_) {}
      }

      function forceUnmuteIfNotAd(adActive) {
        if (adActive) return;
        try {
          const player = document.getElementById('movie_player') || document.querySelector('.html5-video-player');
          if (player) {
            if (typeof player.isMuted === 'function' && player.isMuted() && typeof player.unMute === 'function') {
              player.unMute();
            }
            if (typeof player.setVolume === 'function' && (typeof player.getVolume !== 'function' || player.getVolume() === 0)) {
              player.setVolume(100);
            }
          }
          const videos = document.querySelectorAll('video');
          for (const v of videos) {
            if (v.hasAttribute('muted')) v.removeAttribute('muted');
            if (v.defaultMuted) v.defaultMuted = false;
            if (v.muted) v.muted = false;
            if (v.volume === 0) v.volume = 1.0;
          }
          const unmuteSelectors = '.ytp-unmute, .ytp-unmute-inner, .ytm-unmute-button, .ytm-player-unmute-button, .player-unmute-button, .unmute-button, button[aria-label*="unmute" i], div[role="button"][aria-label*="unmute" i], [data-tooltip-target-id*="unmute" i]';
          const nodes = document.querySelectorAll(unmuteSelectors);
          for (const n of nodes) {
            try {
              if (!n.dataset.sfUnmuteClicked) {
                n.dataset.sfUnmuteClicked = '1';
                n.click();
              }
            } catch (_) {}
            n.style.setProperty('display', 'none', 'important');
            n.style.setProperty('visibility', 'hidden', 'important');
            n.style.setProperty('pointer-events', 'none', 'important');
          }
          const btns = document.querySelectorAll('button, div[role="button"], span');
          for (const b of btns) {
            const label = ((b.getAttribute && b.getAttribute('aria-label')) || '') + ' ' + (b.textContent || '');
            const norm = label.trim().toLowerCase();
            if (norm.length <= 32 && (norm.includes('tap to unmute') || norm === 'unmute')) {
              try {
                if (!b.dataset.sfUnmuteClicked) {
                  b.dataset.sfUnmuteClicked = '1';
                  b.click();
                }
              } catch (_) {}
              b.style.setProperty('display', 'none', 'important');
              b.style.setProperty('visibility', 'hidden', 'important');
            }
          }
        } catch (_) {}
      }

      function extractYtId(rawUrl) {
        try {
          const u = new URL(rawUrl, location.origin);
          if (u.pathname.indexOf('/shorts/') === 0) {
            const seg = u.pathname.slice(8).split('/')[0].split('?')[0];
            return /^[A-Za-z0-9_-]{11}$/.test(seg) ? seg : '';
          }
          const v = u.searchParams.get('v');
          if (v && /^[A-Za-z0-9_-]{11}$/.test(v)) return v;
          if (u.hostname.indexOf('youtu.be') !== -1) {
            const seg = u.pathname.slice(1).split('/')[0].split('?')[0];
            return /^[A-Za-z0-9_-]{11}$/.test(seg) ? seg : '';
          }
          return '';
        } catch (_) {
          return '';
        }
      }

      function normalizeYtWatchUrl(rawUrl, id) {
        const isShort = (rawUrl || '').indexOf('/shorts/') !== -1;
        return isShort
          ? ('https://www.youtube.com/shorts/' + id)
          : ('https://www.youtube.com/watch?v=' + id);
      }

      function isAdOrSponsoredAnchor(a, rawUrl) {
        try {
          const lowerUrl = (rawUrl || '').toLowerCase();
          if (
            lowerUrl.includes('googleadservices') ||
            lowerUrl.includes('doubleclick') ||
            lowerUrl.includes('pagead') ||
            lowerUrl.includes('adurl=') ||
            lowerUrl.includes('ad_type=') ||
            lowerUrl.includes('/aclk') ||
            lowerUrl.includes('syndication') ||
            lowerUrl.includes('youtube.com/ads')
          ) return true;
          if (!a) return false;
          if (a.closest('[data-sf-ad="1"], ad-slot-renderer, ytm-ad-slot-renderer, ytd-ad-slot-renderer, ytm-promoted-video-renderer, ytd-promoted-video-renderer, ytm-promoted-sparkles-web-renderer, ytd-promoted-sparkles-web-renderer, ytm-in-feed-ad-layout-renderer, ytd-in-feed-ad-layout-renderer, ytm-compact-promoted-video-renderer, ytm-companion-ad-renderer, ytm-ad-overlay-renderer, ad-badge-view-model, feed-ad-metadata-view-model')) {
            return true;
          }
          const card = a.closest('ytm-rich-item-renderer, ytm-video-with-context-renderer, ytm-compact-video-renderer, ytm-reel-video-renderer, ytd-reel-video-renderer, ytm-shorts-lockup-view-model, ytd-rich-item-renderer, ytd-video-renderer, ytd-compact-video-renderer');
          if (card) {
            if (card.style && card.style.display === 'none') return true;
            if (card.querySelector('ad-badge-view-model, feed-ad-metadata-view-model, .ytp-ad-badge, [aria-label="Sponsored"], [aria-label="Ad"]')) {
              return true;
            }
            const badges = card.querySelectorAll('span, badge-shape, yt-formatted-string');
            for (const b of badges) {
              if (b.children.length > 0) continue;
              const t = (b.textContent || '').trim();
              if (t === 'Sponsored' || t.startsWith('Sponsored ·') || t.startsWith('Sponsored•') || t === 'Promoted' || t === 'Ad' || t === 'Sponsored ad') {
                return true;
              }
            }
          }
          return false;
        } catch (_) {
          return false;
        }
      }

      function reportRecommendedList(urls, isManual) {
        if (!window.AloneTubeBridge) return;
        const payload = JSON.stringify(urls);
        if (typeof window.AloneTubeBridge.onRecommendedVideosFoundWithMode === 'function') {
          window.AloneTubeBridge.onRecommendedVideosFoundWithMode(payload, !!isManual);
        } else if (typeof window.AloneTubeBridge.onRecommendedVideosFound === 'function') {
          window.AloneTubeBridge.onRecommendedVideosFound(payload);
        }
      }

      function scanRecommendedLinks(force) {
        if (!force && !window.__sfAutoDownloadRecommended) return;
        try {
          if (!window.AloneTubeBridge) return;
          window.__sfReportedAutoIds = window.__sfReportedAutoIds || new Set();
          const allowVideos = window.__sfAutoDownloadVideos !== false;
          const allowShorts = window.__sfAutoDownloadShorts !== false;
          if (!allowVideos && !allowShorts) {
            if (force) reportRecommendedList([], true);
            return;
          }
          const currentUrl = (location.href || '').split('#')[0];
          const currentId = extractYtId(currentUrl);
          const urls = [];
          if (force && currentId && !window.__sfAdActive && !isAdOrSponsoredAnchor(null, currentUrl)) {
            const currentIsShort = currentUrl.indexOf('/shorts/') !== -1;
            if ((currentIsShort && allowShorts) || (!currentIsShort && allowVideos)) {
              if (!window.__sfReportedAutoIds.has(currentId)) {
                window.__sfReportedAutoIds.add(currentId);
                urls.push(normalizeYtWatchUrl(currentUrl, currentId));
              }
            }
          }
          const anchors = Array.from(document.querySelectorAll('a[href*="/watch?"], a[href*="/shorts/"], a[href*="youtu.be/"]'));
          for (const a of anchors) {
            if (urls.length >= 100) break;
            const raw = a.href || a.getAttribute('href') || '';
            if (!raw) continue;
            if (isAdOrSponsoredAnchor(a, raw)) continue;
            const isShort = raw.indexOf('/shorts/') !== -1;
            if (isShort && !allowShorts) continue;
            if (!isShort && !allowVideos) continue;
            const id = extractYtId(raw);
            if (!id || (!force && id === currentId)) continue;
            if (window.__sfReportedAutoIds.has(id)) continue;
            window.__sfReportedAutoIds.add(id);
            urls.push(normalizeYtWatchUrl(raw, id));
          }
          // Non-YouTube website fallback: detect direct <video>, <source>, <audio>, and media links
          if (urls.length < 100 && (force || location.hostname.indexOf('youtube.com') === -1)) {
            const mediaExtRe = /\.(mp4|webm|m4v|mov|mkv|m4a|mp3|ogg|opus|aac|flac)(?:[?#]|$)/i;
            const mediaNodes = Array.from(document.querySelectorAll('video[src], video source[src], audio[src], audio source[src], a[href]'));
            for (const el of mediaNodes) {
              if (urls.length >= 100) break;
              const raw = el.currentSrc || el.src || el.href || el.getAttribute('src') || el.getAttribute('href') || '';
              if (!raw || raw.startsWith('blob:') || raw.startsWith('data:')) continue;
              if (!/^https?:\/\//i.test(raw)) continue;
              if (!mediaExtRe.test(raw) && el.tagName !== 'VIDEO' && el.tagName !== 'SOURCE') continue;
              if (el.tagName === 'A' && !mediaExtRe.test(raw)) continue;
              if (el.tagName === 'SOURCE' && !mediaExtRe.test(raw)) continue;
              if (el.tagName === 'VIDEO' && !mediaExtRe.test(raw)) continue;
              if (isAdOrSponsoredAnchor(el, raw)) continue;
              const cleanMedia = raw.split('#')[0];
              if (window.__sfReportedAutoIds.has(cleanMedia)) continue;
              window.__sfReportedAutoIds.add(cleanMedia);
              urls.push(cleanMedia);
            }
          }
          if (urls.length > 0 || force) {
            reportRecommendedList(urls, !!force);
          }
        } catch (_) {}
      }

      window.__sfForceScanRecommended = function() {
        window.__sfReportedAutoIds = new Set();
        scanRecommendedLinks(true);
      };

      syncAppChromeMode();
      applyPreferredQuality();
      reportPlayingState();
      forceUnmuteIfNotAd(false);

      if (!window.__sfLoopStarted) {
        window.__sfLoopStarted = true;
        document.addEventListener('play', (e) => {
          window.__sfUserPaused = false;
          if (e && e.target && e.target.tagName === 'VIDEO') {
            window.__sfLastActiveVideo = e.target;
          }
          reportPlayingState();
          forceUnmuteIfNotAd(false);
        }, true);
        document.addEventListener('playing', (e) => {
          window.__sfUserPaused = false;
          if (e && e.target && e.target.tagName === 'VIDEO') {
            window.__sfLastActiveVideo = e.target;
          }
          reportPlayingState();
          forceUnmuteIfNotAd(false);
        }, true);
        document.addEventListener('pause', (e) => {
          try {
            const target = e && e.target;
            const now = Date.now();
            const recentUserTap = (now - (window.__sfLastUserTapAt || 0)) < 1200;
            const docHidden = typeof window.__sfOrigDocHidden === 'function' ? window.__sfOrigDocHidden() : false;
            if (recentUserTap || (!docHidden && !window.__sfInPipMode && now >= (window.__sfBackgroundTransitionUntil || 0))) {
              window.__sfUserPaused = true;
            }
            const guardActive = !window.__sfUserPaused &&
              now >= (window.__sfAllowPauseUntil || 0) &&
              (window.__sfInPipMode || (window.__sfBackgroundPlay && (docHidden || now < (window.__sfBackgroundTransitionUntil || 0))));
            if (guardActive && target && target.tagName === 'VIDEO' && !target.ended && window.__sfWasPlayingBeforeFs) {
              [80, 260, 560].forEach(ms => {
                setTimeout(() => {
                  if (!window.__sfUserPaused && target.paused && !target.ended) {
                    target.play().catch(() => {});
                  }
                }, ms);
              });
            }
          } catch (_) {}
          reportPlayingState();
        }, true);
        document.addEventListener('ended', reportPlayingState, true);
        document.addEventListener('loadedmetadata', () => forceUnmuteIfNotAd(false), true);
        document.addEventListener('loadeddata', () => forceUnmuteIfNotAd(false), true);
        document.addEventListener('volumechange', () => {
          const player = document.querySelector('.html5-video-player');
          const adActive = !!(player && (player.classList.contains('ad-showing') || player.classList.contains('ad-interrupting')));
          if (!adActive) forceUnmuteIfNotAd(false);
        }, true);
        let scrollScanTimer = null;
        window.addEventListener('scroll', () => {
          if (!window.__sfAutoDownloadRecommended) return;
          if (scrollScanTimer) clearTimeout(scrollScanTimer);
          scrollScanTimer = setTimeout(scanRecommendedLinks, 700);
        }, { passive: true });

        let lastSlowTick = 0;
        let lastRecScan = 0;
        let adWasMuted = false;
        function getVideoUrlFromElement(el) {
          try {
            if (!el) return '';
            const card = el.closest(
              'ytm-video-with-context-renderer, ytm-compact-video-renderer, ytm-rich-item-renderer, ytm-playlist-video-renderer, ytm-reel-item-renderer, ytm-reel-video-renderer, ytd-video-renderer, ytd-compact-video-renderer, ytd-rich-item-renderer, ytd-reel-item-renderer, ytd-grid-video-renderer'
            );
            const scopes = card ? [card] : [el.parentElement || document];
            for (const sc of scopes) {
              if (!sc) continue;
              const links = sc.querySelectorAll('a[href*="/watch?"], a[href*="/watch/"], a[href*="/shorts/"]');
              for (const a of links) {
                const rawHref = a.getAttribute('href') || '';
                if (!rawHref) continue;
                const abs = new URL(rawHref, location.origin).href;
                if (abs.indexOf('/watch') !== -1 || abs.indexOf('/shorts/') !== -1) return abs;
              }
            }
          } catch (_) {}
          return '';
        }

        function closeActiveYouTubePopup(popup) {
          try {
            document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', keyCode: 27, bubbles: true }));
            const backdrop = document.querySelector('tp-yt-iron-overlay-backdrop.opened, .ytm-bottom-sheet-backdrop, c3-overlay');
            if (backdrop) backdrop.click();
            if (popup && popup.removeAttribute) {
              const dismiss = popup.querySelector('button[aria-label*="Close" i], button[aria-label*="Cancel" i]');
              if (dismiss) dismiss.click();
            }
          } catch (_) {}
        }

        function isMenuDarkTheme(el) {
          try {
            let cur = el;
            for (let i = 0; i < 6 && cur; i++) {
              const bg = getComputedStyle(cur).backgroundColor;
              const m = bg && bg.match(/rgba?\((\d+),\s*(\d+),\s*(\d+)(?:,\s*([\d.]+))?\)/);
              if (m) {
                const a = m[4] === undefined ? 1 : parseFloat(m[4]);
                if (a > 0.2) {
                  const lum = (parseInt(m[1], 10) * 299 + parseInt(m[2], 10) * 587 + parseInt(m[3], 10) * 114) / 1000;
                  return lum < 140;
                }
              }
              cur = cur.parentElement;
            }
          } catch (_) {}
          return true;
        }

        function makeDownloadMenuRow(label, subtitle, isDark, isPrimary, onTap) {
          const row = document.createElement('button');
          row.type = 'button';
          row.style.cssText = [
            'display:flex',
            'align-items:center',
            'gap:14px',
            'width:100%',
            'min-height:48px',
            'padding:10px 18px',
            'border:none',
            'background:transparent',
            'text-align:left',
            'font-family:Roboto,Arial,sans-serif',
            'font-size:15px',
            'font-weight:' + (isPrimary ? '600' : '500'),
            'color:' + (isDark ? '#f1f1f1' : '#0f0f0f'),
            'cursor:pointer',
            'box-sizing:border-box',
          ].join(';');

          const iconWrap = document.createElement('span');
          iconWrap.style.cssText = 'display:inline-flex;align-items:center;justify-content:center;width:24px;height:24px;flex-shrink:0;';
          const svg = document.createElementNS('http://www.w3.org/2000/svg', 'svg');
          svg.setAttribute('viewBox', '0 0 24 24');
          svg.setAttribute('width', '22');
          svg.setAttribute('height', '22');
          svg.setAttribute('fill', isPrimary ? (isDark ? '#ff8a80' : '#cc0000') : (isDark ? '#90caf9' : '#065fd4'));
          const path = document.createElementNS('http://www.w3.org/2000/svg', 'path');
          if (isPrimary) {
            path.setAttribute('d', 'M5 20h14v-2H5v2zM19 9h-4V3H9v6H5l7 7 7-7z');
          } else {
            path.setAttribute('d', 'M12 2C6.48 2 2 6.48 2 12s4.48 10 10 10 10-4.48 10-10S17.52 2 12 2zm-1 17.93c-3.95-.49-7-3.85-7-7.93 0-.62.08-1.21.21-1.79L9 15v1c0 1.1.9 2 2 2v1.93zm6.9-2.54c-.26-.81-1-1.39-1.9-1.39h-1v-3c0-.55-.45-1-1-1H8v-2h2c.55 0 1-.45 1-1V7h2c1.1 0 2-.9 2-2v-.41c2.93 1.19 5 4.06 5 7.41 0 2.08-.8 3.97-2.1 5.39z');
          }
          svg.appendChild(path);
          iconWrap.appendChild(svg);

          const textWrap = document.createElement('span');
          textWrap.style.cssText = 'display:flex;flex-direction:column;min-width:0;flex:1;';
          const titleEl = document.createElement('span');
          titleEl.textContent = label;
          titleEl.style.cssText = 'white-space:nowrap;overflow:hidden;text-overflow:ellipsis;';
          textWrap.appendChild(titleEl);
          if (subtitle) {
            const subEl = document.createElement('span');
            subEl.textContent = subtitle;
            subEl.style.cssText = 'font-size:11px;opacity:0.68;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;';
            textWrap.appendChild(subEl);
          }

          row.appendChild(iconWrap);
          row.appendChild(textWrap);
          row.addEventListener('click', (ev) => {
            ev.preventDefault();
            ev.stopPropagation();
            onTap();
          }, true);
          return row;
        }

        function resolveFallbackVideoUrl() {
          if (window.__sfLastMenuVideoUrl) return window.__sfLastMenuVideoUrl;
          if (location.pathname.indexOf('/watch') === 0 || location.pathname.indexOf('/shorts/') === 0) {
            return location.href;
          }
          return '';
        }

        function injectBottomSheetDownloadOptions() {
          try {
            if (!window.AloneTubeBridge) return;
            const sites = Array.isArray(window.__sfCustomDownloadSites) ? window.__sfCustomDownloadSites : [];
            const sitesSig = JSON.stringify(sites);
            const popups = document.querySelectorAll(
              'ytm-menu-popup-renderer, tp-yt-paper-dialog, ytm-bottom-sheet-renderer, .bottom-sheet-menu-content, ytm-action-sheet-renderer, [role="dialog"], [role="menu"]'
            );
            for (const popup of popups) {
              const rect = popup.getBoundingClientRect ? popup.getBoundingClientRect() : null;
              if (!rect || rect.width < 120 || rect.height < 80) continue;
              const style = getComputedStyle(popup);
              if (style.display === 'none' || style.visibility === 'hidden' || style.opacity === '0') continue;
              const text = (popup.innerText || '').toLowerCase();
              const looksLikeVideoMenu =
                text.includes('watch later') ||
                text.includes('save to playlist') ||
                text.includes('not interested') ||
                text.includes("don't recommend") ||
                text.includes('add to queue') ||
                (text.includes('share') && text.includes('save'));
              if (!looksLikeVideoMenu) continue;

              const targetUrl = resolveFallbackVideoUrl();
              if (!targetUrl) continue;

              const existing = popup.querySelector('[data-sf-dl-injected="1"]');
              if (existing && existing.getAttribute('data-sf-sites-sig') === sitesSig && existing.getAttribute('data-sf-target-url') === targetUrl) {
                continue;
              }
              if (existing) existing.remove();

              const listHost =
                popup.querySelector('tp-yt-paper-listbox, [role="listbox"], .menu-item-button')?.parentElement ||
                popup.querySelector('ytm-menu-service-item-renderer, ytm-menu-navigation-item-renderer, ytd-menu-service-item-renderer')?.parentElement ||
                popup.querySelector('.bottom-sheet-menu-content, .menu-content') ||
                popup;

              const isDark = isMenuDarkTheme(popup);
              const wrap = document.createElement('div');
              wrap.setAttribute('data-sf-dl-injected', '1');
              wrap.setAttribute('data-sf-sites-sig', sitesSig);
              wrap.setAttribute('data-sf-target-url', targetUrl);
              wrap.style.cssText = 'width:100%;border-bottom:1px solid ' + (isDark ? 'rgba(255,255,255,0.12)' : 'rgba(0,0,0,0.10)') + ';margin-bottom:4px;padding:4px 0;';

              wrap.appendChild(
                makeDownloadMenuRow(
                  'Download',
                  'AloneTube • Choose quality or audio',
                  isDark,
                  true,
                  () => {
                    closeActiveYouTubePopup(popup);
                    try { window.AloneTubeBridge.onManualDownloadClicked(targetUrl); } catch (_) {}
                  }
                )
              );

              for (const s of sites) {
                if (!s || !s.id || !s.name) continue;
                wrap.appendChild(
                  makeDownloadMenuRow(
                    'Download via ' + String(s.name),
                    'Opens in ad-free browser',
                    isDark,
                    false,
                    () => {
                      closeActiveYouTubePopup(popup);
                      try { window.AloneTubeBridge.onCustomSiteClicked(String(s.id), targetUrl); } catch (_) {}
                    }
                  )
                );
              }

              if (listHost.firstChild) {
                listHost.insertBefore(wrap, listHost.firstChild);
              } else {
                listHost.appendChild(wrap);
              }
            }
          } catch (_) {}
        }

        if (!window.__sfMenuCaptureBound) {
          window.__sfMenuCaptureBound = true;
          document.addEventListener('click', (ev) => {
            try {
              const target = ev.target;
              if (!target || !target.closest) return;
              const menuBtn = target.closest(
                'button[aria-label*="more" i], button[aria-label*="action" i], button[aria-label*="menu" i], .media-item-menu button, ytm-menu-renderer button, .ytm-menu-renderer, ytd-menu-renderer button'
              );
              if (menuBtn) {
                const found = getVideoUrlFromElement(menuBtn);
                if (found) {
                  window.__sfLastMenuVideoUrl = found;
                } else if (location.pathname.indexOf('/watch') === 0 || location.pathname.indexOf('/shorts/') === 0) {
                  window.__sfLastMenuVideoUrl = location.href;
                }
                setTimeout(injectBottomSheetDownloadOptions, 120);
                setTimeout(injectBottomSheetDownloadOptions, 350);
              }
            } catch (_) {}
          }, true);
        }

        setInterval(() => {
          try {
            const player = document.querySelector('#shorts-player, .html5-video-player');
            const adActive = !!(player && (player.classList.contains('ad-showing') || player.classList.contains('ad-interrupting')));
            window.__sfAdActive = adActive;
            if (window.__sfBlockAds) {
              const skipBtn = document.querySelector('.ytp-ad-skip-button, .ytp-skip-ad-button, .ytp-ad-skip-button-modern, .ytp-ad-skip-button-slot button');
              if (skipBtn) skipBtn.click();
              const video = getActiveVideo() || document.querySelector('video');
              if (adActive && video) {
                if (!adWasMuted && !video.muted) {
                  adWasMuted = true;
                  video.muted = true;
                }
                if (video.playbackRate < 16) video.playbackRate = 16;
                if (isFinite(video.duration) && video.duration > 0.25 && video.currentTime < video.duration - 0.15) {
                  video.currentTime = video.duration - 0.1;
                }
                if (!window.__sfUserPaused) video.play().catch(() => {});
                if (location.pathname.indexOf('/shorts') === 0) {
                  skipSponsoredShortIfActive(video.closest('ytm-reel-video-renderer, ytd-reel-video-renderer'));
                }
              } else if (adWasMuted && video) {
                adWasMuted = false;
                video.muted = false;
                if (video.playbackRate > 4) video.playbackRate = 1;
              }
            }
            if (!adActive) {
              forceUnmuteIfNotAd(false);
            }
            syncAppChromeMode();
            reportPlayingState();
            injectBottomSheetDownloadOptions();
            const now = Date.now();
            if (now - lastSlowTick > 1400) {
              lastSlowTick = now;
              removeSponsoredAds();
              if (window.__sfDisableAutoplay) {
                const autoBtn = document.querySelector('.ytm-autonav-toggle-button-container[aria-pressed="true"], button.ytp-button[data-tooltip-target-id="ytp-autonav-toggle-button"][aria-checked="true"]');
                if (autoBtn) autoBtn.click();
              }
              if ((window.__sfBlockedKeywords || []).length > 0) {
                applyKeywordBlocklist();
              }
              if (window.__sfLastQualityUrl !== location.href) {
                window.__sfLastQualityUrl = location.href;
                applyPreferredQuality();
              }
            }
            if (now - lastRecScan > 2500) {
              lastRecScan = now;
              scanRecommendedLinks();
            }
          } catch (_) {}
        }, 300);
        setTimeout(removeSponsoredAds, 500);
        setTimeout(scanRecommendedLinks, 900);
        setTimeout(injectBottomSheetDownloadOptions, 400);
      } else {
        applyKeywordBlocklist();
        scanRecommendedLinks();
      }
    })();
    """.trimIndent()
}

private fun buildCustomSitesJson(sites: List<com.example.streamforge.model.CustomDownloadSite>): String {
    val arr = JSONArray()
    sites.filter { it.useForManual }.forEach { s ->
        arr.put(
            JSONObject()
                .put("id", s.id)
                .put("name", s.name.take(40)),
        )
    }
    return arr.toString()
}

private fun normalizeUrlForCompare(raw: String?): String {
    if (raw.isNullOrBlank()) return ""
    return raw.substringBefore('#').trimEnd('/')
}

@Suppress("DEPRECATION")
fun hideSystemBarsForImmersive(window: Window) {
    WindowCompat.setDecorFitsSystemWindows(window, false)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        val lp = window.attributes
        lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        window.attributes = lp
    }
    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    } else {
        window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                or View.SYSTEM_UI_FLAG_FULLSCREEN
                or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            )
    }
}

@Suppress("DEPRECATION")
fun showSystemBarsAfterImmersive(window: Window) {
    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        WindowCompat.getInsetsController(window, window.decorView)
            .show(WindowInsetsCompat.Type.systemBars())
    } else {
        window.clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_VISIBLE
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun AdFreeYouTubeWebView(
    targetUrl: String,
    homeUrl: String = YOUTUBE_MOBILE_HOME_URL,
    isMusicMode: Boolean = false,
    preferences: AppPreferences,
    adBlockInterceptor: AdBlockInterceptor,
    reloadToken: Int,
    commandEvent: WebCommandEvent? = null,
    onAdBlocked: () -> Unit,
    onUrlChanged: (String) -> Unit,
    onOpenCustomDownload: (String) -> Unit,
    onSaveCookies: () -> Unit,
    onEnterPip: (() -> Unit)? = null,
    onOpenInAppPlayer: ((String) -> Unit)? = null,
    onPlaybackStateChanged: ((Boolean) -> Unit)? = null,
    onPlaybackContextChanged: ((playing: Boolean, isWatchOrShort: Boolean, isShort: Boolean) -> Unit)? = null,
    onVideoOpenedForAutoDownload: ((String) -> Unit)? = null,
    onRecommendedVideosFound: ((List<String>) -> Unit)? = null,
    customDownloadSites: List<com.example.streamforge.model.CustomDownloadSite> = emptyList(),
    onOpenCustomDownloadSite: ((siteId: String, mediaUrl: String) -> Unit)? = null,
    isInPip: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val activity = context as? Activity

    var webViewRef by remember { mutableStateOf<BackgroundWebView?>(null) }
    var currentUrl by remember { mutableStateOf(targetUrl) }
    var loadProgress by remember { mutableIntStateOf(0) }
    var canGoBack by remember { mutableStateOf(false) }

    // Full-screen HTML5 custom view hosted in Activity window via FullscreenOverlayHost
    var customFullscreenView by remember { mutableStateOf<View?>(null) }
    var customFullscreenCallback by remember { mutableStateOf<WebChromeClient.CustomViewCallback?>(null) }
    var previousOrientation by remember { mutableIntStateOf(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED) }
    var isVideoPlaying by remember { mutableStateOf(false) }
    var isLongVideoContext by remember { mutableStateOf(false) }
    var lastDesktopSite by remember { mutableStateOf(preferences.desktopSite) }
    var lastReloadToken by remember { mutableIntStateOf(reloadToken) }
    var lastRequestedUrl by remember { mutableStateOf(targetUrl) }
    var lastVideoId by remember { mutableStateOf("") }
    var webViewGeneration by remember { mutableIntStateOf(0) }

    fun extractVideoId(url: String?): String {
        if (url.isNullOrBlank()) return ""
        return runCatching {
            val uri = Uri.parse(url)
            val path = uri.path.orEmpty()
            if (path.startsWith("/shorts/")) {
                path.removePrefix("/shorts/").substringBefore('/')
            } else {
                uri.getQueryParameter("v").orEmpty()
            }
        }.getOrDefault("")
    }

    fun resetUserPausedIfNewVideo(url: String?, view: WebView?) {
        val vid = extractVideoId(url)
        if (vid.isNotEmpty() && vid != lastVideoId) {
            lastVideoId = vid
            view?.evaluateJavascript("window.__sfUserPaused = false; window.__sfAllowPauseUntil = 0;", null)
        }
    }

    fun exitFullscreen(restoreBars: Boolean = true) {
        val callback = customFullscreenCallback
        customFullscreenView = null
        customFullscreenCallback = null
        FullscreenOverlayHost.clear()
        callback?.onCustomViewHidden()
        activity?.let { act ->
            act.requestedOrientation = previousOrientation
            val isLandscape = act.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
            if (restoreBars && !isLandscape) {
                showSystemBarsAfterImmersive(act.window)
            } else if (restoreBars && !isVideoPlaying) {
                showSystemBarsAfterImmersive(act.window)
            }
        }
        webViewRef?.let { wv ->
            listOf(120L, 350L).forEach { delayMs ->
                wv.postDelayed({
                    wv.evaluateJavascript("if (!window.__sfUserPaused && window.__sfResumeIfWasPlaying) window.__sfResumeIfWasPlaying();", null)
                }, delayMs)
            }
        }
    }

    LaunchedEffect(isInPip, webViewRef) {
        val wv = webViewRef
        wv?.inPipMode = isInPip
        if (isInPip) {
            // Keep customFullscreenView mounted in the Activity window during PiP so the hardware
            // video surface never detaches or flashes black. Only apply safe PiP CSS when inline.
            wv?.resumeTimers()
            if (customFullscreenView == null) {
                val delays = listOf(0L, 120L, 350L, 700L)
                delays.forEach { d ->
                    if (d > 0L) delay(d)
                    wv?.evaluateJavascript("if (window.__sfSetPipMode) window.__sfSetPipMode(true);", null)
                }
            }
        } else {
            wv?.evaluateJavascript("if (window.__sfSetPipMode) window.__sfSetPipMode(false);", null)
        }
    }

    fun applyEarlyShield(view: WebView?, url: String?) {
        val host = runCatching { Uri.parse(url.orEmpty()).host.orEmpty().lowercase() }.getOrDefault("")
        if (host.endsWith("youtube.com")) {
            view?.evaluateJavascript(buildEarlyShieldJs(preferences), null)
        } else if (preferences.adBlockEnabled && host.isNotBlank()) {
            view?.evaluateJavascript(buildBraveShieldsJs(), null)
        }
    }

    fun applyStyleScript(view: WebView?) {
        val host = runCatching { Uri.parse(view?.url.orEmpty()).host.orEmpty().lowercase() }.getOrDefault("")
        if (host.endsWith("youtube.com")) {
            view?.evaluateJavascript(buildEarlyShieldJs(preferences), null)
            val js = buildNouTubeInjectionJs(preferences, isMusicMode, customDownloadSites)
            view?.evaluateJavascript(js, null)
        } else if (preferences.adBlockEnabled && host.isNotBlank()) {
            view?.evaluateJavascript(buildBraveShieldsJs(), null)
        }
    }

    fun notifyVideoUrlIfWatch(url: String?) {
        if (url.isNullOrBlank()) return
        if (url.contains("/watch?v=") || url.contains("/shorts/")) {
            onVideoOpenedForAutoDownload?.invoke(url)
        }
    }

    // React live to any preference changes (distraction-free, CSS, blocklist, zoom, desktop UA, cache mode, max quality)
    LaunchedEffect(preferences) {
        val wv = webViewRef ?: return@LaunchedEffect
        wv.backgroundPlayEnabled = preferences.backgroundPlayEnabled
        wv.settings.textZoom = preferences.textZoomPercent.coerceIn(75, 150)
        wv.settings.cacheMode = if (preferences.offlineModeEnabled) {
            WebSettings.LOAD_CACHE_ELSE_NETWORK
        } else {
            WebSettings.LOAD_DEFAULT
        }

        val wantDesktop = isMusicMode || preferences.desktopSite
        if (lastDesktopSite != preferences.desktopSite) {
            lastDesktopSite = preferences.desktopSite
            wv.settings.userAgentString = if (wantDesktop) DESKTOP_USER_AGENT else WebSettings.getDefaultUserAgent(context)
            wv.reload()
        } else {
            applyStyleScript(wv)
        }
    }

    LaunchedEffect(customDownloadSites, webViewRef) {
        val wv = webViewRef ?: return@LaunchedEffect
        val json = buildCustomSitesJson(customDownloadSites)
        wv.evaluateJavascript("window.__sfCustomDownloadSites = $json;", null)
    }

    // React to compact toolbar / overflow menu browser commands
    LaunchedEffect(commandEvent?.id) {
        val cmd = commandEvent ?: return@LaunchedEffect
        val wv = webViewRef ?: return@LaunchedEffect
        when (cmd.type) {
            WebCommandType.BACK -> if (wv.canGoBack()) wv.goBack()
            WebCommandType.FORWARD -> if (wv.canGoForward()) wv.goForward()
            WebCommandType.RELOAD -> wv.reload()
            WebCommandType.HOME -> wv.loadUrl(homeUrl)
            WebCommandType.PAUSE_MEDIA -> {
                wv.evaluateJavascript(
                    "window.__sfUserPaused = true; window.__sfAllowPauseUntil = Date.now() + 1200; (function(){document.querySelectorAll('video,audio').forEach(m=>{try{m.pause();}catch(_){}});})();",
                    null,
                )
            }
            WebCommandType.TOGGLE_PLAY_PAUSE -> {
                wv.evaluateJavascript(
                    "if (window.__sfTogglePlayPause) { window.__sfTogglePlayPause(); } else { (function(){const v=document.querySelector('video'); if(v){ if(v.paused) v.play().catch(()=>{}); else v.pause(); }})(); }",
                    null,
                )
            }
            WebCommandType.NEXT_SHORT -> {
                wv.evaluateJavascript("if (window.__sfNextShort) window.__sfNextShort();", null)
            }
            WebCommandType.PREV_SHORT -> {
                wv.evaluateJavascript("if (window.__sfPrevShort) window.__sfPrevShort();", null)
            }
            WebCommandType.SEEK_BACK_5 -> {
                wv.evaluateJavascript("if (window.__sfSeekBy) window.__sfSeekBy(-5);", null)
            }
            WebCommandType.SEEK_BACK_10 -> {
                wv.evaluateJavascript("if (window.__sfSeekBy) window.__sfSeekBy(-10);", null)
            }
            WebCommandType.SEEK_BACK_15 -> {
                wv.evaluateJavascript("if (window.__sfSeekBy) window.__sfSeekBy(-15);", null)
            }
            WebCommandType.SEEK_FORWARD_5 -> {
                wv.evaluateJavascript("if (window.__sfSeekBy) window.__sfSeekBy(5);", null)
            }
            WebCommandType.SEEK_FORWARD_10 -> {
                wv.evaluateJavascript("if (window.__sfSeekBy) window.__sfSeekBy(10);", null)
            }
            WebCommandType.SEEK_FORWARD_15 -> {
                wv.evaluateJavascript("if (window.__sfSeekBy) window.__sfSeekBy(15);", null)
            }
            WebCommandType.RESUME_IF_ACTIVE -> {
                wv.resumeTimers()
                wv.evaluateJavascript(
                    "if (window.__sfBackgroundTransitionUntil !== undefined) window.__sfBackgroundTransitionUntil = Date.now() + 3000; if (window.__sfResumeIfWasPlaying) window.__sfResumeIfWasPlaying();",
                    null,
                )
            }
            WebCommandType.SCAN_RECOMMENDED -> {
                val en = preferences.autoOfflineDownloadEnabled && !preferences.offlineModeEnabled && !isMusicMode
                val av = preferences.autoDownloadVideos
                val ash = preferences.autoDownloadShorts
                wv.evaluateJavascript(
                    "window.__sfAutoDownloadRecommended = $en; window.__sfAutoDownloadVideos = $av; window.__sfAutoDownloadShorts = $ash; if (window.__sfForceScanRecommended) window.__sfForceScanRecommended();",
                    null,
                )
            }
        }
    }

    // External navigation trigger — strictly guarded so WebView SPA redirects never cause 2-3x reloads
    LaunchedEffect(targetUrl, reloadToken) {
        val wv = webViewRef ?: return@LaunchedEffect
        val isNewReload = reloadToken != lastReloadToken
        val targetNorm = normalizeUrlForCompare(targetUrl)
        val lastNorm = normalizeUrlForCompare(lastRequestedUrl)
        val wvNorm = normalizeUrlForCompare(wv.url)
        val isNewExternalUrl = targetNorm.isNotEmpty() && targetNorm != lastNorm && targetNorm != wvNorm
        if ((isNewReload || isNewExternalUrl) && targetUrl.isNotBlank() && SourceDetector.isSafeWebUrl(targetUrl)) {
            lastReloadToken = reloadToken
            lastRequestedUrl = targetUrl
            if (isNewReload && targetNorm == wvNorm) {
                wv.reload()
            } else {
                wv.loadUrl(targetUrl)
            }
        }
    }

    BackHandler(enabled = customFullscreenView != null || canGoBack) {
        if (customFullscreenView != null) {
            exitFullscreen()
        } else {
            webViewRef?.goBack()
        }
    }

    val isSensitiveLoginPage = remember(currentUrl) {
        val host = runCatching { Uri.parse(currentUrl).host.orEmpty().lowercase() }.getOrDefault("")
        host == "accounts.google.com" || host.endsWith(".accounts.google.com")
    }

    DisposableEffect(activity, isSensitiveLoginPage) {
        if (isSensitiveLoginPage) {
            ScreenPrivacyGuard.acquire(activity)
        }
        onDispose {
            if (isSensitiveLoginPage) {
                ScreenPrivacyGuard.release(activity)
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            if (customFullscreenView != null) exitFullscreen()
            onSaveCookies()
            webViewRef?.let { ActiveWebViewController.unregister(isMusicMode, it) }
            webViewRef?.stopLoading()
            webViewRef?.destroy()
            webViewRef = null
        }
    }

    val accent = if (isMusicMode) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error

    // Pure full-bleed YouTube surface just like NouTube!
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        key(webViewGeneration) {
            AndroidView(
                factory = { ctx ->
                    BackgroundWebView(ctx).apply {
                        this.backgroundPlayEnabled = preferences.backgroundPlayEnabled
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT,
                        )
                    settings.apply {
                        javaScriptEnabled = true
                        domStorageEnabled = true
                        mediaPlaybackRequiresUserGesture = false
                        allowFileAccess = false
                        allowContentAccess = false
                        saveFormData = false
                        setGeolocationEnabled(false)
                        mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                        cacheMode = if (preferences.offlineModeEnabled) {
                            WebSettings.LOAD_CACHE_ELSE_NETWORK
                        } else {
                            WebSettings.LOAD_DEFAULT
                        }
                        loadWithOverviewMode = true
                        useWideViewPort = true
                        setSupportMultipleWindows(false)
                        textZoom = preferences.textZoomPercent.coerceIn(75, 150)
                        if (isMusicMode || preferences.desktopSite) {
                            userAgentString = DESKTOP_USER_AGENT
                        }
                    }
                    val webViewInstance = this
                    addJavascriptInterface(
                        object {
                            @JavascriptInterface
                            fun onPlaybackStateChanged(playing: Boolean) {
                                post {
                                    isVideoPlaying = playing
                                    onPlaybackStateChanged?.invoke(playing)
                                }
                            }

                            @JavascriptInterface
                            fun onPlaybackContextChanged(playing: Boolean, isWatchOrShort: Boolean, isShort: Boolean) {
                                post {
                                    isVideoPlaying = playing
                                    isLongVideoContext = isWatchOrShort && !isShort
                                    if (customFullscreenView != null) {
                                        FullscreenOverlayHost.isVideoPlaying = playing
                                        FullscreenOverlayHost.isLongVideoContext = isWatchOrShort && !isShort
                                        FullscreenOverlayHost.isShortUrl = isShort
                                    }
                                    ActiveWebViewController.notifyPlayback(playing, isWatchOrShort, isShort)
                                    onPlaybackStateChanged?.invoke(playing)
                                    onPlaybackContextChanged?.invoke(playing, isWatchOrShort, isShort)
                                }
                            }

                            @JavascriptInterface
                            fun onRecommendedVideosFound(jsonArray: String) {
                                onRecommendedVideosFoundWithMode(jsonArray, false)
                            }

                            @JavascriptInterface
                            fun onRecommendedVideosFoundWithMode(jsonArray: String, isManual: Boolean) {
                                val parsed = runCatching {
                                    val arr = JSONArray(jsonArray)
                                    buildList {
                                        for (i in 0 until arr.length()) {
                                            val u = arr.optString(i).trim()
                                            if (SourceDetector.isSafeWebUrl(u)) add(u)
                                        }
                                    }
                                }.getOrDefault(emptyList())
                                if (parsed.isNotEmpty() || isManual) {
                                    post { onRecommendedVideosFound?.invoke(parsed) }
                                }
                            }

                            @JavascriptInterface
                            fun onManualDownloadClicked(rawUrl: String) {
                                val u = rawUrl.trim()
                                if (SourceDetector.isSafeWebUrl(u)) {
                                    post { onOpenCustomDownload(u) }
                                }
                            }

                            @JavascriptInterface
                            fun onCustomSiteClicked(siteId: String, rawUrl: String) {
                                val id = siteId.trim()
                                val u = rawUrl.trim()
                                if (id.isNotBlank() && SourceDetector.isSafeWebUrl(u)) {
                                    post { onOpenCustomDownloadSite?.invoke(id, u) }
                                }
                            }
                        },
                        "AloneTubeBridge",
                    )
                    CookieManager.getInstance().apply {
                        setAcceptCookie(true)
                        setAcceptThirdPartyCookies(webViewInstance, true)
                    }
                    webChromeClient = object : WebChromeClient() {
                        override fun onProgressChanged(view: WebView?, newProgress: Int) {
                            loadProgress = newProgress
                        }

                        override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                            if (view == null) return
                            if (customFullscreenView != null) {
                                callback?.onCustomViewHidden()
                                return
                            }
                            val activeUrl = currentUrl.lowercase()
                            val isShort = activeUrl.contains("/shorts/")
                            val isWatch = activeUrl.contains("/watch")
                            if (isShort) {
                                isLongVideoContext = false
                            } else if (isWatch) {
                                isLongVideoContext = true
                            }
                            customFullscreenView = view
                            customFullscreenCallback = callback
                            FullscreenOverlayHost.show(
                                view = view,
                                isLongVideo = isLongVideoContext && !isShort,
                                isShort = isShort,
                                playing = isVideoPlaying,
                                onExit = { exitFullscreen() },
                            )
                            activity?.let { act ->
                                previousOrientation = act.requestedOrientation
                                if (!isShort) {
                                    act.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                                }
                                act.window.decorView.postDelayed({
                                    val isLand = act.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
                                    if (isLand && !isInPip) {
                                        hideSystemBarsForImmersive(act.window)
                                    } else {
                                        showSystemBarsAfterImmersive(act.window)
                                    }
                                }, 80L)
                            }
                        }

                        override fun onHideCustomView() {
                            exitFullscreen()
                        }
                    }
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(
                            view: WebView?,
                            request: WebResourceRequest?,
                        ): Boolean {
                            val url = request?.url?.toString().orEmpty()
                            if (!SourceDetector.isSafeWebUrl(url)) return true
                            if (preferences.adBlockEnabled) {
                                val originHost = runCatching { Uri.parse(view?.url.orEmpty()).host }.getOrNull()
                                if (adBlockInterceptor.isKnownAdNavigation(url, originHost)) {
                                    onAdBlocked()
                                    return true
                                }
                            }
                            return false
                        }

                        override fun shouldInterceptRequest(
                            view: WebView?,
                            request: WebResourceRequest?,
                        ): WebResourceResponse? {
                            if (!preferences.adBlockEnabled) return null
                            val url = request?.url?.toString().orEmpty()
                            if (url.isBlank()) return null

                            val lower = url.lowercase()
                            val matchesYtAd = YOUTUBE_AD_PATH_PATTERNS.any { lower.contains(it) }
                            val (interceptorBlocked, _) = adBlockInterceptor.inspectUrl(url)
                            if (matchesYtAd || interceptorBlocked) {
                                onAdBlocked()
                                return WebResourceResponse(
                                    "text/plain",
                                    "utf-8",
                                    204,
                                    "Blocked",
                                    emptyMap(),
                                    ByteArrayInputStream(ByteArray(0)),
                                )
                            }
                            return null
                        }

                        override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                            if (url != null) {
                                lastRequestedUrl = url
                                currentUrl = url
                                onUrlChanged(url)
                                resetUserPausedIfNewVideo(url, view)
                            }
                            applyEarlyShield(view, url)
                            canGoBack = view?.canGoBack() == true
                        }

                        override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                            super.doUpdateVisitedHistory(view, url, isReload)
                            if (url != null) {
                                lastRequestedUrl = url
                                currentUrl = url
                                onUrlChanged(url)
                                if (!isReload) {
                                    resetUserPausedIfNewVideo(url, view)
                                    notifyVideoUrlIfWatch(url)
                                }
                            }
                            applyEarlyShield(view, url)
                            canGoBack = view?.canGoBack() == true
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            if (url != null) {
                                lastRequestedUrl = url
                                currentUrl = url
                                onUrlChanged(url)
                                notifyVideoUrlIfWatch(url)
                            }
                            canGoBack = view?.canGoBack() == true
                            applyStyleScript(view)
                            onSaveCookies()
                        }

                        override fun onRenderProcessGone(
                            view: WebView?,
                            detail: RenderProcessGoneDetail?,
                        ): Boolean {
                            if (customFullscreenView != null) exitFullscreen()
                            runCatching {
                                (view?.parent as? ViewGroup)?.removeView(view)
                                view?.stopLoading()
                                view?.destroy()
                            }
                            if (webViewRef === view) {
                                webViewRef = null
                            }
                            webViewGeneration += 1
                            return true
                        }
                    }
                    setDownloadListener { downloadUrl, _, _, _, _ ->
                        if (SourceDetector.isSafeWebUrl(downloadUrl)) {
                            onOpenCustomDownload(downloadUrl)
                        }
                    }
                    webViewRef = this
                    ActiveWebViewController.register(isMusicMode, this)
                    loadUrl(targetUrl)
                }
            },
            update = { view ->
                webViewRef = view
                ActiveWebViewController.register(isMusicMode, view)
                view.backgroundPlayEnabled = preferences.backgroundPlayEnabled
            },
            modifier = Modifier
                .fillMaxSize()
                .testTag(if (isMusicMode) "music_adfree_webview" else "yt_adfree_webview"),
            )
        }

        // Subtle razor-thin loading bar at the very top (hidden in PiP)
        if (!isInPip && loadProgress in 1..99) {
            LinearProgressIndicator(
                progress = { loadProgress / 100f },
                color = accent,
                trackColor = Color.Transparent,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
                    .align(Alignment.TopCenter),
            )
        }
    }
}

/**
 * Full-screen HTML5 video overlay rendered inside the Activity's own window so PiP captures
 * live video frames without black screens and landscape immersive bars stay hidden reliably.
 */
@Composable
fun ActivityFullscreenVideoOverlay(
    isInPip: Boolean,
    modifier: Modifier = Modifier,
) {
    val fsView = FullscreenOverlayHost.activeView ?: return
    val isLocked = FullscreenOverlayHost.isLocked
    val showUnlockPill = FullscreenOverlayHost.showUnlockPill
    val unlockRevealCounter = FullscreenOverlayHost.unlockRevealCounter
    val showLockButton = !isInPip &&
        !isLocked &&
        FullscreenOverlayHost.isVideoPlaying &&
        FullscreenOverlayHost.isLongVideoContext &&
        !FullscreenOverlayHost.isShortUrl

    LaunchedEffect(isLocked, unlockRevealCounter) {
        if (isLocked && FullscreenOverlayHost.showUnlockPill) {
            delay(3500L)
            FullscreenOverlayHost.showUnlockPill = false
        }
    }

    BackHandler(enabled = !isInPip) {
        if (isLocked) {
            FullscreenOverlayHost.showUnlockPill = true
            FullscreenOverlayHost.unlockRevealCounter += 1
        } else {
            FullscreenOverlayHost.requestExit()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        AndroidView(
            factory = { ctx ->
                FrameLayout(ctx).apply {
                    (fsView.parent as? ViewGroup)?.removeView(fsView)
                    addView(
                        fsView,
                        FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT,
                        ),
                    )
                }
            },
            update = { container ->
                if (container.childCount == 0 || container.getChildAt(0) !== fsView) {
                    container.removeAllViews()
                    (fsView.parent as? ViewGroup)?.removeView(fsView)
                    container.addView(
                        fsView,
                        FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT,
                        ),
                    )
                }
            },
            modifier = Modifier.fillMaxSize(),
        )

        if (!isInPip && isLocked) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                if (event.changes.any { it.pressed && !it.previousPressed }) {
                                    FullscreenOverlayHost.showUnlockPill = true
                                    FullscreenOverlayHost.unlockRevealCounter += 1
                                }
                                event.changes.forEach { it.consume() }
                            }
                        }
                    },
            )
            AnimatedVisibility(
                visible = showUnlockPill,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 18.dp),
            ) {
                Surface(
                    onClick = {
                        FullscreenOverlayHost.isLocked = false
                        FullscreenOverlayHost.showUnlockPill = false
                    },
                    color = Color.Black.copy(alpha = 0.86f),
                    shape = RoundedCornerShape(999.dp),
                    tonalElevation = 6.dp,
                    shadowElevation = 6.dp,
                    modifier = Modifier.testTag("fullscreen_unlock_button"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.LockOpen,
                            contentDescription = "Unlock screen",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = "Locked • Tap to Unlock",
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White,
                        )
                    }
                }
            }
        } else if (showLockButton) {
            IconButton(
                onClick = {
                    FullscreenOverlayHost.isLocked = true
                    FullscreenOverlayHost.showUnlockPill = true
                    FullscreenOverlayHost.unlockRevealCounter += 1
                },
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 12.dp, end = 12.dp)
                    .testTag("fullscreen_lock_button"),
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .background(
                            color = Color.Black.copy(alpha = 0.58f),
                            shape = CircleShape,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Lock,
                        contentDescription = "Lock screen during playback",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

