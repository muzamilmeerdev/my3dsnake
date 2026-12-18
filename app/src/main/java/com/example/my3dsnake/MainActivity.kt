package com.example.my3dsnake

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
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
import java.util.ArrayDeque
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.*
import kotlin.random.Random

// ===== Broadcast Receiver for Notifications =====
class NotificationReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        try {
            val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
            val channelId = "snake_3d_channel"

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val channel = android.app.NotificationChannel(
                    channelId,
                    "Nokia Snake Reminders",
                    android.app.NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "Nokia Snake Xenzia 1997 Game Reminders"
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
                Pair("🐍 Snake Xenzia 1997 Calls!", "Come back and play classic Nokia Snake Xenzia!"),
                Pair("🌟 High Score Challenge!", "Can you beat your retro Nokia record?"),
                Pair("🏆 Master Campaign & Mazes!", "5 Classic Nokia mazes waiting for you!")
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
    fun bonus() {
        try {
            vibrator?.let {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    it.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 30, 20, 40), -1))
                } else {
                    @Suppress("DEPRECATION")
                    it.vibrate(60)
                }
            }
        } catch (_: Exception) {}
    }

    @SuppressLint("MissingPermission")
    fun click() {
        try {
            vibrator?.let {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    it.vibrate(VibrationEffect.createOneShot(12, VibrationEffect.DEFAULT_AMPLITUDE))
                } else {
                    @Suppress("DEPRECATION")
                    it.vibrate(12)
                }
            }
        } catch (_: Exception) {}
    }

    @SuppressLint("MissingPermission")
    fun gameOver() {
        try {
            vibrator?.let {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    it.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 80, 50, 150), -1))
                } else {
                    @Suppress("DEPRECATION")
                    it.vibrate(longArrayOf(0, 80, 50, 150), -1)
                }
            }
        } catch (_: Exception) {}
    }
}

// ===== Authentic 8-Bit Nokia Beep Sound Synthesizer =====
object NokiaAudioSynth {
    @Volatile
    var muted = false

    private const val SAMPLE_RATE = 22050
    private val executor = Executors.newCachedThreadPool()

    private fun generateSquareWave(freq: Double, durationMs: Int, volume: Double = 0.3): ShortArray {
        val numSamples = SAMPLE_RATE * durationMs / 1000
        val buffer = ShortArray(numSamples)
        val periodSamples = SAMPLE_RATE / freq
        for (i in 0 until numSamples) {
            val p = (i % periodSamples) / periodSamples
            val sampleVal = if (p < 0.5) volume else -volume
            val envelope = (1.0 - i.toDouble() / numSamples).pow(0.5)
            buffer[i] = (sampleVal * envelope * 32767).toInt().coerceIn(-32768, 32767).toShort()
        }
        return buffer
    }

    private fun playBuffer(data: ShortArray) {
        if (muted) return
        executor.execute {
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
                            .setSampleRate(SAMPLE_RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(data.size * 2)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()

                track.write(data, 0, data.size)
                track.play()
                Thread.sleep(data.size * 1000L / SAMPLE_RATE + 30)
                track.release()
            } catch (_: Exception) {}
        }
    }

    fun turn() = playBuffer(generateSquareWave(1200.0, 15, 0.25))
    fun eat() {
        val s1 = generateSquareWave(700.0, 40, 0.3)
        val s2 = generateSquareWave(1300.0, 60, 0.35)
        val combined = ShortArray(s1.size + s2.size)
        System.arraycopy(s1, 0, combined, 0, s1.size)
        System.arraycopy(s2, 0, combined, s1.size, s2.size)
        playBuffer(combined)
    }
    fun eatBonus() {
        val s1 = generateSquareWave(1100.0, 50, 0.35)
        val s2 = generateSquareWave(1500.0, 50, 0.35)
        val s3 = generateSquareWave(1900.0, 70, 0.4)
        val combined = ShortArray(s1.size + s2.size + s3.size)
        System.arraycopy(s1, 0, combined, 0, s1.size)
        System.arraycopy(s2, 0, combined, s1.size, s2.size)
        System.arraycopy(s3, 0, combined, s1.size + s2.size, s3.size)
        playBuffer(combined)
    }
    fun stageClear() {
        val notes = doubleArrayOf(523.25, 659.25, 784.00, 1046.50)
        var totalLen = 0
        val parts = mutableListOf<ShortArray>()
        for (f in notes) {
            val buf = generateSquareWave(f, 80, 0.35)
            parts.add(buf)
            totalLen += buf.size
        }
        val combined = ShortArray(totalLen)
        var offset = 0
        for (buf in parts) {
            System.arraycopy(buf, 0, combined, offset, buf.size)
            offset += buf.size
        }
        playBuffer(combined)
    }
    fun click() = playBuffer(generateSquareWave(900.0, 10, 0.2))
    fun gameOver() {
        val s1 = generateSquareWave(600.0, 120, 0.35)
        val s2 = generateSquareWave(400.0, 140, 0.35)
        val s3 = generateSquareWave(250.0, 250, 0.4)
        val combined = ShortArray(s1.size + s2.size + s3.size)
        System.arraycopy(s1, 0, combined, 0, s1.size)
        System.arraycopy(s2, 0, combined, s1.size, s2.size)
        System.arraycopy(s3, 0, combined, s1.size + s2.size, s3.size)
        playBuffer(combined)
    }
}

// ===== Pixel Point Data Class =====
data class Point(val x: Int, val y: Int)

// ===== Nokia 1100 Retro LCD Screen View =====
@SuppressLint("ViewExplicitlyRequestedUnused")
class NokiaLcdView(context: Context) : View(context) {

    // Grid Dimensions (Nokia 84x48 resolution -> 20x12 grid)
    val gridWidth = 20
    val gridHeight = 12

    // Game States & Modes
    companion object {
        const val STATE_MENU = 0
        const val STATE_PLAYING = 1
        const val STATE_PAUSED = 2
        const val STATE_GAMEOVER = 3
        const val STATE_MODE_SELECT = 4
        const val STATE_MAZE_SELECT = 5
        const val STATE_LEVEL_SELECT = 6
        const val STATE_HIGHSCORE = 7
        const val STATE_STAGE_CLEAR = 8

        const val MODE_CLASSIC = 0 // Borderless edge wrap
        const val MODE_MODERN = 1  // Single maze layout
        const val MODE_CAMPAIGN = 2// 5 Mazes progression (12 food/stage)

        const val CAMPAIGN_STAGE_GOAL = 12
    }

