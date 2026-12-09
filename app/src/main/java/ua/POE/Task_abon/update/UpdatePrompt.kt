package ua.POE.Task_abon.update

import android.app.Activity
import android.view.View
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch
import ua.POE.Task_abon.R
import java.util.Locale

/**
 * The update dialog. Follows the updater's state while the activity is started, checks the server on
 * every start (at most every 15 minutes), and comes back on the next start if it was closed by a restart.
 */
class UpdatePrompt(private val activity: Activity, private val updater: AppUpdater) {

    private var dialog: AlertDialog? = null

    fun attach(owner: LifecycleOwner) {
        owner.lifecycleScope.launch {
            owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                updater.check()
                try {
                    updater.state.collect { render(it) }
                } finally {
                    close()
                }
            }
        }
    }

    private fun close() {
        dialog?.dismiss()
        dialog = null
    }

    private fun render(s: UpdateState?) {
        if (s == null) {
            close()
            return
        }
        val d = dialog ?: MaterialAlertDialogBuilder(activity)
            .setTitle(" ")
            .setMessage(" ")
            .setPositiveButton(" ", null)
            .setNegativeButton(R.string.update_later) { _, _ -> updater.dismiss() }
            .setCancelable(false)
            .create()
            .also { created ->
                created.setOnDismissListener { if (dialog === created) dialog = null }
                dialog = created
                created.show()
                // replaces the default listener, which would close the dialog on every press
                created.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener { updater.proceed(activity) }
            }

        val title = activity.getString(if (s.required) R.string.update_required_title else R.string.update_title)
        d.setTitle(s.versionName?.let { "$title $it" } ?: title)
        d.setMessage(message(s))

        val positive: String? = when (s.phase) {
            UpdatePhase.Available -> if (s.unavailable) null else activity.getString(R.string.update_download) +
                (s.sizeBytes?.let { " · " + megabytes(it) } ?: "")
            UpdatePhase.Ready -> activity.getString(R.string.update_install)
            UpdatePhase.Downloading, UpdatePhase.Installing -> activity.getString(R.string.update_wait)
        }
        d.getButton(AlertDialog.BUTTON_POSITIVE).apply {
            visibility = if (positive != null) View.VISIBLE else View.GONE
            positive?.let { text = it }
            isEnabled = s.phase == UpdatePhase.Available || s.phase == UpdatePhase.Ready
        }
        // a required update can't be put off, unless there is nothing to install yet
        val later = s.phase == UpdatePhase.Available && (!s.required || s.unavailable)
        d.getButton(AlertDialog.BUTTON_NEGATIVE).visibility = if (later) View.VISIBLE else View.GONE
    }

    private fun message(s: UpdateState): String {
        val parts = mutableListOf<String>()
        if (s.required) parts += activity.getString(R.string.update_required_text)
        if (s.unavailable) parts += activity.getString(R.string.update_unavailable)
        if (s.notes.isNotBlank()) parts += s.notes
        when (s.phase) {
            UpdatePhase.Downloading -> parts += s.progress?.let {
                activity.getString(R.string.update_downloading_pct, (it * 100).toInt())
            } ?: activity.getString(R.string.update_downloading)
            UpdatePhase.Ready -> parts += activity.getString(R.string.update_ready)
            UpdatePhase.Installing -> parts += activity.getString(R.string.update_installing)
            UpdatePhase.Available -> {}
        }
        s.error?.let { parts += it }
        return parts.joinToString("\n\n")
    }

    private fun megabytes(bytes: Long) =
        String.format(Locale.US, "%.1f МБ", bytes / 1_048_576.0).replace('.', ',')
}
