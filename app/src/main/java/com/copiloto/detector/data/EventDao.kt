package com.copiloto.detector.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface EventDao {

    @Query("SELECT * FROM events ORDER BY receivedAtEpochMs DESC LIMIT :limit")
    fun observeRecentEvents(limit: Int = 100): Flow<List<EventEntity>>

    @Query("SELECT COUNT(*) FROM events WHERE isSimulatedDiagnostic = 0")
    fun observeRealEventCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM events WHERE isSimulatedDiagnostic = 0 AND classification IN ('PROBABLE_OFFER', 'OFFER_IDENTIFIED')")
    fun observeRealProbableOfferCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM events WHERE isSimulatedDiagnostic = 0 AND classification IN ('NON_OFFER_UI_CHANGE', 'DUPLICATE_EVENT', 'INSUFFICIENT_DATA')")
    fun observeRealDiscardedCount(): Flow<Int>

    @Query("SELECT AVG(totalLatencyMs) FROM events WHERE isSimulatedDiagnostic = 0 AND totalLatencyMs > 0")
    fun observeRealAverageLatencyMs(): Flow<Double?>

    @Query("SELECT totalLatencyMs FROM events WHERE isSimulatedDiagnostic = 0 ORDER BY receivedAtEpochMs DESC LIMIT 1")
    fun observeLatestRealLatencyMs(): Flow<Double?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEvent(event: EventEntity): Long

    @Query("DELETE FROM events WHERE associatedOfferId = :offerId")
    suspend fun deleteEventsForOffer(offerId: Long)

    @Query("DELETE FROM events WHERE isSimulatedDiagnostic = 1")
    suspend fun deleteSimulatedEvents()

    @Query("DELETE FROM events")
    suspend fun deleteAllEvents()
}
