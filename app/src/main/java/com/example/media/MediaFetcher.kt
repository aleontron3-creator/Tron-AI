package com.example.media

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class FetchedImage(
    val title: String,
    val imageUrl: String,
    val sourcePageUrl: String,
)

/**
 * Fetches real HTTPS image results from Wikimedia Commons (no API key required)
 * so Tron AI can proactively drop relevant visuals directly inside the chat panel.
 */
object MediaFetcher {

    suspend fun searchImages(query: String, maxResults: Int = 3): List<FetchedImage> =
        withContext(Dispatchers.IO) {
            val clean = query.trim().ifBlank { "gold bullion finance chart" }
            val encoded = URLEncoder.encode(clean, "UTF-8")
            val apiUrl =
                "https://commons.wikimedia.org/w/api.php?action=query&generator=search" +
                    "&gsrnamespace=6&gsrlimit=${maxResults.coerceIn(1, 6)}" +
                    "&gsrsearch=$encoded" +
                    "&prop=imageinfo&iiprop=url|mime&iiurlwidth=720&format=json"

            val conn = (URL(apiUrl).openConnection() as? HttpURLConnection) ?: return@withContext emptyList()
            try {
                conn.requestMethod = "GET"
                conn.connectTimeout = 8_000
                conn.readTimeout = 8_000
                conn.setRequestProperty("User-Agent", "TronAI-Android/1.0")
                if (conn.responseCode !in 200..299) return@withContext emptyList()

                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val root = JSONObject(body)
                val pages = root.optJSONObject("query")?.optJSONObject("pages") ?: return@withContext emptyList()

                val results = mutableListOf<FetchedImage>()
                val keys = pages.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val page = pages.optJSONObject(key) ?: continue
                    val rawTitle = page.optString("title").removePrefix("File:").substringBeforeLast(".")
                    val info = page.optJSONArray("imageinfo")?.optJSONObject(0) ?: continue
                    val mime = info.optString("mime").lowercase()
                    if (mime !in setOf("image/jpeg", "image/png", "image/webp")) continue
                    val url = info.optString("thumburl").ifBlank { info.optString("url") }
                    if (!url.startsWith("https://")) continue
                    val descUrl = info.optString("descriptionurl", url)
                    results.add(
                        FetchedImage(
                            title = rawTitle.ifBlank { clean },
                            imageUrl = url,
                            sourcePageUrl = descUrl,
                        ),
                    )
                }
                results
            } catch (_: Exception) {
                emptyList()
            } finally {
                conn.disconnect()
            }
        }
}
