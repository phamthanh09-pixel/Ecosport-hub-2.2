package com.custom.ecosportdrivehub

import android.Manifest
import android.annotation.SuppressLint
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import kotlin.math.roundToInt

class FloatingVolumeService : Service(), LocationListener {

    private lateinit var windowManager: WindowManager
    private lateinit var floatingView: LinearLayout
    private lateinit var barParams: WindowManager.LayoutParams
    private lateinit var audioManager: AudioManager

    private lateinit var tvSpeedNum: TextView
    private lateinit var tvVolPercent: TextView
    private lateinit var tvVolSub: TextView
    private lateinit var btnDimmer: TextView
    private lateinit var speedRingLayout: LinearLayout

    private var locationManager: LocationManager? = null
    private var dimmerView: View? = null
    private var dimLevel = 0

    private var baseVolume = -1
    private var currentSpeedBoost = 0
    private var lastNonZeroVolume = 5

    override fun onBind(intent: Intent?): IBinder? = null

    private fun dp(value: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            resources.displayMetrics
        ).roundToInt()
    }

    private fun makePillDrawable(
        fillHex: String,
        strokeHex: String,
        strokeDp: Int,
        radiusDp: Int
    ): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(Color.parseColor(fillHex))
            cornerRadius = dp(radiusDp).toFloat()
            if (strokeDp > 0) {
                setStroke(dp(strokeDp), Color.parseColor(strokeHex))
            }
        }
    }

    private fun makeCircleDrawable(
        fillHex: String,
        strokeHex: String,
        strokeDp: Int
    ): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.parseColor(fillHex))
            if (strokeDp > 0) {
                setStroke(dp(strokeDp), Color.parseColor(strokeHex))
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager

        val prefs = getSharedPreferences("ZestechSplitPrefs", Context.MODE_PRIVATE)
        baseVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)

        // Khung vỏ dạng con nhộng (HUD Capsule) viền xanh cyan phát sáng nhẹ
        floatingView = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = makePillDrawable("#EB0F131A", "#7700E5FF", 1, 28)
            setPadding(dp(8), dp(5), dp(8), dp(5))
            elevation = dp(6).toFloat()
        }

        // 1. Tay nắm kéo thả vị trí (⋮⋮)
        val tvDrag = TextView(this).apply {
            text = "⋮⋮"
            setTextColor(Color.parseColor("#64748B"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTypeface(null, Typeface.BOLD)
            setSingleLine(true)
            setPadding(dp(4), dp(6), dp(6), dp(6))
        }

        // 2. Vòng tròn đồng hồ tốc độ GPS (giống hệt mẫu demo)
        speedRingLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = makeCircleDrawable("#161B24", "#F59E0B", 2)
            layoutParams = LinearLayout.LayoutParams(dp(46), dp(46)).apply {
                marginEnd = dp(8)
            }
        }

        tvSpeedNum = TextView(this).apply {
            text = "0"
            setTextColor(Color.parseColor("#FBBF24"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTypeface(null, Typeface.BOLD)
            setSingleLine(true)
            includeFontPadding = false
            gravity = Gravity.CENTER
        }

        val tvSpeedUnit = TextView(this).apply {
            text = "km/h"
            setTextColor(Color.parseColor("#CBD5E1"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 8f)
            setSingleLine(true)
            includeFontPadding = false
            gravity = Gravity.CENTER
        }

        speedRingLayout.addView(tvSpeedNum)
        speedRingLayout.addView(tvSpeedUnit)

        // 3. Cụm điều chỉnh âm lượng liền khối hình con nhộng: [ VOL - | 50% Auto Vol | VOL + ]
        val volCapsule = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = makePillDrawable("#181E29", "#4494A3B8", 1, 22)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                dp(44)
            ).apply {
                marginEnd = dp(8)
            }
        }

        val btnDown = TextView(this).apply {
            text = "VOL -"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTypeface(null, Typeface.BOLD)
            setSingleLine(true)
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(dp(56), LinearLayout.LayoutParams.MATCH_PARENT)
            setOnClickListener {
                adjustManualVolume(-1)
            }
        }

        // Ô hiển thị % ở giữa nổi bật nền xanh cyan giống mẫu demo
        val volCenterBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = makePillDrawable("#2600E5FF", "#00E5FF", 1, 16)
            layoutParams = LinearLayout.LayoutParams(dp(64), dp(38))
            setOnClickListener {
                val cur = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                if (cur > 0) {
                    lastNonZeroVolume = cur
                    baseVolume = 0
                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0)
                } else {
                    baseVolume = lastNonZeroVolume
                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, lastNonZeroVolume, 0)
                }
                updateVolDisplay()
            }
        }

        tvVolPercent = TextView(this).apply {
            setTextColor(Color.parseColor("#00E5FF"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTypeface(null, Typeface.BOLD)
            setSingleLine(true)
            includeFontPadding = false
            gravity = Gravity.CENTER
        }

        tvVolSub = TextView(this).apply {
            text = "Auto Vol"
            setTextColor(Color.parseColor("#BAE6FD"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 8f)
            setSingleLine(true)
            includeFontPadding = false
            gravity = Gravity.CENTER
        }

        volCenterBox.addView(tvVolPercent)
        volCenterBox.addView(tvVolSub)

        val btnUp = TextView(this).apply {
            text = "VOL +"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTypeface(null, Typeface.BOLD)
            setSingleLine(true)
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(dp(56), LinearLayout.LayoutParams.MATCH_PARENT)
            setOnClickListener {
                adjustManualVolume(1)
            }
        }

        volCapsule.addView(btnDown)
        volCapsule.addView(volCenterBox)
        volCapsule.addView(btnUp)

        // 4. Nút Chia lại màn hình 1 chạm (⊞) dạng tròn cân đối
        val btnResplit = TextView(this).apply {
            text = "⊞"
            setTextColor(Color.parseColor("#00E5FF"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setTypeface(null, Typeface.BOLD)
            setSingleLine(true)
            gravity = Gravity.CENTER
            background = makeCircleDrawable("#1B2230", "#5500E5FF", 1)
            layoutParams = LinearLayout.LayoutParams(dp(42), dp(42)).apply {
                marginEnd = dp(6)
            }
            setOnClickListener {
                Toast.makeText(this@FloatingVolumeService, "Đang chia lại màn hình...", Toast.LENGTH_SHORT).show()
                SplitLauncher.launchSavedPair(this@FloatingVolumeService)
            }
        }

        // 5. Nút Giảm sáng ban đêm (🌙) dạng tròn
        btnDimmer = TextView(this).apply {
            text = "🌙"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setSingleLine(true)
            gravity = Gravity.CENTER
            background = makeCircleDrawable("#1B2230", "#5594A3B8", 1)
            layoutParams = LinearLayout.LayoutParams(dp(42), dp(42)).apply {
                marginEnd = dp(6)
            }
            setOnClickListener {
                cycleNightDimmer()
            }
        }

        // 6. Nút APP dạng viên thuốc bo tròn chuẩn 1 hàng ngang (sửa lỗi rớt chữ AP/P)
        val btnHome = TextView(this).apply {
            text = "APP"
            setTextColor(Color.parseColor("#00E5FF"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTypeface(null, Typeface.BOLD)
            setSingleLine(true)
            maxLines = 1
            gravity = Gravity.CENTER
            background = makePillDrawable("#162333", "#00E5FF", 1, 21)
            layoutParams = LinearLayout.LayoutParams(dp(54), dp(42))
            setOnClickListener {
                val homeIntent = Intent(this@FloatingVolumeService, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    putExtra("MANUAL_OPEN", true)
                }
                startActivity(homeIntent)
            }
        }

        floatingView.addView(tvDrag)
        floatingView.addView(speedRingLayout)
        floatingView.addView(volCapsule)
        floatingView.addView(btnResplit)
        floatingView.addView(btnDimmer)
        floatingView.addView(btnHome)
        updateVolDisplay()

        val layoutFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        // Mặc định đặt lệch xuống dưới thanh trạng thái cố định của Zestech (y = 44dp)
        val savedX = prefs.getInt("FLOATING_X", dp(16))
        val savedY = prefs.getInt("FLOATING_Y", dp(44))

        barParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            layoutFlag,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = savedX
            y = savedY
        }

        val dragListener = object : View.OnTouchListener {
            private var initialX = 0
            private var initialY = 0
            private var initialTouchX = 0f
            private var initialTouchY = 0f

            override fun onTouch(v: View?, event: MotionEvent): Boolean {
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        initialX = barParams.x
                        initialY = barParams.y
                        initialTouchX = event.rawX
                        initialTouchY = event.rawY
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        barParams.x = initialX + (event.rawX - initialTouchX).toInt()
                        barParams.y = initialY + (event.rawY - initialTouchY).toInt()
                        windowManager.updateViewLayout(floatingView, barParams)
                        return true
                    }
                    MotionEvent.ACTION_UP -> {
                        prefs.edit()
                            .putInt("FLOATING_X", barParams.x)
                            .putInt("FLOATING_Y", barParams.y)
                            .apply()
                        return true
                    }
                }
                return false
            }
        }

        tvDrag.setOnTouchListener(dragListener)
        speedRingLayout.setOnTouchListener(dragListener)

        windowManager.addView(floatingView, barParams)
        startGpsTracking()
    }

    private fun adjustManualVolume(delta: Int) {
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val current = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        val next = (current + delta).coerceIn(0, max)
        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, next, 0)
        baseVolume = (next - currentSpeedBoost).coerceIn(0, max)
        updateVolDisplay()
    }

    private fun updateVolDisplay() {
        val current = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val percent = if (max > 0) (current * 100) / max else 0
        tvVolPercent.text = if (percent == 0) "MUTE" else "$percent%"

        val prefs = getSharedPreferences("ZestechSplitPrefs", Context.MODE_PRIVATE)
        val autoVol = prefs.getBoolean("AUTO_VOL", true)
        tvVolSub.text = if (autoVol) "Auto Vol" else "Manual"
    }

    private fun cycleNightDimmer() {
        dimLevel = (dimLevel + 1) % 3
        if (dimLevel == 0) {
            removeDimmerOverlay()
            btnDimmer.background = makeCircleDrawable("#1B2230", "#5594A3B8", 1)
            Toast.makeText(this, "Độ sáng ban ngày (Tắt lọc tối)", Toast.LENGTH_SHORT).show()
        } else {
            val alphaHex = if (dimLevel == 1) "#66000000" else "#A6000000"
            val label = if (dimLevel == 1) "Giảm sáng ban đêm: Mức 1 (40%)" else "Giảm sáng ban đêm: Mức 2 (65%)"
            showOrUpdateDimmerOverlay(Color.parseColor(alphaHex))
            btnDimmer.background = makeCircleDrawable("#78350F", "#F59E0B", 2)
            Toast.makeText(this, label, Toast.LENGTH_SHORT).show()
        }
    }

    private fun showOrUpdateDimmerOverlay(color: Int) {
        val layoutFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        if (dimmerView == null) {
            dimmerView = View(this).apply {
                setBackgroundColor(color)
            }
            val dimParams = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                layoutFlag,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            )
            windowManager.addView(dimmerView, dimParams)
            windowManager.removeView(floatingView)
            windowManager.addView(floatingView, barParams)
        } else {
            dimmerView?.setBackgroundColor(color)
        }
    }

    private fun removeDimmerOverlay() {
        dimmerView?.let {
            try {
                windowManager.removeView(it)
            } catch (_: Exception) {
            }
            dimmerView = null
        }
    }

    private fun startGpsTracking() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
            != PackageManager.PERMISSION_GRANTED
        ) {
            tvSpeedNum.text = "!"
            return
        }
        try {
            locationManager = getSystemService(Context.LOCATION_SERVICE) as LocationManager
            locationManager?.requestLocationUpdates(
                LocationManager.GPS_PROVIDER,
                1000L,
                1f,
                this
            )
        } catch (_: Exception) {
            tvSpeedNum.text = "--"
        }
    }

    override fun onLocationChanged(location: Location) {
        val speedKmh = if (location.hasSpeed()) (location.speed * 3.6f).roundToInt() else 0
        tvSpeedNum.text = "$speedKmh"

        val prefs = getSharedPreferences("ZestechSplitPrefs", Context.MODE_PRIVATE)
        val autoVolEnabled = prefs.getBoolean("AUTO_VOL", true)
        updateVolDisplay()
        if (!autoVolEnabled) {
            currentSpeedBoost = 0
            return
        }

        val desiredBoost = when {
            speedKmh >= 80 -> 2
            speedKmh >= 50 -> 1
            else -> 0
        }

        if (desiredBoost != currentSpeedBoost) {
            val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            val current = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
            if (baseVolume < 0) {
                baseVolume = (current - currentSpeedBoost).coerceIn(0, max)
            }
            currentSpeedBoost = desiredBoost
            val targetVol = (baseVolume + currentSpeedBoost).coerceIn(0, max)
            if (targetVol != current && baseVolume > 0) {
                audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, targetVol, 0)
                updateVolDisplay()
            }
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
    override fun onProviderEnabled(provider: String) {}
    override fun onProviderDisabled(provider: String) {}

    override fun onDestroy() {
        super.onDestroy()
        try {
            locationManager?.removeUpdates(this)
        } catch (_: Exception) {
        }
        removeDimmerOverlay()
        if (::floatingView.isInitialized) {
            try {
                windowManager.removeView(floatingView)
            } catch (_: Exception) {
            }
        }
    }
}
