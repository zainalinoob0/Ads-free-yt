package com.example.streamforge.auth

import android.app.Activity
import android.view.WindowManager

/**
 * Reference-counted FLAG_SECURE guard so login sheets and Google sign-in pages
 * can both block screenshots/screen recording without prematurely clearing each other's flag.
 */
object ScreenPrivacyGuard {
    private var activeLocks = 0

    fun acquire(activity: Activity?) {
        activity ?: return
        activeLocks += 1
        activity.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    fun release(activity: Activity?) {
        activity ?: return
        activeLocks = (activeLocks - 1).coerceAtLeast(0)
        if (activeLocks == 0) {
            activity.window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }
}
