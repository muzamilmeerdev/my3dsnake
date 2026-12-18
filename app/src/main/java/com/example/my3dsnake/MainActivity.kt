package com.example.my3dsnake

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.net.Uri
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.NotificationCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.UpdateAvailability
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.ArrayDeque
import java.util.concurrent.Executors
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.*
import kotlin.random.Random

// ===== Broadcast Receiver for Every 30 Min Game Engagement Notifications =====
class NotificationReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        try {
            val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
            val channelId = "snake_3d_channel"

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val channel = android.app.NotificationChannel(
                    channelId,
                    "3D Snake Reminders",
                    android.app.NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "3D Snake Game Reminders and Updates"
                }
                notificationManager.createNotificationChannel(channel)
            }

            val launchIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            }
            val pendingIntent = android.app.PendingIntent.getActivity(
                context, 0, launchIntent,
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) android.app.PendingIntent.FLAG_IMMUTABLE else 0
            )

            val messages = arrayOf(
                Pair("🐍 Snake is Hungry!", "Come back and conquer 100 3D levels!"),
                Pair("🌟 Golden Apples Waiting!", "Golden bonus apples are spawning now! Can you catch them?"),
                Pair("🏆 Break Your High Score!", "Your 3D Snake is waiting for a new record!"),
                Pair("👑 Master 100 Levels!", "New levels unlocked! Slither back in now!")
            )
            val selected = messages[Random.nextInt(messages.size)]

            val builder = NotificationCompat.Builder(context, channelId)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(selected.first)
                .setContentText(selected.second)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setContentIntent(pendingIntent)
                .setAutoCancel(true)

            notificationManager.notify(1001, builder.build())
        } catch (_: Exception) {}
    }
}

// ===== Android Haptics & Vibration Manager =====
object Haptics {
    private var vibrator: Vibrator? = null

    fun init(context: Context) {
        try {
            vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vibratorManager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                vibratorManager.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            }
        } catch (_: Exception) {}
    }

    @SuppressLint("MissingPermission")
    fun eat() {
        try {
            vibrator?.let {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    it.vibrate(VibrationEffect.createOneShot(25, VibrationEffect.DEFAULT_AMPLITUDE))
                } else {
                    @Suppress("DEPRECATION")
                    it.vibrate(25)
                }
            }
        } catch (_: Exception) {}
    }

    @SuppressLint("MissingPermission")
    fun power() {
        try {
            vibrator?.let {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    it.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 30, 40, 50), -1))
                } else {
                    @Suppress("DEPRECATION")
                    it.vibrate(80)
                }
            }
        } catch (_: Exception) {}
    }

    @SuppressLint("MissingPermission")
    fun gameOver() {
        try {
            vibrator?.let {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    it.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 100, 80, 200, 100, 300), -1))
                } else {
                    @Suppress("DEPRECATION")
                    it.vibrate(longArrayOf(0, 100, 80, 200, 100, 300), -1)
                }
            }
        } catch (_: Exception) {}
    }
}

class MainActivity : AppCompatActivity(), GameListener {

    private lateinit var glView: GLSurfaceView
    private lateinit var renderer: GameRenderer
    private lateinit var tvScore: TextView
    private lateinit var tvBest: TextView
    private lateinit var tvLevel: TextView
    private lateinit var tvFx: TextView
    private lateinit var tvToast: TextView
    private lateinit var tvBanner: TextView
    private lateinit var tvBannerSub: TextView
    private lateinit var bar: ProgressBar
    private lateinit var overlay: LinearLayout
    private lateinit var splashOverlay: FrameLayout
    private lateinit var tvTitle: TextView
    private lateinit var tvMsg: TextView
    private lateinit var btnContinue: Button
    private lateinit var btnReset: Button
    private lateinit var skinBtn: Button
    private lateinit var btnEasy: Button
    private lateinit var btnMedium: Button
    private lateinit var btnHard: Button

    private val handler = Handler(Looper.getMainLooper())
    private val skinNames = arrayOf("🟢 Emerald", "🔥 Fire", "🧊 Ice", "🌈 Rainbow")
    private var skinIdx = 0
    private var savedLevel = 1
    private var currentDifficulty = 1 // 0: Easy, 1: Medium, 2: Hard
    private val green = 0xFF38F2A0.toInt()

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun pill(
        bgColor: Int = 0xD90E1428.toInt(),
        strokeColor: Int = 0x33FFFFFF.toInt(),
        r: Int = 24
    ) = GradientDrawable().apply {
        setColor(bgColor)
        cornerRadius = dp(r).toFloat()
        if (strokeColor != 0) setStroke(dp(1), strokeColor)
    }

    private fun label(text: String, size: Float, bold: Boolean = true, color: Int = Color.WHITE) =
        TextView(this).apply {
            this.text = text; textSize = size; setTextColor(color)
            if (bold) setTypeface(typeface, Typeface.BOLD)
        }

