package ua.POE.Task_abon.presentation.adapters

import android.content.Context
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.ListAdapter
import ua.POE.Task_abon.R
import ua.POE.Task_abon.databinding.RowTaskBinding
import ua.POE.Task_abon.databinding.RowTaskCompactBinding
import ua.POE.Task_abon.presentation.model.Task
import ua.POE.Task_abon.presentation.model.TaskItem

/**
 * The tasks on the home screen (design D1): the first one, the task in work, as the big card with a
 * tick per customer; the others one line each.
 */
class TaskListAdapter(val context: Context) :
    ListAdapter<TaskItem, TaskListViewHolder>(TaskListDiffUtil) {

    var onTaskClickListener: OnTaskClickListener? = null

    override fun getItemViewType(position: Int) = if (position == 0) FEATURED else COMPACT

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): TaskListViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == FEATURED) TaskListViewHolder.Featured(RowTaskBinding.inflate(inflater, parent, false))
        else TaskListViewHolder.Compact(RowTaskCompactBinding.inflate(inflater, parent, false))
    }

    override fun onBindViewHolder(holder: TaskListViewHolder, position: Int) {
        val item = getItem(position)
        when (holder) {
            is TaskListViewHolder.Featured -> bindFeatured(holder.binding, item)
            is TaskListViewHolder.Compact -> bindCompact(holder.binding, item)
        }
    }

    private fun bindFeatured(b: RowTaskBinding, item: TaskItem) {
        val task = item.task
        b.taskName.text = task.name
        b.fileName.text = task.fileName
        b.info.text = context.getString(R.string.task_meta, task.id, task.date, task.isJur ?: "0")
        // "47" in ink, "/118" in lavender ink, one size
        val done = item.done.toString()
        b.doneCount.text = SpannableString(done + "/" + item.total).apply {
            setSpan(
                ForegroundColorSpan(ContextCompat.getColor(context, R.color.d_lavender_ink)),
                done.length, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }
        b.percent.text = context.getString(R.string.done_percent, item.percent)

        val route = item.route
        b.ticks.setTicks(route?.ticks ?: ByteArray(0), (route?.nextPosition ?: 0) - 1)
        b.nextLabel.text = when {
            route == null -> ""
            route.nextPosition != null -> context.getString(R.string.next_position, route.nextPosition)
            else -> context.getString(R.string.all_visited)
        }
        val today = route?.savedToday ?: 0
        b.todaySticker.visibility = if (today > 0) View.VISIBLE else View.GONE
        b.todaySticker.text = context.getString(R.string.saved_today, today)
        b.uploadButton.visibility = if (item.isReady) View.VISIBLE else View.GONE

        b.card.setOnClickListener { onTaskClickListener?.onClick(task) }
        b.card.setOnLongClickListener {
            onTaskClickListener?.onLongClick(task)
            true
        }
        b.moreButton.setOnClickListener { onTaskClickListener?.onLongClick(task) }
        b.uploadButton.setOnClickListener { onTaskClickListener?.onUpload(task) }
    }

    private fun bindCompact(b: RowTaskCompactBinding, item: TaskItem) {
        val task = item.task
        b.taskName.text = task.name
        b.progressText.text = context.getString(R.string.done_of, item.done, item.total)
        when {
            item.isReady -> {
                b.statusTag.visibility = View.VISIBLE
                b.statusTag.setText(R.string.status_ready)
                b.statusTag.setBackgroundResource(R.drawable.d_bg_sticker_lime)
                b.statusTag.rotation = -3f
                b.stateIcon.setBackgroundResource(R.drawable.d_bg_circle_lime)
                b.stateIcon.setImageResource(R.drawable.d_ic_check)
            }
            item.isNew -> {
                b.statusTag.visibility = View.VISIBLE
                b.statusTag.setText(R.string.status_new)
                b.statusTag.setBackgroundResource(R.drawable.d_bg_sticker_orange)
                b.statusTag.rotation = 3f
                b.stateIcon.setBackgroundResource(R.drawable.d_bg_circle_bg)
                b.stateIcon.setImageResource(R.drawable.d_ic_doc)
            }
            else -> {
                b.statusTag.visibility = View.GONE
                b.stateIcon.setBackgroundResource(R.drawable.d_bg_circle_bg)
                b.stateIcon.setImageResource(R.drawable.d_ic_doc)
            }
        }
        // a finished task offers the upload right on the row; the others their menu
        b.uploadButton.visibility = if (item.isReady) View.VISIBLE else View.GONE
        b.moreButton.visibility = if (item.isReady) View.GONE else View.VISIBLE

        b.root.setOnClickListener { onTaskClickListener?.onClick(task) }
        b.root.setOnLongClickListener {
            onTaskClickListener?.onLongClick(task)
            true
        }
        b.moreButton.setOnClickListener { onTaskClickListener?.onLongClick(task) }
        b.uploadButton.setOnClickListener { onTaskClickListener?.onUpload(task) }
    }

    interface OnTaskClickListener {
        fun onClick(task: Task)
        fun onLongClick(task: Task)
        fun onUpload(task: Task)
    }

    private companion object {
        const val FEATURED = 0
        const val COMPACT = 1
    }
}
