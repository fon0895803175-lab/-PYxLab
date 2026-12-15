package com.pangyaxlab.compass

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    private val overlayPermissionRequestCode = 1001

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 64, 48, 64)
            setBackgroundColor(0xFF0F172A.toInt())
        }

        val title = TextView(this).apply {
            text = "PangYaXlab Compass Overlay"
            setTextColor(0xFF38BDF8.toInt())
            textSize = 20f
        }

        val status = TextView(this).apply {
            text = "เปิดหน้าต่างลอยสำหรับวัดองศาลมบนหน้าจอเกม"
            setTextColor(0xFFE2E8F0.toInt())
            textSize = 14f
            setPadding(0, 16, 0, 32)
        }

        val btnStart = Button(this).apply {
            text = "เปิดหน้าต่างลอย"
            setBackgroundColor(0xFF0284C7.toInt())
            setTextColor(0xFFFFFFFF.toInt())
            setOnClickListener { ensureOverlayPermissionAndStart() }
        }

        val btnStop = Button(this).apply {
            text = "ปิดหน้าต่างลอย"
            setBackgroundColor(0xFFDC2626.toInt())
            setTextColor(0xFFFFFFFF.toInt())
            setPadding(0, 16, 0, 16)
            setOnClickListener {
                stopService(Intent(this@MainActivity, FloatingCompassService::class.java))
            }
        }

        root.addView(title)
        root.addView(status)
        root.addView(btnStart)
        root.addView(btnStop)
        setContentView(root)
    }

    private fun ensureOverlayPermissionAndStart() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            startActivityForResult(intent, overlayPermissionRequestCode)
        } else {
            startService(Intent(this, FloatingCompassService::class.java))
            moveTaskToBack(true)
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == overlayPermissionRequestCode) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(this)) {
                startService(Intent(this, FloatingCompassService::class.java))
                moveTaskToBack(true)
            }
        }
    }
}
