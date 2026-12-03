package ua.POE.Task_abon.presentation.adapters

import androidx.recyclerview.widget.RecyclerView
import androidx.viewbinding.ViewBinding
import ua.POE.Task_abon.databinding.RowTaskBinding
import ua.POE.Task_abon.databinding.RowTaskCompactBinding

sealed class TaskListViewHolder(binding: ViewBinding) : RecyclerView.ViewHolder(binding.root) {
    /** The task in work: the big lavender card. */
    class Featured(val binding: RowTaskBinding) : TaskListViewHolder(binding)
    /** Every other task: one line. */
    class Compact(val binding: RowTaskCompactBinding) : TaskListViewHolder(binding)
}
