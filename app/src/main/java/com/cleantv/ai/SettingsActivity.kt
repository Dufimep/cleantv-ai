package com.cleantv.ai

import android.app.Activity
import android.os.Bundle
import android.view.View
import android.widget.TextView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

class SettingsActivity : Activity() {

    private lateinit var prefs: Prefs
    private lateinit var client: CloudClient
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private lateinit var apiKey: android.widget.EditText
    private lateinit var baseUrl: android.widget.EditText
    private lateinit var model: android.widget.EditText
    private lateinit var dnsHost: android.widget.EditText
    private lateinit var dnsStatus: TextView
    private lateinit var accessInfo: TextView
    private lateinit var restoreInfo: TextView
    private lateinit var testResult: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        client = CloudClient(prefs)
        setContentView(R.layout.activity_settings)

        apiKey = findViewById(R.id.apiKey)
        baseUrl = findViewById(R.id.baseUrl)
        model = findViewById(R.id.model)
        dnsHost = findViewById(R.id.dnsHost)
        dnsStatus = findViewById(R.id.dnsStatus)
        accessInfo = findViewById(R.id.accessInfo)
        restoreInfo = findViewById(R.id.restoreInfo)
        testResult = findViewById(R.id.testResult)

        apiKey.setText(prefs.apiKey)
        baseUrl.setText(prefs.baseUrl)
        model.setText(prefs.model)
        dnsHost.setText(prefs.dnsHost)

        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }
        findViewById<View>(R.id.btnSave).setOnClickListener {
            saveFields()
            UI.toast(this, "Pengaturan disimpan")
            refreshAll()
        }
        findViewById<View>(R.id.btnTest).setOnClickListener { testConnection() }
        findViewById<View>(R.id.btnDnsOn).setOnClickListener { setDns(true) }
        findViewById<View>(R.id.btnDnsOff).setOnClickListener { setDns(false) }
        findViewById<View>(R.id.btnRecheck).setOnClickListener { refreshAll() }
        findViewById<View>(R.id.btnCopyGrant).setOnClickListener {
            val cmd = "adb connect ${Sys.localIp() ?: "<IP_TV>"}:5555\n" +
                "adb shell pm grant com.cleantv.ai android.permission.WRITE_SECURE_SETTINGS"
            UI.copy(this, "izin", cmd)
        }
        findViewById<View>(R.id.btnRestore).setOnClickListener { restore() }
    }

    override fun onResume() {
        super.onResume()
        refreshAll()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun saveFields() {
        prefs.apiKey = apiKey.text.toString()
        prefs.baseUrl = baseUrl.text.toString()
        prefs.model = model.text.toString()
        prefs.dnsHost = dnsHost.text.toString()
    }

    private fun refreshAll() {
        refreshDns()
        refreshAccess()
        refreshRestore()
    }

    private fun refreshDns() {
        val dns = Sys.dns(this)
        val secure = Sys.canWriteSecure(this)
        dnsStatus.text = buildString {
            append("Status: ")
            append(if (dns.enabled) "AKTIF · ${dns.host}" else "tidak aktif (mode ${dns.mode})")
            append("\nIzin WRITE_SECURE_SETTINGS: ")
            append(if (secure) "ada" else "belum ada — salin perintah di bawah")
        }
    }

    private fun refreshAccess() {
        val ip = Sys.localIp() ?: "-"
        accessInfo.text = buildString {
            append("root             : ${if (Sys.isRooted()) "ya" else "tidak"}\n")
            append("device owner     : ${if (Sys.isDeviceOwner(this@SettingsActivity)) "ya" else "tidak"}\n")
            append("secure settings  : ${if (Sys.canWriteSecure(this@SettingsActivity)) "ya" else "tidak"}\n")
            append("IP TV            : $ip")
        }
    }

    private fun refreshRestore() {
        val count = prefs.disabled().size
        restoreInfo.text = if (count == 0) {
            "Tidak ada paket yang dinonaktifkan lewat aplikasi ini."
        } else {
            "$count paket tercatat dinonaktifkan lewat aplikasi ini."
        }
    }

    private fun setDns(enabled: Boolean) {
        saveFields()
        if (!Sys.canWriteSecure(this)) {
            UI.dialog(
                this,
                "Butuh izin",
                "Jalankan dari komputer:\n\nadb shell pm grant com.cleantv.ai android.permission.WRITE_SECURE_SETTINGS\n\n" +
                    "Tanpa izin ini app tidak bisa mengubah Private DNS.",
                "Salin perintah"
            ) {
                UI.copy(
                    this,
                    "izin",
                    "adb shell pm grant com.cleantv.ai android.permission.WRITE_SECURE_SETTINGS"
                )
            }
            return
        }
        val ok = Sys.setDns(this, enabled, prefs.dnsHost)
        UI.toast(this, if (ok) "Private DNS diperbarui" else "Gagal mengubah DNS")
        refreshDns()
    }

    private fun testConnection() {
        saveFields()
        if (!prefs.cloudReady) {
            testResult.setTextColor(getColor(R.color.warn))
            testResult.text = "Isi API key dulu untuk memakai AI cloud."
            return
        }
        testResult.setTextColor(getColor(R.color.muted))
        testResult.text = "Menguji…"
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    client.chat(
                        listOf(JSONObject().put("role", "user").put("content", "Balas hanya: OK")),
                        null
                    )
                }
            }
            result.onSuccess {
                testResult.setTextColor(getColor(R.color.ok))
                testResult.text = "Tersambung: " + it.optString("content").take(80)
            }.onFailure {
                testResult.setTextColor(getColor(R.color.danger))
                testResult.text = "Gagal: " + (it.message ?: "tidak diketahui").take(180)
            }
        }
    }

    private fun restore() {
        val count = prefs.disabled().size
        if (count == 0) {
            UI.toast(this, "Tidak ada yang perlu dipulihkan")
            return
        }
        UI.confirm(
            this,
            "Pulihkan $count paket?",
            "Semua paket yang dinonaktifkan lewat aplikasi ini akan diaktifkan kembali.",
            "Pulihkan"
        ) {
            scope.launch {
                val r = withContext(Dispatchers.IO) { Debloater.restore(this@SettingsActivity, prefs) }
                UI.dialog(this@SettingsActivity, "Pemulihan", r.message)
                refreshRestore()
                refreshAccess()
            }
        }
    }
}
