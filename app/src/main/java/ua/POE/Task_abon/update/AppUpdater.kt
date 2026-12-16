package ua.POE.Task_abon.update

import android.app.Activity
import kotlinx.coroutines.flow.StateFlow
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Query

/**
 * Offers app updates from inside the app. The play build has nothing to do here (Google Play updates it);
 * the direct build, installed from an APK, downloads new versions from the task server. One per flavor,
 * bound in each flavor's UpdateModule.
 */
interface AppUpdater {
    /** null = nothing to offer (up to date, not checked yet, or offline). */
    val state: StateFlow<UpdateState?>

    /** Asks the server; at most every [UPDATE_CHECK_INTERVAL_MS] unless [force]. */
    fun check(force: Boolean = false)

    /** Available → download it. Ready → install. */
    fun proceed(activity: Activity)

    /** Hides an optional offer until the next launch. */
    fun dismiss()

    /** This phone's ID for staged rollouts (DEPLOY-UPDATES.md), shown in «Про програму»; null in the Play build. */
    val installId: String? get() = null
}

data class UpdateState(
    val versionName: String?,
    val notes: String = "",
    /** Below the server's minimum version: the dialog can't be put off. */
    val required: Boolean = false,
    val sizeBytes: Long? = null,
    val phase: UpdatePhase = UpdatePhase.Available,
    /** 0..1 while downloading, null when the size is unknown. */
    val progress: Float? = null,
    /** The last attempt failed: why, in words for the user. Proceeding retries. */
    val error: String? = null,
    /** Required, but the server has no APK to install. */
    val unavailable: Boolean = false,
)

enum class UpdatePhase { Available, Downloading, Ready, Installing }

/** GET taskabon/release?channel=&id= on the task server (see DEPLOY-UPDATES.md). */
data class AppRelease(
    val versionCode: Int = 0,
    val versionName: String? = null,
    val minVersionCode: Int = 0,
    val notes: String? = null,
    /** Relative to the API base URL; null when the server has no APK. */
    val apk: String? = null,
    val size: Long? = null,
    val sha256: String? = null,
)

interface AppReleaseApi {
    // no token: a phone must always be able to update
    @GET("taskabon/release")
    suspend fun release(@Query("channel") channel: String, @Query("id") id: String?): Response<AppRelease>
}

/** Checks closer together than this only repeat the last answer. */
const val UPDATE_CHECK_INTERVAL_MS = 15 * 60_000L
