package com.chery.eq7.launcher

import android.Manifest
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.widget.TextViewCompat
import com.chery.eq7.launcher.cam.SideCameraController
import com.chery.eq7.launcher.data.SettingsBackupManager
import com.chery.eq7.launcher.data.SettingsStore
import com.chery.eq7.launcher.data.VehicleDataRepository
import com.chery.eq7.launcher.data.VhalMappingConfig
import com.chery.eq7.launcher.data.VhalScanner
import com.chery.eq7.launcher.media.MediaControlManager
import com.chery.eq7.launcher.model.AppTheme
import com.chery.eq7.launcher.model.CenterTab
import com.chery.eq7.launcher.model.DriveMode
import com.chery.eq7.launcher.model.DriveModeTheme
import com.chery.eq7.launcher.model.GearState
import com.chery.eq7.launcher.model.GaugeStyle
import com.chery.eq7.launcher.model.Language
import com.chery.eq7.launcher.model.LeftWidget
import com.chery.eq7.launcher.model.ThemeScheduleMode
import com.chery.eq7.launcher.model.TpmsUnit
import com.chery.eq7.launcher.model.TurnSignal
import com.chery.eq7.launcher.model.UiScale
import com.chery.eq7.launcher.model.VehicleSnapshot
import com.chery.eq7.launcher.nav.NavEmbedManager
import com.chery.eq7.launcher.ui.BrandAssetsHelper
import com.chery.eq7.launcher.ui.GaugeView
import com.chery.eq7.launcher.ui.PowerHistoryChartView
import com.chery.eq7.launcher.ui.Strings
import com.chery.eq7.launcher.ui.VhalMappingDialog
import com.chery.eq7.launcher.util.AlertAudioPlayer
import com.chery.eq7.launcher.util.CrashLogger
import com.chery.eq7.launcher.util.SunSchedule
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

class MainActivity : AppCompatActivity() {

    companion object {
        private const val REQ_PERMS = 1001
        private const val REQ_PICK_PHOTOS_BG = 2001
        private const val REQ_PICK_SLEEP_BG = 2002
    }

    private enum class CamOverlayMode { NONE, LEFT, RIGHT, REAR, MANUAL }

    private lateinit var settings: SettingsStore
    private lateinit var repo: VehicleDataRepository
    private lateinit var navEmbed: NavEmbedManager
    private lateinit var mediaControl: MediaControlManager
    private lateinit var camController: SideCameraController
    private val alertAudio = AlertAudioPlayer()

    private lateinit var rootFrame: FrameLayout
    private lateinit var rootBg: LinearLayout
    private lateinit var topBar: LinearLayout
    private lateinit var brandContainer: FrameLayout
    private lateinit var topStatusText: TextView
    private lateinit var centerCard: LinearLayout
    private lateinit var centerHost: FrameLayout
    private lateinit var centerContent: FrameLayout

    // Persistent embedded nav host (keeps ActivityView alive across tab switches)
    private lateinit var navOverlay: LinearLayout
    private lateinit var navToolbarTitle: TextView
    private lateinit var navToolbarMenuBtn: TextView
    private lateinit var navToolbarCloseBtn: TextView
    private lateinit var persistentNavHost: FrameLayout
    private var navMenuRequested = false

    // Persistent rear camera overlay inside centerHost (auto-activated on Gear R)
    private lateinit var rearCamOverlay: FrameLayout
    private lateinit var rearCamView: TextureView
    private lateinit var rearCamHeaderLabel: TextView
    private lateinit var rearCamStatusText: TextView

    private lateinit var bottomDock: LinearLayout
    private val dockButtons = LinkedHashMap<CenterTab, TextView>()

    private lateinit var leftCard: LinearLayout
    private lateinit var rightCard: LinearLayout
    private lateinit var leftTitleText: TextView
    private lateinit var rightTitleText: TextView
    private lateinit var leftGauge: GaugeView
    private lateinit var rightGauge: GaugeView
    private lateinit var leftWidgetChipBar: LinearLayout
    private val leftWidgetChips = LinkedHashMap<LeftWidget, TextView>()
    private lateinit var gearBar: LinearLayout
    private val gearViews = LinkedHashMap<GearState, TextView>()

    // Circular turn-signal blind-spot cameras
    private lateinit var leftCamContainer: FrameLayout
    private lateinit var rightCamContainer: FrameLayout
    private lateinit var leftCamView: TextureView
    private lateinit var rightCamView: TextureView
    private lateinit var leftCamStatus: TextView
    private lateinit var rightCamStatus: TextView
    private var manualCamStatusView: TextView? = null

    // Live-updated view references inside active center tab
    private var tripPowerChart: PowerHistoryChartView? = null
    private var sleepOverlay: FrameLayout? = null
    private var sleepClockView: TextView? = null
    private var sleepDateView: TextView? = null
    private var sleepBatteryView: TextView? = null
    private var sleepHintView: TextView? = null

    private var activeTab: CenterTab = CenterTab.NAV
    private var snapshot = VehicleSnapshot()
    private var currentCamMode: CamOverlayMode = CamOverlayMode.NONE
    private var lastRenderedTheme: AppTheme? = null
    private var lastTpmsKey: String = ""
    private var lastTripRefreshMs: Long = 0L
    private var lastMusicRefreshKey: String = ""
    private var lastVhalDump: String = ""
    private var scanningVhal: Boolean = false

    private val uiHandler = Handler(Looper.getMainLooper())
    private val clockTicker = object : Runnable {
        override fun run() {
            val resolvedTheme = effectiveTheme()
            if (lastRenderedTheme != null && resolvedTheme != lastRenderedTheme) {
                applyThemeAndLabels()
                renderCenterTab()
            }
            updateTopStatus()
            if (settings.leftWidget == LeftWidget.CLOCK) {
                leftGauge.noDataLabel = SimpleDateFormat("HH:mm", Locale.US).format(Date())
                leftGauge.invalidate()
            }
            updateSleepOverlayClock()
            if (activeTab == CenterTab.MUSIC && sleepOverlay == null) {
                val track = mediaControl.currentTrack()
                val key = "${track.listenerEnabled}|${track.activeSessionCount}|${track.isPlaying}|${track.title}|${track.artist}|${track.packageName}"
                if (key != lastMusicRefreshKey) {
                    renderCenterTab()
                }
            }
            uiHandler.postDelayed(this, 1000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CrashLogger.install(this)

        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        hideSystemBars()

        settings = SettingsStore(this)
        activeTab = settings.defaultStartTab
        navEmbed = NavEmbedManager(this)
        mediaControl = MediaControlManager(this)
        camController = SideCameraController(this) { slot, msg ->
            runOnUiThread { handleCameraStatus(slot, msg) }
        }
        repo = VehicleDataRepository(this, settings) { snap ->
            snapshot = snap
            applyTelemetry()
        }

        buildRootLayout()
        lastRenderedTheme = effectiveTheme()
        applyThemeAndLabels()
        renderLeftWidget()
        renderCenterTab()
        applyTelemetry()
        requestNeededPermissions()
    }

    override fun onResume() {
        super.onResume()
        hideSystemBars()
        repo.start()
        uiHandler.removeCallbacks(clockTicker)
        uiHandler.post(clockTicker)
        applyTelemetry()
        if (activeTab == CenterTab.MUSIC) {
            renderCenterTab()
        }
    }

    override fun onPause() {
        super.onPause()
        uiHandler.removeCallbacks(clockTicker)
        camController.stop()
        currentCamMode = CamOverlayMode.NONE
        repo.stop()
    }

    override fun onDestroy() {
        super.onDestroy()
        uiHandler.removeCallbacks(clockTicker)
        camController.release()
        navEmbed.releaseActivityView()
        alertAudio.release()
        repo.stop()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK || data?.data == null) return
        val uri = data.data ?: return
        when (requestCode) {
            REQ_PICK_PHOTOS_BG -> saveWallpaperFromUri(uri, "photos_bg.jpg") { path ->
                settings.photosWallpaperPath = path
                if (activeTab == CenterTab.PHOTOS) renderCenterTab()
            }
            REQ_PICK_SLEEP_BG -> saveWallpaperFromUri(uri, "sleep_bg.jpg") { path ->
                settings.sleepWallpaperPath = path
                Toast.makeText(
                    this,
                    if (settings.language == Language.AR) "تم تحديث خلفية السكون" else "Sleep wallpaper updated",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_PERMS) {
            repo.refreshPermissions()
        }
    }

    private fun saveWallpaperFromUri(uri: Uri, targetName: String, onSaved: (String) -> Unit) {
        Thread {
            val result = runCatching {
                val dir = File(getExternalFilesDir(null) ?: filesDir, "wallpapers")
                if (!dir.exists()) dir.mkdirs()
                val outFile = File(dir, targetName)
                contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(outFile).use { output ->
                        input.copyTo(output)
                    }
                } ?: throw IllegalStateException("Cannot open selected image stream")
                outFile.absolutePath
            }
            runOnUiThread {
                result.fold(
                    onSuccess = { path -> onSaved(path) },
                    onFailure = { e ->
                        CrashLogger.appendMessage(this, "Wallpaper", "Copy failed: ${e.message}")
                        Toast.makeText(this, "Image error: ${e.message}", Toast.LENGTH_LONG).show()
                    }
                )
            }
        }.start()
    }

    private fun decodeSafeBitmap(path: String?, maxDim: Int = 1280): Bitmap? {
        if (path.isNullOrBlank()) return null
        val file = File(path)
        if (!file.exists()) return null
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            var sample = 1
            while ((bounds.outWidth / sample) > maxDim || (bounds.outHeight / sample) > maxDim) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            BitmapFactory.decodeFile(file.absolutePath, opts)
        }.getOrNull()
    }

    private fun handleCameraStatus(slot: SideCameraController.Slot, msg: String) {
        when (slot) {
            SideCameraController.Slot.LEFT -> leftCamStatus.text = msg
            SideCameraController.Slot.RIGHT -> rightCamStatus.text = msg
            SideCameraController.Slot.REAR -> rearCamStatusText.text = msg
            SideCameraController.Slot.MANUAL -> manualCamStatusView?.text = msg
            SideCameraController.Slot.NONE -> Unit
        }
    }

    private fun effectiveTheme(): AppTheme = SunSchedule.resolveTheme(
        mode = settings.themeScheduleMode,
        manualTheme = settings.appTheme,
        dayStartHour = settings.dayStartHour,
        nightStartHour = settings.nightStartHour,
        lat = snapshot.latitude,
        lon = snapshot.longitude
    )

    private fun hideSystemBars() {
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_FULLSCREEN
                or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            )
    }

