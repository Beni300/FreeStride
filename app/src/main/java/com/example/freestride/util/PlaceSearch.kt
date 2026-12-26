package com.example.freestride.util

import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale

/** [detail] tells places of the same name apart, such as "Lyon, France". */
data class Place(val name: String, val detail: String, val point: LatLon)

/** Keyless place and address search (Photon by komoot, on OpenStreetMap data). */
class PlaceSearch(private val fetch: HttpFetch = RouteServices.Companion::http) {
    private val cache = lruCache<String, List<Place>>(50)

    /** Places matching [query], those near [near] first. Throws when the service cannot be reached. */
    suspend fun search(query: String, near: LatLon?, language: String): List<Place> {
        val url = searchUrl(query, near, language)
        synchronized(cache) { cache[url] }?.let { return it }
        val reply = fetch(url, null)
        check(reply.code == 200) { "Place search answered ${reply.code}" }
        return parse(reply.body).also { synchronized(cache) { cache[url] = it } }
    }

    companion object {
        /** Others are refused; "default" gives local names. */
        private val LANGUAGES = setOf("en", "de", "fr")

        internal fun searchUrl(query: String, near: LatLon?, language: String): String {
            val lang = if (language in LANGUAGES) language else "default"
            // About 1 km is enough to rank by, and says less about where someone is
            val bias = near?.let { String.format(Locale.US, "&lat=%.2f&lon=%.2f", it.first, it.second) }.orEmpty()
            return "https://photon.komoot.io/api/?q=${URLEncoder.encode(query.trim(), "UTF-8")}&limit=10&lang=$lang$bias"
        }

        internal fun parse(body: String): List<Place> {
            val features = JSONObject(body).getJSONArray("features")
            return List(features.length()) { features.getJSONObject(it) }.mapNotNull { feature ->
                val at = feature.getJSONObject("geometry").getJSONArray("coordinates")
                val info = feature.getJSONObject("properties")
                val address = listOf(info.optString("street"), info.optString("housenumber")).filter { it.isNotEmpty() }.joinToString(" ")
                val name = info.optString("name").ifEmpty { address }.ifEmpty { return@mapNotNull null }
                val detail = listOf("city", "county", "state", "country").map { info.optString(it) }
                    .filter { it.isNotEmpty() && it != name }.distinct()
                Place(name, (detail.take(1) + detail.takeLast(1)).distinct().joinToString(", "), at.getDouble(1) to at.getDouble(0))
            }.distinctBy { it.name to it.detail }
        }
    }
}
