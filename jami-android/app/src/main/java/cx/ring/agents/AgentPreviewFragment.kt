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
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import androidx.appcompat.widget.AppCompatImageView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import cx.ring.R
import cx.ring.fragments.HomeFragment

/**
 * A local, interactive design preview. Keep sample decisions and drafts out of
 * both the Jami message pipeline and Android's saved text state.
 */
class AgentPreviewFragment : Fragment() {
    private var agent: PreviewAgent? = null
    private var decision: Boolean? = null
    private var fromOverview = false
    private val samples = mutableMapOf<PreviewAgent, MutableList<String>>()
    private val drafts = mutableMapOf<PreviewAgent, String>()
    private val home get() = parentFragmentManager.findFragmentById(R.id.home_fragment) as? HomeFragment

    companion object {
        private const val KEY_AGENT = "previewAgent"
        fun newInstance(agent: PreviewAgent?) = AgentPreviewFragment().apply {
            arguments = Bundle().apply { putString(KEY_AGENT, agent?.name) }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        agent = (savedInstanceState ?: arguments)?.getString(KEY_AGENT)?.let(PreviewAgent::valueOf)
        fromOverview = savedInstanceState?.getBoolean("overview") ?: (agent == null)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(KEY_AGENT, agent?.name)
        outState.putBoolean("overview", fromOverview)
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

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) = render()

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        view?.post { if (view != null) render() }
    }

    fun backToOverview(): Boolean {
        if (!fromOverview || agent == null) return false
        agent = null
        render()
        return true
    }

    private fun render() {
        val column = view as? LinearLayout ?: return
        column.removeAllViews()
        val current = agent
        if (current == null) column.overview() else column.chat(current)
        home?.highlightPreview(current, fromOverview)
    }

    private fun info(title: String, text: String) {
        MaterialAlertDialogBuilder(requireContext()).setTitle(title).setMessage(text)
            .setPositiveButton(android.R.string.ok, null).show()
    }

    private fun previewInfo() = info(getString(R.string.inbox_preview), getString(R.string.inbox_preview_info))

    private fun LinearLayout.control(icon: Int, description: String, onClick: () -> Unit): View =
        put(context.icon(icon, R.color.colorOnSurface).apply {
            pad(12)
            contentDescription = description
            action(onClick)
        }, context.dp(48), context.dp(48))

