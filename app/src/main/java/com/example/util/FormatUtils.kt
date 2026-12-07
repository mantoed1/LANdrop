package com.example.util

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs

object FormatUtils {

    fun formatBytes(bytes: Long): String {
        if (bytes < 0) return "0 B"
        if (bytes < 1024) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024) return String.format(Locale.US, "%.1f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024) return String.format(Locale.US, "%.1f MB", mb)
        val gb = mb / 1024.0
        if (gb < 1024) return String.format(Locale.US, "%.2f GB", gb)
        val tb = gb / 1024.0
        return String.format(Locale.US, "%.2f TB", tb)
    }

    fun formatSpeed(bytesPerSec: Long): String {
        if (bytesPerSec <= 0L) return "0.0 MB/s"
        return when {
            bytesPerSec < 1024 -> "$bytesPerSec B/s"
            bytesPerSec < 1024 * 1024 -> String.format(Locale.US, "%.0f KB/s", bytesPerSec / 1024.0)
            else -> String.format(Locale.US, "%.1f MB/s", bytesPerSec / (1024.0 * 1024.0))
        }
    }

    fun formatEta(seconds: Long): String {
        if (seconds < 0L) return "Menghitung…"
        if (seconds == 0L) return "< 1 dtk"
        val hrs = seconds / 3600
        val mins = (seconds % 3600) / 60
        val secs = seconds % 60
        return when {
            hrs > 0 -> "${hrs}j ${mins}m"
            mins > 0 -> "${mins}m ${secs}d"
            else -> "${secs} dtk"
        }
    }

    fun formatTimestampShort(millis: Long): String {
        val now = System.currentTimeMillis()
        val diff = abs(now - millis)
        val timeFmt = SimpleDateFormat("HH:mm", Locale.forLanguageTag("id-ID"))
        val calNow = Calendar.getInstance()
        val calTarget = Calendar.getInstance().apply { timeInMillis = millis }
        return when {
            diff < 60_000 -> "Baru saja"
            calNow.get(Calendar.YEAR) == calTarget.get(Calendar.YEAR) &&
                calNow.get(Calendar.DAY_OF_YEAR) == calTarget.get(Calendar.DAY_OF_YEAR) ->
                "Hari ini, ${timeFmt.format(Date(millis))}"
            calNow.get(Calendar.YEAR) == calTarget.get(Calendar.YEAR) &&
                calNow.get(Calendar.DAY_OF_YEAR) - calTarget.get(Calendar.DAY_OF_YEAR) == 1 ->
                "Kemarin, ${timeFmt.format(Date(millis))}"
            else -> SimpleDateFormat("d MMM yyyy, HH:mm", Locale.forLanguageTag("id-ID"))
                .format(Date(millis))
        }
    }

    fun formatDateGroup(millis: Long): String {
        val calNow = Calendar.getInstance()
        val calTarget = Calendar.getInstance().apply { timeInMillis = millis }
        return when {
            calNow.get(Calendar.YEAR) == calTarget.get(Calendar.YEAR) &&
                calNow.get(Calendar.DAY_OF_YEAR) == calTarget.get(Calendar.DAY_OF_YEAR) -> "Hari Ini"
            calNow.get(Calendar.YEAR) == calTarget.get(Calendar.YEAR) &&
                calNow.get(Calendar.DAY_OF_YEAR) - calTarget.get(Calendar.DAY_OF_YEAR) == 1 -> "Kemarin"
            else -> SimpleDateFormat("EEEE, d MMM yyyy", Locale.forLanguageTag("id-ID"))
                .format(Date(millis))
        }
    }

    /**
     * Prevents directory traversal (../, \, null bytes, control chars) on all incoming filenames.
     */
    fun sanitizeFileName(raw: String, fallback: String = "file_landrop"): String {
        val base = raw
            .replace('\\', '/')
            .substringAfterLast('/')
            .replace("\u0000", "")
            .replace(Regex("[\\x00-\\x1F\\x7F:*?\"<>|]"), "_")
            .trim()
            .trimStart('.')
        return if (base.isBlank() || base == "." || base == "..") fallback else base.take(180)
    }

    /**
     * Sanitizes optional relative folder segments (e.g. "Proyek/Foto/IMG_01.JPG" -> listOf("Proyek", "Foto")).
     */
    fun sanitizeSubfolderSegments(relativePath: String?): List<String> {
        if (relativePath.isNullOrBlank()) return emptyList()
        val normalized = relativePath.replace('\\', '/')
        val parentPart = if (normalized.contains('/')) normalized.substringBeforeLast('/') else ""
        if (parentPart.isBlank()) return emptyList()
        return parentPart.split('/')
            .map { seg ->
                seg.replace("\u0000", "")
                    .replace(Regex("[\\x00-\\x1F\\x7F:*?\"<>|]"), "_")
                    .trim()
            }
            .filter { it.isNotBlank() && it != "." && it != ".." }
            .take(8)
    }

    fun parseIpAndPort(rawInput: String, defaultPort: Int): Pair<String, Int>? {
        val trimmed = rawInput.trim()
            .removePrefix("https://")
            .removePrefix("http://")
            .removePrefix("landrop://")
            .substringBefore('/')
            .trim()
        if (trimmed.isBlank()) return null

        val parts = trimmed.split(':')
        val host = parts[0].trim()
        val port = if (parts.size >= 2) {
            parts[1].trim().toIntOrNull()?.takeIf { it in 1024..65535 } ?: return null
        } else {
            defaultPort
        }

        val octets = host.split('.')
        val isIpv4 = octets.size == 4 && octets.all { o ->
            val n = o.toIntOrNull()
            n != null && n in 0..255
        }
        val isHostname = host.matches(Regex("^[a-zA-Z0-9][a-zA-Z0-9.-]{0,62}$"))
        return if (isIpv4 || isHostname) host to port else null
    }
}
