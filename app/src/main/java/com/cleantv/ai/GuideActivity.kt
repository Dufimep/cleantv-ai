package com.cleantv.ai

import android.app.Activity
import android.os.Bundle
import android.view.View

class GuideActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_guide)

        val ip = Sys.localIp() ?: "<IP_TV>"
        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }

        findViewById<View>(R.id.btnCopyConnect).setOnClickListener {
            UI.copy(this, "adb connect", "adb connect $ip:5555")
        }
        findViewById<View>(R.id.btnCopyGrant).setOnClickListener {
            UI.copy(
                this,
                "izin",
                "adb shell pm grant com.cleantv.ai android.permission.WRITE_SECURE_SETTINGS"
            )
        }
        findViewById<View>(R.id.btnCopyOwner).setOnClickListener {
            UI.copy(
                this,
                "device owner",
                "adb shell dpm set-device-owner com.cleantv.ai/.AdminReceiver"
            )
        }
        findViewById<View>(R.id.btnCopyScript).setOnClickListener {
            UI.copy(
                this,
                "script",
                "python3 tools/cleantv.py scan --host $ip\n" +
                    "python3 tools/cleantv.py apply --host $ip --yes"
            )
        }
    }
}
