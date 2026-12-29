package com.shroud.crossprofile.browser

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.shroud.crossprofile.R
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.lifecycleScope
import com.shroud.crossprofile.CrossProfileApp
import com.shroud.crossprofile.core.model.SearchEngine
import com.shroud.crossprofile.core.model.ThemeMode
import com.shroud.crossprofile.core.util.SafeLogger
import com.shroud.crossprofile.pipeline.PipelineController
import com.shroud.crossprofile.ui.components.CrossProfileIcons
import com.shroud.crossprofile.ui.components.StatusPill
import com.shroud.crossprofile.ui.theme.CrossProfileTheme
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Visible embedded Brave Search browser Activity.
 *
 * Strictly waits for REAL Brave Search results to open before scraping or sending data to AI Call 2:
 * - If direct search results open -> scrapes full webpage (no scroll) immediately!
 * - If bot detection / CAPTCHA opens -> pauses scraping, shows the interactive verification banner,
 *   monitors page state every 1.2s while the USER finishes verification directly, and ONLY after
 *   the actual `/search?q=...` results page loads with real results does it scrape & send to AI.
 */
class BraveSearchHostActivity : ComponentActivity() {

    private var webView: WebView? = null
    private var monitorJob: Job? = null
    private var activeRequest: BraveSearchSessionBridge.SearchRequest? = null
    private var hasStartedInitialLoad = false
    private var completedRequest = false

    private val loadProgressState = mutableIntStateOf(0)
    private val pageUrlState = mutableStateOf("")
    private val activeRequestState = mutableStateOf<BraveSearchSessionBridge.SearchRequest?>(null)

    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val app = application as CrossProfileApp
        // Dismiss any fallback verification notification once the browser is actually open
        runCatching { NotificationManagerCompat.from(this).cancel(CAPTCHA_NOTIFICATION_ID) }

        val request = BraveSearchSessionBridge.currentRequest.value
        if (request == null) {
            finish()
            return
        }
        activeRequest = request
        activeRequestState.value = request

        if (intent?.getBooleanExtra(EXTRA_FORCE_CAPTCHA_UI, false) == true) {
            BraveSearchSessionBridge.setCaptchaActive(true)
            BraveSearchSessionBridge.updateStatus("Bot check detected — complete below to continue…")
            PipelineController.notifyCaptchaRequired()
        }

