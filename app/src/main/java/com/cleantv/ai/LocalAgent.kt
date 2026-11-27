package com.cleantv.ai

import android.content.Context

sealed class AgentAction {
    object Clean : AgentAction()
    object OpenApps : AgentAction()
    object OpenSettings : AgentAction()
    object OpenGuide : AgentAction()
    object OpenDebloat : AgentAction()
    data class SetDns(val enabled: Boolean) : AgentAction()
    data class OpenApp(val query: String) : AgentAction()
    object None : AgentAction()
}

data class LocalReply(val text: String, val action: AgentAction)

/**
 * Agen offline berbasis intent. Tidak butuh internet atau API key.
 * Bahasa Indonesia + Inggris, cukup toleran terhadap variasi kalimat.
 */
class LocalAgent(private val ctx: Context, private val prefs: Prefs) {

    fun handle(raw: String): LocalReply {
        val t = raw.trim().lowercase()
        if (t.isEmpty()) return LocalReply("Tulis atau ucapkan perintah, misalnya “bersihkan tv”.", AgentAction.None)

        val wantsDebloat = listOf("debloat", "bloat", "bawaan", "patchwall", "iklan sistem", "system ad").any { t.contains(it) }
        val wantsDnsOff = (t.contains("matikan") || t.contains("nonaktif") || t.contains("disable") || t.contains("off")) &&
            (t.contains("iklan") || t.contains("blokir") || t.contains("adblock") || t.contains("dns") || t.contains("shield"))
        val wantsDnsOn = (t.contains("blokir") || t.contains("block") || t.contains("adblock") || t.contains("pasang dns") ||
            t.contains("aktifkan dns") || t.contains("nyalakan dns") || t.contains("perisai"))
        val wantsStatus = listOf("status", "penyimpanan", "storage", "memori", "kondisi", "berapa", "sisa").any { t.contains(it) } ||
            t == "ram"
        val wantsClean = listOf("bersih", "clean", "hapus cache", "cache", "optimalkan", "optimize", "lemot", "lag", "lambat", "tutup app").any { t.contains(it) }
        val wantsApps = listOf("daftar aplikasi", "semua aplikasi", "lihat aplikasi", "apps", "aplikasi").any { t.contains(it) }
        val wantsGuide = listOf("adb", "panduan", "guide", "izin", "permission").any { t.contains(it) }
        val wantsSettings = listOf("pengaturan", "setting", "api key", "apikey", "cloud", "model", "openai").any { t.contains(it) }

        val openPrefix = listOf("buka ", "open ", "jalankan ", "launch ", "start ")
        val openCmd = openPrefix.firstOrNull { t.startsWith(it) }

        if (openCmd != null) {
            val query = raw.trim().substring(openCmd.length).trim()
            if (query.isNotEmpty()) {
                return LocalReply("Mencari dan membuka \"$query\"…", AgentAction.OpenApp(query))
            }
        }

        if (wantsDebloat) {
            return LocalReply(
                "Saya buka daftar kandidat bloat. Periksa dulu sebelum menonaktifkan — semua bisa dipulihkan.",
                AgentAction.OpenDebloat
            )
        }

        if (wantsDnsOff) {
            return LocalReply("Mematikan perisai iklan (Private DNS kembali normal)…", AgentAction.SetDns(false))
        }

        if (wantsDnsOn) {
            if (!Sys.canWriteSecure(ctx)) {
                return LocalReply(
                    "Izin belum ada. Jalankan sekali dari komputer:\n\nadb shell pm grant com.cleantv.ai android.permission.WRITE_SECURE_SETTINGS\n\nBuka Panduan ADB untuk detail.",
                    AgentAction.OpenGuide
                )
            }
            return LocalReply("Mengaktifkan perisai iklan lewat ${prefs.dnsHost}…", AgentAction.SetDns(true))
        }

        if (wantsStatus) return LocalReply(statusText(), AgentAction.None)

        if (wantsClean) {
            return LocalReply("Membersihkan cache, menutup proses latar, dan membebaskan memori…", AgentAction.Clean)
        }

        if (wantsApps) return LocalReply("Membuka daftar semua aplikasi.", AgentAction.OpenApps)
        if (wantsGuide) return LocalReply("Membuka panduan ADB & izin.", AgentAction.OpenGuide)
        if (wantsSettings) return LocalReply("Membuka pengaturan AI, DNS, dan pemulihan.", AgentAction.OpenSettings)

        if (t.contains("halo") || t.contains("hai") || t.contains("hello") || t.contains("hi")) {
            return LocalReply("Halo! Saya CleanTV AI. Coba: “bersihkan tv”, “blokir iklan”, “buka youtube”, atau “status”.", AgentAction.None)
        }

        return LocalReply(
            "Saya belum paham. Coba:\n• bersihkan tv\n• blokir iklan\n• status\n• debloat\n• buka <nama aplikasi>\n• pengaturan",
            AgentAction.None
        )
    }

    fun statusText(): String {
        val st = Sys.storage()
        val mem = Sys.memory(ctx)
        val dns = Sys.dns(ctx)
        val usedPct = if (st.total > 0) ((st.total - st.free) * 100 / st.total) else 0
        val shield = if (dns.enabled) "aktif (${dns.host})" else "tidak aktif"
        val mode = when {
            Sys.isRooted() -> "root"
            Sys.isDeviceOwner(ctx) -> "device owner"
            Sys.canWriteSecure(ctx) -> "izin ADB terbatas"
            else -> "tanpa izin ADB"
        }
        return buildString {
            append("Penyimpanan: ${Sys.formatBytes(st.free)} bebas dari ${Sys.formatBytes(st.total)} ($usedPct% terpakai).\n")
            append("Memori: ${Sys.formatBytes(mem.avail)} bebas dari ${Sys.formatBytes(mem.total)}.\n")
            append("Perisai iklan: $shield.\n")
            append("Mode akses: $mode.")
        }
    }
}
