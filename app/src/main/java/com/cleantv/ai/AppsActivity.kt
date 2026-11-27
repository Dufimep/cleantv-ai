package com.cleantv.ai

import android.app.Activity
import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max

class AppsActivity : Activity() {

    private lateinit var adapter: AppAdapter
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_apps)

        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }

        adapter = AppAdapter(
            onClick = { app ->
                if (!AppsRepo.launch(this, app.pkg)) UI.toast(this, "Tidak bisa membuka ${app.label}")
            },
            onLongClick = { app ->
                runCatching { startActivity(AppsRepo.detailsIntent(this, app.pkg)) }
                    .onFailure { UI.toast(this, "Tidak bisa membuka info aplikasi") }
            }
        )

        val grid = findViewById<RecyclerView>(R.id.appGrid)
        val widthDp = resources.displayMetrics.widthPixels / resources.displayMetrics.density
        val span = max(4, (widthDp / 140).toInt())
        grid.layoutManager = GridLayoutManager(this, span)
        grid.adapter = adapter
    }

    override fun onResume() {
        super.onResume()
        load()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun load() {
        scope.launch {
            val apps = withContext(Dispatchers.IO) { AppsRepo.load(this@AppsActivity) }
            adapter.submit(apps)
            findViewById<TextView>(R.id.appCount).text = "${apps.size} APLIKASI"
        }
    }
}
