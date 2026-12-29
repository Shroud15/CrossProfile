# Third-Party Notices

CrossProfile incorporates the following open-source libraries and optionally downloads the following on-device models:

## Libraries (Bundled at Build Time)

- **AndroidX & Jetpack Compose** (`core-ktx`, `activity-compose`, `lifecycle-*`, `compose-*`, `material3`, `navigation-compose`, `room-*`, `datastore-preferences`) — Apache License 2.0
- **Kotlin Standard Library, Coroutines & Serialization** — Apache License 2.0
- **OkHttp** (`com.squareup.okhttp3:okhttp`) — Apache License 2.0
- **Jsoup** (`org.jsoup:jsoup`) — MIT License
- **ONNX Runtime Android** (`com.microsoft.onnxruntime:onnxruntime-android`) — MIT License
- **JUnit 4** (test dependency) — Eclipse Public License 1.0

## Optional On-Device Models (Downloaded on Demand by User)

Models are not bundled in the APK and are downloaded only when requested in **On-Device Models**:

- **YuNet Face Detector** (`opencv/face_detection_yunet`) — MIT License
- **YOLO11n / YOLOv8n Person Detector** (`aaurelions/yolo11n.onnx`, fallback `Kalray/yolov8`) — Check respective upstream model licenses (AGPL-3.0 / Ultralytics terms)
- **PaddleOCR / PP-OCRv3 Mobile** (`monkt/paddleocr-onnx`) — Apache License 2.0
- **Multilingual NER** (`riidact/ner-multilingual`, `Xenova/distilbert-base-multilingual-cased-ner-hrl`) — Check respective upstream Hugging Face model cards
