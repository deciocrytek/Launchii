package com.oneuiclone.home

import android.app.Activity
import android.widget.FrameLayout
import com.oneuiclone.home.ui.BackgroundController

@Suppress("UNUSED_PARAMETER")
internal fun createHomeFeed(
    activity: Activity,
    homeLayer: FrameLayout,
    background: BackgroundController,
    canOpenNow: () -> Boolean,
): HomeFeed? = null
