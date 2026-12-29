package com.shroud.crossprofile.screening

/**
 * Verified catalog of on-device ONNX Runtime models downloaded on demand into `filesDir/onnx_models/`
 * so the APK remains lean (~33 MB) while enabling the full staged screening pipeline:
 * YuNet (face) -> YOLO11n (person, with YOLOv8n mirror fallback) -> PP-OCRv3 Mobile det (2.4 MB) + modular script packs -> Multilingual NER (PER).
 */
object OnDeviceModelCatalog {

    data class ModelArtifact(
        val id: String,
        val fileName: String,
        val url: String,
        val approxSizeLabel: String,
        val fallbackUrls: List<String> = emptyList()
    )

    data class ModelPack(
        val id: String,
        val displayName: String,
        val category: PackCategory,
        val description: String,
        val approxSizeLabel: String,
        val artifacts: List<ModelArtifact>,
        val requiredForMinimal: Boolean = false
    )

    enum class PackCategory(val label: String) {
        VISION("Vision (Resident)"),
        OCR_DETECTOR("OCR Detector (Resident)"),
        OCR_LANGUAGE("OCR Script Packs (On-Demand)"),
        NER("Multilingual NER (On-Demand)")
    }

    val yunetFacePack = ModelPack(
        id = "yunet_face",
        displayName = "YuNet Face Detector",
        category = PackCategory.VISION,
        description = "Ultra-tiny ONNX face detector (~15–40 ms). Early-exits immediately if any face is visible.",
        approxSizeLabel = "0.23 MB",
        artifacts = listOf(
            ModelArtifact(
                id = "yunet_onnx",
                fileName = "vision/face_detection_yunet_2023mar.onnx",
                url = "https://huggingface.co/opencv/face_detection_yunet/resolve/main/face_detection_yunet_2023mar.onnx",
                approxSizeLabel = "0.23 MB"
            )
        ),
        requiredForMinimal = true
    )

    val yolo11nPersonPack = ModelPack(
        id = "yolo11n_person",
        displayName = "YOLO11n Person Detector",
        category = PackCategory.VISION,
        description = "Catches full or partial people (COCO class 0) even when no face is visible (~50–150 ms). Auto-falls back to YOLOv8n mirror if primary returns HTTP 401/404.",
        approxSizeLabel = "10.2 MB",
        artifacts = listOf(
            ModelArtifact(
                id = "yolo11n_onnx",
                fileName = "vision/yolo11n.onnx",
                url = "https://huggingface.co/aaurelions/yolo11n.onnx/resolve/main/yolo11n.onnx",
                approxSizeLabel = "10.2 MB",
                fallbackUrls = listOf(
                    "https://huggingface.co/Kalray/yolov8/resolve/main/yolov8n.onnx"
                )
            )
        )
    )

    val ocrDetectorPack = ModelPack(
        id = "ppocr_v3_det",
        displayName = "PP-OCRv3 Mobile Detector",
        category = PackCategory.OCR_DETECTOR,
        description = "Script-agnostic text line detector from monkt/paddleocr-onnx (resident ~2.4 MB).",
        approxSizeLabel = "2.4 MB",
        artifacts = listOf(
            ModelArtifact(
                id = "ocr_det_onnx",
                fileName = "ocr/det_v3.onnx",
                url = "https://huggingface.co/monkt/paddleocr-onnx/resolve/main/detection/v3/det.onnx",
                approxSizeLabel = "2.4 MB"
            )
        )
    )

    val ocrLanguagePacks: List<ModelPack> = listOf(
        ocrLangPack("english", "English", "PP-OCRv5 English recognizer + dictionary.", "~7.5 MB"),
        ocrLangPack("latin", "Latin (European)", "PP-OCRv5 Latin script (EN/FR/DE/ES/IT/PT/NL/PL/TR/ID…).", "~8 MB"),
        ocrLangPack("chinese", "East Asian / CJK", "PP-OCRv5 Chinese/Japanese/CJK recognizer.", "~16 MB"),
        ocrLangPack("eslav", "Cyrillic (Slavic)", "PP-OCRv5 Russian/Ukrainian/Bulgarian/Belarusian.", "~8 MB"),
        ocrLangPack("korean", "Korean", "PP-OCRv5 Hangul script recognizer.", "~12 MB"),
        ocrLangPack("thai", "Thai", "PP-OCRv5 Thai script recognizer.", "~8 MB"),
        ocrLangPack("greek", "Greek", "PP-OCRv5 Greek script recognizer.", "~8 MB"),
        ocrLangPack("hindi", "Devanagari (Hindi/Marathi/Nepali)", "PP-OCRv3 Devanagari script recognizer.", "~8 MB"),
        ocrLangPack("arabic", "Arabic / Urdu / Persian", "PP-OCRv3 RTL Arabic script recognizer.", "~8 MB"),
        ocrLangPack("tamil", "Tamil", "PP-OCRv3 Tamil script recognizer.", "~8 MB"),
        ocrLangPack("telugu", "Telugu", "PP-OCRv3 Telugu script recognizer.", "~8 MB")
    )

