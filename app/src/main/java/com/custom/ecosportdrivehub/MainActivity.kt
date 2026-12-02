package com.custom.ecosportdrivehub

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Color
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {

    private var selectedMusicKey = "YOUTUBE"
    private var selectedMapKey = "GMAPS"
    private var autoPlayEnabled = true
    private var autoVolEnabled = true

    private lateinit var audioManager: AudioManager
    private lateinit var tvVolumeLevel: TextView

    private lateinit var btnYoutube: Button
    private lateinit var btnZingMp3: Button
    private lateinit var btnCarMusic: Button
    private lateinit var btnGoogleMaps: Button
    private lateinit var btnNavitel: Button
    private lateinit var btnWaze: Button
    private lateinit var btnToggleAutoPlay: Button
    private lateinit var btnToggleAutoVol: Button
    private lateinit var btnAccessibilityStatus: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        tvVolumeLevel = findViewById(R.id.tvVolumeLevel)

        btnYoutube = findViewById(R.id.btnYoutube)
        btnZingMp3 = findViewById(R.id.btnZingMp3)
        btnCarMusic = findViewById(R.id.btnCarMusic)
        btnGoogleMaps = findViewById(R.id.btnGoogleMaps)
        btnNavitel = findViewById(R.id.btnNavitel)
        btnWaze = findViewById(R.id.btnWaze)
        btnToggleAutoPlay = findViewById(R.id.btnToggleAutoPlay)
        btnToggleAutoVol = findViewById(R.id.btnToggleAutoVol)
        btnAccessibilityStatus = findViewById(R.id.btnAccessibilityStatus)

        val prefs = getSharedPreferences("ZestechSplitPrefs", Context.MODE_PRIVATE)
        selectedMusicKey = prefs.getString("MUSIC_KEY", "YOUTUBE") ?: "YOUTUBE"
        selectedMapKey = prefs.getString("MAP_KEY", "GMAPS") ?: "GMAPS"
        autoPlayEnabled = prefs.getBoolean("AUTO_PLAY", true)
        autoVolEnabled = prefs.getBoolean("AUTO_VOL", true)

        requestNecessaryPermissions()
        setupVolumeControls()
        setupAppSelectors(prefs)
        setupSmartToggles(prefs)
        refreshButtonHighlights()

        btnAccessibilityStatus.setOnClickListener {
            Toast.makeText(
                this,
                "Tìm mục 'EcoSport Auto Split Screen' trong Trợ năng và gạt BẬT",
                Toast.LENGTH_LONG
            ).show()
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        findViewById<Button>(R.id.btnLaunchSplit).setOnClickListener {
            SplitLauncher.launchSavedPair(this)
        }

        val isManualOpen = intent.getBooleanExtra("MANUAL_OPEN", false)
        if (!isManualOpen) {
            Handler(Looper.getMainLooper()).postDelayed({
                SplitLauncher.launchSavedPair(this)
            }, 3000)
        }
    }

    override fun onResume() {
        super.onResume()
        updateVolumeText()
        refreshAccessibilityButton()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(this)) {
            startService(Intent(this, FloatingVolumeService::class.java))
        }
    }

    private fun refreshAccessibilityButton() {
        val enabled = SplitAccessibilityService.instance != null
        if (enabled) {
            btnAccessibilityStatus.text = "Ép chia đôi: ĐÃ BẬT"
            btnAccessibilityStatus.setBackgroundColor(Color.parseColor("#065F46"))
        } else {
            btnAccessibilityStatus.text = "Ép chia đôi: CHƯA BẬT"
            btnAccessibilityStatus.setBackgroundColor(Color.parseColor("#991B1B"))
        }
    }

    private fun requestNecessaryPermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
            Toast.makeText(
                this,
                "Cấp quyền 'Hiển thị trên ứng dụng khác' cho thanh điều khiển nổi",
                Toast.LENGTH_LONG
            ).show()
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            startActivity(intent)
        } else {
            startService(Intent(this, FloatingVolumeService::class.java))
        }

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
            != PackageManager.PERMISSION_GRANTED
        ) {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                ),
                101
            )
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 101 && grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            stopService(Intent(this, FloatingVolumeService::class.java))
            startService(Intent(this, FloatingVolumeService::class.java))
        }
    }

    private fun setupVolumeControls() {
        updateVolumeText()
        findViewById<Button>(R.id.btnVolUp).setOnClickListener {
            audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, 0)
            updateVolumeText()
        }
        findViewById<Button>(R.id.btnVolDown).setOnClickListener {
            audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, 0)
            updateVolumeText()
        }
    }

    private fun updateVolumeText() {
        val current = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val percent = if (max > 0) (current * 100) / max else 0
        tvVolumeLevel.text = "$percent%"
    }

    private fun setupSmartToggles(prefs: SharedPreferences) {
        btnToggleAutoPlay.setOnClickListener {
            autoPlayEnabled = !autoPlayEnabled
            prefs.edit().putBoolean("AUTO_PLAY", autoPlayEnabled).apply()
            refreshButtonHighlights()
        }
        btnToggleAutoVol.setOnClickListener {
            autoVolEnabled = !autoVolEnabled
            prefs.edit().putBoolean("AUTO_VOL", autoVolEnabled).apply()
            refreshButtonHighlights()
        }
    }

    private fun setupAppSelectors(prefs: SharedPreferences) {
        btnYoutube.setOnClickListener { saveMusic(prefs, "YOUTUBE") }
        btnZingMp3.setOnClickListener { saveMusic(prefs, "ZING") }
        btnCarMusic.setOnClickListener { saveMusic(prefs, "STOCK") }

        btnGoogleMaps.setOnClickListener { saveMap(prefs, "GMAPS") }
        btnNavitel.setOnClickListener { saveMap(prefs, "NAVITEL") }
        btnWaze.setOnClickListener { saveMap(prefs, "WAZE") }
    }

    private fun saveMusic(prefs: SharedPreferences, key: String) {
        selectedMusicKey = key
        prefs.edit().putString("MUSIC_KEY", key).apply()
        refreshButtonHighlights()
    }

    private fun saveMap(prefs: SharedPreferences, key: String) {
        selectedMapKey = key
        prefs.edit().putString("MAP_KEY", key).apply()
        refreshButtonHighlights()
    }

    private fun refreshButtonHighlights() {
        btnYoutube.text = if (selectedMusicKey == "YOUTUBE") "✓ YouTube" else "YouTube"
        btnZingMp3.text = if (selectedMusicKey == "ZING") "✓ Zing MP3" else "Zing MP3"
        btnCarMusic.text = if (selectedMusicKey == "STOCK") "✓ Nhạc Mặc Định Màn Hình" else "Nhạc Mặc Định Màn Hình"

        btnGoogleMaps.text = if (selectedMapKey == "GMAPS") "✓ Google Maps" else "Google Maps"
        btnNavitel.text = if (selectedMapKey == "NAVITEL") "✓ Navitel" else "Navitel"
        btnWaze.text = if (selectedMapKey == "WAZE") "✓ Waze" else "Waze"

        btnToggleAutoPlay.text = if (autoPlayEnabled) "Tự phát: BẬT" else "Tự phát: TẮT"
        btnToggleAutoVol.text = if (autoVolEnabled) "Bù âm: BẬT" else "Bù âm: TẮT"
    }
}
