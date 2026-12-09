package ua.POE.Task_abon.network

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.net.toUri
import androidx.hilt.work.HiltWorker
import androidx.work.*
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import okhttp3.MediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody
import ua.POE.Task_abon.R
import ua.POE.Task_abon.utils.ImageCompressor
import ua.POE.Task_abon.utils.PhotoCleanup
import ua.POE.Task_abon.utils.getFileName
import ua.POE.Task_abon.utils.hasPhoto
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException

/**
 * WorkManager for photoUploading
 * */
@HiltWorker
class UploadWorker @AssistedInject constructor(
    @Assisted val context: Context,
    @Assisted workerParameters: WorkerParameters,
    private val ioDispatcher: CoroutineDispatcher
) : CoroutineWorker(context, workerParameters), UploadRequestBody.UploadCallback {

    private val builder = NotificationCompat.Builder(context, CHANNEL_ID)

    private fun createNotification(percentage: Int, fileName: String) {
        if (ActivityCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        builder
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(fileName)
            .setContentText("Вигрузка фото...")
            .setProgress(100, percentage, false)
            .setOngoing(true)
            .setAutoCancel(true)
        NotificationManagerCompat.from(context).notify(NOTIFICATION_ID,builder.build())
    }

    override suspend fun doWork(): Result  {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O){
            val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager?
            val channel = NotificationChannel(CHANNEL_ID, CHANNEL_NAME,NotificationManager.IMPORTANCE_LOW)
            notificationManager?.createNotificationChannel(channel)
        }

        return withContext(ioDispatcher) {
            val inputPhotoUri = inputData.getStringArray(URI_ARRAY)
            try {
                uploadImages(inputPhotoUri?.toList() ?: emptyList())
            } catch (e: IOException) {
                Log.e(TAG, "Photo upload failed, will retry", e)
                // Network error: let WorkManager try again later
                NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
                retryOrFail()
            } catch (e: Exception) {
                Log.e(TAG, "Photo upload failed", e)
                NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
                Result.failure()
            }
        }
    }


    private fun uploadImages(uriStrings: List<String>): Result {

        if (uriStrings.isEmpty()) {
            return Result.success()
        }

        val list: ArrayList<MultipartBody.Part> = ArrayList()
        val tempFiles = ArrayList<File>()
        try {
            for (i in uriStrings.indices) {
                val uri = uriStrings[i].toUri()
                // A cancelled camera leaves an empty file behind; never send it
                if (!context.contentResolver.hasPhoto(uri)) {
                    Log.w(TAG, "Skipping missing or empty photo $uri")
                    continue
                }
                // Keep the original file name: the server builds {filial}/{account} from it
                val file = File(context.cacheDir, context.contentResolver.getFileName(uri))
                tempFiles.add(file)

                // Compressed copy (~100 KB); the original stays on the phone untouched
                if (!ImageCompressor.compress(context, uri, file)) {
                    val parcelFileDescriptor =
                        context.contentResolver.openFileDescriptor(uri, "r", null)
                            ?: return Result.failure()
                    parcelFileDescriptor.use { pfd ->
                        FileInputStream(pfd.fileDescriptor).use { input ->
                            FileOutputStream(file).use { output -> input.copyTo(output) }
                        }
                    }
                }
                val body = UploadRequestBody(file, "image", this)
                list.add(prepareFilePart(uri, body))
            }
            if (list.isEmpty()) {
                PhotoCleanup.onUploaded(context, uriStrings)
                return Result.success()
            }
            val result = send(list)
            // Photos of deleted tasks are no longer needed on the phone once the server has them
            if (result is Result.Success) PhotoCleanup.onUploaded(context, uriStrings)
            return result
        } finally {
            tempFiles.forEach { it.delete() }
        }
    }

    private fun send(list: List<MultipartBody.Part>): Result {

        // Synchronous call: the worker already runs on ioDispatcher, and the
        // result must be known before doWork() returns.
        val response = MyApi().uploadImage(
            list, RequestBody.create(MediaType.parse("multipart/form-data"), "json")
        ).execute()

        NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)

        val body = response.body()
        return when {
            // the server answers 200 with error = true when it could not store a photo
            response.isSuccessful && body != null && !body.error -> Result.success()
            response.isSuccessful -> {
                Log.e(TAG, "Server did not store the photos: ${body?.message ?: "empty response"}")
                retryOrFail()
            }
            response.code() >= 500 -> retryOrFail()
            else -> Result.failure()
        }
    }

    private fun retryOrFail(): Result =
        if (runAttemptCount < MAX_ATTEMPTS) Result.retry() else Result.failure()


    private fun prepareFilePart(
        fileUri: Uri, body: UploadRequestBody
    ): MultipartBody.Part {
        val file = fileUri.path?.let { File(it) }
        return MultipartBody.Part.createFormData("files", file?.name, body)
    }

    override fun onProgressUpdate(percentage: Int, fileName: String) {
        createNotification(percentage, fileName)
    }

    companion object {
        private const val TAG = "UploadWorker"
        const val NOTIFICATION_ID = 1
        const val CHANNEL_ID = "photo_channel"
        const val CHANNEL_NAME = "upload_photo"
        const val WORK_NAME = "upload_photo_worker"
        private const val URI_ARRAY = "URI_ARRAY"
        private const val MAX_ATTEMPTS = 5
        /** One tag per photo, so a deleted task can tell which of its photos still wait for upload */
        const val PHOTO_TAG_PREFIX = "photo:"

        fun makeRequest(uri: Array<String>) : OneTimeWorkRequest {
            return OneTimeWorkRequestBuilder<UploadWorker>().apply {
                setInputData(workDataOf(URI_ARRAY to uri))
                uri.forEach { addTag(PHOTO_TAG_PREFIX + it) }
                setConstraints(makeConstraints())
            }.build()
        }

        private fun makeConstraints() : Constraints {
            return Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
        }
    }
}