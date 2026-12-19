// SPDX-License-Identifier: GPL-3.0-or-later
package cx.ring.agents

import android.content.Context
import android.view.Gravity
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.recyclerview.widget.RecyclerView
import cx.ring.R

/** Local fixtures only. No Jami account, messages or permission callbacks. */
enum class PreviewAgent(
    val title: String, val project: String, @DrawableRes val avatar: Int,
    @StringRes val status: Int, @StringRes val prompt: Int, val time: String
) {
    ATLAS("Atlas", "E6400 · Jami", R.drawable.agent_atlas, R.string.inbox_approval, R.string.inbox_preview_build, "9:42"),
    FORGE("Forge", "codex-server · Android", R.drawable.agent_forge, R.string.inbox_tests, R.string.inbox_preview_test, "9:39"),
    SCOUT("Scout", "codex-server · Jami", R.drawable.agent_scout, R.string.inbox_review, R.string.inbox_preview_review, "9:31")
}

/** Keep the agent section in the scrollable list, outside the real conversation adapter. */
class AgentInbox(private val open: (PreviewAgent) -> Unit) : RecyclerView.Adapter<AgentInbox.Holder>() {
    class Holder(val list: LinearLayout) : RecyclerView.ViewHolder(list)

    var showAgents = true
        set(value) {
            if (field == value) return
            field = value
            if (value) notifyItemInserted(0) else notifyItemRemoved(0)
        }

    var selected: PreviewAgent? = null
        set(value) {
            if (field == value) return
            field = value
            if (showAgents) notifyItemChanged(0)
        }

    override fun getItemCount() = if (showAgents) 1 else 0

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        Holder(parent.context.column().apply {
            layoutParams = RecyclerView.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
        })

    override fun onBindViewHolder(holder: Holder, position: Int) = with(holder.list) {
        removeAllViews()
        val prefs = context.getSharedPreferences("inbox", Context.MODE_PRIVATE)
        val expanded = prefs.getBoolean("showAgentSamples", true)
        val section = put(context.row().apply { pad(16, 5); minimumHeight = context.dp(42) })
        section.put(context.label(context.getString(R.string.inbox_agents).uppercase(), 12,
            R.color.inbox_muted, true).apply { letterSpacing = 0.14f }, 0, weight = 1f)
        section.put(context.label(context.getString(R.string.inbox_preview), 12, R.color.colorPrimary).apply {
            panel(R.color.inbox_selected, 8)
            pad(8, 3)
        }, WRAP_CONTENT)
        section.space(12)
        val arrow = if (expanded) R.drawable.baseline_arrow_down_24dp else R.drawable.inbox_arrow
        section.put(context.icon(arrow, R.color.inbox_muted), context.dp(20), context.dp(20))
        section.action {
            prefs.edit().putBoolean("showAgentSamples", !expanded).apply()
            notifyItemChanged(0)
        }
        if (expanded) PreviewAgent.entries.forEach { agent ->
            val row = put(context.row().apply {
                pad(16, 7)
                if (agent == selected) panel(R.color.inbox_selected)
                action { open(agent) }
            })
            row.put(context.icon(agent.avatar), context.dp(44), context.dp(44))
            row.space(13)
            val body = row.put(context.column(), 0, weight = 1f)
            body.put(context.label(agent.title, 17, bold = true))
            val color = if (agent == PreviewAgent.ATLAS) R.color.inbox_amber else R.color.inbox_muted
            body.put(context.label(context.getString(agent.status), 14, color).singleLineLabel(), top = 3)
            row.put(context.label(agent.time, 13, R.color.inbox_muted), WRAP_CONTENT).apply {
                (layoutParams as LinearLayout.LayoutParams).gravity = Gravity.TOP
            }
        }
        rule()
        put(context.label(context.getString(R.string.inbox_chats).uppercase(), 12, R.color.inbox_muted, true).apply {
            letterSpacing = 0.14f
            pad(16, 9)
        })
        Unit
    }
}
