@file:OptIn(androidx.camera.core.ExperimentalGetImage::class)

package com.jarvisai.assistant.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size as ComposeSize
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.Face
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetector
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.jarvisai.assistant.data.preferences.AppSettingsStore
import com.jarvisai.assistant.domain.CognitiveBrain
import com.jarvisai.assistant.domain.VisionObservation
import com.jarvisai.assistant.ui.components.OrbStateBus
import com.jarvisai.assistant.ui.components.OrbVisualState
import com.jarvisai.assistant.ui.components.JarvisHudBackground
import com.jarvisai.assistant.ui.components.JarvisTopBar
import com.jarvisai.assistant.ui.theme.JarvisColors
import com.jarvisai.assistant.voice.VoiceOutputEngine
import com.jarvisai.assistant.voice.VoiceRecognizerManager
import org.koin.core.context.GlobalContext
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

private data class FaceOverlay(val left: Float, val top: Float, val right: Float, val bottom: Float, val trackingId: Int?)

@Composable
fun VisionCameraScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val koin = remember { GlobalContext.get() }
    val voiceOutput: VoiceOutputEngine = remember(koin) { koin.get<VoiceOutputEngine>() }
    val voiceRecognizer: VoiceRecognizerManager = remember(koin) { koin.get<VoiceRecognizerManager>() }
    val cognitiveBrain: CognitiveBrain = remember(koin) { koin.get<CognitiveBrain>() }
    val settingsStore: AppSettingsStore = remember(koin) { koin.get<AppSettingsStore>() }
    val assistantSettings by settingsStore.settingsFlow.collectAsState(initial = com.jarvisai.assistant.data.preferences.JarvisSettings())
    var granted by remember { mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    var active by remember { mutableStateOf(false) }
    var frontCamera by remember { mutableStateOf(true) }
    var voiceEnabled by remember { mutableStateOf(false) }
    var micListening by remember { mutableStateOf(false) }
    var cueIntervalSeconds by remember { mutableFloatStateOf(20f) }
    var status by remember { mutableStateOf("Camera is off. Start it when you are ready.") }
    var ocrText by remember { mutableStateOf("") }
    var faceCount by remember { mutableIntStateOf(0) }
    var latestCues by remember { mutableStateOf("") }
    var overlays by remember { mutableStateOf(emptyList<FaceOverlay>()) }
    var frameWidth by remember { mutableIntStateOf(640) }
    var frameHeight by remember { mutableIntStateOf(480) }
    val lastSpokenAt = remember { AtomicLong(0L) }
    val phraseCounter = remember { AtomicInteger(0) }
    val spokenCuesEnabled = remember { AtomicBoolean(false) }
    val voiceQuestionActive = remember { AtomicBoolean(false) }
    val activeLanguage = remember { AtomicReference(assistantSettings.language.code) }
    val latestObservation = remember { AtomicReference(VisionObservation(0, false, false)) }
    val latestOcr = remember { AtomicReference("") }
    val lastAnalyzedAt = remember { AtomicLong(0L) }
    val cueIntervalMillis = remember { AtomicLong(20_000L) }
    SideEffect { spokenCuesEnabled.set(voiceEnabled); voiceQuestionActive.set(micListening) }
    SideEffect { activeLanguage.set(assistantSettings.language.code) }
    SideEffect { cueIntervalMillis.set(cueIntervalSeconds.toLong() * 1_000L) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        granted = allowed
        if (allowed) { active = true; status = "Camera active · on-device analysis" }
        else status = "Camera permission was not granted."
    }
    val microphoneLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        if (allowed) beginVisionQuestion(voiceRecognizer, assistantSettings.language, cognitiveBrain, voiceOutput,
            latestObservation, latestOcr, { micListening = it; voiceQuestionActive.set(it) }, { status = it })
        else status = "Microphone permission was not granted."
    }
    val detector = remember {
        FaceDetection.getClient(FaceDetectorOptions.Builder()
            .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
            .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_ALL)
            .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL)
            .enableTracking()
            .setMinFaceSize(0.12f)
            .build())
    }
    val textRecognizer = remember { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }
    val executor = remember { Executors.newSingleThreadExecutor() }
    val previewView = remember(context) { PreviewView(context).apply { scaleType = PreviewView.ScaleType.FILL_CENTER; implementationMode = PreviewView.ImplementationMode.PERFORMANCE } }
    val requestedOcr = remember { AtomicBoolean(false) }

    DisposableEffect(active, granted, frontCamera, lifecycleOwner, previewView) {
        var provider: ProcessCameraProvider? = null
        var boundPreview: Preview? = null
        var boundAnalysis: ImageAnalysis? = null
        var disposed = false
        if (active && granted) {
            OrbStateBus.setCameraStatus(active = true)
            status = "Camera active · on-device face tracking"
            val future = ProcessCameraProvider.getInstance(context)
            future.addListener({
                if (disposed) return@addListener
                runCatching {
                    provider = future.get()
                    val preview = Preview.Builder().build().also { it.surfaceProvider = previewView.surfaceProvider }
                    val analysis = ImageAnalysis.Builder()
                        .setTargetResolution(Size(640, 480))
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()
                    analysis.setAnalyzer(executor) { proxy -> analyzeFrame(
                        proxy = proxy, detector = detector, textRecognizer = textRecognizer,
                        requestedOcr = requestedOcr,
                        lastAnalyzedAt = lastAnalyzedAt,
                        voiceQuestionActive = voiceQuestionActive,
                        onFaces = { faces, width, height, cues ->
                            faceCount = faces.size
                            overlays = faces
                            frameWidth = width
                            frameHeight = height
                            latestCues = cues
                            latestObservation.set(VisionObservation(faces.size, cues.contains("smile"), cues.contains("eyes closed")))
                            if (!voiceQuestionActive.get()) status = if (faces.isEmpty()) "Scanning locally · no face detected" else "Tracking ${faces.size} face${if (faces.size == 1) "" else "s"} · landmarks and head angle"
                            if (!voiceQuestionActive.get()) OrbStateBus.setCameraStatus(active = true)
                            val now = System.currentTimeMillis()
                            if (spokenCuesEnabled.get() && faces.isNotEmpty() && now - lastSpokenAt.get() > cueIntervalMillis.get()) {
                                val text = cognitiveBrain.respondToVision(
                                    VisionObservation(faces.size, cues.contains("smile"), cues.contains("eyes closed")),
                                    activeLanguage.get(),
                                    phraseCounter.getAndIncrement()
                                )
                                if (text != null && !voiceQuestionActive.get()) {
                                    voiceOutput.speak(text)
                                    lastSpokenAt.set(now)
                                    OrbStateBus.setState(OrbVisualState.RESPONDING)
                                }
                            }
                        },
                        onOcr = { text ->
                            ocrText = text.ifBlank { "কোনো লেখা শনাক্ত হয়নি।" }
                            latestOcr.set(text)
                            requestedOcr.set(false)
                            if (text.isNotBlank() && spokenCuesEnabled.get() && !voiceQuestionActive.get()) voiceOutput.speak("লেখাটি হলো: ${text.take(400)}")
                        },
                        onError = { status = "Vision analysis error: ${it.localizedMessage ?: "unknown"}"; OrbStateBus.setState(OrbVisualState.ERROR) }
                    ) }
                    provider?.unbindAll()
                    provider?.bindToLifecycle(lifecycleOwner, if (frontCamera) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
                    boundPreview = preview
                    boundAnalysis = analysis
                }.onFailure { status = "Camera could not start: ${it.localizedMessage ?: "unavailable"}"; active = false; OrbStateBus.setState(OrbVisualState.ERROR) }
            }, ContextCompat.getMainExecutor(context))
        } else {
            OrbStateBus.setCameraStatus(active = false)
            overlays = emptyList()
        }
        onDispose {
            disposed = true
            boundAnalysis?.clearAnalyzer()
            boundPreview?.let { provider?.unbind(it) }
            boundAnalysis?.let { provider?.unbind(it) }
            if (active) OrbStateBus.setCameraStatus(active = false)
        }
    }
    DisposableEffect(detector, textRecognizer, executor) {
        onDispose { detector.close(); textRecognizer.close(); executor.shutdown() }
    }
    DisposableEffect(voiceRecognizer, voiceOutput) {
        onDispose { voiceRecognizer.stopListening(); voiceOutput.stop() }
    }

    JarvisHudBackground {
        Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            JarvisTopBar("JARVIS VISION", "Private · on-device camera intelligence", onBack)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(9.dp).background(if (active && granted) Color(0xFF50E3A4) else JarvisColors.WarningAmber, RoundedCornerShape(50)))
                Text(if (active && granted) "CAMERA ACTIVE · LOCAL PROCESSING" else "CAMERA OFF", color = JarvisColors.TextPrimary, style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.weight(1f))
                Text("${faceCount} face${if (faceCount == 1) "" else "s"}", color = JarvisColors.NeonCyan)
            }
            Box(Modifier.fillMaxWidth().weight(1f).background(Color(0xFF06111D), RoundedCornerShape(22.dp))) {
                if (active && granted) {
                    AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
                    Canvas(Modifier.fillMaxSize()) {
                        val imageW = frameWidth.toFloat(); val imageH = frameHeight.toFloat()
                        val scale = maxOf(size.width / imageW, size.height / imageH)
                        val cropX = (size.width - imageW * scale) / 2f
                        val cropY = (size.height - imageH * scale) / 2f
                        overlays.forEachIndexed { index, box ->
                            val l = (if (frontCamera) 1f - box.right else box.left) * imageW * scale + cropX
                            val r = (if (frontCamera) 1f - box.left else box.right) * imageW * scale + cropX
                            val t = box.top * imageH * scale + cropY
                            val b = box.bottom * imageH * scale + cropY
                            val color = if ((box.trackingId ?: index) % 2 == 0) Color(0xFF47E7FF) else Color(0xFFFFA454)
                            drawRoundRect(color.copy(alpha = 0.16f), Offset(l, t), ComposeSize(r-l, b-t))
                            drawRoundRect(color, Offset(l, t), ComposeSize(r-l, b-t), cornerRadius = androidx.compose.ui.geometry.CornerRadius(18f), style = Stroke(2.dp.toPx()))
                            drawCircle(color, 4.dp.toPx(), Offset(l, t))
                        }
                    }
                    Text("LIVE · PRIVATE", Modifier.align(Alignment.TopStart).padding(12.dp).background(Color(0xAA07111E), RoundedCornerShape(20.dp)).padding(horizontal = 10.dp, vertical = 6.dp), color = Color(0xFF50E3A4), style = MaterialTheme.typography.labelSmall)
                    if (overlays.isEmpty()) Text("Looking for faces…", Modifier.align(Alignment.Center), color = Color.White)
                } else {
                    Column(Modifier.align(Alignment.Center).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Camera is stopped", color = JarvisColors.NeonCyan, fontWeight = FontWeight.Bold)
                        Text("No image is captured, stored, or uploaded until you start the camera.", color = JarvisColors.TextPrimary)
                    }
                }
            }
            Text(status, color = JarvisColors.NeonCyan, style = MaterialTheme.typography.bodySmall)
            if (latestCues.isNotBlank() && active) Text("Visible cues: $latestCues · not an emotion assessment", color = JarvisColors.TextPrimary, style = MaterialTheme.typography.bodySmall)
            if (voiceEnabled && active) {
                Text("Spoken cue interval: ${cueIntervalSeconds.toInt()} seconds", color = JarvisColors.TextSecondary, style = MaterialTheme.typography.labelSmall)
                Slider(value = cueIntervalSeconds, onValueChange = { cueIntervalSeconds = it }, valueRange = 10f..60f, steps = 9)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(modifier = Modifier.weight(1f), onClick = {
                    if (active) { active = false; granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED; status = "Camera stopped by you."; voiceRecognizer.stopListening(); micListening = false; voiceOutput.stop() }
                    else if (granted) { active = true } else permissionLauncher.launch(Manifest.permission.CAMERA)
                }) { Icon(if (active) Icons.Default.Pause else Icons.Default.PlayArrow, null); Spacer(Modifier.width(6.dp)); Text(if (active) "Stop camera" else "Start camera") }
                IconButton(enabled = active, onClick = { frontCamera = !frontCamera }) { Icon(Icons.Default.Cameraswitch, "Switch camera", tint = JarvisColors.NeonCyan) }
                IconButton(enabled = active, onClick = { requestedOcr.set(true); status = "Reading text from the next camera frame…" }) { Icon(Icons.Default.TextFields, "Read visible text", tint = JarvisColors.NeonCyan) }
                IconButton(enabled = active, onClick = { voiceEnabled = !voiceEnabled }) { Icon(Icons.Default.VolumeUp, if (voiceEnabled) "Disable spoken cues" else "Enable spoken cues", tint = if (voiceEnabled) Color(0xFF50E3A4) else JarvisColors.TextSecondary) }
                IconButton(enabled = active, onClick = {
                    if (micListening) { voiceRecognizer.stopListening(); micListening = false; status = "Microphone off." }
                    else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                        beginVisionQuestion(voiceRecognizer, assistantSettings.language, cognitiveBrain, voiceOutput, latestObservation, latestOcr, { micListening = it; voiceQuestionActive.set(it) }, { status = it })
                    } else microphoneLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }) { Icon(Icons.Default.Mic, if (micListening) "Stop voice question" else "Ask by voice", tint = if (micListening) Color(0xFFFFA454) else JarvisColors.NeonCyan) }
            }
            if (ocrText.isNotBlank()) Text("OCR · on device: $ocrText", color = JarvisColors.TextPrimary, style = MaterialTheme.typography.bodySmall, maxLines = 3)
            Text("MIC ${if (micListening) "ON" else "OFF"} · Face frames stay on device. No identity recognition. Spoken cues are opt-in.", color = JarvisColors.TextSecondary, style = MaterialTheme.typography.labelSmall)
        }
    }
}

