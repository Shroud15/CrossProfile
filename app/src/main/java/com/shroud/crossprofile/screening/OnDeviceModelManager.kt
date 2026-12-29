package com.shroud.crossprofile.screening

import android.content.Context
import com.shroud.crossprofile.core.util.SafeLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Downloads, tracks, verifies, and deletes on-device ONNX Runtime model packs inside
 * `filesDir/onnx_models/`.
 */
class OnDeviceModelManager(private val context: Context) {

    data class DownloadState(
        val packId: String,
        val progress: Float, // 0f..1f byte-weighted across the entire pack
        val isIndeterminate: Boolean = false,
        val downloadedBytes: Long = 0L,
        val totalBytes: Long = 0L,
        val currentFileName: String = "",
        val fileIndex: Int = 1,
        val totalFiles: Int = 1,
        val statusText: String = ""
    ) {
        val percent: Int get() = (progress.coerceIn(0f, 1f) * 100f).toInt()
    }

    data class WeightedProgress(
        val progress: Float,
        val downloadedBytes: Long,
        val totalBytes: Long,
        val isIndeterminate: Boolean
    )

    private val rootDir = File(context.filesDir, "onnx_models").apply { mkdirs() }
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val managerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var activeJob: Job? = null

    private val _activeDownload = MutableStateFlow<DownloadState?>(null)
    val activeDownload: StateFlow<DownloadState?> = _activeDownload.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    private val _installedPackIds = MutableStateFlow(scanInstalled())
    val installedPackIds: StateFlow<Set<String>> = _installedPackIds.asStateFlow()

    fun clearError() {
        _lastError.value = null
    }

    fun startDownload(pack: OnDeviceModelCatalog.ModelPack) {
        if (activeJob?.isActive == true) return
        _lastError.value = null
        activeJob = managerScope.launch {
            val res = downloadPack(pack)
            res.onFailure { err ->
                if (err !is CancellationException) {
                    _lastError.value = "Download failed for ${pack.displayName}: ${err.message}"
                }
            }
            activeJob = null
        }
    }

    fun cancelDownload() {
        activeJob?.cancel()
        activeJob = null
        _activeDownload.value = null
    }

    fun artifactFile(artifact: OnDeviceModelCatalog.ModelArtifact): File =
        File(rootDir, artifact.fileName)

    fun isPackInstalled(packId: String): Boolean {
        val pack = OnDeviceModelCatalog.findPack(packId) ?: return false
        return pack.artifacts.all { art ->
            val f = artifactFile(art)
            f.exists() && f.length() > 100L
        }
    }

    fun hasAnyVisionOrTextModel(): Boolean = canRunScreening(_installedPackIds.value)

