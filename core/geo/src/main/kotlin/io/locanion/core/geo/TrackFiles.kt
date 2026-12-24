package io.locanion.core.geo

import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.InputStream
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory

data class TrackPoint(val lat: Double, val lng: Double, val ele: Double? = null) {
    fun latLng() = LatLng(lat, lng)
}

data class ParsedTrack(val name: String?, val points: List<TrackPoint>)

/** GPX 1.0/1.1 and KML 2.2 import/export. Coordinates are WGS-84 per both specifications. */
object TrackFiles {

    fun parse(input: InputStream): ParsedTrack {
        val doc = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            isExpandEntityReferences = false
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
        }.newDocumentBuilder().parse(input)
        val root = doc.documentElement
        return when (root.local()) {
            "gpx" -> parseGpx(root)
            "kml" -> parseKml(root)
            else -> throw IllegalArgumentException("不支持的文件格式：${root.local()}")
        }
    }

    fun parse(text: String): ParsedTrack = parse(text.byteInputStream())

    private fun parseGpx(root: Element): ParsedTrack {
        val all = root.descendants()
        val name = all.firstOrNull { it.local() == "name" }?.textContent?.trim()
        fun collect(tag: String) = all.filter { it.local() == tag }.mapNotNull { e ->
            val lat = e.getAttribute("lat").toDoubleOrNull() ?: return@mapNotNull null
            val lon = e.getAttribute("lon").toDoubleOrNull() ?: return@mapNotNull null
            val ele = e.descendants().firstOrNull { it.local() == "ele" }?.textContent?.trim()?.toDoubleOrNull()
            TrackPoint(lat, lon, ele)
        }
        val pts = collect("trkpt").ifEmpty { collect("rtept") }.ifEmpty { collect("wpt") }
        require(pts.isNotEmpty()) { "GPX 中没有轨迹点" }
        return ParsedTrack(name, pts)
    }

    private fun parseKml(root: Element): ParsedTrack {
        val all = root.descendants()
        val name = all.firstOrNull { it.local() == "name" }?.textContent?.trim()
        val pts = mutableListOf<TrackPoint>()
        // Prefer LineString / gx:Track over loose Points.
        val lines = all.filter { it.local() == "LineString" || it.local() == "LinearRing" }
        val coordsElems = if (lines.isNotEmpty()) lines.flatMap { l -> l.descendants().filter { it.local() == "coordinates" } }
        else all.filter { it.local() == "coordinates" }
        coordsElems.forEach { c ->
            c.textContent.trim().split(Regex("\\s+")).forEach { tuple ->
                val parts = tuple.split(',')
                if (parts.size >= 2) {
                    val lng = parts[0].toDoubleOrNull()
                    val lat = parts[1].toDoubleOrNull()
                    if (lat != null && lng != null) pts += TrackPoint(lat, lng, parts.getOrNull(2)?.toDoubleOrNull())
                }
            }
        }
        if (pts.isEmpty()) {
            all.filter { it.local() == "coord" }.forEach { c ->
                val parts = c.textContent.trim().split(Regex("\\s+"))
                val lng = parts.getOrNull(0)?.toDoubleOrNull()
                val lat = parts.getOrNull(1)?.toDoubleOrNull()
                if (lat != null && lng != null) pts += TrackPoint(lat, lng, parts.getOrNull(2)?.toDoubleOrNull())
            }
        }
        require(pts.isNotEmpty()) { "KML 中没有坐标" }
        return ParsedTrack(name, pts)
    }

    fun toGpx(name: String, points: List<TrackPoint>): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8"?>""").append('\n')
        append("""<gpx version="1.1" creator="Locanion" xmlns="http://www.topografix.com/GPX/1/1">""").append('\n')
        append("  <trk><name>").append(escape(name)).append("</name><trkseg>\n")
        points.forEach { p ->
            append("    <trkpt lat=\"").append(fmt(p.lat)).append("\" lon=\"").append(fmt(p.lng)).append("\">")
            p.ele?.let { append("<ele>").append("%.2f".format(Locale.US, it)).append("</ele>") }
            append("</trkpt>\n")
        }
        append("  </trkseg></trk>\n</gpx>\n")
    }

    fun toKml(name: String, points: List<TrackPoint>): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8"?>""").append('\n')
        append("""<kml xmlns="http://www.opengis.net/kml/2.2"><Document>""").append('\n')
        append("  <name>").append(escape(name)).append("</name>\n")
        append("  <Placemark><name>").append(escape(name)).append("</name><LineString><tessellate>1</tessellate><coordinates>\n")
        points.forEach { p ->
            append("    ").append(fmt(p.lng)).append(',').append(fmt(p.lat))
            append(',').append("%.2f".format(Locale.US, p.ele ?: 0.0)).append('\n')
        }
        append("  </coordinates></LineString></Placemark>\n</Document></kml>\n")
    }

    private fun fmt(v: Double) = "%.7f".format(Locale.US, v)
    private fun escape(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    private fun Node.local(): String = localName ?: nodeName.substringAfter(':')

    private fun Element.descendants(): List<Element> {
        val out = ArrayList<Element>()
        fun walk(n: Node) {
            val children = n.childNodes
            for (i in 0 until children.length) {
                val c = children.item(i)
                if (c is Element) { out += c; walk(c) }
            }
        }
        walk(this)
        return out
    }
}
