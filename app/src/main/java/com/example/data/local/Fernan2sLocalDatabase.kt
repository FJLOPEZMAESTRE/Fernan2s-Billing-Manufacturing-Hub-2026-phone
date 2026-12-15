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
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

/**
 * Cola local Offline-First ACID para caja/POS ante fallas eléctricas o de red.
 * Protegida por triggers SQLite de inmutabilidad en documentos fiscales certificados.
 */
@Entity(tableName = "offline_fiscal_queue")
data class OfflineFiscalEntity(
    @PrimaryKey val idempotencyKey: String,
    val userId: String,
    val docType: String,
    val status: String,
    val providerMode: String,
    val documentNumber: String,
    val controlNumber: String,
    val customerRif: String,
    val customerName: String,
    val itemsSummary: String,
    val paymentSummary: String,
    val frozenBcvRate: Double,
    val exemptBaseVes: Double,
    val taxableBaseVes: Double,
    val ivaVes: Double,
    val igtfBaseVes: Double,
    val igtfVes: Double,
    val grandTotalVes: Double,
    val grandTotalUsd: Double,
    val balanceDueUsd: Double,
    val changeDueUsd: Double,
    val qrPayload: String,
    val officialTimestampIso: String,
    val syncedToCloud: Boolean = false,
    val createdEpochMs: Long = System.currentTimeMillis()
)

@Dao
interface OfflineFiscalDao {
    @Query("SELECT * FROM offline_fiscal_queue WHERE userId = :userId ORDER BY createdEpochMs DESC")
    fun observeAllForUser(userId: String): Flow<List<OfflineFiscalEntity>>

    @Query("SELECT * FROM offline_fiscal_queue WHERE userId = :userId AND syncedToCloud = 0 ORDER BY createdEpochMs ASC")
    suspend fun getPendingSync(userId: String): List<OfflineFiscalEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertImmutable(entity: OfflineFiscalEntity): Long

    @Query("UPDATE offline_fiscal_queue SET syncedToCloud = 1 WHERE idempotencyKey = :key")
    suspend fun markSynced(key: String)
}

@Database(entities = [OfflineFiscalEntity::class], version = 1, exportSchema = false)
abstract class Fernan2sLocalDatabase : RoomDatabase() {
    abstract fun offlineFiscalDao(): OfflineFiscalDao

    companion object {
        @Volatile
        private var INSTANCE: Fernan2sLocalDatabase? = null

        fun getInstance(context: Context): Fernan2sLocalDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    Fernan2sLocalDatabase::class.java,
                    "fernan2s_offline_hub.db"
                )
                    .addCallback(object : Callback() {
                        override fun onCreate(db: SupportSQLiteDatabase) {
                            super.onCreate(db)
                            // Trigger SQLite ACID: impide eliminar documentos fiscales certificados localmente
                            db.execSQL(
                                """
                                CREATE TRIGGER IF NOT EXISTS trg_offline_fiscal_no_delete
                                BEFORE DELETE ON offline_fiscal_queue
                                WHEN OLD.status IN ('CERTIFIED', 'CONTINGENCY_RECORDED')
                                BEGIN
                                    SELECT RAISE(ABORT, 'PROHIBIDO SNAT/2026/00093: No se puede eliminar documento fiscal certificado');
                                END;
                                """.trimIndent()
                            )
                            // Trigger SQLite ACID: impide alterar montos fiscales o controlNumber (solo permite syncedToCloud)
                            db.execSQL(
                                """
                                CREATE TRIGGER IF NOT EXISTS trg_offline_fiscal_no_fiscal_update
                                BEFORE UPDATE ON offline_fiscal_queue
                                WHEN OLD.status IN ('CERTIFIED', 'CONTINGENCY_RECORDED') AND (
                                    NEW.documentNumber != OLD.documentNumber OR
                                    NEW.controlNumber != OLD.controlNumber OR
                                    NEW.grandTotalVes != OLD.grandTotalVes OR
                                    NEW.ivaVes != OLD.ivaVes OR
                                    NEW.igtfVes != OLD.igtfVes
                                )
                                BEGIN
                                    SELECT RAISE(ABORT, 'PROHIBIDO SNAT/2026/00093: Documento fiscal inmutable');
                                END;
                                """.trimIndent()
                            )
                        }
                    })
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
