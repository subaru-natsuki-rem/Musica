package com.example.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import com.example.model.ClefType
import com.example.model.MusicScore
import com.example.model.ScoreJsonCodec
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

@Entity(tableName = "transcribed_scores")
data class TranscribedScoreEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val instrumentId: String,
    val instrumentName: String,
    val clefId: String,
    val keySignature: String,
    val timeSignature: String,
    val tempoBpm: Int,
    val sourceLabel: String,
    val measuresJson: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Dao
interface ScoreDao {
    @Query("SELECT * FROM transcribed_scores ORDER BY createdAt DESC")
    fun observeAllScores(): Flow<List<TranscribedScoreEntity>>

    @Query("SELECT * FROM transcribed_scores WHERE id = :id LIMIT 1")
    suspend fun getScoreById(id: Long): TranscribedScoreEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertScore(entity: TranscribedScoreEntity): Long

    @Query("DELETE FROM transcribed_scores WHERE id = :id")
    suspend fun deleteScoreById(id: Long)
}

@Database(entities = [TranscribedScoreEntity::class], version = 1, exportSchema = false)
abstract class ScoreDatabase : RoomDatabase() {
    abstract fun scoreDao(): ScoreDao

    companion object {
        @Volatile
        private var INSTANCE: ScoreDatabase? = null

        fun getInstance(context: Context): ScoreDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    ScoreDatabase::class.java,
                    "pentagrama_scores.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}

class ScoreRepository(private val dao: ScoreDao) {

    val allScores: Flow<List<MusicScore>> = dao.observeAllScores().map { entities ->
        entities.mapNotNull { it.toDomainOrNull() }
    }

    suspend fun getById(id: Long): MusicScore? = dao.getScoreById(id)?.toDomainOrNull()

    suspend fun save(score: MusicScore): MusicScore {
        val entity = TranscribedScoreEntity(
            id = score.id,
            title = score.title,
            instrumentId = score.instrumentId,
            instrumentName = score.instrumentName,
            clefId = score.clef.id,
            keySignature = score.keySignature,
            timeSignature = score.timeSignature,
            tempoBpm = score.tempoBpm,
            sourceLabel = score.sourceLabel,
            measuresJson = ScoreJsonCodec.encodeMeasures(score.measures),
            createdAt = score.createdAt
        )
        val insertedId = dao.insertScore(entity)
        return score.copy(id = insertedId)
    }

    suspend fun delete(id: Long) = dao.deleteScoreById(id)

    private fun TranscribedScoreEntity.toDomainOrNull(): MusicScore? {
        return try {
            MusicScore(
                id = id,
                title = title,
                instrumentId = instrumentId,
                instrumentName = instrumentName,
                clef = ClefType.fromId(clefId),
                keySignature = keySignature,
                timeSignature = timeSignature,
                tempoBpm = tempoBpm,
                sourceLabel = sourceLabel,
                createdAt = createdAt,
                measures = ScoreJsonCodec.decodeMeasures(measuresJson)
            )
        } catch (_: Exception) {
            null
        }
    }
}
