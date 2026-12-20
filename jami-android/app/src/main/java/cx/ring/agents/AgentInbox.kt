// SPDX-License-Identifier: GPL-3.0-or-later
package cx.ring.agents

import android.content.Context
import android.view.Gravity
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import androidx.recyclerview.widget.RecyclerView
import cx.ring.R

/** Keep the agent section in the scrollable list, outside the real conversation adapter. */
class AgentInbox(private val open: (String?) -> Unit) : RecyclerView.Adapter<AgentInbox.Holder>() {
    class Holder(val list: LinearLayout) : RecyclerView.ViewHolder(list)

    private var rows = emptyList<AgentSession>()
    private var status = "Connecting…"

    fun update(client: AgentClient) {
        val top = client.recent.take(3)
        if (status == client.status && rows == top) return
        rows = top
        status = client.status
        if (showAgents) notifyItemChanged(0)
    }

    var showAgents = true
        set(value) {
            if (field == value) return
            field = value
            if (value) notifyItemInserted(0) else notifyItemRemoved(0)
        }

    var selected: String? = null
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
        val expanded = prefs.getBoolean("showAgentSessions", true)
        val section = put(context.row().apply { pad(16, 5); minimumHeight = context.dp(42) })
        section.put(context.label(context.getString(R.string.inbox_agents).uppercase(), 12,
            R.color.inbox_muted, true).apply { letterSpacing = 0.14f }, 0, weight = 1f)
        section.put(context.label(status, 12, R.color.colorPrimary).apply {
            panel(R.color.inbox_selected, 8)
            pad(8, 3)
        }, WRAP_CONTENT)
        section.space(12)
        val arrow = if (expanded) R.drawable.baseline_arrow_down_24dp else R.drawable.inbox_arrow
        section.put(context.icon(arrow, R.color.inbox_muted), context.dp(20), context.dp(20))
        section.action {
            prefs.edit().putBoolean("showAgentSessions", !expanded).apply()
            notifyItemChanged(0)
        }
        if (expanded && rows.isEmpty()) {
            put(context.label("Open Agents", 15, R.color.colorPrimary, true).apply {
                pad(16, 12)
                action { open(null) }
            })
        }
        if (expanded) rows.forEach { agent ->
            val row = put(context.row().apply {
                pad(16, 7)
                if (agent.id == selected) panel(R.color.inbox_selected)
                action { open(agent.id) }
            })
            row.put(context.icon(agent.avatar), context.dp(44), context.dp(44))
            row.space(13)
            val body = row.put(context.column(), 0, weight = 1f)
            body.put(context.label(agent.title, 17, bold = true).singleLineLabel())
            val color = if (agent.state == "approval") R.color.inbox_amber else R.color.inbox_muted
            body.put(context.label(agent.status + " · " + agent.project, 14, color).singleLineLabel(), top = 3)
            val time = android.text.format.DateFormat.getTimeFormat(context).format(java.util.Date(agent.updated * 1000))
            row.put(context.label(time, 13, R.color.inbox_muted), WRAP_CONTENT).apply {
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
