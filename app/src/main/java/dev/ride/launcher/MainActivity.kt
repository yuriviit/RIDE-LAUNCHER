package dev.ride.launcher

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.lang.ref.WeakReference
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil

/** Launcher estilo CarPlay: sempre paisagem, grade 4x2 com paginação, dashboard e dock persistente. */
class MainActivity : Activity() {

    private lateinit var statusCluster: CarPlayStatusClusterView
    private lateinit var pinsContainer: LinearLayout
    private lateinit var toggleIconView: CarPlayToggleIconView
    private lateinit var contentFrame: FrameLayout
    private lateinit var gridContainer: LinearLayout
    private lateinit var pager: CarPlayPager
    private lateinit var dotsContainer: LinearLayout
    private lateinit var dashboardView: CarPlayDashboardView

    private val handler = Handler(Looper.getMainLooper())
    private var lm: LocationManager? = null
    private var locationRequested = false
    private var showingDashboard = false
    private var isShuttingDown = false
    private var lastContentWidth = 0
    private var cachedApps: List<AppEntry> = emptyList()

    private val statusTick = object : Runnable {
        override fun run() {
            updateStatusCluster()
            handler.postDelayed(this, 15_000L)
        }
    }

    private val mediaTick = object : Runnable {
        override fun run() {
            MediaStateHub.refresh(this@MainActivity)
            handler.postDelayed(this, 2_000L)
        }
    }

    private val mediaListener: (NowPlayingState) -> Unit = { state ->
        if (::dashboardView.isInitialized) {
            dashboardView.updateMedia(state)
        }
    }

