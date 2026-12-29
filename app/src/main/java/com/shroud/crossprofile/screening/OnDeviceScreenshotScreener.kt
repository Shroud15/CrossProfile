package com.shroud.crossprofile.screening

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import com.shroud.crossprofile.core.util.SafeLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.nio.FloatBuffer
import java.nio.LongBuffer
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min

/**
 * Staged early-exit on-device ONNX Runtime screenshot screening pipeline:
 *
 * 1. **YuNet Face Detector** (resident ~0.23 MB, letterboxed 640×640, threshold 0.60)
 *    -> Immediate early-exit `PASS_FACE` if any face is found.
 * 2. **YOLO11n Person Detector** (resident if installed, COCO class 0, threshold 0.55)
 *    -> Early-exit `PASS_PERSON` if any person body is found.
 * 3. **PP-OCRv3 Mobile** (resident `det_v3.onnx` ~2.4 MB + on-demand modular script recognizers)
 *    -> Extracts text across enabled scripts and strips UI noise via [OnDeviceTextFilter].
 * 4. **Multilingual NER** (`riidact/ner-multilingual` INT8 103-lang or `Xenova` 10-lang fallback)
 *    -> Loaded ON DEMAND, strictly filtered for `PER` entities, and immediately closed to free RAM!
 *
 * Uses reusable buffers + XNNPACK/NNAPI-friendly ORT SessionOptions for snappy mobile execution.
 */
