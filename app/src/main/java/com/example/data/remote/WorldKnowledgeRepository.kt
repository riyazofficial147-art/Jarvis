package com.example.data.remote

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

private const val TAG = "WorldKnowledgeRepo"

data class WorldDossier(
    val title: String,
    val subtitle: String,
    val category: String,
    val summary: String,
    val deepDetails: String,
    val keyFacts: List<String>,
    val quickStats: List<Pair<String, String>>,
    val relatedTopics: List<String>,
    val sourceLabel: String,
    val languageCode: String,
    val sourceUrl: String = ""
)

class WorldKnowledgeRepository {

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()

    /**
     * Fetches real live encyclopedia knowledge for virtually any topic in the world using the
     * open English & Tamil Wikipedia REST / Search APIs (no API key required).
     */
    suspend fun fetchLiveEncyclopedia(
        query: String,
        preferTamil: Boolean
    ): WorldDossier? = withContext(Dispatchers.IO) {
        val cleaned = extractTopicFromQuestion(query)
        if (cleaned.isBlank()) return@withContext null

        val primaryLang = if (preferTamil) "ta" else "en"
        val primaryResult = fetchWikipediaForLang(cleaned, primaryLang)
        if (primaryResult != null) return@withContext primaryResult

        // Fallback to English Wikipedia if Tamil page didn't exist for the topic
        if (primaryLang == "ta") {
            return@withContext fetchWikipediaForLang(cleaned, "en")
        }
        null
    }

    private fun fetchWikipediaForLang(topic: String, lang: String): WorldDossier? {
        return try {
            val encodedSearch = URLEncoder.encode(topic, "UTF-8")
            val searchUrl =
                "https://$lang.wikipedia.org/w/api.php?action=opensearch&search=$encodedSearch&limit=5&namespace=0&format=json"

            val searchReq = Request.Builder()
                .url(searchUrl)
                .header("User-Agent", "JarvisAIAndroid/1.0 (WorldIntelHUD)")
                .build()

            val titles = client.newCall(searchReq).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val body = resp.body?.string().orEmpty()
                val rootArray = org.json.JSONArray(body)
                val titleArray = rootArray.optJSONArray(1) ?: return null
                (0 until titleArray.length()).map { titleArray.getString(it) }
            }

            val bestTitle = titles.firstOrNull() ?: return null
            val related = titles.drop(1).take(4)

            val encodedTitle = URLEncoder.encode(bestTitle.replace(" ", "_"), "UTF-8")
            val summaryUrl = "https://$lang.wikipedia.org/api/rest_v1/page/summary/$encodedTitle"
            val summaryReq = Request.Builder()
                .url(summaryUrl)
                .header("User-Agent", "JarvisAIAndroid/1.0 (WorldIntelHUD)")
                .build()

            client.newCall(summaryReq).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val json = JSONObject(resp.body?.string().orEmpty())
                val extract = json.optString("extract", "").trim()
                if (extract.isBlank()) return null

                val title = json.optString("title", bestTitle)
                val description = json.optString("description", "Global Knowledge Record")
                val pageUrl = json.optJSONObject("content_urls")
                    ?.optJSONObject("desktop")
                    ?.optString("page", "")
                    .orEmpty()

                val sentences = extract
                    .split(Regex("(?<=[.!?।])\\s+"))
                    .map { it.trim() }
                    .filter { it.length > 15 }

                val spokenSummary = sentences.take(2).joinToString(" ").ifBlank { extract.take(260) }
                val facts = sentences.take(5)

                WorldDossier(
                    title = title,
                    subtitle = description.replaceFirstChar { it.uppercase() },
                    category = if (lang == "ta") "உலக அறிவு • WORLD INTEL" else "WORLD ENCYCLOPEDIA",
                    summary = spokenSummary,
                    deepDetails = extract,
                    keyFacts = facts,
                    quickStats = listOf(
                        "Source" to if (lang == "ta") "Tamil Wiki" else "Global Wiki",
                        "Language" to if (lang == "ta") "தமிழ் (TA)" else "English (EN)",
                        "Facts" to "${facts.size} Verified"
                    ),
                    relatedTopics = related,
                    sourceLabel = if (lang == "ta") "LIVE TAMIL ENCYCLOPEDIA" else "LIVE WORLD ENCYCLOPEDIA",
                    languageCode = if (lang == "ta") "ta-IN" else "en-IN",
                    sourceUrl = pageUrl
                )
            }
        } catch (e: Exception) {
            Log.w(TAG, "Wikipedia lookup failed for '$topic' ($lang): ${e.message}")
            null
        }
    }

    private fun extractTopicFromQuestion(raw: String): String {
        val cleaned = raw
            .replace(
                Regex("(?i)^(tell me|explain|what is|what are|who is|who was|where is|history of|details? about|all details? about|about|give me info on|search|jarvis|hey jarvis|boss)\\s+"),
                ""
            )
            .replace(Regex("(?i)\\b(in the world|in tamil|in english|please|boss|பற்றி சொல்|பற்றி|என்றால் என்ன)\\b"), "")
            .replace(Regex("[?!.,]+$"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
        return cleaned.ifBlank { raw.trim() }
    }
}
