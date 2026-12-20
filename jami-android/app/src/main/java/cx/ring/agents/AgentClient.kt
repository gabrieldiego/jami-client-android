// SPDX-License-Identifier: GPL-3.0-or-later
package cx.ring.agents

import android.os.Handler
import android.os.Looper
import android.util.Base64
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import cx.ring.R
import cx.ring.client.HomeActivity
import cx.ring.utils.DeviceUtils
import io.reactivex.rxjava3.disposables.CompositeDisposable
import org.json.JSONObject
import java.io.File
import java.security.SecureRandom
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.math.absoluteValue

data class AgentSession(val id: String, val title: String, val cwd: String, val state: String,
                        val updated: Long, val icon: String) {
    val avatar get() = when (icon) {
        "forge" -> R.drawable.agent_forge
        "scout" -> R.drawable.agent_scout
        else -> R.drawable.agent_atlas
    }
    val status get() = when (state) {
        "active" -> "Running"
        "approval" -> "Approval needed"
        "input" -> "Waiting for input"
        "error" -> "Needs attention"
        else -> "Ready"
    }
    val project get() = cwd.substringAfterLast('/').ifEmpty { cwd }

    companion object {
        fun parse(item: JSONObject) = AgentSession(item.getString("id"), item.getString("title"),
            item.getString("cwd"), item.getString("state"), item.optLong("updated"), item.optString("icon"))
    }
}

private class Pairing(data: JSONObject) {
    val peer = data.getString("peer")
    val account = data.getString("account")
    val label = data.getString("label")
    private val key = SecretKeySpec(Base64.decode(data.getString("key"), Base64.NO_WRAP), "AES")
    private val random = SecureRandom()
    private fun cipher(mode: Int, nonce: ByteArray, direction: String) =
        Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode, key, GCMParameterSpec(128, nonce))
            updateAAD("jami-codex/1/$direction".toByteArray())
        }

    fun seal(request: JSONObject): String {
        val nonce = ByteArray(12).also(random::nextBytes)
        val bytes = cipher(Cipher.ENCRYPT_MODE, nonce, "request").doFinal(request.toString().toByteArray())
        return Base64.encodeToString(nonce + bytes, Base64.NO_WRAP)
    }

    fun open(packet: String): JSONObject {
        require(packet.length in 40..48000)
        val bytes = Base64.decode(packet, Base64.NO_WRAP)
        val plain = cipher(Cipher.DECRYPT_MODE, bytes.copyOf(12), "response")
            .doFinal(bytes, 12, bytes.size - 12)
        return JSONObject(String(plain, Charsets.UTF_8))
    }
}

/** One owner per HomeActivity. Only a reply to a live request can update this device. */
class AgentClient(private val host: HomeActivity) : DefaultLifecycleObserver {
    private val accounts get() = host.mAccountService
    private val pair = runCatching {
        Pairing(JSONObject(File(host.noBackupFilesDir, "jami-codex.json").readText()))
    }.getOrNull()
    private val main = Handler(Looper.getMainLooper())
    private val subscriptions = CompositeDisposable()
    private val pending = mutableMapOf<String, (JSONObject) -> Unit>()
    val label = pair?.label ?: "Not paired"
    var recent = emptyList<AgentSession>()
        private set
    var status = if (pair == null) "Not paired" else "Connecting…"
        private set
    var inbox: (() -> Unit)? = null
    var overview: (() -> Unit)? = null
    var next = ""
        private set
    var updating = false
        private set
    private var foreground = false
    private val poll = object : Runnable {
        override fun run() {
            if (!foreground || pair == null) return
            refresh()
            main.postDelayed(this, 45000)
        }
    }

    init {
        val channel = pair
        if (channel != null) {
            subscriptions.add(accounts.agentPackets
                .filter { (account, from, _) ->
                    account == channel.account && from.substringAfter(':').lowercase() == channel.peer
                }.observeOn(DeviceUtils.uiScheduler)
                .subscribe({ (_, _, packet) ->
                    val reply = runCatching { channel.open(packet) }.getOrNull() ?: return@subscribe
                    if ((System.currentTimeMillis() / 1000 - reply.optLong("ts")).absoluteValue <= 300)
                        pending.remove(reply.optString("id"))?.invoke(reply)
                }, { status = "Disconnected" }))
            subscriptions.add(accounts.currentAccountSubject.observeOn(DeviceUtils.uiScheduler)
                .subscribe({ account ->
                    if (channel.account != account.accountId) {
                        pending.clear()
                        updating = false
                        recent = emptyList()
                        status = "Switch account"
                        inbox?.invoke()
                        overview?.invoke()
                    } else if (foreground) refresh()
                }, { status = "Disconnected" }))
        }
    }

    override fun onStart(owner: LifecycleOwner) {
        foreground = true
        main.post(poll)
    }

    override fun onStop(owner: LifecycleOwner) {
        foreground = false
        main.removeCallbacks(poll)
    }

    override fun onDestroy(owner: LifecycleOwner) {
        main.removeCallbacksAndMessages(null)
        pending.clear()
        subscriptions.dispose()
        overview = null
        inbox = null
    }

    fun refresh() {
        if (updating || pair == null || accounts.currentAccount?.accountId != pair.account) return
        updating = true
        request("list") { reply ->
            updating = false
            status = if (reply.has("error")) "Offline" else "Connected"
            if (!reply.has("error")) {
                recent = sessions(reply)
                next = reply.optString("next")
            }
            inbox?.invoke()
            overview?.invoke()
        }
    }

    fun sessions(reply: JSONObject): List<AgentSession> {
        val rows = reply.optJSONArray("threads") ?: return emptyList()
        return (0 until rows.length()).mapNotNull { i ->
            runCatching { AgentSession.parse(rows.getJSONObject(i)) }.getOrNull()
        }
    }

    fun request(op: String, fields: JSONObject = JSONObject(), done: (JSONObject) -> Unit) {
        fun error(reason: String) = JSONObject().put("error", reason)
        val channel = pair
        if (channel == null || accounts.currentAccount?.accountId != channel.account) {
            done(error("Select the paired Jami account on this tablet."))
            return
        }
        val id = UUID.randomUUID().toString()
        fields.put("id", id).put("op", op).put("ts", System.currentTimeMillis() / 1000)
        val packet = runCatching { channel.seal(fields) }.getOrNull()
        if (packet == null || packet.length > 48000 || pending.size >= 12) {
            done(error("Unable to send. Check the pairing or shorten the message."))
            return
        }
        pending[id] = done
        fun send() {
            if (!pending.containsKey(id)) return
            subscriptions.add(accounts.sendAgentPacket(channel.account, channel.peer, packet)
                .observeOn(DeviceUtils.uiScheduler)
                .subscribe({}, { pending.remove(id)?.invoke(error("Jami is unavailable.")) }))
        }
        send()
        // Retries reuse the same authenticated request ID. The host journals mutations.
        main.postDelayed({ if (foreground) send() }, 12000)
        main.postDelayed({
            pending.remove(id)?.invoke(error("No reply from $label. Refresh before retrying an action."))
        }, 32000)
    }
}
