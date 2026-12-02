package ua.POE.Task_abon.presentation.adapters

import androidx.recyclerview.widget.DiffUtil
import ua.POE.Task_abon.presentation.model.TaskItem

object TaskListDiffUtil : DiffUtil.ItemCallback<TaskItem>() {
    override fun areItemsTheSame(oldItem: TaskItem, newItem: TaskItem) = oldItem.task.id == newItem.task.id
    override fun areContentsTheSame(oldItem: TaskItem, newItem: TaskItem) = oldItem == newItem
}
