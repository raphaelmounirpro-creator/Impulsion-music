package be.raph.pulse.data.metadata

import android.content.Context
import androidx.work.*
import be.raph.pulse.PulseApplication
import be.raph.pulse.data.database.Track
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first

/**
 * Background online lookup, independent of the screens and of playback. Results are stored in Room as they come,
 * so an interrupted run resumes where it stopped and the same request is not sent twice.
 */
class MetadataWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val app = applicationContext as PulseApplication
        val wholeLibrary = inputData.getBoolean(KEY_ALL, false)
        val covers = app.settings.autoCovers.first()
        val repository = app.metadataRepository
        if (wholeLibrary) repository.forgetFailures()
        val done = repository.lookedUpIds()
        // Tracks identified before covers were enabled still deserve their cover.
        val needCover = if (covers) repository.identifiedIds() else emptySet()
        val targets = app.repository.tracks.first().filter { track -> candidate(track, done, needCover, wholeLibrary, covers) }
        var identified = 0
        var proposals = 0
        var failed = 0
        var consecutiveFailures = 0
        targets.forEachIndexed { index, track ->
            setProgress(workDataOf(KEY_DONE to index, KEY_TOTAL to targets.size, KEY_IDENTIFIED to identified, KEY_PENDING to proposals, KEY_FAILED to failed))
            try {
                when (repository.lookup(track, covers)) {
                    LookupOutcome.Identified -> identified++
                    LookupOutcome.Pending -> proposals++
                    LookupOutcome.NotFound, LookupOutcome.Skipped -> failed++
                }
                consecutiveFailures = 0
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: RemoteServiceException) {
                failed++
                // The service is down or unreachable: stop now and let WorkManager try again later.
                if (failure.retryable && ++consecutiveFailures >= 3) return Result.retry()
            } catch (failure: Exception) {
                app.diagnostics.record("Métadonnées", failure)
                failed++
            }
        }
        return Result.success(workDataOf(KEY_DONE to targets.size, KEY_TOTAL to targets.size, KEY_IDENTIFIED to identified, KEY_PENDING to proposals, KEY_FAILED to failed))
    }

    /** Present local files not looked up yet: all of them for a whole-library analysis, otherwise incomplete ones. */
    private fun candidate(track: Track, done: Set<String>, needCover: Set<String>, wholeLibrary: Boolean, covers: Boolean): Boolean {
        if (!track.available || track.contentUri.isBlank()) return false
        val missingCover = covers && track.coverPath == null
        if (track.trackId in done) return missingCover && track.trackId in needCover
        return wholeLibrary || MetadataMatching.isIncomplete(track) || missingCover
    }

    companion object {
        const val UNIQUE_NAME = "metadata-lookup"
        const val KEY_ALL = "all"
        const val KEY_DONE = "done"
        const val KEY_TOTAL = "total"
        const val KEY_IDENTIFIED = "identified"
        const val KEY_PENDING = "pending"
        const val KEY_FAILED = "failed"

        fun enqueue(context: Context, wholeLibrary: Boolean, wifiOnly: Boolean, replace: Boolean) {
            val request = OneTimeWorkRequestBuilder<MetadataWorker>()
                .setInputData(workDataOf(KEY_ALL to wholeLibrary))
                .setConstraints(Constraints.Builder().setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 5, java.util.concurrent.TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(UNIQUE_NAME, if (replace) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP, request)
        }

        fun cancel(context: Context) { WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_NAME) }
    }
}