private fun beginVisionQuestion(
    recognizer: VoiceRecognizerManager,
    language: com.jarvisai.assistant.data.preferences.AssistantLanguage,
    brain: CognitiveBrain,
    voiceOutput: VoiceOutputEngine,
    observation: AtomicReference<VisionObservation>,
    visibleText: AtomicReference<String>,
    onListening: (Boolean) -> Unit,
    onStatus: (String) -> Unit
) {
    onStatus("Listening for a camera question…")
    OrbStateBus.setState(OrbVisualState.LISTENING)
    recognizer.startListening(language, onFinalResult = { question ->
        onListening(false)
        OrbStateBus.setCameraStatus(active = true, analyzing = true)
        val answer = brain.answerVisionQuestion(question, observation.get(), visibleText.get().take(1200), language.code)
        onStatus(answer)
        voiceOutput.speak(answer)
        OrbStateBus.setState(OrbVisualState.RESPONDING)
    }, onError = { error -> onListening(false); onStatus(error); OrbStateBus.setState(OrbVisualState.ERROR) })
    onListening(true)
}

@OptIn(ExperimentalGetImage::class)
private fun analyzeFrame(
    proxy: ImageProxy,
    detector: FaceDetector,
    textRecognizer: com.google.mlkit.vision.text.TextRecognizer,
    requestedOcr: AtomicBoolean,
    lastAnalyzedAt: AtomicLong,
    voiceQuestionActive: AtomicBoolean,
    onFaces: (List<FaceOverlay>, Int, Int, String) -> Unit,
    onOcr: (String) -> Unit,
    onError: (Exception) -> Unit
) {
    val now = System.currentTimeMillis()
    if (!requestedOcr.get() && now - lastAnalyzedAt.get() < 250) { proxy.close(); return }
    lastAnalyzedAt.set(now)
    val mediaImage = proxy.image
    if (mediaImage == null) { proxy.close(); return }
    val rotation = proxy.imageInfo.rotationDegrees
    val width = if (rotation % 180 == 0) proxy.width else proxy.height
    val height = if (rotation % 180 == 0) proxy.height else proxy.width
    val input = InputImage.fromMediaImage(mediaImage, rotation)
    val doOcr = requestedOcr.getAndSet(false)
    if (!voiceQuestionActive.get()) OrbStateBus.setCameraStatus(active = true, analyzing = true)
    detector.process(input)
        .addOnSuccessListener { faces ->
            val overlays = faces.map { face ->
                val b = face.boundingBox
                FaceOverlay((b.left / width.toFloat()).coerceIn(0f,1f), (b.top / height.toFloat()).coerceIn(0f,1f), (b.right / width.toFloat()).coerceIn(0f,1f), (b.bottom / height.toFloat()).coerceIn(0f,1f), face.trackingId)
            }
            val smiling = faces.any { (it.smilingProbability ?: 0f) >= 0.72f }
            val eyesClosed = faces.any { face ->
                val left = face.leftEyeOpenProbability; val right = face.rightEyeOpenProbability
                left != null && right != null && left < 0.25f && right < 0.25f
            }
            val cues = buildList {
                if (smiling) add("smile cue")
                if (eyesClosed) add("eyes closed")
                faces.firstOrNull()?.let { add("head angle yaw ${it.headEulerAngleY.toInt()}°, pitch ${it.headEulerAngleX.toInt()}°") }
                if (faces.any { it.allLandmarks.isNotEmpty() }) add("landmarks")
            }.joinToString(" · ")
            onFaces(overlays, width, height, cues)
        }
        .addOnFailureListener { onError(it) }
        .addOnCompleteListener { faceTask ->
            if (!doOcr || !faceTask.isSuccessful) { proxy.close(); return@addOnCompleteListener }
            textRecognizer.process(input)
                .addOnSuccessListener { onOcr(it.text) }
                .addOnFailureListener { onError(it) }
                .addOnCompleteListener { proxy.close() }
        }
}
