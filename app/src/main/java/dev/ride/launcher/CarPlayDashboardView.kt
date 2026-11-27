package dev.ride.launcher

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Typeface
import android.net.Uri
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

/** Dashboard dividido estilo CarPlay: velocímetro/navegação à esquerda, mídia + corridas à direita. */
class CarPlayDashboardView(context: Context) : LinearLayout(context) {

    var onShutdownClick: (() -> Unit)? = null

    private val gpsDot: View
    private val gpsStatusText: TextView
    private val compassText: TextView
    private val speedValueText: TextView

    private val artView: ImageView
    private val artPlaceholder: TextView
    private val mediaAppLabel: TextView
    private val trackTitleView: TextView
    private val trackArtistView: TextView
    private val playPauseBtn: TextView
    private val mediaAccessPill: TextView

    private val dockTogglePill: TextView
    private val landscapeTogglePill: TextView

    init {
        orientation = HORIZONTAL
        val pad = CarPlayTheme.dp(context, 14)
        setPadding(pad, CarPlayTheme.dp(context, 12), pad, CarPlayTheme.dp(context, 12))

        // --- COLUNA ESQUERDA (54%): COCKPIT & NAVEGAÇÃO ---
        val leftCard = LinearLayout(context).apply {
            orientation = VERTICAL
            background = CarPlayTheme.glassCardDrawable(context, 22f)
            setPadding(
                CarPlayTheme.dp(context, 18),
                CarPlayTheme.dp(context, 14),
                CarPlayTheme.dp(context, 18),
                CarPlayTheme.dp(context, 14)
            )
        }

        val cockpitHeader = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val cockpitTitle = TextView(context).apply {
            text = "COCKPIT"
            setTextColor(CarPlayTheme.TEXT_SECONDARY)
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            letterSpacing = 0.08f
        }
        cockpitHeader.addView(cockpitTitle, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))

        gpsDot = View(context).apply {
            background = CarPlayTheme.pillDrawable(context, CarPlayTheme.ACCENT_AMBER, 6f, 0)
        }
        cockpitHeader.addView(gpsDot, LayoutParams(CarPlayTheme.dp(context, 8), CarPlayTheme.dp(context, 8)))

        gpsStatusText = TextView(context).apply {
            text = "Buscando GPS"
            setTextColor(CarPlayTheme.TEXT_SECONDARY)
            textSize = 11f
            setPadding(CarPlayTheme.dp(context, 6), 0, CarPlayTheme.dp(context, 10), 0)
        }
        cockpitHeader.addView(gpsStatusText)

        compassText = TextView(context).apply {
            text = "--"
            setTextColor(CarPlayTheme.TEXT_PRIMARY)
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = CarPlayTheme.pillDrawable(context, CarPlayTheme.PILL_BG, 8f, 0)
            setPadding(CarPlayTheme.dp(context, 8), CarPlayTheme.dp(context, 2), CarPlayTheme.dp(context, 8), CarPlayTheme.dp(context, 2))
        }
        cockpitHeader.addView(compassText)
        leftCard.addView(cockpitHeader)

