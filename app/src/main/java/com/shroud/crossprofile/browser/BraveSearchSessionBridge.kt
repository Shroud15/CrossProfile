package com.shroud.crossprofile.browser

import com.shroud.crossprofile.core.model.BraveSearchException
import com.shroud.crossprofile.core.model.ExtractionDiagnostics
import com.shroud.crossprofile.core.model.SearchEngine
import com.shroud.crossprofile.core.model.SearchResultCollection
import com.shroud.crossprofile.core.model.SocialPlatform
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicReference

/**
 * Coordinates the single active embedded Brave Search WebView session between
 * [IdentificationPipeline] and [BraveSearchHostActivity].
 */
object BraveSearchSessionBridge {

    data class SearchRequest(
        val id: Long,
        val query: String,
        val searchUrl: String,
        val destinationPlatform: SocialPlatform?,
        val visibleToUser: Boolean,
        val deferred: CompletableDeferred<SearchResultCollection>,
        val progressLabel: String? = null,
        val searchEngine: SearchEngine = BravePageClassifier.detectSearchEngine(searchUrl)
    )

    private val activeRequestRef = AtomicReference<SearchRequest?>(null)
    private val _currentRequest = MutableStateFlow<SearchRequest?>(null)
    val currentRequest: StateFlow<SearchRequest?> = _currentRequest.asStateFlow()

    private val _statusText = MutableStateFlow("Preparing embedded search browser…")
    val statusText: StateFlow<String> = _statusText.asStateFlow()

    private val _captchaActive = MutableStateFlow(false)
    val captchaActive: StateFlow<Boolean> = _captchaActive.asStateFlow()

    private val _resumeCaptchaSignal = MutableStateFlow(0)
    val resumeCaptchaSignal: StateFlow<Int> = _resumeCaptchaSignal.asStateFlow()

    @Volatile
    private var nextId = 1L

    fun createRequest(
        query: String,
        searchUrl: String,
        destinationPlatform: SocialPlatform?,
        visibleToUser: Boolean,
        progressLabel: String? = null,
        searchEngine: SearchEngine = BravePageClassifier.detectSearchEngine(searchUrl)
    ): SearchRequest {
        cancelActive("Superseded by a new search request.")
        val req = SearchRequest(
            id = nextId++,
            query = query,
            searchUrl = searchUrl,
            destinationPlatform = destinationPlatform,
            visibleToUser = visibleToUser,
            deferred = CompletableDeferred(),
            progressLabel = progressLabel,
            searchEngine = searchEngine
        )
        activeRequestRef.set(req)
        _currentRequest.value = req
        _captchaActive.value = false
        _statusText.value = "Opening ${searchEngine.displayName}…"
        return req
    }

    fun updateStatus(text: String) {
        _statusText.value = text
    }

    fun setCaptchaActive(active: Boolean) {
        _captchaActive.value = active
    }

    fun notifyUserCompletedCaptcha() {
        _captchaActive.value = false
        _resumeCaptchaSignal.value += 1
    }

    fun completeSuccess(requestId: Long, result: SearchResultCollection) {
        val current = activeRequestRef.get() ?: return
        if (current.id != requestId) return
        if (activeRequestRef.compareAndSet(current, null)) {
            _currentRequest.value = null
            _captchaActive.value = false
            current.deferred.complete(result)
        }
    }

    fun completeFailure(
        requestId: Long,
        message: String,
        diagnostics: ExtractionDiagnostics? = null,
        isCaptchaChallenge: Boolean = false,
        recoverableHint: String? = null
    ) {
        val current = activeRequestRef.get() ?: return
        if (current.id != requestId) return
        if (activeRequestRef.compareAndSet(current, null)) {
            _currentRequest.value = null
            _captchaActive.value = false
            current.deferred.completeExceptionally(
                BraveSearchException(
                    message = message,
                    diagnostics = diagnostics,
                    isCaptchaChallenge = isCaptchaChallenge,
                    recoverableHint = recoverableHint
                )
            )
        }
    }

    fun cancelActive(reason: String = "Search cancelled by user.") {
        val current = activeRequestRef.getAndSet(null) ?: return
        _currentRequest.value = null
        _captchaActive.value = false
        if (!current.deferred.isCompleted) {
            current.deferred.completeExceptionally(
                BraveSearchException(
                    message = reason,
                    recoverableHint = "Trigger CrossProfile again to retry."
                )
            )
        }
    }
}