    private fun openUrl(url: String) {
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            startActivity(intent)
        } catch (_: Exception) {}
    }

    // ===== Post Immediate Welcome Notification on App Launch =====
    private fun sendImmediateWelcomeNotification() {
        try {
            val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
            val channelId = "snake_3d_channel"

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val channel = android.app.NotificationChannel(
                    channelId,
                    "3D Snake Reminders",
                    android.app.NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "3D Snake Game Reminders and Updates"
                }
                notificationManager.createNotificationChannel(channel)
            }

            val launchIntent = Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            }
            val pendingIntent = android.app.PendingIntent.getActivity(
                this, 0, launchIntent,
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) android.app.PendingIntent.FLAG_IMMUTABLE else 0
            )

            val builder = NotificationCompat.Builder(this, channelId)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("🐍 3D Snake Master Active!")
                .setContentText("100 Levels • Ultra 3D Slither ready to play!")
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setContentIntent(pendingIntent)
                .setAutoCancel(true)

            notificationManager.notify(1000, builder.build())
        } catch (_: Exception) {}
    }

    private fun schedule30MinNotification() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                if (checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                    requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 101)
                }
            }
            sendImmediateWelcomeNotification()

            val intent = Intent(this, NotificationReceiver::class.java)
            val pendingIntent = android.app.PendingIntent.getBroadcast(
                this, 1001, intent,
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE else android.app.PendingIntent.FLAG_UPDATE_CURRENT
            )
            val alarmManager = getSystemService(Context.ALARM_SERVICE) as android.app.AlarmManager
            val intervalMs = 30 * 60 * 1000L // 30 minutes
            val triggerTime = System.currentTimeMillis() + intervalMs

            alarmManager.setRepeating(
                android.app.AlarmManager.RTC_WAKEUP,
                triggerTime,
                intervalMs,
                pendingIntent
            )
        } catch (_: Exception) {}
    }

    // ===== Google Play In-App Automatic Update Checker =====
    private fun checkForInAppUpdates() {
        try {
            val appUpdateManager = AppUpdateManagerFactory.create(this)
            val appUpdateInfoTask = appUpdateManager.appUpdateInfo

            appUpdateInfoTask.addOnSuccessListener { appUpdateInfo ->
                if (appUpdateInfo.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE
                    && appUpdateInfo.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE)
                ) {
                    appUpdateManager.startUpdateFlowForResult(
                        appUpdateInfo,
                        AppUpdateType.IMMEDIATE,
                        this,
                        1002
                    )
                }
            }
        } catch (_: Exception) {}
    }

    // ===== Direct OTA In-App APK Update Checker (Without Play Store) =====
    private fun checkDirectApkUpdate() {
        Executors.newSingleThreadExecutor().execute {
            val ts = System.currentTimeMillis()
            val urls = listOf(
                "https://raw.githubusercontent.com/muzamilmeerdev/my3dsnake/main/version.json?t=$ts",
                "https://raw.githubusercontent.com/muzamilmeerdev/3D-Snake/main/version.json?t=$ts"
            )
            for (urlString in urls) {
                try {
                    val url = URL(urlString)
                    val connection = url.openConnection() as HttpURLConnection
                    connection.connectTimeout = 4000
                    connection.readTimeout = 4000
                    connection.instanceFollowRedirects = true
                    if (connection.responseCode == 200) {
                        val jsonStr = connection.inputStream.bufferedReader().use { it.readText() }
                        val json = JSONObject(jsonStr)
                        val latestCode = json.optInt("latestVersionCode", 2)
                        val apkUrl = json.optString("apkUrl", "https://github.com/muzamilmeerdev/my3dsnake/releases/latest")
                        val notes = json.optString("releaseNotes", "🔥 New 3D Levels & Enhancements Available!")

                        @Suppress("DEPRECATION")
                        val currentCode = packageManager.getPackageInfo(packageName, 0).versionCode
                        if (latestCode > currentCode) {
                            runOnUiThread {
                                showDirectUpdateDialog(apkUrl, notes)
                            }
                            break
                        }
                    }
                } catch (_: Exception) {}
            }
        }
    }

    private fun showDirectUpdateDialog(apkUrl: String, notes: String) {
        val dialogContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = pill(0xFA0A0F1E.toInt(), 0xFF38F2A0.toInt(), r = 32)
            setPadding(dp(28), dp(28), dp(28), dp(24))

            val icon = label("🚀✨", 42f).apply { gravity = Gravity.CENTER }
            val title = label("NEW UPDATE AVAILABLE!", 19f, bold = true, color = green).apply {
                gravity = Gravity.CENTER
                setShadowLayer(10f, 0f, 0f, green)
            }
            val msg = label(notes, 13f, bold = false, color = Color.WHITE).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(10), 0, dp(20))
            }

            val btnUpdate = Button(context).apply {
                text = "▶  UPDATE NOW (v1.5)"
                isAllCaps = false
                textSize = 15f
                setTextColor(0xFF04281A.toInt())
                setTypeface(typeface, Typeface.BOLD)
                background = pill(green, 0xFF55FFBA.toInt(), r = 26)
                setPadding(dp(28), dp(12), dp(28), dp(12))
                setOnClickListener {
                    openUrl(apkUrl)
                }
            }

            addView(icon)
            addView(title)
            addView(msg)
            addView(btnUpdate, LinearLayout.LayoutParams(-2, -2))
        }

        val updateOverlay = FrameLayout(this).apply {
            setBackgroundColor(0xCC000000.toInt())
            addView(dialogContainer, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER).apply {
                leftMargin = dp(24); rightMargin = dp(24)
            })
        }
        val root = findViewById<ViewGroup>(android.R.id.content)
        root.addView(updateOverlay, FrameLayout.LayoutParams(-1, -1))
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Initialize Android Vibration, Notifications & In-App Update Checkers
        Haptics.init(this)
        schedule30MinNotification()
        checkForInAppUpdates()
        checkDirectApkUpdate()

        // ===== Full Screen Immersion & Notch Extension =====
        supportActionBar?.hide()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }

        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }

        val prefs = getSharedPreferences("snake3d", MODE_PRIVATE)
        savedLevel = max(1, min(prefs.getInt("savedLevel", 1), 100))
        currentDifficulty = prefs.getInt("difficulty", 1)

        renderer = GameRenderer(this, prefs.getInt("best", 0), savedLevel, currentDifficulty)

        val root = FrameLayout(this)
        glView = GLSurfaceView(this).apply {
            setEGLContextClientVersion(2)
            setEGLConfigChooser(8, 8, 8, 8, 16, 0)
            setRenderer(renderer)
            renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
        }
        root.addView(glView, FrameLayout.LayoutParams(-1, -1))

        // ----- Smooth Continuous Multi-Swipe Controls -----
        var sx = 0f; var sy = 0f
        var tracking = false
        val minSwipeDist = dp(20)

        glView.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    sx = e.x; sy = e.y; tracking = true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (tracking) {
                        val ddx = e.x - sx; val ddy = e.y - sy
                        if (max(abs(ddx), abs(ddy)) > minSwipeDist) {
                            val c = if (abs(ddx) > abs(ddy)) (if (ddx > 0) 'r' else 'l') else (if (ddy > 0) 'd' else 'u')
                            glView.queueEvent { renderer.press(c) }
                            sx = e.x; sy = e.y
                        }
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    tracking = false
                }
            }
            true
        }

        // ----- 🌟 TOP DEVELOPER WATERMARK BANNER (100% VISIBLE AT TOP) -----
        val tvTopWatermark = label("Developed by muzamilmeerdev", 11f, bold = true, color = 0xEE38F2A0.toInt()).apply {
            gravity = Gravity.CENTER
            background = pill(0xE60A0F1E.toInt(), 0x5538F2A0.toInt(), r = 12)
            setPadding(dp(16), dp(3), dp(16), dp(3))
        }
        root.addView(tvTopWatermark, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = dp(14) })

        // ----- Modern Glassmorphic HUD (Top Bar) -----
        tvScore = label("🎯 0", 15f)
        tvBest = label("🏆 ${prefs.getInt("best", 0)}", 15f)
        tvLevel = label("⚡ LV $savedLevel/100", 13f)

        bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100; progress = 0
            progressTintList = ColorStateList.valueOf(green)
        }

        val centerBar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            background = pill(0xE60E1428.toInt(), 0x4438F2A0.toInt(), r = 16)
            setPadding(dp(14), dp(6), dp(14), dp(6))
            addView(tvLevel)
            addView(bar, LinearLayout.LayoutParams(dp(110), dp(7)).apply { topMargin = dp(2) })
        }

        fun box(v: View) = LinearLayout(this).apply {
            background = pill(0xE60E1428.toInt(), 0x33FFFFFF.toInt(), r = 16)
            setPadding(dp(14), dp(8), dp(14), dp(8))
            addView(v)
        }

        val hud = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(40), dp(16), 0)
            addView(LinearLayout(context).apply { gravity = Gravity.START; addView(box(tvScore)) },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(centerBar)
            addView(LinearLayout(context).apply { gravity = Gravity.END; addView(box(tvBest)) },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        root.addView(hud, FrameLayout.LayoutParams(-1, -2, Gravity.TOP))

        tvFx = label("", 14f).apply { gravity = Gravity.CENTER; alpha = 1f }
        root.addView(tvFx, FrameLayout.LayoutParams(-1, -2, Gravity.TOP).apply { topMargin = dp(100) })

        tvToast = label("", 22f, color = green).apply { gravity = Gravity.CENTER; alpha = 0f }
        root.addView(tvToast, FrameLayout.LayoutParams(-1, -2, Gravity.TOP).apply { topMargin = dp(144) })

        tvBanner = label("", 44f, color = green).apply { gravity = Gravity.CENTER; alpha = 0f }
        tvBannerSub = label("", 17f).apply { gravity = Gravity.CENTER; alpha = 0f }
        root.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            addView(tvBanner); addView(tvBannerSub)
        }, FrameLayout.LayoutParams(-1, -1))

        // ----- Bottom Floating Bar -----
        fun smallBtn(text: String, onClick: () -> Unit) = Button(this).apply {
            this.text = text; setTextColor(Color.WHITE); isAllCaps = false
            textSize = 12f
            background = pill(0xE60E1428.toInt(), 0x33FFFFFF.toInt(), r = 20)
            setPadding(dp(12), dp(6), dp(12), dp(6))
            setOnClickListener { Sfx.click(); onClick() }
        }

        val btnMenu = smallBtn("⚙️ Menu") {}
        val btnCam = smallBtn("📷 View") { glView.queueEvent { renderer.toggleCam() } }
        val btnMute = smallBtn("🔊 SFX") {}
        btnMute.setOnClickListener {
            Sfx.muted = !Sfx.muted
            btnMute.text = if (Sfx.muted) "🔇 SFX" else "🔊 SFX"
            Sfx.click()
        }
        val bottomBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(16), 0, dp(16), dp(20))
            addView(btnMenu, LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(6) })
            addView(btnCam, LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(6) })
            addView(btnMute, LinearLayout.LayoutParams(-2, -2))
        }
        root.addView(bottomBar, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.START))

        // ===== Spacious & Elegant Main Menu Card Overlay =====
        tvTitle = label("🐉 3D SNAKE MASTER", 30f, color = green).apply {
            gravity = Gravity.CENTER
            setShadowLayer(14f, 0f, 0f, green)
        }

        tvMsg = label("100 Levels • Continuous Snake Growth 🐍", 13f, false, 0xFFB0C0E0.toInt()).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(4), 0, dp(14))
        }

        // Difficulty Selector Bar
        fun updateDiffUi() {
            btnEasy.background = if (currentDifficulty == 0) pill(green, 0xFF55FFBA.toInt(), r = 16) else pill(0x22FFFFFF.toInt(), 0x22FFFFFF.toInt(), r = 16)
            btnEasy.setTextColor(if (currentDifficulty == 0) 0xFF04281A.toInt() else Color.WHITE)

            btnMedium.background = if (currentDifficulty == 1) pill(0xFF35C4FF.toInt(), 0xFF88DDFF.toInt(), r = 16) else pill(0x22FFFFFF.toInt(), 0x22FFFFFF.toInt(), r = 16)
            btnMedium.setTextColor(if (currentDifficulty == 1) 0xFF041E28.toInt() else Color.WHITE)

            btnHard.background = if (currentDifficulty == 2) pill(0xFFFF4A3A.toInt(), 0xFFFF7766.toInt(), r = 16) else pill(0x22FFFFFF.toInt(), 0x22FFFFFF.toInt(), r = 16)
            btnHard.setTextColor(if (currentDifficulty == 2) 0xFF280404.toInt() else Color.WHITE)
        }

        fun createDiffBtn(text: String, mode: Int) = Button(this).apply {
            this.text = text
            isAllCaps = false
            textSize = 12f
            setPadding(dp(14), dp(6), dp(14), dp(6))
            setOnClickListener {
                Sfx.click()
                currentDifficulty = mode
                getSharedPreferences("snake3d", MODE_PRIVATE).edit().putInt("difficulty", mode).apply()
                glView.queueEvent { renderer.setDifficulty(mode) }
                updateDiffUi()
            }
        }

        btnEasy = createDiffBtn("🟢 Easy", 0)
        btnMedium = createDiffBtn("🟡 Normal", 1)
        btnHard = createDiffBtn("🔴 Fast", 2)

        val diffLayout = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = pill(0x33000000.toInt(), 0x22FFFFFF.toInt(), r = 20)
            setPadding(dp(4), dp(4), dp(4), dp(4))
            addView(btnEasy)
            addView(btnMedium, LinearLayout.LayoutParams(-2, -2).apply { leftMargin = dp(4); rightMargin = dp(4) })
            addView(btnHard)
        }
        updateDiffUi()

        // Primary Hero Play Button
        btnContinue = Button(this).apply {
            text = if (savedLevel > 1) "▶  CONTINUE (LV $savedLevel/100)" else "▶  PLAY GAME"
            isAllCaps = false
            textSize = 16f
            setTextColor(0xFF04281A.toInt())
            setTypeface(typeface, Typeface.BOLD)
            background = pill(green, 0xFF55FFBA.toInt(), r = 28)
            setPadding(dp(36), dp(14), dp(36), dp(14))
            setOnClickListener {
                Sfx.click()
                glView.queueEvent { renderer.startAtLevel(savedLevel) }
            }
        }

        // Secondary Options Row (Skin + Reset)
        skinBtn = Button(this).apply {
            text = "🎨 ${skinNames[0]}"
            isAllCaps = false
            textSize = 13f
            setTextColor(Color.WHITE)
            background = pill(0x22FFFFFF.toInt(), 0x44FFFFFF.toInt(), r = 18)
            setPadding(dp(16), dp(8), dp(16), dp(8))
            setOnClickListener {
                Sfx.click()
                skinIdx = glView.let {
                    val s = renderer.nextSkin()
                    skinBtn.text = "🎨 ${skinNames[s]}"
                    s
                }
            }
        }

        btnReset = Button(this).apply {
            text = "🔄 Reset (LV 1)"
            isAllCaps = false
            textSize = 13f
            setTextColor(0xFFFFAA99.toInt())
            background = pill(0x22FF4444.toInt(), 0x44FF5555.toInt(), r = 18)
            setPadding(dp(16), dp(8), dp(16), dp(8))
            setOnClickListener {
                Sfx.click()
                savedLevel = 1
                getSharedPreferences("snake3d", MODE_PRIVATE).edit().putInt("savedLevel", 1).apply()
                btnContinue.text = "▶  PLAY GAME"
                glView.queueEvent { renderer.resetToLevel1() }
            }
        }

        val secondaryRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(12), 0, dp(16))
            addView(skinBtn, LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(8) })
            addView(btnReset, LinearLayout.LayoutParams(-2, -2))
        }

        // Developer Social Links Row
        fun socialBtn(text: String, url: String) = Button(this).apply {
            this.text = text
            isAllCaps = false
            textSize = 11f
            setTextColor(0xFFB0C0E0.toInt())
            background = pill(0x22FFFFFF.toInt(), 0x33FFFFFF.toInt(), r = 14)
            setPadding(dp(12), dp(4), dp(12), dp(4))
            setOnClickListener {
                Sfx.click()
                openUrl(url)
            }
        }

        val btnGithub = socialBtn("🐙 GitHub", "https://github.com/muzamilmeerdev")
        val btnLinkedin = socialBtn("💼 LinkedIn", "https://www.linkedin.com/in/muzamilahmadmir")

        val socialLayout = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, 0)
            addView(btnGithub, LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(8) })
            addView(btnLinkedin, LinearLayout.LayoutParams(-2, -2))
        }

        val devCreditLabel = label("Made with ❤ by Muzamil Ahmad Mir", 11f, bold = false, color = 0xAA8899BB.toInt()).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(6), 0, 0)
        }

        overlay = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            setBackgroundColor(0xB3050812.toInt())
            val card = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
                background = pill(0xF20A0F1E.toInt(), 0x5538F2A0.toInt(), r = 32)
                setPadding(dp(28), dp(28), dp(28), dp(24))
                addView(tvTitle)
                addView(tvMsg)
                addView(diffLayout, LinearLayout.LayoutParams(-2, -2).apply { bottomMargin = dp(16) })
                addView(btnContinue, LinearLayout.LayoutParams(-2, -2))
                addView(secondaryRow)
                addView(socialLayout)
                addView(devCreditLabel)
            }
            addView(card, LinearLayout.LayoutParams(-2, -2).apply {
                leftMargin = dp(24); rightMargin = dp(24)
            })
        }
        root.addView(overlay, FrameLayout.LayoutParams(-1, -1))

        btnMenu.setOnClickListener {
            Sfx.click()
            overlay.visibility = View.VISIBLE
        }

        // ===== 🌟 STYLISH 3D SNAKE SPLASH SCREEN OVERLAY =====
        val tvSplashIcon = label("🐉👑", 64f).apply { gravity = Gravity.CENTER }
        val tvSplashTitle = label("3D SNAKE MASTER", 26f, bold = true, color = green).apply {
            gravity = Gravity.CENTER
            setShadowLayer(16f, 0f, 0f, green)
        }
        val tvSplashSub = label("100 Levels • Ultra 3D Slither", 13f, bold = false, color = 0xFFB0C0E0.toInt()).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(4), 0, dp(24))
        }

        val splashLoader = ProgressBar(this).apply {
            indeterminateTintList = ColorStateList.valueOf(green)
        }

        val tvSplashStatus = label("Loading 3D Shaders...", 12f, bold = false, color = 0xAA8899BB.toInt()).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, 0)
        }

        val tvSplashDev = label("Developed by Muzamil Ahmad Mir", 11f, bold = false, color = 0x80B0C0E0.toInt()).apply {
            gravity = Gravity.CENTER
        }

        val splashContent = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            addView(tvSplashIcon)
            addView(tvSplashTitle)
            addView(tvSplashSub)
            addView(splashLoader, LinearLayout.LayoutParams(dp(36), dp(36)))
            addView(tvSplashStatus)
        }

        splashOverlay = FrameLayout(this).apply {
            setBackgroundColor(0xFF050812.toInt())
            addView(splashContent, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
            addView(tvSplashDev, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply { bottomMargin = dp(36) })
        }
        root.addView(splashOverlay, FrameLayout.LayoutParams(-1, -1))

        setContentView(root)

        // Smooth Splash Screen Progress & Fade-out Transition
        handler.postDelayed({ tvSplashStatus.text = "Initializing 3D World..." }, 800)
        handler.postDelayed({ tvSplashStatus.text = "Ready!" }, 1500)
        handler.postDelayed({
            splashOverlay.animate()
                .alpha(0f)
                .setDuration(500)
                .withEndAction { splashOverlay.visibility = View.GONE }
                .start()
        }, 2000)
    }

    override fun onPause() {
        super.onPause()
        glView.queueEvent { renderer.pause() }
        glView.onPause()
    }

    override fun onResume() {
        super.onResume()
        glView.onResume()
    }

    // ----- GameListener (GL thread callbacks -> UI thread) -----
    private fun flash(v: TextView, text: String, hold: Long) {
        v.text = text; v.animate().cancel(); v.alpha = 1f
        v.animate().alpha(0f).setStartDelay(hold).setDuration(400).start()
    }

    override fun onHud(score: Int, level: Int, best: Int, levelName: String, progress: Float, accent: Int) {
        runOnUiThread {
            tvScore.text = "🎯 $score"; tvBest.text = "🏆 $best"
            tvLevel.text = "⚡ LV $level/100 · $levelName"
            bar.progress = (progress * 100).toInt()
            bar.progressTintList = ColorStateList.valueOf(accent)
            tvToast.setTextColor(accent); tvBanner.setTextColor(accent); tvTitle.setTextColor(accent)
        }
    }

    override fun onSaveLevel(level: Int, score: Int, best: Int) {
        runOnUiThread {
            if (level > savedLevel) {
                savedLevel = level
                getSharedPreferences("snake3d", MODE_PRIVATE).edit()
                    .putInt("savedLevel", savedLevel)
                    .putInt("best", best)
                    .apply()
                btnContinue.text = "▶  CONTINUE (LV $savedLevel/100)"
            }
        }
    }

    override fun onFx(text: String) { runOnUiThread { tvFx.text = text } }
    override fun onToast(text: String) { runOnUiThread { flash(tvToast, text, 450) } }
    override fun onBanner(title: String, sub: String) {
        runOnUiThread { flash(tvBanner, title, 850); flash(tvBannerSub, sub, 850) }
    }

    override fun onState(state: Int, score: Int, level: Int, best: Int) {
        runOnUiThread {
            when (state) {
                1 -> {
                    overlay.visibility = View.GONE
                }
                2 -> {
                    tvTitle.text = "GAME PAUSED"
                    tvMsg.text = "Take a breather!\nTap below when ready to continue."
                    btnContinue.text = "▶  RESUME (LV $level)"
                    overlay.visibility = View.VISIBLE
                }
                3 -> {
                    if (level > savedLevel) savedLevel = level
                    getSharedPreferences("snake3d", MODE_PRIVATE).edit()
                        .putInt("savedLevel", savedLevel)
                        .putInt("best", best)
                        .apply()
                    handler.postDelayed({
                        tvTitle.text = "GAME OVER 💥"
                        tvMsg.text = "Final Score: $score\nReached Level $level/100 • Saved Level $savedLevel"
                        btnContinue.text = "▶  CONTINUE (LV $savedLevel/100)"
                        overlay.visibility = View.VISIBLE
                    }, 600)
                }
            }
        }
    }
}

