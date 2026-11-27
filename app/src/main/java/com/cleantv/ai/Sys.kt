package com.cleantv.ai

import android.app.ActivityManager
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Environment
import android.os.StatFs
import android.provider.Settings
import java.io.File
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.Collections
import java.util.Locale
import kotlin.math.max

object Sys {

    data class Storage(val free: Long, val total: Long)
    data class Memory(val avail: Long, val total: Long)
    data class Dns(val mode: String, val host: String?) {
        val enabled: Boolean get() = mode == "hostname" && !host.isNullOrBlank()
    }
    data class CleanResult(val cacheFreed: Long, val appsTrimmed: Int, val ramFreed: Long)

    fun storage(): Storage = try {
        val st = StatFs(Environment.getDataDirectory().absolutePath)
        Storage(st.availableBytes, st.totalBytes)
    } catch (e: Exception) {
        Storage(0L, 0L)
    }

    fun memory(ctx: Context): Memory = try {
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)
        Memory(mi.availMem, mi.totalMem)
    } catch (e: Exception) {
        Memory(0L, 0L)
    }

    fun dns(ctx: Context): Dns {
        return try {
            val cr = ctx.contentResolver
            val mode = Settings.Global.getString(cr, "private_dns_mode") ?: "off"
            val host = Settings.Global.getString(cr, "private_dns_specifier")
            Dns(mode, host)
        } catch (e: Exception) {
            Dns("off", null)
        }
    }

    fun canWriteSecure(ctx: Context): Boolean = try {
        ctx.checkSelfPermission(android.Manifest.permission.WRITE_SECURE_SETTINGS) ==
            PackageManager.PERMISSION_GRANTED
    } catch (e: Exception) {
        false
    }

    fun setDns(ctx: Context, enabled: Boolean, host: String): Boolean {
        if (!canWriteSecure(ctx)) return false
        return try {
            val cr = ctx.contentResolver
            if (enabled) {
                Settings.Global.putString(cr, "private_dns_specifier", host)
                Settings.Global.putString(cr, "private_dns_mode", "hostname")
            } else {
                Settings.Global.putString(cr, "private_dns_mode", "opportunistic")
            }
            true
        } catch (e: Exception) {
            false
        }
    }

    fun isDeviceOwner(ctx: Context): Boolean = try {
        val dpm = ctx.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        dpm.isDeviceOwnerApp(ctx.packageName)
    } catch (e: Exception) {
        false
    }

    fun localIp(): String? = try {
        val interfaces = Collections.list(NetworkInterface.getNetworkInterfaces())
        var found: String? = null
        for (nic in interfaces) {
            if (!nic.isUp || nic.isLoopback) continue
            for (addr in Collections.list(nic.inetAddresses)) {
                if (addr is Inet4Address && !addr.isLoopbackAddress && addr.isSiteLocalAddress) {
                    found = addr.hostAddress
                    break
                }
            }
            if (found != null) break
        }
        found
    } catch (e: Exception) {
        null
    }

    fun clean(ctx: Context): CleanResult {
        val before = memory(ctx).avail
        val dirs = listOfNotNull(ctx.cacheDir, ctx.codeCacheDir, ctx.externalCacheDir)
        var cacheFreed = 0L
        for (dir in dirs) {
            cacheFreed += sizeOf(dir)
            runCatching { dir.deleteRecursively() }
        }
        runCatching {
            ctx.noBackupFilesDir?.listFiles()?.forEach { f ->
                if (f.name.startsWith("cache", ignoreCase = true)) {
                    cacheFreed += sizeOf(f)
                    f.deleteRecursively()
                }
            }
        }

        var trimmed = 0
        try {
            val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            for (app in ctx.packageManager.getInstalledApplications(0)) {
                if (app.packageName == ctx.packageName) continue
                val isSystem = (app.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                val isUpdated = (app.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
                if (isSystem && !isUpdated) continue
                runCatching {
                    am.killBackgroundProcesses(app.packageName)
                    trimmed++
                }
            }
        } catch (e: Exception) {
            // ignore
        }

        System.gc()
        runCatching { Thread.sleep(180) }
        val after = memory(ctx).avail
        return CleanResult(cacheFreed, trimmed, max(0L, after - before))
    }

    private fun sizeOf(file: File): Long {
        if (!file.exists()) return 0L
        if (file.isFile) return file.length()
        var total = 0L
        file.listFiles()?.forEach { total += sizeOf(it) }
        return total
    }

    // ---- root ----

    @Volatile
    private var rootChecked: Boolean? = null

    fun isRooted(): Boolean {
        rootChecked?.let { return it }
        val out = runCommand(listOf("su", "-c", "id"), 4000)
        val ok = out?.contains("uid=0") == true
        rootChecked = ok
        return ok
    }

    fun runRoot(cmd: String): String? = runCommand(listOf("su", "-c", cmd), 12000)

    private fun runCommand(cmd: List<String>, timeoutMs: Long): String? {
        return try {
            val process = ProcessBuilder(cmd).redirectErrorStream(true).start()
            var output = ""
            val reader = Thread {
                runCatching { output = process.inputStream.bufferedReader().readText() }
            }
            reader.start()
            val waiter = Thread { runCatching { process.waitFor() } }
            waiter.start()
            waiter.join(timeoutMs)
            if (waiter.isAlive) {
                runCatching { process.destroy() }
                return null
            }
            reader.join(1500)
            output
        } catch (e: Exception) {
            null
        }
    }

    // ---- formatting ----

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0) return "0 B"
        val kb = bytes / 1024.0
        val mb = kb / 1024.0
        val gb = mb / 1024.0
        return when {
            gb >= 1.0 -> String.format(Locale.US, "%.1f GB", gb)
            mb >= 1.0 -> String.format(Locale.US, "%.0f MB", mb)
            else -> String.format(Locale.US, "%.0f KB", kb)
        }
    }
}
