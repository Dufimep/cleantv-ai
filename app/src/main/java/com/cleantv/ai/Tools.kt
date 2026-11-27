package com.cleantv.ai

import android.content.Context
import android.content.Intent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Tool/function calling untuk AI cloud. Semua aksi di sini sama dengan
 * yang bisa dilakukan lewat UI, dan tetap reversibel.
 */
object Tools {

    val SPEC: JSONArray = JSONArray()
        .put(fn("device_status", "Ambil penyimpanan, RAM, status blokir iklan, dan mode akses.", emptyMap(), emptyList()))
        .put(fn("clean_device", "Bersihkan cache app ini, tutup proses latar pihak ketiga, dan bebaskan memori.", emptyMap(), emptyList()))
        .put(
            fn(
                "set_ad_blocking",
                "Aktifkan atau matikan blokir iklan level DNS (Private DNS).",
                mapOf("enabled" to prop("boolean", "true untuk mengaktifkan, false untuk mematikan")),
                listOf("enabled")
            )
        )
        .put(
            fn(
                "open_app",
                "Buka aplikasi terpasang berdasarkan nama.",
                mapOf("name" to prop("string", "Nama aplikasi, misalnya YouTube atau Netflix")),
                listOf("name")
            )
        )
        .put(
            fn(
                "launch_screen",
                "Buka layar internal CleanTV.",
                mapOf("screen" to prop("string", "apps, settings, guide, debloat, atau home")),
                listOf("screen")
            )
        )
        .put(fn("list_bloat", "Tampilkan kandidat paket bloat/iklan bawaan yang terdeteksi.", emptyMap(), emptyList()))

    suspend fun execute(ctx: Context, name: String, argsJson: String, prefs: Prefs): String {
        val args = runCatching { JSONObject(argsJson.ifBlank { "{}" }) }.getOrDefault(JSONObject())
        return try {
            when (name) {
                "device_status" -> statusJson(ctx)
                "clean_device" -> {
                    val r = withContext(Dispatchers.IO) { Sys.clean(ctx) }
                    JSONObject()
                        .put("ok", true)
                        .put("cache_freed", Sys.formatBytes(r.cacheFreed))
                        .put("apps_trimmed", r.appsTrimmed)
                        .put("ram_freed", Sys.formatBytes(r.ramFreed))
                        .toString()
                }
                "set_ad_blocking" -> {
                    val enabled = args.optBoolean("enabled", true)
                    if (!Sys.canWriteSecure(ctx)) {
                        JSONObject()
                            .put("ok", false)
                            .put(
                                "error",
                                "Butuh izin WRITE_SECURE_SETTINGS. Jalankan: adb shell pm grant com.cleantv.ai android.permission.WRITE_SECURE_SETTINGS"
                            )
                            .toString()
                    } else {
                        val ok = Sys.setDns(ctx, enabled, prefs.dnsHost)
                        JSONObject().put("ok", ok).put("enabled", enabled).put("host", prefs.dnsHost).toString()
                    }
                }
                "open_app" -> {
                    val q = args.optString("name", "")
                    val app = AppsRepo.find(ctx, q)
                    if (app == null) {
                        JSONObject().put("ok", false).put("error", "Aplikasi \"$q\" tidak ditemukan").toString()
                    } else {
                        val ok = AppsRepo.launch(ctx, app.pkg)
                        JSONObject().put("ok", ok).put("package", app.pkg).put("label", app.label).toString()
                    }
                }
                "launch_screen" -> {
                    val screen = args.optString("screen", "home").lowercase()
                    val target = when (screen) {
                        "apps" -> AppsActivity::class.java
                        "settings" -> SettingsActivity::class.java
                        "guide" -> GuideActivity::class.java
                        "debloat" -> DebloatActivity::class.java
                        else -> MainActivity::class.java
                    }
                    ctx.startActivity(Intent(ctx, target).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    JSONObject().put("ok", true).put("screen", screen).toString()
                }
                "list_bloat" -> {
                    val list = withContext(Dispatchers.IO) { BloatDb.candidates(ctx) }
                    val arr = JSONArray()
                    list.take(15).forEach {
                        arr.put(
                            JSONObject()
                                .put("package", it.pkg)
                                .put("label", it.label)
                                .put("category", it.category)
                                .put("confidence", it.confidence)
                        )
                    }
                    JSONObject().put("count", list.size).put("items", arr).toString()
                }
                else -> JSONObject().put("ok", false).put("error", "Tool tidak dikenal: $name").toString()
            }
        } catch (e: Exception) {
            JSONObject().put("ok", false).put("error", e.message ?: "gagal").toString()
        }
    }

    private fun statusJson(ctx: Context): String {
        val st = Sys.storage()
        val mem = Sys.memory(ctx)
        val dns = Sys.dns(ctx)
        return JSONObject()
            .put("storage_free", Sys.formatBytes(st.free))
            .put("storage_total", Sys.formatBytes(st.total))
            .put("ram_free", Sys.formatBytes(mem.avail))
            .put("ram_total", Sys.formatBytes(mem.total))
            .put("ad_blocking", dns.enabled)
            .put("dns_host", dns.host ?: "")
            .put("root", Sys.isRooted())
            .put("device_owner", Sys.isDeviceOwner(ctx))
            .put("secure_settings", Sys.canWriteSecure(ctx))
            .toString()
    }

    private fun fn(name: String, desc: String, props: Map<String, JSONObject>, required: List<String>): JSONObject {
        val properties = JSONObject()
        props.forEach { (k, v) -> properties.put(k, v) }
        val parameters = JSONObject()
            .put("type", "object")
            .put("properties", properties)
        if (required.isNotEmpty()) {
            val req = JSONArray()
            required.forEach { req.put(it) }
            parameters.put("required", req)
        }
        return JSONObject()
            .put("type", "function")
            .put(
                "function",
                JSONObject()
                    .put("name", name)
                    .put("description", desc)
                    .put("parameters", parameters)
            )
    }

    private fun prop(type: String, desc: String): JSONObject =
        JSONObject().put("type", type).put("description", desc)
}
