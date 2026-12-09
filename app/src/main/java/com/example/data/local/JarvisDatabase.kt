package com.example.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface JarvisDao {
    @Query("SELECT * FROM smart_devices ORDER BY room ASC, name ASC")
    fun observeSmartDevices(): Flow<List<SmartDeviceEntity>>

    @Query("SELECT * FROM smart_devices")
    suspend fun getSmartDevicesOnce(): List<SmartDeviceEntity>

    @Query("SELECT * FROM smart_devices WHERE id = :id LIMIT 1")
    suspend fun getSmartDeviceById(id: Int): SmartDeviceEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSmartDevice(device: SmartDeviceEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSmartDevices(devices: List<SmartDeviceEntity>)

    @Update
    suspend fun updateSmartDevice(device: SmartDeviceEntity)

    @Query("DELETE FROM smart_devices WHERE id = :id")
    suspend fun deleteSmartDevice(id: Int)

    @Query("SELECT * FROM automation_routines ORDER BY id ASC")
    fun observeRoutines(): Flow<List<AutomationRoutineEntity>>

    @Query("SELECT * FROM automation_routines")
    suspend fun getRoutinesOnce(): List<AutomationRoutineEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRoutine(routine: AutomationRoutineEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRoutines(routines: List<AutomationRoutineEntity>)

    @Update
    suspend fun updateRoutine(routine: AutomationRoutineEntity)

    @Query("DELETE FROM automation_routines WHERE id = :id")
    suspend fun deleteRoutine(id: Int)

    @Query("SELECT * FROM command_logs ORDER BY timestamp DESC LIMIT 100")
    fun observeCommandLogs(): Flow<List<CommandLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCommandLog(log: CommandLogEntity)

    @Query("DELETE FROM command_logs")
    suspend fun clearCommandLogs()
}

@Database(
    entities = [
        SmartDeviceEntity::class,
        AutomationRoutineEntity::class,
        CommandLogEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class JarvisDatabase : RoomDatabase() {
    abstract fun jarvisDao(): JarvisDao

    companion object {
        @Volatile
        private var INSTANCE: JarvisDatabase? = null

        fun getInstance(context: Context): JarvisDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    JarvisDatabase::class.java,
                    "jarvis_core_db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
