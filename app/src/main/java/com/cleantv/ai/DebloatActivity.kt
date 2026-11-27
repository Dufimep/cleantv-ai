package com.cleantv.ai

import android.app.Activity
import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class DebloatActivity : Activity() {

    private lateinit var prefs: Prefs
    private lateinit var adapter: BloatAdapter
    private lateinit var modeChip: TextView
    private lateinit var modeInfo: TextView
    private lateinit var warning: TextView
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        setContentView(R.layout.activity_debloat)

        modeChip = findViewById(R.id.modeChip)
        modeInfo = findViewById(R.id.modeInfo)
        warning = findViewById(R.id.warning)

        adapter = BloatAdapter(prefs.disabled())
        val list = findViewById<RecyclerView>(R.id.list)
        list.layoutManager = LinearLayoutManager(this)
        list.adapter = adapter

        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }
        findViewById<View>(R.id.btnSelectSafe).setOnClickListener {
            adapter.selectSafe()
            UI.toast(this, "${adapter.selected.size} paket dipilih")
        }
        findViewById<View>(R.id.btnApply).setOnClickListener { applySelected() }
        findViewById<View>(R.id.btnRestore).setOnClickListener { restore() }

        load()
    }

    override fun onResume() {
        super.onResume()
        refreshMode()
        adapter.disabled = prefs.disabled()
        adapter.notifyDataSetChanged()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun refreshMode() {
        val label = Debloater.accessLabel(this)
        modeChip.text = label
        modeChip.setTextColor(
            if (Debloater.hasAccess(this)) getColor(R.color.accent) else getColor(R.color.warn)
        )
        modeInfo.text = when {
            Sys.isRooted() -> "Root terdeteksi — paket bisa dinonaktifkan langsung dari sini."
            Sys.isDeviceOwner(this) -> "Device owner aktif — paket bisa ditangguhkan langsung dari sini."
            else -> "Belum ada akses. Pilih paket, lalu salin perintah ADB (tanpa root)."
        }
        warning.text = if (Debloater.hasAccess(this)) {
            "Kandidat dideteksi dari nama paket. Periksa dulu, jangan matikan app yang kamu pakai. Semua bisa dipulihkan lewat tombol Pulihkan."
        } else {
            "Kandidat dideteksi dari nama paket. Tanpa root/device owner, tombol Nonaktifkan akan menghasilkan perintah ADB yang bisa kamu jalankan dari komputer."
        }
    }

    private fun load() {
        scope.launch {
            val candidates = withContext(Dispatchers.IO) { BloatDb.candidates(this@DebloatActivity) }
            adapter.submit(candidates)
        }
    }

    private fun applySelected() {
        val chosen = adapter.selected
        if (chosen.isEmpty()) {
            UI.toast(this, "Pilih minimal satu paket")
            return
        }
        val pkgs = chosen.map { it.pkg }

        if (!Debloater.hasAccess(this)) {
            val script = Debloater.adbScript(this, pkgs)
            UI.dialog(
                this,
                "Jalankan dari komputer",
                script,
                "Salin perintah"
            ) { UI.copy(this, "debloat", script) }
            return
        }

        UI.confirm(
            this,
            "Nonaktifkan ${pkgs.size} paket?",
            "Paket akan dinonaktifkan, bukan di-uninstall. Kamu bisa memulihkannya kapan saja dari tombol Pulihkan.",
            "Nonaktifkan"
        ) {
            scope.launch {
                val result = withContext(Dispatchers.IO) { Debloater.disable(this@DebloatActivity, pkgs, prefs) }
                adapter.disabled = prefs.disabled()
                adapter.notifyDataSetChanged()
                refreshMode()
                UI.dialog(this@DebloatActivity, "Hasil debloat", result.message)
            }
        }
    }

    private fun restore() {
        if (prefs.disabled().isEmpty()) {
            UI.toast(this, "Tidak ada paket yang tercatat")
            return
        }
        UI.confirm(
            this,
            "Pulihkan semua?",
            "Semua paket yang dinonaktifkan lewat aplikasi ini akan diaktifkan kembali.",
            "Pulihkan"
        ) {
            scope.launch {
                val result = withContext(Dispatchers.IO) { Debloater.restore(this@DebloatActivity, prefs) }
                adapter.disabled = prefs.disabled()
                adapter.notifyDataSetChanged()
                refreshMode()
                UI.dialog(this@DebloatActivity, "Pemulihan", result.message)
            }
        }
    }
}
