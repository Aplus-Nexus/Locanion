package io.locanion.core.database

import android.content.Context
import androidx.room.Room
import io.locanion.core.geo.LatLng
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Process-wide data graph (manual DI keeps the app free of reflection-heavy frameworks). */
class LocanionData private constructor(context: Context) {
    private val db = Room.databaseBuilder(context, LocanionDatabase::class.java, "locanion.db").build()
    val favorites = FavoritesRepository(db.favorites())
    val routes = RoutesRepository(db.routes())
    val history = HistoryRepository(db.history())
    val settings = SettingsRepository(context)

    companion object {
        @Volatile private var instance: LocanionData? = null
        fun get(context: Context): LocanionData =
            instance ?: synchronized(this) {
                instance ?: LocanionData(context.applicationContext).also { instance = it }
            }
    }
}

/** Cross-feature hand-off for points that should land in the route editor (e.g. from a geo: intent). */
object RouteInbox {
    private val _pending = MutableStateFlow<List<LatLng>>(emptyList())
    val pending = _pending.asStateFlow()
    fun push(p: LatLng) { _pending.value = _pending.value + p }
    fun drain(): List<LatLng> = _pending.value.also { _pending.value = emptyList() }
}
