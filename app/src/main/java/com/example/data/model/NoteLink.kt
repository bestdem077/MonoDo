package com.example.data.model

import java.net.URI
import java.util.Locale
import java.util.UUID

data class NoteLink(
    val id: String = UUID.randomUUID().toString(),
    val label: String = "",
    val url: String
)

/**
 * Validates and normalizes user-entered URLs for Notes so only safe http/https links
 * can be stored and opened in the browser.
 */
object NoteLinkValidator {

    private val BLOCKED_SCHEMES = listOf("javascript:", "data:", "file:", "content:", "intent:", "tel:", "mailto:")

    /**
     * Returns a normalized `https://...` or `http://...` URL string, or null if invalid/unsafe.
     */
    fun normalizeAndValidate(rawUrl: String): String? {
        val trimmed = rawUrl.trim()
        if (trimmed.isBlank() || trimmed.contains(" ") || trimmed.contains("\n")) return null

        val lower = trimmed.lowercase(Locale.US)
        if (BLOCKED_SCHEMES.any { lower.startsWith(it) }) return null

        val candidate = if (lower.startsWith("http://") || lower.startsWith("https://")) {
            trimmed
        } else if (trimmed.contains("://")) {
            // Reject any non-http(s) explicit scheme
            return null
        } else {
            "https://$trimmed"
        }

        return try {
            val uri = URI(candidate)
            val scheme = uri.scheme?.lowercase(Locale.US)
            val host = uri.host
            if ((scheme == "http" || scheme == "https") && !host.isNullOrBlank() && host.contains(".")) {
                uri.toASCIIString()
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    fun displayHost(url: String): String {
        return try {
            val host = URI(url).host?.removePrefix("www.")
            host?.takeIf { it.isNotBlank() } ?: url
        } catch (_: Exception) {
            url.removePrefix("https://").removePrefix("http://").removePrefix("www.")
        }
    }

    fun displayLabel(link: NoteLink): String {
        return link.label.trim().ifBlank { displayHost(link.url) }
    }
}
