// SPDX-License-Identifier: GPL-3.0-or-later
package cx.ring.agents

import android.content.res.Configuration
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import androidx.appcompat.widget.AppCompatImageView
import androidx.core.view.ViewCompat
import androidx.core.widget.doAfterTextChanged
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import cx.ring.R
import cx.ring.fragments.HomeFragment

import cx.ring.client.HomeActivity
import org.json.JSONObject

/** Live controller. Reading a thread never resumes it or submits input. */
class AgentFragment : Fragment() {
    private val client get() = (requireActivity() as HomeActivity).agentClient
    private val home get() = parentFragmentManager.findFragmentById(R.id.home_fragment) as? HomeFragment
    private var thread: String? = null
    private var fromOverview = false
    private var detail: JSONObject? = null
    private var older = ""
    private var version = 0
    private var busy = false
    private var loading = false
    private var archived = false
    private var cursor = ""
    private var pageRows: List<AgentSession>? = null
    private var next = ""
    private var filter = ""
    private var workingDir = ""
    private var failure = ""
    private val drafts = mutableMapOf<String, String>()
    private val poll = Runnable { load() }
    private var active = false

    companion object {
        private const val KEY = "agentThread"
        fun newInstance(id: String?) = AgentFragment().apply {
            arguments = Bundle().apply { putString(KEY, id) }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        thread = (savedInstanceState ?: arguments)?.getString(KEY)
        fromOverview = savedInstanceState?.getBoolean("overview") ?: (thread == null)
        workingDir = savedInstanceState?.getString("dir").orEmpty()
        archived = savedInstanceState?.getBoolean("archived") ?: false
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(KEY, thread)
        outState.putString("dir", workingDir)
        outState.putBoolean("overview", fromOverview)
        outState.putBoolean("archived", archived)
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?) =
        inflater.context.column().apply {
            setBackgroundColor(context.getColor(R.color.background))
            ViewCompat.setOnApplyWindowInsetsListener(this) { v, insets ->
                val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime())
                v.setPadding(0, bars.top, 0, bars.bottom)
                insets
            }
        }

    override fun onStart() {
        super.onStart()
        active = true
        client.overview = {
            if (client.status == "Switch account") {
                drafts.clear()
                pageRows = null
                open(null)
            } else if (thread == null) render()
        }
        render()
        load()
    }

    override fun onStop() {
        active = false
        client.overview = null
        view?.removeCallbacks(poll)
        super.onStop()
    }

    override fun onDestroyView() {
        version++
        busy = false
        loading = false
        super.onDestroyView()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        view?.post { render() }
    }

    fun backToOverview(): Boolean {
        if (!fromOverview || thread == null) return false
        open(null)
        return true
    }

    private fun open(id: String?, page: String = "") {
        version++
        view?.removeCallbacks(poll)
        thread = id
        older = page
        busy = false
        loading = false
        detail = null
        failure = ""
        render()
        load()
    }

    private fun load() {
        val id = thread
        if (!active || busy || loading || id == "") return
        if (id == null && cursor.isEmpty() && !archived && filter.isEmpty()) {
            pageRows = null
            client.refresh()
            return
        }
        loading = true
        val current = ++version
        val fields = if (id == null) JSONObject().put("cursor", cursor).put("archived", archived)
            .put("search", filter) else JSONObject().put("thread", id).put("cursor", older)
        client.request(if (id == null) "list" else "read", fields) { result ->
            if (version != current || view == null) return@request
            loading = false
            val before = failure
            failure = result.optString("error")
            val changed = detail?.toString() != result.optJSONObject("data")?.toString()
            if (failure.isEmpty()) {
                if (id == null) {
                    pageRows = client.sessions(result)
                    next = result.optString("next")
                } else detail = result.optJSONObject("data")
            }
            if (changed || before != failure || id == null) render()
            if (id != null && older.isEmpty() && active) {
                val state = detail?.optJSONObject("session")?.optString("state")
                view?.removeCallbacks(poll)
                view?.postDelayed(poll, if (state == "active") 5000L else 30000L)
            }
        }
    }

    private fun act(op: String, fields: JSONObject) {
        if (busy || !active) return
        val id = thread ?: return
        val current = ++version
        busy = true
        loading = false
        view?.removeCallbacks(poll)
        failure = ""
        render()
        client.request(op, fields.put("thread", id)) { reply ->
            if (version != current || view == null) return@request
            busy = false
            failure = reply.optString("error")
            if (failure.isNotEmpty()) {
                render()
                return@request
            }
            if (op == "start" || op == "send") drafts.remove(id)
            if (op == "restore") {
                archived = false
                pageRows = null
                cursor = ""
            }
            client.refresh()
            open(reply.optString("thread", id))
        }
    }

