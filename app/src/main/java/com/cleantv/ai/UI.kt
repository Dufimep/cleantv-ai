package com.cleantv.ai

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.util.TypedValue
import android.widget.Toast

object UI {

    fun dp(ctx: Context, value: Int): Int = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP,
        value.toFloat(),
        ctx.resources.displayMetrics
    ).toInt()

    fun toast(ctx: Context, message: String) {
        Toast.makeText(ctx, message, Toast.LENGTH_SHORT).show()
    }

    fun copy(ctx: Context, label: String, text: String) {
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
        toast(ctx, "Disalin ke clipboard")
    }

    fun dialog(ctx: Context, title: String, message: String, positive: String? = null, onPositive: (() -> Unit)? = null) {
        if (ctx is Activity && ctx.isFinishing) return
        val builder = AlertDialog.Builder(ctx)
            .setTitle(title)
            .setMessage(message)
            .setNegativeButton("Tutup", null)
        if (positive != null && onPositive != null) {
            builder.setPositiveButton(positive) { _, _ -> onPositive() }
        }
        runCatching { builder.show() }
    }

    fun confirm(
        ctx: Context,
        title: String,
        message: String,
        positive: String,
        onConfirm: () -> Unit
    ) {
        if (ctx is Activity && ctx.isFinishing) return
        runCatching {
            AlertDialog.Builder(ctx)
                .setTitle(title)
                .setMessage(message)
                .setNegativeButton("Batal", null)
                .setPositiveButton(positive) { _, _ -> onConfirm() }
                .show()
        }
    }
}
