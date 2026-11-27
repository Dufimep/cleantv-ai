package com.cleantv.ai

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

class MainActivity : Activity() {

    private lateinit var prefs: Prefs
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private lateinit var statStorage: TextView
    private lateinit var statStorageSub: TextView
    private lateinit var statRam: TextView
    private lateinit var statRamSub: TextView
    private lateinit var statDns: TextView
    private lateinit var statDnsSub: TextView
    private lateinit var homeBadge: TextView
    private lateinit var statusSub: TextView
    private lateinit var appRow: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        setContentView(R.layout.activity_main)

        statStorage = findViewById(R.id.statStorage)
        statStorageSub = findViewById(R.id.statStorageSub)
        statRam = findViewById(R.id.statRam)
        statRamSub = findViewById(R.id.statRamSub)
        statDns = findViewById(R.id.statDns)
        statDnsSub = findViewById(R.id.statDnsSub)
        homeBadge = findViewById(R.id.homeBadge)
        statusSub = findViewById(R.id.cardStatusSub)
        appRow = findViewById(R.id.appRow)

        findViewById<View>(R.id.cardClean).setOnClickListener { cleanNow() }
        findViewById<View>(R.id.cardDns).setOnClickListener { toggleDns() }
        findViewById<View>(R.id.cardDebloat).setOnClickListener {
            startActivity(Intent(this, DebloatActivity::class.java))
        }
        findViewById<View>(R.id.cardAgent).setOnClickListener {
            startActivity(Intent(this, AgentActivity::class.java))
        }
        findViewById<View>(R.id.cardGuide).setOnClickListener {
            startActivity(Intent(this, GuideActivity::class.java))
        }
        findViewById<View>(R.id.cardSettings).setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        findViewById<View>(R.id.cardStatus).setOnClickListener { showStatus() }
        findViewById<View>(R.id.openApps).setOnClickListener {
            startActivity(Intent(this, AppsActivity::class.java))
        }

        homeBadge.setOnClickListener {
            if (!isDefaultHome()) {
                runCatching { startActivity(Intent(Settings.ACTION_HOME_SETTINGS)) }
                    .onFailure { UI.toast(this, "Buka Settings → Apps → Default home untuk memilih CleanTV") }
            }
        }

        findViewById<View>(R.id.cardClean).requestFocus()
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    @Deprecated("Back di launcher sebaiknya tidak menutup layar")
    override fun onBackPressed() {
        if (!isDefaultHome()) super.onBackPressed()
    }

    private fun isDefaultHome(): Boolean {
        return try {
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            val res = packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
            res?.activityInfo?.packageName == packageName
        } catch (e: Exception) {
            false
        }
    }

    private fun refresh() {
        val isHome = isDefaultHome()
        homeBadge.text = if (isHome) "LAUNCHER AKTIF" else "JADIKAN LAUNCHER"

        scope.launch {
            val snapshot = withContext(Dispatchers.IO) {
                Snapshot(
                    storage = Sys.storage(),
                    memory = Sys.memory(this@MainActivity),
                    dns = Sys.dns(this@MainActivity),
                    apps = AppsRepo.load(this@MainActivity),
                    rooted = Sys.isRooted(),
                    owner = Sys.isDeviceOwner(this@MainActivity),
                    secure = Sys.canWriteSecure(this@MainActivity),
                    ip = Sys.localIp()
                )
            }

            val st = snapshot.storage
            val usedPct = if (st.total > 0) ((st.total - st.free) * 100 / st.total) else 0
            statStorage.text = Sys.formatBytes(st.free)
            statStorageSub.text = "bebas dari ${Sys.formatBytes(st.total)} · $usedPct% terpakai"

            statRam.text = Sys.formatBytes(snapshot.memory.avail)
            statRamSub.text = "bebas dari ${Sys.formatBytes(snapshot.memory.total)}"

            if (snapshot.dns.enabled) {
                statDns.text = "AKTIF"
                statDnsSub.text = snapshot.dns.host ?: prefs.dnsHost
            } else {
                statDns.text = "OFF"
                statDnsSub.text = "ketuk untuk mengaktifkan"
            }

            statusSub.text = when {
                snapshot.rooted -> "akses root"
                snapshot.owner -> "device owner"
                snapshot.secure -> "izin ADB terbatas"
                else -> "akses dasar"
            }

            populateApps(snapshot.apps.take(14))
        }
    }