class OnDeviceScreenshotScreener(
    private val modelManager: OnDeviceModelManager
) {
    sealed class ScreeningResult {
        data class Pass(val stage: String, val detail: String, val latencyMs: Long) : ScreeningResult()
        data class Skip(val reason: String, val latencyMs: Long) : ScreeningResult()
        data class ModelsMissing(val detail: String) : ScreeningResult()
    }

    private val mutex = Mutex()
    private val ortEnv: OrtEnvironment by lazy { OrtEnvironment.getEnvironment() }

    // Resident lightweight vision sessions + universal OCR detector
    private var yunetSession: OrtSession? = null
    private var yoloSession: OrtSession? = null
    private var ocrDetSession: OrtSession? = null

    // Reusable 640x640 RGB CHW float buffer to minimize GC spikes across captures
    private val visionInputBuffer = FloatArray(3 * INPUT_SIZE * INPUT_SIZE)
    private val visionPixelBuffer = IntArray(INPUT_SIZE * INPUT_SIZE)

    private val json = Json { ignoreUnknownKeys = true }

    suspend fun screen(
        jpegBytes: ByteArray,
        enabledOcrLanguages: Set<String>,
        nerModelId: String
    ): ScreeningResult = withContext(Dispatchers.Default) {
        mutex.withLock {
            val startMs = System.currentTimeMillis()
            if (!modelManager.hasAnyVisionOrTextModel()) {
                return@withLock ScreeningResult.ModelsMissing(
                    "Download at least YuNet Face Detector (0.23 MB) in Settings → On-Device Models to enable token-saving screening."
                )
            }

            val rawBitmap = BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.size)
                ?: return@withLock ScreeningResult.Skip("Could not decode screenshot bitmap.", 0L)

            val letterboxed = createLetterboxedBitmap(rawBitmap, INPUT_SIZE)
            if (!rawBitmap.isRecycled) rawBitmap.recycle()

            try {
                // ---------- STAGE 1: YuNet Face Detection (640x640) ----------
                if (modelManager.isPackInstalled(OnDeviceModelCatalog.yunetFacePack.id)) {
                    val hasFace = runCatching { runYuNetFaceCheck(letterboxed) }
                        .onFailure { SafeLogger.w(TAG, "YuNet inference error: ${it.message}") }
                        .getOrDefault(false)
                    if (hasFace) {
                        val ms = System.currentTimeMillis() - startMs
                        SafeLogger.i(TAG, "Screening PASS (YuNet face) in ${ms}ms")
                        return@withLock ScreeningResult.Pass("YuNet Face", "Human face detected on-device", ms)
                    }
                }

                // ---------- STAGE 2: YOLO11n Person Detection (COCO class 0) ----------
                if (modelManager.isPackInstalled(OnDeviceModelCatalog.yolo11nPersonPack.id)) {
                    val hasPerson = runCatching { runYoloPersonCheck(letterboxed) }
                        .onFailure { SafeLogger.w(TAG, "YOLO11n inference error: ${it.message}") }
                        .getOrDefault(false)
                    if (hasPerson) {
                        val ms = System.currentTimeMillis() - startMs
                        SafeLogger.i(TAG, "Screening PASS (YOLO11n person) in ${ms}ms")
                        return@withLock ScreeningResult.Pass("YOLO11n Person", "Person detected on-device", ms)
                    }
                }

                // ---------- STAGE 3: PP-OCRv5 Text Extraction (On-demand recognizers) ----------
                val ocrDetReady = modelManager.isPackInstalled(OnDeviceModelCatalog.ocrDetectorPack.id)
                val availableLangPacks = enabledOcrLanguages
                    .mapNotNull { lang -> OnDeviceModelCatalog.findPack("ocr_lang_$lang") }
                    .filter { modelManager.isPackInstalled(it.id) }

                if (ocrDetReady && availableLangPacks.isNotEmpty()) {
                    val extractedLines = runCatching {
                        runOcrExtraction(letterboxed, availableLangPacks)
                    }.onFailure {
                        SafeLogger.w(TAG, "OCR extraction error: ${it.message}")
                    }.getOrDefault(emptyList())

                    val cleanedText = OnDeviceTextFilter.cleanOcrLines(extractedLines)
                    if (cleanedText.isNotBlank()) {
                        // ---------- STAGE 4: Multilingual NER (On-demand load & immediate release) ----------
                        val nerPack = resolveInstalledNerPack(nerModelId)
                        if (nerPack != null) {
                            val hasPersonName = runCatching {
                                runOnDemandNerPerCheck(nerPack, cleanedText)
                            }.onFailure {
                                SafeLogger.w(TAG, "NER inference error: ${it.message}")
                            }.getOrDefault(false)

                            if (hasPersonName) {
                                val ms = System.currentTimeMillis() - startMs
                                SafeLogger.i(TAG, "Screening PASS (PER name via ${nerPack.id}) in ${ms}ms")
                                return@withLock ScreeningResult.Pass(
                                    "OCR + NER (${nerPack.displayName})",
                                    "Person name detected in screenshot text",
                                    ms
                                )
                            }
                        } else if (cleanedText.lines().any { line -> looksLikePotentialNameLine(line) }) {
                            // If OCR is installed but user hasn't downloaded the 135–178 MB NER pack yet,
                            // avoid false negatives on clear multi-word proper-name text lines.
                            val ms = System.currentTimeMillis() - startMs
                            return@withLock ScreeningResult.Pass(
                                "OCR (NER pack not installed)",
                                "Possible name text detected (install NER pack for strict PER filtering)",
                                ms
                            )
                        }
                    }
                }

                val ms = System.currentTimeMillis() - startMs
                SafeLogger.i(TAG, "Screening SKIP (no face/person/name) in ${ms}ms")
                ScreeningResult.Skip(
                    "No face, person, or person name detected on-device — skipped AI to save tokens.",
                    ms
                )
            } finally {
                if (!letterboxed.isRecycled) letterboxed.recycle()
            }
        }
    }

    private fun runYuNetFaceCheck(bitmap: Bitmap): Boolean {
        val session = getOrLoadYuNet() ?: return false
        fillBgrBufferRaw255(bitmap)
        val inputName = session.inputNames.firstOrNull() ?: "input"
        val shape = longArrayOf(1, 3, INPUT_SIZE.toLong(), INPUT_SIZE.toLong())
        val tensor = OnnxTensor.createTensor(ortEnv, FloatBuffer.wrap(visionInputBuffer), shape)
        tensor.use {
            session.run(mapOf(inputName to it)).use { outputs ->
                // YuNet outputs cls_8, cls_16, cls_32, obj_8, obj_16, obj_32 (each [1, N, 1])
                val names = session.outputNames.toList()
                val clsByStride = mutableMapOf<String, FloatArray>()
                val objByStride = mutableMapOf<String, FloatArray>()
                for ((idx, name) in names.withIndex()) {
                    val value = outputs.get(idx).value
                    val flat = flattenFloatArray(value) ?: continue
                    val lower = name.lowercase()
                    when {
                        lower.startsWith("cls_") -> clsByStride[lower.removePrefix("cls_")] = flat
                        lower.startsWith("obj_") -> objByStride[lower.removePrefix("obj_")] = flat
                    }
                }
                for ((stride, clsArr) in clsByStride) {
                    val objArr = objByStride[stride] ?: continue
                    val count = min(clsArr.size, objArr.size)
                    for (i in 0 until count) {
                        val cls = clsArr[i].coerceIn(0f, 1f)
                        val obj = objArr[i].coerceIn(0f, 1f)
                        val score = kotlin.math.sqrt((cls * obj).toDouble()).toFloat()
                        if (score >= YUNET_FACE_THRESHOLD) {
                            return true
                        }
                    }
                }
                // Fallback for single combined output tensor [N, 15] where last column is score
                if (clsByStride.isEmpty() && outputs.size() > 0) {
                    val first = flattenFloatArray(outputs.get(0).value) ?: return false
                    var i = 14
                    while (i < first.size) {
                        if (first[i] >= YUNET_FACE_THRESHOLD) return true
                        i += 15
                    }
                }
            }
        }
        return false
    }

    private fun runYoloPersonCheck(bitmap: Bitmap): Boolean {
        val session = getOrLoadYolo() ?: return false
        fillRgbBufferNormalized(bitmap)
        val inputName = session.inputNames.firstOrNull() ?: "images"
        val shape = longArrayOf(1, 3, INPUT_SIZE.toLong(), INPUT_SIZE.toLong())
        val tensor = OnnxTensor.createTensor(ortEnv, FloatBuffer.wrap(visionInputBuffer), shape)
        tensor.use {
            session.run(mapOf(inputName to it)).use { outputs ->
                val raw = outputs.get(0).value
                // Support both Ultralytics layouts:
                // - [1, 84, 8400] (channel-first: row 4 is COCO class 0 person)
                // - [1, 8400, 84] (anchor-first: column 4 is COCO class 0 person)
                val arr3d = raw as? Array<*> ?: return false
                val batch = arr3d.firstOrNull() as? Array<*> ?: return false
                if (batch.isEmpty()) return false
                val firstRow = batch[0] as? FloatArray ?: return false
                if (batch.size in 80..90 && firstRow.size > 100) {
                    // [1, 84, 8400]
                    val personScores = batch[4] as? FloatArray
                    if (personScores != null && personScores.any { it >= YOLO_PERSON_THRESHOLD }) {
                        return true
                    }
                } else if (batch.size > 100 && firstRow.size in 80..90) {
                    // [1, 8400, 84]
                    for (anchor in batch) {
                        val cols = anchor as? FloatArray ?: continue
                        if (cols.size > 4 && cols[4] >= YOLO_PERSON_THRESHOLD) {
                            return true
                        }
                    }
                }
            }
        }
        return false
    }

    private fun runOcrExtraction(
        letterboxed: Bitmap,
        langPacks: List<OnDeviceModelCatalog.ModelPack>
    ): List<String> {
        val detSession = getOrLoadOcrDet() ?: return emptyList()
        val detBoxes = runOcrDetectorBoxes(detSession, letterboxed)
        if (detBoxes.isEmpty()) return emptyList()

        val collected = mutableListOf<String>()
        for (pack in langPacks) {
            val recFile = modelManager.artifactFile(pack.artifacts[0])
            val dictFile = modelManager.artifactFile(pack.artifacts[1])
            if (!recFile.exists() || !dictFile.exists()) continue
            val dict = runCatching { dictFile.readLines().filter { it.isNotEmpty() } }.getOrNull().orEmpty()
            if (dict.isEmpty()) continue

            // Load modular script recognizer ON DEMAND and immediately close to protect RAM
            var recSession: OrtSession? = null
            try {
                recSession = createSession(recFile)
                val inputName = recSession.inputNames.firstOrNull() ?: "x"
                for (box in detBoxes.take(MAX_OCR_LINES)) {
                    val crop = safeCrop(letterboxed, box) ?: continue
                    val resized = Bitmap.createScaledBitmap(crop, OCR_REC_WIDTH, OCR_REC_HEIGHT, true)
                    if (crop !== letterboxed && !crop.isRecycled) crop.recycle()
                    try {
                        val recTensorBuf = encodeOcrRecognizerTensor(resized)
                        val shape = longArrayOf(1, 3, OCR_REC_HEIGHT.toLong(), OCR_REC_WIDTH.toLong())
                        OnnxTensor.createTensor(ortEnv, FloatBuffer.wrap(recTensorBuf), shape).use { tensor ->
                            recSession.run(mapOf(inputName to tensor)).use { outs ->
                                val decoded = decodeCtcGreedy(outs.get(0).value, dict)
                                if (decoded.length >= 2) collected.add(decoded)
                            }
                        }
                    } finally {
                        if (!resized.isRecycled) resized.recycle()
                    }
                }
            } finally {
                runCatching { recSession?.close() }
            }
        }
        return collected
    }

    private fun runOcrDetectorBoxes(session: OrtSession, bitmap: Bitmap): List<android.graphics.Rect> {
        fillRgbBufferImageNet(bitmap)
        val inputName = session.inputNames.firstOrNull() ?: "x"
        val shape = longArrayOf(1, 3, INPUT_SIZE.toLong(), INPUT_SIZE.toLong())
        val boxes = mutableListOf<android.graphics.Rect>()
        OnnxTensor.createTensor(ortEnv, FloatBuffer.wrap(visionInputBuffer), shape).use { tensor ->
            session.run(mapOf(inputName to tensor)).use { outs ->
                val flat = flattenFloatArray(outs.get(0).value) ?: return emptyList()
                // Find active horizontal text bands directly from probability map (fast grid scan)
                val grid = 32
                val cell = INPUT_SIZE / grid
                var inBand = false
                var bandStart = 0
                var bandMinX = grid
                var bandMaxX = 0

                fun flushBand(endRow: Int) {
                    val left = (bandMinX * cell - 4).coerceAtLeast(0)
                    val right = ((bandMaxX + 1) * cell + 6).coerceAtMost(INPUT_SIZE)
                    val top = (bandStart * cell - 4).coerceAtLeast(0)
                    val bottom = (endRow * cell + 6).coerceAtMost(INPUT_SIZE)
                    if (bottom - top >= 10 && right - left >= 16) {
                        boxes.add(android.graphics.Rect(left, top, right, bottom))
                    }
                }

                for (gy in 0 until grid) {
                    var activeCols = 0
                    var minX = grid
                    var maxX = 0
                    for (gx in 0 until grid) {
                        val py = gy * cell + cell / 2
                        val px = gx * cell + cell / 2
                        val idx = py * INPUT_SIZE + px
                        if (idx < flat.size && flat[idx] >= 0.35f) {
                            activeCols++
                            if (gx < minX) minX = gx
                            if (gx > maxX) maxX = gx
                        }
                    }
                    if (activeCols >= 2) {
                        if (!inBand) {
                            inBand = true
                            bandStart = gy
                            bandMinX = minX
                            bandMaxX = maxX
                        } else {
                            if (minX < bandMinX) bandMinX = minX
                            if (maxX > bandMaxX) bandMaxX = maxX
                        }
                    } else if (inBand) {
                        inBand = false
                        flushBand(gy)
                    }
                }
                if (inBand) {
                    flushBand(grid)
                }
            }
        }
        return boxes
    }

    /**
     * Loads the quantized multilingual NER session ON DEMAND, tokenizes cleaned text,
     * checks strictly for `PER` (`B-PER`/`I-PER`) entity tags, and IMMEDIATELY closes the session.
     */
    private fun runOnDemandNerPerCheck(
        pack: OnDeviceModelCatalog.ModelPack,
        cleanedText: String
    ): Boolean {
        val modelFile = modelManager.artifactFile(pack.artifacts[0])
        val tokenizerFile = modelManager.artifactFile(pack.artifacts[1])
        val configFile = modelManager.artifactFile(pack.artifacts[2])
        if (!modelFile.exists() || !tokenizerFile.exists() || !configFile.exists()) return false

        val perLabelIds = parsePerLabelIds(configFile)
        if (perLabelIds.isEmpty()) return false

        val vocab = parseMinimalVocab(tokenizerFile)
        if (vocab.isEmpty()) return false

        val tokenIds = encodeSimpleWordPiece(cleanedText, vocab, maxLen = 128)
        val attentionMask = LongArray(tokenIds.size) { 1L }
        val shape = longArrayOf(1, tokenIds.size.toLong())

        var session: OrtSession? = null
        return try {
            session = createSession(modelFile)
            val inputs = mutableMapOf<String, OnnxTensor>()
            val idsTensor = OnnxTensor.createTensor(ortEnv, LongBuffer.wrap(tokenIds), shape)
            val maskTensor = OnnxTensor.createTensor(ortEnv, LongBuffer.wrap(attentionMask), shape)
            inputs["input_ids"] = idsTensor
            if ("attention_mask" in session.inputNames) inputs["attention_mask"] = maskTensor
            val typeIdsTensor = if ("token_type_ids" in session.inputNames) {
                OnnxTensor.createTensor(ortEnv, LongBuffer.wrap(LongArray(tokenIds.size)), shape)
                    .also { inputs["token_type_ids"] = it }
            } else null

            try {
                session.run(inputs).use { outs ->
                    val raw = outs.get(0).value as? Array<*> ?: return false
                    val seqLogits = raw.firstOrNull() as? Array<*> ?: return false
                    // Skip [CLS] and [SEP] tokens; check strict PER probability threshold
                    for (pos in 1 until seqLogits.size - 1) {
                        val logits = seqLogits[pos] as? FloatArray ?: continue
                        val maxLogit = logits.maxOrNull() ?: continue
                        var bestIdx = 0
                        var expSum = 0.0
                        for (c in logits.indices) {
                            val e = exp((logits[c] - maxLogit).toDouble())
                            expSum += e
                            if (logits[c] > logits[bestIdx]) bestIdx = c
                        }
                        val prob = if (expSum > 0) (exp((logits[bestIdx] - maxLogit).toDouble()) / expSum) else 0.0
                        if (bestIdx in perLabelIds && prob >= NER_PER_THRESHOLD) {
                            return true
                        }
                    }
                }
                false
            } finally {
                idsTensor.close()
                maskTensor.close()
                typeIdsTensor?.close()
            }
        } finally {
            // Immediately release the 135–178 MB NER session to keep RAM usage minimal
            runCatching { session?.close() }
        }
    }

    private fun parsePerLabelIds(configFile: File): Set<Int> {
        return runCatching {
            val root = json.parseToJsonElement(configFile.readText()).jsonObject
            val id2label = root["id2label"]?.jsonObject ?: return emptySet()
            id2label.entries.mapNotNull { (k, v) ->
                val label = v.jsonPrimitive.content.uppercase()
                if (label == "B-PER" || label == "I-PER" || label == "PER" || label.endsWith("-PER")) {
                    k.toIntOrNull()
                } else null
            }.toSet()
        }.getOrDefault(emptySet())
    }

    private fun parseMinimalVocab(tokenizerFile: File): Map<String, Long> {
        return runCatching {
            val root = json.parseToJsonElement(tokenizerFile.readText()).jsonObject
            when (val vocabElem = root["model"]?.jsonObject?.get("vocab")) {
                is JsonObject -> vocabElem.entries.associate { (k, v) ->
                    k to (v.jsonPrimitive.intOrNull?.toLong() ?: 0L)
                }
                is JsonArray -> vocabElem.mapIndexedNotNull { index, elem ->
                    val token = runCatching { elem.jsonPrimitive.content }.getOrNull() ?: return@mapIndexedNotNull null
                    token to index.toLong()
                }.toMap()
                else -> emptyMap()
            }
        }.getOrDefault(emptyMap())
    }

    private fun preTokenizeBertLike(text: String): List<String> {
        val tokens = mutableListOf<String>()
        val current = StringBuilder()
        fun flush() {
            if (current.isNotEmpty()) {
                tokens.add(current.toString())
                current.clear()
            }
        }
        for (ch in text) {
            when {
                ch.isWhitespace() -> flush()
                isBertPunctuationOrCjk(ch) -> {
                    flush()
                    tokens.add(ch.toString())
                }
                else -> current.append(ch)
            }
        }
        flush()
        return tokens
    }

    private fun isBertPunctuationOrCjk(ch: Char): Boolean {
        val code = ch.code
        val isCjk = code in 0x4E00..0x9FFF ||
            code in 0x3400..0x4DBF ||
            code in 0xF900..0xFAFF
        if (isCjk) return true
        val type = Character.getType(ch)
        return type == Character.CONNECTOR_PUNCTUATION.toInt() ||
            type == Character.DASH_PUNCTUATION.toInt() ||
            type == Character.START_PUNCTUATION.toInt() ||
            type == Character.END_PUNCTUATION.toInt() ||
            type == Character.INITIAL_QUOTE_PUNCTUATION.toInt() ||
            type == Character.FINAL_QUOTE_PUNCTUATION.toInt() ||
            type == Character.OTHER_PUNCTUATION.toInt() ||
            type == Character.MATH_SYMBOL.toInt() ||
            type == Character.CURRENCY_SYMBOL.toInt() ||
            type == Character.MODIFIER_SYMBOL.toInt() ||
            type == Character.OTHER_SYMBOL.toInt()
    }

    private fun encodeSimpleWordPiece(text: String, vocab: Map<String, Long>, maxLen: Int): LongArray {
        val cls = vocab["[CLS]"] ?: vocab["<s>"] ?: 101L
        val sep = vocab["[SEP]"] ?: vocab["</s>"] ?: 102L
        val unk = vocab["[UNK]"] ?: vocab["<unk>"] ?: 100L
        val ids = mutableListOf(cls)
        for (word in preTokenizeBertLike(text)) {
            if (ids.size >= maxLen - 1) break
            val direct = vocab[word] ?: vocab[word.lowercase()] ?: vocab["▁$word"]
            if (direct != null) {
                ids.add(direct)
            } else {
                var remaining = word
                var first = true
                while (remaining.isNotEmpty() && ids.size < maxLen - 1) {
                    var matched: Long? = null
                    var end = remaining.length
                    while (end > 0) {
                        val sub = (if (first) "" else "##") + remaining.substring(0, end)
                        val found = vocab[sub] ?: vocab[sub.lowercase()]
                        if (found != null) {
                            matched = found
                            remaining = remaining.substring(end)
                            first = false
                            break
                        }
                        end--
                    }
                    if (matched != null) {
                        ids.add(matched)
                    } else {
                        ids.add(unk)
                        break
                    }
                }
            }
        }
        ids.add(sep)
        return ids.toLongArray()
    }

    private fun decodeCtcGreedy(output: Any?, dict: List<String>): String {
        val arr3d = output as? Array<*> ?: return ""
        val steps = arr3d.firstOrNull() as? Array<*> ?: return ""
        val sb = StringBuilder()
        var prevIdx = 0
        for (stepObj in steps) {
            val probs = stepObj as? FloatArray ?: continue
            var bestIdx = 0
            for (i in 1 until probs.size) {
                if (probs[i] > probs[bestIdx]) bestIdx = i
            }
            if (bestIdx != 0 && bestIdx != prevIdx && bestIdx - 1 < dict.size) {
                sb.append(dict[bestIdx - 1])
            }
            prevIdx = bestIdx
        }
        return sb.toString().trim()
    }

    private fun looksLikePotentialNameLine(line: String): Boolean {
        val words = line.split(' ').filter { it.length >= 2 }
        return words.size in 2..4 && words.all { it.first().isUpperCase() }
    }

    private fun resolveInstalledNerPack(preferredId: String): OnDeviceModelCatalog.ModelPack? {
        val preferred = OnDeviceModelCatalog.findPack(preferredId)
        if (preferred != null && modelManager.isPackInstalled(preferred.id)) return preferred
        if (modelManager.isPackInstalled(OnDeviceModelCatalog.nerRiidactPack.id)) {
            return OnDeviceModelCatalog.nerRiidactPack
        }
        if (modelManager.isPackInstalled(OnDeviceModelCatalog.nerXenovaFallbackPack.id)) {
            return OnDeviceModelCatalog.nerXenovaFallbackPack
        }
        return null
    }

    private fun getOrLoadYuNet(): OrtSession? {
        yunetSession?.let { return it }
        val file = modelManager.artifactFile(OnDeviceModelCatalog.yunetFacePack.artifacts.first())
        if (!file.exists()) return null
        return createSession(file).also { yunetSession = it }
    }

    private fun getOrLoadYolo(): OrtSession? {
        yoloSession?.let { return it }
        val file = modelManager.artifactFile(OnDeviceModelCatalog.yolo11nPersonPack.artifacts.first())
        if (!file.exists()) return null
        return createSession(file).also { yoloSession = it }
    }

    private fun getOrLoadOcrDet(): OrtSession? {
        ocrDetSession?.let { return it }
        val file = modelManager.artifactFile(OnDeviceModelCatalog.ocrDetectorPack.artifacts.first())
        if (!file.exists()) return null
        return createSession(file).also { ocrDetSession = it }
    }

    private fun createSession(modelFile: File): OrtSession {
        val opts = OrtSession.SessionOptions().apply {
            setIntraOpNumThreads(4)
            setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
            // Use reliable XNNPACK/CPU execution (NNAPI causes driver failures & stalls on
            // YuNet/YOLO11n ops on many Android 12-15 devices).
        }
        return ortEnv.createSession(modelFile.absolutePath, opts)
    }

    private fun createLetterboxedBitmap(source: Bitmap, targetSize: Int): Bitmap {
        val out = Bitmap.createBitmap(targetSize, targetSize, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.rgb(114, 114, 114))
        val scale = min(
            targetSize.toFloat() / source.width.toFloat(),
            targetSize.toFloat() / source.height.toFloat()
        )
        val drawW = (source.width * scale).toInt().coerceAtLeast(1)
        val drawH = (source.height * scale).toInt().coerceAtLeast(1)
        val left = (targetSize - drawW) / 2f
        val top = (targetSize - drawH) / 2f
        val dest = android.graphics.RectF(left, top, left + drawW, top + drawH)
        canvas.drawBitmap(source, null, dest, null)
        return out
    }

    private fun fillBgrBufferRaw255(bitmap: Bitmap) {
        bitmap.getPixels(visionPixelBuffer, 0, INPUT_SIZE, 0, 0, INPUT_SIZE, INPUT_SIZE)
        val plane = INPUT_SIZE * INPUT_SIZE
        for (i in 0 until plane) {
            val px = visionPixelBuffer[i]
            visionInputBuffer[i] = Color.blue(px).toFloat()
            visionInputBuffer[plane + i] = Color.green(px).toFloat()
            visionInputBuffer[2 * plane + i] = Color.red(px).toFloat()
        }
    }

    private fun fillRgbBufferNormalized(bitmap: Bitmap) {
        bitmap.getPixels(visionPixelBuffer, 0, INPUT_SIZE, 0, 0, INPUT_SIZE, INPUT_SIZE)
        val plane = INPUT_SIZE * INPUT_SIZE
        for (i in 0 until plane) {
            val px = visionPixelBuffer[i]
            visionInputBuffer[i] = Color.red(px) / 255f
            visionInputBuffer[plane + i] = Color.green(px) / 255f
            visionInputBuffer[2 * plane + i] = Color.blue(px) / 255f
        }
    }

    private fun fillRgbBufferImageNet(bitmap: Bitmap) {
        bitmap.getPixels(visionPixelBuffer, 0, INPUT_SIZE, 0, 0, INPUT_SIZE, INPUT_SIZE)
        val plane = INPUT_SIZE * INPUT_SIZE
        for (i in 0 until plane) {
            val px = visionPixelBuffer[i]
            visionInputBuffer[i] = (Color.red(px) / 255f - 0.485f) / 0.229f
            visionInputBuffer[plane + i] = (Color.green(px) / 255f - 0.456f) / 0.224f
            visionInputBuffer[2 * plane + i] = (Color.blue(px) / 255f - 0.406f) / 0.225f
        }
    }

    private fun encodeOcrRecognizerTensor(bitmap: Bitmap): FloatArray {
        val pixels = IntArray(OCR_REC_WIDTH * OCR_REC_HEIGHT)
        bitmap.getPixels(pixels, 0, OCR_REC_WIDTH, 0, 0, OCR_REC_WIDTH, OCR_REC_HEIGHT)
        val plane = OCR_REC_WIDTH * OCR_REC_HEIGHT
        val buf = FloatArray(3 * plane)
        for (i in 0 until plane) {
            val px = pixels[i]
            buf[i] = (Color.red(px) / 255f - 0.5f) / 0.5f
            buf[plane + i] = (Color.green(px) / 255f - 0.5f) / 0.5f
            buf[2 * plane + i] = (Color.blue(px) / 255f - 0.5f) / 0.5f
        }
        return buf
    }

    private fun safeCrop(bitmap: Bitmap, rect: android.graphics.Rect): Bitmap? {
        val x = rect.left.coerceIn(0, bitmap.width - 1)
        val y = rect.top.coerceIn(0, bitmap.height - 1)
        val w = rect.width().coerceIn(1, bitmap.width - x)
        val h = rect.height().coerceIn(1, bitmap.height - y)
        return runCatching { Bitmap.createBitmap(bitmap, x, y, w, h) }.getOrNull()
    }

    private fun flattenFloatArray(value: Any?): FloatArray? {
        return when (value) {
            is FloatArray -> value
            is Array<*> -> {
                val chunks = value.mapNotNull { flattenFloatArray(it) }
                if (chunks.isEmpty()) return null
                val total = chunks.sumOf { it.size }
                val merged = FloatArray(total)
                var pos = 0
                for (c in chunks) {
                    System.arraycopy(c, 0, merged, pos, c.size)
                    pos += c.size
                }
                merged
            }
            else -> null
        }
    }

    fun releaseAll() {
        runCatching { yunetSession?.close() }
        runCatching { yoloSession?.close() }
        runCatching { ocrDetSession?.close() }
        yunetSession = null
        yoloSession = null
        ocrDetSession = null
    }

    companion object {
        private const val TAG = "OnDeviceScreener"
        private const val INPUT_SIZE = 640
        private const val YUNET_FACE_THRESHOLD = 0.50f
        private const val YOLO_PERSON_THRESHOLD = 0.45f
        private const val NER_PER_THRESHOLD = 0.55
        private const val OCR_REC_WIDTH = 320
        private const val OCR_REC_HEIGHT = 48
        private const val MAX_OCR_LINES = 16
    }
}
