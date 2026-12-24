package com.cangjievoice.ime.voice

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

class VoicePermissionActivity : AppCompatActivity() {

    private val requestMicLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) {
                Toast.makeText(this, "已允許麥克風權限，可再次點擊 🎤 開始語音輸入", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this, "需要麥克風權限才能使用語音輸入", Toast.LENGTH_SHORT).show()
            }
            finish()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val alreadyGranted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        if (alreadyGranted) {
            finish()
            return
        }

        requestMicLauncher.launch(Manifest.permission.RECORD_AUDIO)
    }
}