/** Saari sounds code se banti hain (koi mp3/wav file nahi chahiye). */
interface GameListener {
    fun onHud(score: Int, level: Int, best: Int, levelName: String, progress: Float, accent: Int)
    fun onSaveLevel(level: Int, score: Int, best: Int)
    fun onFx(text: String)
    fun onToast(text: String)
    fun onBanner(title: String, sub: String)
    /** state: 0 idle, 1 play, 2 paused, 3 over */
    fun onState(state: Int, score: Int, level: Int, best: Int)
}

class Mesh(data: FloatArray) {
    val buf: FloatBuffer = ByteBuffer.allocateDirect(data.size * 4)
        .order(ByteOrder.nativeOrder()).asFloatBuffer().apply { put(data); position(0) }
    val count = data.size / 6

    companion object {
        fun cube(): Mesh {
            val faces = arrayOf(
                floatArrayOf(0f, 0f, 1f, -.5f, -.5f, .5f, .5f, -.5f, .5f, .5f, .5f, .5f, -.5f, .5f, .5f),
                floatArrayOf(0f, 0f, -1f, .5f, -.5f, -.5f, -.5f, -.5f, -.5f, -.5f, .5f, -.5f, .5f, .5f, -.5f),
                floatArrayOf(1f, 0f, 0f, .5f, -.5f, .5f, .5f, -.5f, -.5f, .5f, .5f, -.5f, .5f, .5f, .5f),
                floatArrayOf(-1f, 0f, 0f, -.5f, -.5f, -.5f, -.5f, -.5f, .5f, -.5f, .5f, .5f, -.5f, .5f, -.5f),
                floatArrayOf(0f, 1f, 0f, -.5f, .5f, .5f, .5f, .5f, .5f, .5f, .5f, -.5f, -.5f, .5f, -.5f),
                floatArrayOf(0f, -1f, 0f, -.5f, -.5f, -.5f, .5f, -.5f, -.5f, .5f, -.5f, .5f, -.5f, -.5f, -.5f)
            )
            val l = ArrayList<Float>()
            for (f in faces) {
                for (idx in intArrayOf(0, 1, 2, 0, 2, 3)) {
                    l.add(f[3 + idx * 3]); l.add(f[4 + idx * 3]); l.add(f[5 + idx * 3])
                    l.add(f[0]); l.add(f[1]); l.add(f[2])
                }
            }
            return Mesh(l.toFloatArray())
        }

        fun sphere(stacks: Int = 16, slices: Int = 22): Mesh {
            val l = ArrayList<Float>()
            fun pt(i: Int, j: Int): FloatArray {
                val v = Math.PI * i / stacks
                val u = 2 * Math.PI * j / slices
                return floatArrayOf((sin(v) * cos(u)).toFloat(), cos(v).toFloat(), (sin(v) * sin(u)).toFloat())
            }
            fun add(p: FloatArray) {
                l.add(p[0] * .5f); l.add(p[1] * .5f); l.add(p[2] * .5f)
                l.add(p[0]); l.add(p[1]); l.add(p[2])
            }
            for (i in 0 until stacks) for (j in 0 until slices) {
                val a = pt(i, j); val b = pt(i + 1, j); val c = pt(i + 1, j + 1); val d = pt(i, j + 1)
                add(a); add(b); add(c); add(a); add(c); add(d)
            }
            return Mesh(l.toFloatArray())
        }
    }
}

