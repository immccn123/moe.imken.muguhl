package moe.imken.muguhl.services

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Point
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.service.quicksettings.TileService
import android.util.TypedValue
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.ImageView
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.widget.ImageViewCompat
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import moe.imken.muguhl.MainActivity
import moe.imken.muguhl.R
import moe.imken.muguhl.presets.Preset
import moe.imken.muguhl.presets.PresetManager
import moe.imken.muguhl.views.CoverOverlayView
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

class FloatWindowService : Service() {

    object OverlayState {
        private val _isServiceRunning = MutableLiveData(false)
        val isServiceRunning: LiveData<Boolean> get() = _isServiceRunning

        private val _isCoverVisible = MutableLiveData(false)
        val isCoverVisible: LiveData<Boolean> get() = _isCoverVisible

        private val _isPosLocked = MutableLiveData(false)
        val isPosLocked: LiveData<Boolean> get() = _isPosLocked

        private val _isSizeLocked = MutableLiveData(false)
        val isSizeLocked: LiveData<Boolean> get() = _isSizeLocked

        private val _currentPreset = MutableLiveData<Preset?>(null)
        val currentPreset: LiveData<Preset?> get() = _currentPreset

        val running: Boolean get() = _isServiceRunning.value == true
        val coverVisible: Boolean get() = _isCoverVisible.value == true
        val posLocked: Boolean get() = _isPosLocked.value == true
        val sizeLocked: Boolean get() = _isSizeLocked.value == true
        val fullyLocked: Boolean get() = posLocked && sizeLocked

        internal fun updateServiceRunning(value: Boolean) {
            _isServiceRunning.postValue(value)
        }

        internal fun updateCoverVisible(value: Boolean) {
            _isCoverVisible.postValue(value)
        }

        internal fun updateLocks(pos: Boolean, size: Boolean) {
            _isPosLocked.postValue(pos)
            _isSizeLocked.postValue(size)
        }

        internal fun updatePreset(preset: Preset?) {
            _currentPreset.postValue(preset)
        }

        fun syncFromStorage(context: Context) {
            val pm = PresetManager(context.applicationContext)
            _isPosLocked.postValue(pm.isPosLocked())
            _isSizeLocked.postValue(pm.isSizeLocked())
            _currentPreset.postValue(pm.getCurrentPreset())
        }
    }

    private lateinit var windowManager: WindowManager
    private lateinit var presetManager: PresetManager
    private lateinit var currentPreset: Preset

    private var coverRootView: View? = null
    private var coverSurfaceView: CoverOverlayView? = null
    private var coverParams: WindowManager.LayoutParams? = null
    private var coverVisible: Boolean = true
    private var inlineBarVisible: Boolean = true

    // Tiny corner handle attached strictly to the cover's top-right corner
    // Shown ONLY when cover is fully locked (1-tap unlock, long-press hide) or hidden (1-tap show)
    private var cornerHandleView: View? = null
    private var cornerHandleParams: WindowManager.LayoutParams? = null

    private var posLocked: Boolean = false
    private var sizeLocked: Boolean = false

    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = applicationContext.getSystemService(WINDOW_SERVICE) as WindowManager
        presetManager = PresetManager(applicationContext)

        currentPreset = presetManager.getCurrentPreset()
        posLocked = presetManager.isPosLocked()
        sizeLocked = presetManager.isSizeLocked()
        coverVisible = true
        inlineBarVisible = true

        createNotificationChannel()
        startForegroundInternal()

        OverlayState.updateServiceRunning(true)
        OverlayState.updatePreset(currentPreset)
        OverlayState.updateLocks(posLocked, sizeLocked)
        OverlayState.updateCoverVisible(coverVisible)

