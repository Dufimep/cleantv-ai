package com.cleantv.ai

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.speech.RecognizerIntent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

class AgentActivity : Activity() {

    private lateinit var prefs: Prefs
    private lateinit var agent: LocalAgent
    private lateinit var client: CloudClient
    private lateinit var adapter: MessageAdapter
    private lateinit var recycler: RecyclerView
    private lateinit var input: EditText
    private lateinit var mode: TextView
    private lateinit var btnSend: ImageView
    private lateinit var btnMic: ImageView

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val history = ArrayList<JSONObject>()
    private var busy = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        agent = LocalAgent(this, prefs)
        client = CloudClient(prefs)
        setContentView(R.layout.activity_agent)

        recycler = findViewById(R.id.messages)
        input = findViewById(R.id.input)
        mode = findViewById(R.id.agentMode)
        btnSend = findViewById(R.id.btnSend)
        btnMic = findViewById(R.id.btnMic)

        adapter = MessageAdapter()
        recycler.layoutManager = LinearLayoutManager(this).apply { stackFromEnd = true }
        recycler.adapter = adapter

        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }
        btnSend.setOnClickListener { send(input.text.toString()) }
        btnMic.setOnClickListener { listen() }
        input.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEND || actionId == EditorInfo.IME_ACTION_DONE) {
                send(input.text.toString())
                true
            } else {
                false
            }
        }

        if (prefs.cloudReady) {
            history.add(
                JSONObject()
                    .put("role", "system")
                    .put("content", SYSTEM_PROMPT)
            )
        }

        addMessage(
            false,
            "Halo! Saya CleanTV AI. Saya bisa membersihkan TV, mengatur blokir iklan, membuka aplikasi, dan membaca status.\n\n" +
                "Coba: “bersihkan tv”, “blokir iklan”, “buka youtube”, atau “status”."
        )
    }

    override fun onResume() {
        super.onResume()
        mode.text = if (prefs.cloudReady) "CLOUD · ${prefs.model}" else "LOKAL · OFFLINE"
        mode.setTextColor(if (prefs.cloudReady) getColor(R.color.accent) else getColor(R.color.muted))
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun send(raw: String) {
        val text = raw.trim()
        if (text.isEmpty()) return
        if (busy) {
            UI.toast(this, "Tunggu sebentar…")
            return
        }
        input.setText("")
        addMessage(true, text)
        if (prefs.cloudReady) {
            cloudSend(text)
        } else {
            localSend(text)
        }
    }

    private fun localSend(text: String) {
        val reply = agent.handle(text)
        addMessage(false, reply.text)
        runAction(reply.action)
    }

    private fun cloudSend(text: String) {
        scope.launch {
            setBusy(true)
            history.add(JSONObject().put("role", "user").put("content", text))
            try {
                var rounds = 0
                var finished = false
                while (rounds < 5 && !finished) {
                    val message = withContext(Dispatchers.IO) { client.chat(history, Tools.SPEC) }
                    history.add(message)
                    val calls = message.optJSONArray("tool_calls")
                    if (calls == null || calls.length() == 0) {
                        val content = message.optString("content", "").ifBlank { "(tidak ada jawaban)" }
                        addMessage(false, content)
                        finished = true
                    } else {
                        for (i in 0 until calls.length()) {
                            val call = calls.getJSONObject(i)
                            val fn = call.optJSONObject("function")
                            val name = fn?.optString("name") ?: ""
                            val args = fn?.optString("arguments", "{}") ?: "{}"
                            val result = Tools.execute(this@AgentActivity, name, args, prefs)
                            history.add(
                                JSONObject()
                                    .put("role", "tool")
                                    .put("tool_call_id", call.optString("id"))
                                    .put("content", result)
                            )
                        }
                        rounds++
                    }
                }
                if (!finished) addMessage(false, "Selesai (batas langkah agen tercapai).")
                trimHistory()
            } catch (e: Exception) {
                addMessage(
                    false,
                    "AI cloud tidak bisa dihubungi: ${e.message}\nSaya lanjut dengan mode lokal."
                )
                localSend(text)
            } finally {
                setBusy(false)
            }
        }
    }

    private fun runAction(action: AgentAction) {
        when (action) {
            is AgentAction.Clean -> scope.launch {
                setBusy(true)
                val r = withContext(Dispatchers.IO) { Sys.clean(this@AgentActivity) }
                addMessage(
                    false,
                    "Selesai. Cache ${Sys.formatBytes(r.cacheFreed)} dibersihkan, " +
                        "${r.appsTrimmed} proses latar ditutup, ${Sys.formatBytes(r.ramFreed)} RAM dibebaskan."
                )
                setBusy(false)
            }
            is AgentAction.SetDns -> {
                if (!Sys.canWriteSecure(this)) {
                    addMessage(false, "Izin belum ada. Jalankan perintah izin di Panduan ADB, lalu coba lagi.")
                } else {
                    val ok = Sys.setDns(this, action.enabled, prefs.dnsHost)
                    addMessage(
                        false,
                        if (ok && action.enabled) {
                            "Perisai iklan aktif lewat ${prefs.dnsHost}. Iklan di app lain akan diblokir; iklan di dalam YouTube tetap tidak bisa dihapus."
                        } else if (ok) {
                            "Perisai iklan dimatikan. Private DNS kembali ke mode normal."
                        } else {
                            "Gagal mengubah Private DNS."
                        }
                    )
                }
            }
            is AgentAction.OpenApp -> {
                val app = AppsRepo.find(this, action.query)
                if (app == null) {
                    addMessage(false, "Aplikasi \"${action.query}\" tidak ditemukan.")
                } else if (!AppsRepo.launch(this, app.pkg)) {
                    addMessage(false, "Gagal membuka ${app.label}.")
                }
            }
            AgentAction.OpenApps -> startActivity(Intent(this, AppsActivity::class.java))
            AgentAction.OpenSettings -> startActivity(Intent(this, SettingsActivity::class.java))
            AgentAction.OpenGuide -> startActivity(Intent(this, GuideActivity::class.java))
            AgentAction.OpenDebloat -> startActivity(Intent(this, DebloatActivity::class.java))
            AgentAction.None -> Unit
        }
    }

    private fun addMessage(isUser: Boolean, text: String) {
        adapter.add(ChatMessage(isUser, text))
        recycler.post { recycler.scrollToPosition(adapter.itemCount - 1) }
    }

    private fun setBusy(value: Boolean) {
        busy = value
        btnSend.alpha = if (value) 0.4f else 1f
        btnMic.alpha = if (value) 0.4f else 1f
        if (value) mode.text = "BERPIKIR…" else {
            mode.text = if (prefs.cloudReady) "CLOUD · ${prefs.model}" else "LOKAL · OFFLINE"
        }
    }

    private fun trimHistory() {
        if (history.size <= 26) return
        val system = history.firstOrNull { it.optString("role") == "system" }
        val rest = history.filter { it.optString("role") != "system" }
        val keep = rest.takeLast(24)
        history.clear()
        if (system != null) history.add(system)
        history.addAll(keep)
    }

    private fun listen() {
        if (busy) return
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "id-ID")
            .putExtra(RecognizerIntent.EXTRA_PROMPT, "Bicara sekarang…")
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(intent, REQ_SPEECH)
        } catch (e: Exception) {
            UI.toast(this, "Tidak ada layanan suara di perangkat ini. Ketik saja perintahnya.")
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_SPEECH && resultCode == RESULT_OK) {
            val results = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            val text = results?.firstOrNull()
            if (!text.isNullOrBlank()) send(text)
        }
    }

    companion object {
        private const val REQ_SPEECH = 77

        private const val SYSTEM_PROMPT =
            "Kamu adalah CleanTV AI, asisten yang berjalan di Android TV. " +
                "Tugasmu menjaga TV tetap bersih, cepat, dan bebas iklan. " +
                "Gunakan tool yang tersedia untuk membaca status atau melakukan aksi; jangan mengarang hasil. " +
                "Jika tool gagal karena izin, jelaskan perintah ADB yang perlu dijalankan. " +
                "Jangan pernah menyarankan menonaktifkan paket sistem inti; untuk debloat, arahkan pengguna ke layar Debloat agar diverifikasi. " +
                "Jawab singkat, maksimal 4 kalimat, bahasa Indonesia santai, tanpa format markdown."
    }
}
