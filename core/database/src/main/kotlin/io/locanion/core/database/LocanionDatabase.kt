package io.locanion.core.database

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(entities = [Favorite::class, SavedRoute::class, HistoryEntry::class], version = 1, exportSchema = false)
abstract class LocanionDatabase : RoomDatabase() {
    abstract fun favorites(): FavoriteDao
    abstract fun routes(): RouteDao
    abstract fun history(): HistoryDao
}
