package com.oneuiclone.home

import android.widget.FrameLayout
import com.oneuiclone.home.settings.Prefs
import com.oneuiclone.home.ui.PagedView

interface HomeFeed : PagedView.LeftPageDelegate {
    val leftLayer: FrameLayout
    val isOpen: Boolean
    val isActive: Boolean
    fun refreshMode(prefs: Prefs)
    fun applyInsets(top: Int, bottom: Int)
    fun close(animate: Boolean)
    fun onBack(): Boolean
    fun onStart()
    fun onResume()
    fun onPause()
    fun onStop()
    fun onAttachedToWindow()
    fun onDetachedFromWindow()
    fun onConfigurationChanged()
    fun onUiModeChanged()
    fun destroy()
}