    var currentState = STATE_MENU
    var currentMode = MODE_CLASSIC
    var currentMazeIndex = 0 // 0: Box, 1: Tunnel, 2: Mill, 3: Rails, 4: Apartment
    var currentLevel = 3 // 1 (Slowest) to 8 (Fastest)

    var menuIndex = 0
    var pauseMenuIndex = 0

    // Campaign Stage Tracking
    var campaignStage = 1 // Stage 1 to 5
    var stageFoodsEaten = 0

    // Snake State
    val snake = ArrayDeque<Point>()
    var dirX = 1
    var dirY = 0
    var nextDirX = 1
    var nextDirY = 0

    // Food & Bonus
    var food = Point(5, 5)
    var regularFoodsEatenTotal = 0

    var bonusItemActive = false
    var bonusItem = Point(-1, -1)
    var bonusTimer = 0 // Max 28 ticks
    val maxBonusTimer = 28

    var score = 0
    val mazeNames = arrayOf("1. Box", "2. Tunnel", "3. Mill", "4. Rails", "5. Apartment")
    val modeNames = arrayOf("Classic", "Modern", "Campaign")
    val mainMenuItems = arrayOf("New Game", "Game Mode", "Select Maze", "Speed Level", "High Scores", "Sound")
    val pauseMenuItems = arrayOf("Resume Game", "Restart", "Quit to Menu")

    // Maze Obstacle Walls
    val obstacles = mutableListOf<Point>()

    // Colors & Paints
    private val lcdBgColor = Color.parseColor("#A4B424") // Authentic Backlit Yellow-Green
    private val pixelColor = Color.parseColor("#1B2904") // Soft Dark Monochrome Pixel
    private val gridLineColor = Color.parseColor("#98A820") // Subtle LCD pixel grid overlay

    private val lcdBgPaint = Paint().apply { color = lcdBgColor; style = Paint.Style.FILL }
    private val pixelPaint = Paint().apply { color = pixelColor; style = Paint.Style.FILL; isAntiAlias = true }
    private val pixelStrokePaint = Paint().apply { color = pixelColor; style = Paint.Style.STROKE; strokeWidth = 3.5f }
    private val gridPaint = Paint().apply { color = gridLineColor; style = Paint.Style.STROKE; strokeWidth = 1f }

    private val textPaint = Paint().apply {
        color = pixelColor
        typeface = Typeface.MONOSPACE
        isAntiAlias = true
        isFakeBoldText = true
    }
    private val highlightTextPaint = Paint().apply {
        color = lcdBgColor
        typeface = Typeface.MONOSPACE
        isAntiAlias = true
        isFakeBoldText = true
    }

    private val tempRect = RectF()

    private val handler = Handler(Looper.getMainLooper())
    private var gameLoopRunnable: Runnable? = null
    var onScoreSavedListener: ((Int, Int) -> Unit)? = null

    init {
        resetGame()
    }

    fun startNewGame() {
        score = 0
        regularFoodsEatenTotal = 0
        if (currentMode == MODE_CAMPAIGN) {
            campaignStage = 1
            currentMazeIndex = 0 // Stage 1 starts at Maze 1 (Box)
        }
        resetGame()
        currentState = STATE_PLAYING
        startGameLoop()
    }

    fun resetGame() {
        snake.clear()
        // Center initial position
        snake.addFirst(Point(6, 6))
        snake.addFirst(Point(7, 6))
        snake.addFirst(Point(8, 6))
        snake.addFirst(Point(9, 6))
        dirX = 1; dirY = 0
        nextDirX = 1; nextDirY = 0
        stageFoodsEaten = 0
        bonusItemActive = false
        setupObstacles()
        spawnFood()
    }

    // ===== ALL 5 MAZES (EXACT SPECIFICATIONS) =====
    private fun setupObstacles() {
        obstacles.clear()

        // Classic mode has NO walls
        if (currentMode == MODE_CLASSIC) return

        val mazeToBuild = if (currentMode == MODE_CAMPAIGN) (campaignStage - 1) else currentMazeIndex

        when (mazeToBuild) {
            0 -> { // MAZE 1 - BOX: Solid perimeter wall
                for (x in 0 until gridWidth) {
                    obstacles.add(Point(x, 0))
                    obstacles.add(Point(x, gridHeight - 1))
                }
                for (y in 0 until gridHeight) {
                    obstacles.add(Point(0, y))
                    obstacles.add(Point(gridWidth - 1, y))
                }
            }
            1 -> { // MAZE 2 - TUNNEL: Corner walls with center wrap gaps + 2 horizontal parallel bars
                // Top border with middle gap (X=8..11)
                for (x in 0..7) obstacles.add(Point(x, 0))
                for (x in 12 until gridWidth) obstacles.add(Point(x, 0))
                // Bottom border with middle gap (X=8..11)
                for (x in 0..7) obstacles.add(Point(x, gridHeight - 1))
                for (x in 12 until gridWidth) obstacles.add(Point(x, gridHeight - 1))
                // Left border with middle gap (Y=4..7)
                for (y in 0..3) obstacles.add(Point(0, y))
                for (y in 8 until gridHeight) obstacles.add(Point(0, y))
                // Right border with middle gap (Y=4..7)
                for (y in 0..3) obstacles.add(Point(gridWidth - 1, y))
                for (y in 8 until gridHeight) obstacles.add(Point(gridWidth - 1, y))

                // Two inner parallel horizontal bars
                for (x in 6..13) {
                    obstacles.add(Point(x, 3))
                    obstacles.add(Point(x, 8))
                }
            }
            2 -> { // MAZE 3 - MILL: Asymmetric rotating L-shaped walls with open edge wrapping
                // Top-Left L
                for (y in 2..5) obstacles.add(Point(5, y))
                for (x in 5..8) obstacles.add(Point(x, 5))

                // Top-Right L
                for (y in 2..5) obstacles.add(Point(14, y))
                for (x in 11..14) obstacles.add(Point(x, 2))

                // Bottom-Left L
                for (y in 6..9) obstacles.add(Point(5, y))
                for (x in 5..8) obstacles.add(Point(x, 9))

                // Bottom-Right L
                for (y in 6..9) obstacles.add(Point(14, y))
                for (x in 11..14) obstacles.add(Point(x, 6))
            }
            3 -> { // MAZE 4 - RAILS: Horizontal wall tracks across upper and lower sections with side wrap exits
                for (x in 3..16) {
                    obstacles.add(Point(x, 3))
                    obstacles.add(Point(x, 8))
                }
            }
            4 -> { // MAZE 5 - APARTMENT: Multi-room 4-chamber layout with doorways
                // Vertical divider at X=10 with doorways at Y=2, Y=9
                for (y in 0 until gridHeight) {
                    if (y != 2 && y != 9) obstacles.add(Point(10, y))
                }
                // Horizontal divider at Y=6 with doorways at X=4, X=15
                for (x in 0 until gridWidth) {
                    if (x != 4 && x != 15) obstacles.add(Point(x, 6))
                }
            }
        }
    }

