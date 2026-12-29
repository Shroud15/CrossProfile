package com.shroud.crossprofile.screening

import android.content.Context
import com.shroud.crossprofile.core.util.SafeLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

/**
 * Downloads, tracks, verifies, and deletes on-device ONNX Runtime model packs inside
 * `filesDir/onnx_models/`.
 */
class OnDeviceModelManager(private val context: Context) {

    data class DownloadState(
        val packId: String,
        val progress: Float, // 0f..1f
        val statusText: String
    )

    private val rootDir = File(context.filesDir, "onnx_models").apply { mkdirs() }
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val _activeDownload = MutableStateFlow<DownloadState?>(null)
    val activeDownload: StateFlow<DownloadState?> = _activeDownload.asStateFlow()

    private val _installedPackIds = MutableStateFlow(scanInstalled())
    val installedPackIds: StateFlow<Set<String>> = _installedPackIds.asStateFlow()

    fun artifactFile(artifact: OnDeviceModelCatalog.ModelArtifact): File =
        File(rootDir, artifact.fileName)

    fun isPackInstalled(packId: String): Boolean {
        val pack = OnDeviceModelCatalog.findPack(packId) ?: return false
        return pack.artifacts.all { art ->
            val f = artifactFile(art)
            f.exists() && f.length() > 100L
        }
    }

    fun hasAnyVisionOrTextModel(): Boolean =
        isPackInstalled(OnDeviceModelCatalog.yunetFacePack.id) ||
            isPackInstalled(OnDeviceModelCatalog.yolo11nPersonPack.id) ||
            isPackInstalled(OnDeviceModelCatalog.ocrDetectorPack.id)

    fun totalDiskUsageBytes(): Long =
        rootDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }

    suspend fun downloadPack(pack: OnDeviceModelCatalog.ModelPack): Result<Unit> =
        withContext(Dispatchers.IO) {
            try {
                val totalCount = pack.artifacts.size
                pack.artifacts.forEachIndexed { idx, artifact ->
                    val dest = artifactFile(artifact)
                    dest.parentFile?.mkdirs()
                    val temp = File(dest.parentFile, "${dest.name}.part")
                    _activeDownload.value = DownloadState(
                        packId = pack.id,
                        progress = idx.toFloat() / totalCount.toFloat(),
                        statusText = "Downloading ${artifact.fileName.substringAfterLast('/')}…"
                    )

                    val candidateUrls = buildList {
                        add(artifact.url)
                        addAll(artifact.fallbackUrls)
                    }.distinct()
                    var lastErr: Exception? = null
                    var downloaded = false
                    for ((uIdx, candidateUrl) in candidateUrls.withIndex()) {
                        try {
                            if (uIdx > 0) {
                                SafeLogger.w(TAG, "Retrying ${artifact.fileName} from fallback mirror #$uIdx")
                                _activeDownload.value = DownloadState(
                                    packId = pack.id,
                                    progress = idx.toFloat() / totalCount.toFloat(),
                                    statusText = "Trying fallback mirror for ${artifact.fileName.substringAfterLast('/')}…"
                                )
                            }
                            if (temp.exists()) temp.delete()
                            val req = Request.Builder().url(candidateUrl).get().build()
                            httpClient.newCall(req).execute().use { res ->
                                if (!res.isSuccessful) {
                                    throw IllegalStateException("HTTP ${res.code} downloading ${artifact.fileName}")
                                }
                                val body = res.body ?: throw IllegalStateException("Empty body for ${artifact.fileName}")
                                val contentLen = body.contentLength()
                                var copied = 0L
                                val buf = ByteArray(16 * 1024)
                                body.byteStream().use { input ->
                                    FileOutputStream(temp).use { output ->
                                        while (true) {
                                            val n = input.read(buf)
                                            if (n <= 0) break
                                            output.write(buf, 0, n)
                                            copied += n
                                            if (contentLen > 0) {
                                                val artFrac = copied.toFloat() / contentLen.toFloat()
                                                _activeDownload.value = DownloadState(
                                                    packId = pack.id,
                                                    progress = (idx + artFrac) / totalCount.toFloat(),
                                                    statusText = "${(artFrac * 100).toInt()}% • ${copied / 1024} KB"
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            if (!temp.exists() || temp.length() < 100L) {
                                temp.delete()
                                throw IllegalStateException("Downloaded file ${artifact.fileName} is empty or corrupted.")
                            }
                            downloaded = true
                            break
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
                }

                _installedPackIds.value = scanInstalled()
                SafeLogger.i(TAG, "Installed ONNX model pack: ${pack.id}")
                Result.success(Unit)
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
    }
}
