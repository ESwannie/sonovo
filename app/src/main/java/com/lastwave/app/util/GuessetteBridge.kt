package com.lastwave.app.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.browser.customtabs.CustomTabsIntent
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

/**
 * Contract helpers connecting Sonovo (Android / Google TV) with Guessette (`guess.sonovo.co.za`).
 * Matches `js/sonovo-bridge.js` on the web side.
 */
object GuessetteBridge {
    const val BASE_URL = "https://guess.sonovo.co.za"
    const val SONOVO_MIX_URL = "https://guess.sonovo.co.za/sonovo"
    const val MAX_ARTISTS = 12
    const val MAX_ARTIST_LENGTH = 80
    const val MAX_QUERY_LENGTH = 160

    private val CONTROL_CHARS = Regex("[\\u0000-\\u001F\\u007F]")
    private val WHITESPACE = Regex("\\s+")
    private val PLACEHOLDER_ARTISTS = setOf("unknown", "unknown artist", "various artists")

    fun parseSearchDeepLinkQuery(uri: Uri?): String? =
        parseSearchDeepLinkQuery(
            scheme = uri?.scheme,
            host = uri?.host,
            rawQuery = uri?.getQueryParameter("q"),
        )

    fun parseSearchDeepLinkQuery(scheme: String?, host: String?, rawQuery: String?): String? {
        if (!scheme.equals("sonovo", ignoreCase = true) || !host.equals("search", ignoreCase = true)) {
            return null
        }
        val clean = rawQuery
            ?.replace(CONTROL_CHARS, " ")
            ?.replace(WHITESPACE, " ")
            ?.trim()
            ?.take(MAX_QUERY_LENGTH)
            ?.trim()
            .orEmpty()
        return clean.ifBlank { null }
    }

    /**
     * Extracts up to [limit] clean, case-insensitively deduplicated artist names.
     * Commas inside a name (e.g. "Tyler, The Creator") become spaces so Guessette's
     * comma-delimited `?artists=` parser never splits one artist into two.
     */
    fun extractTopArtists(artists: Iterable<String>, limit: Int = MAX_ARTISTS): List<String> {
        if (limit <= 0) return emptyList()
        val seen = HashSet<String>(limit)
        val out = ArrayList<String>(limit)
        for (raw in artists) {
            val clean = raw
                .replace(',', ' ')
                .replace(CONTROL_CHARS, " ")
                .replace(WHITESPACE, " ")
                .trim()
                .take(MAX_ARTIST_LENGTH)
                .trim()
            if (clean.isBlank()) continue
            val key = clean.lowercase()
            if (key in PLACEHOLDER_ARTISTS || !seen.add(key)) continue
            out += clean
            if (out.size >= limit) break
        }
        return out
    }

    fun buildLauncherUrl(artists: Iterable<String>, limit: Int = MAX_ARTISTS): String {
        val cleaned = extractTopArtists(artists, limit)
        if (cleaned.isEmpty()) return BASE_URL
        val encoded = URLEncoder.encode(cleaned.joinToString(","), StandardCharsets.UTF_8.name())
            .replace("+", "%20")
        return "$SONOVO_MIX_URL?artists=$encoded"
    }

    fun openInBrowser(context: Context, artists: Iterable<String>) {
        openUrl(context, buildLauncherUrl(artists))
    }

    fun openUrl(context: Context, url: String) {
        val uri = Uri.parse(url)
        val customTabsOpened = runCatching {
            CustomTabsIntent.Builder().build().launchUrl(context, uri)
        }.isSuccess
        if (customTabsOpened) return

        val fallbackOpened = runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }.isSuccess
        if (!fallbackOpened) {
            Toast.makeText(context, "No browser available to open Guessette", Toast.LENGTH_SHORT).show()
        }
    }
}
