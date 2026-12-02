package ua.POE.Task_abon.presentation.adapters

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.ListAdapter
import ua.POE.Task_abon.R
import ua.POE.Task_abon.databinding.RowTaskBinding
import ua.POE.Task_abon.presentation.model.Task
import ua.POE.Task_abon.presentation.model.TaskItem

/**
 * RecyclerViewAdapter for the task cards on the home screen (design D1)
 * */
class TaskListAdapter(val context: Context) :
    ListAdapter<TaskItem, TaskListViewHolder>(TaskListDiffUtil) {

    var onTaskClickListener: OnTaskClickListener? = null

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): TaskListViewHolder {
        val itemBinding = RowTaskBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return TaskListViewHolder(itemBinding)
    }

    override fun onBindViewHolder(holder: TaskListViewHolder, position: Int) {
        val item = getItem(position)
        val task = item.task
        with(holder.binding) {
            taskName.text = task.name
            fileName.text = task.fileName
            info.text = context.getString(R.string.task_meta, task.id, task.date, task.isJur ?: "0")
            doneCount.text = item.done.toString()
            totalCount.text = "/" + item.total
            percent.text = context.getString(R.string.done_percent, item.percent)
            progress.progress = item.percent

            when {
                item.isReady -> {
                    statusTag.visibility = View.VISIBLE
                    statusTag.setText(R.string.status_ready)
                    statusTag.setBackgroundResource(R.drawable.d_bg_tag_lime)
                }
                item.isNew -> {
                    statusTag.visibility = View.VISIBLE
                    statusTag.setText(R.string.status_new)
                    statusTag.setBackgroundResource(R.drawable.d_bg_tag_lavender)
                }
                else -> statusTag.visibility = View.GONE
            }
            uploadButton.visibility = if (item.isReady) View.VISIBLE else View.GONE

            root.setOnClickListener { onTaskClickListener?.onClick(task) }
            root.setOnLongClickListener {
                onTaskClickListener?.onLongClick(task)
                true
            }
            moreButton.setOnClickListener { onTaskClickListener?.onLongClick(task) }
            uploadButton.setOnClickListener { onTaskClickListener?.onUpload(task) }
        }
    }

    interface OnTaskClickListener {
        fun onClick(task: Task)
        fun onLongClick(task: Task)
        fun onUpload(task: Task)
    }
}
