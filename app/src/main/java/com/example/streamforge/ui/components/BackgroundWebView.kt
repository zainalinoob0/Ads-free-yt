package com.example.streamforge.ui.components

import android.content.Context
import android.view.View
import android.webkit.WebView

/**
 * Custom WebView supporting uninterrupted background & Picture-in-Picture playback by
 * ignoring window visibility and focus loss transitions while background/PiP mode is active.
 */
class BackgroundWebView(context: Context) : WebView(context) {

    @Volatile
    var backgroundPlayEnabled: Boolean = true

    @Volatile
    var inPipMode: Boolean = false

    private val keepAlive: Boolean
        get() = backgroundPlayEnabled || inPipMode

    override fun onWindowVisibilityChanged(visibility: Int) {
        if (keepAlive && (visibility == View.GONE || visibility == View.INVISIBLE)) {
            super.onWindowVisibilityChanged(View.VISIBLE)
        } else {
            super.onWindowVisibilityChanged(visibility)
        }
    }

    override fun dispatchWindowVisibilityChanged(visibility: Int) {
        if (keepAlive && (visibility == View.GONE || visibility == View.INVISIBLE)) {
            super.dispatchWindowVisibilityChanged(View.VISIBLE)
        } else {
            super.dispatchWindowVisibilityChanged(visibility)
        }
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        if (keepAlive && (visibility == View.GONE || visibility == View.INVISIBLE)) {
            super.onVisibilityChanged(changedView, View.VISIBLE)
        } else {
            super.onVisibilityChanged(changedView, visibility)
        }
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        if (keepAlive && !hasWindowFocus) {
            super.onWindowFocusChanged(true)
        } else {
            super.onWindowFocusChanged(hasWindowFocus)
        }
    }

    override fun dispatchWindowFocusChanged(hasFocus: Boolean) {
        if (keepAlive && !hasFocus) {
            super.dispatchWindowFocusChanged(true)
        } else {
            super.dispatchWindowFocusChanged(hasFocus)
        }
    }
}
