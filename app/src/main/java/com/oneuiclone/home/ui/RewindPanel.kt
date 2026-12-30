package com.oneuiclone.home.ui

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.*
import android.widget.*
import com.oneuiclone.home.device.DeviceProfile
import com.oneuiclone.home.model.*
import com.oneuiclone.home.widgets.WidgetManager
import java.text.DateFormat
import java.util.*
import android.widget.LinearLayout.LayoutParams as LP

/** Edit › Rewind. Review and placement are reversible until all requested widgets finish binding. */
internal class RewindPanel(
    context: Context, private val dp: DeviceProfile, private val repo: AppRepository,
    private val widgets: WidgetManager, wallpaper: WallpaperLayer, private val model: WorkspaceModel,
    initialPage: Int, private val night: Boolean, private val close: () -> Unit,
    private val restore: (Rewind.Draft, RewindLayout, String) -> Unit,
) : FrameLayout(context) {
    private val engine = Rewind(model.currentLayout(), dp.homeCols, dp.homeRows, dp.dockHidden)
    private var frames = emptyList<RewindFrame>()
    private var index = 0
    private var page = initialPage
    private val selected = mutableSetOf<Long>()
    private var changes = emptyList<RewindChange>()
    private var draft: Rewind.Draft? = null
    private val fg = if (night) 0xfff4f4fa.toInt() else 0xff1c1927.toInt()
    private val secondary = if (night) 0xffbebccc.toInt() else 0xff656374.toInt()
    private val panel = if (night) 0xff191820.toInt() else 0xfff6f5fb.toInt()
    private val cardColor = if (night) 0xff2b2934.toInt() else Color.WHITE
    private val purple = 0xff6745d9.toInt()
    private val green = 0xffd9ffb7.toInt()
    private val ink = 0xff232038.toInt()
    private val glass = 0x22ffffff
    private val full = -1
    private val wrap = -2
    private val space = Layouts.active(context).name
    private var backAction: () -> Unit = close
    private val preview = RewindPreview(context, wallpaper, repo, ::title) { delta -> step(index + delta) }
    private val pages = button("", glass, Color.WHITE) { pickPage() }
    private val date = text("", 17, 610)
    private val previous = button("‹", Color.TRANSPARENT, Color.WHITE) { step(index - 1) }
    private val next = button("›", Color.TRANSPARENT, Color.WHITE) { step(index + 1) }
    private val review = button("", green, ink) { showReview() }
    private val slider = object : SeekBar(context) {
        private val tick = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            strokeCap = android.graphics.Paint.Cap.ROUND
            strokeWidth = dp.dp(2f)
        }
        override fun onDraw(canvas: android.graphics.Canvas) {
            val mid = height / 2f
            val w = width - paddingLeft - paddingRight
            for (i in 0..40) {
                val x = paddingLeft + w * i / 40f
                val len = dp.dp(if (i%5 == 0) 10f else 4f)
                tick.color = if (i%5 == 0) 0x77ffffff else 0x42ffffff
                canvas.drawLine(x,mid-len,x,mid+len,tick)
            }
            super.onDraw(canvas)
        }
    }
    private val container = column()
    private val widgetNames = mutableMapOf<Long, String>()

    init {
        isClickable = true
        layoutDirection = LAYOUT_DIRECTION_LTR
        background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(0xff17152c.toInt(), 0xff31233e.toInt(), 0xff17152c.toInt()))
        container.setPadding(dp.insets.left, dp.insets.top + px(8), dp.insets.right, dp.insets.bottom + px(12))
        addView(container, LayoutParams(full, full))
        val header = row().apply { setPadding(px(15), 0, px(15), 0) }
        val exit = button("×", glass, Color.WHITE, close).apply { contentDescription = "Close history"; textSize = 23f }
        header.addView(exit, LP(px(44), px(44)))
        header.addView(text("Home history", 21, 650).apply { gravity = Gravity.CENTER }, LP(0, wrap, 1f))
        header.addView(pages, LP(wrap, px(44)))
        container.addView(header)
        previous.contentDescription = "Older layout"
        next.contentDescription = "Newer layout"
        previous.textSize = 32f; next.textSize = 32f
        slider.contentDescription = "Saved layouts"
        slider.progressTintList = android.content.res.ColorStateList.valueOf(green)
        slider.thumbTintList = slider.progressTintList
        slider.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(v: SeekBar, value: Int, user: Boolean) { if (user) step(value) }
            override fun onStartTrackingTouch(v: SeekBar) {}
            override fun onStopTrackingTouch(v: SeekBar) {}
        })
        val loading = text("Loading history…", 16, 500).apply { gravity = Gravity.CENTER }
        container.addView(loading, LP(full, 0, 1f))
        model.readHistory { results ->
            if (!isAttachedToWindow) return@readHistory
            frames = results.asReversed()
            if (frames.isEmpty()) {
                loading.text = "No earlier layouts yet\n\nChanges to $space are saved automatically."
                pages.visibility = GONE
                return@readHistory
            }
            container.removeView(loading)
            container.addView(text("$space   ·   Green + missing    /    Amber ↗ moved", 12, 550, 0xffe2dff4.toInt()).apply {
                gravity = Gravity.CENTER
            }, LP(full, px(36)))
            container.addView(preview, LP(full, 0, 1f))
            val controls = row().apply { setPadding(px(18),0,px(18),0) }
            controls.addView(previous, LP(px(48), px(50)))
            date.gravity = Gravity.CENTER
            controls.addView(date, LP(0, wrap, 1f))
            controls.addView(next, LP(px(48), px(50)))
            container.addView(controls)
            slider.max = frames.lastIndex
            slider.isEnabled = frames.size > 1
            container.addView(slider, LP(full, px(46)).apply { setMargins(px(18),0,px(18),0) })
            container.addView(review, LP(full, px(52)).apply { setMargins(px(22),px(6),px(22),0) })
            step(frames.lastIndex)
        }
    }

    fun back() = backAction()

    private fun step(i: Int) {
        if (i !in frames.indices || draft != null) return
        index = i
        val frame = frames[i]
        page = page.coerceIn(0, frame.pages-1)
        pages.text = "Page ${page+1} ▾"
        changes = engine.changes(frame, page)
        fun card(at: Int): RewindPreview.Card? {
            val f = frames.getOrNull(at) ?: return null
            val p = page.coerceAtMost(f.pages-1)
            val ws = f.items.filter { it.container == Container.WORKSPACE }
            val cols = f.cols.takeIf { it > 0 } ?: maxOf(dp.wholeCols*f.unit, ws.maxOfOrNull { it.x+f.unit } ?: 0)
            val rows = f.rows.takeIf { it > 0 } ?: maxOf(dp.wholeRows*f.unit, ws.maxOfOrNull { it.y+f.unit } ?: 0)
            return RewindPreview.Card(f, p, engine.changes(f,p), cols, rows)
        }
        preview.show(card(i)!!, card(i-1), card(i+1))
        previous.enable(i > 0); next.enable(i < frames.lastIndex)
        date.text = timestamp(frame.time)
        slider.progress = i
        review.enable(changes.isNotEmpty())
        val missing = changes.count { it.current == null }
        review.text = when {
            changes.isEmpty() -> "No missing or moved items"
            missing == changes.size -> "Review $missing missing ${plural(missing)}   →"
            else -> "Review ${changes.size} changes   →"
        }
        preview.contentDescription = "${date.text}, page ${page+1}, $missing missing, ${changes.size-missing} moved"
        selected.clear()
    }

    private fun timestamp(time: Long): String {
        val day = Calendar.getInstance().apply { timeInMillis = time }
        val now = Calendar.getInstance()
        fun same() = now.get(Calendar.YEAR) == day.get(Calendar.YEAR) && now.get(Calendar.DAY_OF_YEAR) == day.get(Calendar.DAY_OF_YEAR)
        val d = if (same()) "Today" else {
            now.add(Calendar.DAY_OF_YEAR,-1)
            if (same()) "Yesterday" else DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(time))
        }
        val format = if (frames.count { it.time / 60000 == time / 60000 } > 1)
            DateFormat.getTimeInstance(DateFormat.MEDIUM) else android.text.format.DateFormat.getTimeFormat(context)
        return "$d, " + format.format(Date(time))
    }

    private fun pickPage() {
        if (frames.isEmpty()) return
        val count = frames[index].pages
        android.app.AlertDialog.Builder(context).setTitle("Saved pages")
            .setSingleChoiceItems(Array(count) { "Page ${it+1}" }, page) { dialog, which ->
                dialog.dismiss()
                page = which
                step(index)
            }.show()
    }

    private fun title(item: HomeItem): String = when (item) {
        is HomeItem.App -> repo.get(item.key)?.label ?: item.key.component.packageName.substringAfterLast('.')
        is HomeItem.Folder -> item.title.ifBlank { "Folder" }
        is HomeItem.Widget -> widgetNames.getOrPut(item.id) {
            runCatching { widgets.savedProvider(item)?.loadLabel(context.packageManager) }.getOrNull()
                ?: item.provider.packageName.substringAfterLast('.')
        }
    }

    private fun showReview() {
        draft = null
        clearSheet()
        val list = column().apply { background = round(cardColor, 24); setPadding(px(15),px(5),px(15),px(5)) }
        val confirm = button("", purple, Color.WHITE) {
            val plan = engine.Draft(changes.filter { it.saved.id in selected })
            draft = plan
            proceed(plan)
        }
        val hint = text("", 14, 490, secondary).apply { setPadding(px(4),px(15),px(4),0) }
        fun update() {
            val picked = changes.filter { it.saved.id in selected }
            hint.visibility = if (picked.isEmpty()) GONE else VISIBLE
            hint.text = when {
                picked.isEmpty() -> ""
                engine.Draft(picked).conflicts.isNotEmpty() -> "A spot is taken. Choose a new one next."
                picked.size == 1 -> "${title(picked.first().saved)} fits in its old spot."
                else -> "All selected items fit in their old spots."
            }
            confirm.enable(selected.isNotEmpty())
            confirm.text = if (selected.isEmpty()) "Restore" else "Restore ${selected.size} ${plural(selected.size)}"
        }
        for (change in changes) {
            val item = change.saved
            val unavailable = when (item) {
                is HomeItem.App -> repo.get(item.key) == null
                is HomeItem.Folder -> change.current == null && (change.children.isEmpty() || change.children.any { repo.get(it.key) == null })
                is HomeItem.Widget -> change.current == null && runCatching { widgets.savedProvider(item) }.getOrNull() == null
            }
            val detail = when {
                unavailable -> "App unavailable"
                change.current != null -> "Moved · Return to saved spot"
                change.parent != null -> "Return to ${title(change.parent)}"
                item is HomeItem.Folder -> "Folder · ${change.children.size} apps"
                item is HomeItem.Widget -> "Widget · Set up again"
                else -> "App shortcut"
            }
            val line = row().apply { setPadding(0,px(10),0,px(10)) }
            val thumb = if (change.children.isEmpty()) badge(item) else GridLayout(context).apply {
                columnCount = 3
                background = round(0x446d4ede,13)
                setPadding(px(5),px(5),0,0)
                for (app in change.children.take(9)) addView(badge(app), px(11), px(11))
            }
            line.addView(thumb, LP(px(44),px(44)))
            val labels = column()
            labels.addView(text(title(item),17,620,fg).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
            labels.addView(text(detail,13,450,secondary))
            line.addView(labels, LP(0,wrap,1f).apply { setMargins(px(12),0,px(8),0) })
            val check = text("",16,700).apply { gravity = Gravity.CENTER }
            fun mark() {
                val on = item.id in selected
                check.text = if (on) "✓" else ""
                check.background = round(if (on) purple else Color.TRANSPARENT,16).apply {
                    if (!on) setStroke(px(2),0xffaaa9b7.toInt())
                }
                line.stateDescription = if (on) "Selected" else "Not selected"
            }
            line.addView(check, LP(px(25),px(25)))
            mark()
            if (!unavailable) line.setOnClickListener {
                if (!selected.add(item.id)) selected.remove(item.id)
                mark()
                update()
            } else line.alpha = .55f
            if (list.childCount > 0) list.addView(View(context).apply { setBackgroundColor(0x22888899) },LP(full,1))
            list.addView(line)
            if (change.children.isNotEmpty()) {
                val strip = row()
                for (a in change.children) strip.addView(badge(a), LP(px(34),px(34)).apply { rightMargin = px(9) })
                list.addView(HorizontalScrollView(context).apply { addView(strip) }, LP(full,px(47)))
            }
        }
        update()
        val cancel = button("Cancel", cardColor, fg) { clearSheet() }
        val content = column().apply { addView(list); addView(hint) }
        sheet("What should come back?", "${date.text}  ·  Page ${page+1}", content, cancel, confirm)
        backAction = { clearSheet() }
    }

    private fun proceed(plan: Rewind.Draft) {
        val conflict = plan.conflicts.firstOrNull()
        if (conflict == null) {
            val label = if (plan.restored.size == 1) title(plan.restored.first()) else "${plan.restored.size} items"
            restore(plan, engine.before, label)
            return
        }
        placement(plan, conflict, conflict.screen.coerceIn(0,plan.pages-1))
    }

    private fun placement(plan: Rewind.Draft, item: HomeItem, at: Int) {
        clearSheet()
        container.visibility = GONE
        val box = column().apply { setPadding(dp.insets.left, dp.insets.top+px(6),dp.insets.right,dp.insets.bottom+px(12)) }
        val head = row()
        head.addView(button("‹",glass,Color.WHITE) { showReview() }.apply { contentDescription = "Back to selection" }, LP(px(48),px(48)))
        head.addView(text("Choose a new spot",21,650).apply { gravity = Gravity.CENTER },LP(0,wrap,1f))
        box.addView(head, LP(full,wrap).apply { setMargins(px(18),0,px(18),0) })
        box.addView(text("${title(item)} needs room. Tap an empty spot or add a page.",15,500).apply {
            gravity = Gravity.CENTER; setPadding(px(28),px(12),px(28),px(12))
        })
        var p = at
        val board = RewindPreview(context, wallpaperLayer, repo, ::title) {}
        val label = text("",16,570).apply { gravity = Gravity.CENTER }
        val controls = row()
        val place = button("Place here",green,ink) {}
        lateinit var grid: RewindPreview.Grid
        fun choose(x: Int,y: Int) {
            if (plan.canPlace(item,p,x,y)) {
                grid.selected = x to y
                place.enable(true)
                board.invalidate()
            } else Toast.makeText(context,"Choose a free spot",Toast.LENGTH_SHORT).show()
        }
        grid = RewindPreview.Grid(item, { x,y -> plan.canPlace(item,p,x,y) }, ::choose)
        fun render() {
            val f = RewindFrame(0,plan.items,plan.pages,dp.unit,dp.homeCols,dp.homeRows,true)
            board.show(RewindPreview.Card(f,p,emptyList(),f.cols,f.rows),placement=grid)
            grid.selected = null
            place.enable(false)
            label.text = "Page ${p+1} of ${plan.pages}"
            controls.getChildAt(0).enable(p > 0)
            controls.getChildAt(2).enable(p < plan.pages-1)
            outer@ for (step in dp.unit downTo 1) for (y in 0 until f.rows step step) for (x in 0 until f.cols step step) {
                if (grid.free(x,y)) { choose(x,y); break@outer }
            }
        }
        controls.addView(button("‹",glass,Color.WHITE) { p--; render() },LP(px(46),px(46)))
        controls.addView(label,LP(0,wrap,1f))
        controls.addView(button("›",glass,Color.WHITE) { p++; render() },LP(px(46),px(46)))
        box.addView(controls, LP(full,wrap).apply { setMargins(px(24),0,px(24),px(6)) })
        box.addView(board, LP(full,0,1f))
        val add = button("+  New page",glass,Color.WHITE) { if (plan.choose(plan.pages,0,0)) proceed(plan) }
        place.setOnClickListener { grid.selected?.let { (x,y) -> if (plan.choose(p,x,y)) proceed(plan) } }
        box.addView(actions(add,place),LP(full,wrap).apply { setMargins(px(20),px(10),px(20),0) })
        addView(box,LayoutParams(full,full))
        backAction = { showReview() }
        render()
    }

    private val wallpaperLayer = wallpaper

    private fun clearSheet() {
        while (childCount > 1) removeViewAt(1)
        container.visibility = VISIBLE
        container.setRenderEffect(null)
        container.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_AUTO
        backAction = close
    }

    private fun sheet(heading: String, detail: String, list: View, cancel: View, confirm: View) {
        val dim = View(context).apply { setBackgroundColor(0x46131324); setOnClickListener { clearSheet() } }
        addView(dim,LayoutParams(full,full))
        val blur = dp.dp(12f)
        container.setRenderEffect(android.graphics.RenderEffect.createBlurEffect(blur,blur,android.graphics.Shader.TileMode.CLAMP))
        container.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        val body = column().apply {
            setPadding(px(20),px(12),px(20),dp.insets.bottom+px(17))
            background = round(panel,32).apply { cornerRadii = FloatArray(8) { if (it<4) dp.dp(32f) else 0f } }
            isClickable = true
        }
        body.addView(View(context).apply { background = round(0x669999aa,3) },
            LP(px(38),px(5)).apply { gravity = Gravity.CENTER_HORIZONTAL; bottomMargin = px(20) })
        body.addView(text(heading,23,670,fg))
        body.addView(text(detail,14,500,secondary),LP(full,wrap).apply { setMargins(0,px(6),0,px(18)) })
        body.addView(ScrollView(context).apply { addView(list) }, LP(full,wrap,1f))
        body.addView(actions(cancel,confirm),LP(full,wrap).apply { topMargin = px(16) })
        addView(body,LayoutParams(minOf(dp.widthPx,px(520)),wrap,Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
            topMargin = dp.insets.top + px(10)
        })
        body.translationY = dp.dp(80f)
        body.animate().translationY(0f).setDuration(220).start()
    }

    private fun actions(first: View, second: View) = row().apply {
        addView(first,LP(0,px(52),1f))
        addView(second,LP(0,px(52),1.2f).apply { leftMargin = px(10) })
    }

    private fun badge(item: HomeItem): View {
        if (item is HomeItem.App) return ImageView(context).apply { setImageBitmap(repo.get(item.key)?.icon) }
        return ImageView(context).apply {
            setImageResource(if (item is HomeItem.Folder) android.R.drawable.ic_menu_agenda else android.R.drawable.ic_menu_view)
            setColorFilter(purple)
            background = round(0x306d4ede,14)
            setPadding(px(7),px(7),px(7),px(7))
        }
    }

    private fun plural(n: Int) = if (n == 1) "item" else "items"
    private fun px(n: Int) = dp.dpi(n.toFloat())
    private fun column() = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private fun row() = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
    private fun round(color: Int, radius: Int) = GradientDrawable().apply { setColor(color); cornerRadius = dp.dp(radius.toFloat()) }
    private fun text(value: String, size: Int, weight: Int, color: Int = Color.WHITE) = TextView(context).apply {
        text = value
        textSize = size.toFloat()
        typeface = Fonts.ui(context,weight)
        setTextColor(color)
        includeFontPadding = false
    }
    private fun button(value: String, bg: Int, color: Int, action: () -> Unit) = text(value,15,620,color).apply {
        gravity = Gravity.CENTER
        setPadding(px(12),0,px(12),0)
        background = round(bg,28)
        setOnClickListener { action() }
    }
    private fun View.enable(active: Boolean) { isEnabled = active; alpha = if (active) 1f else .43f }
}
