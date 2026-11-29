package com.copiloto.detector.diagnostics

import kotlinx.serialization.Serializable

@Serializable
data class LatencyMilestones(
    val t0EventReceivedNanos: Long = 0L,
    val t1TreeReadStartNanos: Long = 0L,
    val t2TreeReadEndNanos: Long = 0L,
    val t3ExtractionStartNanos: Long = 0L,
    val t4ExtractionEndNanos: Long = 0L,
    val t5ClassificationEndNanos: Long = 0L,
    val t6PersistenceEndNanos: Long = 0L,
    val t7OcrEndNanos: Long = 0L
)

@Serializable
data class LatencyMetrics(
    val treeReadMs: Double = 0.0,
    val extractionMs: Double = 0.0,
    val classificationMs: Double = 0.0,
    val deduplicationMs: Double = 0.0,
    val ocrMs: Double = 0.0,
    val persistenceMs: Double = 0.0,
    val totalInternalMs: Double = 0.0,
    val ocrWasExecuted: Boolean = false,
    val milestones: LatencyMilestones = LatencyMilestones()
) {
    companion object {
        fun fromMilestones(
            milestones: LatencyMilestones,
            deduplicationNanos: Long = 0L,
            ocrDurationNanos: Long = 0L,
            persistenceDurationNanos: Long = 0L
        ): LatencyMetrics {
            fun nanosToMs(deltaNanos: Long): Double =
                if (deltaNanos <= 0L) 0.0 else deltaNanos / 1_000_000.0

            val treeRead = nanosToMs(milestones.t2TreeReadEndNanos - milestones.t1TreeReadStartNanos)
            val extraction = nanosToMs(milestones.t4ExtractionEndNanos - milestones.t3ExtractionStartNanos)
            val classification = nanosToMs(milestones.t5ClassificationEndNanos - milestones.t4ExtractionEndNanos)
            val dedup = nanosToMs(deduplicationNanos)
            val ocr = nanosToMs(ocrDurationNanos)
            val persistence = if (persistenceDurationNanos > 0L) {
                nanosToMs(persistenceDurationNanos)
            } else {
                nanosToMs(milestones.t6PersistenceEndNanos - milestones.t5ClassificationEndNanos)
            }
            val endAnchor = maxOf(milestones.t6PersistenceEndNanos, milestones.t5ClassificationEndNanos)
            val total = nanosToMs(endAnchor - milestones.t0EventReceivedNanos)

            return LatencyMetrics(
                treeReadMs = treeRead,
                extractionMs = extraction,
                classificationMs = classification,
                deduplicationMs = dedup,
                ocrMs = ocr,
                persistenceMs = persistence,
                totalInternalMs = total,
                ocrWasExecuted = ocrDurationNanos > 0L,
                milestones = milestones
            )
        }
    }
}