    private fun render() {
        if (!active) return
        val column = view as? LinearLayout ?: return
        val old = (column.getChildAt(1) as? ScrollView)
        val scroll = old?.scrollY ?: 0
        val follow = old?.canScrollVertically(1) != true
        val focused = column.findViewById<EditText>(R.id.agent_message)?.hasFocus() == true
        column.removeAllViews()
        val id = thread
        if (id == null) column.overview() else column.chat(id)
        home?.highlightAgent(id, fromOverview)
        val viewport = column.getChildAt(1) as? ScrollView
        viewport?.post {
            if (id != null && follow) viewport.scrollTo(0, viewport.getChildAt(0).height)
            else viewport.scrollTo(0, scroll)
        }
        if (focused) column.findViewById<EditText>(R.id.agent_message)?.requestFocus()
    }
    private fun LinearLayout.control(icon: Int, description: String, onClick: () -> Unit): View =
        put(context.icon(icon, R.color.colorOnSurface).apply {
            pad(12)
            contentDescription = description
            action(onClick)
        }, context.dp(48), context.dp(48))

    private fun LinearLayout.button(label: String, primary: Boolean = true, onClick: () -> Unit) =
        context.label(label, 16,
            if (primary) R.color.colorOnPrimary else R.color.colorOnSurface, true).apply {
            gravity = Gravity.CENTER
            minimumHeight = context.dp(48)
            pad(12, 8)
            if (primary) panel(R.color.colorPrimary, 14)
            else panel(R.color.conversation_secondary_background, 14, R.color.inbox_muted)
            action(onClick)
        }

