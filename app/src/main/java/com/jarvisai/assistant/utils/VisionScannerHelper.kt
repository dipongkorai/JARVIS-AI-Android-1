package com.jarvisai.assistant.utils

import android.content.Context
import android.net.Uri
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.resume

object VisionScannerHelper {

    suspend fun recognizeTextFromUri(context: Context, uri: Uri): Result<String> =
        suspendCancellableCoroutine { cont ->
            runCatching {
                val image = InputImage.fromFilePath(context, uri)
                val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                recognizer.process(image)
                    .addOnSuccessListener { visionText ->
                        if (cont.isActive) {
                            cont.resume(Result.success(visionText.text.ifBlank { "No readable text detected in image." }))
                        }
                    }
                    .addOnFailureListener { err ->
                        if (cont.isActive) cont.resume(Result.failure(err))
                    }
            }.onFailure { err ->
                if (cont.isActive) cont.resume(Result.failure(err))
            }
        }

    suspend fun scanQrFromUri(context: Context, uri: Uri): Result<List<String>> =
        suspendCancellableCoroutine { cont ->
            runCatching {
                val image = InputImage.fromFilePath(context, uri)
                val scanner = BarcodeScanning.getClient()
                scanner.process(image)
                    .addOnSuccessListener { barcodes ->
                        val values = barcodes.mapNotNull { it.rawValue }
                        if (cont.isActive) {
                            cont.resume(Result.success(values))
                        }
                    }
                    .addOnFailureListener { err ->
                        if (cont.isActive) cont.resume(Result.failure(err))
                    }
            }.onFailure { err ->
                if (cont.isActive) cont.resume(Result.failure(err))
            }
        }

    fun formatTimestamp(millis: Long): String {
        val fmt = SimpleDateFormat("MMM dd, HH:mm", Locale.getDefault())
        return fmt.format(Date(millis))
    }
}
