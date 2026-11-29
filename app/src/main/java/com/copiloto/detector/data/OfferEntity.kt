package com.copiloto.detector.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "offers",
    indices = [
        Index(value = ["fingerprint"]),
        Index(value = ["createdAtEpochMs"])
    ]
)
data class OfferEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val fingerprint: String,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
    val amountCents: Long?,
    val pickupDistanceMeters: Int?,
    val pickupDurationSeconds: Int?,
    val tripDistanceMeters: Int?,
    val tripDurationSeconds: Int?,
    val originText: String?,
    val destinationText: String?,
    val additionalInfo: String?,
    val classification: String,
    val lifecycleState: String,
    val rawOriginalText: String,
    val extractionMethod: String,
    val fieldStatesJson: String,
    val isCompleteRead: Boolean,
    val isSimulatedDiagnostic: Boolean,
    val totalLatencyMs: Double,
    val latencyBreakdownJson: String
)
