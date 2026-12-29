package com.shroud.crossprofile.trigger

import android.annotation.SuppressLint
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.app.NotificationCompat
import com.shroud.crossprofile.CrossProfileApp
import com.shroud.crossprofile.R
import com.shroud.crossprofile.core.model.MultiProfileMatch
import com.shroud.crossprofile.core.model.SocialPlatform
import com.shroud.crossprofile.core.util.SafeLogger
import com.shroud.crossprofile.core.util.UsernameValidator
import com.shroud.crossprofile.platform.ProfileLauncher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Messenger-style squircle floating results bubble shown when:
 * - Multi-Detection returns 2+ people, OR
 * - Triggered from an app other than Facebook / Instagram (lists both FB & IG links per person).
 *
 * Tap to expand into a bubbly squircle pop-up card containing every matched username.
 * Drag down to the bottom "×" target to dismiss temporarily.
 */
class MultiResultsBubbleService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var wm: WindowManager? = null
    private var bubbleRoot: View? = null
    private var bubbleParams: WindowManager.LayoutParams? = null
    private var popupView: View? = null
    private var dismissZoneView: View? = null
    private var isExpanded = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_DISMISS) {
            cleanupAndStop()
            return START_NOT_STICKY
        }

        val matches = currentMatches.value
        if (matches.isEmpty() || !Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }

        val notification = buildNotification(matches)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        removeAllViews()
        showMinimizedBubble(matches)
        if (intent?.getBooleanExtra(EXTRA_START_EXPANDED, true) != false) {
            showExpandedPopup(matches)
        }
        return START_NOT_STICKY
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun showMinimizedBubble(matches: List<MultiProfileMatch>) {
        val windowManager = wm ?: return
        val personCount = matches.map { it.personName.lowercase() }.distinct().size
        val sizePx = dp(62)

        val root = FrameLayout(this).apply {
            elevation = dp(10).toFloat()
        }

        // Squircle main badge
        val squircle = ImageView(this).apply {
            setImageResource(R.drawable.ic_qs_crossprofile)
            val pad = dp(15)
            setPadding(pad, pad, pad, pad)
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(22).toFloat()
                setColor(Color.parseColor("#5235CC"))
                setStroke(dp(2), Color.argb(215, 255, 255, 255))
            }
        }
        root.addView(squircle, FrameLayout.LayoutParams(sizePx, sizePx))

        // Count pill badge in top-right corner
        val badge = TextView(this).apply {
            text = personCount.toString()
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(99).toFloat()
                setColor(Color.parseColor("#006A6A"))
                setStroke(dp(2), Color.WHITE)
            }
        }
        val badgeSize = dp(22)
        root.addView(
            badge,
            FrameLayout.LayoutParams(badgeSize, badgeSize, Gravity.TOP or Gravity.END)
        )

        val params = WindowManager.LayoutParams(
            sizePx + dp(6),
            sizePx + dp(6),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = resources.displayMetrics.widthPixels - sizePx - dp(16)
            y = dp(220)
        }

        var startX = 0
        var startY = 0
        var touchX = 0f
        var touchY = 0f
        var dragged = false

        root.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    startX = params.x
                    startY = params.y
                    touchX = event.rawX
                    touchY = event.rawY
                    dragged = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - touchX).toInt()
                    val dy = (event.rawY - touchY).toInt()
                    if (abs(dx) > 12 || abs(dy) > 12) {
                        if (!dragged) {
                            dragged = true
                            hidePopup()
                            showDismissZone()
                        }
                    }
                    val maxX = (resources.displayMetrics.widthPixels - params.width).coerceAtLeast(0)
                    val maxY = (resources.displayMetrics.heightPixels - params.height).coerceAtLeast(dp(40))
                    params.x = (startX + dx).coerceIn(0, maxX)
                    params.y = (startY + dy).coerceIn(dp(40), maxY)
                    runCatching { windowManager.updateViewLayout(root, params) }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    val screenH = resources.displayMetrics.heightPixels
                    val droppedOnDismiss = dragged && event.rawY > screenH - dp(150)
                    hideDismissZone()
                    if (droppedOnDismiss) {
                        cleanupAndStop()
                    } else if (dragged) {
                        // Snap neatly to nearest horizontal edge
                        val screenW = resources.displayMetrics.widthPixels
                        params.x = if (params.x + sizePx / 2 < screenW / 2) {
                            dp(12)
                        } else {
                            (screenW - sizePx - dp(18)).coerceAtLeast(0)
                        }
                        runCatching { windowManager.updateViewLayout(root, params) }
                    } else {
                        if (isExpanded) hidePopup() else showExpandedPopup(currentMatches.value)
                    }
                    true
                }
                else -> false
            }
        }

        bubbleParams = params
        bubbleRoot = root
        runCatching { windowManager.addView(root, params) }
            .onFailure { SafeLogger.e(TAG, "Failed attaching multi-results bubble", it) }
    }

    private fun showExpandedPopup(matches: List<MultiProfileMatch>) {
        if (isExpanded) return
        val windowManager = wm ?: return
        val grouped = matches.groupBy { it.personName }

        val isDark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val cardBg = if (isDark) Color.parseColor("#1D1B20") else Color.parseColor("#FCF8FF")
        val cardStroke = if (isDark) Color.parseColor("#3B383E") else Color.parseColor("#D5CEE8")
        val rowBg = if (isDark) Color.parseColor("#2B2930") else Color.parseColor("#F0ECF4")
        val altRowBg = if (isDark) Color.parseColor("#211F26") else Color.parseColor("#FFFFFF")
        val altRowStroke = if (isDark) Color.parseColor("#49454F") else Color.parseColor("#DFDAE8")
        val onSurface = if (isDark) Color.parseColor("#E6E1E5") else Color.parseColor("#1B1B21")
        val onSurfaceVar = if (isDark) Color.parseColor("#CAC4D0") else Color.parseColor("#524F5E")
        val mutedText = if (isDark) Color.parseColor("#938F99") else Color.parseColor("#6E6A78")
        val hideBg = if (isDark) Color.parseColor("#4A4458") else Color.parseColor("#E5DEFF")
        val hideText = if (isDark) Color.parseColor("#E8DEF8") else Color.parseColor("#5235CC")
        val closeBg = if (isDark) Color.parseColor("#8C1D18") else Color.parseColor("#FFDAD6")
        val closeText = if (isDark) Color.parseColor("#F9DEDC") else Color.parseColor("#BA1A1A")
        val igHeader = if (isDark) Color.parseColor("#FF80AB") else Color.parseColor("#8A154D")
        val fbHeader = if (isDark) Color.parseColor("#D0BCFF") else Color.parseColor("#3A2599")
        val igTopBg = if (isDark) Color.parseColor("#5B1A35") else Color.parseColor("#FFD8E7")
        val fbTopBg = if (isDark) Color.parseColor("#3B2D6E") else Color.parseColor("#E5DEFF")
        val igTopText = if (isDark) Color.parseColor("#FFD8E7") else Color.parseColor("#3E001E")
        val fbTopText = if (isDark) Color.parseColor("#EADDFF") else Color.parseColor("#1A0062")
        val igAccent = if (isDark) Color.parseColor("#EC407A") else Color.parseColor("#C2185B")
        val fbAccent = if (isDark) Color.parseColor("#7C5CFA") else Color.parseColor("#5235CC")

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val pad = dp(16)
            setPadding(pad, pad, pad, pad)
            elevation = dp(16).toFloat()
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(28).toFloat()
                setColor(cardBg)
                setStroke(dp(1), cardStroke)
            }
        }

        // Header bar
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val title = TextView(this).apply {
            text = "Found Profiles (${grouped.size}) • ${matches.size} links"
            setTextColor(onSurface)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val minimizeBtn = TextView(this).apply {
            text = "Hide"
            setTextColor(hideText)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(12), dp(6), dp(12), dp(6))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(99).toFloat()
                setColor(hideBg)
            }
            setOnClickListener { hidePopup() }
        }
        val closeBtn = TextView(this).apply {
            text = "×"
            setTextColor(closeText)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(11), dp(3), dp(11), dp(3))
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginStart = dp(6) }
            layoutParams = lp
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(99).toFloat()
                setColor(closeBg)
            }
            setOnClickListener { cleanupAndStop() }
        }
        header.addView(title)
        header.addView(minimizeBtn)
        header.addView(closeBtn)
        card.addView(header)

        // Scrollable list of person squircle rows
        val scroll = ScrollView(this).apply {
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(12) }
            layoutParams = lp
        }
        val listContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        grouped.forEach { (personName, personMatches) ->
            val rowCard = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(13), dp(11), dp(13), dp(11))
                val lp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(8) }
                layoutParams = lp
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(20).toFloat()
                    setColor(rowBg)
                }
            }

            val nameView = TextView(this).apply {
                text = personName
                setTextColor(onSurface)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                typeface = Typeface.DEFAULT_BOLD
            }
            rowCard.addView(nameView)

            // Render ALL discovered platforms dynamically (IG, FB, YT, TikTok, X, Threads, LinkedIn, etc. + OTHER)
            val platformGroups = personMatches
                .groupBy { it.platformStorageKey() }
                .values
                .sortedWith(
                    compareBy<List<MultiProfileMatch>> { it.first().destinationPlatform.sortOrder }
                        .thenBy { it.first().platformDisplayLabel() }
                )

            platformGroups.forEach { rawGroup ->
                val sample = rawGroup.first()
                val platform = sample.destinationPlatform
                val accentColor = Color.parseColor(if (isDark) platform.accentHexDark else platform.accentHexLight)
                val topBgColor = Color.parseColor(if (isDark) platform.topBgHexDark else platform.topBgHexLight)
                val topTextColor = if (isDark) Color.WHITE else Color.parseColor("#1B1B21")
                val platformMatches = rawGroup.sortedWith(
                    compareByDescending<MultiProfileMatch> { it.isTopMatch }.thenByDescending { it.confidence }
                )

                val sectionHeader = TextView(this).apply {
                    text = "${sample.platformDisplayLabel()} (${platformMatches.size})"
                    setTextColor(accentColor)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                    typeface = Typeface.DEFAULT_BOLD
                    val lp = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { topMargin = dp(8); bottomMargin = dp(4) }
                    layoutParams = lp
                }
                rowCard.addView(sectionHeader)

                platformMatches.forEach { match ->
                    val pct = (match.confidence * 100).toInt().coerceIn(0, 100)
                    val row = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(dp(11), dp(7), dp(11), dp(7))
                        val lp = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply { bottomMargin = dp(5) }
                        layoutParams = lp
                        background = GradientDrawable().apply {
                            shape = GradientDrawable.RECTANGLE
                            cornerRadius = dp(14).toFloat()
                            if (match.isTopMatch) {
                                setColor(topBgColor)
                                setStroke(dp(1), accentColor)
                            } else {
                                setColor(altRowBg)
                                setStroke(dp(1), altRowStroke)
                            }
                        }
                        setOnClickListener { openMatch(match) }
                    }

                    val textCol = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    }
                    val displayHandle = if (
                        match.destinationPlatform == SocialPlatform.WEBSITE ||
                        match.destinationPlatform == SocialPlatform.WIKIPEDIA ||
                        match.destinationPlatform == SocialPlatform.OTHER
                    ) {
                        match.username
                    } else {
                        "@${match.username}"
                    }
                    val handleText = TextView(this).apply {
                        text = if (match.isTopMatch) "★ $displayHandle" else displayHandle
                        setTextColor(if (match.isTopMatch) topTextColor else onSurface)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, if (match.isTopMatch) 13f else 12f)
                        typeface = if (match.isTopMatch) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                        maxLines = 1
                        ellipsize = TextUtils.TruncateAt.END
                    }
                    textCol.addView(handleText)

                    val subText = buildString {
                        if (!match.sourceTag.isNullOrBlank()) append(match.sourceTag)
                        if (match.isTopMatch) {
                            if (isNotEmpty()) append(" • ")
                            append("Best")
                        }
                        if (pct > 0) {
                            if (isNotEmpty()) append(" • ")
                            append("$pct%")
                        }
                        if (!match.reason.isNullOrBlank()) {
                            if (isNotEmpty()) append(" • ")
                            append(match.reason)
                        }
                    }
                    if (subText.isNotBlank()) {
                        val metaView = TextView(this).apply {
                            text = subText
                            setTextColor(onSurfaceVar)
                            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
                            maxLines = 1
                            ellipsize = TextUtils.TruncateAt.END
                        }
                        textCol.addView(metaView)
                    }
                    row.addView(textCol)

                    val openPill = TextView(this).apply {
                        text = "Open"
                        setTextColor(if (isDark && platform == SocialPlatform.SNAPCHAT) Color.BLACK else Color.WHITE)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                        typeface = Typeface.DEFAULT_BOLD
                        setPadding(dp(10), dp(4), dp(10), dp(4))
                        background = GradientDrawable().apply {
                            shape = GradientDrawable.RECTANGLE
                            cornerRadius = dp(99).toFloat()
                            setColor(accentColor)
                        }
                    }
                    row.addView(openPill)
                    rowCard.addView(row)
                }
            }

            listContainer.addView(rowCard)
        }

        scroll.addView(listContainer)
        card.addView(scroll)

        val maxWidth = (resources.displayMetrics.widthPixels * 0.90f).toInt()
        val popupHeight = if (matches.size > 4 || grouped.size > 1) {
            (resources.displayMetrics.heightPixels * 0.68f).toInt()
        } else {
            WindowManager.LayoutParams.WRAP_CONTENT
        }
        val params = WindowManager.LayoutParams(
            maxWidth,
            popupHeight,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.CENTER
        }

        popupView = card
        isExpanded = true
        runCatching { windowManager.addView(card, params) }
            .onFailure {
                isExpanded = false
                SafeLogger.e(TAG, "Failed attaching multi-results popup", it)
            }
    }

    private fun openMatch(match: MultiProfileMatch) {
        val app = application as CrossProfileApp
        scope.launch {
            val prefs = app.preferences.current()
            val target = UsernameValidator.validateAndBuild(
                rawIdentifier = match.username,
                platform = match.destinationPlatform,
                directUrl = match.canonicalUrl
            ) ?: return@launch
            ProfileLauncher.launch(
                context = this@MultiResultsBubbleService,
                target = target,
                customPackageName = prefs.customPackageFor(match.destinationPlatform)
            )
            hidePopup()
        }
    }

    private fun showDismissZone() {
        if (dismissZoneView != null) return
        val windowManager = wm ?: return
        val zone = TextView(this).apply {
            text = "×  Drag here to remove"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(dp(20), dp(12), dp(20), dp(12))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(99).toFloat()
                setColor(Color.argb(225, 186, 26, 26))
                setStroke(dp(2), Color.WHITE)
            }
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = dp(44)
        }
        dismissZoneView = zone
        runCatching { windowManager.addView(zone, params) }
    }

    private fun hideDismissZone() {
        dismissZoneView?.let { runCatching { wm?.removeView(it) } }
        dismissZoneView = null
    }

    private fun hidePopup() {
        popupView?.let { runCatching { wm?.removeView(it) } }
        popupView = null
        isExpanded = false
    }

    private fun removeAllViews() {
        hidePopup()
        hideDismissZone()
        bubbleRoot?.let { runCatching { wm?.removeView(it) } }
        bubbleRoot = null
    }

    private fun cleanupAndStop() {
        removeAllViews()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun buildNotification(matches: List<MultiProfileMatch>): Notification {
        val count = matches.map { it.personName.lowercase() }.distinct().size
        val platforms = matches.map { it.platformStorageKey() }.distinct().size
        val dismissIntent = PendingIntent.getService(
            this,
            0,
            Intent(this, MultiResultsBubbleService::class.java).apply { action = ACTION_DISMISS },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CrossProfileApp.CHANNEL_BUBBLE)
            .setSmallIcon(R.drawable.ic_qs_crossprofile)
            .setContentTitle("CrossProfile found $count ${if (count == 1) "person" else "people"} • $platforms platforms")
            .setContentText("Tap the floating bubble to open any social profile.")
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .addAction(0, "Dismiss", dismissIntent)
            .build()
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics).toInt()

    override fun onDestroy() {
        removeAllViews()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "MultiResultsBubble"
        private const val NOTIFICATION_ID = 4108
        const val ACTION_DISMISS = "com.shroud.crossprofile.ACTION_DISMISS_RESULTS_BUBBLE"
        const val EXTRA_START_EXPANDED = "extra_start_expanded"

        private val _currentMatches = MutableStateFlow<List<MultiProfileMatch>>(emptyList())
        val currentMatches: StateFlow<List<MultiProfileMatch>> = _currentMatches.asStateFlow()

        fun show(context: Context, matches: List<MultiProfileMatch>, startExpanded: Boolean = true) {
            _currentMatches.value = matches
            if (matches.isEmpty() || !Settings.canDrawOverlays(context)) return
            val intent = Intent(context, MultiResultsBubbleService::class.java).apply {
                putExtra(EXTRA_START_EXPANDED, startExpanded)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }
    }
}
