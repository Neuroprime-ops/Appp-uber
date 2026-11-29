package com.copiloto.detector.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "events",
    indices = [
        Index(value = ["receivedAtEpochMs"]),
        Index(value = ["associatedOfferId"])
    ]
)
data class EventEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val eventType: String,
    val sourcePackage: String,
    val receivedAtEpochMs: Long,
    val processedAtEpochMs: Long,
    val classification: String,
    val associatedOfferId: Long?,
    val nodeCount: Int,
    val textCount: Int,
    val treeReadMs: Double,
    val extractionMs: Double,
    val classificationMs: Double,
    val deduplicationMs: Double,
    val ocrMs: Double,
    val persistenceMs: Double,
    val totalLatencyMs: Double,
    val technicalNote: String,
    val isSimulatedDiagnostic: Boolean
)
