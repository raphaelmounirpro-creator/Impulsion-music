package be.raph.pulse.core.model

import kotlin.math.abs

data class TrackPosition(val disc: Int, val track: Int)

object TrackNumbering {
    /**
     * MediaStore stores multi-disc sets as disc * 1000 + track (1003 = disc 1, track 3).
     * An explicit disc number (Android 11+, "2" or "2/3") takes precedence when present.
     */
    fun decode(rawTrack: Int, discText: String?): TrackPosition {
        val raw = rawTrack.coerceAtLeast(0)
        val explicitDisc = discText?.substringBefore('/')?.trim()?.toIntOrNull()?.takeIf { it in 1..999 }
        return TrackPosition(explicitDisc ?: raw / 1000, raw % 1000)
    }
}

enum class Mood(val label: String) {
    Calm("Calme"),
    Energy("Énergie"),
    Focus("Concentration"),
    Workout("Entraînement"),
    ;

    companion object {
        fun fromLabel(label: String): Mood? = entries.firstOrNull { it.label == label }
    }
}

/** Order of the track and favorite lists, remembered between launches by its [name]. */
enum class TrackSort(val label: String) {
    Title("Titre"),
    Artist("Artiste"),
    Album("Album"),
    Recent("Ajout récent"),
    Duration("Durée"),
    ;

    companion object {
        fun fromName(name: String?): TrackSort = entries.firstOrNull { it.name == name } ?: Title
    }
}

/** French plural: 0 and 1 take the singular form. */
fun countLabel(count: Long, singular: String, plural: String): String = "$count ${if (count in -1L..1L) singular else plural}"
fun countLabel(count: Int, singular: String, plural: String): String = countLabel(count.toLong(), singular, plural)

/**
 * Candidates offered when the user relinks an unavailable track. The match is never applied automatically:
 * the user confirms it. A title alone is never enough; artist and a close duration are also required.
 */
object RelinkRule {
    const val DURATION_TOLERANCE_MS = 2_000L

    fun matches(
        ghostTitle: String, ghostArtist: String, ghostDurationMs: Long,
        candidateTitle: String, candidateArtist: String, candidateDurationMs: Long,
    ): Boolean {
        if (ghostTitle == UNKNOWN_TITLE || ghostArtist == UNKNOWN_ARTIST) return false
        if (ghostDurationMs <= 0 || candidateDurationMs <= 0) return false
        return same(ghostTitle, candidateTitle) && same(ghostArtist, candidateArtist) &&
            abs(ghostDurationMs - candidateDurationMs) <= DURATION_TOLERANCE_MS
    }

    private fun same(left: String, right: String) = SearchText.normalize(left).trim() == SearchText.normalize(right).trim()
}
