package io.locanion.core.ui

import io.locanion.core.database.Settings
import io.locanion.core.geo.CoordSystem

/**
 * A raster tile source and the datum its tiles are drawn in. All overlay geometry is converted
 * from WGS-84 into [crs] before drawing and back on input, so taps land exactly where the user points.
 */
data class TileSpec(
    val id: String,
    val name: String,
    val urls: List<String>,
    val crs: CoordSystem,
    val maxZoom: Int = 19,
    val overlayUrls: List<String> = emptyList(),
    val satellite: Boolean = false,
)

object TileSources {
    private fun amap(style: Int) = (1..4).map {
        "https://webrd0$it.is.autonavi.com/appmaptile?lang=zh_cn&size=1&scale=1&style=$style&x={x}&y={y}&z={z}"
    }

    fun all(s: Settings): List<TileSpec> = buildList {
        add(TileSpec("amap", "高德", amap(8), CoordSystem.GCJ02, 18))
        add(TileSpec("amap_sat", "高德卫星", (1..4).map { "https://webst0$it.is.autonavi.com/appmaptile?style=6&x={x}&y={y}&z={z}" },
            CoordSystem.GCJ02, 18, overlayUrls = (1..4).map { "https://webst0$it.is.autonavi.com/appmaptile?style=8&x={x}&y={y}&z={z}" }, satellite = true))
        add(TileSpec("osm", "OpenStreetMap", listOf("https://tile.openstreetmap.org/{z}/{x}/{y}.png"), CoordSystem.WGS84, 19))
        if (s.tiandituKey.isNotBlank()) {
            val k = s.tiandituKey.trim()
            add(TileSpec("tdt", "天地图", (0..7).map { "https://t$it.tianditu.gov.cn/DataServer?T=vec_w&x={x}&y={y}&l={z}&tk=$k" },
                CoordSystem.WGS84, 18, overlayUrls = (0..7).map { "https://t$it.tianditu.gov.cn/DataServer?T=cva_w&x={x}&y={y}&l={z}&tk=$k" }))
            add(TileSpec("tdt_sat", "天地图影像", (0..7).map { "https://t$it.tianditu.gov.cn/DataServer?T=img_w&x={x}&y={y}&l={z}&tk=$k" },
                CoordSystem.WGS84, 18, overlayUrls = (0..7).map { "https://t$it.tianditu.gov.cn/DataServer?T=cia_w&x={x}&y={y}&l={z}&tk=$k" }, satellite = true))
        }
        if (s.customTileUrl.isNotBlank()) {
            val urls = expandSubdomains(s.customTileUrl.trim())
            add(TileSpec("custom", "自定义", urls, s.customTileCrs, 20))
        }
    }

    fun resolve(s: Settings): TileSpec = all(s).firstOrNull { it.id == s.tileSource } ?: all(s).first()

    /** Supports {s} -> a/b/c and {0-3} style ranges. */
    private fun expandSubdomains(url: String): List<String> {
        Regex("""\{(\d)-(\d)\}""").find(url)?.let { m ->
            val (a, b) = m.destructured
            return (a.toInt()..b.toInt()).map { url.replace(m.value, it.toString()) }
        }
        if ("{s}" in url) return listOf("a", "b", "c").map { url.replace("{s}", it) }
        return listOf(url)
    }
}
