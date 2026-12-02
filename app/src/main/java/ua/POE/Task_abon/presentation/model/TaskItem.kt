package ua.POE.Task_abon.presentation.model

/** A task on the home screen with how many customers already have a saved result. */
data class TaskItem(val task: Task, val done: Int) {
    val total get() = task.userCount
    val percent get() = if (total <= 0) 0 else (done * 100 / total).coerceIn(0, 100)
    val isNew get() = done == 0
    val isReady get() = total > 0 && done >= total
}

data class TaskDoneCount(val taskId: Int, val done: Int)
