package ua.POE.Task_abon.utils

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.core.net.toUri
import androidx.work.WorkInfo
import androidx.work.WorkManager
import ua.POE.Task_abon.network.UploadWorker

/**
 * Deletes photo files from the phone once nothing needs them.
 *
 * When a task is deleted or its results are cleared, its photos are no longer needed on the phone.
 * But the upload may still be waiting (no network), so a photo that is still queued is only
 * marked here and deleted by [UploadWorker] after a successful upload. A photo that is not
 * queued is deleted right away.
 */
object PhotoCleanup {

    private const val TAG = "PhotoCleanup"
    private const val PREFS = "photo_cleanup"
    private const val KEY_DELETE_AFTER_UPLOAD = "delete_after_upload"

    /** Call from a background thread, before the task's results are removed from the database. */
    fun onTaskRemoved(context: Context, workManager: WorkManager, photoUris: List<String>) {
        if (photoUris.isEmpty()) return
        // Mark first, then check the queue: if an upload finishes in between, it already
        // sees the mark and deletes the file itself.
        mark(context, photoUris)

        val unfinished = workManager.getWorkInfosForUniqueWork(UploadWorker.WORK_NAME).get()
            .filter { it.state !in FINISHED }
        // Uploads queued by older versions carry no photo tags: keep everything until they are done
        val olderUploadPending = unfinished.any { info -> info.tags.none { it.startsWith(UploadWorker.PHOTO_TAG_PREFIX) } }
        if (olderUploadPending) return

        val queued = unfinished.flatMap { it.tags }
            .filter { it.startsWith(UploadWorker.PHOTO_TAG_PREFIX) }
            .map { it.removePrefix(UploadWorker.PHOTO_TAG_PREFIX) }
            .toSet()
        val notQueued = photoUris.filter { it !in queued }
        notQueued.forEach { delete(context, it) }
        unmark(context, notQueued)
    }

    /** Called by [UploadWorker] after the server stored the photos. */
    fun onUploaded(context: Context, photoUris: List<String>) {
        val marked = marked(context)
        val toDelete = photoUris.filter { it in marked }
        if (toDelete.isEmpty()) return
        toDelete.forEach { delete(context, it) }
        unmark(context, toDelete)
    }

    private fun delete(context: Context, uri: String) {
        try {
            context.contentResolver.delete(uri.toUri(), null, null)
        } catch (e: Exception) {
            Log.w(TAG, "Could not delete photo $uri", e)
        }
    }

    private val FINISHED = setOf(WorkInfo.State.SUCCEEDED, WorkInfo.State.FAILED, WorkInfo.State.CANCELLED)

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun marked(context: Context): Set<String> =
        prefs(context).getStringSet(KEY_DELETE_AFTER_UPLOAD, emptySet()).orEmpty()

    @Synchronized
    private fun mark(context: Context, uris: List<String>) {
        prefs(context).edit().putStringSet(KEY_DELETE_AFTER_UPLOAD, marked(context) + uris).commit()
    }

    @Synchronized
    private fun unmark(context: Context, uris: List<String>) {
        prefs(context).edit().putStringSet(KEY_DELETE_AFTER_UPLOAD, marked(context) - uris.toSet()).commit()
    }
}