    private fun LinearLayout.page(): LinearLayout {
        val scroll = put(ScrollView(context).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
        }, height = 0, weight = 1f)
        val content = context.column()
        content.pad(18, 10)
        scroll.addView(content, MATCH_PARENT, WRAP_CONTENT)
        return content
    }

    private fun LinearLayout.header() = put(context.row().apply {
        panel(R.color.inbox_surface)
        minimumHeight = context.dp(62)
        pad(8, 4)
    })

    private fun LinearLayout.note(text: String, warning: Boolean = false) =
        put(context.label(text, 14, if (warning) R.color.inbox_amber else R.color.inbox_muted).apply {
            pad(0, 6)
        })

    private fun LinearLayout.overview() {
        val bar = header()
        bar.put(AppCompatImageView(context).apply {
            setImageResource(R.drawable.ic_jami)
            pad(4)
        }, context.dp(44), context.dp(44))
        bar.space(8)
        bar.put(context.label("Jami  Agents", 23, bold = true).singleLineLabel(), 0, weight = 1f)
        bar.control(R.drawable.baseline_search_24, "Find sessions") { search() }
        bar.control(R.drawable.inbox_more, "Session options") {
            val scope = if (archived) "Current sessions" else "Archived sessions"
            MaterialAlertDialogBuilder(context).setItems(arrayOf("Refresh", scope, "Connection")) { _, choice ->
                when (choice) {
                    0 -> load()
                    1 -> {
                        archived = !archived
                        browse("")
                    }
                    2 -> MaterialAlertDialogBuilder(requireContext()).setTitle(client.label)
                        .setMessage("Jami · " + client.status + "\nPair with the bridge on your host using its ADB pairing tool.")
                        .setPositiveButton(android.R.string.ok, null).show()
                }
            }.show()
        }
        val body = page()
        val rows = pageRows ?: client.recent
        val scope = if (archived) "Archive" else "Codex"
        body.note("$scope · ${client.label} · ${client.status}").action { load() }
        if (failure.isNotEmpty()) body.note(failure, true).action { load() }
        if (client.status == "Offline") body.note("Tap to reconnect", true).action { load() }
        if (filter.isNotEmpty() || cursor.isNotEmpty()) {
            body.put(body.button(if (filter.isEmpty()) "First page" else "Clear search · $filter", false) {
                browse("")
            }, top = 8)
        }
        if (rows.isEmpty()) body.note(if (loading || client.updating) "Loading sessions…" else "No sessions here yet.")
        rows.groupBy { when (it.state) {
            "approval", "input", "error" -> "Needs attention"
            "active" -> "Working"
            else -> "Sessions"
        } }.toSortedMap().forEach { (section, items) ->
            body.put(context.label(section.uppercase(), 13, R.color.inbox_muted, true).apply {
                letterSpacing = 0.13f
            }, top = 16)
            items.forEach { body.summary(it) }
        }
        val more = if (pageRows == null) client.next else next
        if (more.isNotEmpty()) body.put(body.button("Next page", false) {
            cursor = more
            open(null)
        }, top = 12)
        val bottom = put(context.row().apply { pad(18, 8) })
        bottom.put(context.label(if (loading) "Loading…" else client.label, 15, R.color.inbox_muted)
            .singleLineLabel(), 0, weight = 1f)
        bottom.put(bottom.button("＋  New task") { newTask() }, WRAP_CONTENT)
        if (resources.configuration.screenWidthDp < 620) {
            rule()
            put(InboxNavigation(context).apply {
                select(InboxTab.AGENTS)
                navigate = { tab -> if (tab != InboxTab.AGENTS) home?.navigate(tab) }
            }, height = context.dp(64))
        }
    }

    private fun browse(query: String) {
        filter = query
        cursor = ""
        pageRows = if (archived || query.isNotEmpty()) emptyList() else null
        next = ""
        open(null)
    }

    private fun search() {
        val input = EditText(requireContext()).apply {
            setSingleLine()
            setText(filter)
            pad(24, 12)
        }
        MaterialAlertDialogBuilder(requireContext()).setTitle("Search sessions").setView(input)
            .setPositiveButton("Search") { _, _ -> browse(input.text.toString().trim().take(128)) }
            .setNegativeButton(android.R.string.cancel, null).show()
    }

    private fun newTask() {
        val projects = (listOf("") + (pageRows.orEmpty() + client.recent).map { it.cwd }).distinct()
        val choices = projects.map { it.ifEmpty { "Host default" } }.toTypedArray()
        MaterialAlertDialogBuilder(requireContext()).setTitle("New task · Choose project")
            .setItems(choices) { _, index ->
                workingDir = projects[index]
                archived = false
                cursor = ""
                filter = ""
                pageRows = null
                open("")
                view?.findViewById<EditText>(R.id.agent_message)?.let {
                    it.requestFocus()
                    ViewCompat.getWindowInsetsController(it)?.show(WindowInsetsCompat.Type.ime())
                }
            }.show()
    }

    private fun LinearLayout.summary(item: AgentSession) {
        val waiting = item.state == "approval"
        val card = put(context.column().apply {
            panel(R.color.conversation_secondary_background, 18, if (waiting) R.color.inbox_amber else 0)
            pad(16, 14)
            action { open(item.id) }
        }, top = 9)
        val row = card.put(context.row())
        row.put(context.icon(item.avatar), context.dp(48), context.dp(48))
        row.space(12)
        val titles = row.put(context.column(), 0, weight = 1f)
        titles.put(context.label(item.title, 18, bold = true).apply {
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
        })
        titles.put(context.label(item.cwd, 14, R.color.inbox_muted).singleLineLabel(), top = 3)
        card.space(10)
        card.rule()
        val status = card.put(context.row(), top = 8)
        val tint = if (waiting) R.color.inbox_amber else R.color.colorPrimary
        status.put(context.label(item.status, 15, tint, true), 0, weight = 1f)
        val date = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.SHORT)
        status.put(context.label(date.format(java.util.Date(item.updated * 1000)), 13, R.color.inbox_muted), WRAP_CONTENT)
        if (waiting) card.put(card.button("Review request") { open(item.id) }, top = 12)
    }

    private fun LinearLayout.chat(id: String) {
        val data = detail
        val item = data?.optJSONObject("session")?.let { AgentSession.parse(it) }
            ?: (pageRows ?: client.recent).find { it.id == id }
        val bar = header()
        bar.control(R.drawable.baseline_arrow_back_24, "Back") {
            requireActivity().onBackPressedDispatcher.onBackPressed()
        }
        bar.put(context.icon(item?.avatar ?: R.drawable.agent_atlas), context.dp(44), context.dp(44))
        bar.space(10)
        val title = bar.put(context.column(), 0, weight = 1f)
        title.put(context.label(item?.title ?: if (id.isEmpty()) "New task" else "Codex", 19, bold = true)
            .singleLineLabel())
        val project = item?.cwd ?: workingDir.ifEmpty { "Host default" }
        title.put(context.label("${client.label} · $project", 14, R.color.inbox_muted).singleLineLabel(), top = 3)
        title.action {
            MaterialAlertDialogBuilder(context).setTitle(item?.title ?: "New task")
                .setMessage("${client.label}\n$project").setPositiveButton(android.R.string.ok, null).show()
        }
        if (id.isNotEmpty()) bar.control(R.drawable.baseline_history_24, "Refresh session") {
            if (older.isEmpty()) load() else open(id)
        }
        val body = page()
        val state = when {
            busy -> "Sending…"
            id.isEmpty() -> "Describe the work for Codex"
            data == null -> "Loading session…"
            older.isNotEmpty() -> "Earlier messages"
            else -> item?.status.orEmpty()
        }
        body.note("Codex · $state").apply { gravity = Gravity.CENTER }
        val nextPage = data?.optString("next").orEmpty()
        if (nextPage.isNotEmpty()) body.put(body.button("Earlier messages", false) { open(id, nextPage) })
        val messages = data?.optJSONArray("messages")
        if (messages != null) for (index in 0 until messages.length()) {
            val message = messages.getJSONObject(index)
            val sent = message.optString("role") == "user"
            val text = message.optString("text")
            if (message.optString("role") == "status") {
                body.note(text)
            } else {
                val bubble = body.put(context.label(text, 16,
                    if (sent) R.color.white else R.color.colorOnSurface).apply {
                    panel(if (sent) R.color.conversation_primary_background else R.color.conversation_secondary_background, 16)
                    pad(14, 11)
                    setTextIsSelectable(true)
                }, WRAP_CONTENT, top = 12)
                if (sent) (bubble.layoutParams as LinearLayout.LayoutParams).gravity = Gravity.END
            }
        }
        if (failure.isNotEmpty()) body.note(failure, true).action { load() }
        when {
            older.isNotEmpty() -> body.put(body.button("Latest messages") { open(id) }, top = 14)
            archived -> body.put(body.button("Restore session") {
                confirm("Restore session?", item?.title.orEmpty()) { act("restore", JSONObject()) }
            }, top = 12)
            data == null && id.isNotEmpty() -> {
                if (failure.isNotEmpty()) body.put(body.button("Retry", false) { load() })
            }
            else -> {
                val approval = data?.optJSONObject("approval")
                val turn = data?.optString("turn").orEmpty()
                if (approval != null) body.approval(approval)
                if (turn.isNotEmpty()) {
                    body.put(body.button("Stop task", false) {
                        confirm("Stop this turn?", item?.title.orEmpty()) {
                            act("stop", JSONObject().put("turn", turn))
                        }
                    }, top = 12)
                } else if (data?.optBoolean("readOnly") == true) {
                    body.note("This session needs attention on the host.")
                } else if (approval == null) composer(id)
            }
        }
    }

    private fun confirm(title: String, message: String, action: () -> Unit) {
        MaterialAlertDialogBuilder(requireContext()).setTitle(title).setMessage(message)
            .setPositiveButton(android.R.string.ok) { _, _ -> action() }
            .setNegativeButton(android.R.string.cancel, null).show()
    }

    private fun LinearLayout.approval(request: JSONObject) {
        val card = put(context.column().apply {
            panel(R.color.conversation_secondary_background, 16, R.color.inbox_amber)
            minimumWidth = context.dp(440)
            pad(16, 12)
        }, WRAP_CONTENT, top = 12)
        card.put(context.label("Approval needed · " + request.optString("kind"), 16, R.color.inbox_amber, true))
        val details = request.optString("detail")
        card.put(context.label(details, 15).apply { setTextIsSelectable(true) }, top = 10)
        val token = request.optString("token")
        fun decide(accept: Boolean) {
            act("decide", JSONObject().put("token", token).put("accept", accept))
        }
        if (token.isEmpty()) {
            card.note("Review this request in Codex on the host.")
            return
        }
        val actions = card.put(context.row(), top = 12)
        actions.put(button("Decline", false) { decide(false) }, 0, weight = 1f)
        if (request.optBoolean("canAccept")) {
            actions.space(12)
            actions.put(button("Approve once") {
                confirm("Approve once on ${client.label}?", details) { decide(true) }
            }, 0, weight = 1.3f)
        } else card.note("Full review is required on the host.")
    }

    private fun LinearLayout.composer(id: String) {
        val row = put(context.row().apply { pad(14, 9) })
        val input = row.put(EditText(context).apply {
            this.id = R.id.agent_message
            isSaveEnabled = false
            hint = if (id.isEmpty()) "Describe a task" else "Message Codex"
            setHintTextColor(context.getColor(R.color.inbox_muted))
            setTextColor(context.getColor(R.color.colorOnSurface))
            setText(drafts[id])
            setSelection(length())
            textSize = 16f
            minHeight = context.dp(48)
            maxLines = 4
            isEnabled = !busy
            panel(R.color.conversation_message_input_background, 24, R.color.inbox_rule)
            pad(16, 10)
            doAfterTextChanged { drafts[id] = it.toString() }
        }, 0, WRAP_CONTENT, 1f)
        row.space(9)
        row.put(context.icon(R.drawable.baseline_send_24, R.color.colorOnPrimary).apply {
            panel(R.color.colorPrimary, 24)
            pad(12)
            contentDescription = "Send to Codex"
            isEnabled = !busy
            alpha = if (busy) 0.5f else 1f
            action {
                val text = input.text.toString().trim()
                if (text.isEmpty()) return@action
                if (text.toByteArray().size > 12000) {
                    Toast.makeText(context, "Keep the message under 12 KB.", Toast.LENGTH_SHORT).show()
                    return@action
                }
                val fields = JSONObject().put("text", text)
                if (id.isEmpty()) act("start", fields.put("cwd", workingDir))
                else act("send", fields)
            }
        }, context.dp(48), context.dp(48))
    }
}