    private fun spawnFood() {
        var p: Point
        do {
            p = Point(Random.nextInt(gridWidth), Random.nextInt(gridHeight))
        } while (snake.contains(p) || obstacles.contains(p) || (bonusItemActive && p == bonusItem))
        food = p
    }

    private fun spawnBonusItem() {
        var p: Point
        do {
            p = Point(Random.nextInt(gridWidth), Random.nextInt(gridHeight))
        } while (snake.contains(p) || obstacles.contains(p) || p == food)
        bonusItem = p
        bonusItemActive = true
        bonusTimer = maxBonusTimer
    }

    fun startGameLoop() {
        stopGameLoop()
        val delayMs = max(55, 300 - (currentLevel * 28))
        gameLoopRunnable = object : Runnable {
            override fun run() {
                if (currentState == STATE_PLAYING) {
                    updateGame()
                    invalidate()
                    handler.postDelayed(this, delayMs.toLong())
                }
            }
        }
        handler.post(gameLoopRunnable!!)
    }

    fun stopGameLoop() {
        gameLoopRunnable?.let { handler.removeCallbacks(it) }
        gameLoopRunnable = null
    }

    private fun updateGame() {
        dirX = nextDirX
        dirY = nextDirY

        val head = snake.first
        var newX = head.x + dirX
        var newY = head.y + dirY

        val activeMaze = if (currentMode == MODE_CAMPAIGN) (campaignStage - 1) else currentMazeIndex
        val isClassic = (currentMode == MODE_CLASSIC)

        // Wrap around logic for borderless edges
        if (isClassic || activeMaze == 2 || activeMaze == 3 || activeMaze == 1 || activeMaze == 4) {
            if (newX < 0) newX = gridWidth - 1
            if (newX >= gridWidth) newX = 0
            if (newY < 0) newY = gridHeight - 1
            if (newY >= gridHeight) newY = 0
        }

        val newHead = Point(newX, newY)

        // Collision Check: Maze Walls or Snake Self-Body
        if (newX < 0 || newX >= gridWidth || newY < 0 || newY >= gridHeight ||
            obstacles.contains(newHead) || snake.contains(newHead)) {
            currentState = STATE_GAMEOVER
            NokiaAudioSynth.gameOver()
            Haptics.gameOver()
            stopGameLoop()
            onScoreSavedListener?.invoke(score, currentMode)
            return
        }

        snake.addFirst(newHead)

        // Timed Bonus Item Tick
        if (bonusItemActive) {
            bonusTimer--
            if (bonusTimer <= 0) {
                bonusItemActive = false
            }
        }

        // Check Food Eaten
        if (newHead == food) {
            score += (currentLevel * 10)
            stageFoodsEaten++
            regularFoodsEatenTotal++
            NokiaAudioSynth.eat()
            Haptics.eat()

            // Check Timed Bonus Spawn (every 5 food items)
            if (regularFoodsEatenTotal % 5 == 0 && !bonusItemActive) {
                spawnBonusItem()
            }

            // Check Campaign Stage Advancement (12 foods goal)
            if (currentMode == MODE_CAMPAIGN && stageFoodsEaten >= CAMPAIGN_STAGE_GOAL) {
                if (campaignStage < 5) {
                    campaignStage++
                    currentState = STATE_STAGE_CLEAR
                    NokiaAudioSynth.stageClear()
                    stopGameLoop()
                    handler.postDelayed({
                        resetGame()
                        currentState = STATE_PLAYING
                        startGameLoop()
                    }, 1600)
                } else {
                    // Campaign Victory!
                    score += 500
                    currentState = STATE_GAMEOVER
                    NokiaAudioSynth.stageClear()
                    stopGameLoop()
                    onScoreSavedListener?.invoke(score, currentMode)
                }
                return
            }

            spawnFood()
        } else if (bonusItemActive && newHead == bonusItem) {
            // Bonus Item Eaten!
            score += (bonusTimer * currentLevel * 5)
            bonusItemActive = false
            NokiaAudioSynth.eatBonus()
            Haptics.bonus()
        } else {
            snake.removeLast()
        }
    }

