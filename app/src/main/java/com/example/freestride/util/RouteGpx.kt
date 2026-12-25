package com.example.freestride.util

import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler
import java.io.InputStream
import java.io.StringReader
import java.util.Locale
import javax.xml.parsers.SAXParserFactory

/** [altitudes] matches [points]; null where the file gives none. */
data class GpxRoute(
    val name: String?,
    val type: String?,
    val points: List<LatLon>,
    val altitudes: List<Double?>
)

/**
 * GPX for planned routes. Unlike [GpxImporter] it also reads `<rte>`, keeps the file's point order (routes
 * have no times to sort by) and keeps unknown altitudes unknown.
 */
object RouteGpx {

    /** The first track or route in the file with at least two valid points, or null. */
    fun parse(input: InputStream): GpxRoute? {
        val handler = Handler()
        SAXParserFactory.newInstance().newSAXParser().parse(input, handler)
        return handler.result
    }

    fun build(name: String, type: String, points: List<LatLon>, altitudes: List<Double>?): String = buildString {
        append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        append("<gpx version=\"1.1\" creator=\"FreeStride\" xmlns=\"http://www.topografix.com/GPX/1/1\">\n")
        append("  <trk>\n    <name>").append(GpxExporter.escapeXml(name)).append("</name>\n")
        append("    <type>").append(GpxExporter.escapeXml(type)).append("</type>\n    <trkseg>\n")
        points.forEachIndexed { i, (lat, lon) ->
            append(String.format(Locale.US, "      <trkpt lat=\"%.6f\" lon=\"%.6f\">", lat, lon))
            if (altitudes != null) append(String.format(Locale.US, "<ele>%.1f</ele>", altitudes[i]))
            append("</trkpt>\n")
        }
        append("    </trkseg>\n  </trk>\n</gpx>\n")
    }

    private class Handler : DefaultHandler() {
        var result: GpxRoute? = null
        private val path = ArrayDeque<String>()
        private val text = StringBuilder()
        private var name: String? = null
        private var type: String? = null
        private var points = ArrayList<LatLon>()
        private var altitudes = ArrayList<Double?>()
        private var pointValid = false

        // Never fetch anything a file points to
        override fun resolveEntity(publicId: String?, systemId: String?) = InputSource(StringReader(""))

        override fun startElement(uri: String?, localName: String?, qName: String, attributes: Attributes) {
            val tag = qName.substringAfter(':').lowercase(Locale.US)
            path.addLast(tag)
            text.setLength(0)
            when (tag) {
                "trk", "rte" -> {
                    name = null
                    type = null
                    points = ArrayList()
                    altitudes = ArrayList()
                }
                "trkpt", "rtept" -> {
                    val lat = attributes.getValue("lat")?.toDoubleOrNull()
                    val lon = attributes.getValue("lon")?.toDoubleOrNull()
                    pointValid = lat != null && lon != null && lat in -90.0..90.0 && lon in -180.0..180.0
                    if (pointValid) {
                        points.add(lat!! to lon!!)
                        altitudes.add(null)
                    }
                }
            }
        }

        override fun characters(ch: CharArray, start: Int, length: Int) {
            text.append(ch, start, length)
        }

        override fun endElement(uri: String?, localName: String?, qName: String) {
            val tag = path.removeLast()
            val value = text.toString().trim()
            when (path.lastOrNull()) {
                "trk", "rte" -> when (tag) {
                    "name" -> name = value.ifBlank { null }
                    "type" -> type = value.ifBlank { null }
                }
                "trkpt", "rtept" -> if (tag == "ele" && pointValid) {
                    altitudes[altitudes.lastIndex] = value.toDoubleOrNull()?.takeIf { it.isFinite() }
                }
            }
            if ((tag == "trk" || tag == "rte") && result == null && points.size >= 2) {
                result = GpxRoute(name, type, points, altitudes)
            }
            text.setLength(0)
        }
    }
}
