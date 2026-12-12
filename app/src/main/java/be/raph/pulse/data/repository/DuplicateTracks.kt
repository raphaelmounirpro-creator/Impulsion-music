package be.raph.pulse.data.repository

import be.raph.pulse.core.model.TrackIdentity
import be.raph.pulse.data.database.Track

/**
 * Files with the same content are the same song stored twice: same fingerprint, or same full SHA-256 for rows created
 * before quick fingerprints. Two files whose full hashes are known and differ are never copies. One present copy is
 * kept; the other rows are redundant, hidden from the library and their user data moves to the kept copy.
 * Files that only share a title, artist or duration are never duplicates. Audio files are never deleted.
 */
object DuplicateTracks {
    /** Oldest file on the phone first, then the lowest source id: the kept copy does not change from one scan to the next. */
    private val keeperOrder = compareBy<Track>(
        { it.dateAdded <= 0 }, { it.dateAdded }, { it.externalId.toLongOrNull() ?: Long.MAX_VALUE }, { it.externalId }, { it.trackId },
    )

    /**
     * Redundant track id → kept track id. Redundant rows are the other present copies and unavailable rows identical to
     * a present copy. A content with no present copy keeps all its rows, so unavailable tracks stay recoverable.
     */
    fun plan(tracks: List<Track>): Map<String, String> {
        val redundant = HashMap<String, String>()
        copies(tracks).forEach { copies ->
            if (copies.size < 2) return@forEach
            val keeper = copies.filter { it.available }.minWithOrNull(keeperOrder) ?: return@forEach
            copies.forEach { if (it.trackId != keeper.trackId) redundant[it.trackId] = keeper.trackId }
        }
        return redundant
    }

    /**
     * Groups of rows with the same content. A row joins a group holding a copy of it, unless a member's known full
     * hash differs from its own. Rows are taken in a fixed order, so groups do not depend on the scan order.
     */
    private fun copies(tracks: List<Track>): List<List<Track>> {
        val groups = mutableListOf<MutableList<Track>>()
        val byKey = HashMap<String, MutableList<MutableList<Track>>>()
        tracks.filter { it.fingerprint.isNotBlank() }.sortedBy { it.trackId }.forEach { track ->
            val keys = listOfNotNull("f:" + track.fingerprint, track.sha256.takeIf(String::isNotBlank)?.let { "s:$it" })
            val group = keys.flatMap { byKey[it].orEmpty() }.firstOrNull { group ->
                group.none { it.sha256.isNotBlank() && track.sha256.isNotBlank() && it.sha256 != track.sha256 } &&
                    group.any { it.sourceId == track.sourceId &&
                        (!track.fingerprint.startsWith("q1:") || !it.fingerprint.startsWith("q1:") ||
                            (track.sha256.isNotEmpty() && it.sha256.isNotEmpty())) &&
                        TrackIdentity.sameContent(track.fingerprint, track.sha256, it.fingerprint, it.sha256) }
            } ?: mutableListOf<Track>().also(groups::add)
            group += track
            keys.forEach { key -> byKey.getOrPut(key) { mutableListOf() }.let { list -> if (list.none { it === group }) list += group } }
        }
        return groups
    }
}