    val nerRiidactPack = ModelPack(
        id = "riidact_ner",
        displayName = "riidact/ner-multilingual (INT8)",
        category = PackCategory.NER,
        description = "103-language quantized NER with honorifics. Filtered strictly for PER (person name) entities.",
        approxSizeLabel = "~178 MB",
        artifacts = listOf(
            ModelArtifact(
                id = "riidact_model",
                fileName = "ner/riidact/model_quantized.onnx",
                url = "https://huggingface.co/riidact/ner-multilingual/resolve/main/onnx/model_quantized.onnx",
                approxSizeLabel = "178 MB"
            ),
            ModelArtifact(
                id = "riidact_tokenizer",
                fileName = "ner/riidact/tokenizer.json",
                url = "https://huggingface.co/riidact/ner-multilingual/resolve/main/tokenizer.json",
                approxSizeLabel = "5 MB"
            ),
            ModelArtifact(
                id = "riidact_config",
                fileName = "ner/riidact/config.json",
                url = "https://huggingface.co/riidact/ner-multilingual/resolve/main/config.json",
                approxSizeLabel = "<1 KB"
            )
        )
    )

    val nerXenovaFallbackPack = ModelPack(
        id = "xenova_ner_hrl",
        displayName = "Xenova DistilBERT NER (INT8)",
        category = PackCategory.NER,
        description = "Smaller 10-language quantized fallback for devices with tighter storage/RAM.",
        approxSizeLabel = "~135 MB",
        artifacts = listOf(
            ModelArtifact(
                id = "xenova_model",
                fileName = "ner/xenova/model_quantized.onnx",
                url = "https://huggingface.co/Xenova/distilbert-base-multilingual-cased-ner-hrl/resolve/main/onnx/model_quantized.onnx",
                approxSizeLabel = "135 MB"
            ),
            ModelArtifact(
                id = "xenova_tokenizer",
                fileName = "ner/xenova/tokenizer.json",
                url = "https://huggingface.co/Xenova/distilbert-base-multilingual-cased-ner-hrl/resolve/main/tokenizer.json",
                approxSizeLabel = "2 MB"
            ),
            ModelArtifact(
                id = "xenova_config",
                fileName = "ner/xenova/config.json",
                url = "https://huggingface.co/Xenova/distilbert-base-multilingual-cased-ner-hrl/resolve/main/config.json",
                approxSizeLabel = "<1 KB"
            )
        )
    )

    val allPacks: List<ModelPack> = buildList {
        add(yunetFacePack)
        add(yolo11nPersonPack)
        add(ocrDetectorPack)
        addAll(ocrLanguagePacks)
        add(nerRiidactPack)
        add(nerXenovaFallbackPack)
    }

    fun findPack(id: String): ModelPack? = allPacks.firstOrNull { it.id == id }

    private fun ocrLangPack(lang: String, display: String, desc: String, size: String) = ModelPack(
        id = "ocr_lang_$lang",
        displayName = display,
        category = PackCategory.OCR_LANGUAGE,
        description = desc,
        approxSizeLabel = size,
        artifacts = listOf(
            ModelArtifact(
                id = "ocr_rec_$lang",
                fileName = "ocr/lang_$lang/rec.onnx",
                url = "https://huggingface.co/monkt/paddleocr-onnx/resolve/main/languages/$lang/rec.onnx",
                approxSizeLabel = size
            ),
            ModelArtifact(
                id = "ocr_dict_$lang",
                fileName = "ocr/lang_$lang/dict.txt",
                url = "https://huggingface.co/monkt/paddleocr-onnx/resolve/main/languages/$lang/dict.txt",
                approxSizeLabel = "<100 KB"
            )
        )
    )
}