    private val locListener = LocationListener { loc: Location ->
        val kmh = if (loc.hasSpeed()) (loc.speed * 3.6f).toInt() else 0
        val bearing = if (loc.hasBearing()) loc.bearing else null
        dashboardView.updateSpeed(kmh, bearing, true)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        activeInstance = WeakReference(this)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        buildUi()
        enterImmersiveMode()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) enterImmersiveMode()
    }

    private fun enterImmersiveMode() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.setDecorFitsSystemWindows(false)
            window.insetsController?.let { ctrl ->
                ctrl.hide(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
                ctrl.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = (
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    or View.SYSTEM_UI_FLAG_FULLSCREEN
                    or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            )
        }
    }

    private fun exitImmersiveMode() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.setDecorFitsSystemWindows(true)
            window.insetsController?.show(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_VISIBLE
        }
    }

    fun shutdownCompletely() {
        if (isShuttingDown) return
        isShuttingDown = true
        handler.removeCallbacks(statusTick)
        handler.removeCallbacks(mediaTick)
        MediaStateHub.removeListener(mediaListener)
        runCatching { lm?.removeUpdates(locListener) }
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        exitImmersiveMode()
        CarPlayDockService.shutdownNow(this)
        finishAndRemoveTask()
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = CarPlayWallpaperDrawable()
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            root.setOnApplyWindowInsetsListener { v, insets ->
                val cutout = insets.displayCutout
                val left = cutout?.safeInsetLeft ?: 0
                val right = cutout?.safeInsetRight ?: 0
                v.setPadding(left, 0, right, 0)
                insets
            }
        }

        // --- BARRA LATERAL CARPLAY (82dp) ---
        val sidebar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setBackgroundColor(CarPlayTheme.DOCK_BG)
            setPadding(
                CarPlayTheme.dp(context, 6),
                CarPlayTheme.dp(context, 12),
                CarPlayTheme.dp(context, 6),
                CarPlayTheme.dp(context, 12)
            )
        }

        statusCluster = CarPlayStatusClusterView(this)
        sidebar.addView(statusCluster, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        pinsContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
        }
        sidebar.addView(pinsContainer, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        val powerBtn = PowerIconView(this).apply {
            contentDescription = "Desligar CarPlay"
            setOnClickListener {
                animateTap(this)
                shutdownCompletely()
            }
        }
        sidebar.addView(
            powerBtn,
            LinearLayout.LayoutParams(CarPlayTheme.dp(this, 44), CarPlayTheme.dp(this, 44)).apply {
                bottomMargin = CarPlayTheme.dp(this@MainActivity, 8)
            }
        )

        toggleIconView = CarPlayToggleIconView(this).apply {
            showingDashboard = false
            background = CarPlayTheme.pillDrawable(context, 0x1EFFFFFF, 14f, 0)
            setOnClickListener { setDashboardMode(!this@MainActivity.showingDashboard) }
        }
        sidebar.addView(toggleIconView, LinearLayout.LayoutParams(CarPlayTheme.dp(this, 52), CarPlayTheme.dp(this, 52)))

        root.addView(sidebar, LinearLayout.LayoutParams(CarPlayTheme.dp(this, 82), LinearLayout.LayoutParams.MATCH_PARENT))

        val divider = View(this).apply { setBackgroundColor(CarPlayTheme.DOCK_BORDER) }
        root.addView(divider, LinearLayout.LayoutParams(1, LinearLayout.LayoutParams.MATCH_PARENT))

        // --- CONTEÚDO PRINCIPAL (GRADE 4x2 PAGINADA OU DASHBOARD) ---
        contentFrame = FrameLayout(this)

        gridContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        pager = CarPlayPager(this).apply {
            onPageSelected = { page -> updateDots(page) }
        }
        gridContainer.addView(pager, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        dotsContainer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, CarPlayTheme.dp(this@MainActivity, 12))
        }
        gridContainer.addView(dotsContainer, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        dashboardView = CarPlayDashboardView(this).apply {
            visibility = View.GONE
            alpha = 0f
            onShutdownClick = { shutdownCompletely() }
        }

        contentFrame.addView(gridContainer, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        contentFrame.addView(dashboardView, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        contentFrame.addOnLayoutChangeListener { v, left, _, right, _, _, _, _, _ ->
            val w = right - left
            if (w > 0 && w != lastContentWidth) {
                lastContentWidth = w
                v.post { rebuildAppPages(w) }
            }
        }

        root.addView(contentFrame, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
        setContentView(root)

        cachedApps = AppCatalog.loadAllApps(this)
        refreshSidebarPins()
        val initialW = (resources.displayMetrics.widthPixels - CarPlayTheme.dp(this, 84)).coerceAtLeast(320)
        rebuildAppPages(initialW)
    }

    private fun refreshSidebarPins() {
        pinsContainer.removeAllViews()
        val iconPx = CarPlayTheme.dp(this, 48)
        val marginV = CarPlayTheme.dp(this, 7)
        for (entry in AppCatalog.resolveSidebarPins(this)) {
            val iv = ImageView(this).apply {
                setImageBitmap(CarPlayTheme.createSquircleIcon(this@MainActivity, entry.icon, iconPx))
                contentDescription = entry.label
                setOnClickListener {
                    animateTap(this)
                    AppCatalog.launchApp(this@MainActivity, entry)
                }
            }
            val lp = LinearLayout.LayoutParams(iconPx, iconPx).apply {
                setMargins(0, marginV, 0, marginV)
            }
            pinsContainer.addView(iv, lp)
        }
    }

    private fun rebuildAppPages(pageWidthPx: Int) {
        if (cachedApps.isEmpty()) cachedApps = AppCatalog.loadAllApps(this)
        val pagesCount = ceil(cachedApps.size / 8.0).toInt().coerceAtLeast(1)
        val pageViews = ArrayList<View>(pagesCount)
        val iconPx = CarPlayTheme.dp(this, 74)

        for (pageIndex in 0 until pagesCount) {
            val start = pageIndex * 8
            val pageRoot = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(
                    CarPlayTheme.dp(context, 18),
                    CarPlayTheme.dp(context, 14),
                    CarPlayTheme.dp(context, 18),
                    CarPlayTheme.dp(context, 4)
                )
            }

            for (row in 0 until 2) {
                val rowLayout = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                for (col in 0 until 4) {
                    val idx = start + row * 4 + col
                    if (idx < cachedApps.size) {
                        val entry = cachedApps[idx]
                        rowLayout.addView(
                            buildGridAppItem(entry, iconPx),
                            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
                        )
                    } else {
                        rowLayout.addView(
                            View(this),
                            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
                        )
                    }
                }
                pageRoot.addView(rowLayout, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
            }
            pageViews.add(pageRoot)
        }

        pager.setPages(pageViews, pageWidthPx)
        buildDots(pagesCount, pager.currentPage)
    }

    private fun buildGridAppItem(entry: AppEntry, iconPx: Int): View {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(CarPlayTheme.dp(context, 6), CarPlayTheme.dp(context, 4), CarPlayTheme.dp(context, 6), CarPlayTheme.dp(context, 4))

            val iconView = ImageView(context).apply {
                setImageBitmap(CarPlayTheme.createSquircleIcon(context, entry.icon, iconPx))
                contentDescription = entry.label
            }
            addView(iconView, LinearLayout.LayoutParams(iconPx, iconPx))

            val labelView = TextView(context).apply {
                text = entry.label
                setTextColor(CarPlayTheme.TEXT_PRIMARY)
                textSize = 13f
                typeface = TypefaceCompat.medium()
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setShadowLayer(4f, 0f, 1.5f, 0xCC000000.toInt())
                setPadding(CarPlayTheme.dp(context, 4), CarPlayTheme.dp(context, 6), CarPlayTheme.dp(context, 4), 0)
            }
            addView(labelView, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

            setOnClickListener {
                animateTap(iconView)
                AppCatalog.launchApp(this@MainActivity, entry)
            }
        }
    }

    private fun buildDots(count: Int, activeIndex: Int) {
        dotsContainer.removeAllViews()
        if (count <= 1) {
            dotsContainer.visibility = View.INVISIBLE
            return
        }
        dotsContainer.visibility = View.VISIBLE
        val size = CarPlayTheme.dp(this, 7)
        val margin = CarPlayTheme.dp(this, 5)
        for (i in 0 until count) {
            val dot = View(this).apply {
                background = dotDrawable(i == activeIndex)
                setOnClickListener { pager.scrollToPage(i) }
            }
            val lp = LinearLayout.LayoutParams(size, size).apply {
                setMargins(margin, 0, margin, 0)
            }
            dotsContainer.addView(dot, lp)
        }
    }

    private fun updateDots(activeIndex: Int) {
        for (i in 0 until dotsContainer.childCount) {
            dotsContainer.getChildAt(i).background = dotDrawable(i == activeIndex)
        }
    }

    private fun dotDrawable(active: Boolean) = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(if (active) Color.WHITE else 0x55FFFFFF)
    }

    private fun setDashboardMode(showDashboard: Boolean) {
        if (showingDashboard == showDashboard) return
        showingDashboard = showDashboard
        toggleIconView.showingDashboard = showDashboard

        if (showDashboard) {
            dashboardView.refreshControlStates()
            dashboardView.visibility = View.VISIBLE
            dashboardView.animate().alpha(1f).setDuration(180).start()
            gridContainer.animate().alpha(0f).setDuration(160).withEndAction {
                if (showingDashboard) gridContainer.visibility = View.GONE
            }.start()
        } else {
            gridContainer.visibility = View.VISIBLE
            gridContainer.animate().alpha(1f).setDuration(180).start()
            dashboardView.animate().alpha(0f).setDuration(160).withEndAction {
                if (!showingDashboard) dashboardView.visibility = View.GONE
            }.start()
        }
    }

    private fun animateTap(view: View) {
        view.animate().scaleX(0.92f).scaleY(0.92f).setDuration(70).withEndAction {
            view.animate().scaleX(1f).scaleY(1f).setDuration(90).start()
        }.start()
    }

    private fun updateStatusCluster() {
        val clockStr = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())

        val bm = getSystemService(BATTERY_SERVICE) as BatteryManager
        val pct = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).coerceIn(0, 100)
        val batteryIntent = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL

        var bars = 0
        var netLabel = "--"
        runCatching {
            val cm = getSystemService(CONNECTIVITY_SERVICE) as ConnectivityManager
            val caps = cm.getNetworkCapabilities(cm.activeNetwork)
            if (caps != null) {
                when {
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> {
                        netLabel = "WiFi"
                        bars = 4
                    }
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> {
                        netLabel = "LTE"
                        bars = 4
                    }
                    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) -> {
                        netLabel = "NET"
                        bars = 3
                    }
                }
            }
        }
        statusCluster.updateStatus(clockStr, bars, netLabel, pct, charging)
    }

    private fun startLocationOrRequest() {
        val hasFine = checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (hasFine || hasCoarse) {
            lm = getSystemService(LOCATION_SERVICE) as LocationManager
            runCatching { lm?.removeUpdates(locListener) }
            val provider = if (hasFine) LocationManager.GPS_PROVIDER else LocationManager.NETWORK_PROVIDER
            runCatching {
                lm?.requestLocationUpdates(provider, 1500L, 0f, locListener)
            }
        } else if (!locationRequested) {
            locationRequested = true
            requestPermissions(
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
                1
            )
        }
    }

    override fun onResume() {
        super.onResume()
        isShuttingDown = false
        enterImmersiveMode()
        CarPlayDockService.setLauncherForeground(this, true)
        if (AppCatalog.isDockEnabled(this) && Settings.canDrawOverlays(this) && !CarPlayDockService.isRunning) {
            CarPlayDockService.start(this)
        }

        cachedApps = AppCatalog.loadAllApps(this)
        if (lastContentWidth > 0) rebuildAppPages(lastContentWidth)
        refreshSidebarPins()
        dashboardView.refreshControlStates()

        MediaStateHub.addListener(mediaListener)
        MediaStateHub.refresh(this)

        handler.removeCallbacks(statusTick)
        handler.post(statusTick)
        handler.removeCallbacks(mediaTick)
        handler.post(mediaTick)

        startLocationOrRequest()
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(statusTick)
        handler.removeCallbacks(mediaTick)
        MediaStateHub.removeListener(mediaListener)
        runCatching { lm?.removeUpdates(locListener) }
        if (!isShuttingDown && !isFinishing) {
            CarPlayDockService.setLauncherForeground(this, false)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (activeInstance?.get() === this) {
            activeInstance = null
        }
        if (isFinishing || isShuttingDown) {
            CarPlayDockService.shutdownNow(this)
        }
    }

    override fun onRequestPermissionsResult(c: Int, p: Array<out String>, r: IntArray) {
        if (r.any { it == PackageManager.PERMISSION_GRANTED }) {
            startLocationOrRequest()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (showingDashboard) {
            setDashboardMode(false)
        }
    }

    private object TypefaceCompat {
        fun medium(): android.graphics.Typeface =
            android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
    }

    companion object {
        private var activeInstance: WeakReference<MainActivity>? = null

        fun requestShutdownFromOutside() {
            activeInstance?.get()?.let { act ->
                act.runOnUiThread {
                    if (!act.isFinishing && !act.isDestroyed) {
                        act.shutdownCompletely()
                    }
                }
            }
        }
    }
}

/** Pager horizontal estilo CarPlay com snap página-a-página sem dependências externas. */
class CarPlayPager(context: Context) : HorizontalScrollView(context) {
    private val strip = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
    private var pageWidth = 1
    private var pageCount = 1
    private var didFling = false

    var currentPage: Int = 0
        private set
    var onPageSelected: ((Int) -> Unit)? = null

    init {
        isHorizontalScrollBarEnabled = false
        overScrollMode = OVER_SCROLL_NEVER
        addView(strip, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT))
    }

    fun setPages(pages: List<View>, widthPx: Int) {
        pageWidth = widthPx.coerceAtLeast(1)
        pageCount = pages.size.coerceAtLeast(1)
        currentPage = currentPage.coerceIn(0, pageCount - 1)
        strip.removeAllViews()
        for (page in pages) {
            strip.addView(page, LinearLayout.LayoutParams(pageWidth, LinearLayout.LayoutParams.MATCH_PARENT))
        }
        post { scrollTo(currentPage * pageWidth, 0) }
    }

    fun scrollToPage(index: Int) {
        val target = index.coerceIn(0, pageCount - 1)
        currentPage = target
        smoothScrollTo(target * pageWidth, 0)
        onPageSelected?.invoke(target)
    }

    override fun fling(velocityX: Int) {
        if (abs(velocityX) > 350) {
            didFling = true
            val dir = if (velocityX > 0) 1 else -1
            scrollToPage(currentPage + dir)
        }
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
            didFling = false
        }
        val handled = super.onTouchEvent(ev)
        if (ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL) {
            if (!didFling) {
                val nearest = (scrollX + pageWidth / 2) / pageWidth
                post { scrollToPage(nearest) }
            }
        }
        return handled
    }
}
