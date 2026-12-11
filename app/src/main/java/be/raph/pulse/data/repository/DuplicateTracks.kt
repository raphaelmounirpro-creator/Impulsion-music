package be.raph.pulse.data.repository

import be.raph.pulse.data.database.Track

/**
 * Files with the same SHA-256 fingerprint are byte-identical: the same song stored twice. One present copy is kept;
 * the other rows are redundant, hidden from the library and their user data moves to the kept copy.
 * Files that only share a title, artist or duration are never duplicates. Audio files are never deleted.
 */
object DuplicateTracks {
    /** Oldest file on the phone first, then the lowest source id: the kept copy does not change from one scan to the next. */
    private val keeperOrder = compareBy<Track>(
        { it.dateAdded <= 0 }, { it.dateAdded }, { it.externalId.toLongOrNull() ?: Long.MAX_VALUE }, { it.externalId }, { it.trackId },
    )

    /**
     * Redundant track id → kept track id. Redundant rows are the other present copies and unavailable rows identical to
     * a present copy. A fingerprint with no present copy keeps all its rows, so unavailable tracks stay recoverable.
     */
    fun plan(tracks: List<Track>): Map<String, String> {
        val redundant = HashMap<String, String>()
        tracks.filter { it.fingerprint.isNotBlank() }.groupBy { it.fingerprint }.values.forEach { copies ->
            if (copies.size < 2) return@forEach
            val keeper = copies.filter { it.available }.minWithOrNull(keeperOrder) ?: return@forEach
            copies.forEach { if (it.trackId != keeper.trackId) redundant[it.trackId] = keeper.trackId }
        }
        return redundant
    }
}
