package io.locanion.core.database

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import io.locanion.core.geo.LatLng

/** All coordinates persisted by the app are WGS-84. */
@Entity(tableName = "favorites", indices = [Index("groupName")])
data class Favorite(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val lat: Double,
    val lng: Double,
    val altitude: Double = Defaults.ALTITUDE,
    val accuracy: Float = Defaults.ACCURACY,
    val note: String = "",
    val groupName: String = "",
    val pinned: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val lastUsedAt: Long = 0,
    val useCount: Int = 0,
) {
    val point: LatLng get() = LatLng(lat, lng)
}

@Entity(tableName = "routes")
data class SavedRoute(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** Waypoints the user placed, encoded with [PointCodec]. */
    val waypoints: String,
    /** Optional dense geometry (road-snapped or imported); empty means straight lines between waypoints. */
    val geometry: String = "",
    val speedMps: Double,
    val endBehavior: String,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "history")
data class HistoryEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val lat: Double,
    val lng: Double,
    val label: String = "",
    val time: Long = System.currentTimeMillis(),
)

object Defaults {
    const val ALTITUDE = 50.0
    const val ACCURACY = 1.5f
    const val INTERVAL_MS = 500L
}

/** Compact, lossless (1e-7 deg ~ 1 cm) text encoding for point lists. */
object PointCodec {
    fun encode(points: List<LatLng>): String =
        points.joinToString(";") { "%.7f,%.7f".format(java.util.Locale.US, it.lat, it.lng) }

    fun decode(s: String): List<LatLng> =
        if (s.isBlank()) emptyList() else s.split(';').mapNotNull { part ->
            val (a, b) = part.split(',').takeIf { it.size == 2 } ?: return@mapNotNull null
            val lat = a.toDoubleOrNull() ?: return@mapNotNull null
            val lng = b.toDoubleOrNull() ?: return@mapNotNull null
            LatLng(lat, lng)
        }
}
