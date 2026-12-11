package be.raph.pulse.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first
import be.raph.pulse.core.model.*
import org.json.JSONArray
import org.json.JSONObject

private val Context.settings by preferencesDataStore("settings")
class SettingsStore(private val context: Context) {
    private val resumeKey = booleanPreferencesKey("restore_queue")
    val restoreQueue = context.settings.data.map { it[resumeKey] ?: true }
    suspend fun setRestoreQueue(enabled: Boolean) { context.settings.edit { it[resumeKey] = enabled } }
    private val sortKey = stringPreferencesKey("track_sort")
    val trackSort = context.settings.data.map { TrackSort.fromName(it[sortKey]) }
    suspend fun setTrackSort(sort: TrackSort) { context.settings.edit { it[sortKey] = sort.name } }
    private val excludedFoldersKey = stringSetPreferencesKey("excluded_music_folders")
    val excludedFolders = context.settings.data.map { it[excludedFoldersKey].orEmpty() }
    suspend fun setFolderExcluded(folder: String, excluded: Boolean) {
        context.settings.edit { preferences ->
            val current = preferences[excludedFoldersKey].orEmpty()
            preferences[excludedFoldersKey] = if (excluded) current + folder else current - folder
        }
    }

    // Online metadata is opt-in: nothing is sent until the user enables it or starts an analysis.
    private val autoLookupKey = booleanPreferencesKey("metadata_auto_lookup")
    private val autoCoversKey = booleanPreferencesKey("metadata_auto_covers")
    private val wifiOnlyKey = booleanPreferencesKey("metadata_wifi_only")
    val autoLookup = context.settings.data.map { it[autoLookupKey] ?: false }
    val autoCovers = context.settings.data.map { it[autoCoversKey] ?: false }
    val wifiOnly = context.settings.data.map { it[wifiOnlyKey] ?: true }
    suspend fun setAutoLookup(enabled: Boolean) { context.settings.edit { it[autoLookupKey] = enabled } }
    suspend fun setAutoCovers(enabled: Boolean) { context.settings.edit { it[autoCoversKey] = enabled } }
    suspend fun setWifiOnly(enabled: Boolean) { context.settings.edit { it[wifiOnlyKey] = enabled } }

    private val eqKey = stringPreferencesKey("equalizer")
    val equalizer = context.settings.data.map { preferences ->
        try { decodeEqualizer(preferences[eqKey] ?: "{}") } catch (_: Exception) { EqualizerSettings() }
    }
    suspend fun setEqualizer(value: EqualizerSettings) { importEqualizer(encodeEqualizer(value)) }
    suspend fun updateEqualizer(transform: (EqualizerSettings) -> EqualizerSettings) {
        context.settings.edit { preferences ->
            val old = try { decodeEqualizer(preferences[eqKey] ?: "{}") } catch (_: Exception) { EqualizerSettings() }
            val encoded = encodeEqualizer(transform(old))
            validateEqualizer(encoded)
            preferences[eqKey] = encoded
        }
    }
    suspend fun mergeEqualizer(value: String) {
        val incoming = decodeEqualizer(value)
        updateEqualizer { old -> incoming.copy(profiles = (old.profiles + incoming.profiles).distinctBy { it.id }) }
    }
    suspend fun validateEqualizerMerge(value: String) {
        val incoming = decodeEqualizer(value)
        require((equalizer.first().profiles + incoming.profiles).distinctBy { it.id }.size <= 50) { "La fusion dépasserait la limite de 50 profils audio." }
    }
    suspend fun exportEqualizer(): String = encodeEqualizer(equalizer.first())
    fun validateEqualizer(value: String) { decodeEqualizer(value) }
    suspend fun importEqualizer(value: String) { validateEqualizer(value); context.settings.edit { it[eqKey] = value } }
    private fun decodeEqualizer(text: String): EqualizerSettings {
        require(text.length <= 100_000)
        val root = JSONObject(text)
        fun gain(obj: JSONObject, key: String) = obj.optInt(key, 0).also { require(it in -12..12) }
        val profiles = root.optJSONArray("profiles") ?: JSONArray()
        require(profiles.length() <= 50)
        return EqualizerSettings(root.optBoolean("enabled", false), gain(root, "bass"), gain(root, "mid"), gain(root, "treble"),
            (0 until profiles.length()).map { index -> profiles.getJSONObject(index).let {
                EqualizerProfile(it.getString("id").also { id -> require(id.length in 1..160) }, it.getString("name").also { name -> require(name.isNotBlank() && name.length <= 80) }, gain(it, "bass"), gain(it, "mid"), gain(it, "treble"))
            } }.also { require(it.map { profile -> profile.id }.distinct().size == it.size) })
    }
    private fun encodeEqualizer(value: EqualizerSettings) = JSONObject().put("enabled", value.enabled).put("bass", value.bass).put("mid", value.mid).put("treble", value.treble)
        .put("profiles", JSONArray().apply { value.profiles.forEach { put(JSONObject().put("id", it.id).put("name", it.name).put("bass", it.bass).put("mid", it.mid).put("treble", it.treble)) } }).toString()
}
