package com.example.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.data.model.WorkStreamEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface WorkStreamDao {
    @Query("SELECT * FROM work_streams ORDER BY createdAt ASC")
    fun getAllWorkStreams(): Flow<List<WorkStreamEntity>>

    @Query("SELECT * FROM work_streams WHERE id = :id LIMIT 1")
    suspend fun getWorkStreamById(id: Long): WorkStreamEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertWorkStream(workStream: WorkStreamEntity): Long

    @Update
    suspend fun updateWorkStream(workStream: WorkStreamEntity)

    @Delete
    suspend fun deleteWorkStream(workStream: WorkStreamEntity)

    @Query("DELETE FROM work_streams")
    suspend fun deleteAllWorkStreams()
}
