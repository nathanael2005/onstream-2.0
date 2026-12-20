package com.nate.core.data.player

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import com.nate.core.domain.model.SubtitleLink

data class SubtitleCue(
    val startMs: Long,
    val endMs: Long,
    val text: String
)

object SubtitleParser {

    private val TIME_RANGE_REGEX = Regex(
        """(?:(\d{1,2}):)?(\d{1,2}):(\d{2})[.,](\d{1,3})\s*-->\s*(?:(\d{1,2}):)?(\d{1,2}):(\d{2})[.,](\d{1,3})"""
    )
    private val HTML_TAG_REGEX = Regex("""<[^>]+>""")
    private val ASS_TAG_REGEX = Regex("""\{[^}]*\}""")

    @OptIn(UnstableApi::class)
    fun toSubtitleConfiguration(subtitle: SubtitleLink): MediaItem.SubtitleConfiguration? {
        if (subtitle.url.isBlank() || !subtitle.url.startsWith("http")) {
            return null
        }

        val mimeType = when (subtitle.format.uppercase()) {
            "VTT" -> MimeTypes.TEXT_VTT
            "SRT" -> MimeTypes.APPLICATION_SUBRIP
            else -> MimeTypes.TEXT_VTT
        }

        return try {
            MediaItem.SubtitleConfiguration.Builder(Uri.parse(subtitle.url))
                .setMimeType(mimeType)
                .setLanguage(subtitle.lang)
                .setLabel(subtitle.label)
                .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                .build()
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Parses SRT and WebVTT subtitle text into timestamped cues sorted by start time.
     */
    fun parseCues(rawContent: String): List<SubtitleCue> {
        if (rawContent.isBlank()) return emptyList()

        val normalized = rawContent
            .removePrefix("\uFEFF")
            .replace("\r\n", "\n")
            .replace("\r", "\n")

        val cues = mutableListOf<SubtitleCue>()
        val blocks = normalized.split(Regex("\n{2,}"))

        for (block in blocks) {
            val lines = block.lines().map { it.trimEnd() }.filter { it.isNotBlank() }
            if (lines.isEmpty()) continue

            val firstLine = lines.first().trim()
            if (firstLine.startsWith("WEBVTT", ignoreCase = true) ||
                firstLine.startsWith("NOTE", ignoreCase = true) ||
                firstLine.startsWith("STYLE", ignoreCase = true) ||
                firstLine.startsWith("REGION", ignoreCase = true)
            ) {
                continue
            }

            val timeLineIndex = lines.indexOfFirst { TIME_RANGE_REGEX.containsMatchIn(it) }
            if (timeLineIndex == -1 || timeLineIndex >= lines.lastIndex) continue

            val match = TIME_RANGE_REGEX.find(lines[timeLineIndex]) ?: continue
            val startMs = parseTimestampMs(
                hours = match.groupValues[1],
                minutes = match.groupValues[2],
                seconds = match.groupValues[3],
                millis = match.groupValues[4]
            )
            val endMs = parseTimestampMs(
                hours = match.groupValues[5],
                minutes = match.groupValues[6],
                seconds = match.groupValues[7],
                millis = match.groupValues[8]
            )
            if (endMs <= startMs) continue

            val text = lines.subList(timeLineIndex + 1, lines.size)
                .joinToString("\n") { line ->
                    line.replace(HTML_TAG_REGEX, "")
                        .replace(ASS_TAG_REGEX, "")
                        .trim()
                }
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replace("&nbsp;", " ")
                .trim()

            if (text.isNotEmpty()) {
                cues.add(SubtitleCue(startMs = startMs, endMs = endMs, text = text))
            }
        }

        return cues.sortedBy { it.startMs }
    }

    /**
     * Finds the active cue text at [positionMs] (apply sync offset before calling:
     * adjustedPos = currentPositionMs - subtitleDelayMs).
     */
    fun findActiveCueText(cues: List<SubtitleCue>, positionMs: Long): String? {
        if (cues.isEmpty() || positionMs < 0L) return null

        var low = 0
        var high = cues.lastIndex
        var candidate = -1

        while (low <= high) {
            val mid = (low + high) ushr 1
            if (cues[mid].startMs <= positionMs) {
                candidate = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }

        if (candidate == -1) return null

        // Collect overlapping cues near the matched start time
        val active = mutableListOf<String>()
        var idx = candidate
        while (idx >= 0 && cues[idx].endMs >= positionMs) {
            if (positionMs in cues[idx].startMs..cues[idx].endMs) {
                active.add(0, cues[idx].text)
            }
            idx--
            if (candidate - idx > 4) break
        }
        return if (active.isEmpty()) null else active.joinToString("\n")
    }

    private fun parseTimestampMs(
        hours: String,
        minutes: String,
        seconds: String,
        millis: String
    ): Long {
        val h = hours.toLongOrNull() ?: 0L
        val m = minutes.toLongOrNull() ?: 0L
        val s = seconds.toLongOrNull() ?: 0L
        val ms = millis.padEnd(3, '0').take(3).toLongOrNull() ?: 0L
        return ((h * 3600L) + (m * 60L) + s) * 1000L + ms
    }
}