    private fun requestNeededPermissions() {
        val perms = mutableListOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.CAMERA
        )
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P) {
            perms.add(Manifest.permission.READ_EXTERNAL_STORAGE)
            perms.add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
        val missing = perms.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, missing.toTypedArray(), REQ_PERMS)
        }
    }

    // -----------------------------------------------------------------------
    // 3-Column Strict LTR Cockpit Layout
    // -----------------------------------------------------------------------
    private fun buildRootLayout() {
        rootFrame = FrameLayout(this)
        rootBg = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            setPadding(dp(10), dp(6), dp(10), dp(6))
        }

        // Top Bar
        topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(4), dp(12), dp(4))
        }
        brandContainer = FrameLayout(this)
        topBar.addView(
            brandContainer,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
        topStatusText = TextView(this).apply {
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            maxLines = 1
            setPadding(dp(10), 0, 0, 0)
            TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
                this, 9, 14, 1, TypedValue.COMPLEX_UNIT_SP
            )
        }
        topBar.addView(
            topStatusText,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
        )
        rootBg.addView(
            topBar,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(42))
        )

        // Main 3-Column Row (31% | 38% | 31%)
        val mainRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
        }

        // Left Column
        leftCard = createColumnCard()
        leftTitleText = TextView(this).apply {
            gravity = Gravity.CENTER
            maxLines = 1
            typeface = Typeface.DEFAULT_BOLD
            letterSpacing = 0.08f
        }
        leftCard.addView(
            leftTitleText,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )

        val leftCenter = FrameLayout(this)
        leftGauge = GaugeView(this)
        leftCamContainer = makeCircularCameraContainer()
        leftCamView = TextureView(this)
        leftCamStatus = makeCameraStatusBadge()
        leftCamContainer.addView(
            leftCamView,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
        leftCamContainer.addView(
            leftCamStatus,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM)
        )
        leftCamContainer.visibility = View.GONE
        leftCenter.addView(
            leftGauge,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
        leftCenter.addView(
            leftCamContainer,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
        leftCard.addView(
            leftCenter,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        )

        leftWidgetChipBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            gravity = Gravity.CENTER
            setPadding(dp(2), dp(2), dp(2), dp(2))
        }
        for (w in LeftWidget.values()) {
            val chip = TextView(this).apply {
                gravity = Gravity.CENTER
                maxLines = 1
                typeface = Typeface.DEFAULT_BOLD
                setPadding(dp(4), dp(2), dp(4), dp(2))
                setOnClickListener {
                    settings.leftWidget = w
                    renderLeftWidget()
                    applyTelemetry()
                }
            }
            leftWidgetChips[w] = chip
            leftWidgetChipBar.addView(
                chip,
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
            )
        }
        leftCard.addView(
            leftWidgetChipBar,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(34))
        )

        // Center Column
        centerCard = createColumnCard()
        centerHost = FrameLayout(this)
        centerContent = FrameLayout(this)
        centerHost.addView(
            centerContent,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )

        // Persistent Navigation Overlay (never removes ActivityView from window)
        navOverlay = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            visibility = View.GONE
        }
        val navBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(4), dp(8), dp(4))
        }
        navToolbarTitle = TextView(this).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            typeface = Typeface.DEFAULT_BOLD
            textSize = 12f
        }
        navToolbarMenuBtn = TextView(this).apply {
            maxLines = 1
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(4), dp(10), dp(4))
            setOnClickListener {
                navMenuRequested = true
                updateCenterOverlaysVisibility()
                renderCenterTab()
            }
        }
        navToolbarCloseBtn = TextView(this).apply {
            maxLines = 1
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(4), dp(10), dp(4))
            setOnClickListener {
                navEmbed.releaseActivityView()
                navMenuRequested = false
                updateCenterOverlaysVisibility()
                renderCenterTab()
            }
        }
        navBar.addView(navToolbarTitle, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        navBar.addView(navToolbarMenuBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            marginStart = dp(6)
        })
        navBar.addView(navToolbarCloseBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            marginStart = dp(6)
        })
        persistentNavHost = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
        }
        navOverlay.addView(navBar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        navOverlay.addView(persistentNavHost, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        centerHost.addView(
            navOverlay,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )

        // Persistent Rear Camera Overlay (auto-opens when Gear == R)
        rearCamOverlay = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            visibility = View.GONE
        }
        rearCamView = TextureView(this)
        rearCamHeaderLabel = TextView(this).apply {
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.argb(175, 10, 14, 22))
            gravity = Gravity.CENTER
            typeface = Typeface.DEFAULT_BOLD
            textSize = 13f
            setPadding(dp(10), dp(6), dp(10), dp(6))
        }
        rearCamStatusText = makeCameraStatusBadge()
        rearCamOverlay.addView(
            rearCamView,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
        rearCamOverlay.addView(
            rearCamHeaderLabel,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP)
        )
        rearCamOverlay.addView(
            rearCamStatusText,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM)
        )
        centerHost.addView(
            rearCamOverlay,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )

        centerCard.addView(
            centerHost,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )

        // Right Column
        rightCard = createColumnCard()
        rightTitleText = TextView(this).apply {
            gravity = Gravity.CENTER
            maxLines = 1
            typeface = Typeface.DEFAULT_BOLD
            letterSpacing = 0.08f
        }
        rightCard.addView(
            rightTitleText,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )

        val rightCenter = FrameLayout(this)
        rightGauge = GaugeView(this).apply {
            kind = GaugeView.Kind.SPEED
            maxValue = 180f
            tickCount = 180
        }
        rightCamContainer = makeCircularCameraContainer()
        rightCamView = TextureView(this)
        rightCamStatus = makeCameraStatusBadge()
        rightCamContainer.addView(
            rightCamView,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
        rightCamContainer.addView(
            rightCamStatus,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM)
        )
        rightCamContainer.visibility = View.GONE
        rightCenter.addView(
            rightGauge,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
        rightCenter.addView(
            rightCamContainer,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
        rightCard.addView(
            rightCenter,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        )

        gearBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            gravity = Gravity.CENTER
            setPadding(dp(4), dp(2), dp(4), dp(2))
        }
        for (g in listOf(GearState.P, GearState.R, GearState.N, GearState.D)) {
            val tv = TextView(this).apply {
                text = g.name
                gravity = Gravity.CENTER
                maxLines = 1
                typeface = Typeface.DEFAULT_BOLD
            }
            gearViews[g] = tv
            gearBar.addView(tv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        }
        rightCard.addView(
            gearBar,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(34))
        )

        mainRow.addView(
            leftCard,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.31f).apply {
                marginEnd = dp(6)
            }
        )
        mainRow.addView(
            centerCard,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.38f).apply {
                marginStart = dp(2)
                marginEnd = dp(2)
            }
        )
        mainRow.addView(
            rightCard,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.31f).apply {
                marginStart = dp(6)
            }
        )

        rootBg.addView(
            mainRow,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f).apply {
                topMargin = dp(4)
                bottomMargin = dp(6)
            }
        )

        // Bottom 9-Tab Dock
        bottomDock = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            gravity = Gravity.CENTER
            setPadding(dp(4), dp(4), dp(4), dp(4))
        }
        for (tab in CenterTab.values()) {
            val btn = TextView(this).apply {
                gravity = Gravity.CENTER
                maxLines = 1
                typeface = Typeface.DEFAULT_BOLD
                setPadding(dp(4), dp(2), dp(4), dp(2))
                setOnClickListener { onDockTabClicked(tab) }
            }
            dockButtons[tab] = btn
            bottomDock.addView(
                btn,
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply {
                    marginStart = dp(2)
                    marginEnd = dp(2)
                }
            )
        }
        rootBg.addView(
            bottomDock,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48))
        )

        rootFrame.addView(
            rootBg,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
        setContentView(rootFrame)
    }

    private fun onDockTabClicked(tab: CenterTab) {
        if (tab == CenterTab.SLEEP) {
            showSleepOverlay()
            return
        }
        if (activeTab == CenterTab.CAM && tab != CenterTab.CAM) {
            camController.stop()
            currentCamMode = CamOverlayMode.NONE
            manualCamStatusView = null
        }
        activeTab = tab
        if (tab == CenterTab.NAV) {
            navMenuRequested = false
        }
        updateCenterOverlaysVisibility()
        applyThemeAndLabels()
        renderCenterTab()
        applyTelemetry()
    }

    private fun updateCenterOverlaysVisibility() {
        val rearActive = settings.rearCamOnReverse && snapshot.gear == GearState.R && activeTab != CenterTab.CAM
        val showNav = !rearActive && activeTab == CenterTab.NAV && navEmbed.isEmbeddedActive() && !navMenuRequested

        rearCamOverlay.visibility = if (rearActive) View.VISIBLE else View.GONE
        navOverlay.visibility = if (showNav) View.VISIBLE else View.GONE
        centerContent.visibility = if (!rearActive && !showNav) View.VISIBLE else View.GONE
    }

    private fun createColumnCard(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(6), dp(6), dp(6), dp(6))
    }

    private fun makeCircularCameraContainer(): FrameLayout = FrameLayout(this).apply {
        setBackgroundColor(Color.BLACK)
        clipToOutline = true
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                val size = minOf(view.width, view.height)
                val l = (view.width - size) / 2
                val t = (view.height - size) / 2
                outline.setOval(l, t, l + size, t + size)
            }
        }
    }

    private fun makeCameraStatusBadge(): TextView = TextView(this).apply {
        setTextColor(Color.WHITE)
        setBackgroundColor(Color.argb(175, 10, 14, 22))
        gravity = Gravity.CENTER
        textSize = 10f
        maxLines = 2
        setPadding(dp(6), dp(4), dp(6), dp(6))
    }

    private fun cardBgDrawable(fill: Int, border: Int, radiusDp: Float): GradientDrawable =
        GradientDrawable().apply {
            setColor(fill)
            cornerRadius = dp(radiusDp)
            setStroke(dp(1), border)
        }

    // -----------------------------------------------------------------------
    // Dynamic Theme, Effective Schedule & UiScale Application
    // -----------------------------------------------------------------------
    private fun applyThemeAndLabels() {
        val theme = effectiveTheme()
        lastRenderedTheme = theme
        val pal = DriveModeTheme.palette(theme, settings.driveMode)
        val lang = settings.language
        val scale = settings.uiScale

        rootBg.setBackgroundColor(pal.bg)
        topBar.layoutParams = (topBar.layoutParams as LinearLayout.LayoutParams).apply {
            height = dp((42f * scale.barHeightScale).toInt().coerceAtMost(60))
        }
        topBar.background = cardBgDrawable(pal.cardBg, pal.cardBorder, 10f)
        brandContainer.removeAllViews()
        brandContainer.addView(BrandAssetsHelper.createTopBarBrand(this, pal, scale))
        topStatusText.setTextColor(pal.textSecondary)

        leftCard.background = cardBgDrawable(pal.cardBg, pal.cardBorder, 14f)
        centerCard.background = cardBgDrawable(pal.cardBg, pal.cardBorder, 14f)
        rightCard.background = cardBgDrawable(pal.cardBg, pal.cardBorder, 14f)

        leftTitleText.setTextColor(pal.textPrimary)
        leftTitleText.textSize = sp(13.5f).coerceAtMost(18f)
        rightTitleText.setTextColor(pal.textPrimary)
        rightTitleText.textSize = sp(13.5f).coerceAtMost(18f)
        rightTitleText.text = Strings.speedTitle(lang)

        // Persistent nav toolbar colors
        val navPkgLabel = navEmbed.resolveLabel(settings.navPackage) ?: Strings.navTitle(lang)
        navToolbarTitle.text = navPkgLabel
        navToolbarTitle.setTextColor(pal.textPrimary)
        navToolbarMenuBtn.text = Strings.navControlsBtn(lang)
        navToolbarMenuBtn.setTextColor(pal.modeAccent)
        navToolbarMenuBtn.background = cardBgDrawable(Color.TRANSPARENT, pal.modeAccent, 8f)
        navToolbarCloseBtn.text = Strings.navCloseMapBtn(lang)
        navToolbarCloseBtn.setTextColor(pal.alertRed)
        navToolbarCloseBtn.background = cardBgDrawable(Color.TRANSPARENT, pal.alertRed, 8f)
        rearCamHeaderLabel.text = Strings.cameraRearOverlay(lang)

        // Left widget selector bar
        leftWidgetChipBar.layoutParams = (leftWidgetChipBar.layoutParams as LinearLayout.LayoutParams).apply {
            height = dp((34f * scale.barHeightScale).toInt().coerceAtMost(50))
        }
        val chipMaxSp = (11f * scale.textScale).toInt().coerceIn(9, 15)
        for ((w, chip) in leftWidgetChips) {
            chip.text = Strings.leftWidgetName(lang, w)
            TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(chip, 8, chipMaxSp, 1, TypedValue.COMPLEX_UNIT_SP)
            val sel = settings.leftWidget == w
            chip.setTextColor(if (sel) Color.BLACK else pal.textSecondary)
            chip.background = if (sel) cardBgDrawable(pal.modeAccent, pal.modeAccent, 7f) else null
        }

        // Gear bar
        gearBar.layoutParams = (gearBar.layoutParams as LinearLayout.LayoutParams).apply {
            height = dp((34f * scale.barHeightScale).toInt().coerceAtMost(50))
        }
        for ((_, tv) in gearViews) {
            tv.textSize = sp(14f).coerceAtMost(19f)
        }

        // Bottom dock
        bottomDock.layoutParams = (bottomDock.layoutParams as LinearLayout.LayoutParams).apply {
            height = dp((48f * scale.barHeightScale).toInt().coerceAtMost(66))
        }
        bottomDock.background = cardBgDrawable(pal.cardBg, pal.cardBorder, 12f)
        val dockMaxSp = (11.5f * scale.textScale).toInt().coerceIn(9, 16)
        for ((tab, btn) in dockButtons) {
            btn.text = Strings.tabLabel(lang, tab)
            TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(btn, 8, dockMaxSp, 1, TypedValue.COMPLEX_UNIT_SP)
            val active = activeTab == tab
            btn.setTextColor(if (active) Color.BLACK else pal.textSecondary)
            btn.background = if (active) cardBgDrawable(pal.modeAccent, pal.modeAccent, 9f) else null
        }

        leftGauge.appTheme = theme
        leftGauge.driveMode = settings.driveMode
        leftGauge.gaugeStyle = settings.gaugeStyle
        leftGauge.uiScale = scale
        leftGauge.regenLabel = Strings.regen(lang)
        leftGauge.noDataLabel = Strings.noData(lang)

        rightGauge.appTheme = theme
        rightGauge.driveMode = settings.driveMode
        rightGauge.gaugeStyle = settings.gaugeStyle
        rightGauge.uiScale = scale
        rightGauge.regenLabel = Strings.regen(lang)
        rightGauge.noDataLabel = Strings.noData(lang)

        updateTopStatus()
        updateCenterOverlaysVisibility()
    }

    private fun renderLeftWidget() {
        val lang = settings.language
        val pal = DriveModeTheme.palette(effectiveTheme(), settings.driveMode)
        leftTitleText.text = Strings.leftWidgetName(lang, settings.leftWidget)

        for ((w, chip) in leftWidgetChips) {
            val sel = settings.leftWidget == w
            chip.setTextColor(if (sel) Color.BLACK else pal.textSecondary)
            chip.background = if (sel) cardBgDrawable(pal.modeAccent, pal.modeAccent, 7f) else null
        }

        when (settings.leftWidget) {
            LeftWidget.PEDAL -> {
                leftGauge.kind = GaugeView.Kind.PEDAL
                leftGauge.maxValue = 100f
                leftGauge.tickCount = 100
                leftGauge.unitLabel = "%"
            }
            LeftWidget.CHARGE -> {
                leftGauge.kind = GaugeView.Kind.CHARGE
                leftGauge.maxValue = 100f
                leftGauge.tickCount = 100
                leftGauge.unitLabel = "%"
            }
            LeftWidget.CLOCK -> {
                leftGauge.kind = GaugeView.Kind.CLOCK
                leftGauge.maxValue = 100f
                leftGauge.tickCount = 60
                leftGauge.unitLabel = ""
                leftGauge.noDataLabel = SimpleDateFormat("HH:mm", Locale.US).format(Date())
                leftGauge.subtitle = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
            }
            LeftWidget.COMPASS -> {
                leftGauge.kind = GaugeView.Kind.COMPASS
                leftGauge.maxValue = 360f
                leftGauge.tickCount = 72
                leftGauge.unitLabel = "°"
            }
        }
        leftGauge.invalidate()
    }

    private fun updateTopStatus() {
        val clock = SimpleDateFormat("HH:mm", Locale.US).format(Date())
        val temp = snapshot.outsideTempC?.let { String.format(Locale.US, "%.0f°C", it) } ?: "--°C"
        val gps = if (snapshot.gpsLocked) "GPS OK" else "GPS --"
        val vhal = if (snapshot.vhalConnected) "VHAL OK" else "VHAL --"
        val chgMark = if (snapshot.isCharging == true) " ⚡" else ""
        val batt = snapshot.batteryPercent?.let { "${it.toInt()}%$chgMark" } ?: "--%"
        val sched = when (settings.themeScheduleMode) {
            ThemeScheduleMode.MANUAL -> ""
            ThemeScheduleMode.TIME -> " • T:${effectiveTheme().name}"
            ThemeScheduleMode.GPS_SUN -> " • SUN:${effectiveTheme().name}"
        }
        topStatusText.text = "$clock • $temp • ${snapshot.networkLabel} • $gps • $vhal • $batt$sched"
    }

    // -----------------------------------------------------------------------
    // Telemetry & Alerts Binding (Strictly Real Data — Zero Simulation)
    // -----------------------------------------------------------------------
    private fun applyTelemetry() {
        val theme = effectiveTheme()
        if (lastRenderedTheme != null && theme != lastRenderedTheme) {
            applyThemeAndLabels()
        }
        val pal = DriveModeTheme.palette(theme, settings.driveMode)
        val lang = settings.language

        // Right Gauge: Speed
        val spd = snapshot.speedKmh
        rightGauge.value = spd
        rightGauge.unitLabel = if (spd == null) Strings.noData(lang) else "km/h (${snapshot.speedSource})"
        rightGauge.alertThreshold = settings.speedAlertThreshold.toFloat()
        val spdAlert = settings.speedAlertEnabled && spd != null && spd > settings.speedAlertThreshold
        rightGauge.alertActive = spdAlert
        rightGauge.alertPillText = if (spdAlert) Strings.speedLimit(lang, settings.speedAlertThreshold) else null
        rightGauge.invalidate()

        // Gear Bar
        for ((g, tv) in gearViews) {
            val selected = snapshot.gear == g
            tv.setTextColor(if (selected) pal.modeAccent else pal.textSecondary)
            tv.background = if (selected) cardBgDrawable(Color.TRANSPARENT, pal.modeAccent, 8f) else null
        }

        // Left Gauge according to selected widget
        val pwrAlert = settings.pedalAlertEnabled && snapshot.powerKw != null && snapshot.powerKw >= settings.pedalAlertKw
        when (settings.leftWidget) {
            LeftWidget.PEDAL -> {
                val kw = snapshot.powerKw
                val regen = kw != null && kw < -0.5f
                val absKw = kw?.let { abs(it) }
                leftGauge.value = snapshot.pedalPercent ?: absKw?.let { ((it / settings.maxMotorPowerKw) * 100f).coerceIn(0f, 100f) }
                leftGauge.regenActive = regen
                leftGauge.subtitle = if (kw == null) Strings.noData(lang) else String.format(Locale.US, "%.1f kW", kw)
                leftGauge.alertActive = pwrAlert
                leftGauge.alertPillText = if (pwrAlert) Strings.powerLimit(lang, settings.pedalAlertKw) else null
            }
            LeftWidget.CHARGE -> {
                leftGauge.value = snapshot.batteryPercent
                leftGauge.regenActive = snapshot.isCharging == true
                leftGauge.alertActive = false
                leftGauge.alertPillText = null
                val rngTxt = snapshot.rangeKm?.let { "${it.toInt()} km" } ?: Strings.noData(lang)
                val chgTxt = when {
                    snapshot.chargePowerKw != null && snapshot.chargePowerKw > 0.1f ->
                        String.format(Locale.US, " • ⚡ %.1f kW", snapshot.chargePowerKw)
                    snapshot.isCharging == true -> " • ⚡"
                    else -> ""
                }
                leftGauge.subtitle = rngTxt + chgTxt
            }
            LeftWidget.CLOCK -> {
                leftGauge.value = null
                leftGauge.regenActive = false
                leftGauge.alertActive = false
                leftGauge.alertPillText = null
                leftGauge.noDataLabel = SimpleDateFormat("HH:mm", Locale.US).format(Date())
                leftGauge.subtitle = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
            }
            LeftWidget.COMPASS -> {
                leftGauge.value = snapshot.bearingDeg
                leftGauge.regenActive = false
                leftGauge.alertActive = false
                leftGauge.alertPillText = null
                leftGauge.subtitle = if (snapshot.bearingDeg != null) "GPS" else Strings.noData(lang)
            }
        }
        leftGauge.invalidate()

        // Audio Chimes (cooldown-throttled)
        val tpmsAlert = isAnyTireOutOfRange()
        alertAudio.updateState(AlertAudioPlayer.AlertKind.SPEED, spdAlert, settings.audioAlertsEnabled)
        alertAudio.updateState(AlertAudioPlayer.AlertKind.PEDAL, pwrAlert, settings.audioAlertsEnabled)
        alertAudio.updateState(AlertAudioPlayer.AlertKind.TPMS, tpmsAlert, settings.audioAlertsEnabled)

        // Camera Priority: Manual CAM tab > Rear (R) > Turn Signal Left/Right > Off
        updateCenterOverlaysVisibility()
        if (activeTab == CenterTab.CAM) {
            leftCamContainer.visibility = View.GONE
            rightCamContainer.visibility = View.GONE
            leftGauge.visibility = View.VISIBLE
            rightGauge.visibility = View.VISIBLE
            currentCamMode = CamOverlayMode.MANUAL
        } else {
            val desiredCam = when {
                settings.rearCamOnReverse && snapshot.gear == GearState.R -> CamOverlayMode.REAR
                snapshot.turnSignal == TurnSignal.LEFT -> CamOverlayMode.LEFT
                snapshot.turnSignal == TurnSignal.RIGHT -> CamOverlayMode.RIGHT
                else -> CamOverlayMode.NONE
            }
            if (desiredCam != currentCamMode) {
                currentCamMode = desiredCam
                when (desiredCam) {
                    CamOverlayMode.REAR -> {
                        leftCamContainer.visibility = View.GONE
                        rightCamContainer.visibility = View.GONE
                        leftGauge.visibility = View.VISIBLE
                        rightGauge.visibility = View.VISIBLE
                        camController.startPreview(SideCameraController.Slot.REAR, rearCamView, settings.cameraRearId)
                    }
                    CamOverlayMode.LEFT -> {
                        leftGauge.visibility = View.GONE
                        leftCamContainer.visibility = View.VISIBLE
                        rightCamContainer.visibility = View.GONE
                        rightGauge.visibility = View.VISIBLE
                        camController.startPreview(SideCameraController.Slot.LEFT, leftCamView, settings.cameraLeftId)
                    }
                    CamOverlayMode.RIGHT -> {
                        rightGauge.visibility = View.GONE
                        rightCamContainer.visibility = View.VISIBLE
                        leftCamContainer.visibility = View.GONE
                        leftGauge.visibility = View.VISIBLE
                        camController.startPreview(SideCameraController.Slot.RIGHT, rightCamView, settings.cameraRightId)
                    }
                    CamOverlayMode.NONE, CamOverlayMode.MANUAL -> {
                        camController.stop()
                        leftCamContainer.visibility = View.GONE
                        rightCamContainer.visibility = View.GONE
                        leftGauge.visibility = View.VISIBLE
                        rightGauge.visibility = View.VISIBLE
                    }
                }
            }
        }

        // Refresh live TPMS tab when values or config change
        if (activeTab == CenterTab.TPMS && sleepOverlay == null) {
            val key = "${snapshot.tireFlKpa}|${snapshot.tireFrKpa}|${snapshot.tireRlKpa}|${snapshot.tireRrKpa}|${settings.tpmsUnit}|${settings.tpmsMinKpa}|${settings.tpmsMaxKpa}"
            if (key != lastTpmsKey) {
                renderCenterTab()
            }
        }

        // Refresh live TRIP tab ~1 Hz
        if (activeTab == CenterTab.TRIP && sleepOverlay == null) {
            val now = System.currentTimeMillis()
            if (now - lastTripRefreshMs >= 1000L) {
                lastTripRefreshMs = now
                renderCenterTab()
            }
        }

        updateTopStatus()
        updateSleepOverlayClock()
    }

    private fun isAnyTireOutOfRange(): Boolean {
        val tires = listOfNotNull(snapshot.tireFlKpa, snapshot.tireFrKpa, snapshot.tireRlKpa, snapshot.tireRrKpa)
        return tires.any { it < settings.tpmsMinKpa || it > settings.tpmsMaxKpa }
    }

    // -----------------------------------------------------------------------
    // Center Panel Views
    // -----------------------------------------------------------------------
    private fun renderCenterTab() {
        updateCenterOverlaysVisibility()
        centerContent.removeAllViews()
        tripPowerChart = null
        if (activeTab != CenterTab.CAM) manualCamStatusView = null

        val view: View = when (activeTab) {
            CenterTab.SETTINGS -> buildSettingsView()
            CenterTab.NAV -> buildNavView()
            CenterTab.CAM -> buildCameraView()
            CenterTab.TRIP -> buildTripView()
            CenterTab.TPMS -> buildTpmsView()
            CenterTab.ALERTS -> buildDiagnosticsView()
            CenterTab.MUSIC -> buildMusicControlView()
            CenterTab.PHOTOS -> buildPhotosView()
            CenterTab.SLEEP -> View(this)
        }
        centerContent.addView(
            view,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
    }

    // -----------------------------------------------------------------------
    // Settings Tab (all SettingsStore v3 controls)
    // -----------------------------------------------------------------------
    private fun buildSettingsView(): View {
        val pal = DriveModeTheme.palette(effectiveTheme(), settings.driveMode)
        val lang = settings.language
        val scroll = ScrollView(this)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            setPadding(sdp(8), sdp(4), sdp(8), sdp(12))
        }
        col.addView(TextView(this).apply {
            text = Strings.settingsHeader(lang)
            textSize = sp(18f).coerceAtMost(24f)
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(pal.textPrimary)
            gravity = Gravity.CENTER
            setPadding(0, sdp(2), 0, sdp(8))
        })

        // 1. Language
        col.addView(makeToggleRow(
            Strings.langLabel(lang),
            "العربية" to (lang == Language.AR),
            "English" to (lang == Language.EN)
        ) { pickFirst ->
            settings.language = if (pickFirst) Language.AR else Language.EN
            applyThemeAndLabels()
            renderLeftWidget()
            renderCenterTab()
        })

        // 2. Manual Theme
        col.addView(makeToggleRow(
            Strings.themeLabel(lang),
            Strings.night(lang) to (settings.appTheme == AppTheme.NIGHT),
            Strings.day(lang) to (settings.appTheme == AppTheme.DAY)
        ) { pickFirst ->
            settings.appTheme = if (pickFirst) AppTheme.NIGHT else AppTheme.DAY
            applyThemeAndLabels()
            renderCenterTab()
        })

        // 3. Auto Theme Schedule
        col.addView(makeMultiOptionRow(
            title = Strings.themeScheduleLabel(lang),
            items = ThemeScheduleMode.values().toList(),
            selected = settings.themeScheduleMode,
            labelOf = { Strings.scheduleModeLabel(lang, it) },
            accentOf = { pal.modeAccent },
            onSelect = { mode ->
                settings.themeScheduleMode = mode
                applyThemeAndLabels()
                renderCenterTab()
            }
        ))

        if (settings.themeScheduleMode == ThemeScheduleMode.TIME || settings.themeScheduleMode == ThemeScheduleMode.GPS_SUN) {
            col.addView(makeValueStepperRow(
                Strings.dayHourLabel(lang),
                String.format(Locale.US, "%02d:00", settings.dayStartHour),
                onMinus = {
                    settings.dayStartHour = (settings.dayStartHour + 23) % 24
                    applyThemeAndLabels()
                    renderCenterTab()
                },
                onPlus = {
                    settings.dayStartHour = (settings.dayStartHour + 1) % 24
                    applyThemeAndLabels()
                    renderCenterTab()
                }
            ))
            col.addView(makeValueStepperRow(
                Strings.nightHourLabel(lang),
                String.format(Locale.US, "%02d:00", settings.nightStartHour),
                onMinus = {
                    settings.nightStartHour = (settings.nightStartHour + 23) % 24
                    applyThemeAndLabels()
                    renderCenterTab()
                },
                onPlus = {
                    settings.nightStartHour = (settings.nightStartHour + 1) % 24
                    applyThemeAndLabels()
                    renderCenterTab()
                }
            ))
            val sunWin = SunSchedule.describeSunWindow(snapshot.latitude, snapshot.longitude)
            if (settings.themeScheduleMode == ThemeScheduleMode.GPS_SUN) {
                col.addView(TextView(this).apply {
                    text = if (sunWin != null) "GPS Sun window: $sunWin" else "Waiting for GPS lock (clock fallback active)"
                    textSize = sp(11f)
                    setTextColor(pal.textSecondary)
                    gravity = Gravity.CENTER
                    setPadding(0, 0, 0, sdp(6))
                })
            }
        }

        // 4. Gauge Mode
        col.addView(makeToggleRow(
            Strings.gaugeModeLabel(lang),
            Strings.digital(lang) to (settings.gaugeStyle == GaugeStyle.DIGITAL),
            Strings.numeric(lang) to (settings.gaugeStyle == GaugeStyle.NUMERIC)
        ) { pickFirst ->
            settings.gaugeStyle = if (pickFirst) GaugeStyle.DIGITAL else GaugeStyle.NUMERIC
            applyThemeAndLabels()
            renderCenterTab()
        })

        // 5. Text & Icon Size
        col.addView(makeMultiOptionRow(
            title = Strings.uiScaleLabel(lang),
            items = UiScale.values().toList(),
            selected = settings.uiScale,
            labelOf = { Strings.uiScaleOptionLabel(lang, it) },
            accentOf = { pal.modeAccent },
            onSelect = { newScale ->
                settings.uiScale = newScale
                applyThemeAndLabels()
                renderLeftWidget()
                renderCenterTab()
            }
        ))

        // 6. Drive Mode
        col.addView(makeMultiOptionRow(
            title = Strings.driveModeLabelTitle(lang),
            items = DriveMode.values().toList(),
            selected = settings.driveMode,
            labelOf = { Strings.driveModeLabel(lang, it) },
            accentOf = { DriveModeTheme.accentFor(it) },
            onSelect = { mode ->
                settings.driveMode = mode
                applyThemeAndLabels()
                renderCenterTab()
            }
        ))

        // 7. Default Start Tab
        col.addView(makeActionRow(
            Strings.startTabLabel(lang),
            Strings.tabLabel(lang, settings.defaultStartTab)
        ) { showStartTabPicker() })

        // 8. Speed Alert
        col.addView(makeStepperAlertRow(
            Strings.speedAlertLabel(lang),
            "${settings.speedAlertThreshold} km/h",
            settings.speedAlertEnabled,
            onMinus = {
                settings.speedAlertThreshold -= 5
                applyTelemetry()
                renderCenterTab()
            },
            onPlus = {
                settings.speedAlertThreshold += 5
                applyTelemetry()
                renderCenterTab()
            },
            onToggle = {
                settings.speedAlertEnabled = !settings.speedAlertEnabled
                applyTelemetry()
                renderCenterTab()
            }
        ))

        // 9. Pedal Alert
        col.addView(makeStepperAlertRow(
            Strings.pedalAlertLabel(lang),
            "${settings.pedalAlertKw} kW",
            settings.pedalAlertEnabled,
            onMinus = {
                settings.pedalAlertKw -= 5
                applyTelemetry()
                renderCenterTab()
            },
            onPlus = {
                settings.pedalAlertKw += 5
                applyTelemetry()
                renderCenterTab()
            },
            onToggle = {
                settings.pedalAlertEnabled = !settings.pedalAlertEnabled
                applyTelemetry()
                renderCenterTab()
            }
        ))

        // 10. Audio Chimes
        col.addView(makeToggleRow(
            Strings.audioAlertLabel(lang),
            Strings.on(lang) to settings.audioAlertsEnabled,
            Strings.off(lang) to !settings.audioAlertsEnabled
        ) { pickFirst ->
            settings.audioAlertsEnabled = pickFirst
            renderCenterTab()
        })

        // 11. TPMS Unit & Thresholds
        col.addView(makeMultiOptionRow(
            title = Strings.tpmsUnitLabel(lang),
            items = TpmsUnit.values().toList(),
            selected = settings.tpmsUnit,
            labelOf = { it.suffix },
            accentOf = { pal.modeAccent },
            onSelect = { u ->
                settings.tpmsUnit = u
                renderCenterTab()
            }
        ))
        col.addView(makeValueStepperRow(
            Strings.tpmsMinLabel(lang),
            "${settings.tpmsMinKpa} kPa",
            onMinus = { settings.tpmsMinKpa -= 5; renderCenterTab() },
            onPlus = { settings.tpmsMinKpa += 5; renderCenterTab() }
        ))
        col.addView(makeValueStepperRow(
            Strings.tpmsMaxLabel(lang),
            "${settings.tpmsMaxKpa} kPa",
            onMinus = { settings.tpmsMaxKpa -= 5; renderCenterTab() },
            onPlus = { settings.tpmsMaxKpa += 5; renderCenterTab() }
        ))

        // 12. Stale Timeout & Max Motor Power
        col.addView(makeValueStepperRow(
            Strings.staleTimeoutLabel(lang),
            "${settings.staleTimeoutSec} s",
            onMinus = { settings.staleTimeoutSec -= 1; renderCenterTab() },
            onPlus = { settings.staleTimeoutSec += 1; renderCenterTab() }
        ))
        col.addView(makeValueStepperRow(
            Strings.maxPowerLabel(lang),
            "${settings.maxMotorPowerKw} kW",
            onMinus = { settings.maxMotorPowerKw -= 10; applyTelemetry(); renderCenterTab() },
            onPlus = { settings.maxMotorPowerKw += 10; applyTelemetry(); renderCenterTab() }
        ))

        // 13. Nav App Picker
        val currentNavName = navEmbed.resolveLabel(settings.navPackage) ?: Strings.chooseApp(lang)
        col.addView(makeActionRow(Strings.navAppLabel(lang), currentNavName) { showNavAppPicker() })

        // 14. Camera Slots & Auto Reverse
        col.addView(makeToggleRow(
            Strings.rearOnRevLabel(lang),
            Strings.on(lang) to settings.rearCamOnReverse,
            Strings.off(lang) to !settings.rearCamOnReverse
        ) { pickFirst ->
            settings.rearCamOnReverse = pickFirst
            applyTelemetry()
            renderCenterTab()
        })
        col.addView(makeCamSlotsCard(lang, pal))

        // 15. Settings Backup (Export / Import)
        col.addView(makeDualButtonRow(
            Strings.backupLabel(lang),
            Strings.exportBtn(lang) to {
                val res = SettingsBackupManager.export(this, settings)
                val msg = res.fold(
                    onSuccess = { path -> if (lang == Language.AR) "تم التصدير: $path" else "Exported: $path" },
                    onFailure = { e -> "Error: ${e.message}" }
                )
                Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
            },
            Strings.importBtn(lang) to {
                val res = SettingsBackupManager.import(this, settings)
                val msg = res.fold(
                    onSuccess = { path ->
                        applyThemeAndLabels()
                        renderLeftWidget()
                        renderCenterTab()
                        applyTelemetry()
                        if (lang == Language.AR) "تم الاستيراد: $path" else "Imported: $path"
                    },
                    onFailure = { e -> "Error: ${e.message}" }
                )
                Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
            }
        ))

        // 16. Diagnostic Tools (VHAL Map + Crash Log)
        col.addView(makeDualButtonRow(
            Strings.toolsLabel(lang),
            Strings.vhalMapBtn(lang) to {
                VhalMappingDialog.show(this, repo, lang) { renderCenterTab() }
            },
            Strings.crashLogBtn(lang) to { showCrashLogDialog() }
        ))

        scroll.addView(col)
        return scroll
    }

    private fun makeCamSlotsCard(lang: Language, pal: com.chery.eq7.launcher.model.Palette): LinearLayout {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBgDrawable(pal.cardBg, pal.cardBorder, 10f)
            setPadding(sdp(10), sdp(7), sdp(10), sdp(7))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                setMargins(0, 0, 0, sdp(6))
            }
        }
        card.addView(TextView(this).apply {
            text = Strings.camSlotsLabel(lang)
            textSize = sp(13f)
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(pal.textPrimary)
            setPadding(0, 0, 0, sdp(6))
        })
        val row = LinearLayout(this).apply {
            orientation = if (settings.uiScale.ordinal >= UiScale.XLARGE.ordinal) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
        }
        fun slotBtn(label: String, curId: String?, onPick: () -> Unit): TextView = TextView(this).apply {
            text = "$label: ${curId ?: Strings.autoDefault(lang)}"
            textSize = sp(11.5f).coerceAtMost(15f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(pal.modeAccent)
            setPadding(sdp(8), sdp(6), sdp(8), sdp(6))
            background = cardBgDrawable(Color.TRANSPARENT, pal.modeAccent, 8f)
            setOnClickListener { onPick() }
        }
        val bL = slotBtn(Strings.camLeftLabel(lang), settings.cameraLeftId) {
            showCameraPicker(Strings.camLeftLabel(lang)) { settings.cameraLeftId = it; renderCenterTab() }
        }
        val bR = slotBtn(Strings.camRightLabel(lang), settings.cameraRightId) {
            showCameraPicker(Strings.camRightLabel(lang)) { settings.cameraRightId = it; renderCenterTab() }
        }
        val bB = slotBtn(Strings.camRearLabel(lang), settings.cameraRearId) {
            showCameraPicker(Strings.camRearLabel(lang)) { settings.cameraRearId = it; renderCenterTab() }
        }
        if (settings.uiScale.ordinal >= UiScale.XLARGE.ordinal) {
            for (b in listOf(bL, bR, bB)) {
                row.addView(b, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = sdp(4)
                })
            }
        } else {
            listOf(bL, bR, bB).forEachIndexed { i, b ->
                row.addView(b, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (i > 0) marginStart = sdp(5)
                })
            }
        }
        card.addView(row)
        return card
    }

    private fun showCameraPicker(title: String, onPicked: (String?) -> Unit) {
        val infos = camController.listCameraInfos()
        val labels = mutableListOf(Strings.autoDefault(settings.language))
        val ids = mutableListOf<String?>(null)
        for (info in infos) {
            labels.add(info.label)
            ids.add(info.id)
        }
        AlertDialog.Builder(this)
            .setTitle("${Strings.camSlotsLabel(settings.language)} — $title")
            .setItems(labels.toTypedArray()) { _, which -> onPicked(ids[which]) }
            .setNegativeButton(Strings.close(settings.language), null)
            .show()
    }

    private fun showStartTabPicker() {
        val tabs = CenterTab.values().filter { it != CenterTab.SLEEP }
        val labels = tabs.map { Strings.tabLabel(settings.language, it) }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(Strings.startTabLabel(settings.language))
            .setItems(labels) { _, which ->
                settings.defaultStartTab = tabs[which]
                renderCenterTab()
            }
            .setNegativeButton(Strings.close(settings.language), null)
            .show()
    }

    private fun makeActionRow(title: String, buttonText: String, onClick: () -> Unit): LinearLayout {
        val pal = DriveModeTheme.palette(effectiveTheme(), settings.driveMode)
        val stackVertical = settings.uiScale == UiScale.LARGEST
        val row = LinearLayout(this).apply {
            orientation = if (stackVertical) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = cardBgDrawable(pal.cardBg, pal.cardBorder, 10f)
            setPadding(sdp(10), sdp(7), sdp(10), sdp(7))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                setMargins(0, 0, 0, sdp(6))
            }
        }
        val titleTv = TextView(this).apply {
            text = title
            textSize = sp(13f)
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(pal.textPrimary)
        }
        val btnTv = TextView(this).apply {
            text = buttonText
            textSize = sp(12f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(pal.modeAccent)
            setPadding(sdp(12), sdp(6), sdp(12), sdp(6))
            background = cardBgDrawable(Color.TRANSPARENT, pal.modeAccent, 8f)
            setOnClickListener { onClick() }
        }
        if (stackVertical) {
            row.addView(titleTv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = sdp(6)
            })
            row.addView(btnTv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        } else {
            row.addView(titleTv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(btnTv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        return row
    }

    private fun makeDualButtonRow(
        title: String,
        first: Pair<String, () -> Unit>,
        second: Pair<String, () -> Unit>
    ): LinearLayout {
        val pal = DriveModeTheme.palette(effectiveTheme(), settings.driveMode)
        val stackVertical = settings.uiScale == UiScale.LARGEST
        val row = LinearLayout(this).apply {
            orientation = if (stackVertical) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = cardBgDrawable(pal.cardBg, pal.cardBorder, 10f)
            setPadding(sdp(10), sdp(7), sdp(10), sdp(7))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                setMargins(0, 0, 0, sdp(6))
            }
        }
        val titleTv = TextView(this).apply {
            text = title
            textSize = sp(13f)
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(pal.textPrimary)
        }
        fun pill(label: String, action: () -> Unit) = TextView(this).apply {
            text = label
            textSize = sp(11.5f).coerceAtMost(15f)
            maxLines = 1
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(pal.modeAccent)
            setPadding(sdp(12), sdp(6), sdp(12), sdp(6))
            background = cardBgDrawable(Color.TRANSPARENT, pal.modeAccent, 8f)
            setOnClickListener { action() }
        }
        val btns = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            gravity = Gravity.CENTER
        }
        if (stackVertical) {
            row.addView(titleTv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = sdp(6)
            })
            btns.addView(pill(first.first, first.second), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            btns.addView(pill(second.first, second.second), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = sdp(6)
            })
            row.addView(btns, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        } else {
            row.addView(titleTv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            btns.addView(pill(first.first, first.second))
            btns.addView(pill(second.first, second.second), LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                marginStart = sdp(6)
            })
            row.addView(btns)
        }
        return row
    }

    private fun <T> makeMultiOptionRow(
        title: String,
        items: List<T>,
        selected: T,
        labelOf: (T) -> String,
        accentOf: (T) -> Int,
        onSelect: (T) -> Unit
    ): LinearLayout {
        val pal = DriveModeTheme.palette(effectiveTheme(), settings.driveMode)
        val useTwoByTwo = items.size == 4 && settings.uiScale.ordinal >= UiScale.XLARGE.ordinal
        val pillHeightPx = dp((32f * settings.uiScale.barHeightScale).toInt())
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBgDrawable(pal.cardBg, pal.cardBorder, 10f)
            setPadding(sdp(10), sdp(7), sdp(10), sdp(7))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                setMargins(0, 0, 0, sdp(6))
            }
        }
        card.addView(TextView(this).apply {
            text = title
            textSize = sp(13f)
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(pal.textPrimary)
            setPadding(0, 0, 0, sdp(6))
        })

        fun makePill(item: T): TextView {
            val active = item == selected
            val accent = accentOf(item)
            return TextView(this).apply {
                text = labelOf(item)
                maxLines = 1
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setPadding(sdp(6), sdp(2), sdp(6), sdp(2))
                val maxSp = (11.5f * settings.uiScale.textScale).toInt().coerceIn(10, 17)
                TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(this, 9, maxSp, 1, TypedValue.COMPLEX_UNIT_SP)
                setTextColor(if (active) Color.BLACK else pal.textSecondary)
                background = cardBgDrawable(
                    if (active) accent else Color.TRANSPARENT,
                    if (active) accent else pal.cardBorder,
                    8f
                )
                setOnClickListener { onSelect(item) }
            }
        }

        if (useTwoByTwo) {
            val rows = items.chunked(2)
            for ((rIdx, chunk) in rows.withIndex()) {
                val r = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutDirection = View.LAYOUT_DIRECTION_LTR
                }
                for ((iIdx, item) in chunk.withIndex()) {
                    r.addView(makePill(item), LinearLayout.LayoutParams(0, pillHeightPx, 1f).apply {
                        if (iIdx > 0) marginStart = sdp(6)
                    })
                }
                card.addView(r, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    if (rIdx > 0) topMargin = sdp(6)
                })
            }
        } else {
            val r = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutDirection = View.LAYOUT_DIRECTION_LTR
            }
            for ((idx, item) in items.withIndex()) {
                r.addView(makePill(item), LinearLayout.LayoutParams(0, pillHeightPx, 1f).apply {
                    if (idx > 0) marginStart = sdp(5)
                })
            }
            card.addView(r, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        return card
    }

    private fun makeToggleRow(
        title: String,
        leftOpt: Pair<String, Boolean>,
        rightOpt: Pair<String, Boolean>,
        onPick: (Boolean) -> Unit
    ): LinearLayout {
        val pal = DriveModeTheme.palette(effectiveTheme(), settings.driveMode)
        val stackVertical = settings.uiScale == UiScale.LARGEST
        val row = LinearLayout(this).apply {
            orientation = if (stackVertical) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = cardBgDrawable(pal.cardBg, pal.cardBorder, 10f)
            setPadding(sdp(10), sdp(7), sdp(10), sdp(7))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                setMargins(0, 0, 0, sdp(6))
            }
        }
        val titleTv = TextView(this).apply {
            text = title
            textSize = sp(13f)
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(pal.textPrimary)
        }
        fun pill(label: String, selected: Boolean, isFirst: Boolean): TextView = TextView(this).apply {
            text = label
            textSize = sp(12f)
            maxLines = 1
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(sdp(14), sdp(6), sdp(14), sdp(6))
            setTextColor(if (selected) Color.BLACK else pal.textSecondary)
            background = cardBgDrawable(
                if (selected) pal.modeAccent else Color.TRANSPARENT,
                if (selected) pal.modeAccent else pal.cardBorder,
                8f
            )
            setOnClickListener { onPick(isFirst) }
        }
        val pills = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            gravity = Gravity.CENTER
        }
        if (stackVertical) {
            row.addView(titleTv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = sdp(6)
            })
            pills.addView(pill(leftOpt.first, leftOpt.second, true), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            pills.addView(pill(rightOpt.first, rightOpt.second, false), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = sdp(6)
            })
            row.addView(pills, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        } else {
            row.addView(titleTv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            pills.addView(pill(leftOpt.first, leftOpt.second, true))
            pills.addView(pill(rightOpt.first, rightOpt.second, false), LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                marginStart = sdp(6)
            })
            row.addView(pills)
        }
        return row
    }

    private fun makeValueStepperRow(
        title: String,
        valueText: String,
        onMinus: () -> Unit,
        onPlus: () -> Unit
    ): LinearLayout {
        val pal = DriveModeTheme.palette(effectiveTheme(), settings.driveMode)
        val stackVertical = settings.uiScale.ordinal >= UiScale.XLARGE.ordinal
        val row = LinearLayout(this).apply {
            orientation = if (stackVertical) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = cardBgDrawable(pal.cardBg, pal.cardBorder, 10f)
            setPadding(sdp(10), sdp(7), sdp(10), sdp(7))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                setMargins(0, 0, 0, sdp(6))
            }
        }
        val titleTv = TextView(this).apply {
            text = title
            textSize = sp(13f)
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(pal.textPrimary)
        }
        fun stepBtn(sym: String, action: () -> Unit) = TextView(this).apply {
            text = sym
            textSize = sp(15f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(pal.textPrimary)
            background = cardBgDrawable(Color.TRANSPARENT, pal.cardBorder, 8f)
            setPadding(sdp(12), sdp(4), sdp(12), sdp(4))
            setOnClickListener { action() }
        }
        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            gravity = Gravity.CENTER_VERTICAL
        }
        controls.addView(stepBtn("-") { onMinus() })
        controls.addView(TextView(this).apply {
            text = valueText
            textSize = sp(13f)
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(pal.textPrimary)
            setPadding(sdp(10), 0, sdp(10), 0)
        })
        controls.addView(stepBtn("+") { onPlus() })

        if (stackVertical) {
            row.addView(titleTv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = sdp(6)
            })
            row.addView(controls, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                gravity = Gravity.CENTER_HORIZONTAL
            })
        } else {
            row.addView(titleTv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(controls)
        }
        return row
    }

    private fun makeStepperAlertRow(
        title: String,
        valueText: String,
        enabled: Boolean,
        onMinus: () -> Unit,
        onPlus: () -> Unit,
        onToggle: () -> Unit
    ): LinearLayout {
        val pal = DriveModeTheme.palette(effectiveTheme(), settings.driveMode)
        val lang = settings.language
        val stackVertical = settings.uiScale.ordinal >= UiScale.XLARGE.ordinal
        val row = LinearLayout(this).apply {
            orientation = if (stackVertical) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = cardBgDrawable(pal.cardBg, pal.cardBorder, 10f)
            setPadding(sdp(10), sdp(7), sdp(10), sdp(7))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                setMargins(0, 0, 0, sdp(6))
            }
        }
        val titleTv = TextView(this).apply {
            text = title
            textSize = sp(13f)
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(pal.textPrimary)
        }
        fun stepBtn(sym: String, action: () -> Unit) = TextView(this).apply {
            text = sym
            textSize = sp(15f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(pal.textPrimary)
            background = cardBgDrawable(Color.TRANSPARENT, pal.cardBorder, 8f)
            setPadding(sdp(12), sdp(4), sdp(12), sdp(4))
            setOnClickListener { action() }
        }
        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            gravity = Gravity.CENTER_VERTICAL
        }
        controls.addView(stepBtn("-") { onMinus() })
        controls.addView(TextView(this).apply {
            text = valueText
            textSize = sp(13f)
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(pal.textPrimary)
            setPadding(sdp(10), 0, sdp(10), 0)
        })
        controls.addView(stepBtn("+") { onPlus() })
        controls.addView(TextView(this).apply {
            text = if (enabled) Strings.on(lang) else Strings.off(lang)
            textSize = sp(11f)
            maxLines = 1
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(if (enabled) Color.BLACK else pal.textSecondary)
            background = cardBgDrawable(
                if (enabled) pal.modeAccent else Color.TRANSPARENT,
                if (enabled) pal.modeAccent else pal.cardBorder,
                8f
            )
            setPadding(sdp(10), sdp(5), sdp(10), sdp(5))
            setOnClickListener { onToggle() }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            marginStart = sdp(8)
        })

        if (stackVertical) {
            row.addView(titleTv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = sdp(6)
            })
            row.addView(controls, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                gravity = Gravity.CENTER_HORIZONTAL
            })
        } else {
            row.addView(titleTv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(controls)
        }
        return row
    }

    // -----------------------------------------------------------------------
    // Navigation Tab (Persistent ActivityView / Freeform Fallback)
    // -----------------------------------------------------------------------
    private fun buildNavView(): View {
        val pal = DriveModeTheme.palette(effectiveTheme(), settings.driveMode)
        val lang = settings.language
        val scroll = ScrollView(this)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(sdp(10), sdp(8), sdp(10), sdp(10))
        }
        val pkg = settings.navPackage
        val selectedLabel = navEmbed.resolveLabel(pkg)

        col.addView(
            BrandAssetsHelper.createBackdropHeaderCard(
                this, pal, R.drawable.nav_3d_bg,
                Strings.navTitle(lang), selectedLabel ?: pkg,
                settings.uiScale, 102
            )
        )

        col.addView(TextView(this).apply {
            text = if (selectedLabel != null) "$selectedLabel ($pkg)" else Strings.navNotSelected(lang)
            textSize = sp(12.5f)
            setTextColor(pal.textSecondary)
            gravity = Gravity.CENTER
            setPadding(sdp(4), sdp(6), sdp(4), sdp(8))
        })

        val statusOut = TextView(this).apply {
            textSize = sp(11f)
            setTextColor(pal.modeAccent)
            gravity = Gravity.CENTER
            setPadding(0, sdp(6), 0, sdp(6))
        }

        val btnRow = LinearLayout(this).apply {
            orientation = if (settings.uiScale == UiScale.LARGEST) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        btnRow.addView(Button(this).apply {
            text = Strings.chooseApp(lang)
            textSize = sp(12f).coerceAtMost(15f)
            setOnClickListener { showNavAppPicker() }
        })
        if (pkg != null) {
            btnRow.addView(Button(this).apply {
                text = Strings.navEmbedBtn(lang)
                textSize = sp(12f).coerceAtMost(15f)
                setOnClickListener {
                    navMenuRequested = false
                    val msg = navEmbed.embedOrLaunch(pkg, persistentNavHost)
                    statusOut.text = msg
                    applyThemeAndLabels()
                    updateCenterOverlaysVisibility()
                }
            })
        }
        col.addView(btnRow)
        col.addView(statusOut)
        col.addView(TextView(this).apply {
            text = Strings.navAdbHint(lang)
            textSize = sp(10f)
            typeface = Typeface.MONOSPACE
            setTextColor(pal.textSecondary)
            setPadding(sdp(8), sdp(8), sdp(8), sdp(4))
        })
        scroll.addView(col)
        return scroll
    }

    private fun showNavAppPicker() {
        val all = navEmbed.listAllLaunchableApps()
        if (all.isEmpty()) {
            Toast.makeText(this, "No launchable apps found", Toast.LENGTH_SHORT).show()
            return
        }
        val labels = all.map {
            val tag = if (it.isKnownNav) "[NAV] " else ""
            "$tag${it.label}  (${it.packageName})"
        }.toTypedArray()

        AlertDialog.Builder(this)
            .setTitle(Strings.navAppLabel(settings.language))
            .setItems(labels) { _, which ->
                settings.navPackage = all[which].packageName
                navMenuRequested = true
                applyThemeAndLabels()
                renderCenterTab()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    // -----------------------------------------------------------------------
    // Camera Tab (Manual Left / Right / Rear preview + Probe)
    // -----------------------------------------------------------------------
    private fun buildCameraView(): View {
        val pal = DriveModeTheme.palette(effectiveTheme(), settings.driveMode)
        val lang = settings.language
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(sdp(10), sdp(8), sdp(10), sdp(8))
        }
        val tv = TextureView(this)
        val status = TextView(this).apply {
            text = Strings.cameraNoSignal(lang)
            textSize = sp(11.5f)
            gravity = Gravity.CENTER
            setTextColor(pal.textSecondary)
            setPadding(0, sdp(5), 0, sdp(5))
        }
        manualCamStatusView = status

        // Quick camera slot pills
        val slotRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, sdp(6))
        }
        fun slotBtn(label: String, camId: String?, slot: SideCameraController.Slot) = TextView(this).apply {
            text = "$label (${camId ?: Strings.autoDefault(lang)})"
            textSize = sp(11f).coerceAtMost(14.5f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(pal.modeAccent)
            setPadding(sdp(8), sdp(6), sdp(8), sdp(6))
            background = cardBgDrawable(Color.TRANSPARENT, pal.modeAccent, 8f)
            setOnClickListener {
                camController.startPreview(SideCameraController.Slot.MANUAL, tv, camId)
                status.text = "CAM ${slot.name} | IDs: ${camController.listCameraIds()} | V4L2: ${camController.probeV4l2Nodes()}"
            }
        }
        listOf(
            Triple(Strings.camLeftLabel(lang), settings.cameraLeftId, SideCameraController.Slot.LEFT),
            Triple(Strings.camRightLabel(lang), settings.cameraRightId, SideCameraController.Slot.RIGHT),
            Triple(Strings.camRearLabel(lang), settings.cameraRearId, SideCameraController.Slot.REAR)
        ).forEachIndexed { idx, (lbl, id, slot) ->
            slotRow.addView(slotBtn(lbl, id, slot), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                if (idx > 0) marginStart = sdp(5)
            })
        }
        col.addView(slotRow)

        val frame = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            addView(tv, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }
        col.addView(frame, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        col.addView(status)

        val btnRow = LinearLayout(this).apply {
            orientation = if (settings.uiScale == UiScale.LARGEST) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        btnRow.addView(Button(this).apply {
            text = Strings.grantCamPerm(lang)
            textSize = sp(11.5f).coerceAtMost(15f)
            setOnClickListener { requestNeededPermissions() }
        })
        btnRow.addView(Button(this).apply {
            text = "STOP"
            textSize = sp(11.5f).coerceAtMost(15f)
            setOnClickListener {
                camController.stop()
                status.text = Strings.cameraNoSignal(lang)
            }
        })
        col.addView(btnRow)
        return col
    }

    // -----------------------------------------------------------------------
    // Trip A/B Tab (TripTracker + PowerHistoryChartView + Archive History)
    // -----------------------------------------------------------------------
    private fun buildTripView(): View {
        val theme = effectiveTheme()
        val pal = DriveModeTheme.palette(theme, settings.driveMode)
        val lang = settings.language
        val slot = if (settings.activeTripSlot == "B") "B" else "A"
        val stats = repo.tripTracker.statsFor(slot)

        val scroll = ScrollView(this)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(sdp(10), sdp(6), sdp(10), sdp(10))
        }
        col.addView(
            BrandAssetsHelper.createBackdropHeaderCard(
                this, pal, R.drawable.car_trip_energy,
                Strings.tripTitle(lang),
                snapshot.batteryPercent?.let { "${it.toInt()}% • ${snapshot.rangeKm?.toInt() ?: "--"} km" }
                    ?: if (snapshot.vhalConnected) "VHAL CONNECTED" else Strings.waitCar(lang),
                settings.uiScale, 84
            )
        )

        // Trip A / B Selector Pills
        val slotRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            setPadding(0, 0, 0, sdp(6))
        }
        for (s in listOf("A", "B")) {
            val active = slot == s
            slotRow.addView(TextView(this).apply {
                text = "TRIP $s"
                textSize = sp(12f)
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setPadding(0, sdp(6), 0, sdp(6))
                setTextColor(if (active) Color.BLACK else pal.textSecondary)
                background = cardBgDrawable(if (active) pal.modeAccent else Color.TRANSPARENT, if (active) pal.modeAccent else pal.cardBorder, 8f)
                setOnClickListener {
                    settings.activeTripSlot = s
                    renderCenterTab()
                }
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                if (s == "B") marginStart = sdp(6)
            })
        }
        col.addView(slotRow)

        // Live Power History Chart
        val chart = PowerHistoryChartView(this).apply {
            samples = repo.tripTracker.powerHistory()
            appTheme = theme
            driveMode = settings.driveMode
            emptyLabel = Strings.tripChartEmpty(lang)
        }
        tripPowerChart = chart
        col.addView(chart, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(102)).apply {
            bottomMargin = sdp(6)
        })

        // Live Trip Stats Rows
        val rows = mutableListOf(
            "Distance" to String.format(Locale.US, "%.2f km", stats.distanceKm),
            "Elapsed" to Strings.formatDuration(stats.elapsedSec),
            "Avg / Max Speed" to "${stats.avgSpeedKmh?.let { String.format(Locale.US, "%.1f", it) } ?: "--"} / ${String.format(Locale.US, "%.1f", stats.maxSpeedKmh)} km/h",
            "Consumed / Regen" to String.format(Locale.US, "%.2f / %.2f kWh", stats.energyConsumedKwh, stats.energyRegenKwh),
            "Efficiency" to (stats.efficiencyKwhPer100Km?.let { String.format(Locale.US, "%.1f kWh/100km", it) } ?: "--"),
            "Speed (${snapshot.speedSource})" to (snapshot.speedKmh?.let { String.format(Locale.US, "%.1f km/h", it) } ?: "--"),
            "Live Power" to (snapshot.powerKw?.let { String.format(Locale.US, "%.2f kW", it) } ?: "--")
        )
        snapshot.odometerKm?.let { rows.add("Odometer" to String.format(Locale.US, "%.0f km", it)) }
        snapshot.hvVoltageV?.let { rows.add("HV Voltage" to String.format(Locale.US, "%.1f V", it)) }
        snapshot.hvCurrentA?.let { rows.add("HV Current" to String.format(Locale.US, "%.1f A", it)) }
        snapshot.batteryTempC?.let { rows.add("Battery Temp" to String.format(Locale.US, "%.1f °C", it)) }
        snapshot.batteryCapacityKwh?.let { rows.add("Pack Capacity" to String.format(Locale.US, "%.1f kWh", it)) }

        for ((k, v) in rows) {
            val r = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutDirection = View.LAYOUT_DIRECTION_LTR
                background = cardBgDrawable(pal.cardBg, pal.cardBorder, 9f)
                setPadding(sdp(12), sdp(7), sdp(12), sdp(7))
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    setMargins(0, 0, 0, sdp(4))
                }
            }
            r.addView(TextView(this).apply {
                text = k
                textSize = sp(12f)
                setTextColor(pal.textSecondary)
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            r.addView(TextView(this).apply {
                text = v
                textSize = sp(12f)
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(pal.textPrimary)
            })
            col.addView(r)
        }

        val btnRow = LinearLayout(this).apply {
            orientation = if (settings.uiScale == UiScale.LARGEST) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, sdp(4), 0, 0)
        }
        btnRow.addView(Button(this).apply {
            text = Strings.tripReset(lang)
            textSize = sp(11.5f).coerceAtMost(15f)
            setOnClickListener {
                AlertDialog.Builder(this@MainActivity)
                    .setTitle("TRIP $slot — ${Strings.tripReset(lang)}")
                    .setMessage(if (lang == Language.AR) "حفظ هذه الرحلة في السجل ثم تصفير العداد؟" else "Archive this trip to history and reset counters?")
                    .setPositiveButton("OK") { _, _ ->
                        repo.tripTracker.reset(slot, true)
                        renderCenterTab()
                    }
                    .setNegativeButton(Strings.close(lang), null)
                    .show()
            }
        })
        btnRow.addView(Button(this).apply {
            text = Strings.tripHistory(lang)
            textSize = sp(11.5f).coerceAtMost(15f)
            setOnClickListener { showTripHistoryDialog() }
        })
        col.addView(btnRow)

        scroll.addView(col)
        return scroll
    }

    private fun showTripHistoryDialog() {
        val lang = settings.language
        val records = repo.tripTracker.loadHistory()
        val msg = if (records.isEmpty()) {
            if (lang == Language.AR) "لا توجد رحلات محفوظة بعد." else "No archived trips yet."
        } else {
            val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
            records.joinToString("\n\n") { rec ->
                val eff = rec.efficiencyKwhPer100?.let { String.format(Locale.US, "%.1f kWh/100km", it) } ?: "--"
                val avg = rec.avgSpeedKmh?.let { String.format(Locale.US, "%.1f", it) } ?: "--"
                "${fmt.format(Date(rec.timestampMs))} [TRIP ${rec.slot}]\n" +
                    String.format(Locale.US, "%.2f km | %s | Avg %s / Max %.1f km/h\nUsed %.2f kWh | Regen %.2f kWh | %s",
                        rec.distanceKm, Strings.formatDuration(rec.elapsedSec), avg, rec.maxSpeedKmh,
                        rec.consumedKwh, rec.regenKwh, eff)
            }
        }
        AlertDialog.Builder(this)
            .setTitle(Strings.tripHistory(lang))
            .setMessage(msg)
            .setPositiveButton(Strings.close(lang), null)
            .setNeutralButton(Strings.clear(lang)) { _, _ ->
                repo.tripTracker.clearHistory()
            }
            .show()
    }

    // -----------------------------------------------------------------------
    // TPMS Tab (Real Tire Pressures + Unit Toggle + Range Status)
    // -----------------------------------------------------------------------
    private fun buildTpmsView(): View {
        val theme = effectiveTheme()
        val pal = DriveModeTheme.palette(theme, settings.driveMode)
        val lang = settings.language
        lastTpmsKey = "${snapshot.tireFlKpa}|${snapshot.tireFrKpa}|${snapshot.tireRlKpa}|${snapshot.tireRrKpa}|${settings.tpmsUnit}|${settings.tpmsMinKpa}|${settings.tpmsMaxKpa}"

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(sdp(10), sdp(6), sdp(10), sdp(8))
        }
        col.addView(TextView(this).apply {
            text = Strings.tpmsTitle(lang)
            textSize = sp(16f).coerceAtMost(21f)
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(pal.textPrimary)
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, sdp(4))
        })

        val anyTire = listOfNotNull(snapshot.tireFlKpa, snapshot.tireFrKpa, snapshot.tireRlKpa, snapshot.tireRrKpa).isNotEmpty()
        val alert = isAnyTireOutOfRange()
        col.addView(TextView(this).apply {
            text = when {
                alert -> Strings.tpmsAlertMsg(lang)
                anyTire -> "${Strings.tpmsOkMsg(lang)} (${settings.tpmsMinKpa}–${settings.tpmsMaxKpa} kPa)"
                else -> Strings.tpmsWaitingMsg(lang)
            }
            textSize = sp(11.5f)
            gravity = Gravity.CENTER
            setTextColor(if (alert) pal.alertRed else if (anyTire) pal.regenGreen else pal.textSecondary)
            setPadding(0, 0, 0, sdp(6))
        })

        col.addView(
            BrandAssetsHelper.buildTpmsCarView(
                this, pal, theme, snapshot, settings.uiScale,
                settings.tpmsUnit, settings.tpmsMinKpa, settings.tpmsMaxKpa
            ),
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        )

        // Quick unit pills
        val uRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            gravity = Gravity.CENTER
            setPadding(0, sdp(6), 0, 0)
        }
        TpmsUnit.values().forEachIndexed { idx, u ->
            val sel = settings.tpmsUnit == u
            uRow.addView(TextView(this).apply {
                text = u.suffix
                textSize = sp(11.5f)
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setPadding(0, sdp(6), 0, sdp(6))
                setTextColor(if (sel) Color.BLACK else pal.textSecondary)
                background = cardBgDrawable(if (sel) pal.modeAccent else Color.TRANSPARENT, if (sel) pal.modeAccent else pal.cardBorder, 8f)
                setOnClickListener {
                    settings.tpmsUnit = u
                    renderCenterTab()
                }
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                if (idx > 0) marginStart = sdp(6)
            })
        }
        col.addView(uRow)
        return col
    }

    // -----------------------------------------------------------------------
    // Diagnostics / VHAL Tab
    // -----------------------------------------------------------------------
    private fun buildDiagnosticsView(): View {
        val pal = DriveModeTheme.palette(effectiveTheme(), settings.driveMode)
        val lang = settings.language
        val vendorRules = VhalMappingConfig.activeVendorCount(repo.vhalMapping)

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(sdp(10), sdp(6), sdp(10), sdp(8))
        }
        if (settings.uiScale != UiScale.LARGEST) {
            col.addView(
                BrandAssetsHelper.createBackdropHeaderCard(
                    this, pal, R.drawable.car_diagnostics_xray,
                    Strings.diagTitle(lang),
                    "${snapshot.rawStatusMessage} • Vendor Rules: $vendorRules",
                    settings.uiScale, 76
                )
            )
        }

        val liveSummary = buildString {
            appendLine("Status: ${snapshot.rawStatusMessage}")
            appendLine("Vendor mapping rules active: $vendorRules")
            val extras = listOfNotNull(
                snapshot.driveModeRaw?.let { "DriveMode=$it" },
                snapshot.regenLevelRaw?.let { "Regen=$it" },
                snapshot.batteryTempC?.let { "BattTemp=${it}C" },
                snapshot.hvVoltageV?.let { "HV=${it}V" },
                snapshot.hvCurrentA?.let { "Curr=${it}A" },
                snapshot.odometerKm?.let { "Odo=${it}km" },
                snapshot.doorsOpenMask?.let { "DoorsMask=0x${it.toString(16)}" },
                snapshot.isCharging?.let { "Charging=$it" },
                snapshot.chargePowerKw?.let { "Chg=${it}kW" }
            )
            if (extras.isNotEmpty()) appendLine("Vendor live: ${extras.joinToString(" | ")}")
            if (lastVhalDump.isNotBlank()) {
                appendLine()
                append(lastVhalDump)
            }
        }

        val dumpTv = TextView(this).apply {
            text = liveSummary
            textSize = sp(10f)
            typeface = Typeface.MONOSPACE
            setTextColor(pal.textPrimary)
            setPadding(sdp(8), sdp(8), sdp(8), sdp(8))
        }

        val btnRow = LinearLayout(this).apply {
            orientation = if (settings.uiScale == UiScale.LARGEST) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, sdp(4))
        }
        btnRow.addView(Button(this).apply {
            text = Strings.scanVhal(lang)
            textSize = sp(11f).coerceAtMost(14f)
            setOnClickListener {
                if (scanningVhal) return@setOnClickListener
                scanningVhal = true
                dumpTv.text = if (lang == Language.AR) "جارٍ فحص خصائص VHAL..." else "Scanning VHAL properties..."
                Thread {
                    val result = VhalScanner.scanAllProperties(repo.carApi)
                    runOnUiThread {
                        scanningVhal = false
                        lastVhalDump = result
                        dumpTv.text = result
                    }
                }.start()
            }
        })
        btnRow.addView(Button(this).apply {
            text = Strings.saveVhal(lang)
            textSize = sp(11f).coerceAtMost(14f)
            setOnClickListener {
                val path = VhalScanner.exportToFile(this@MainActivity, dumpTv.text.toString())
                Toast.makeText(this@MainActivity, path, Toast.LENGTH_LONG).show()
            }
        })
        col.addView(btnRow)

        val btnRow2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, sdp(4))
        }
        btnRow2.addView(Button(this).apply {
            text = Strings.vhalMapBtn(lang)
            textSize = sp(11f).coerceAtMost(14f)
            setOnClickListener { VhalMappingDialog.show(this@MainActivity, repo, lang) { renderCenterTab() } }
        })
        btnRow2.addView(Button(this).apply {
            text = Strings.crashLogBtn(lang)
            textSize = sp(11f).coerceAtMost(14f)
            setOnClickListener { showCrashLogDialog() }
        })
        col.addView(btnRow2)

        val sv = ScrollView(this).apply {
            background = cardBgDrawable(pal.cardBg, pal.cardBorder, 8f)
            addView(dumpTv)
        }
        col.addView(sv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        return col
    }

    private fun showCrashLogDialog() {
        val lang = settings.language
        val text = CrashLogger.readLog(this).ifBlank {
            if (lang == Language.AR) "لا توجد أخطاء مسجلة." else "No crashes logged."
        }
        val path = CrashLogger.logFilePath(this)
        AlertDialog.Builder(this)
            .setTitle(Strings.crashLogBtn(lang))
            .setMessage("Path: $path\n\n$text")
            .setPositiveButton(Strings.close(lang), null)
            .setNeutralButton(Strings.clear(lang)) { _, _ -> CrashLogger.clearLog(this) }
            .show()
    }

    // -----------------------------------------------------------------------
    // Music Tab (Real MediaSession Metadata & Controls)
    // -----------------------------------------------------------------------
    private fun buildMusicControlView(): View {
        val pal = DriveModeTheme.palette(effectiveTheme(), settings.driveMode)
        val lang = settings.language
        val track = mediaControl.currentTrack()
        lastMusicRefreshKey = "${track.listenerEnabled}|${track.activeSessionCount}|${track.isPlaying}|${track.title}|${track.artist}|${track.packageName}"

        val scroll = ScrollView(this)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(sdp(12), sdp(10), sdp(12), sdp(12))
        }
        col.addView(TextView(this).apply {
            text = Strings.musicTitle(lang)
            textSize = sp(16f).coerceAtMost(21f)
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(pal.textPrimary)
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, sdp(8))
        })

        // Album Art Card
        val artFrame = FrameLayout(this).apply {
            background = cardBgDrawable(pal.cardBg, pal.cardBorder, 14f)
            clipToOutline = true
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, dp(14f))
                }
            }
        }
        val artView = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            if (track.albumArt != null) {
                setImageBitmap(track.albumArt)
            } else {
                setImageResource(R.drawable.ic_chery_emblem)
                scaleType = ImageView.ScaleType.FIT_CENTER
                setColorFilter(pal.modeAccent)
                val p = dp(24)
                setPadding(p, p, p, p)
            }
        }
        artFrame.addView(artView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        col.addView(artFrame, LinearLayout.LayoutParams(dp(118), dp(118)).apply {
            bottomMargin = sdp(10)
        })

        col.addView(TextView(this).apply {
            text = track.title ?: Strings.musicNoSession(lang)
            textSize = sp(15f).coerceAtMost(20f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            setTextColor(pal.textPrimary)
        })
        col.addView(TextView(this).apply {
            val sub = listOfNotNull(track.artist, track.album).joinToString(" • ")
            text = if (sub.isNotBlank()) sub else (track.appLabel ?: "")
            textSize = sp(12.5f).coerceAtMost(16f)
            gravity = Gravity.CENTER
            maxLines = 2
            setTextColor(pal.textSecondary)
            setPadding(0, sdp(4), 0, sdp(4))
        })
        col.addView(TextView(this).apply {
            val stateStr = if (track.activeSessionCount > 0) {
                if (track.isPlaying) Strings.musicPlaying(lang) else Strings.musicPaused(lang)
            } else ""
            text = listOfNotNull(track.appLabel, stateStr.ifBlank { null }).joinToString(" • ")
            textSize = sp(11f)
            setTextColor(if (track.isPlaying) pal.regenGreen else pal.textSecondary)
            setPadding(0, 0, 0, sdp(10))
        })

        val row = LinearLayout(this).apply {
            orientation = if (settings.uiScale.ordinal >= UiScale.XLARGE.ordinal) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        fun mediaBtn(label: String, action: () -> Unit) = Button(this).apply {
            text = label
            textSize = sp(11.5f).coerceAtMost(15f)
            setOnClickListener {
                action()
                uiHandler.postDelayed({ if (activeTab == CenterTab.MUSIC) renderCenterTab() }, 350L)
            }
        }
        row.addView(mediaBtn("<< PREV") { mediaControl.previous() })
        row.addView(mediaBtn("PLAY / PAUSE") { mediaControl.playPause() })
        row.addView(mediaBtn("NEXT >>") { mediaControl.next() })
        col.addView(row)

        if (!track.listenerEnabled) {
            col.addView(Button(this).apply {
                text = Strings.enableMediaListener(lang)
                textSize = sp(11.5f).coerceAtMost(15f)
                setOnClickListener { mediaControl.openListenerSettings() }
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = sdp(10)
            })
        }

        scroll.addView(col)
        return scroll
    }

    // -----------------------------------------------------------------------
    // Photos & Wallpaper Picker Tab
    // -----------------------------------------------------------------------
    private fun buildPhotosView(): View {
        val pal = DriveModeTheme.palette(effectiveTheme(), settings.driveMode)
        val lang = settings.language
        val scroll = ScrollView(this)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(sdp(10), sdp(8), sdp(10), sdp(10))
        }

        val customBmp = decodeSafeBitmap(settings.photosWallpaperPath, 1024)
        if (customBmp != null) {
            val frame = FrameLayout(this).apply {
                background = cardBgDrawable(pal.cardBg, pal.cardBorder, 12f)
                clipToOutline = true
                outlineProvider = object : ViewOutlineProvider() {
                    override fun getOutline(view: View, outline: Outline) {
                        outline.setRoundRect(0, 0, view.width, view.height, dp(12f))
                    }
                }
            }
            frame.addView(ImageView(this).apply {
                setImageBitmap(customBmp)
                scaleType = ImageView.ScaleType.CENTER_CROP
            }, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            col.addView(frame, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(165)).apply {
                bottomMargin = sdp(8)
            })
        } else {
            col.addView(
                BrandAssetsHelper.createBackdropHeaderCard(
                    this, pal, R.drawable.car_hero_eq7,
                    Strings.photosTitle(lang), Strings.photosSubtitle(lang),
                    settings.uiScale, 165
                )
            )
        }

        col.addView(TextView(this).apply {
            text = Strings.photosSubtitle(lang)
            textSize = sp(11.5f)
            gravity = Gravity.CENTER
            setTextColor(pal.textSecondary)
            setPadding(sdp(4), 0, sdp(4), sdp(8))
        })

        val row1 = LinearLayout(this).apply {
            orientation = if (settings.uiScale == UiScale.LARGEST) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        row1.addView(Button(this).apply {
            text = Strings.pickPhotosBg(lang)
            textSize = sp(11.5f).coerceAtMost(14.5f)
            setOnClickListener { openImagePicker(REQ_PICK_PHOTOS_BG) }
        })
        row1.addView(Button(this).apply {
            text = Strings.pickSleepBg(lang)
            textSize = sp(11.5f).coerceAtMost(14.5f)
            setOnClickListener { openImagePicker(REQ_PICK_SLEEP_BG) }
        })
        col.addView(row1)

        val row2 = LinearLayout(this).apply {
            orientation = if (settings.uiScale == UiScale.LARGEST) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        row2.addView(Button(this).apply {
            text = Strings.openGallery(lang)
            textSize = sp(11.5f).coerceAtMost(14.5f)
            setOnClickListener { openSystemGallery() }
        })
        row2.addView(Button(this).apply {
            text = Strings.resetWallpapers(lang)
            textSize = sp(11.5f).coerceAtMost(14.5f)
            setOnClickListener {
                settings.photosWallpaperPath = null
                settings.sleepWallpaperPath = null
                renderCenterTab()
            }
        })
        col.addView(row2)

        scroll.addView(col)
        return scroll
    }

    private fun openImagePicker(reqCode: Int) {
        runCatching {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "image/*"
            }
            @Suppress("DEPRECATION")
            startActivityForResult(intent, reqCode)
        }.onFailure {
            runCatching {
                val fallback = Intent(Intent.ACTION_GET_CONTENT).apply {
                    type = "image/*"
                }
                @Suppress("DEPRECATION")
                startActivityForResult(fallback, reqCode)
            }.onFailure { e ->
                Toast.makeText(this, "No file picker available: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun openSystemGallery() {
        runCatching {
            val i = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_APP_GALLERY)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(i)
        }.onFailure {
            runCatching {
                val fallback = Intent(Intent.ACTION_VIEW).apply {
                    type = "image/*"
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                startActivity(fallback)
            }.onFailure {
                Toast.makeText(this, "Gallery app not found", Toast.LENGTH_SHORT).show()
            }
        }
    }

    // -----------------------------------------------------------------------
    // Sleep OLED Overlay (Custom Wallpaper + Live Clock + Battery %)
    // -----------------------------------------------------------------------
    private fun showSleepOverlay() {
        if (sleepOverlay != null) return
        val lang = settings.language
        val ov = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
        }
        val bgBmp = decodeSafeBitmap(settings.sleepWallpaperPath, 1280)
        if (bgBmp != null) {
            ov.addView(ImageView(this).apply {
                setImageBitmap(bgBmp)
                scaleType = ImageView.ScaleType.CENTER_CROP
                alpha = 0.28f
            }, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }
        val infoCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(24), dp(24), dp(24), dp(24))
        }
        sleepClockView = TextView(this).apply {
            textSize = 72f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setTextColor(Color.parseColor("#E6EEF8"))
            gravity = Gravity.CENTER
        }
        sleepDateView = TextView(this).apply {
            textSize = 18f
            setTextColor(Color.parseColor("#8CA0B8"))
            gravity = Gravity.CENTER
        }
        sleepBatteryView = TextView(this).apply {
            textSize = 20f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor("#00E676"))
            gravity = Gravity.CENTER
            setPadding(0, dp(10), 0, dp(18))
        }
        sleepHintView = TextView(this).apply {
            text = Strings.sleepTitle(lang)
            textSize = sp(15f).coerceAtMost(20f)
            setTextColor(Color.parseColor("#6E8299"))
            gravity = Gravity.CENTER
        }
        infoCol.addView(sleepClockView)
        infoCol.addView(sleepDateView)
        infoCol.addView(sleepBatteryView)
        infoCol.addView(sleepHintView)
        ov.addView(
            infoCol,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER)
        )
        ov.setOnClickListener {
            rootFrame.removeView(ov)
            sleepOverlay = null
            sleepClockView = null
            sleepDateView = null
            sleepBatteryView = null
            sleepHintView = null
            activeTab = settings.defaultStartTab
            applyThemeAndLabels()
            renderCenterTab()
            applyTelemetry()
        }
        sleepOverlay = ov
        rootFrame.addView(ov, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        updateSleepOverlayClock()
    }

    private fun updateSleepOverlayClock() {
        val ov = sleepOverlay ?: return
        if (ov.visibility != View.VISIBLE) return
        val now = Date()
        sleepClockView?.text = SimpleDateFormat("HH:mm", Locale.US).format(now)
        sleepDateView?.text = SimpleDateFormat("EEEE, yyyy-MM-dd", Locale.US).format(now)
        val battTxt = snapshot.batteryPercent?.let {
            val chg = if (snapshot.isCharging == true) " ⚡" else ""
            val rng = snapshot.rangeKm?.let { r -> " • ${r.toInt()} km" } ?: ""
            "${it.toInt()}%$chg$rng"
        } ?: ""
        sleepBatteryView?.text = battTxt
        sleepBatteryView?.visibility = if (battTxt.isBlank()) View.GONE else View.VISIBLE
        sleepHintView?.text = Strings.sleepTitle(settings.language)
    }

    private fun sp(base: Float): Float = base * settings.uiScale.textScale
    private fun sdp(base: Int): Int = dp((base * settings.uiScale.padScale).toInt())
    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
    private fun dp(v: Float): Float = v * resources.displayMetrics.density
}