        val speedRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER
        }
        speedValueText = TextView(context).apply {
            text = "0"
            setTextColor(CarPlayTheme.TEXT_PRIMARY)
            textSize = 62f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            includeFontPadding = false
        }
        val speedUnit = TextView(context).apply {
            text = "km/h"
            setTextColor(CarPlayTheme.TEXT_SECONDARY)
            textSize = 18f
            setPadding(CarPlayTheme.dp(context, 8), CarPlayTheme.dp(context, 22), 0, 0)
        }
        speedRow.addView(speedValueText)
        speedRow.addView(speedUnit)
        leftCard.addView(speedRow, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))

        val navRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val navApps = listOf("com.waze", "com.google.android.apps.maps")
            .mapNotNull { AppCatalog.resolveEntry(context, it) }
        navApps.forEachIndexed { idx, entry ->
            val pill = buildMiniAppPill(entry) { AppCatalog.launchApp(context, entry) }
            val lp = LayoutParams(0, CarPlayTheme.dp(context, 44), 1f).apply {
                if (idx > 0) marginStart = CarPlayTheme.dp(context, 8)
            }
            navRow.addView(pill, lp)
        }
        if (navApps.isNotEmpty()) {
            leftCard.addView(navRow, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = CarPlayTheme.dp(context, 8)
            })
        }

        val splitRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val splitPairs = listOf(
            "Waze + 99" to "com.app99.driver",
            "Waze + Uber" to "com.ubercab.driver"
        ).filter { AppCatalog.isInstalled(context, it.second) }

        splitPairs.forEachIndexed { idx, (label, driverPkg) ->
            val pill = buildActionPill(label, CarPlayTheme.PILL_BG) {
                launchSplitHelper(driverPkg)
            }
            val lp = LayoutParams(0, CarPlayTheme.dp(context, 38), 1f).apply {
                if (idx > 0) marginStart = CarPlayTheme.dp(context, 8)
            }
            splitRow.addView(pill, lp)
        }
        if (splitPairs.isNotEmpty()) {
            leftCard.addView(splitRow, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        }

        addView(leftCard, LayoutParams(0, LayoutParams.MATCH_PARENT, 0.54f).apply {
            marginEnd = CarPlayTheme.dp(context, 12)
        })

        // --- COLUNA DIREITA (46%): TOCANDO AGORA + CORRIDAS/CONTROLES ---
        val rightCol = LinearLayout(context).apply { orientation = VERTICAL }

        val mediaCard = LinearLayout(context).apply {
            orientation = VERTICAL
            background = CarPlayTheme.glassCardDrawable(context, 22f)
            setPadding(
                CarPlayTheme.dp(context, 16),
                CarPlayTheme.dp(context, 12),
                CarPlayTheme.dp(context, 16),
                CarPlayTheme.dp(context, 12)
            )
        }

        val mediaHeader = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        mediaHeader.addView(TextView(context).apply {
            text = "TOCANDO AGORA"
            setTextColor(CarPlayTheme.TEXT_SECONDARY)
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            letterSpacing = 0.08f
        }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        mediaAppLabel = TextView(context).apply {
            setTextColor(CarPlayTheme.TEXT_SECONDARY)
            textSize = 11f
        }
        mediaHeader.addView(mediaAppLabel)
        mediaCard.addView(mediaHeader)

        val mediaBody = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, CarPlayTheme.dp(context, 8), 0, CarPlayTheme.dp(context, 8))
        }

        val artSize = CarPlayTheme.dp(context, 56)
        val artHolder = android.widget.FrameLayout(context).apply {
            background = CarPlayTheme.pillDrawable(context, CarPlayTheme.PILL_BG, 12f)
            clipToOutline = true
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, CarPlayTheme.dpF(context, 12))
                }
            }
        }
        artPlaceholder = TextView(context).apply {
            text = "♫"
            setTextColor(CarPlayTheme.TEXT_SECONDARY)
            textSize = 24f
            gravity = Gravity.CENTER
        }
        artView = ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            visibility = View.GONE
        }
        artHolder.addView(artPlaceholder, android.widget.FrameLayout.LayoutParams(artSize, artSize))
        artHolder.addView(artView, android.widget.FrameLayout.LayoutParams(artSize, artSize))
        mediaBody.addView(artHolder, LayoutParams(artSize, artSize).apply {
            marginEnd = CarPlayTheme.dp(context, 12)
        })

        val trackMeta = LinearLayout(context).apply { orientation = VERTICAL }
        trackTitleView = TextView(context).apply {
            text = "Nada tocando"
            setTextColor(CarPlayTheme.TEXT_PRIMARY)
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        trackArtistView = TextView(context).apply {
            text = "YouTube Music / SoundCloud"
            setTextColor(CarPlayTheme.TEXT_SECONDARY)
            textSize = 13f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        trackMeta.addView(trackTitleView)
        trackMeta.addView(trackArtistView)
        mediaBody.addView(trackMeta, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        mediaCard.addView(mediaBody, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))

        mediaAccessPill = buildActionPill("Ativar capa e título", CarPlayTheme.ACCENT_BLUE) {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }.apply {
            visibility = View.GONE
        }
        mediaCard.addView(mediaAccessPill, LayoutParams(LayoutParams.MATCH_PARENT, CarPlayTheme.dp(context, 32)).apply {
            bottomMargin = CarPlayTheme.dp(context, 6)
        })

        val controlsRow = LinearLayout(context).apply { orientation = HORIZONTAL }
        val prevBtn = buildMediaButton("⏮") {
            MediaStateHub.sendTransportAction(context, android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS)
        }
        playPauseBtn = buildMediaButton("▶") {
            MediaStateHub.sendTransportAction(context, android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
        }
        val nextBtn = buildMediaButton("⏭") {
            MediaStateHub.sendTransportAction(context, android.view.KeyEvent.KEYCODE_MEDIA_NEXT)
        }
        controlsRow.addView(prevBtn, LayoutParams(0, CarPlayTheme.dp(context, 42), 1f))
        controlsRow.addView(playPauseBtn, LayoutParams(0, CarPlayTheme.dp(context, 42), 1f).apply {
            marginStart = CarPlayTheme.dp(context, 8)
            marginEnd = CarPlayTheme.dp(context, 8)
        })
        controlsRow.addView(nextBtn, LayoutParams(0, CarPlayTheme.dp(context, 42), 1f))
        mediaCard.addView(controlsRow)

        rightCol.addView(mediaCard, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f).apply {
            bottomMargin = CarPlayTheme.dp(context, 12)
        })

        // --- CARD INFERIOR DIREITO: APPS DE CORRIDA + CONTROLES ---
        val driverCard = LinearLayout(context).apply {
            orientation = VERTICAL
            background = CarPlayTheme.glassCardDrawable(context, 22f)
            setPadding(
                CarPlayTheme.dp(context, 16),
                CarPlayTheme.dp(context, 12),
                CarPlayTheme.dp(context, 16),
                CarPlayTheme.dp(context, 12)
            )
        }

        driverCard.addView(TextView(context).apply {
            text = "APPS DE CORRIDA"
            setTextColor(CarPlayTheme.TEXT_SECONDARY)
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            letterSpacing = 0.08f
        })

        val driverRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val driverEntries = listOf(
            "com.app99.driver",
            "com.ubercab.driver",
            "br.com.ifood.driver.app",
            "br.com.corridaboa",
            "com.shopee.spx.driver.brazil"
        ).mapNotNull { AppCatalog.resolveEntry(context, it) }.take(4)

        val sqSize = CarPlayTheme.dp(context, 46)
        driverEntries.forEach { entry ->
            val item = LinearLayout(context).apply {
                orientation = VERTICAL
                gravity = Gravity.CENTER
                setOnClickListener { AppCatalog.launchApp(context, entry) }
            }
            val icon = ImageView(context).apply {
                setImageBitmap(CarPlayTheme.createSquircleIcon(context, entry.icon, sqSize))
            }
            val lbl = TextView(context).apply {
                text = entry.label
                setTextColor(CarPlayTheme.TEXT_PRIMARY)
                textSize = 11f
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                gravity = Gravity.CENTER
                setPadding(CarPlayTheme.dp(context, 2), CarPlayTheme.dp(context, 3), CarPlayTheme.dp(context, 2), 0)
            }
            item.addView(icon, LayoutParams(sqSize, sqSize))
            item.addView(lbl)
            driverRow.addView(item, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        }
        driverCard.addView(driverRow, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))

        val togglesRow = LinearLayout(context).apply { orientation = HORIZONTAL }
        dockTogglePill = buildActionPill("Dock: OFF", CarPlayTheme.PILL_BG) { toggleDock() }
        landscapeTogglePill = buildActionPill("Paisagem: OFF", CarPlayTheme.PILL_BG) { toggleLandscapeLock() }
        val shutdownPill = buildActionPill("Desligar", CarPlayTheme.ACCENT_RED) {
            onShutdownClick?.invoke()
        }
        togglesRow.addView(dockTogglePill, LayoutParams(0, CarPlayTheme.dp(context, 36), 1f).apply {
            marginEnd = CarPlayTheme.dp(context, 6)
        })
        togglesRow.addView(landscapeTogglePill, LayoutParams(0, CarPlayTheme.dp(context, 36), 1f).apply {
            marginEnd = CarPlayTheme.dp(context, 6)
        })
        togglesRow.addView(shutdownPill, LayoutParams(0, CarPlayTheme.dp(context, 36), 0.85f))
        driverCard.addView(togglesRow)

        rightCol.addView(driverCard, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        addView(rightCol, LayoutParams(0, LayoutParams.MATCH_PARENT, 0.46f))

        refreshControlStates()
    }

    private fun buildMiniAppPill(entry: AppEntry, onClick: () -> Unit): View {
        val iconPx = CarPlayTheme.dp(context, 26)
        return LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER
            background = CarPlayTheme.pillDrawable(context, CarPlayTheme.PILL_BG, 14f)
            setPadding(CarPlayTheme.dp(context, 10), 0, CarPlayTheme.dp(context, 10), 0)
            addView(ImageView(context).apply {
                setImageBitmap(CarPlayTheme.createSquircleIcon(context, entry.icon, iconPx))
            }, LayoutParams(iconPx, iconPx))
            addView(TextView(context).apply {
                text = entry.label
                setTextColor(CarPlayTheme.TEXT_PRIMARY)
                textSize = 13f
                typeface = Typeface.DEFAULT_BOLD
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setPadding(CarPlayTheme.dp(context, 8), 0, 0, 0)
            })
            setOnClickListener { onClick() }
        }
    }

    private fun buildActionPill(label: String, bgColor: Int, onClick: () -> Unit): TextView = TextView(context).apply {
        text = label
        setTextColor(Color.WHITE)
        textSize = 12f
        typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        background = CarPlayTheme.pillDrawable(context, bgColor, 12f)
        setPadding(CarPlayTheme.dp(context, 8), 0, CarPlayTheme.dp(context, 8), 0)
        setOnClickListener { onClick() }
    }

    private fun buildMediaButton(symbol: String, onClick: () -> Unit): TextView = TextView(context).apply {
        text = symbol
        setTextColor(Color.WHITE)
        textSize = 18f
        gravity = Gravity.CENTER
        background = CarPlayTheme.pillDrawable(context, CarPlayTheme.PILL_BG, 14f)
        setOnClickListener { onClick() }
    }

    private fun launchSplitHelper(driverPkg: String) {
        val navPkg = if (AppCatalog.isInstalled(context, "com.waze")) "com.waze" else "com.google.android.apps.maps"
        AppCatalog.setLastDriverPackage(context, driverPkg)
        val inMultiWindow = (context as? Activity)?.isInMultiWindowMode == true
        if (inMultiWindow) {
            AppCatalog.launchPackage(context, navPkg)
            AppCatalog.launchPackage(context, driverPkg, adjacent = true)
        } else {
            AppCatalog.launchPackage(context, navPkg)
            Toast.makeText(
                context,
                "Abra Recentes → ícone do app → Dividir tela. Depois use ◫ na barra!",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun toggleDock() {
        if (!Settings.canDrawOverlays(context)) {
            runCatching {
                val intent = Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:${context.packageName}")
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
            }
            return
        }
        val next = !AppCatalog.isDockEnabled(context)
        AppCatalog.setDockEnabled(context, next)
        if (next) {
            CarPlayDockService.start(context)
            CarPlayDockService.setLauncherForeground(context, true)
        } else {
            CarPlayDockService.stop(context)
        }
        refreshControlStates()
    }

    private fun toggleLandscapeLock() {
        val next = !AppCatalog.isForceLandscape(context)
        AppCatalog.setForceLandscape(context, next)
        CarPlayDockService.updateLandscapeLock(context)
        refreshControlStates()
    }

    fun updateSpeed(kmh: Int, bearingDeg: Float?, hasFix: Boolean) {
        speedValueText.text = kmh.coerceAtLeast(0).toString()
        gpsStatusText.text = if (hasFix) "GPS OK" else "Buscando GPS"
        gpsDot.background = CarPlayTheme.pillDrawable(
            context,
            if (hasFix) CarPlayTheme.ACCENT_GREEN else CarPlayTheme.ACCENT_AMBER,
            6f,
            0
        )
        compassText.text = bearingDeg?.let { formatCompass(it) } ?: "--"
    }

    fun updateMedia(state: NowPlayingState) {
        trackTitleView.text = state.title
        trackArtistView.text = if (state.artist.isNotBlank()) state.artist else " "
        mediaAppLabel.text = state.appLabel
        playPauseBtn.text = if (state.isPlaying) "⏸" else "▶"

        val art = state.art?.takeIf { !it.isRecycled }
        if (art != null) {
            artView.setImageBitmap(art)
            artView.visibility = View.VISIBLE
            artPlaceholder.visibility = View.GONE
        } else {
            artView.visibility = View.GONE
            artPlaceholder.visibility = View.VISIBLE
        }
        mediaAccessPill.visibility = if (state.hasAccess) View.GONE else View.VISIBLE
    }

    fun refreshControlStates() {
        val canOverlay = Settings.canDrawOverlays(context)
        val dockOn = canOverlay && AppCatalog.isDockEnabled(context)
        dockTogglePill.text = when {
            !canOverlay -> "Permitir Dock"
            dockOn -> "Dock: ATIVO"
            else -> "Dock: OFF"
        }
        dockTogglePill.background = CarPlayTheme.pillDrawable(
            context,
            when {
                !canOverlay -> CarPlayTheme.ACCENT_AMBER
                dockOn -> CarPlayTheme.ACCENT_GREEN
                else -> CarPlayTheme.PILL_BG
            },
            12f
        )

        val landscapeOn = AppCatalog.isForceLandscape(context)
        landscapeTogglePill.text = if (landscapeOn) "Paisagem: ON" else "Paisagem: OFF"
        landscapeTogglePill.background = CarPlayTheme.pillDrawable(
            context,
            if (landscapeOn) CarPlayTheme.ACCENT_BLUE else CarPlayTheme.PILL_BG,
            12f
        )
    }

    private fun formatCompass(deg: Float): String {
        val dirs = arrayOf("N", "NE", "L", "SE", "S", "SO", "O", "NO")
        val normalized = ((deg % 360f) + 360f) % 360f
        return dirs[((normalized + 22.5f) / 45f).toInt() % 8]
    }
}
