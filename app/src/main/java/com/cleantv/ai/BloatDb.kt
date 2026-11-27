package com.cleantv.ai

import android.content.Context
import android.content.pm.ApplicationInfo

data class BloatCandidate(
    val pkg: String,
    val label: String,
    val category: String,
    val reason: String,
    val confidence: Int
)

object BloatDb {

    /**
     * Paket yang tidak boleh disentuh. Ini menjaga TV tetap bisa boot, memutar HDMI,
     * memakai remote, keyboard, Play Services, dan launcher cadangan.
     */
    private val PROTECTED_EXACT = setOf(
        "android",
        "com.android.systemui",
        "com.android.settings",
        "com.android.tv.settings",
        "com.google.android.tv.settings",
        "com.android.packageinstaller",
        "com.google.android.packageinstaller",
        "com.android.permissioncontroller",
        "com.google.android.permissioncontroller",
        "com.android.shell",
        "com.android.bluetooth",
        "com.android.inputmethod.latin",
        "com.google.android.inputmethod.latin",
        "com.android.providers.tv",
        "com.android.tv",
        "com.google.android.tv",
        "com.android.vending",
        "com.google.android.gms",
        "com.google.android.gsf",
        "com.google.android.apps.tv.launcherx",
        "com.google.android.tvlauncher",
        "com.android.tv.launcher",
        "com.amazon.tv.launcher",
        "com.amazon.device.controllermanager",
        "com.cleantv.ai"
    )

    private val PROTECTED_PREFIXES = listOf(
        "com.android.",
        "com.google.android.gms",
        "com.google.android.gsf",
        "com.google.android.ext.",
        "android.ext."
    )

    private data class Rule(
        val words: List<String>,
        val category: String,
        val reason: String,
        val confidence: Int
    )

    private val RULES = listOf(
        Rule(listOf("patchwall"), "IKLAN", "PatchWall: baris iklan & rekomendasi", 3),
        Rule(listOf("adservice", "advert", "adtech", "adsdk", "ads"), "IKLAN", "Layanan iklan", 3),
        Rule(listOf("promo", "promotion", "sponsor"), "IKLAN", "Konten promosi", 3),
        Rule(listOf("recommend", "discover", "suggest"), "REKOMENDASI", "Baris rekomendasi/discover", 2),
        Rule(listOf("telemetry", "analytics", "tracking", "metrics", "statistic"), "PELACAK", "Telemetri/analitik", 2),
        Rule(listOf("shop", "store", "mall", "commerce"), "TOKO", "Toko/belanja bawaan", 2),
        Rule(listOf("gamecenter", "gamehub"), "PRELOAD", "Game bawaan", 1),
        Rule(listOf("news", "magazine"), "PRELOAD", "Konten berita bawaan", 1),
        Rule(listOf("upgrade", "ota"), "SISTEM", "Pembaru sistem — hati-hati", 1)
    )

    fun isProtected(pkg: String): Boolean {
        if (PROTECTED_EXACT.contains(pkg)) return true
        return PROTECTED_PREFIXES.any { pkg.startsWith(it) }
    }

    fun candidates(ctx: Context): List<BloatCandidate> {
        val pm = ctx.packageManager
        val out = ArrayList<BloatCandidate>()
        val apps = try {
            pm.getInstalledApplications(0)
        } catch (e: Exception) {
            emptyList<ApplicationInfo>()
        }
        for (app in apps) {
            val pkg = app.packageName
            if (pkg == ctx.packageName) continue
            if (isProtected(pkg)) continue
            val label = runCatching { pm.getApplicationLabel(app).toString() }.getOrDefault(pkg)
            val hay = "$pkg $label".lowercase()
            val rule = RULES.firstOrNull { r -> r.words.any { hay.contains(it) } } ?: continue
            out.add(BloatCandidate(pkg, label, rule.category, rule.reason, rule.confidence))
        }
        return out.sortedWith(
            compareByDescending<BloatCandidate> { it.confidence }
                .thenBy { it.category }
                .thenBy { it.label.lowercase() }
        )
    }
}
