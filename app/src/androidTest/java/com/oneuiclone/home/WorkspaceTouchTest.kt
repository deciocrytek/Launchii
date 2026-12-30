package com.oneuiclone.home

import android.content.ComponentName
import android.graphics.Color
import android.graphics.Rect
import android.view.MotionEvent
import android.view.View
import androidx.test.platform.app.InstrumentationRegistry
import com.oneuiclone.home.device.DeviceProfile
import com.oneuiclone.home.model.Container
import com.oneuiclone.home.model.HomeItem
import com.oneuiclone.home.ui.CellLayout
import com.oneuiclone.home.ui.IconView
import com.oneuiclone.home.ui.QuickOpenPairView
import com.oneuiclone.home.ui.WidgetContainer
import com.oneuiclone.home.widgets.QuickOpenWidget
import org.junit.Assert.assertEquals
import org.junit.Test

class WorkspaceTouchTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val dp = DeviceProfile(900, 2000, 2f, Rect(), wholeCols = 5, iconScale = .85f, unit = 2)

    private fun View.size(w: Int, h: Int) {
        measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        layout(0, 0, w, h)
    }

    private fun View.touch(action: Int, x: Float, y: Float) {
        val event = MotionEvent.obtain(0, 0, action, x, y, 0)
        try { dispatchTouchEvent(event) } finally { event.recycle() }
    }

    @Test fun overlappingIconsChooseNearestCentreInEitherOrder() = instrumentation.runOnMainSync {
        for (order in listOf(0..3, 3 downTo 0)) {
            val grid = CellLayout(context, 4, 4, subdivisions = true)
            var pressed = -1
            for (i in order) {
                val icon = IconView(context, dp).apply {
                    showLabel = false
                    setOnTouchListener { _, event ->
                        if (event.actionMasked == MotionEvent.ACTION_DOWN) pressed = i
                        true
                    }
                }
                grid.addCell(icon, i % 2, i / 2, 2, 2)
            }
            grid.size(332, 480)
            // All four cells cover every one of these points.
            for (i in 0..3) {
                val x = if (i % 2 == 0) 100f else 150f
                val y = if (i < 2) 140f else 220f
                grid.touch(MotionEvent.ACTION_DOWN, x, y)
                grid.touch(MotionEvent.ACTION_UP, x, y)
                assertEquals(i, pressed)
            }
            grid.touch(MotionEvent.ACTION_DOWN, 12f, 12f)
            assertEquals(0, pressed)
            grid.touch(MotionEvent.ACTION_CANCEL, 12f, 12f)
        }
    }

    @Test fun pairedWidgetUsesMultiAndSplitAndKeepsThePressedHalf() = instrumentation.runOnMainSync {
        val view = QuickOpenPairView(context, dp, Color.BLACK, Color.WHITE, 0)
        view.size(300, 200)
        val taps = mutableListOf<QuickOpenWidget.Kind>()
        view.onTap = { taps.add(it) }
        view.touch(MotionEvent.ACTION_DOWN, 149f, 100f)
        view.touch(MotionEvent.ACTION_UP, 151f, 100f)
        view.touch(MotionEvent.ACTION_DOWN, 230f, 100f)
        view.touch(MotionEvent.ACTION_UP, 230f, 100f)
        view.touch(MotionEvent.ACTION_DOWN, 60f, 100f)
        view.touch(MotionEvent.ACTION_CANCEL, 60f, 100f)
        assertEquals(listOf(QuickOpenWidget.Kind.MULTI, QuickOpenWidget.Kind.SPLIT), taps)
    }

    @Test fun overlappingWidgetAndIconResolveByVisualBoundsInEitherOrder() = instrumentation.runOnMainSync {
        for (widgetFirst in listOf(true, false)) {
            val grid = CellLayout(context, 4, 4, subdivisions = true)
            var hit = ""
            val item = HomeItem.Widget(1, 1, ComponentName("com.example", "W"), Container.WORKSPACE, 0, 0, 0, 4, 2)
            val content = View(context).apply {
                setOnTouchListener { _, event ->
                    if (event.actionMasked == MotionEvent.ACTION_DOWN) hit = "widget"
                    true
                }
            }
            val widget = WidgetContainer(context, item, content, pad = 6)
            val icon = IconView(context, dp).apply {
                showLabel = false
                setOnTouchListener { _, event ->
                    if (event.actionMasked == MotionEvent.ACTION_DOWN) hit = "icon"
                    true
                }
            }
            if (widgetFirst) {
                grid.addCell(widget, 0, 0, 4, 2)
                grid.addCell(icon, 0, 1, 2, 2)
            } else {
                grid.addCell(icon, 0, 1, 2, 2)
                grid.addCell(widget, 0, 0, 4, 2)
            }
            grid.size(332, 480)
            // Inside the widget's lower half (row 1), above the icon's graphic: widget wins in either child order.
            grid.touch(MotionEvent.ACTION_DOWN, 83f, 150f)
            grid.touch(MotionEvent.ACTION_UP, 83f, 150f)
            assertEquals("widget", hit)
            // On the icon's graphic below the widget: icon wins in either child order.
            grid.touch(MotionEvent.ACTION_DOWN, 83f, 260f)
            grid.touch(MotionEvent.ACTION_UP, 83f, 260f)
            assertEquals("icon", hit)
        }
    }
}
