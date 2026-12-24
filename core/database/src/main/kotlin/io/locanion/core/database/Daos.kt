package io.locanion.core.database

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface FavoriteDao {
    @Query("SELECT * FROM favorites")
    fun observeAll(): Flow<List<Favorite>>

    @Query("SELECT * FROM favorites")
    suspend fun all(): List<Favorite>

    @Query("SELECT * FROM favorites WHERE id = :id")
    suspend fun get(id: Long): Favorite?

    @Upsert
    suspend fun upsert(f: Favorite): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(list: List<Favorite>)

    @Delete
    suspend fun delete(f: Favorite)

    @Query("UPDATE favorites SET lastUsedAt = :time, useCount = useCount + 1 WHERE id = :id")
    suspend fun touch(id: Long, time: Long = System.currentTimeMillis())
}

@Dao
interface RouteDao {
    @Query("SELECT * FROM routes ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<SavedRoute>>

    @Upsert
    suspend fun upsert(r: SavedRoute): Long

    @Delete
    suspend fun delete(r: SavedRoute)
}

@Dao
interface HistoryDao {
    @Query("SELECT * FROM history ORDER BY time DESC LIMIT 50")
    fun observeRecent(): Flow<List<HistoryEntry>>

    @Insert
    suspend fun insert(h: HistoryEntry)

    @Query("DELETE FROM history WHERE id NOT IN (SELECT id FROM history ORDER BY time DESC LIMIT 200)")
    suspend fun trim()
}