private class Cell(val x: Int, val z: Int)
private class Theme(val name: String, val floor: Int, val wall: Int, val bg: Int, val speed: Float)
private class Part(var x: Float, var y: Float, var z: Float, var vx: Float, var vy: Float, var vz: Float, var life: Float, val c: FloatArray)
private class Power(val type: Int, val x: Int, val z: Int, var ttl: Float)

class GameRenderer(
    private val listener: GameListener,
    private var bestScore: Int,
    private var startSavedLevel: Int = 1,
    private var currentDifficulty: Int = 1 // 0: Easy, 1: Medium, 2: Hard
) : GLSurfaceView.Renderer {

    private val gridN = 20
    private val gridH = 10f
    private val needApples = 5

    // Procedural Theme Bank for 100 Levels
    private val baseThemes = listOf(
        Theme("Neon Meadow", 0xFF141C36.toInt(), 0xFF38F2A0.toInt(), 0xFF0B1020.toInt(), .16f),
        Theme("Ocean Deep", 0xFF0E2A3A.toInt(), 0xFF35C4FF.toInt(), 0xFF061A26.toInt(), .145f),
        Theme("Sunset Desert", 0xFF3A2314.toInt(), 0xFFFFA43A.toInt(), 0xFF24120A.toInt(), .13f),
        Theme("Violet Void", 0xFF24123A.toInt(), 0xFFC86BFF.toInt(), 0xFF120A24.toInt(), .115f),
        Theme("Lava Core", 0xFF3A1414.toInt(), 0xFFFF4A3A.toInt(), 0xFF240808.toInt(), .10f),
        Theme("Cyber Matrix", 0xFF0A281E.toInt(), 0xFF00FF99.toInt(), 0xFF04140E.toInt(), .15f),
        Theme("Solar Flare", 0xFF321A08.toInt(), 0xFFFF9900.toInt(), 0xFF180A04.toInt(), .13f),
        Theme("Quantum Realm", 0xFF1A0A32.toInt(), 0xFFD435FF.toInt(), 0xFF0A0418.toInt(), .11f),
        Theme("Titanium Forge", 0xFF1A222A.toInt(), 0xFF00E5FF.toInt(), 0xFF0C1014.toInt(), .10f),
        Theme("Infinity Master", 0xFF2A0A1A.toInt(), 0xFFFF358B.toInt(), 0xFF14040C.toInt(), .085f)
    )

    // Dynamic procedural theme generator for 100 levels
    private fun currentTheme(): Theme {
        val index = (level - 1) % baseThemes.size
        val realmPrefix = arrayOf(
            "Alpha", "Beta", "Gamma", "Delta", "Omega", "Hyper", "Ultra", "Cosmic", "Prime", "Master"
        )
        val realmName = "${realmPrefix[(level - 1) / 10 % realmPrefix.size]} ${baseThemes[index].name}"
        val base = baseThemes[index]
        return Theme(realmName, base.floor, base.wall, base.bg, base.speed)
    }

    // ---------- OpenGL ----------
    private var program = 0
    private var aPosHandle = 0; private var aNorHandle = 0
    private var uVPHandle = 0; private var uMHandle = 0; private var uColorHandle = 0; private var uGlowHandle = 0
    private var uLightHandle = 0; private var uFogHandle = 0; private var uCamHandle = 0
    private lateinit var cubeMesh: Mesh
    private lateinit var sphereMesh: Mesh
    private val proj = FloatArray(16); private val view = FloatArray(16)
    private val vp = FloatArray(16); private val model = FloatArray(16)
    private var aspect = 1f

    private val vertexShaderCode = """
        uniform mat4 uVP; uniform mat4 uM;
        attribute vec3 aPos; attribute vec3 aNor;
        varying vec3 vN; varying vec3 vW;
        void main(){ 
            vec4 w = uM * vec4(aPos, 1.0); 
            vW = w.xyz; 
            vN = mat3(uM) * aNor; 
            gl_Position = uVP * w; 
        }
    """.trimIndent()

    private val fragmentShaderCode = """
        precision mediump float;
        varying vec3 vN; varying vec3 vW;
        uniform vec4 uColor; uniform float uGlow; uniform vec3 uLight; uniform vec3 uFog; uniform vec3 uCam;
        void main(){
          vec3 n = normalize(vN);
          vec3 l = normalize(uLight);
          float diff = max(dot(n, l), 0.0);
          
          // Specular Highlight
          vec3 v = normalize(uCam - vW);
          vec3 r = reflect(-l, n);
          float spec = pow(max(dot(v, r), 0.0), 28.0) * 0.55;
          
          // Rim Lighting (Glowing 3D Outline)
          float rim = pow(1.0 - max(dot(n, v), 0.0), 3.0) * 0.35;
          
          vec3 c = uColor.rgb * (0.35 + 0.65 * diff) + vec3(spec) + uColor.rgb * (uGlow + rim);
          
          // Soft atmospheric fog
          float f = clamp((distance(vW, uCam) - 100.0) / 120.0, 0.0, 1.0);
          gl_FragColor = vec4(mix(c, uFog, f), uColor.a);
        }
    """.trimIndent()

    // ---------- Game State ----------
    private var gameState = 0
    private val snake = ArrayList<Cell>()
    private val px = FloatArray(1000); private val pz = FloatArray(1000)
    private var dx = 0; private var dz = -1
    private var lastDx = 0; private var lastDz = -1

    // Input Queue
    private val inputQueue = ArrayDeque<Pair<Int, Int>>()

    private var foodX = 0; private var foodZ = 0
    private var isGoldenApple = false
    private var score = 0; private var level = min(startSavedLevel, 100); private var eaten = 0
    private var moveInterval = .16f; private var moveAcc = 0f
    private val obstacles = ArrayList<Cell>(); private val obstHeights = ArrayList<Float>()
    private var activePowerup: Power? = null
    private var fxSlow = 0f; private var fxX2 = 0f; private var fxGhost = 0f
    private var combo = 1; private var lastEatTime = 0L
    private val particles = ArrayList<Part>()
    private var camMode = 0; private var skinIdx = 0
    private var shakeAmount = 0f; private var elapsedTime = 0f; private var lastTimeNanos = 0L
    private val eye = floatArrayOf(0f, 24f, 14f); private val lookTarget = floatArrayOf(0f, 0f, 0f)
    private var camDx = 0f; private var camDz = -1f; private var headAngle = 180f
    private var fxText = ""
    private val random = Random.Default

    // Ambient 3D Cosmic Starfield Background Particles
    private val starfield = Array(45) {
        floatArrayOf(
            (random.nextFloat() - .5f) * 65f,
            random.nextFloat() * 30f + 2f,
            (random.nextFloat() - .5f) * 65f,
            random.nextFloat() * .06f + .03f
        )
    }

    // ---------- Helpers ----------
    private fun rgb(c: Int) = floatArrayOf(Color.red(c) / 255f, Color.green(c) / 255f, Color.blue(c) / 255f)

    // Dynamic speed based on selected difficulty mode
    private fun calcLevelSpeed(): Float {
        return when (currentDifficulty) {
            0 -> .22f // Easy: Relaxed slow speed from start to finish!
            2 -> max(.075f, .11f - ((level - 1) / 10f) * .01f) // Hard: Fast
            else -> max(.085f, currentTheme().speed - ((level - 1) / 10f) * .008f) // Medium: Normal
        }
    }

    private fun worldX(x: Int) = x - gridH + .5f
    private fun worldZ(z: Int) = z - gridH + .5f
    private fun isCellFree(x: Int, z: Int) = snake.none { it.x == x && it.z == z } && obstacles.none { it.x == x && it.z == z }

    private fun powerColor(type: Int) = when (type) {
        0 -> floatArrayOf(.2f, .77f, 1f)
        1 -> floatArrayOf(1f, .82f, .23f)
        else -> floatArrayOf(1f, 1f, 1f)
    }

    private fun segmentColor(i: Int, len: Int): FloatArray {
        val f = i.toFloat() / max(len, 1)
        val hue = when (skinIdx) {
            0 -> 150f - 36f * f
            1 -> 8f + 25f * f
            2 -> 195f + 30f * f
            else -> (i * 25f + elapsedTime * 20f) % 360f
        }
        val c = Color.HSVToColor(floatArrayOf(hue, .78f, if (i == 0) 1f else .92f))
        return rgb(c)
    }

    private fun notifyHud() = listener.onHud(score, level, bestScore, currentTheme().name, eaten / needApples.toFloat(), currentTheme().wall)

    // ---------- GL Setup ----------
    private fun compileShader(type: Int, src: String): Int {
        val s = GLES20.glCreateShader(type)
        GLES20.glShaderSource(s, src)
        GLES20.glCompileShader(s)
        return s
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        program = GLES20.glCreateProgram()
        GLES20.glAttachShader(program, compileShader(GLES20.GL_VERTEX_SHADER, vertexShaderCode))
        GLES20.glAttachShader(program, compileShader(GLES20.GL_FRAGMENT_SHADER, fragmentShaderCode))
        GLES20.glLinkProgram(program)
        aPosHandle = GLES20.glGetAttribLocation(program, "aPos")
        aNorHandle = GLES20.glGetAttribLocation(program, "aNor")
        uVPHandle = GLES20.glGetUniformLocation(program, "uVP")
        uMHandle = GLES20.glGetUniformLocation(program, "uM")
        uColorHandle = GLES20.glGetUniformLocation(program, "uColor")
        uGlowHandle = GLES20.glGetUniformLocation(program, "uGlow")
        uLightHandle = GLES20.glGetUniformLocation(program, "uLight")
        uFogHandle = GLES20.glGetUniformLocation(program, "uFog")
        uCamHandle = GLES20.glGetUniformLocation(program, "uCam")
        cubeMesh = Mesh.cube(); sphereMesh = Mesh.sphere()
        lastTimeNanos = System.nanoTime()
        if (snake.isEmpty()) resetGameToLevel(startSavedLevel) else applyThemeBackground()
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        GLES20.glViewport(0, 0, width, height)
        aspect = width.toFloat() / height
        Matrix.perspectiveM(proj, 0, 50f, aspect, .1f, 300f)
    }

    private fun applyThemeBackground() {
        val b = rgb(currentTheme().bg)
        GLES20.glClearColor(b[0], b[1], b[2], 1f)
    }

    // ---------- Controls ----------
    fun setDifficulty(mode: Int) {
        currentDifficulty = mode
        moveInterval = calcLevelSpeed()
    }

    fun startAtLevel(targetLv: Int) {
        resetGameToLevel(targetLv)
        gameState = 1
        listener.onState(1, score, level, bestScore)
    }

    fun resetToLevel1() {
        startSavedLevel = 1
        resetGameToLevel(1)
        gameState = 1
        listener.onState(1, score, level, bestScore)
    }

    fun pause() {
        if (gameState == 1) { gameState = 2; listener.onState(2, score, level, bestScore) }
        else if (gameState == 2) { gameState = 1; listener.onState(1, score, level, bestScore) }
    }

    fun toggleCam() { camMode = 1 - camMode }
    fun nextSkin(): Int { skinIdx = (skinIdx + 1) % 4; return skinIdx }

    fun press(c: Char) {
        if (gameState != 1) return

        val referenceDx: Int
        val referenceDz: Int
        if (inputQueue.isNotEmpty()) {
            val lastInQueue = inputQueue.last
            referenceDx = lastInQueue.first
            referenceDz = lastInQueue.second
        } else {
            referenceDx = lastDx
            referenceDz = lastDz
        }

        var newDx = 0; var newDz = 0
        if (camMode == 1) { // Follow Cam mode
            when (c) {
                'l' -> { newDx = referenceDz; newDz = -referenceDx }
                'r' -> { newDx = -referenceDz; newDz = referenceDx }
                else -> return
            }
        } else { // Cardinal turn
            when (c) {
                'u' -> { newDx = 0; newDz = -1 }
                'd' -> { newDx = 0; newDz = 1 }
                'l' -> { newDx = -1; newDz = 0 }
                'r' -> { newDx = 1; newDz = 0 }
            }
        }

        if (newDx == -referenceDx && newDz == -referenceDz) return
        if (newDx == referenceDx && newDz == referenceDz) return

        if (inputQueue.size < 2) {
            inputQueue.add(Pair(newDx, newDz))
            Sfx.turn()
        }
    }

    private fun resetGameToLevel(startLv: Int) {
        snake.clear()
        inputQueue.clear()

        score = 0
        level = max(1, min(startLv, 100))
        eaten = 0
        moveAcc = 0f
        camDx = 0f; camDz = -1f; headAngle = 180f

        // Snake length grows with initial level reached!
        val initialLen = min(3 + (level - 1) * 2, 35)
        val startX = 10
        val startZ = 10
        for (i in 0 until initialLen) {
            val zPos = min(gridN - 1, startZ + i)
            snake.add(Cell(startX, zPos))
        }
        for (i in 0 until snake.size) {
            px[i] = worldX(snake[i].x)
            pz[i] = worldZ(snake[i].z)
        }

        dx = 0; dz = -1; lastDx = 0; lastDz = -1
        applyThemeBackground()
        moveInterval = calcLevelSpeed()
        spawnObstacles()
        spawnFood()
        clearPowerups()
        notifyHud()
    }

    private fun spawnFood() {
        var x: Int; var z: Int
        do { x = random.nextInt(gridN); z = random.nextInt(gridN) } while (!isCellFree(x, z))
        foodX = x; foodZ = z
        // 20% chance for Rare Golden Bonus Apple
        isGoldenApple = random.nextFloat() <= 0.20f
    }

    private fun spawnObstacles() {
        obstacles.clear(); obstHeights.clear()
        val count = if (currentDifficulty == 0) 0 else min((level - 1) * 2, 8)
        val head = snake[0]
        var tries = 0
        while (obstacles.size < count && tries < 500) {
            tries++
            val x = random.nextInt(gridN); val z = random.nextInt(gridN)
            if (abs(x - head.x) + abs(z - head.z) < 5) continue
            if (!isCellFree(x, z)) continue
            obstacles.add(Cell(x, z)); obstHeights.add(.9f + random.nextFloat() * .6f)
        }
    }

    private fun clearPowerups() {
        activePowerup = null; fxSlow = 0f; fxX2 = 0f; fxGhost = 0f; combo = 1; lastEatTime = 0L
        fxText = ""; listener.onFx("")
    }

    private fun maybeSpawnPowerup() {
        if (activePowerup != null || random.nextFloat() > .4f) return
        var x: Int; var z: Int; var tries = 0
        do {
            x = random.nextInt(gridN); z = random.nextInt(gridN); tries++
        } while (tries < 100 && (!isCellFree(x, z) || (x == foodX && z == foodZ)))
        activePowerup = Power(random.nextInt(3), x, z, 10f)
    }

    private fun collectPowerup() {
        val p = activePowerup ?: return
        when (p.type) {
            0 -> { fxSlow = 6f; listener.onToast("🐢 Slow-mo") }
            1 -> { fxX2 = 8f; listener.onToast("✨ Double points") }
            else -> { fxGhost = 6f; listener.onToast("👻 Ghost mode") }
        }
        Sfx.power()
        Haptics.power()
        spawnParticleBurst(worldX(p.x), .6f, worldZ(p.z), powerColor(p.type))
        activePowerup = null
    }

    private fun tickEffects(dt: Float) {
        fxSlow = max(0f, fxSlow - dt)
        fxX2 = max(0f, fxX2 - dt)
        fxGhost = max(0f, fxGhost - dt)
        activePowerup?.let { it.ttl -= dt; if (it.ttl <= 0f) activePowerup = null }
        val sb = StringBuilder()
        if (fxSlow > 0) sb.append("🐢 Slow ${ceil(fxSlow).toInt()}s   ")
        if (fxX2 > 0) sb.append("✨ x2 ${ceil(fxX2).toInt()}s   ")
        if (fxGhost > 0) sb.append("👻 Ghost ${ceil(fxGhost).toInt()}s")
        val s = sb.toString()
        if (s != fxText) { fxText = s; listener.onFx(s) }
    }

    private fun spawnParticleBurst(x: Float, y: Float, z: Float, color: FloatArray) {
        for (i in 0 until 20) {
            particles.add(
                Part(x, y, z, (random.nextFloat() - .5f) * 5.5f, random.nextFloat() * 5.5f + 1f,
                    (random.nextFloat() - .5f) * 5.5f, .75f, color)
            )
        }
    }

    private fun levelUp() {
        if (level < 100) {
            level++
        }
        eaten = 0
        moveInterval = calcLevelSpeed()
        applyThemeBackground()
        spawnObstacles()
        Sfx.level()
        listener.onSaveLevel(level, score, bestScore)
        listener.onBanner("LEVEL $level", currentTheme().name)
    }

    private fun gameOver() {
        gameState = 3
        Sfx.over()
        Haptics.gameOver()
        shakeAmount = .8f
        spawnParticleBurst(px[0], .5f, pz[0], floatArrayOf(1f, .23f, .3f))
        if (score > bestScore) bestScore = score
        listener.onState(3, score, level, bestScore)
    }

    private fun gameStep() {
        if (inputQueue.isNotEmpty()) {
            val nextDir = inputQueue.poll()
            if (nextDir != null) {
                dx = nextDir.first
                dz = nextDir.second
            }
        }
        lastDx = dx; lastDz = dz
        val headX = snake[0].x + dx
        val headZ = snake[0].z + dz
        val isEating = headX == foodX && headZ == foodZ
        val bodyCheckEnd = if (isEating) snake.size else snake.size - 1
        var isDead = headX < 0 || headZ < 0 || headX >= gridN || headZ >= gridN

        if (!isDead && fxGhost <= 0f) {
            if (obstacles.any { it.x == headX && it.z == headZ }) isDead = true
            for (i in 0 until bodyCheckEnd) {
                if (snake[i].x == headX && snake[i].z == headZ) { isDead = true; break }
            }
        }
        if (isDead) { gameOver(); return }

        snake.add(0, Cell(headX, headZ))
        activePowerup?.let { if (headX == it.x && headZ == it.z) collectPowerup() }

        if (isEating) {
            val now = System.currentTimeMillis()
            combo = if (now - lastEatTime < 4000) min(combo + 1, 5) else 1
            lastEatTime = now

            val basePts = if (isGoldenApple) 30 else 10
            val pts = basePts * level * combo * (if (fxX2 > 0f) 2 else 1)
            score += pts

            val toastText = if (isGoldenApple) "🌟 GOLDEN APPLE +$pts!" else "+$pts" + (if (combo > 1) "  x$combo COMBO!" else "")
            listener.onToast(toastText)
            eaten++
            Sfx.eat()
            Haptics.eat()

            val pColor = if (isGoldenApple) floatArrayOf(1f, .85f, .1f) else floatArrayOf(1f, .45f, .5f)
            spawnParticleBurst(worldX(foodX), .5f, worldZ(foodZ), pColor)
            moveInterval = max(.065f, moveInterval - .0025f)
            val n = snake.size
            px[n - 1] = px[n - 2]; pz[n - 1] = pz[n - 2]
            if (eaten >= needApples) levelUp()
            maybeSpawnPowerup()
            spawnFood()
            notifyHud()
        } else {
            snake.removeAt(snake.size - 1)
        }
    }

    // ---------- Frame Loop ----------
    override fun onDrawFrame(gl: GL10?) {
        val nowNanos = System.nanoTime()
        val dt = min((nowNanos - lastTimeNanos) / 1e9f, .033f)
        lastTimeNanos = nowNanos
        elapsedTime += dt

        if (gameState == 1) {
            tickEffects(dt)
            val currentInterval = moveInterval * (if (fxSlow > 0f) 1.7f else 1f)
            moveAcc += dt
            while (moveAcc >= currentInterval && gameState == 1) {
                moveAcc -= currentInterval
                gameStep()
            }
        }
        animatePositions(dt)
        renderScene()
    }

    private fun animatePositions(dt: Float) {
        val k = 1f - exp(-dt * 22f)
        for (i in 0 until snake.size) {
            px[i] += (worldX(snake[i].x) - px[i]) * k
            pz[i] += (worldZ(snake[i].z) - pz[i]) * k
        }

        // Slithering energy trail particles
        if (gameState == 1 && random.nextFloat() < .25f) {
            val color = segmentColor(0, snake.size)
            particles.add(Part(px[0], .2f, pz[0], (random.nextFloat() - .5f) * 1.2f, random.nextFloat() * 1.2f, (random.nextFloat() - .5f) * 1.2f, .45f, color))
        }

        val targetAngle = Math.toDegrees(atan2(dx.toDouble(), dz.toDouble())).toFloat()
        var angleDiff = targetAngle - headAngle
        while (angleDiff > 180f) angleDiff -= 360f
        while (angleDiff < -180f) angleDiff += 360f
        headAngle += angleDiff * k

        val it = particles.iterator()
        while (it.hasNext()) {
            val p = it.next()
            p.life -= dt; p.vy -= 12f * dt
            p.x += p.vx * dt; p.y += p.vy * dt; p.z += p.vz * dt
            if (p.life <= 0f) it.remove()
        }
        shakeAmount = max(0f, shakeAmount - dt * 1.8f)

        val tx: Float; val ty: Float; val tz: Float
        val lx: Float; val ly: Float; val lz: Float
        val camK: Float
        if (camMode == 0) { // Isometric Overview View (Auto-fit on all screens)
            val safeAspect = max(0.2f, aspect)
            val reqDistX = (gridN + 3.0f) / (2f * safeAspect * tan(Math.toRadians(25.0)).toFloat())
            val reqDistZ = (gridN + 3.0f) / (2f * tan(Math.toRadians(25.0)).toFloat())
            val camScale = max(1.0f, max(reqDistX, reqDistZ) / 22.0f)

            tx = 0f
            ty = 26f * camScale
            tz = 16f * camScale
            lx = 0f; ly = 0f; lz = 0f
            camK = 1f - exp(-dt * 6f)
        } else { // Follow Cam View
            val q = 1f - exp(-dt * 8f)
            camDx += (dx - camDx) * q; camDz += (dz - camDz) * q
            val len = sqrt(camDx * camDx + camDz * camDz)
            if (len > .001f) { camDx /= len; camDz /= len }
            tx = px[0] - camDx * 5.5f; ty = 4.2f; tz = pz[0] - camDx * 5.5f
            lx = px[0] + camDx * 4f; ly = .4f; lz = pz[0] + camDx * 4f
            camK = 1f - exp(-dt * 8f)
        }
        eye[0] += (tx - eye[0]) * camK; eye[1] += (ty - eye[1]) * camK; eye[2] += (tz - eye[2]) * camK
        lookTarget[0] += (lx - lookTarget[0]) * camK; lookTarget[1] += (ly - lookTarget[1]) * camK; lookTarget[2] += (lz - lookTarget[2]) * camK
    }

    private fun drawMesh(
        m: Mesh, x: Float, y: Float, z: Float, sx: Float, sy: Float, sz: Float,
        ry: Float, c: FloatArray, a: Float = 1f, glow: Float = 0f
    ) {
        Matrix.setIdentityM(model, 0)
        Matrix.translateM(model, 0, x, y, z)
        Matrix.rotateM(model, 0, ry, 0f, 1f, 0f)
        Matrix.scaleM(model, 0, sx, sy, sz)
        GLES20.glUniformMatrix4fv(uMHandle, 1, false, model, 0)
        GLES20.glUniform4f(uColorHandle, c[0], c[1], c[2], a)
        GLES20.glUniform1f(uGlowHandle, glow)
        m.buf.position(0)
        GLES20.glVertexAttribPointer(aPosHandle, 3, GLES20.GL_FLOAT, false, 24, m.buf)
        GLES20.glEnableVertexAttribArray(aPosHandle)
        m.buf.position(3)
        GLES20.glVertexAttribPointer(aNorHandle, 3, GLES20.GL_FLOAT, false, 24, m.buf)
        GLES20.glEnableVertexAttribArray(aNorHandle)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, m.count)
    }

    private fun renderScene() {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        GLES20.glUseProgram(program)

        val ex = eye[0] + (random.nextFloat() - .5f) * shakeAmount
        val ey = eye[1] + (random.nextFloat() - .5f) * shakeAmount
        Matrix.setLookAtM(view, 0, ex, ey, eye[2], lookTarget[0], lookTarget[1], lookTarget[2], 0f, 1f, 0f)
        Matrix.multiplyMM(vp, 0, proj, 0, view, 0)
        GLES20.glUniformMatrix4fv(uVPHandle, 1, false, vp, 0)
        GLES20.glUniform3f(uLightHandle, .4f, 1f, .3f)
        val fog = rgb(currentTheme().bg)
        GLES20.glUniform3f(uFogHandle, fog[0], fog[1], fog[2])
        GLES20.glUniform3f(uCamHandle, ex, ey, eye[2])

        val theme = currentTheme()
        val floorC = rgb(theme.floor); val wallC = rgb(theme.wall)
        val gridC = floatArrayOf(
            floorC[0] * .8f + wallC[0] * .2f, floorC[1] * .8f + wallC[1] * .2f, floorC[2] * .8f + wallC[2] * .2f
        )
        val pulseGlow = .5f + sin(elapsedTime * 2.5f) * .15f

        // Floor + Grid
        drawMesh(cubeMesh, 0f, -.05f, 0f, gridN.toFloat(), .1f, gridN.toFloat(), 0f, floorC)
        for (i in 0..gridN) {
            val p = i - gridH
            drawMesh(cubeMesh, 0f, .006f, p, gridN.toFloat(), .01f, .04f, 0f, gridC)
            drawMesh(cubeMesh, p, .006f, 0f, .04f, .01f, gridN.toFloat(), 0f, gridC)
        }
        // Walls
        val wallOffset = gridH + .15f
        drawMesh(cubeMesh, 0f, .35f, -wallOffset, gridN + .6f, .7f, .3f, 0f, wallC, 1f, pulseGlow)
        drawMesh(cubeMesh, 0f, .35f, wallOffset, gridN + .6f, .7f, .3f, 0f, wallC, 1f, pulseGlow)
        drawMesh(cubeMesh, -wallOffset, .35f, 0f, .3f, .7f, gridN.toFloat(), 0f, wallC, 1f, pulseGlow)
        drawMesh(cubeMesh, wallOffset, .35f, 0f, .3f, .7f, gridN.toFloat(), 0f, wallC, 1f, pulseGlow)

        // Obstacles
        for (i in 0 until obstacles.size) {
            val h = obstHeights[i]
            drawMesh(cubeMesh, worldX(obstacles[i].x), h / 2f, worldZ(obstacles[i].z), .9f, h, .9f, 0f, wallC, 1f, .25f)
        }

        // Ambient 3D Cosmic Starfield Particles
        val starC = rgb(theme.wall)
        for (st in starfield) {
            val sy = st[1] + sin(elapsedTime * 2f + st[0]) * .3f
            drawMesh(cubeMesh, st[0], sy, st[2], st[3], st[3], st[3], elapsedTime * 30f, starC, .6f, .8f)
        }

        // Animated Pulsating Glowing Aura Disc below Apple
        val auraScale = .92f + sin(elapsedTime * 8f) * .18f
        val auraColor = if (isGoldenApple) floatArrayOf(1f, .85f, .10f) else floatArrayOf(1f, .20f, .30f)
        drawMesh(sphereMesh, worldX(foodX), .01f, worldZ(foodZ), auraScale, .01f, auraScale, 0f, auraColor, .55f, .9f)

        // Animated Glossy Food / Apple or Rare Golden Apple
        val foodY = .5f + sin(elapsedTime * 4f) * .12f
        val foodScale = .76f + sin(elapsedTime * 6f) * .04f
        val appleColor = if (isGoldenApple) floatArrayOf(1f, .85f, .10f) else floatArrayOf(1f, .20f, .28f)
        val leafColor = floatArrayOf(.18f, .85f, .30f)
        drawMesh(sphereMesh, worldX(foodX), foodY, worldZ(foodZ), foodScale, foodScale, foodScale, elapsedTime * 40f, appleColor, 1f, if (isGoldenApple) .8f else .35f)
        // Green Leaf on Apple
        drawMesh(sphereMesh, worldX(foodX) + .15f, foodY + .38f, worldZ(foodZ), .22f, .10f, .16f, elapsedTime * 40f, leafColor, 1f, .2f)

        // Power-up
        activePowerup?.let {
            if (it.ttl > 3f || floor(elapsedTime * 6f).toInt() % 2 == 0) {
                drawMesh(cubeMesh, worldX(it.x), .6f + sin(elapsedTime * 4.5f) * .12f, worldZ(it.z), .52f, .52f, .52f, elapsedTime * 180f, powerColor(it.type), 1f, .6f)
            }
        }

        // Particle Burst Effects
        for (p in particles) {
            val s = .12f * max(p.life, 0f) / .8f
            drawMesh(cubeMesh, p.x, p.y, p.z, s, s, s, 0f, p.c, 1f, .5f)
        }

        // Snake Body
        val alpha = if (fxGhost > 0f) .45f else 1f
        for (i in snake.size - 1 downTo 0) {
            val s = if (i == 0) 1.08f else 1.02f * (1f - .25f * i / snake.size)
            val waveY = .5f + sin(elapsedTime * 9f - i * .35f) * .04f
            drawMesh(sphereMesh, px[i], waveY, pz[i], s, s, s, 0f, segmentColor(i, snake.size), alpha, .05f)
        }

        // 3D Snake Eyes & Sticking Tongue
        val angleRad = Math.toRadians(headAngle.toDouble())
        val fx = sin(angleRad).toFloat(); val fz = cos(angleRad).toFloat()
        val rx = cos(angleRad).toFloat(); val rz = -sin(angleRad).toFloat()
        val white = floatArrayOf(1f, 1f, 1f); val black = floatArrayOf(0f, 0f, 0f)
        val redTongue = floatArrayOf(1f, .15f, .25f)
        val headY = .5f + sin(elapsedTime * 9f) * .04f

        // Eyes
        for (sd in floatArrayOf(-.22f, .22f)) {
            val eyeX = px[0] + fx * .4f + rx * sd
            val eyeZ = pz[0] + fz * .4f + rz * sd
            drawMesh(sphereMesh, eyeX, headY + .22f, eyeZ, .26f, .26f, .26f, 0f, white, 1f, .4f)
            drawMesh(sphereMesh, eyeX + fx * .08f, headY + .22f, eyeZ + fz * .08f, .12f, .12f, .12f, 0f, black)
        }

        // Animated 3D Sticking Tongue
        val tongueLen = .2f + max(0f, sin(elapsedTime * 14f) * .28f)
        val tongueX = px[0] + fx * (.5f + tongueLen * .5f)
        val tongueZ = pz[0] + fz * (.5f + tongueLen * .5f)
        drawMesh(cubeMesh, tongueX, headY, tongueZ, .08f, .04f, tongueLen, Math.toDegrees(angleRad).toFloat(), redTongue, 1f, .3f)

        // 👑 Golden Crown on Snake Head for High Level (Level >= 5)
        if (level >= 5 || score >= 100) {
            val crownGold = floatArrayOf(1f, .85f, .15f)
            drawMesh(cubeMesh, px[0], headY + .45f, pz[0], .35f, .12f, .35f, elapsedTime * 60f, crownGold, 1f, .8f)
        }
    }
}

