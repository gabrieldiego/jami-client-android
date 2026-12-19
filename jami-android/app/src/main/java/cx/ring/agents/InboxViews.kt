// SPDX-License-Identifier: GPL-3.0-or-later
package cx.ring.agents

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.TextUtils
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.LinearLayout.LayoutParams
import android.widget.TextView
import androidx.annotation.ColorRes
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import cx.ring.R

internal fun Context.dp(value: Int) = (value * resources.displayMetrics.density + 0.5f).toInt()

internal fun View.pad(x: Int, y: Int = x) =
    setPadding(context.dp(x), context.dp(y), context.dp(x), context.dp(y))

internal fun View.panel(@ColorRes fill: Int, radius: Int = 0, @ColorRes stroke: Int = 0) {
    background = GradientDrawable().apply {
        setColor(context.getColor(fill))
        cornerRadius = context.dp(radius).toFloat()
        if (stroke != 0) setStroke(context.dp(1), context.getColor(stroke))
    }
}

internal fun View.action(onClick: () -> Unit) {
    val color = ColorStateList.valueOf(context.getColor(R.color.colorPrimary) and 0x00ffffff or 0x30000000)
    foreground = RippleDrawable(color, null, background?.constantState?.newDrawable()?.mutate()
        ?: android.graphics.drawable.ColorDrawable(android.graphics.Color.WHITE))
    isFocusable = true
    setOnClickListener { onClick() }
}

internal fun <T : View> LinearLayout.put(view: T, width: Int = MATCH_PARENT, height: Int = WRAP_CONTENT,
                                       weight: Float = 0f, top: Int = 0): T {
    addView(view, LayoutParams(width, height, weight).apply { topMargin = context.dp(top) })
    return view
}

internal fun Context.row() = LinearLayout(this).apply {
    orientation = LinearLayout.HORIZONTAL
    gravity = Gravity.CENTER_VERTICAL
}

internal fun Context.column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

internal fun Context.label(value: CharSequence, size: Int = 16, @ColorRes tint: Int = R.color.colorOnSurface,
                           bold: Boolean = false) = TextView(this).apply {
    text = value
    setTextColor(context.getColor(tint))
    textSize = size.toFloat()
    includeFontPadding = false
    if (bold) setTypeface(typeface, Typeface.BOLD)
}

internal fun TextView.singleLineLabel() = apply {
    maxLines = 1
    ellipsize = TextUtils.TruncateAt.END
}

internal fun Context.icon(@DrawableRes resource: Int, @ColorRes tint: Int = 0) = ImageView(this).apply {
    setImageResource(resource)
    if (tint != 0) imageTintList = ColorStateList.valueOf(context.getColor(tint))
}

internal fun LinearLayout.rule() = put(View(context).apply {
    setBackgroundColor(context.getColor(R.color.inbox_rule))
}, height = 1)

internal fun LinearLayout.space(size: Int) = put(View(context), context.dp(size), context.dp(size))

enum class InboxTab(@StringRes val title: Int, @DrawableRes val icon: Int) {
    CHATS(R.string.inbox_chats, R.drawable.inbox_chats),
    AGENTS(R.string.inbox_agents, R.drawable.inbox_agents),
    CALLS(R.string.notif_channel_calls, R.drawable.inbox_calls),
    CONTACTS(R.string.inbox_contacts, R.drawable.inbox_contacts),
    SETTINGS(R.string.menu_item_settings, R.drawable.inbox_settings)
}

class InboxNavigation @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : LinearLayout(context, attrs) {
    var navigate: (InboxTab) -> Unit = {}
    private val tabs = InboxTab.entries.map { tab ->
        val cell = context.column().apply {
            gravity = Gravity.CENTER
            put(context.icon(tab.icon), context.dp(24), context.dp(24))
            put(context.label(context.getString(tab.title), 12).singleLineLabel(), WRAP_CONTENT, top = 3)
            action { navigate(tab) }
        }
        put(cell, 0, MATCH_PARENT, 1f)
    }

    init {
        orientation = HORIZONTAL
        setBackgroundColor(context.getColor(R.color.inbox_surface))
        select(InboxTab.CHATS)
    }

    fun select(selected: InboxTab) {
        tabs.forEachIndexed { i, cell ->
            val active = i == selected.ordinal
            cell.isSelected = active
            val tint = context.getColor(if (active) R.color.colorPrimary else R.color.inbox_muted)
            (cell.getChildAt(0) as ImageView).imageTintList = ColorStateList.valueOf(tint)
            (cell.getChildAt(1) as TextView).apply {
                setTextColor(tint)
                setTypeface(Typeface.DEFAULT, if (active) Typeface.BOLD else Typeface.NORMAL)
            }
        }
    }
}
