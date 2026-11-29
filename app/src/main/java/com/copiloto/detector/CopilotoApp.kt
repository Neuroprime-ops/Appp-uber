package com.copiloto.detector

import android.app.Application
import android.content.Context
import com.copiloto.detector.accessibility.AccessibilityEventProcessor
import com.copiloto.detector.data.AppDatabase
import com.copiloto.detector.detection.OfferDetector
import com.copiloto.detector.diagnostics.DiagnosticLogger
import com.copiloto.detector.diagnostics.DiagnosticManager
import com.copiloto.detector.extraction.OfferExtractor
import com.copiloto.detector.monitoring.MonitoringManager
import com.copiloto.detector.ocr.OcrProcessor
import com.copiloto.detector.ocr.ScreenCaptureManager
import com.copiloto.detector.repository.OfferRepository

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val diagnosticLogger = DiagnosticLogger()
    val database = AppDatabase.getInstance(appContext)
    val offerRepository = OfferRepository(
        offerDao = database.offerDao(),
        eventDao = database.eventDao(),
        diagnosticLogger = diagnosticLogger
    )
    val monitoringManager = MonitoringManager(
        context = appContext,
        diagnosticLogger = diagnosticLogger
    )
    val screenCaptureManager = ScreenCaptureManager(
        context = appContext,
        monitoringManager = monitoringManager,
        diagnosticLogger = diagnosticLogger
    )
    val ocrProcessor = OcrProcessor(diagnosticLogger = diagnosticLogger)
    val offerExtractor = OfferExtractor()
    val offerDetector = OfferDetector()

    val eventProcessor = AccessibilityEventProcessor(
        offerExtractor = offerExtractor,
        offerDetector = offerDetector,
        offerRepository = offerRepository,
        monitoringManager = monitoringManager,
        diagnosticLogger = diagnosticLogger,
        ocrProcessor = ocrProcessor,
        screenCaptureManager = screenCaptureManager,
        flags = com.copiloto.detector.accessibility.PipelineExecutionFlags(
            persistToRoom = false,
            useOfferDetectorAndDedup = false,
            enableSecondaryOcr = false
        )
    )

    val diagnosticManager = DiagnosticManager(
        eventProcessor = eventProcessor,
        diagnosticLogger = diagnosticLogger
    )
}

class CopilotoApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
