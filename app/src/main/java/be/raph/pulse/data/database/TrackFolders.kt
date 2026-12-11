package be.raph.pulse.data.database

val Track.folder: String?
    get() = mediaPath.substringBeforeLast('/', "").takeIf { it.isNotEmpty() }

fun Track.isExcludedBy(folders: Set<String>): Boolean {
    if (folders.isEmpty()) return false
    var parent = folder
    while (parent != null) {
        if (parent in folders) return true
        parent = parent.substringBeforeLast('/', "").takeIf { it.isNotEmpty() }
    }
    return false
}