        setContent {
            val prefs by app.preferences.preferencesFlow.collectAsState(initial = null)
            val status by BraveSearchSessionBridge.statusText.collectAsState()
            val captchaActive by BraveSearchSessionBridge.captchaActive.collectAsState()
            val resumeSignal by BraveSearchSessionBridge.resumeCaptchaSignal.collectAsState()
            val progress by remember { loadProgressState }
            val currentUrl by remember { pageUrlState }
            val liveRequest = activeRequestState.value ?: request
            val activeEngine = remember(currentUrl, liveRequest.searchUrl, liveRequest.searchEngine) {
                if (currentUrl.isNotBlank()) {
                    BravePageClassifier.detectSearchEngine(currentUrl)
                } else {
                    liveRequest.searchEngine
                }
            }

            LaunchedEffect(resumeSignal) {
                if (resumeSignal > 0) {
                    val req = activeRequest ?: return@LaunchedEffect
                    startMonitoringForResults(req)
                }
            }

            CrossProfileTheme(
                themeMode = prefs?.themeMode ?: ThemeMode.SYSTEM,
                useDynamicColor = prefs?.useDynamicColor ?: true
            ) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            tonalElevation = 2.dp
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                        modifier = Modifier.size(38.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                CrossProfileIcons.TravelExplore,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Text(
                                                text = activeEngine.displayName,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            liveRequest.progressLabel?.takeIf { it.isNotBlank() }?.let { badge ->
                                                StatusPill(
                                                    text = badge,
                                                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                                                )
                                            }
                                        }
                                        Text(
                                            text = status,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    FilledTonalIconButton(
                                        onClick = {
                                            BraveSearchSessionBridge.cancelActive("${activeEngine.displayName} closed by user.")
                                            finish()
                                        }
                                    ) {
                                        Icon(Icons.Rounded.Close, contentDescription = "Cancel search")
                                    }
                                }

                                if (currentUrl.isNotBlank()) {
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = currentUrl,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.outline,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                if (progress in 1..99 && !captchaActive) {
                                    Spacer(Modifier.height(8.dp))
                                    LinearWavyProgressIndicator(
                                        progress = { progress / 100f },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }

                        AnimatedVisibility(visible = captchaActive) {
                            Surface(
                                color = MaterialTheme.colorScheme.tertiaryContainer,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                shape = RoundedCornerShape(20.dp)
                            ) {
                                Column(modifier = Modifier.padding(16.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            CrossProfileIcons.Security,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onTertiaryContainer
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = "Bot check detected — waiting for results",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onTertiaryContainer
                                        )
                                    }
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = "Complete the check directly below. CrossProfile will NOT scrape or send data to AI until the actual search results page opens.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer
                                    )
                                    Spacer(Modifier.height(10.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(
                                            onClick = { BraveSearchSessionBridge.notifyUserCompletedCaptcha() }
                                        ) {
                                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Check results now")
                                        }
                                        OutlinedButton(
                                            colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(
                                                contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                                            ),
                                            border = androidx.compose.foundation.BorderStroke(
                                                1.5.dp,
                                                MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.6f)
                                            ),
                                            onClick = {
                                                val req = activeRequest
                                                if (req != null) {
                                                    BraveSearchSessionBridge.completeFailure(
                                                        requestId = req.id,
                                                        message = "${req.searchEngine.displayName} verification was cancelled by user.",
                                                        isCaptchaChallenge = true,
                                                        recoverableHint = "Retry later or complete verification directly in ${req.searchEngine.displayName}."
                                                    )
                                                }
                                                completedRequest = true
                                                finish()
                                            }
                                        ) {
                                            Text("Cancel")
                                        }
                                    }
                                }
                            }
                        }

                        AndroidView(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            factory = { ctx ->
                                WebView(ctx).also { wv ->
                                    BraveWebViewExtractor.configureWebView(wv)
                                    wv.webChromeClient = object : WebChromeClient() {
                                        override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                            loadProgressState.intValue = newProgress
                                        }
                                    }
                                    wv.webViewClient = object : WebViewClient() {
                                        override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                            super.onPageStarted(view, url, favicon)
                                            if (!url.isNullOrBlank()) {
                                                pageUrlState.value = url
                                                if (BravePageClassifier.isCaptchaUrl(url)) {
                                                    BraveSearchSessionBridge.setCaptchaActive(true)
                                                    BraveSearchSessionBridge.updateStatus("Bot check detected — waiting for you to complete it…")
                                                    PipelineController.notifyCaptchaRequired()
                                                }
                                            }
                                        }

                                        override fun onPageFinished(view: WebView?, url: String?) {
                                            super.onPageFinished(view, url)
                                            val req = activeRequest ?: return
                                            if (!url.isNullOrBlank()) pageUrlState.value = url
                                            startMonitoringForResults(req)
                                        }

                                        override fun onReceivedError(
                                            view: WebView?,
                                            request: WebResourceRequest?,
                                            error: WebResourceError?
                                        ) {
                                            super.onReceivedError(view, request, error)
                                            if (request?.isForMainFrame == true) {
                                                val errorCode = error?.errorCode ?: 0
                                                val desc = error?.description?.toString().orEmpty()
                                                // Ignore harmless client-side redirect aborts (e.g. Google SearchGuard JS reload)
                                                if (errorCode == ERROR_UNKNOWN ||
                                                    desc.contains("ERR_ABORTED", ignoreCase = true) ||
                                                    desc.contains("ERR_CACHE_MISS", ignoreCase = true)
                                                ) {
                                                    SafeLogger.i(TAG, "Ignoring transient main-frame redirect error ($errorCode): $desc")
                                                    return
                                                }
                                                val req = activeRequest ?: return
                                                val engineName = req.searchEngine.displayName
                                                SafeLogger.w(TAG, "WebView main-frame error: $desc")
                                                BraveSearchSessionBridge.completeFailure(
                                                    requestId = req.id,
                                                    message = "Embedded $engineName failed to load: ${desc.ifBlank { "Network error" }}",
                                                    recoverableHint = "Check your internet connection and retry."
                                                )
                                                completedRequest = true
                                                finish()
                                            }
                                        }
                                    }
                                    webView = wv
                                    if (!hasStartedInitialLoad) {
                                        hasStartedInitialLoad = true
                                        pageUrlState.value = request.searchUrl
                                        val engineName = BravePageClassifier.detectSearchEngine(request.searchUrl).displayName
                                        BraveSearchSessionBridge.updateStatus("Loading $engineName…")
                                        wv.loadUrl(request.searchUrl)
                                    }
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    /**
     * Continuously observes the WebView until ACTUAL Brave Search results are open.
     * - While on a bot/CAPTCHA screen: pauses scraping and shows the verification banner.
     * - The moment the user clears the bot screen and real `/search?q=...` results appear:
     *   hides the banner, scrapes the FULL webpage (no scrolling!), and sends it to AI Call 2.
     */
    private fun startMonitoringForResults(req: BraveSearchSessionBridge.SearchRequest) {
        if (completedRequest || monitorJob?.isActive == true) return
        val wv = webView ?: return
        monitorJob = lifecycleScope.launch {
            try {
                while (!completedRequest && !req.deferred.isCompleted) {
                    val state = BraveWebViewExtractor.probePageState(wv)
                    when (state) {
                        is BraveWebViewExtractor.PageState.BotDetection -> {
                            BraveSearchSessionBridge.setCaptchaActive(true)
                            BraveSearchSessionBridge.updateStatus("Bot check detected — complete below to continue…")
                            PipelineController.notifyCaptchaRequired()
                            delay(1_200L)
                        }
                        is BraveWebViewExtractor.PageState.StillLoading -> {
                            // Do NOT clear captcha banner until real results actually appear
                            if (!BraveSearchSessionBridge.captchaActive.value) {
                                BraveSearchSessionBridge.updateStatus(state.detail)
                            }
                            delay(1_000L)
                        }
                        is BraveWebViewExtractor.PageState.SearchResultsReady -> {
                            // Genuine search results page is now open!
                            BraveSearchSessionBridge.setCaptchaActive(false)
                            BraveSearchSessionBridge.updateStatus("Search results loaded — scraping full webpage…")
                            PipelineController.transitionTo(
                                com.shroud.crossprofile.core.model.PipelineStage.SCRAPING_CONTENT,
                                markPreviousDone = com.shroud.crossprofile.core.model.PipelineStage.LOADING_RESULTS
                            )
                            when (val outcome = BraveWebViewExtractor.extractFullPage(
                                webView = wv,
                                req = req,
                                currentUrl = state.url.ifBlank { pageUrlState.value },
                                onStatus = { BraveSearchSessionBridge.updateStatus(it) }
                            )) {
                                is BraveWebViewExtractor.Outcome.Success -> {
                                    completedRequest = true
                                    BraveSearchSessionBridge.completeSuccess(req.id, outcome.collection)
                                    finish()
                                    return@launch
                                }
                                is BraveWebViewExtractor.Outcome.CaptchaRequired -> {
                                    BraveSearchSessionBridge.setCaptchaActive(true)
                                    PipelineController.notifyCaptchaRequired()
                                    delay(1_200L)
                                }
                                is BraveWebViewExtractor.Outcome.StillLoading -> {
                                    BraveSearchSessionBridge.updateStatus(outcome.detail)
                                    delay(1_000L)
                                }
                                is BraveWebViewExtractor.Outcome.Failure -> {
                                    completedRequest = true
                                    BraveSearchSessionBridge.completeFailure(
                                        requestId = req.id,
                                        message = outcome.message,
                                        diagnostics = outcome.diagnostics,
                                        recoverableHint = "Retry or check whether ${req.searchEngine.displayName} blocked automation."
                                    )
                                    finish()
                                    return@launch
                                }
                            }
                        }
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                SafeLogger.e(TAG, "Extraction monitor error", e)
                completedRequest = true
                BraveSearchSessionBridge.completeFailure(
                    requestId = req.id,
                    message = "${req.searchEngine.displayName} extraction failed: ${e.message}",
                    recoverableHint = "Retry the identification workflow."
                )
                finish()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        runCatching { NotificationManagerCompat.from(this).cancel(CAPTCHA_NOTIFICATION_ID) }
        val req = BraveSearchSessionBridge.currentRequest.value
        if (req != null && req.id != activeRequest?.id) {
            monitorJob?.cancel()
            monitorJob = null
            activeRequest = req
            activeRequestState.value = req
            completedRequest = false
            pageUrlState.value = req.searchUrl
            val forceCaptcha = intent.getBooleanExtra(EXTRA_FORCE_CAPTCHA_UI, false)
            if (forceCaptcha) {
                BraveSearchSessionBridge.setCaptchaActive(true)
                BraveSearchSessionBridge.updateStatus("Bot check detected — complete below to continue…")
                PipelineController.notifyCaptchaRequired()
            } else {
                BraveSearchSessionBridge.setCaptchaActive(false)
                BraveSearchSessionBridge.updateStatus("Loading ${req.searchEngine.displayName}…")
            }
            webView?.loadUrl(req.searchUrl)
        }
    }

    override fun onResume() {
        super.onResume()
        runCatching { NotificationManagerCompat.from(this).cancel(CAPTCHA_NOTIFICATION_ID) }
    }

    override fun onDestroy() {
        monitorJob?.cancel()
        val req = activeRequest
        if (req != null && !completedRequest && !req.deferred.isCompleted) {
            BraveSearchSessionBridge.completeFailure(
                requestId = req.id,
                message = "Embedded ${req.searchEngine.displayName} window was closed before search results loaded.",
                recoverableHint = "Retry the identification workflow."
            )
        }
        webView?.let { wv ->
            wv.stopLoading()
            wv.clearHistory()
            wv.destroy()
        }
        webView = null
        super.onDestroy()
    }

    companion object {
        private const val TAG = "BraveSearchHost"
        const val EXTRA_FORCE_CAPTCHA_UI = "extra_force_captcha_ui"
        const val CAPTCHA_NOTIFICATION_ID = 4105

        /**
         * Launches the visible embedded search browser for foreground pipeline mode (no CAPTCHA banner).
         */
        fun launchForSearch(context: Context) {
            val intent = Intent(context, BraveSearchHostActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra(EXTRA_FORCE_CAPTCHA_UI, false)
            }
            runCatching {
                context.startActivity(intent)
            }.onFailure { err ->
                SafeLogger.w(TAG, "Launch of BraveSearchHostActivity failed: ${err.message}")
            }
        }

        /**
         * Immediately opens the embedded search browser in the foreground so the user
         * can complete bot/CAPTCHA verification directly — ALWAYS invoked when verification is
         * detected, even when "Show full pipeline in foreground" is turned OFF.
         *
         * Also posts a cancellable high-priority fallback notification in case the OS silently
         * suppresses background activity launches; [onCreate]/[onResume] dismisses it immediately
         * when the browser opens.
         */
        fun launchForVerification(context: Context, engine: SearchEngine = SearchEngine.BRAVE) {
            val verifyIntent = Intent(context, BraveSearchHostActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra(EXTRA_FORCE_CAPTCHA_UI, true)
            }
            val pi = PendingIntent.getActivity(
                context,
                9201,
                verifyIntent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val notification = NotificationCompat.Builder(context, CrossProfileApp.CHANNEL_PIPELINE)
                .setSmallIcon(R.drawable.ic_qs_crossprofile)
                .setContentTitle("${engine.displayName} verification needed")
                .setContentText("Tap to confirm you're not a bot so CrossProfile can continue.")
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(pi)
                .build()
            runCatching {
                NotificationManagerCompat.from(context).notify(CAPTCHA_NOTIFICATION_ID, notification)
            }
            runCatching {
                context.startActivity(verifyIntent)
            }.onFailure { err ->
                SafeLogger.w(TAG, "Direct launch of BraveSearchHostActivity failed: ${err.message}")
            }
        }
    }
}
