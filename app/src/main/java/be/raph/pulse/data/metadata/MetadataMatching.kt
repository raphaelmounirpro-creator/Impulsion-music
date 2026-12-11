package be.raph.pulse.data.metadata

import be.raph.pulse.core.model.SearchText
import be.raph.pulse.core.model.UNKNOWN_ALBUM
import be.raph.pulse.core.model.UNKNOWN_ARTIST
import be.raph.pulse.core.model.UNKNOWN_TITLE
import be.raph.pulse.data.database.Track
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs

/** One MusicBrainz recording, reduced to what Impulsion Music may use. */
data class RemoteRecording(
    val recordingId: String,
    val score: Int,
    val title: String,
    val artist: String,
    val durationMs: Long,
    val releaseId: String?,
    val releaseGroupId: String?,
    val album: String,
    val year: Int,
    val genre: String,
)

/** Values proposed for a track. Blank or 0 means "nothing proposed". */
data class MetadataProposal(
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val year: Int = 0,
    val genre: String = "",
    val releaseId: String? = null,
    val releaseGroupId: String? = null,
    val score: Int = 0,
) {
    fun toJson(): String = JSONObject().put("title", title).put("artist", artist).put("album", album).put("year", year)
        .put("genre", genre).put("release", releaseId ?: "").put("group", releaseGroupId ?: "").put("score", score).toString()

    companion object {
        fun fromJson(text: String): MetadataProposal = JSONObject(text).let {
            MetadataProposal(
                it.optString("title"), it.optString("artist"), it.optString("album"), it.optInt("year"), it.optString("genre"),
                it.optString("release").ifBlank { null }, it.optString("group").ifBlank { null }, it.optInt("score"),
            )
        }

        fun of(recording: RemoteRecording) = MetadataProposal(
            recording.title, recording.artist, recording.album, recording.year, recording.genre,
            recording.releaseId, recording.releaseGroupId, recording.score,
        )
    }
}

sealed interface MatchDecision {
    /** Certain match: only the fields that are missing locally are filled. */
    data class Certain(val proposal: MetadataProposal) : MatchDecision
    /** Plausible match: nothing changes until the user validates it. */
    data class Uncertain(val proposal: MetadataProposal) : MatchDecision
    data object NotFound : MatchDecision
}

object MetadataMatching {
    const val CERTAIN_SCORE = 90
    const val PROPOSAL_SCORE = 60
    const val DURATION_TOLERANCE_MS = 3_000L

    /** A track deserves an online lookup when one of its descriptive fields is unknown. */
    fun isIncomplete(track: Track) = track.title == UNKNOWN_TITLE || track.artist == UNKNOWN_ARTIST || track.album == UNKNOWN_ALBUM || track.year == 0

    /** Lucene query for the MusicBrainz recording search. A title is always required; it is never enough alone to apply a result. */
    fun query(track: Track): String? {
        val title = track.title.takeUnless { it == UNKNOWN_TITLE || it.isBlank() } ?: return null
        val parts = mutableListOf("recording:${quote(title)}")
        track.artist.takeUnless { it == UNKNOWN_ARTIST || it.isBlank() }?.let { parts += "artist:${quote(it)}" }
        track.album.takeUnless { it == UNKNOWN_ALBUM || it.isBlank() }?.let { parts += "release:${quote(it)}" }
        return parts.joinToString(" AND ")
    }

    fun decide(track: Track, candidates: List<RemoteRecording>): MatchDecision {
        val best = candidates.maxWithOrNull(compareBy<RemoteRecording>({ certain(track, it) }, { it.score })) ?: return MatchDecision.NotFound
        return when {
            certain(track, best) -> MatchDecision.Certain(MetadataProposal.of(best))
            best.score >= PROPOSAL_SCORE -> MatchDecision.Uncertain(MetadataProposal.of(best))
            else -> MatchDecision.NotFound
        }
    }

    /** Same title, same artist (both known locally), a close duration and a high search score. */
    fun certain(track: Track, candidate: RemoteRecording): Boolean {
        if (candidate.score < CERTAIN_SCORE || track.artist == UNKNOWN_ARTIST || track.title == UNKNOWN_TITLE) return false
        val durationOk = track.durationMs <= 0 || candidate.durationMs <= 0 || abs(track.durationMs - candidate.durationMs) <= DURATION_TOLERANCE_MS
        return durationOk && same(track.title, candidate.title) && same(track.artist, candidate.artist)
    }

    /** Fields of [proposal] that may fill [track] without replacing a valid local value. */
    fun missingOnly(track: Track, proposal: MetadataProposal) = proposal.copy(
        title = proposal.title.takeIf { track.title == UNKNOWN_TITLE }.orEmpty(),
        artist = proposal.artist.takeIf { track.artist == UNKNOWN_ARTIST }.orEmpty(),
        album = proposal.album.takeIf { track.album == UNKNOWN_ALBUM }.orEmpty(),
        year = proposal.year.takeIf { track.year == 0 } ?: 0,
        genre = proposal.genre.takeIf { track.genre.isBlank() }.orEmpty(),
    )

    fun parseRecordings(json: String): List<RemoteRecording> {
        val recordings = JSONObject(json).optJSONArray("recordings") ?: return emptyList()
        return (0 until recordings.length()).mapNotNull { index ->
            val item = recordings.optJSONObject(index) ?: return@mapNotNull null
            val release = item.optJSONArray("releases")?.let(::preferredRelease)
            RemoteRecording(
                recordingId = item.optString("id").ifBlank { return@mapNotNull null },
                score = item.optInt("score"),
                title = item.optString("title"),
                artist = credit(item.optJSONArray("artist-credit")),
                durationMs = item.optLong("length", 0),
                releaseId = release?.optString("id")?.ifBlank { null },
                releaseGroupId = release?.optJSONObject("release-group")?.optString("id")?.ifBlank { null },
                album = release?.optString("title").orEmpty(),
                year = (release?.optString("date") ?: item.optString("first-release-date")).take(4).toIntOrNull() ?: 0,
                genre = topTag(item.optJSONArray("tags")),
            )
        }
    }

    /** An official album first, then the earliest dated release. */
    private fun preferredRelease(releases: JSONArray): JSONObject? = (0 until releases.length()).mapNotNull(releases::optJSONObject)
        .sortedWith(
            compareBy<JSONObject>(
                { it.optString("status") != "Official" },
                { it.optJSONObject("release-group")?.optString("primary-type") != "Album" },
                { it.optString("date").ifBlank { "9999" } },
            ),
        ).firstOrNull()

    private fun credit(credits: JSONArray?): String = if (credits == null) "" else (0 until credits.length()).joinToString("") { index ->
        credits.optJSONObject(index)?.let { it.optString("name") + it.optString("joinphrase") }.orEmpty()
    }.trim()

    private fun topTag(tags: JSONArray?): String = if (tags == null) "" else (0 until tags.length()).mapNotNull(tags::optJSONObject)
        .filter { it.optInt("count") > 0 }.maxByOrNull { it.optInt("count") }?.optString("name")?.replaceFirstChar(Char::titlecase).orEmpty()

    private fun quote(value: String) = "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

    private fun same(left: String, right: String) = key(left) == key(right)
    private fun key(value: String) = Regex("[\\p{L}\\p{N}]+").findAll(SearchText.normalize(value)).joinToString(" ") { it.value }
}