/** Saari sounds code se banti hain (koi mp3/wav file nahi chahiye). */
object Sfx {
    @Volatile
    var muted = false

    private const val SR = 22050
    private val pool = Executors.newCachedThreadPool()

    private fun tone(f: Double, ms: Int, vol: Double = .3, slide: Double = 0.0, type: Int = 0): ShortArray {
        val n = SR * ms / 1000
        val out = ShortArray(n)
        var phase = 0.0
        for (i in 0 until n) {
            val p = i.toDouble() / n
            phase += 2 * Math.PI * (f + slide * p) / SR
            val sv = sin(phase)
            val s = if (type == 0) sv else if (sv > 0) 1.0 else -1.0
            val env = (1 - p).pow(1.5)
            out[i] = (s * env * vol * 32767).toInt().toShort()
        }
        return out
    }

    private fun mix(vararg parts: Pair<Int, ShortArray>): ShortArray {
        var len = 0
        for ((d, a) in parts) len = max(len, d * SR / 1000 + a.size)
        val out = IntArray(len)
        for ((d, a) in parts) {
            val o = d * SR / 1000
            for (i in a.indices) out[o + i] += a[i].toInt()
        }
        return ShortArray(len) { out[it].coerceIn(-32768, 32767).toShort() }
    }

    private val eatS by lazy { mix(0 to tone(520.0, 110, .25, 500.0, 1), 70 to tone(880.0, 130, .2)) }
    private val turnS by lazy { tone(220.0, 40, .12) }
    private val levelS by lazy {
        mix(
            0 to tone(523.0, 200, .2, 0.0, 1), 90 to tone(659.0, 200, .2, 0.0, 1),
            180 to tone(784.0, 200, .2, 0.0, 1), 270 to tone(1047.0, 260, .2, 0.0, 1)
        )
    }
    private val overS by lazy { mix(0 to tone(300.0, 600, .3, -250.0, 1), 150 to tone(150.0, 700, .25, -100.0, 1)) }
    private val powerS by lazy { mix(0 to tone(700.0, 100, .25, 600.0), 80 to tone(1000.0, 150, .2)) }
    private val clickS by lazy { tone(660.0, 60, .2) }

    private fun play(data: ShortArray) {
        if (muted) return
        pool.execute {
            try {
                val track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_GAME)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(SR)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(data.size * 2)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()
                track.write(data, 0, data.size)
                track.play()
                Thread.sleep(data.size * 1000L / SR + 100)
                track.release()
            } catch (_: Exception) {
            }
        }
    }

    fun eat() = play(eatS)
    fun turn() = play(turnS)
    fun level() = play(levelS)
    fun over() = play(overS)
    fun power() = play(powerS)
    fun click() = play(clickS)
}