    fun totalDiskUsageBytes(): Long =
        rootDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }

    suspend fun downloadPack(pack: OnDeviceModelCatalog.ModelPack): Result<Unit> =
        withContext(Dispatchers.IO) {
            try {
                val totalCount = pack.artifacts.size
                val estimatedSizes = LongArray(totalCount) {
                    pack.artifacts[it].approxBytes.coerceAtLeast(1L)
                }
                var completedBytesBefore = 0L

                pack.artifacts.forEachIndexed { idx, artifact ->
                    currentCoroutineContext().ensureActive()
                    val dest = artifactFile(artifact)
                    dest.parentFile?.mkdirs()
                    val temp = File(dest.parentFile, "${dest.name}.part")
                    val shortName = artifact.fileName.substringAfterLast('/')
                    val remainingAfter = ((idx + 1) until totalCount).sumOf { estimatedSizes[it] }
                    val initWp = computeWeightedProgress(
                        completedBytesBefore = completedBytesBefore,
                        currentCopied = 0L,
                        contentLength = -1L,
                        currentApproxBytes = estimatedSizes[idx],
                        remainingApproxBytes = remainingAfter
                    )
                    _activeDownload.value = DownloadState(
                        packId = pack.id,
                        progress = initWp.progress,
                        isIndeterminate = false,
                        downloadedBytes = initWp.downloadedBytes,
                        totalBytes = initWp.totalBytes,
                        currentFileName = shortName,
                        fileIndex = idx + 1,
                        totalFiles = totalCount,
                        statusText = "Connecting… (${formatBytes(initWp.downloadedBytes)} / ${formatBytes(initWp.totalBytes)})"
                    )

                    val candidateUrls = buildList {
                        add(artifact.url)
                        addAll(artifact.fallbackUrls)
                    }.distinct()
                    var lastErr: Exception? = null
                    var downloaded = false
                    var downloadedFileSize = 0L
                    for ((uIdx, candidateUrl) in candidateUrls.withIndex()) {
                        try {
                            currentCoroutineContext().ensureActive()
                            if (uIdx > 0) {
                                SafeLogger.w(TAG, "Retrying ${artifact.fileName} from fallback mirror #$uIdx")
                                _activeDownload.value = DownloadState(
                                    packId = pack.id,
                                    progress = initWp.progress,
                                    isIndeterminate = false,
                                    downloadedBytes = initWp.downloadedBytes,
                                    totalBytes = initWp.totalBytes,
                                    currentFileName = shortName,
                                    fileIndex = idx + 1,
                                    totalFiles = totalCount,
                                    statusText = "Trying fallback mirror…"
                                )
                            }
                            if (temp.exists()) temp.delete()
                            val req = Request.Builder()
                                .url(candidateUrl)
                                .header("Accept-Encoding", "identity")
                                .get()
                                .build()
                            httpClient.newCall(req).execute().use { res ->
                                if (!res.isSuccessful) {
                                    throw IllegalStateException("HTTP ${res.code} downloading ${artifact.fileName}")
                                }
                                val body = res.body ?: throw IllegalStateException("Empty body for ${artifact.fileName}")
                                val contentLen = body.contentLength()
                                var copied = 0L
                                var lastEmitMs = 0L
                                val buf = ByteArray(16 * 1024)
                                body.byteStream().use { input ->
                                    FileOutputStream(temp).use { output ->
                                        while (true) {
                                            currentCoroutineContext().ensureActive()
                                            val n = input.read(buf)
                                            if (n <= 0) break
                                            output.write(buf, 0, n)
                                            copied += n
                                            val nowMs = System.currentTimeMillis()
                                            if (nowMs - lastEmitMs >= PROGRESS_EMIT_INTERVAL_MS) {
                                                lastEmitMs = nowMs
                                                val wp = computeWeightedProgress(
                                                    completedBytesBefore = completedBytesBefore,
                                                    currentCopied = copied,
                                                    contentLength = contentLen,
                                                    currentApproxBytes = estimatedSizes[idx],
                                                    remainingApproxBytes = remainingAfter
                                                )
                                                _activeDownload.value = DownloadState(
                                                    packId = pack.id,
                                                    progress = wp.progress,
                                                    isIndeterminate = wp.isIndeterminate,
                                                    downloadedBytes = wp.downloadedBytes,
                                                    totalBytes = wp.totalBytes,
                                                    currentFileName = shortName,
                                                    fileIndex = idx + 1,
                                                    totalFiles = totalCount,
                                                    statusText = if (wp.isIndeterminate || wp.totalBytes <= 0L) {
                                                        "${formatBytes(wp.downloadedBytes)} downloaded…"
                                                    } else {
                                                        "${formatBytes(wp.downloadedBytes)} / ${formatBytes(wp.totalBytes)}"
                                                    }
                                                )
                                            }
                                        }
                                    }
                                }
                                val wpFinal = computeWeightedProgress(
                                    completedBytesBefore = completedBytesBefore,
                                    currentCopied = copied,
                                    contentLength = copied.coerceAtLeast(1L),
                                    currentApproxBytes = estimatedSizes[idx],
                                    remainingApproxBytes = remainingAfter
                                )
                                _activeDownload.value = DownloadState(
                                    packId = pack.id,
                                    progress = wpFinal.progress,
                                    isIndeterminate = false,
                                    downloadedBytes = wpFinal.downloadedBytes,
                                    totalBytes = wpFinal.totalBytes,
                                    currentFileName = shortName,
                                    fileIndex = idx + 1,
                                    totalFiles = totalCount,
                                    statusText = "${formatBytes(wpFinal.downloadedBytes)} / ${formatBytes(wpFinal.totalBytes)}"
                                )
                            }
                            if (!temp.exists() || temp.length() < 100L) {
                                temp.delete()
                                throw IllegalStateException("Downloaded file ${artifact.fileName} is empty or corrupted.")
                            }
                            downloadedFileSize = temp.length()
                            downloaded = true
                            break
                        } catch (e: CancellationException) {
                            temp.delete()
                            throw e
                        } catch (e: Exception) {
                            temp.delete()
                            lastErr = e
                        }
                    }
                    if (!downloaded) {
                        throw lastErr ?: IllegalStateException("Failed downloading ${artifact.fileName}")
                    }
                    if (dest.exists()) dest.delete()
                    if (!temp.renameTo(dest)) {
                        temp.copyTo(dest, overwrite = true)
                        temp.delete()
                    }
                    completedBytesBefore += downloadedFileSize
                }

                _installedPackIds.value = scanInstalled()
                SafeLogger.i(TAG, "Installed ONNX model pack: ${pack.id}")
                Result.success(Unit)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                SafeLogger.e(TAG, "Failed downloading model pack ${pack.id}", e)
                Result.failure(e)
            } finally {
                _activeDownload.value = null
            }
        }

    fun deletePack(packId: String) {
        val pack = OnDeviceModelCatalog.findPack(packId) ?: return
        pack.artifacts.forEach { art ->
            runCatching { artifactFile(art).delete() }
        }
        _installedPackIds.value = scanInstalled()
    }

    private fun scanInstalled(): Set<String> =
        OnDeviceModelCatalog.allPacks.filter { isPackInstalled(it.id) }.map { it.id }.toSet()

    companion object {
        private const val TAG = "OnDeviceModelManager"
        private const val PROGRESS_EMIT_INTERVAL_MS = 80L

        /**
         * Returns true only when enough models are downloaded for [OnDeviceScreenshotScreener]
         * to actually execute (YuNet Face, YOLO11n Person, or PP-OCRv3 Detector + at least 1 OCR script).
         */
        fun canRunScreening(installedIds: Set<String>): Boolean =
            OnDeviceModelCatalog.yunetFacePack.id in installedIds ||
                OnDeviceModelCatalog.yolo11nPersonPack.id in installedIds ||
                canRunOcr(installedIds)

        /**
         * Returns true only when both the base PP-OCRv3 detector and at least one script pack are installed.
         */
        fun canRunOcr(installedIds: Set<String>): Boolean =
            OnDeviceModelCatalog.ocrDetectorPack.id in installedIds &&
                installedIds.any { it.startsWith("ocr_lang_") }

        /**
         * Computes smooth byte-weighted download progress across single- and multi-file packs.
         */
        fun computeWeightedProgress(
            completedBytesBefore: Long,
            currentCopied: Long,
            contentLength: Long,
            currentApproxBytes: Long,
            remainingApproxBytes: Long
        ): WeightedProgress {
            val safeBefore = completedBytesBefore.coerceAtLeast(0L)
            val safeCopied = currentCopied.coerceAtLeast(0L)
            val safeRemaining = remainingApproxBytes.coerceAtLeast(0L)
            val packDownloaded = safeBefore + safeCopied

            return if (contentLength > 0L) {
                val packTotal = (safeBefore + contentLength + safeRemaining).coerceAtLeast(packDownloaded.coerceAtLeast(1L))
                val frac = (packDownloaded.toDouble() / packTotal.toDouble()).toFloat().coerceIn(0f, 0.999f)
                WeightedProgress(
                    progress = frac,
                    downloadedBytes = packDownloaded,
                    totalBytes = packTotal,
                    isIndeterminate = false
                )
            } else {
                val safeApprox = currentApproxBytes.coerceAtLeast(1L)
                if (safeCopied <= safeApprox) {
                    val packTotal = (safeBefore + safeApprox + safeRemaining).coerceAtLeast(1L)
                    val frac = (packDownloaded.toDouble() / packTotal.toDouble()).toFloat().coerceIn(0f, 0.95f)
                    WeightedProgress(
                        progress = frac,
                        downloadedBytes = packDownloaded,
                        totalBytes = packTotal,
                        isIndeterminate = false
                    )
                } else {
                    WeightedProgress(
                        progress = 0f,
                        downloadedBytes = packDownloaded,
                        totalBytes = 0L,
                        isIndeterminate = true
                    )
                }
            }
        }

        fun formatBytes(bytes: Long): String {
            val b = bytes.coerceAtLeast(0L)
            return when {
                b >= 1_000_000L -> String.format(Locale.US, "%.1f MB", b / 1_000_000.0)
                b >= 1_000L -> "${b / 1_000L} KB"
                else -> "$b B"
            }
        }
    }
}
