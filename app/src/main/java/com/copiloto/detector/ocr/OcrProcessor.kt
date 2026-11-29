package com.copiloto.detector.ocr

import android.graphics.Bitmap
import com.copiloto.detector.diagnostics.DiagnosticLogger
import com.copiloto.detector.diagnostics.FailureCode
import com.copiloto.detector.diagnostics.LogSeverity
import com.copiloto.detector.extraction.OfferExtractionResult
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class OcrProcessor(
    private val diagnosticLogger: DiagnosticLogger,
    private val resultMapper: OcrResultMapper = OcrResultMapper()
) {
    private val recognizer: TextRecognizer? by lazy {
        try {
            TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        } catch (e: Exception) {
            diagnosticLogger.log(
                severity = LogSeverity.ERROR,
                category = "OCR",
                message = "ML Kit TextRecognizer indisponível: ${e.message}",
                failureCode = FailureCode.OCR_UNAVAILABLE
            )
            null
        }
    }

    suspend fun recognizeFromBitmap(bitmap: Bitmap): OfferExtractionResult? {
        val client = recognizer ?: run {
            diagnosticLogger.log(
                severity = LogSeverity.WARNING,
                category = "OCR",
                message = "Cliente ML Kit não inicializado.",
                failureCode = FailureCode.OCR_UNAVAILABLE
            )
            return null
        }

        return try {
            val image = InputImage.fromBitmap(bitmap, 0)
            val visionText = withTimeoutOrNull(2500L) {
                awaitTask(client.process(image))
            }
            if (visionText == null) {
                diagnosticLogger.log(
                    severity = LogSeverity.WARNING,
                    category = "OCR",
                    message = "Tempo limite excedido no reconhecimento ML Kit.",
                    failureCode = FailureCode.OCR_UNAVAILABLE
                )
                return null
            }
            val orderedLines = resultMapper.mapMlKitTextToLines(visionText)
            diagnosticLogger.clearFailure(FailureCode.OCR_UNAVAILABLE)
            resultMapper.extractFromOcrLines(orderedLines)
        } catch (e: Exception) {
            diagnosticLogger.log(
                severity = LogSeverity.ERROR,
                category = "OCR",
                message = "Falha no OCR ML Kit: ${e.message ?: "erro desconhecido"}",
                failureCode = FailureCode.OCR_UNAVAILABLE
            )
            null
        }
    }

    private suspend fun awaitTask(task: com.google.android.gms.tasks.Task<Text>): Text =
        suspendCancellableCoroutine { cont ->
            task
                .addOnSuccessListener { result ->
                    if (cont.isActive) cont.resume(result)
                }
                .addOnFailureListener { error ->
                    if (cont.isActive) cont.resumeWithException(error)
                }
        }
}
