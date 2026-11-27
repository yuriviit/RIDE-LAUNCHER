package dev.ride.launcher

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.lang.ref.WeakReference
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** Barra lateral flutuante persistente estilo CarPlay para trocar de app em 1 toque. */
class CarPlayDockService : Service() {

    private var windowManager: WindowManager? = null
    private var rootContainer: FrameLayout? = null
    private var expandedPanel: LinearLayout? = null
    private var collapsedHandle: TextView? = null
    private var clockLabel: TextView? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var isCollapsed = false
    private var splitToggleNav = false

    private val handler = Handler(Looper.getMainLooper())
    private val clockTick = object : Runnable {
        override fun run() {
            clockLabel?.text = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
            handler.postDelayed(this, 30_000L)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        activeInstance = WeakReference(this)
        startForegroundSafe()
        if (!Settings.canDrawOverlays(this)) {
            cleanupOverlayAndUnlock()
            stopSelf()
            return
        }
        isRunning = true
        buildOverlay()
        handler.post(clockTick)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP_DOCK -> {
                AppCatalog.setDockEnabled(this, false)
                cleanupOverlayAndUnlock()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_SHUTDOWN_ALL -> {
                shutdownServiceAndActivity()
                return START_NOT_STICKY
            }
            ACTION_SET_FOREGROUND -> {
                isLauncherForeground = intent.getBooleanExtra(EXTRA_FOREGROUND, false)
                updateOverlayVisibility()
                updateOrientationParam()
            }
            ACTION_UPDATE_ORIENTATION -> {
                updateOrientationParam()
            }
        }
        return START_NOT_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        cleanupOverlayAndUnlock()
        stopSelf()
    }

    override fun onDestroy() {
        super.onDestroy()
        cleanupOverlayAndUnlock()
        if (activeInstance?.get() === this) {
            activeInstance = null
        }
    }

    private fun shutdownServiceAndActivity() {
        cleanupOverlayAndUnlock()
        MainActivity.requestShutdownFromOutside()
        stopSelf()
    }

    private fun cleanupOverlayAndUnlock() {
        handler.removeCallbacks(clockTick)
        isRunning = false
        rootContainer?.let { view ->
            layoutParams?.let { lp ->
                lp.screenOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                runCatching { windowManager?.updateViewLayout(view, lp) }
            }
            runCatching { windowManager?.removeViewImmediate(view) }
                .onFailure { runCatching { windowManager?.removeView(view) } }
        }
        rootContainer = null
        expandedPanel = null
        collapsedHandle = null
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
    }

    private fun startForegroundSafe() {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "CarPlay Dock Flutuante",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Mantém a barra lateral rápida visível sobre os apps de corrida"
            setShowBadge(false)
        }
        nm.createNotificationChannel(channel)

        val openIntent = PendingIntent.getActivity(
            this,
            1,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, CarPlayDockService::class.java).setAction(ACTION_SHUTDOWN_ALL),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notif = Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("Ride Launcher CarPlay ativo")
            .setContentText("Barra lateral rápida ativa")
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null, "Desligar CarPlay", stopIntent).build())
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, notif)
        }
    }

    private fun buildOverlay() {
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        val dockBg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(CarPlayTheme.DOCK_FLOAT_BG)
            val r = CarPlayTheme.dpF(this@CarPlayDockService, 20)
            cornerRadii = floatArrayOf(0f, 0f, r, r, r, r, 0f, 0f)
            setStroke(1, CarPlayTheme.DOCK_BORDER)
        }

        val root = FrameLayout(this)
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = dockBg
            setPadding(
                CarPlayTheme.dp(context, 7),
                CarPlayTheme.dp(context, 8),
                CarPlayTheme.dp(context, 7),
                CarPlayTheme.dp(context, 8)
            )
        }

        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        val collapseBtn = TextView(this).apply {
            text = "‹"
            setTextColor(CarPlayTheme.TEXT_SECONDARY)
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = CarPlayTheme.pillDrawable(context, 0x33FFFFFF, 10f, 0)
            setOnClickListener { setCollapsed(true) }
        }
        topRow.addView(collapseBtn, LinearLayout.LayoutParams(CarPlayTheme.dp(this, 44), CarPlayTheme.dp(this, 24)))

        clockLabel = TextView(this).apply {
            setTextColor(CarPlayTheme.TEXT_PRIMARY)
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(0, CarPlayTheme.dp(context, 4), 0, CarPlayTheme.dp(context, 6))
            text = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
        }
        topRow.addView(clockLabel)
        panel.addView(topRow)

        val apps = AppCatalog.resolveFloatingDockApps(this)
        val iconPx = CarPlayTheme.dp(this, 44)
        for (app in apps) {
            val squircle = CarPlayTheme.createSquircleIcon(this, app.icon, iconPx)
            val iv = ImageView(this).apply {
                setImageBitmap(squircle)
                contentDescription = app.label
                setOnClickListener {
                    it.animate().scaleX(0.9f).scaleY(0.9f).setDuration(70).withEndAction {
                        it.animate().scaleX(1f).scaleY(1f).setDuration(90).start()
                    }.start()
                    AppCatalog.launchApp(this@CarPlayDockService, app)
                }
            }
            val lp = LinearLayout.LayoutParams(iconPx, iconPx).apply {
                setMargins(0, CarPlayTheme.dp(this@CarPlayDockService, 4), 0, CarPlayTheme.dp(this@CarPlayDockService, 4))
            }
            panel.addView(iv, lp)
        }

        val divider = View(this).apply {
            setBackgroundColor(0x28FFFFFF)
        }
        panel.addView(
            divider,
            LinearLayout.LayoutParams(CarPlayTheme.dp(this, 34), 1).apply {
                setMargins(0, CarPlayTheme.dp(this@CarPlayDockService, 4), 0, CarPlayTheme.dp(this@CarPlayDockService, 4))
            }
        )

        val splitBtn = TextView(this).apply {
            text = "◫"
            setTextColor(CarPlayTheme.TEXT_PRIMARY)
            textSize = 18f
            gravity = Gravity.CENTER
            background = CarPlayTheme.pillDrawable(context, CarPlayTheme.PILL_BG, 12f)
            setOnClickListener { launchSplitPairAdjacent() }
        }
        panel.addView(
            splitBtn,
            LinearLayout.LayoutParams(CarPlayTheme.dp(this, 44), CarPlayTheme.dp(this, 36)).apply {
                setMargins(0, CarPlayTheme.dp(this@CarPlayDockService, 2), 0, CarPlayTheme.dp(this@CarPlayDockService, 5))
            }
        )

        val homeBtn = CarPlayToggleIconView(this).apply {
            showingDashboard = false
            background = CarPlayTheme.pillDrawable(context, 0x33FFFFFF, 12f, 0)
            setOnClickListener {
                runCatching {
                    val intent = Intent(this@CarPlayDockService, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
                    startActivity(intent)
                }
            }
        }
        panel.addView(homeBtn, LinearLayout.LayoutParams(CarPlayTheme.dp(this, 44), CarPlayTheme.dp(this, 38)))

        val powerBtn = PowerIconView(this).apply {
            contentDescription = "Desligar CarPlay"
            setOnClickListener { shutdownServiceAndActivity() }
        }
        panel.addView(
            powerBtn,
            LinearLayout.LayoutParams(CarPlayTheme.dp(this, 44), CarPlayTheme.dp(this, 34)).apply {
                setMargins(0, CarPlayTheme.dp(this@CarPlayDockService, 5), 0, 0)
            }
        )

        val handleBg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(0xCC16181F.toInt())
            val r = CarPlayTheme.dpF(this@CarPlayDockService, 12)
            cornerRadii = floatArrayOf(0f, 0f, r, r, r, r, 0f, 0f)
            setStroke(1, 0x38FFFFFF)
        }
        val handle = TextView(this).apply {
            text = "›"
            setTextColor(Color.WHITE)
            textSize = 20f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = handleBg
            visibility = View.GONE
        }
        attachHandleDragOrTap(handle)

        root.addView(panel, FrameLayout.LayoutParams(CarPlayTheme.dp(this, 64), FrameLayout.LayoutParams.WRAP_CONTENT))
        root.addView(handle, FrameLayout.LayoutParams(CarPlayTheme.dp(this, 20), CarPlayTheme.dp(this, 64)))

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            x = 0
            y = 0
            screenOrientation = desiredOrientation()
        }

        rootContainer = root
        expandedPanel = panel
        collapsedHandle = handle
        layoutParams = params

        updateOverlayVisibility()
        runCatching { windowManager?.addView(root, params) }
    }

    private fun attachHandleDragOrTap(handle: View) {
        val touchSlop = ViewConfiguration.get(this).scaledTouchSlop
        var downRawY = 0f
        var startY = 0
        var moved = false

        handle.setOnTouchListener { _, event ->
            val lp = layoutParams ?: return@setOnTouchListener false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawY = event.rawY
                    startY = lp.y
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dy = (event.rawY - downRawY).roundToInt()
                    if (abs(dy) > touchSlop) moved = true
                    if (moved) {
                        lp.y = startY + dy
                        runCatching { windowManager?.updateViewLayout(rootContainer, lp) }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) setCollapsed(false)
                    true
                }
                else -> false
            }
        }
    }

    private fun setCollapsed(collapsed: Boolean) {
        isCollapsed = collapsed
        expandedPanel?.visibility = if (collapsed) View.GONE else View.VISIBLE
        collapsedHandle?.visibility = if (collapsed) View.VISIBLE else View.GONE
    }

    private fun updateOverlayVisibility() {
        rootContainer?.visibility = if (isLauncherForeground) View.GONE else View.VISIBLE
    }

    private fun desiredOrientation(): Int =
        if (AppCatalog.isForceLandscape(this)) {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }

    private fun updateOrientationParam() {
        val lp = layoutParams ?: return
        val target = desiredOrientation()
        if (lp.screenOrientation != target) {
            lp.screenOrientation = target
            rootContainer?.let { view ->
                runCatching { windowManager?.updateViewLayout(view, lp) }
            }
        }
    }

    private fun launchSplitPairAdjacent() {
        val navPkg = if (AppCatalog.isInstalled(this, "com.waze")) "com.waze" else "com.google.android.apps.maps"
        val driverPkg = AppCatalog.getLastDriverPackage(this) ?: "com.app99.driver"
        val target = if (splitToggleNav) navPkg else driverPkg
        splitToggleNav = !splitToggleNav
        AppCatalog.launchPackage(this, target, adjacent = true)
    }

    companion object {
        private const val CHANNEL_ID = "carplay_dock"
        private const val NOTIF_ID = 4102
        private const val ACTION_SET_FOREGROUND = "dev.ride.launcher.ACTION_SET_FOREGROUND"
        private const val ACTION_UPDATE_ORIENTATION = "dev.ride.launcher.ACTION_UPDATE_ORIENTATION"
        private const val ACTION_STOP_DOCK = "dev.ride.launcher.ACTION_STOP_DOCK"
        private const val ACTION_SHUTDOWN_ALL = "dev.ride.launcher.ACTION_SHUTDOWN_ALL"
        private const val EXTRA_FOREGROUND = "fg"

        private var activeInstance: WeakReference<CarPlayDockService>? = null

        @Volatile
        var isRunning: Boolean = false
            private set

        @Volatile
        var isLauncherForeground: Boolean = false

        fun start(context: Context) {
            if (!Settings.canDrawOverlays(context)) return
            val intent = Intent(context, CarPlayDockService::class.java)
            runCatching { context.startForegroundService(intent) }
        }

        fun stop(context: Context) {
            runCatching { context.stopService(Intent(context, CarPlayDockService::class.java)) }
        }

        fun shutdownNow(context: Context) {
            isLauncherForeground = true
            isRunning = false
            activeInstance?.get()?.cleanupOverlayAndUnlock()
            runCatching { context.stopService(Intent(context, CarPlayDockService::class.java)) }
        }

        fun setLauncherForeground(context: Context, inForeground: Boolean) {
            isLauncherForeground = inForeground
            if (!isRunning) return
            val intent = Intent(context, CarPlayDockService::class.java)
                .setAction(ACTION_SET_FOREGROUND)
                .putExtra(EXTRA_FOREGROUND, inForeground)
            runCatching { context.startService(intent) }
        }

        fun updateLandscapeLock(context: Context) {
            if (!isRunning) return
            val intent = Intent(context, CarPlayDockService::class.java)
                .setAction(ACTION_UPDATE_ORIENTATION)
            runCatching { context.startService(intent) }
        }
    }
}
