package com.copiloto.detector.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface OfferDao {

    @Query("SELECT * FROM offers ORDER BY updatedAtEpochMs DESC")
    fun observeAllOffers(): Flow<List<OfferEntity>>

    @Query("SELECT * FROM offers WHERE isSimulatedDiagnostic = 0 ORDER BY updatedAtEpochMs DESC")
    fun observeRealOffers(): Flow<List<OfferEntity>>

    @Query("SELECT * FROM offers WHERE isSimulatedDiagnostic = 0 ORDER BY updatedAtEpochMs DESC LIMIT 1")
    fun observeLatestRealOffer(): Flow<OfferEntity?>

    @Query("SELECT * FROM offers WHERE id = :id")
    fun observeOfferById(id: Long): Flow<OfferEntity?>

    @Query("SELECT * FROM offers WHERE id = :id")
    suspend fun getOfferById(id: Long): OfferEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOffer(offer: OfferEntity): Long

    @Update
    suspend fun updateOffer(offer: OfferEntity)

    @Query("DELETE FROM offers WHERE id = :id")
    suspend fun deleteOfferById(id: Long)

    @Query("DELETE FROM offers WHERE isSimulatedDiagnostic = 1")
    suspend fun deleteSimulatedOffers()

    @Query("DELETE FROM offers")
    suspend fun deleteAllOffers()
}