    private fun populateApps(apps: List<AppEntry>) {
        appRow.removeAllViews()
        if (apps.isEmpty()) {
            val tv = TextView(this)
            tv.text = "Tidak ada aplikasi terdeteksi."
            tv.setTextColor(getColor(R.color.muted))
            tv.textSize = 13f
            appRow.addView(tv)
            return
        }
        val inflater = LayoutInflater.from(this)
        for (app in apps) {
            val view = inflater.inflate(R.layout.item_app, appRow, false)
            view.findViewById<ImageView>(R.id.appIcon).setImageDrawable(app.icon ?: getDrawable(R.drawable.ic_apps))
            view.findViewById<TextView>(R.id.appLabel).text = app.label
            view.setOnClickListener {
                if (!AppsRepo.launch(this, app.pkg)) UI.toast(this, "Tidak bisa membuka ${app.label}")
            }
            view.setOnLongClickListener {
                runCatching { startActivity(AppsRepo.detailsIntent(this, app.pkg)) }
                true
            }
            appRow.addView(view)
        }
    }

    private fun cleanNow() {
        UI.toast(this, "Membersihkan TV…")
        scope.launch {
            val result = withContext(Dispatchers.IO) { Sys.clean(this@MainActivity) }
            refresh()
            UI.dialog(
                this@MainActivity,
                "TV lebih bersih",
                "Cache dibersihkan: ${Sys.formatBytes(result.cacheFreed)}\n" +
                    "Proses latar ditutup: ${result.appsTrimmed}\n" +
                    "RAM dibebaskan: ${Sys.formatBytes(result.ramFreed)}\n\n" +
                    "Catatan: cache aplikasi lain hanya bisa dibersihkan oleh sistem atau root."
            )
        }
    }

    private fun toggleDns() {
        val dns = Sys.dns(this)
        if (!Sys.canWriteSecure(this)) {
            showDnsPermission()
            return
        }
        val target = !dns.enabled
        val ok = Sys.setDns(this, target, prefs.dnsHost)
        if (ok) {
            UI.toast(this, if (target) "Perisai iklan aktif" else "Perisai iklan dimatikan")
            refresh()
        } else {
            UI.toast(this, "Gagal mengubah DNS")
        }
    }

    private fun showDnsPermission() {
        val ip = Sys.localIp() ?: "<IP_TV>"
        val cmd = "adb connect $ip:5555\n" +
            "adb shell pm grant com.cleantv.ai android.permission.WRITE_SECURE_SETTINGS"
        UI.dialog(
            this,
            "Butuh izin sekali",
            "Blokir iklan memakai Private DNS. Beri izin sekali dari komputer (tanpa root):\n\n$cmd\n\n" +
                "Setelah itu tombol ini langsung berfungsi.",
            "Salin perintah"
        ) { UI.copy(this, "izin", cmd) }
    }

    private fun showStatus() {
        scope.launch {
            val text = withContext(Dispatchers.IO) {
                val st = Sys.storage()
                val mem = Sys.memory(this@MainActivity)
                val dns = Sys.dns(this@MainActivity)
                val apps = runCatching { AppsRepo.load(this@MainActivity).size }.getOrDefault(0)
                val used = if (st.total > 0) (st.total - st.free) * 100 / st.total else 0
                buildString {
                    append("Penyimpanan: ${Sys.formatBytes(st.free)} bebas dari ${Sys.formatBytes(st.total)} ($used% terpakai)\n")
                    append("Memori: ${Sys.formatBytes(mem.avail)} bebas dari ${Sys.formatBytes(mem.total)}\n")
                    append("Perisai iklan: ${if (dns.enabled) "aktif (${dns.host})" else "tidak aktif"}\n")
                    append("Root: ${if (Sys.isRooted()) "ya" else "tidak"}\n")
                    append("Device owner: ${if (Sys.isDeviceOwner(this@MainActivity)) "ya" else "tidak"}\n")
                    append("Izin WRITE_SECURE_SETTINGS: ${if (Sys.canWriteSecure(this@MainActivity)) "ya" else "tidak"}\n")
                    append("IP TV: ${Sys.localIp() ?: "-"}\n")
                    append("Aplikasi terdeteksi: $apps")
                }
            }
            UI.dialog(this@MainActivity, "Status Sistem", text)
        }
    }

    private data class Snapshot(
        val storage: Sys.Storage,
        val memory: Sys.Memory,
        val dns: Sys.Dns,
        val apps: List<AppEntry>,
        val rooted: Boolean,
        val owner: Boolean,
        val secure: Boolean,
        val ip: String?
    )
}
