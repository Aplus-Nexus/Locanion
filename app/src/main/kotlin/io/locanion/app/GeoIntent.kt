package io.locanion.app

import android.net.Uri
import io.locanion.core.geo.LatLng
import io.locanion.feature.map.IncomingPoint

/** Parses geo:lat,lng[;u=..][?z=..&q=lat,lng(label)] (RFC 5870 + Android conventions). */
object GeoIntent {
    private val pair = Regex("""^\s*(-?\d+(?:\.\d+)?)\s*,\s*(-?\d+(?:\.\d+)?)""")

    fun parse(uri: Uri?): IncomingPoint? {
        if (uri == null || !uri.scheme.equals("geo", true)) return null
        val ssp = Uri.decode(uri.encodedSchemeSpecificPart ?: return null)
        val path = ssp.substringBefore('?')
        val q = ssp.substringAfter('?', "").split('&').firstOrNull { it.startsWith("q=") }?.removePrefix("q=").orEmpty()
        val fromQ = pair.find(q)?.let { m -> LatLng(m.groupValues[1].toDouble(), m.groupValues[2].toDouble()) }
        val label = q.substringAfter('(', "").substringBeforeLast(')', "").trim()
        val fromPath = pair.find(path)?.let { m -> LatLng(m.groupValues[1].toDouble(), m.groupValues[2].toDouble()) }
        val p = fromQ ?: fromPath?.takeIf { it.lat != 0.0 || it.lng != 0.0 } ?: return null
        if (!p.isValid) return null
        return IncomingPoint(p, label, fromGeoIntent = true)
    }
}
