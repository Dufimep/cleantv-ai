package com.cleantv.ai

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.os.Build

object Debloater {

    data class Result(
        val ok: List<String>,
        val failed: List<String>,
        val message: String
    )

    fun hasAccess(ctx: Context): Boolean =
        Sys.isRooted() || (Build.VERSION.SDK_INT >= 24 && Sys.isDeviceOwner(ctx))

    fun accessLabel(ctx: Context): String = when {
        Sys.isRooted() -> "ROOT"
        Build.VERSION.SDK_INT >= 24 && Sys.isDeviceOwner(ctx) -> "DEVICE OWNER"
        Sys.canWriteSecure(ctx) -> "IZIN ADB"
        else -> "TANPA AKSES"
    }

    fun disable(ctx: Context, packages: Collection<String>, prefs: Prefs): Result {
        if (packages.isEmpty()) return Result(emptyList(), emptyList(), "Tidak ada paket dipilih.")

        if (Sys.isRooted()) {
            val ok = ArrayList<String>()
            val failed = ArrayList<String>()
            for (pkg in packages) {
                val out = Sys.runRoot("pm disable-user --user 0 $pkg")
                if (out != null && out.contains("disabled")) ok.add(pkg) else failed.add(pkg)
            }
            prefs.addDisabled(ok)
            val msg = if (failed.isEmpty()) {
                "${ok.size} paket dinonaktifkan. Bisa dipulihkan kapan saja."
            } else {
                "${ok.size} berhasil, ${failed.size} gagal. Coba lewat script ADB untuk paket yang gagal."
            }
            return Result(ok, failed, msg)
        }

        if (Build.VERSION.SDK_INT >= 24 && Sys.isDeviceOwner(ctx)) {
            return try {
                val dpm = ctx.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
                val admin = ComponentName(ctx, AdminReceiver::class.java)
                dpm.setPackagesSuspended(admin, packages.toTypedArray(), true)
                prefs.addDisabled(packages)
                Result(packages.toList(), emptyList(), "${packages.size} paket ditangguhkan. Bisa dipulihkan kapan saja.")
            } catch (e: Exception) {
                Result(emptyList(), packages.toList(), "Gagal menangguhkan: ${e.message}")
            }
        }

        return Result(
            emptyList(),
            packages.toList(),
            "Butuh root atau Device Owner. Buka Panduan ADB untuk mengaktifkannya."
        )
    }

    fun restore(ctx: Context, prefs: Prefs): Result {
        val packages = prefs.disabled()
        if (packages.isEmpty()) return Result(emptyList(), emptyList(), "Tidak ada paket yang perlu dipulihkan.")

        if (Sys.isRooted()) {
            val ok = ArrayList<String>()
            val failed = ArrayList<String>()
            for (pkg in packages) {
                val out = Sys.runRoot("pm enable $pkg")
                if (out != null && out.contains("enabled")) ok.add(pkg) else failed.add(pkg)
            }
            prefs.removeDisabled(ok)
            return Result(ok, failed, "${ok.size} paket dipulihkan.")
        }

        if (Build.VERSION.SDK_INT >= 24 && Sys.isDeviceOwner(ctx)) {
            return try {
                val dpm = ctx.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
                val admin = ComponentName(ctx, AdminReceiver::class.java)
                dpm.setPackagesSuspended(admin, packages.toTypedArray(), false)
                prefs.removeDisabled(packages)
                Result(packages.toList(), emptyList(), "${packages.size} paket dipulihkan.")
            } catch (e: Exception) {
                Result(emptyList(), packages.toList(), "Gagal memulihkan: ${e.message}")
            }
        }

        return Result(emptyList(), packages.toList(), "Butuh root atau Device Owner untuk memulihkan dari app.")
    }

    fun adbScript(ctx: Context, packages: Collection<String>): String {
        val ip = Sys.localIp() ?: "<IP_TV>"
        val sb = StringBuilder()
        sb.append("adb connect ").append(ip).append(":5555\n")
        for (pkg in packages) {
            sb.append("adb shell pm disable-user --user 0 ").append(pkg).append('\n')
        }
        sb.append("# pulihkan:\n")
        for (pkg in packages) {
            sb.append("adb shell pm enable ").append(pkg).append('\n')
        }
        return sb.toString()
    }
}
