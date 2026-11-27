package com.cleantv.ai

import android.content.Context

class Prefs(ctx: Context) {
    private val sp = ctx.applicationContext.getSharedPreferences("cleantv", Context.MODE_PRIVATE)

    var apiKey: String
        get() = sp.getString("api_key", "") ?: ""
        set(value) = sp.edit().putString("api_key", value.trim()).apply()

    var baseUrl: String
        get() = sp.getString("base_url", "https://api.openai.com/v1") ?: "https://api.openai.com/v1"
        set(value) = sp.edit().putString("base_url", value.trim().ifBlank { "https://api.openai.com/v1" }).apply()

    var model: String
        get() = sp.getString("model", "gpt-4o-mini") ?: "gpt-4o-mini"
        set(value) = sp.edit().putString("model", value.trim().ifBlank { "gpt-4o-mini" }).apply()

    var dnsHost: String
        get() = sp.getString("dns_host", "dns.adguard-dns.com") ?: "dns.adguard-dns.com"
        set(value) = sp.edit().putString("dns_host", value.trim().ifBlank { "dns.adguard-dns.com" }).apply()

    val cloudReady: Boolean
        get() = apiKey.isNotBlank()

    fun disabled(): Set<String> =
        sp.getStringSet("disabled_pkgs", emptySet())?.toSet() ?: emptySet()

    fun addDisabled(pkgs: Collection<String>) {
        val next = disabled().toMutableSet()
        next.addAll(pkgs)
        sp.edit().putStringSet("disabled_pkgs", next).apply()
    }

    fun removeDisabled(pkgs: Collection<String>) {
        val next = disabled().toMutableSet()
        next.removeAll(pkgs.toSet())
        sp.edit().putStringSet("disabled_pkgs", next).apply()
    }
}
