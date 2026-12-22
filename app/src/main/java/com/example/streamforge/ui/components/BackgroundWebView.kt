package com.example.streamforge.ui.components

import android.content.Context
import android.view.View
import android.webkit.WebView

/**
 * Custom WebView supporting NouTube-style background audio/video playback by
 * ignoring window visibility transitions when backgroundPlayEnabled is active.
 */
class BackgroundWebView(context: Context) : WebView(context) {

    @Volatile
    var backgroundPlayEnabled: Boolean = true

    override fun onWindowVisibilityChanged(visibility: Int) {
        if (backgroundPlayEnabled && (visibility == View.GONE || visibility == View.INVISIBLE)) {
            super.onWindowVisibilityChanged(View.VISIBLE)
        } else {
            super.onWindowVisibilityChanged(visibility)
        }
    }

    override fun dispatchWindowVisibilityChanged(visibility: Int) {
        if (backgroundPlayEnabled && (visibility == View.GONE || visibility == View.INVISIBLE)) {
            super.dispatchWindowVisibilityChanged(View.VISIBLE)
        } else {
            super.dispatchWindowVisibilityChanged(visibility)
        }
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        if (backgroundPlayEnabled && (visibility == View.GONE || visibility == View.INVISIBLE)) {
            super.onVisibilityChanged(changedView, View.VISIBLE)
        } else {
            super.onVisibilityChanged(changedView, visibility)
        }
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        if (backgroundPlayEnabled && !hasWindowFocus) {
            // Keep renderer convinced window stays active for uninterrupted audio playback
            super.onWindowFocusChanged(true)
        } else {
            super.onWindowFocusChanged(hasWindowFocus)
        }
    }
}
