package com.oneuiclone.home

import android.app.Activity
import android.widget.FrameLayout
import com.oneuiclone.home.ui.BackgroundController

internal fun createHomeFeed(
    activity: Activity,
    homeLayer: FrameLayout,
    background: BackgroundController,
    canOpenNow: () -> Boolean,
): HomeFeed? = com.oneuiclone.home.leftpage.LeftPageController(
    activity, FrameLayout(activity).apply { visibility = android.view.View.GONE }, homeLayer, background, canOpenNow
)