    private fun LinearLayout.button(label: Int, primary: Boolean = true, onClick: () -> Unit) =
        context.label(getString(label), 16,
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

    private fun LinearLayout.overview() {
        val bar = header()
        bar.put(AppCompatImageView(context).apply {
            setImageResource(R.drawable.ic_jami)
            pad(4)
        }, context.dp(44), context.dp(44))
        bar.space(8)
        bar.put(context.label("Jami  " + getString(R.string.inbox_agents), 23, bold = true).singleLineLabel(),
            0, weight = 1f)
        val search = EditText(context).apply {
            hint = getString(R.string.inbox_search_agents)
            setSingleLine()
            visibility = View.GONE
            pad(16, 12)
        }
        bar.control(R.drawable.baseline_search_24, getString(R.string.inbox_search_agents)) {
            if (search.visibility == View.VISIBLE) {
                search.text.clear()
                search.visibility = View.GONE
            } else {
                search.visibility = View.VISIBLE
                search.requestFocus()
                ViewCompat.getWindowInsetsController(search)?.show(WindowInsetsCompat.Type.ime())
            }
        }
        bar.control(R.drawable.inbox_more, getString(R.string.inbox_preview)) { options() }
        put(search)
        put(context.label(getString(R.string.inbox_preview_only), 13, R.color.inbox_muted).apply {
            gravity = Gravity.CENTER
            pad(6)
        })
        val body = page()
        val sections = PreviewAgent.entries.map { item ->
            body.put(context.column().apply { summary(item) })
        }
        val empty = body.put(context.label(getString(R.string.inbox_no_agents)).apply { visibility = View.GONE })
        search.doAfterTextChanged { query ->
            val term = query.toString().trim()
            sections.forEachIndexed { index, section ->
                val item = PreviewAgent.entries[index]
                section.visibility = if ((item.title + " " + item.project).contains(term, true)) View.VISIBLE else View.GONE
            }
            empty.visibility = if (sections.none { it.visibility == View.VISIBLE }) View.VISIBLE else View.GONE
        }
        body.put(View(context), height = 0, weight = 1f)
        val create = body.button(R.string.inbox_new_task) { newTask() }
        create.setCompoundDrawablesRelativeWithIntrinsicBounds(
            context.getDrawable(R.drawable.inbox_plus)?.mutate()?.apply { setTint(context.getColor(R.color.colorOnPrimary)) },
            null, null, null)
        create.compoundDrawablePadding = context.dp(8)
        body.put(create, WRAP_CONTENT, top = 8)
        (create.layoutParams as LinearLayout.LayoutParams).gravity = Gravity.END
        if (resources.configuration.screenWidthDp < 620) {
            rule()
            put(InboxNavigation(context).apply {
                select(InboxTab.AGENTS)
                navigate = { tab -> if (tab != InboxTab.AGENTS) home?.navigate(tab) }
            }, height = context.dp(64))
        }
    }

    private fun LinearLayout.summary(item: PreviewAgent) {
        val waiting = item == PreviewAgent.ATLAS && decision == null
        val running = item == PreviewAgent.FORGE
        val heading = when {
            waiting -> R.string.inbox_attention
            running -> R.string.inbox_working
            else -> R.string.inbox_done
        }
        put(context.label(getString(heading).uppercase(), 13, R.color.inbox_muted, true).apply { letterSpacing = 0.13f })
        val card = put(context.column().apply {
            panel(R.color.conversation_secondary_background, 18, if (waiting) R.color.inbox_amber else 0)
            pad(16, 14)
            action { agent = item; render() }
        }, top = 9)
        val row = card.put(context.row())
        row.put(context.icon(item.avatar), context.dp(48), context.dp(48))
        row.space(12)
        val titles = row.put(context.column(), 0, weight = 1f)
        titles.put(context.label(item.title, 20, bold = true))
        titles.put(context.label(item.project, 14, R.color.inbox_muted).singleLineLabel(), top = 3)
        val status = when {
            waiting -> getString(R.string.inbox_approval)
            running -> getString(R.string.inbox_running)
            else -> item.time
        }
        row.put(context.label(status, 14, if (waiting) R.color.inbox_amber else R.color.colorPrimary, true), WRAP_CONTENT)
        card.space(12)
        card.rule()
        card.space(12)
        when (item) {
            PreviewAgent.ATLAS -> {
                if (waiting) {
                    card.requestTitle()
                    card.put(card.button(R.string.inbox_review_request) { agent = item; render() }, top = 13)
                } else card.decisionText()
            }
            PreviewAgent.FORGE -> card.tests()
            PreviewAgent.SCOUT -> {
                val done = card.put(context.row())
                done.put(context.icon(R.drawable.inbox_check, R.color.colorPrimary), context.dp(22), context.dp(22))
                done.space(8)
                done.put(context.label(getString(R.string.inbox_review_done), 17, bold = true), 0, weight = 1f)
                done.put(context.icon(R.drawable.inbox_arrow, R.color.inbox_muted), context.dp(20), context.dp(20))
            }
        }
        space(18)
    }

    private fun LinearLayout.tests() {
        put(context.label(getString(R.string.inbox_test_build), 18, bold = true))
        val line = put(context.row(), top = 11)
        val track = line.put(context.row(), 0, context.dp(6), 1f)
        track.put(View(context).apply { panel(R.color.colorPrimary, 4) }, 0, MATCH_PARENT, 3f)
        track.put(View(context).apply { panel(R.color.inbox_rule, 4) }, 0, MATCH_PARENT, 1f)
        line.space(12)
        line.put(context.label(getString(R.string.inbox_test_count), 14, R.color.inbox_muted), WRAP_CONTENT)
    }

    private fun LinearLayout.requestTitle() {
        put(context.label(getString(R.string.inbox_preview_request), 18, bold = true))
        put(context.label(getString(R.string.inbox_preview_size), 14, R.color.inbox_muted), top = 5)
    }

    private fun LinearLayout.decisionText() {
        put(context.label(getString(if (decision == true) R.string.inbox_approved else R.string.inbox_declined),
            15, R.color.colorPrimary, true))
    }

    private fun options() {
        MaterialAlertDialogBuilder(requireContext()).setTitle(R.string.inbox_preview)
            .setMessage(R.string.inbox_preview_info)
            .setNeutralButton(R.string.inbox_preview_reset) { _, _ ->
                samples.clear()
                drafts.clear()
                decision = null
                render()
            }.setPositiveButton(android.R.string.ok, null).show()
    }

    private fun newTask() {
        MaterialAlertDialogBuilder(requireContext()).setTitle(R.string.inbox_preview_new)
            .setItems(PreviewAgent.entries.map { it.title }.toTypedArray()) { _, i ->
                agent = PreviewAgent.entries[i]
                render()
                view?.findViewById<EditText>(R.id.preview_message)?.let {
                    it.requestFocus()
                    ViewCompat.getWindowInsetsController(it)?.show(WindowInsetsCompat.Type.ime())
                }
            }.show()
    }

    private fun LinearLayout.chat(item: PreviewAgent) {
        val bar = header()
        bar.control(R.drawable.baseline_arrow_back_24, getString(android.R.string.cancel)) {
            requireActivity().onBackPressedDispatcher.onBackPressed()
        }
        bar.put(context.icon(item.avatar), context.dp(44), context.dp(44))
        bar.space(11)
        val titles = bar.put(context.column(), 0, weight = 1f)
        val name = titles.put(context.row())
        name.put(context.label(item.title, 20, bold = true), WRAP_CONTENT)
        name.space(10)
        name.put(context.label(getString(R.string.inbox_agent_label), 12, R.color.inbox_muted).apply {
            pad(6, 2)
            panel(R.color.inbox_surface, 7, R.color.inbox_muted)
        }, WRAP_CONTENT)
        titles.put(context.label("Codex · " + item.project, 14, R.color.inbox_muted).singleLineLabel(), top = 2)
        bar.control(R.drawable.baseline_history_24, getString(R.string.inbox_preview_history)) {
            info(getString(R.string.inbox_preview_history), getString(item.prompt) + "\n\n" + getString(item.status))
        }
        bar.control(R.drawable.inbox_more, getString(R.string.inbox_preview)) { options() }
        val body = page()
        body.put(context.label(getString(R.string.inbox_preview_only), 13, R.color.inbox_muted).apply {
            gravity = Gravity.CENTER
            action { previewInfo() }
        })
        body.sent(getString(item.prompt))
        val reply = body.put(context.column().apply {
            panel(R.color.conversation_secondary_background, 16)
            minimumWidth = context.dp(440)
            pad(16, 12)
        }, WRAP_CONTENT, top = 12)
        when (item) {
            PreviewAgent.FORGE -> {
                reply.layoutParams.width = MATCH_PARENT
                reply.tests()
            }
            else -> {
                val message = if (item == PreviewAgent.ATLAS) R.string.inbox_preview_built else R.string.inbox_preview_reviewed
                reply.put(context.label(getString(message), 16), WRAP_CONTENT)
                reply.space(10)
                reply.rule()
                val changes = reply.put(context.row().apply {
                    minimumHeight = context.dp(42)
                    action { info(getString(R.string.inbox_preview), getString(R.string.inbox_changes_info)) }
                })
                changes.put(context.icon(R.drawable.inbox_code, R.color.colorPrimary), context.dp(22), context.dp(22))
                changes.space(8)
                changes.put(context.label(getString(R.string.inbox_view_changes), 15, R.color.colorPrimary, true), WRAP_CONTENT)
                changes.space(22)
                changes.put(context.label(getString(R.string.inbox_files), 14, R.color.inbox_muted), 0, weight = 1f)
                changes.put(context.icon(R.drawable.inbox_arrow, R.color.inbox_muted), context.dp(18), context.dp(18))
            }
        }
        if (item == PreviewAgent.ATLAS) body.approval()
        samples[item]?.forEach { body.sent(it) }
        composer(item, body)
    }

    private fun LinearLayout.approval() {
        // With only match-parent children and weighted buttons, wrap-content can
        // collapse to the padding. The parent still caps this width on phones.
        val card = put(context.column().apply {
            panel(R.color.conversation_secondary_background, 16, R.color.inbox_rule)
            minimumWidth = context.dp(440)
            pad(16, 12)
        }, WRAP_CONTENT, top = 12)
        if (decision != null) {
            card.decisionText()
            return
        }
        val heading = card.put(context.row())
        heading.put(context.icon(R.drawable.inbox_pending, R.color.inbox_amber), context.dp(20), context.dp(20))
        heading.space(8)
        heading.put(context.label(getString(R.string.inbox_approval), 15, R.color.inbox_amber, true), WRAP_CONTENT)
        card.space(8)
        card.requestTitle()
        val actions = card.put(context.row(), top = 12)
        actions.put(button(R.string.action_call_decline, false) { decision = false; render() }, 0, weight = 1f)
        actions.space(12)
        actions.put(button(R.string.inbox_approve_once) { decision = true; render() }, 0, weight = 1.3f)
    }

    private fun LinearLayout.sent(message: String) {
        val text = context.label(message, 16, R.color.white).apply {
            panel(R.color.conversation_primary_background, 16)
            pad(14, 10)
        }
        put(text, WRAP_CONTENT, top = 12)
        (text.layoutParams as LinearLayout.LayoutParams).gravity = Gravity.END
    }

    private fun LinearLayout.composer(item: PreviewAgent, body: LinearLayout) {
        val row = put(context.row().apply { pad(14, 9) })
        val field = row.put(context.row().apply {
            panel(R.color.conversation_message_input_background, 25, R.color.inbox_rule)
        }, 0, weight = 1f)
        field.control(R.drawable.baseline_attach_file_24, getString(R.string.share_label)) { previewInfo() }
        val input = field.put(EditText(context).apply {
            id = R.id.preview_message
            isSaveEnabled = false
            hint = getString(R.string.inbox_contact_agent, item.title)
            setHintTextColor(context.getColor(R.color.inbox_muted))
            setTextColor(context.getColor(R.color.colorOnSurface))
            setText(drafts[item])
            textSize = 16f
            setSingleLine()
            imeOptions = EditorInfo.IME_ACTION_SEND
            background = null
            pad(2, 8)
        }, 0, context.dp(48), 1f)
        row.space(9)
        val mic = row.put(context.icon(R.drawable.baseline_mic_24, R.color.colorOnPrimary).apply {
            panel(R.color.colorPrimary, 24)
            pad(12)
        }, context.dp(48), context.dp(48))
        fun updateAction() {
            val empty = input.text.isNullOrBlank()
            mic.setImageResource(if (empty) R.drawable.baseline_mic_24 else R.drawable.baseline_send_24)
            mic.contentDescription = getString(if (empty) R.string.conversation_send_audio else R.string.send_message)
        }
        updateAction()
        input.doAfterTextChanged {
            drafts[item] = it.toString()
            updateAction()
        }
        mic.action {
            val draft = input.text.toString().trim()
            if (draft.isEmpty()) previewInfo() else {
                samples.getOrPut(item) { mutableListOf() }.add(draft)
                input.text.clear()
                body.sent(draft)
                body.post { (body.parent as? ScrollView)?.fullScroll(View.FOCUS_DOWN) }
                Toast.makeText(context, R.string.inbox_preview_draft, Toast.LENGTH_SHORT).show()
            }
        }
        input.setOnEditorActionListener { _, action, _ -> action == EditorInfo.IME_ACTION_SEND && mic.performClick() }
    }
}
