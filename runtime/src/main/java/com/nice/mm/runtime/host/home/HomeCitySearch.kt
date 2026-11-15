package com.nice.mm.runtime.host.home

import com.nice.mm.runtime.host.HostEnvironment
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Source public fallback city lookup, shared with the Nice settings process; no host credentials. */
object HomeCitySearch {
    data class City(val name: String, val latitude: Double, val longitude: Double)

    @JvmStatic fun search(query: String): List<City> {
        HostEnvironment.requireWorker()
        require(query.isNotBlank() && query.length <= 80)
        val encoded = URLEncoder.encode(query.trim(), "UTF-8")
        val connection = URL("https://geocoding-api.open-meteo.com/v1/search?name=$encoded&count=10&language=zh&format=json").openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 5000; connection.readTimeout = 5000
            connection.setRequestProperty("User-Agent", "Nice-Weather/1.0")
            check(connection.responseCode == 200)
            val json = connection.inputStream.use { JSONObject(HomeHttp.readText(it, 256 * 1024)) }
            val results = json.optJSONArray("results") ?: return emptyList()
            return (0 until minOf(results.length(), 10)).mapNotNull { index ->
                val city = results.getJSONObject(index)
                val latitude = city.getDouble("latitude"); val longitude = city.getDouble("longitude")
                if (!latitude.isFinite() || latitude !in -90.0..90.0 || !longitude.isFinite() || longitude !in -180.0..180.0) null
                else City(listOf(city.optString("name"), city.optString("admin1"), city.optString("country"))
                    .filter { it.isNotBlank() }.distinct().joinToString(" · "), latitude, longitude)
            }
        } finally { connection.disconnect() }
    }
}