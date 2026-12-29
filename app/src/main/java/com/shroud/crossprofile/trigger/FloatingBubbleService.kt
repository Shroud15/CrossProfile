package com.shroud.crossprofile.trigger

import android.annotation.SuppressLint
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import androidx.core.app.NotificationCompat
import com.shroud.crossprofile.CrossProfileApp
import com.shroud.crossprofile.MainActivity
import com.shroud.crossprofile.R
import com.shroud.crossprofile.core.model.BubbleSettings
import com.shroud.crossprofile.core.model.TriggerSource
import com.shroud.crossprofile.core.util.SafeLogger
import com.shroud.crossprofile.pipeline.PipelineController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Optional floating bubble overlay service.
 * - Requires explicit SYSTEM_ALERT_WINDOW overlay permission
 * - Draggable with persistent saved position
 * - Adjustable size & opacity in real time
 * - Tap launches the EXACT SAME workflow as the Quick Settings Tile
 */
class FloatingBubbleService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var windowManager: WindowManager? = null
    private var bubbleView: View? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var currentSettings = BubbleSettings()
    private var collectorsStarted = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            removeBubble()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        if (!Settings.canDrawOverlays(this)) {
            SafeLogger.w(TAG, "Cannot start floating bubble without overlay permission")
            stopSelf()
            return START_NOT_STICKY
        }

        val notification = buildBubbleNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        val app = application as CrossProfileApp
        if (!collectorsStarted) {
            collectorsStarted = true
            serviceScope.launch {
                app.preferences.preferencesFlow.collectLatest { prefs ->
                    currentSettings = prefs.bubbleSettings
                    if (!prefs.bubbleSettings.enabled) {
                        removeBubble()
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf()
                    } else {
                        if (bubbleView == null) {
                            addBubble(prefs.bubbleSettings)
                        } else {
                            updateBubbleAppearance(prefs.bubbleSettings)
                        }
                    }
                }
            }

            serviceScope.launch {
                PipelineController.state.collectLatest { state ->
                    val iv = bubbleView as? ImageView ?: return@collectLatest
                    val bg = iv.background as? GradientDrawable ?: return@collectLatest
                    val fill = if (state.isRunning) {
                        Color.parseColor("#B3261E")
                    } else {
                        Color.parseColor("#6750A4")
                    }
                    bg.setColor(fill)
                }
            }
        }

        return START_STICKY
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun addBubble(settings: BubbleSettings) {
        val wm = windowManager ?: return
        val sizePx = dpToPx(settings.sizeDp)
        val initMaxX = (resources.displayMetrics.widthPixels - sizePx).coerceAtLeast(0)
        val initMaxY = (resources.displayMetrics.heightPixels - sizePx).coerceAtLeast(60)
        val params = WindowManager.LayoutParams(
            sizePx,
            sizePx,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = settings.posX.coerceIn(0, initMaxX)
            y = settings.posY.coerceIn(60, initMaxY)
        }

        val padPx = dpToPx(14f)
        val iconView = ImageView(this).apply {
            setImageResource(R.drawable.ic_qs_crossprofile)
            setPadding(padPx, padPx, padPx, padPx)
            elevation = dpToPx(8f).toFloat()
            alpha = settings.opacity
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#6750A4"))
                setStroke(dpToPx(2f), Color.argb(180, 255, 255, 255))
            }
            contentDescription = "CrossProfile floating trigger"
        }

        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f
        var moved = false

        iconView.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - initialTouchX).toInt()
                    val dy = (event.rawY - initialTouchY).toInt()
                    if (abs(dx) > 10 || abs(dy) > 10) moved = true
                    val maxX = (resources.displayMetrics.widthPixels - params.width).coerceAtLeast(0)
                    val maxY = (resources.displayMetrics.heightPixels - params.height).coerceAtLeast(60)
                    params.x = (initialX + dx).coerceIn(0, maxX)
                    params.y = (initialY + dy).coerceIn(60, maxY)
                    runCatching { wm.updateViewLayout(iconView, params) }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (moved) {
                        val app = application as CrossProfileApp
                        serviceScope.launch(Dispatchers.IO) {
                            app.preferences.setBubblePosition(params.x, params.y)
                        }
                    } else {
                        onBubbleTapped()
                    }
                    true
                }
                else -> false
            }
        }

        layoutParams = params
        bubbleView = iconView
        runCatching { wm.addView(iconView, params) }
            .onFailure { SafeLogger.e(TAG, "Failed to attach floating bubble", it) }
    }

    private fun updateBubbleAppearance(settings: BubbleSettings) {
        val view = bubbleView ?: return
        val params = layoutParams ?: return
        val sizePx = dpToPx(settings.sizeDp)
        view.alpha = settings.opacity
        params.width = sizePx
        params.height = sizePx
        val pad = (sizePx * 0.24f).toInt()
        view.setPadding(pad, pad, pad, pad)
        runCatching { windowManager?.updateViewLayout(view, params) }
    }

    private fun onBubbleTapped() {
        if (PipelineController.state.value.isRunning) {
            SafeLogger.i(TAG, "Ignoring bubble tap while identification is already running")
            return
        }
        // Direct screenshot capture via AccessibilityService — NO MediaProjection popup!
        DirectScreenshotTrigger.trigger(this, TriggerSource.FLOATING_BUBBLE)
    }

    private fun removeBubble() {
        bubbleView?.let { view ->
            runCatching { windowManager?.removeView(view) }
        }
        bubbleView = null
        layoutParams = null
    }

    private fun buildBubbleNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, FloatingBubbleService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CrossProfileApp.CHANNEL_BUBBLE)
            .setSmallIcon(R.drawable.ic_qs_crossprofile)
            .setContentTitle("CrossProfile Bubble Active")
            .setContentText("Tap the floating bubble on Facebook or Instagram to find the matching profile.")
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(0, "Turn off", stopIntent)
            .build()
    }

    private fun dpToPx(dp: Float): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, dp, resources.displayMetrics).toInt()

    override fun onDestroy() {
        removeBubble()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "FloatingBubbleService"
        private const val NOTIFICATION_ID = 4102
        const val ACTION_STOP = "com.shroud.crossprofile.ACTION_STOP_BUBBLE"

        fun start(context: Context) {
            if (!Settings.canDrawOverlays(context)) return
            val intent = Intent(context, FloatingBubbleService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, FloatingBubbleService::class.java))
        }
    }
}