        if (Settings.canDrawOverlays(this)) {
            showCoverOverlay()
            syncCornerHandle()
        }
        requestTileUpdates()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }

        when (intent?.action) {
            ACTION_STOP -> {
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_TOGGLE_COVER -> {
                setCoverVisibleInternal(!coverVisible)
            }

            ACTION_SET_COVER_VISIBLE -> {
                val visible = intent.getBooleanExtra(EXTRA_VALUE, true)
                setCoverVisibleInternal(visible)
            }

            ACTION_SET_POS_LOCKED -> {
                val locked = intent.getBooleanExtra(EXTRA_VALUE, false)
                applyLocks(locked, sizeLocked)
            }

            ACTION_SET_SIZE_LOCKED -> {
                val locked = intent.getBooleanExtra(EXTRA_VALUE, false)
                applyLocks(posLocked, locked)
            }

            ACTION_TOGGLE_LOCK_ALL -> {
                val lockAll = !(posLocked && sizeLocked)
                applyLocks(lockAll, lockAll)
            }

            ACTION_SET_LOCK_ALL -> {
                val lockAll = intent.getBooleanExtra(EXTRA_VALUE, true)
                applyLocks(lockAll, lockAll)
            }

            ACTION_RELOAD_PRESET -> {
                reloadPresetInternal()
            }

            ACTION_START, null -> {
                if (!coverVisible) {
                    setCoverVisibleInternal(true)
                } else if (coverRootView == null) {
                    showCoverOverlay()
                    syncCornerHandle()
                }
            }
        }

        updateNotification()
        requestTileUpdates()
        return START_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        clampCoverToScreen()
        syncCornerHandle()
    }

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        removeCornerHandle()
        removeCoverOverlay()
        OverlayState.updateCoverVisible(false)
        OverlayState.updateServiceRunning(false)
        requestTileUpdates()
        super.onDestroy()
    }

    private fun overlayWindowType(): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
    }

    private fun dpToPx(dp: Float): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, dp, resources.displayMetrics)
            .roundToInt()

    private fun getScreenSize(): Pair<Int, Int> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = windowManager.currentWindowMetrics.bounds
            Pair(bounds.width(), bounds.height())
        } else {
            val size = Point()
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay.getRealSize(size)
            Pair(size.x, size.y)
        }
    }

    private fun clampCoverParams(lp: WindowManager.LayoutParams) {
        val (screenW, screenH) = getScreenSize()
        val minSizePx = dpToPx(48f)
        val maxW = max(minSizePx, screenW)
        val maxH = max(minSizePx, screenH)
        lp.width = lp.width.coerceIn(minSizePx, maxW)
        lp.height = lp.height.coerceIn(minSizePx, maxH)
        lp.x = lp.x.coerceIn(0, max(0, screenW - lp.width))
        lp.y = lp.y.coerceIn(0, max(0, screenH - lp.height))
    }

    private fun clampCoverToScreen() {
        val root = coverRootView ?: return
        val lp = coverParams ?: return
        val oldX = lp.x
        val oldY = lp.y
        val oldW = lp.width
        val oldH = lp.height
        clampCoverParams(lp)
        if (lp.x != oldX || lp.y != oldY || lp.width != oldW || lp.height != oldH) {
            try {
                windowManager.updateViewLayout(root, lp)
            } catch (_: IllegalArgumentException) {
            }
        }
    }

    private fun buildCoverFlags(): Int {
        return WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
    }

    private fun currentAlphaPercent(): Int =
        (Color.alpha(currentPreset.color) * 100f / 255f).roundToInt()

    private fun adjustCoverAlpha(deltaPercent: Int, persistNow: Boolean) {
        if (posLocked && sizeLocked) return
        val currentPct = currentAlphaPercent()
        val newPct = (currentPct + deltaPercent).coerceIn(MIN_ALPHA_PERCENT, 100)
        val newAlpha = (newPct * 255f / 100f).roundToInt().coerceIn(26, 255)
        val newColor = Color.argb(
            newAlpha,
            Color.red(currentPreset.color),
            Color.green(currentPreset.color),
            Color.blue(currentPreset.color)
        )
        if (newColor != currentPreset.color) {
            currentPreset = currentPreset.copy(color = newColor)
            coverSurfaceView?.coverColor = newColor
            updateInlineBarUI()
            OverlayState.updatePreset(currentPreset)
        }
        if (persistNow) {
            presetManager.updatePreset(currentPreset)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachRepeatStepControl(
        view: View,
        tapStepPercent: Int,
        holdStepPercent: Int
    ) {
        var repeating = false
        var dirty = false

        val repeatRunnable = object : Runnable {
            override fun run() {
                repeating = true
                dirty = true
                adjustCoverAlpha(holdStepPercent, persistNow = false)
                mainHandler.postDelayed(this, 60L)
            }
        }

        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    repeating = false
                    dirty = false
                    v.isPressed = true
                    mainHandler.removeCallbacks(repeatRunnable)
                    mainHandler.postDelayed(repeatRunnable, 320L)
                    true
                }

                MotionEvent.ACTION_UP -> {
                    v.isPressed = false
                    mainHandler.removeCallbacks(repeatRunnable)
                    if (!repeating) {
                        adjustCoverAlpha(tapStepPercent, persistNow = true)
                    } else if (dirty) {
                        presetManager.updatePreset(currentPreset)
                    }
                    true
                }

                MotionEvent.ACTION_CANCEL -> {
                    v.isPressed = false
                    mainHandler.removeCallbacks(repeatRunnable)
                    if (dirty) {
                        presetManager.updatePreset(currentPreset)
                    }
                    true
                }

                else -> false
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility", "RtlHardcoded", "InflateParams")
    private fun showCoverOverlay() {
        if (coverRootView != null) {
            updateCoverLayoutAndAppearance()
            return
        }

        val themedContext = ContextThemeWrapper(applicationContext, R.style.Theme_RhythmGameHiddenLane)
        val root = LayoutInflater.from(themedContext).inflate(R.layout.overlay_cover, null)
        val surface = root.findViewById<CoverOverlayView>(R.id.cover_surface).apply {
            coverColor = currentPreset.color
            posLocked = this@FloatWindowService.posLocked
            sizeLocked = this@FloatWindowService.sizeLocked
        }

        val btnAlphaDown = root.findViewById<View>(R.id.btn_inline_alpha_down)
        val btnAlphaUp = root.findViewById<View>(R.id.btn_inline_alpha_up)
        val btnHide = root.findViewById<View>(R.id.btn_inline_hide)
        val btnLockPos = root.findViewById<View>(R.id.btn_inline_lock_pos)
        val btnLockSize = root.findViewById<View>(R.id.btn_inline_lock_size)
        val btnLockAll = root.findViewById<View>(R.id.btn_inline_lock_all)
        val btnUnlock = root.findViewById<View>(R.id.btn_inline_unlock)

        attachRepeatStepControl(btnAlphaDown, tapStepPercent = -10, holdStepPercent = -2)
        attachRepeatStepControl(btnAlphaUp, tapStepPercent = 10, holdStepPercent = 2)

        btnHide.setOnClickListener {
            setCoverVisibleInternal(false)
            updateNotification()
            requestTileUpdates()
        }

        btnLockPos.setOnClickListener {
            applyLocks(!posLocked, sizeLocked)
            updateNotification()
            requestTileUpdates()
        }

        btnLockSize.setOnClickListener {
            applyLocks(posLocked, !sizeLocked)
            updateNotification()
            requestTileUpdates()
        }

        btnLockAll.setOnClickListener {
            applyLocks(true, true)
            updateNotification()
            requestTileUpdates()
        }

        btnUnlock.setOnClickListener {
            applyLocks(false, false)
            updateNotification()
            requestTileUpdates()
        }

        btnUnlock.setOnLongClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            setCoverVisibleInternal(false)
            updateNotification()
            requestTileUpdates()
            true
        }

        val minSizePx = dpToPx(48f)
        val params = WindowManager.LayoutParams(
            max(minSizePx, currentPreset.width),
            max(minSizePx, currentPreset.height),
            overlayWindowType(),
            buildCoverFlags(),
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.LEFT or Gravity.TOP
            x = currentPreset.x
            y = currentPreset.y
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        clampCoverParams(params)

        val touchSlop = ViewConfiguration.get(this).scaledTouchSlop
        var isResizing = false
        var startRawX = 0f
        var startRawY = 0f
        var startWinX = 0
        var startWinY = 0
        var startWidth = 0
        var startHeight = 0
        var hasChanged = false
        var movedBeyondSlop = false

        surface.setOnTouchListener { v, event ->
            if (posLocked && sizeLocked) return@setOnTouchListener false
            val lp = coverParams ?: return@setOnTouchListener false

            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startRawX = event.rawX
                    startRawY = event.rawY
                    startWinX = lp.x
                    startWinY = lp.y
                    startWidth = lp.width
                    startHeight = lp.height
                    hasChanged = false
                    movedBeyondSlop = false
                    isResizing = !sizeLocked && (v as CoverOverlayView).isInResizeRegion(event.x, event.y)
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    val rawDx = event.rawX - startRawX
                    val rawDy = event.rawY - startRawY
                    if (!movedBeyondSlop && (abs(rawDx) > touchSlop || abs(rawDy) > touchSlop)) {
                        movedBeyondSlop = true
                    }
                    val (screenW, screenH) = getScreenSize()
                    val dx = rawDx.roundToInt()
                    val dy = rawDy.roundToInt()
                    if (isResizing) {
                        if (!sizeLocked) {
                            val maxW = max(minSizePx, screenW - lp.x)
                            val maxH = max(minSizePx, screenH - lp.y)
                            val newW = (startWidth + dx).coerceIn(minSizePx, maxW)
                            val newH = (startHeight + dy).coerceIn(minSizePx, maxH)
                            if (newW != lp.width || newH != lp.height) {
                                lp.width = newW
                                lp.height = newH
                                windowManager.updateViewLayout(root, lp)
                                hasChanged = true
                            }
                        }
                    } else if (!posLocked && movedBeyondSlop) {
                        val maxX = max(0, screenW - lp.width)
                        val maxY = max(0, screenH - lp.height)
                        val newX = (startWinX + dx).coerceIn(0, maxX)
                        val newY = (startWinY + dy).coerceIn(0, maxY)
                        if (newX != lp.x || newY != lp.y) {
                            lp.x = newX
                            lp.y = newY
                            windowManager.updateViewLayout(root, lp)
                            hasChanged = true
                        }
                    }
                    true
                }

                MotionEvent.ACTION_UP -> {
                    val wasResize = isResizing
                    isResizing = false
                    if (hasChanged) {
                        currentPreset = currentPreset.copy(
                            x = lp.x,
                            y = lp.y,
                            width = lp.width,
                            height = lp.height
                        )
                        presetManager.updatePreset(currentPreset)
                        OverlayState.updatePreset(currentPreset)
                        hasChanged = false
                    } else if (!movedBeyondSlop && !wasResize) {
                        inlineBarVisible = !inlineBarVisible
                        updateInlineBarUI()
                    }
                    true
                }

                MotionEvent.ACTION_CANCEL -> {
                    isResizing = false
                    if (hasChanged) {
                        currentPreset = currentPreset.copy(
                            x = lp.x,
                            y = lp.y,
                            width = lp.width,
                            height = lp.height
                        )
                        presetManager.updatePreset(currentPreset)
                        OverlayState.updatePreset(currentPreset)
                        hasChanged = false
                    }
                    true
                }

                else -> false
            }
        }

        coverRootView = root
        coverSurfaceView = surface
        coverParams = params
        windowManager.addView(root, params)
        updateInlineBarUI()
    }

    private fun styleInlineToggleButton(button: ImageView, active: Boolean) {
        button.setBackgroundResource(
            if (active) R.drawable.bg_quick_ctrl_btn_active else R.drawable.bg_quick_ctrl_btn_inactive
        )
        val tint = if (active) Color.rgb(17, 17, 17) else Color.WHITE
        ImageViewCompat.setImageTintList(button, ColorStateList.valueOf(tint))
    }

    private fun updateInlineBarUI() {
        val root = coverRootView ?: return
        val barScroll = root.findViewById<View>(R.id.cover_inline_bar_scroll)
        val btnUnlock = root.findViewById<View>(R.id.btn_inline_unlock)
        val tvAlpha = root.findViewById<TextView>(R.id.tv_inline_alpha)
        val btnLockPos = root.findViewById<ImageView>(R.id.btn_inline_lock_pos)
        val btnLockSize = root.findViewById<ImageView>(R.id.btn_inline_lock_size)

        val allLocked = posLocked && sizeLocked
        barScroll.visibility = if (!allLocked && inlineBarVisible) View.VISIBLE else View.GONE
        btnUnlock.visibility = if (allLocked) View.VISIBLE else View.GONE
        tvAlpha.text = "${currentAlphaPercent()}%"

        styleInlineToggleButton(btnLockPos, posLocked)
        styleInlineToggleButton(btnLockSize, sizeLocked)
    }

    private fun removeCoverOverlay() {
        coverRootView?.let {
            try {
                windowManager.removeView(it)
            } catch (_: IllegalArgumentException) {
            }
        }
        coverRootView = null
        coverSurfaceView = null
        coverParams = null
    }

    private fun updateCoverLayoutAndAppearance() {
        val root = coverRootView ?: return
        val surface = coverSurfaceView ?: return
        val params = coverParams ?: return
        val minSizePx = dpToPx(48f)

        surface.coverColor = currentPreset.color
        surface.posLocked = posLocked
        surface.sizeLocked = sizeLocked

        params.flags = buildCoverFlags()
        params.x = currentPreset.x
        params.y = currentPreset.y
        params.width = max(minSizePx, currentPreset.width)
        params.height = max(minSizePx, currentPreset.height)
        clampCoverParams(params)

        updateInlineBarUI()

        try {
            windowManager.updateViewLayout(root, params)
        } catch (_: IllegalArgumentException) {
        }
    }

    /**
     * Shown ONLY when the cover itself is hidden, centered at the cover's previous position.
     * 1-tap restores cover visibility immediately.
     */
    @SuppressLint("RtlHardcoded", "InflateParams")
    private fun syncCornerHandle() {
        if (coverVisible) {
            removeCornerHandle()
            return
        }

        val handleSize = dpToPx(32f)
        val minSizePx = dpToPx(48f)
        val (screenW, screenH) = getScreenSize()
        val refX = coverParams?.x ?: currentPreset.x
        val refY = coverParams?.y ?: currentPreset.y
        val refW = coverParams?.width ?: currentPreset.width
        val refH = coverParams?.height ?: currentPreset.height
        val clampedRefW = refW.coerceIn(minSizePx, max(minSizePx, screenW))
        val clampedRefH = refH.coerceIn(minSizePx, max(minSizePx, screenH))
        val clampedRefX = refX.coerceIn(0, max(0, screenW - clampedRefW))
        val clampedRefY = refY.coerceIn(0, max(0, screenH - clampedRefH))

        val targetX = (clampedRefX + (clampedRefW - handleSize) / 2).coerceIn(0, max(0, screenW - handleSize))
        val targetY = (clampedRefY + (clampedRefH - handleSize) / 2).coerceIn(0, max(0, screenH - handleSize))

        if (cornerHandleView == null) {
            val themedContext = ContextThemeWrapper(applicationContext, R.style.Theme_RhythmGameHiddenLane)
            val view = LayoutInflater.from(themedContext).inflate(R.layout.overlay_corner_handle, null)

            val params = WindowManager.LayoutParams(
                handleSize,
                handleSize,
                overlayWindowType(),
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.LEFT or Gravity.TOP
                x = targetX
                y = targetY
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    layoutInDisplayCutoutMode =
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
            }

            view.setOnClickListener {
                setCoverVisibleInternal(true)
                updateNotification()
                requestTileUpdates()
            }

            cornerHandleView = view
            cornerHandleParams = params
            windowManager.addView(view, params)
        } else {
            val lp = cornerHandleParams!!
            if (lp.x != targetX || lp.y != targetY) {
                lp.x = targetX
                lp.y = targetY
                try {
                    windowManager.updateViewLayout(cornerHandleView, lp)
                } catch (_: IllegalArgumentException) {
                }
            }
        }

        val handleView = cornerHandleView ?: return
        val icon = handleView.findViewById<ImageView>(R.id.icon_corner_handle)
        icon.setImageResource(R.drawable.ic_visibility_24)
        handleView.alpha = 1f
    }

    private fun removeCornerHandle() {
        cornerHandleView?.let {
            try {
                windowManager.removeView(it)
            } catch (_: IllegalArgumentException) {
            }
        }
        cornerHandleView = null
        cornerHandleParams = null
    }

    private fun setCoverVisibleInternal(visible: Boolean) {
        coverVisible = visible
        if (visible) {
            showCoverOverlay()
            // Re-attach corner handle above the newly added cover window
            removeCornerHandle()
        } else {
            removeCoverOverlay()
        }
        OverlayState.updateCoverVisible(visible)
        syncCornerHandle()
    }

    private fun applyLocks(newPosLocked: Boolean, newSizeLocked: Boolean) {
        val wasAllLocked = posLocked && sizeLocked
        posLocked = newPosLocked
        sizeLocked = newSizeLocked
        val isAllLocked = posLocked && sizeLocked
        if (wasAllLocked && !isAllLocked) {
            inlineBarVisible = true
        }
        presetManager.setPosLocked(posLocked)
        presetManager.setSizeLocked(sizeLocked)
        OverlayState.updateLocks(posLocked, sizeLocked)
        updateCoverLayoutAndAppearance()
        syncCornerHandle()
    }

    private fun reloadPresetInternal() {
        currentPreset = presetManager.getCurrentPreset()
        OverlayState.updatePreset(currentPreset)
        if (coverVisible) {
            updateCoverLayoutAndAppearance()
        }
        syncCornerHandle()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notification_channel_desc)
                setShowBadge(false)
            }
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val toggleCoverPendingIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, FloatWindowService::class.java).setAction(ACTION_TOGGLE_COVER),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val toggleLockPendingIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, FloatWindowService::class.java).setAction(ACTION_TOGGLE_LOCK_ALL),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopPendingIntent = PendingIntent.getService(
            this,
            3,
            Intent(this, FloatWindowService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val allLocked = posLocked && sizeLocked
        val coverStateText = getString(
            if (coverVisible) R.string.status_cover_visible else R.string.status_cover_hidden
        )
        val lockStateText = getString(
            when {
                allLocked -> R.string.status_locked_all
                posLocked -> R.string.status_locked_pos
                sizeLocked -> R.string.status_locked_size
                else -> R.string.status_unlocked
            }
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_layers_24)
            .setContentTitle(getString(R.string.notification_title, currentPreset.name))
            .setContentText("$coverStateText · $lockStateText")
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(contentPendingIntent)
            .addAction(
                if (coverVisible) R.drawable.ic_visibility_off_24 else R.drawable.ic_visibility_24,
                getString(if (coverVisible) R.string.quick_action_hide else R.string.quick_action_show),
                toggleCoverPendingIntent
            )
            .addAction(
                if (allLocked) R.drawable.ic_lock_open_24 else R.drawable.ic_lock_24,
                getString(if (allLocked) R.string.quick_action_unlock else R.string.quick_action_lock),
                toggleLockPendingIntent
            )
            .addAction(
                R.drawable.ic_close_24,
                getString(R.string.quick_action_stop),
                stopPendingIntent
            )
            .build()
    }

    private fun startForegroundInternal() {
        val notification = buildNotification()
        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)
    }

    private fun updateNotification() {
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_ID, buildNotification())
    }

    private fun requestTileUpdates() {
        requestTileUpdatesStatic(this)
    }

    companion object {
        private const val CHANNEL_ID = "muguhl_overlay_channel"
        private const val NOTIFICATION_ID = 1001
        private const val MIN_ALPHA_PERCENT = 10

        const val ACTION_START = "moe.imken.muguhl.action.START"
        const val ACTION_STOP = "moe.imken.muguhl.action.STOP"
        const val ACTION_TOGGLE_COVER = "moe.imken.muguhl.action.TOGGLE_COVER"
        const val ACTION_SET_COVER_VISIBLE = "moe.imken.muguhl.action.SET_COVER_VISIBLE"
        const val ACTION_SET_POS_LOCKED = "moe.imken.muguhl.action.SET_POS_LOCKED"
        const val ACTION_SET_SIZE_LOCKED = "moe.imken.muguhl.action.SET_SIZE_LOCKED"
        const val ACTION_TOGGLE_LOCK_ALL = "moe.imken.muguhl.action.TOGGLE_LOCK_ALL"
        const val ACTION_SET_LOCK_ALL = "moe.imken.muguhl.action.SET_LOCK_ALL"
        const val ACTION_RELOAD_PRESET = "moe.imken.muguhl.action.RELOAD_PRESET"

        const val EXTRA_VALUE = "extra_value"

        private fun sendAction(context: Context, intent: Intent, startIfStopped: Boolean) {
            val appCtx = context.applicationContext
            if (!OverlayState.running && !startIfStopped) return
            if (startIfStopped && !Settings.canDrawOverlays(appCtx)) return
            if (OverlayState.running) {
                appCtx.startService(intent)
            } else {
                ContextCompat.startForegroundService(appCtx, intent)
            }
        }

        fun start(context: Context) {
            val intent = Intent(context.applicationContext, FloatWindowService::class.java)
                .setAction(ACTION_START)
            sendAction(context, intent, startIfStopped = true)
        }

        fun stop(context: Context) {
            if (!OverlayState.running) return
            val intent = Intent(context.applicationContext, FloatWindowService::class.java)
                .setAction(ACTION_STOP)
            context.applicationContext.startService(intent)
        }

        fun toggleCoverVisibility(context: Context) {
            val appCtx = context.applicationContext
            if (!OverlayState.running) {
                start(appCtx)
            } else {
                val intent = Intent(appCtx, FloatWindowService::class.java)
                    .setAction(ACTION_TOGGLE_COVER)
                appCtx.startService(intent)
            }
        }

        fun setPosLocked(context: Context, locked: Boolean) {
            val appCtx = context.applicationContext
            val pm = PresetManager(appCtx)
            pm.setPosLocked(locked)
            OverlayState.updateLocks(locked, pm.isSizeLocked())
            val intent = Intent(appCtx, FloatWindowService::class.java)
                .setAction(ACTION_SET_POS_LOCKED)
                .putExtra(EXTRA_VALUE, locked)
            sendAction(appCtx, intent, startIfStopped = false)
            requestTileUpdatesStatic(appCtx)
        }

        fun setSizeLocked(context: Context, locked: Boolean) {
            val appCtx = context.applicationContext
            val pm = PresetManager(appCtx)
            pm.setSizeLocked(locked)
            OverlayState.updateLocks(pm.isPosLocked(), locked)
            val intent = Intent(appCtx, FloatWindowService::class.java)
                .setAction(ACTION_SET_SIZE_LOCKED)
                .putExtra(EXTRA_VALUE, locked)
            sendAction(appCtx, intent, startIfStopped = false)
            requestTileUpdatesStatic(appCtx)
        }

        fun toggleLockAll(context: Context) {
            val appCtx = context.applicationContext
            val pm = PresetManager(appCtx)
            val lockAll = !(pm.isPosLocked() && pm.isSizeLocked())
            pm.setPosLocked(lockAll)
            pm.setSizeLocked(lockAll)
            OverlayState.updateLocks(lockAll, lockAll)
            val intent = Intent(appCtx, FloatWindowService::class.java)
                .setAction(ACTION_SET_LOCK_ALL)
                .putExtra(EXTRA_VALUE, lockAll)
            sendAction(appCtx, intent, startIfStopped = false)
            requestTileUpdatesStatic(appCtx)
        }

        fun reloadPreset(context: Context) {
            val appCtx = context.applicationContext
            OverlayState.updatePreset(PresetManager(appCtx).getCurrentPreset())
            val intent = Intent(appCtx, FloatWindowService::class.java)
                .setAction(ACTION_RELOAD_PRESET)
            sendAction(appCtx, intent, startIfStopped = false)
        }

        private fun requestTileUpdatesStatic(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                try {
                    TileService.requestListeningState(
                        context,
                        ComponentName(context, CoverToggleTileService::class.java)
                    )
                    TileService.requestListeningState(
                        context,
                        ComponentName(context, CoverLockTileService::class.java)
                    )
                } catch (_: Exception) {
                }
            }
        }
    }
}