    fun handleInput(cmd: String) {
        NokiaAudioSynth.click()
        Haptics.click()

        when (currentState) {
            STATE_MENU -> {
                when (cmd) {
                    "UP" -> menuIndex = (menuIndex - 1 + mainMenuItems.size) % mainMenuItems.size
                    "DOWN" -> menuIndex = (menuIndex + 1) % mainMenuItems.size
                    "SELECT", "OK", "PLAY" -> {
                        when (menuIndex) {
                            0 -> startNewGame()
                            1 -> currentState = STATE_MODE_SELECT
                            2 -> currentState = STATE_MAZE_SELECT
                            3 -> currentState = STATE_LEVEL_SELECT
                            4 -> currentState = STATE_HIGHSCORE
                            5 -> {
                                NokiaAudioSynth.muted = !NokiaAudioSynth.muted
                                Toast.makeText(context, if (NokiaAudioSynth.muted) "Sound Muted" else "Sound Unmuted", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                }
            }
            STATE_MODE_SELECT -> {
                when (cmd) {
                    "UP" -> currentMode = (currentMode - 1 + modeNames.size) % modeNames.size
                    "DOWN" -> currentMode = (currentMode + 1) % modeNames.size
                    "SELECT", "OK", "RIGHT" -> currentState = STATE_MENU
                }
            }
            STATE_MAZE_SELECT -> {
                when (cmd) {
                    "UP" -> currentMazeIndex = (currentMazeIndex - 1 + mazeNames.size) % mazeNames.size
                    "DOWN" -> currentMazeIndex = (currentMazeIndex + 1) % mazeNames.size
                    "SELECT", "OK", "RIGHT" -> currentState = STATE_MENU
                }
            }
            STATE_LEVEL_SELECT -> {
                when (cmd) {
                    "UP" -> currentLevel = if (currentLevel > 1) currentLevel - 1 else 8
                    "DOWN" -> currentLevel = if (currentLevel < 8) currentLevel + 1 else 1
                    "SELECT", "OK", "RIGHT" -> currentState = STATE_MENU
                }
            }
            STATE_HIGHSCORE -> {
                if (cmd == "SELECT" || cmd == "OK" || cmd == "RIGHT") {
                    currentState = STATE_MENU
                }
            }
            STATE_PLAYING -> {
                when (cmd) {
                    "UP" -> if (dirY != 1) { nextDirX = 0; nextDirY = -1; NokiaAudioSynth.turn() }
                    "DOWN" -> if (dirY != -1) { nextDirX = 0; nextDirY = 1; NokiaAudioSynth.turn() }
                    "LEFT" -> if (dirX != 1) { nextDirX = -1; nextDirY = 0; NokiaAudioSynth.turn() }
                    "RIGHT" -> if (dirX != -1) { nextDirX = 1; nextDirY = 0; NokiaAudioSynth.turn() }
                    "SELECT", "OK", "PAUSE" -> {
                        currentState = STATE_PAUSED
                        pauseMenuIndex = 0
                        stopGameLoop()
                    }
                }
            }
            STATE_PAUSED -> {
                when (cmd) {
                    "UP" -> pauseMenuIndex = (pauseMenuIndex - 1 + pauseMenuItems.size) % pauseMenuItems.size
                    "DOWN" -> pauseMenuIndex = (pauseMenuIndex + 1) % pauseMenuItems.size
                    "SELECT", "OK" -> {
                        when (pauseMenuIndex) {
                            0 -> { // Resume
                                currentState = STATE_PLAYING
                                startGameLoop()
                            }
                            1 -> startNewGame() // Restart
                            2 -> currentState = STATE_MENU // Quit
                        }
                    }
                }
            }
            STATE_GAMEOVER -> {
                if (cmd == "SELECT" || cmd == "OK" || cmd == "UP" || cmd == "DOWN") {
                    startNewGame()
                } else if (cmd == "RIGHT") {
                    currentState = STATE_MENU
                }
            }
            STATE_STAGE_CLEAR -> {}
        }
        invalidate()
    }

    @SuppressLint("DrawAllocation")
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val w = width.toFloat()
        val h = height.toFloat()

        // 1. Backlit Yellow-Green Nokia LCD Screen Background
        canvas.drawRect(0f, 0f, w, h, lcdBgPaint)

        // Subtle LCD Pixel Grid Overlay Lines
        val marginX = w * 0.04f
        val marginY = h * 0.04f
        val gameAreaWidth = w - marginX * 2
        val gameAreaHeight = h - marginY * 2.2f

        val cellW = gameAreaWidth / gridWidth
        val cellH = gameAreaHeight / gridHeight

        // Render pixel grid lines lightly
        for (x in 0..gridWidth) {
            val gx = marginX + x * cellW
            canvas.drawLine(gx, marginY, gx, marginY + gameAreaHeight, gridPaint)
        }
        for (y in 0..gridHeight) {
            val gy = marginY + y * cellH
            canvas.drawLine(marginX, gy, marginX + gameAreaWidth, gy, gridPaint)
        }

        when (currentState) {
            STATE_MENU -> {
                textPaint.textSize = h * 0.12f
                val soundStatus = if (NokiaAudioSynth.muted) "OFF" else "ON"
                canvas.drawText("Snake Xenzia L$currentLevel", marginX, marginY + h * 0.12f, textPaint)

                textPaint.textSize = h * 0.09f
                val startY = marginY + h * 0.28f
                val lineH = h * 0.115f

                for (i in mainMenuItems.indices) {
                    val y = startY + i * lineH
                    val label = when (i) {
                        1 -> "Mode: ${modeNames[currentMode]}"
                        2 -> "Maze: ${mazeNames[currentMazeIndex]}"
                        3 -> "Speed: Level $currentLevel"
                        5 -> "Sound: $soundStatus"
                        else -> mainMenuItems[i]
                    }
                    if (i == menuIndex) {
                        tempRect.set(marginX, y - lineH * 0.72f, marginX + gameAreaWidth, y + lineH * 0.28f)
                        canvas.drawRoundRect(tempRect, cellW * 0.3f, cellH * 0.3f, pixelPaint)
                        highlightTextPaint.textSize = h * 0.09f
                        canvas.drawText(label, marginX + w * 0.03f, y, highlightTextPaint)
                    } else {
                        canvas.drawText(label, marginX + w * 0.03f, y, textPaint)
                    }
                }

                // Softkeys
                textPaint.textSize = h * 0.095f
                canvas.drawText("Select", marginX, h - marginY * 0.4f, textPaint)
            }
            STATE_MODE_SELECT -> {
                textPaint.textSize = h * 0.12f
                canvas.drawText("Select Mode:", marginX, marginY + h * 0.18f, textPaint)

                val startY = marginY + h * 0.38f
                val lineH = h * 0.14f
                for (i in modeNames.indices) {
                    val y = startY + i * lineH
                    if (i == currentMode) {
                        tempRect.set(marginX, y - lineH * 0.75f, marginX + gameAreaWidth, y + lineH * 0.25f)
                        canvas.drawRoundRect(tempRect, cellW * 0.3f, cellH * 0.3f, pixelPaint)
                        highlightTextPaint.textSize = h * 0.11f
                        canvas.drawText(modeNames[i], marginX + w * 0.03f, y, highlightTextPaint)
                    } else {
                        canvas.drawText(modeNames[i], marginX + w * 0.03f, y, textPaint)
                    }
                }
                textPaint.textSize = h * 0.095f
                canvas.drawText("Select", marginX, h - marginY * 0.4f, textPaint)
            }
            STATE_MAZE_SELECT -> {
                textPaint.textSize = h * 0.12f
                canvas.drawText("Select Maze:", marginX, marginY + h * 0.15f, textPaint)

                val startY = marginY + h * 0.3f
                val lineH = h * 0.12f
                for (i in mazeNames.indices) {
                    val y = startY + i * lineH
                    if (i == currentMazeIndex) {
                        tempRect.set(marginX, y - lineH * 0.75f, marginX + gameAreaWidth, y + lineH * 0.25f)
                        canvas.drawRoundRect(tempRect, cellW * 0.3f, cellH * 0.3f, pixelPaint)
                        highlightTextPaint.textSize = h * 0.1f
                        canvas.drawText(mazeNames[i], marginX + w * 0.03f, y, highlightTextPaint)
                    } else {
                        canvas.drawText(mazeNames[i], marginX + w * 0.03f, y, textPaint)
                    }
                }
                textPaint.textSize = h * 0.095f
                canvas.drawText("Select", marginX, h - marginY * 0.4f, textPaint)
            }
            STATE_LEVEL_SELECT -> {
                textPaint.textSize = h * 0.12f
                canvas.drawText("Select Speed:", marginX, marginY + h * 0.2f, textPaint)
                textPaint.textSize = h * 0.22f
                canvas.drawText("Level $currentLevel", marginX + w * 0.18f, marginY + h * 0.55f, textPaint)

                textPaint.textSize = h * 0.095f
                canvas.drawText("Select", marginX, h - marginY * 0.4f, textPaint)
            }
            STATE_HIGHSCORE -> {
                textPaint.textSize = h * 0.13f
                canvas.drawText("Top Scores", marginX, marginY + h * 0.2f, textPaint)

                val prefs = context.getSharedPreferences("nokia_snake", Context.MODE_PRIVATE)
                val cBest = prefs.getInt("best_0", 0)
                val mBest = prefs.getInt("best_1", 0)
                val cmpBest = prefs.getInt("best_2", 0)

                textPaint.textSize = h * 0.095f
                canvas.drawText("Classic:  $cBest Pts", marginX, marginY + h * 0.42f, textPaint)
                canvas.drawText("Modern:   $mBest Pts", marginX, marginY + h * 0.58f, textPaint)
                canvas.drawText("Campaign: $cmpBest Pts", marginX, marginY + h * 0.74f, textPaint)

                canvas.drawText("Back", marginX, h - marginY * 0.4f, textPaint)
            }
            STATE_PLAYING, STATE_PAUSED, STATE_GAMEOVER, STATE_STAGE_CLEAR -> {
                // Outer Border Frame
                tempRect.set(marginX, marginY, marginX + gameAreaWidth, marginY + gameAreaHeight)
                canvas.drawRoundRect(tempRect, cellW * 0.4f, cellH * 0.4f, pixelStrokePaint)

                // Render Maze Obstacle Walls (Soft rounded dot-matrix bricks)
                for (ob in obstacles) {
                    val left = marginX + ob.x * cellW + cellW * 0.04f
                    val top = marginY + ob.y * cellH + cellH * 0.04f
                    val right = left + cellW * 0.92f
                    val bottom = top + cellH * 0.92f
                    tempRect.set(left, top, right, bottom)
                    canvas.drawRoundRect(tempRect, cellW * 0.25f, cellH * 0.25f, pixelPaint)
                }

                // ===== SOFT ORGANIC WAVY SNAKE BODY RENDERING =====
                val snakeList = snake.toList()
                for (i in 0 until snakeList.size) {
                    val current = snakeList[i]
                    val left = marginX + current.x * cellW + cellW * 0.05f
                    val top = marginY + current.y * cellH + cellH * 0.05f
                    val right = left + cellW * 0.9f
                    val bottom = top + cellH * 0.9f

                    if (i == 0) {
                        // Soft Snake Head
                        tempRect.set(left, top, right, bottom)
                        canvas.drawRoundRect(tempRect, cellW * 0.48f, cellH * 0.48f, pixelPaint)
                        // Soft Head Eye Detail
                        canvas.drawCircle((left + right) / 2, (top + bottom) / 2, cellW * 0.18f, lcdBgPaint)
                    } else {
                        // Soft Snake Body Segment
                        tempRect.set(left, top, right, bottom)
                        canvas.drawRoundRect(tempRect, cellW * 0.42f, cellH * 0.42f, pixelPaint)

                        // Draw smooth organic connection ribbon to previous segment
                        val prev = snakeList[i - 1]
                        val midX1 = marginX + (current.x + prev.x) * 0.5f * cellW + cellW * 0.05f
                        val midY1 = marginY + (current.y + prev.y) * 0.5f * cellH + cellH * 0.05f
                        tempRect.set(
                            min(left, midX1), min(top, midY1),
                            max(right, midX1 + cellW * 0.9f), max(bottom, midY1 + cellH * 0.9f)
                        )
                        canvas.drawRoundRect(tempRect, cellW * 0.38f, cellH * 0.38f, pixelPaint)
                    }
                }

                // Render Regular Food (Soft Apple Dot)
                val foodL = marginX + food.x * cellW + cellW * 0.12f
                val foodT = marginY + food.y * cellH + cellH * 0.12f
                val foodR = foodL + cellW * 0.76f
                val foodB = foodT + cellH * 0.76f
                tempRect.set(foodL, foodT, foodR, foodB)
                canvas.drawRoundRect(tempRect, cellW * 0.38f, cellH * 0.38f, pixelPaint)

                // Render Timed Bonus Item (Soft Diamond / Frog Sprite)
                if (bonusItemActive) {
                    val bL = marginX + bonusItem.x * cellW + cellW * 0.08f
                    val bT = marginY + bonusItem.y * cellH + cellH * 0.08f
                    val bR = bL + cellW * 0.84f
                    val bB = bT + cellH * 0.84f
                    tempRect.set(bL, bT, bR, bB)
                    canvas.drawRoundRect(tempRect, cellW * 0.5f, cellH * 0.5f, pixelPaint)
                }

                // ===== TOP HUD BAR =====
                // Padded Score (e.g., 0000)
                val scoreStr = String.format(Locale.US, "%04d", score)
                textPaint.textSize = h * 0.13f
                canvas.drawText(scoreStr, marginX, h - marginY * 0.3f, textPaint)

                // Campaign Mode Progress Bar
                if (currentMode == MODE_CAMPAIGN) {
                    val barW = gameAreaWidth * 0.35f
                    val barL = w - marginX - barW
                    val barT = h - marginY * 0.85f
                    val barH = h * 0.08f

                    tempRect.set(barL, barT, barL + barW, barT + barH)
                    canvas.drawRoundRect(tempRect, 4f, 4f, pixelStrokePaint)
                    val progressRatio = stageFoodsEaten.toFloat() / CAMPAIGN_STAGE_GOAL
                    tempRect.set(barL, barT, barL + barW * progressRatio, barT + barH)
                    canvas.drawRoundRect(tempRect, 4f, 4f, pixelPaint)

                    textPaint.textSize = h * 0.085f
                    canvas.drawText("S$campaignStage: $stageFoodsEaten/$CAMPAIGN_STAGE_GOAL", barL - w * 0.26f, h - marginY * 0.3f, textPaint)
                }

                // Timed Bonus Item Countdown Bar (Matching Screenshot 2 [===---])
                if (bonusItemActive) {
                    val bBarW = gameAreaWidth * 0.28f
                    val bBarL = marginX + gameAreaWidth * 0.36f
                    val bBarT = h - marginY * 0.85f
                    val bBarH = h * 0.08f

                    tempRect.set(bBarL, bBarT, bBarL + bBarW, bBarT + bBarH)
                    canvas.drawRoundRect(tempRect, 4f, 4f, pixelStrokePaint)
                    val bonusRatio = bonusTimer.toFloat() / maxBonusTimer
                    tempRect.set(bBarL, bBarT, bBarL + bBarW * bonusRatio, bBarT + bBarH)
                    canvas.drawRoundRect(tempRect, 4f, 4f, pixelPaint)

                    textPaint.textSize = h * 0.1f
                    canvas.drawText("★", bBarL - w * 0.05f, h - marginY * 0.3f, textPaint)
                }

                // Stage Clear Overlay
                if (currentState == STATE_STAGE_CLEAR) {
                    val boxW = gameAreaWidth * 0.85f
                    val boxH = gameAreaHeight * 0.55f
                    val boxL = marginX + (gameAreaWidth - boxW) / 2
                    val boxT = marginY + (gameAreaHeight - boxH) / 2
                    tempRect.set(boxL, boxT, boxL + boxW, boxT + boxH)
                    canvas.drawRoundRect(tempRect, 16f, 16f, lcdBgPaint)
                    canvas.drawRoundRect(tempRect, 16f, 16f, pixelStrokePaint)

                    textPaint.textSize = h * 0.12f
                    canvas.drawText("STAGE $campaignStage CLEAR!", boxL + boxW * 0.08f, boxT + boxH * 0.55f, textPaint)
                }

                // Pause Menu Overlay
                if (currentState == STATE_PAUSED) {
                    val boxW = gameAreaWidth * 0.85f
                    val boxH = gameAreaHeight * 0.7f
                    val boxL = marginX + (gameAreaWidth - boxW) / 2
                    val boxT = marginY + (gameAreaHeight - boxH) / 2
                    tempRect.set(boxL, boxT, boxL + boxW, boxT + boxH)
                    canvas.drawRoundRect(tempRect, 16f, 16f, lcdBgPaint)
                    canvas.drawRoundRect(tempRect, 16f, 16f, pixelStrokePaint)

                    textPaint.textSize = h * 0.11f
                    canvas.drawText("— PAUSED —", boxL + boxW * 0.2f, boxT + boxH * 0.22f, textPaint)

                    val startY = boxT + boxH * 0.42f
                    val lineH = boxH * 0.22f
                    for (i in pauseMenuItems.indices) {
                        val y = startY + i * lineH
                        if (i == pauseMenuIndex) {
                            tempRect.set(boxL + boxW * 0.05f, y - lineH * 0.7f, boxL + boxW * 0.95f, y + lineH * 0.25f)
                            canvas.drawRoundRect(tempRect, 8f, 8f, pixelPaint)
                            highlightTextPaint.textSize = h * 0.095f
                            canvas.drawText(pauseMenuItems[i], boxL + boxW * 0.1f, y, highlightTextPaint)
                        } else {
                            textPaint.textSize = h * 0.095f
                            canvas.drawText(pauseMenuItems[i], boxL + boxW * 0.1f, y, textPaint)
                        }
                    }
                }

                // Game Over Overlay
                if (currentState == STATE_GAMEOVER) {
                    val boxW = gameAreaWidth * 0.85f
                    val boxH = gameAreaHeight * 0.65f
                    val boxL = marginX + (gameAreaWidth - boxW) / 2
                    val boxT = marginY + (gameAreaHeight - boxH) / 2
                    tempRect.set(boxL, boxT, boxL + boxW, boxT + boxH)
                    canvas.drawRoundRect(tempRect, 16f, 16f, lcdBgPaint)
                    canvas.drawRoundRect(tempRect, 16f, 16f, pixelStrokePaint)

                    textPaint.textSize = h * 0.12f
                    canvas.drawText("Game Over!", boxL + boxW * 0.15f, boxT + boxH * 0.38f, textPaint)
                    textPaint.textSize = h * 0.095f
                    canvas.drawText("Score: $score", boxL + boxW * 0.2f, boxT + boxH * 0.7f, textPaint)

                    textPaint.textSize = h * 0.09f
                    canvas.drawText("Restart", marginX, h - marginY * 0.3f, textPaint)
                    canvas.drawText("Menu", w - marginX - textPaint.measureText("Menu"), h - marginY * 0.3f, textPaint)
                }
            }
        }
    }
}

// ===== Main Activity =====
class MainActivity : AppCompatActivity() {

    private lateinit var lcdView: NokiaLcdView
    private var touchStartX = 0f
    private var touchStartY = 0f
    private val minSwipeDist = 30f

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun sendImmediateWelcomeNotification() {
        try {
            val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
            val channelId = "snake_3d_channel"

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val channel = android.app.NotificationChannel(
                    channelId,
                    "Nokia Snake Reminders",
                    android.app.NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "Nokia Snake Xenzia 1997 Game Reminders"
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
                .setContentTitle("🐍 Snake Xenzia 1997 Replica!")
                .setContentText("Authentic Nokia childhood game ready to play!")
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
        } catch (_: Exception) {}
    }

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

    private fun openUrl(url: String) {
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            startActivity(intent)
        } catch (_: Exception) {}
    }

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
                        val latestCode = json.optInt("latestVersionCode", 8)
                        val apkUrl = json.optString("apkUrl", "https://raw.githubusercontent.com/muzamilmeerdev/my3dsnake/main/3DSnake.apk")
                        val notes = json.optString("releaseNotes", "🐍 Nokia Snake Xenzia 1997 Remake Available!")

                        @Suppress("DEPRECATION")
                        val currentCode = packageManager.getPackageInfo(packageName, 0).versionCode
                        if (latestCode > currentCode) {
                            runOnUiThread {
                                showUpdateDialog(apkUrl, notes)
                            }
                            break
                        }
                    }
                } catch (_: Exception) {}
            }
        }
    }

    private fun showUpdateDialog(apkUrl: String, notes: String) {
        try {
            val dialogContainer = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#15181C"))
                    cornerRadius = dp(24).toFloat()
                    setStroke(dp(2), Color.parseColor("#9EAD26"))
                }
                setPadding(dp(24), dp(24), dp(24), dp(20))

                val icon = TextView(context).apply {
                    text = "🐍✨"
                    textSize = 42f
                    gravity = Gravity.CENTER
                }
                val title = TextView(context).apply {
                    text = "NEW UPDATE AVAILABLE!"
                    textSize = 18f
                    setTextColor(Color.parseColor("#9EAD26"))
                    setTypeface(typeface, Typeface.BOLD)
                    gravity = Gravity.CENTER
                }
                val msg = TextView(context).apply {
                    text = notes
                    textSize = 13f
                    setTextColor(Color.WHITE)
                    gravity = Gravity.CENTER
                    setPadding(0, dp(10), 0, dp(20))
                }

                val btnUpdate = Button(context).apply {
                    text = "▶  UPDATE NOW"
                    isAllCaps = false
                    textSize = 15f
                    setTextColor(Color.parseColor("#121418"))
                    setTypeface(typeface, Typeface.BOLD)
                    background = GradientDrawable().apply {
                        setColor(Color.parseColor("#9EAD26"))
                        cornerRadius = dp(20).toFloat()
                    }
                    setPadding(dp(24), dp(10), dp(24), dp(10))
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
                setBackgroundColor(0xDD000000.toInt())
                addView(dialogContainer, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER).apply {
                    leftMargin = dp(24); rightMargin = dp(24)
                })
            }
            val root = findViewById<ViewGroup>(android.R.id.content)
            root.addView(updateOverlay, FrameLayout.LayoutParams(-1, -1))
        } catch (_: Exception) {}
    }

    // ===== Keyboard Control Interceptor (WASD / Arrow Keys / Numpad / ESC) =====
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (::lcdView.isInitialized) {
            when (keyCode) {
                KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_W, KeyEvent.KEYCODE_NUMPAD_8 -> {
                    lcdView.handleInput("UP")
                    return true
                }
                KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_S, KeyEvent.KEYCODE_NUMPAD_2 -> {
                    lcdView.handleInput("DOWN")
                    return true
                }
                KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_A, KeyEvent.KEYCODE_NUMPAD_4 -> {
                    lcdView.handleInput("LEFT")
                    return true
                }
                KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_D, KeyEvent.KEYCODE_NUMPAD_6 -> {
                    lcdView.handleInput("RIGHT")
                    return true
                }
                KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_NUMPAD_5, KeyEvent.KEYCODE_SPACE -> {
                    lcdView.handleInput("SELECT")
                    return true
                }
                KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_P -> {
                    if (lcdView.currentState == NokiaLcdView.STATE_PLAYING) {
                        lcdView.handleInput("PAUSE")
                        return true
                    }
                }
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    @SuppressLint("ClickableViewAccessibility", "SetTextImeOptions")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        Haptics.init(this)
        schedule30MinNotification()
        checkForInAppUpdates()
        checkDirectApkUpdate()

        // Full Screen Immersion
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

        // Main Outer Container (Royal Blue Outer Handset Handles)
        val rootLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#0E1218"))
            setPadding(dp(12), dp(16), dp(12), dp(16))
        }

        // Nokia 1100 Authentic Handset Body (Blue Outer Wings + Silver Center Plate)
        val phoneBody = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#E1E4E8")) // Silver Inner Keypad Plate
                cornerRadius = dp(38).toFloat()
                setStroke(dp(6), Color.parseColor("#1C4478")) // Royal Blue Outer Contour
            }
            setPadding(dp(18), dp(20), dp(18), dp(20))
        }

        // Header Section (Branding & Utility Badges)
        val headerLayout = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(12)
            }
        }

        val tvBrand = TextView(this).apply {
            text = "SNAKE XENZIA"
            textSize = 23f
            setTextColor(Color.parseColor("#12161C"))
            setTypeface(Typeface.DEFAULT_BOLD)
            gravity = Gravity.CENTER
        }
        headerLayout.addView(tvBrand, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))

        // No Ads Badge
        val btnNoAds = TextView(this).apply {
            text = "🚫 Ads"
            textSize = 10f
            setTextColor(Color.WHITE)
            setTypeface(Typeface.DEFAULT_BOLD)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#D32F2F"))
                cornerRadius = dp(10).toFloat()
            }
            setPadding(dp(6), dp(3), dp(6), dp(3))
            setOnClickListener {
                NokiaAudioSynth.click()
                Toast.makeText(this@MainActivity, "Ad-Free Retro 1997 Experience Enabled!", Toast.LENGTH_SHORT).show()
            }
        }
        headerLayout.addView(btnNoAds, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.END or Gravity.CENTER_VERTICAL))

        // Side Control Icons Row (Red Speaker & Green Stats - Matching Screenshots)
        val iconsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(8)
            }
        }

        val btnAudioToggle = TextView(this).apply {
            text = "🔊"
            textSize = 20f
            setOnClickListener {
                NokiaAudioSynth.muted = !NokiaAudioSynth.muted
                text = if (NokiaAudioSynth.muted) "🔇" else "🔊"
                Haptics.click()
            }
        }

        val btnStatsToggle = TextView(this).apply {
            text = "📊"
            textSize = 20f
            setOnClickListener {
                NokiaAudioSynth.click()
                Haptics.click()
                lcdView.handleInput("SELECT")
            }
        }

        iconsRow.addView(btnAudioToggle, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { gravity = Gravity.START })
        iconsRow.addView(btnStatsToggle, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { gravity = Gravity.END })

        // Nokia LCD Screen Container
        val lcdContainer = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(310), dp(220)).apply {
                bottomMargin = dp(16)
            }
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#1B230C")) // Bezel Border
                cornerRadius = dp(18).toFloat()
                setStroke(dp(4), Color.parseColor("#444F35"))
            }
            setPadding(dp(10), dp(10), dp(10), dp(10))
        }

        lcdView = NokiaLcdView(this).apply {
            onScoreSavedListener = { score, mode ->
                val prefs = getSharedPreferences("nokia_snake", MODE_PRIVATE)
                val currentBest = prefs.getInt("best_$mode", 0)
                if (score > currentBest) {
                    prefs.edit().putInt("best_$mode", score).apply()
                }
            }
        }
        lcdContainer.addView(lcdView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        // LCD Touch/Swipe listener
        lcdView.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    touchStartX = event.x
                    touchStartY = event.y
                }
                MotionEvent.ACTION_UP -> {
                    val dx = event.x - touchStartX
                    val dy = event.y - touchStartY
                    if (abs(dx) > minSwipeDist || abs(dy) > minSwipeDist) {
                        if (abs(dx) > abs(dy)) {
                            if (dx > 0) lcdView.handleInput("RIGHT") else lcdView.handleInput("LEFT")
                        } else {
                            if (dy > 0) lcdView.handleInput("DOWN") else lcdView.handleInput("UP")
                        }
                    } else {
                        // Tap = Select / Play
                        lcdView.handleInput("SELECT")
                    }
                }
            }
            true
        }

        // Nokia Softkeys Row with Blue Indicator Bars (Matching Screenshots)
        val softkeysRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(12)
            }
        }

        fun createSoftKey(label: String, onClick: () -> Unit) = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER

            val blueBar = View(context).apply {
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#0066CC")) // Blue Softkey Accent Bar
                    cornerRadius = dp(4).toFloat()
                }
            }
            addView(blueBar, LinearLayout.LayoutParams(dp(44), dp(4)).apply { bottomMargin = dp(4) })

            val btn = Button(context).apply {
                text = label
                textSize = 13f
                setTextColor(Color.parseColor("#20242A"))
                setTypeface(typeface, Typeface.BOLD)
                isAllCaps = false
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#E8ECF0")) // Soft Button Color
                    cornerRadius = dp(14).toFloat()
                    setStroke(dp(2), Color.parseColor("#B0B4B8"))
                }
                setOnClickListener { onClick() }
            }
            addView(btn, LinearLayout.LayoutParams(dp(125), dp(40)))
        }

        val btnSoftLeft = createSoftKey("— Select —") { lcdView.handleInput("SELECT") }
        val btnSoftRight = createSoftKey("— Pause —") {
            if (lcdView.currentState == NokiaLcdView.STATE_PLAYING) {
                lcdView.handleInput("PAUSE")
            } else {
                lcdView.handleInput("RIGHT")
            }
        }

        softkeysRow.addView(btnSoftLeft, LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(12) })
        softkeysRow.addView(btnSoftRight, LinearLayout.LayoutParams(-2, -2))

        // D-Pad Directional Controls (Soft Rounded Curved Center Keypad)
        val dpadLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(14)
            }
        }

        fun createDpadBtn(text: String, onClick: () -> Unit) = Button(this).apply {
            this.text = text
            textSize = 16f
            setTextColor(Color.parseColor("#15181C"))
            setTypeface(typeface, Typeface.BOLD)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#E4E8EC")) // Soft Grey Keypad
                cornerRadius = dp(16).toFloat()
                setStroke(dp(2), Color.parseColor("#B4B8BC"))
            }
            setOnClickListener { onClick() }
        }

        val btnUp = createDpadBtn("▲") { lcdView.handleInput("UP") }
        val btnLeft = createDpadBtn("◄") { lcdView.handleInput("LEFT") }
        val btnCenter = createDpadBtn("OK") { lcdView.handleInput("SELECT") }
        val btnRight = createDpadBtn("►") { lcdView.handleInput("RIGHT") }
        val btnDown = createDpadBtn("▼") { lcdView.handleInput("DOWN") }

        val dpadMidRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            addView(btnLeft, LinearLayout.LayoutParams(dp(56), dp(44)).apply { rightMargin = dp(8) })
            addView(btnCenter, LinearLayout.LayoutParams(dp(64), dp(44)))
            addView(btnRight, LinearLayout.LayoutParams(dp(56), dp(44)).apply { leftMargin = dp(8) })
        }

        dpadLayout.addView(btnUp, LinearLayout.LayoutParams(dp(64), dp(42)).apply { bottomMargin = dp(4) })
        dpadLayout.addView(dpadMidRow)
        dpadLayout.addView(btnDown, LinearLayout.LayoutParams(dp(64), dp(42)).apply { topMargin = dp(4) })

        // Keypad Grid (3x4 Soft Buttons: 2=Up, 4=Left, 6=Right, 8=Down)
        val keypadGrid = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
        }

        val numKeys = arrayOf(
            arrayOf("1", "2 ▲", "3"),
            arrayOf("4 ◄", "5 OK", "6 ►"),
            arrayOf("7", "8 ▼", "9"),
            arrayOf("*", "0", "#")
        )

        for (row in numKeys) {
            val rowLayout = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = dp(6)
                }
            }
            for (keyText in row) {
                val btnKey = Button(this).apply {
                    text = keyText
                    textSize = 12f
                    setTextColor(Color.parseColor("#1B1F24"))
                    setTypeface(typeface, Typeface.BOLD)
                    isAllCaps = false
                    background = GradientDrawable().apply {
                        setColor(Color.parseColor("#ECEFF2")) // Soft White-Grey Button
                        cornerRadius = dp(14).toFloat()
                        setStroke(dp(1), Color.parseColor("#B8BCBE"))
                    }
                    setOnClickListener {
                        when {
                            keyText.contains("2") || keyText.contains("▲") -> lcdView.handleInput("UP")
                            keyText.contains("4") || keyText.contains("◄") -> lcdView.handleInput("LEFT")
                            keyText.contains("6") || keyText.contains("►") -> lcdView.handleInput("RIGHT")
                            keyText.contains("8") || keyText.contains("▼") -> lcdView.handleInput("DOWN")
                            keyText.contains("5") || keyText.contains("OK") -> lcdView.handleInput("SELECT")
                            else -> { NokiaAudioSynth.click(); Haptics.click() }
                        }
                    }
                }
                rowLayout.addView(btnKey, LinearLayout.LayoutParams(dp(82), dp(40)).apply {
                    leftMargin = dp(4); rightMargin = dp(4)
                })
            }
            keypadGrid.addView(rowLayout)
        }

        // Developer Credit Label
        val tvDevCredit = TextView(this).apply {
            text = "Nokia Snake Xenzia Arcade • Developed by muzamilmeerdev"
            textSize = 10f
            setTextColor(Color.parseColor("#50565C"))
            gravity = Gravity.CENTER
            setPadding(0, dp(10), 0, 0)
        }

        // Assemble Layout
        phoneBody.addView(headerLayout)
        phoneBody.addView(iconsRow)
        phoneBody.addView(lcdContainer)
        phoneBody.addView(softkeysRow)
        phoneBody.addView(dpadLayout)
        phoneBody.addView(keypadGrid)
        phoneBody.addView(tvDevCredit)

        rootLayout.addView(phoneBody, LinearLayout.LayoutParams(dp(350), ViewGroup.LayoutParams.WRAP_CONTENT))

        setContentView(rootLayout)
    }

    override fun onPause() {
        super.onPause()
        if (::lcdView.isInitialized) {
            lcdView.stopGameLoop()
        }
    }

    override fun onResume() {
        super.onResume()
        if (::lcdView.isInitialized && lcdView.currentState == NokiaLcdView.STATE_PLAYING) {
            lcdView.startGameLoop()
        }
    }
}
