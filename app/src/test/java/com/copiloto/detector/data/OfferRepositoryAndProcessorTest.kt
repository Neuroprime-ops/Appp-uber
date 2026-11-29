package com.copiloto.detector.data

import android.content.Context
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.copiloto.detector.accessibility.AccessibilityEventProcessor
import com.copiloto.detector.accessibility.AccessibilityTreeReader
import com.copiloto.detector.accessibility.PipelineExecutionFlags
import com.copiloto.detector.accessibility.TreeSnapshot
import com.copiloto.detector.detection.EventClassification
import com.copiloto.detector.detection.OfferDetector
import com.copiloto.detector.detection.OfferFingerprintGenerator
import com.copiloto.detector.diagnostics.DiagnosticLogger
import com.copiloto.detector.diagnostics.LatencyMetrics
import com.copiloto.detector.extraction.DataSource
import com.copiloto.detector.extraction.FieldStatus
import com.copiloto.detector.extraction.OfferExtractor
import com.copiloto.detector.monitoring.MonitoringManager
import com.copiloto.detector.ocr.OcrProcessor
import com.copiloto.detector.ocr.ScreenCaptureManager
import com.copiloto.detector.repository.OfferRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OfferRepositoryAndProcessorTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var logger: DiagnosticLogger
    private lateinit var repository: OfferRepository

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        logger = DiagnosticLogger()
        repository = OfferRepository(db.offerDao(), db.eventDao(), logger)
    }

    @After
    fun teardown() {
        db.close()
    }

    @Test
    fun `persists real offer, separates simulated records, updates, and deletes effectively`() = runTest {
        val extractor = OfferExtractor()
        val detector = OfferDetector()

        val simExtraction = extractor.extract(
            listOf("UberX", "R$ 30,00", "4 min (1 km) até o embarque", "15 min (7 km) viagem"),
            source = DataSource.SIMULATED_DIAGNOSTIC,
            timestampMs = 1_000L
        )
        val simOutcome = detector.evaluate(simExtraction, nowEpochMs = 1_000L)
        val simId = repository.saveOrUpdateOffer(
            existingOfferId = null,
            extraction = simExtraction,
            outcome = simOutcome,
            metrics = LatencyMetrics(totalInternalMs = 1.5),
            nowEpochMs = 1_000L,
            isSimulatedDiagnostic = true
        )
        assertTrue(simId > 0L)

        // Latest REAL offer must remain null when only simulated records exist
        assertNull(repository.latestRealOffer.first())

        val realExtraction = extractor.extract(
            listOf("Comfort", "R$ 42,50", "5 min (2 km) até o embarque", "22 min (11 km) viagem"),
            source = DataSource.ACCESSIBILITY,
            timestampMs = 2_000L
        )
        val realDetector = OfferDetector()
        val realOutcome = realDetector.evaluate(realExtraction, nowEpochMs = 2_000L)
        val realId = repository.saveOrUpdateOffer(
            existingOfferId = null,
            extraction = realExtraction,
            outcome = realOutcome,
            metrics = LatencyMetrics(totalInternalMs = 2.1),
            nowEpochMs = 2_000L,
            isSimulatedDiagnostic = false
        )

        val latestReal = repository.latestRealOffer.first()
        assertNotNull(latestReal)
        assertEquals(realId, latestReal?.id)
        assertEquals(4250L, latestReal?.amountCents)

        // Delete specific record
        repository.deleteOffer(realId)
        assertNull(repository.latestRealOffer.first())
        assertEquals(1, repository.allOffers.first().size)

        // Clear all
        repository.clearAllHistory()
        assertEquals(0, repository.allOffers.first().size)
    }

    @Test
    fun `processes accessibility snapshot end-to-end with monotonic latency metrics when persistence flags enabled`() = runTest {
        val monitoring = MonitoringManager(context, logger)
        val captureManager = ScreenCaptureManager(context, monitoring, logger)
        val ocrProcessor = OcrProcessor(logger)
        var fakeNanos = 10_000_000L
        val processor = AccessibilityEventProcessor(
            offerExtractor = OfferExtractor(),
            offerDetector = OfferDetector(),
            offerRepository = repository,
            monitoringManager = monitoring,
            diagnosticLogger = logger,
            ocrProcessor = ocrProcessor,
            screenCaptureManager = captureManager,
            nanoClock = {
                fakeNanos += 500_000L
                fakeNanos
            },
            flags = PipelineExecutionFlags(
                persistToRoom = true,
                useOfferDetectorAndDedup = true,
                enableSecondaryOcr = false
            )
        )

        val snapshot = TreeSnapshot(
            packageName = "com.ubercab.driver",
            eventType = 2048,
            eventTypeName = "WINDOW_CONTENT_CHANGED",
            receivedAtEpochMs = 50_000L,
            t0ReceivedNanos = 10_000_000L,
            t1ReadStartNanos = 10_100_000L,
            t2ReadEndNanos = 10_400_000L,
            nodesExamined = 14,
            truncatedByLimit = false,
            hadRootWindow = true,
            hadReadError = false,
            readErrorMessage = null,
            nodeRecords = emptyList(),
            orderedTexts = listOf(
                "UberX",
                "R$ 26,40",
                "3 min (950 m) até o embarque",
                "18 min (8,2 km) viagem",
                "Embarque: Av. Paulista, 1000",
                "Destino: Rua Oscar Freire, 400"
            ),
            structureSignature = "sig-test"
        )

        val outcome = processor.processSnapshot(snapshot, isSimulatedDiagnostic = false)
        assertEquals(EventClassification.OFFER_IDENTIFIED, outcome.classification)

        val savedOffers = repository.realOffers.first()
        assertEquals(1, savedOffers.size)
        assertEquals(2640L, savedOffers.first().amountCents)
        assertTrue(savedOffers.first().totalLatencyMs > 0.0)

        val savedEvents = repository.recentEvents.first()
        assertEquals(1, savedEvents.size)
        assertEquals("com.ubercab.driver", savedEvents.first().sourcePackage)

        val monitoringState = monitoring.state.first()
        assertEquals(EventClassification.OFFER_IDENTIFIED, monitoringState.lastEventClassification)
        assertEquals(6, monitoringState.lastExtractedTexts.size)
        assertTrue(monitoringState.lastExtractedTexts.contains("R$ 26,40"))
        assertTrue((monitoringState.lastUiPresentationLatencyMs ?: 0.0) > 0.0)
        assertNull(monitoringState.lastReadErrorMessage)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `experimental default mode surfaces separated tree fields and parser status without Room writes`() = runTest {
        val monitoring = MonitoringManager(context, logger)
        val captureManager = ScreenCaptureManager(context, monitoring, logger)
        val ocrProcessor = OcrProcessor(logger)
        var fakeNanos = 20_000_000L
        val processor = AccessibilityEventProcessor(
            offerExtractor = OfferExtractor(),
            offerDetector = OfferDetector(),
            offerRepository = repository,
            monitoringManager = monitoring,
            diagnosticLogger = logger,
            ocrProcessor = ocrProcessor,
            screenCaptureManager = captureManager,
            nanoClock = {
                fakeNanos += 250_000L
                fakeNanos
            },
            dispatcher = UnconfinedTestDispatcher(testScheduler)
        )

        val nonOfferSnapshot = TreeSnapshot(
            packageName = "com.ubercab.driver",
            eventType = AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED,
            eventTypeName = "WINDOW_CONTENT_CHANGED",
            receivedAtEpochMs = 60_000L,
            t0ReceivedNanos = 20_000_000L,
            t1ReadStartNanos = 20_100_000L,
            t2ReadEndNanos = 20_250_000L,
            nodesExamined = 5,
            truncatedByLimit = false,
            hadRootWindow = true,
            hadReadError = false,
            readErrorMessage = null,
            nodeRecords = emptyList(),
            orderedTexts = listOf("Você está online", "Procurando viagens"),
            structureSignature = "sig-idle",
            rawTexts = listOf("Você está online"),
            rawContentDescriptions = listOf("Procurando viagens"),
            availableIdentifiers = listOf("status_banner (TextView, d=2, vis=true)")
        )

        processor.submitSnapshot(nonOfferSnapshot)
        // Duplicate burst within MIN_PROCESSING_INTERVAL_MS should increment droppedEventsCount
        processor.submitSnapshot(nonOfferSnapshot.copy(receivedAtEpochMs = 60_050L))

        val state = monitoring.state.first()
        assertEquals("com.ubercab.driver", state.lastSourcePackage)
        assertEquals("WINDOW_CONTENT_CHANGED", state.lastEventTypeName)
        assertEquals(EventClassification.NON_OFFER_UI_CHANGE, state.lastEventClassification)
        assertEquals(listOf("Você está online"), state.lastExtractedTexts)
        assertEquals(listOf("Procurando viagens"), state.lastExtractedDescriptions)
        assertEquals(listOf("status_banner (TextView, d=2, vis=true)"), state.lastAvailableIdentifiers)
        assertEquals(1, state.totalRealEventsReceived)
        assertEquals(1, state.droppedEventsCount)
        assertNotNull(state.lastExtractionResult)
        assertEquals(FieldStatus.NOT_AVAILABLE, state.lastExtractionResult?.amountCents?.status)
        assertEquals(0, repository.realOffers.first().size)
        assertEquals(0, repository.recentEvents.first().size)
    }

    @Test
    fun `tree reader separates raw text, contentDescription, and viewId across roots and handles empty root`() {
        val reader = AccessibilityTreeReader()

        val emptySnapshot = reader.readSnapshotFromRoots(
            roots = emptyList(),
            recycleRoots = false,
            fallbackEventTexts = emptyList(),
            packageName = "com.ubercab.driver",
            eventType = AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED,
            receivedAtEpochMs = 1_000L,
            t0ReceivedNanos = 100L,
            nanoClock = { 200L }
        )
        assertEquals(false, emptySnapshot.hadRootWindow)
        assertEquals(true, emptySnapshot.hadReadError)
        assertNotNull(emptySnapshot.readErrorMessage)

        val root1 = AccessibilityNodeInfo.obtain().apply {
            packageName = "com.ubercab.driver"
            className = "android.widget.FrameLayout"
            viewIdResourceName = "com.ubercab.driver:id/category_label"
            isVisibleToUser = true
            text = "UberX"
            contentDescription = "Categoria UberX"
        }
        val root2 = AccessibilityNodeInfo.obtain().apply {
            packageName = "com.ubercab.driver"
            className = "android.widget.TextView"
            isVisibleToUser = true
            text = "R$ 32,00"
            contentDescription = "R$ 32,00" // Identical to text -> orderedTexts deduplicates, rawContentDescriptions keeps it
        }

        val multiSnapshot = reader.readSnapshotFromRoots(
            roots = listOf(root1, root2),
            recycleRoots = true,
            fallbackEventTexts = emptyList(),
            packageName = "com.ubercab.driver",
            eventType = AccessibilityEvent.TYPE_WINDOWS_CHANGED,
            receivedAtEpochMs = 2_000L,
            t0ReceivedNanos = 300L,
            nanoClock = { 450L }
        )

        assertEquals(true, multiSnapshot.hadRootWindow)
        assertEquals(false, multiSnapshot.hadReadError)
        assertEquals(2, multiSnapshot.nodesExamined)
        assertEquals(listOf("UberX", "Categoria UberX", "R$ 32,00"), multiSnapshot.orderedTexts)
        assertEquals(listOf("UberX", "R$ 32,00"), multiSnapshot.rawTexts)
        assertEquals(listOf("Categoria UberX", "R$ 32,00"), multiSnapshot.rawContentDescriptions)
        assertEquals(listOf("category_label (FrameLayout, d=0, vis=true)"), multiSnapshot.availableIdentifiers)
    }
}
