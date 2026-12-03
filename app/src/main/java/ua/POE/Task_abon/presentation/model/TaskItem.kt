package ua.POE.Task_abon.presentation.model

/** A task on the home screen with how many customers already have a saved result. */
data class TaskItem(
    val task: Task,
    val done: Int,
    /** Only for the task in work (the big card): one tick per customer and where to continue. */
    val route: TaskRoute? = null,
) {
    val total get() = task.userCount
    val percent get() = if (total <= 0) 0 else (done * 100 / total).coerceIn(0, 100)
    val isNew get() = done == 0
    val isReady get() = total > 0 && done >= total
}

data class TaskDoneCount(val taskId: Int, val done: Int)

/**
 * The walk through one task, in the order the customer list is sorted.
 * [ticks]: one per customer, [TICK_TODO], [TICK_DONE] or [TICK_FAILED].
 */
class TaskRoute(
    val ticks: ByteArray,
    /** 1-based position of the next customer in the walk, null when everyone is visited. */
    val nextPosition: Int?,
    val nextId: Int?,
    /** Customer ids in walking order, for the card's "previous / next" arrows. */
    val order: IntArray,
    /** Customers saved for the first time today. */
    val savedToday: Int,
    /** "14:32": the last save today, null when nothing was saved today. */
    val updatedAt: String?,
) {
    override fun equals(other: Any?) = other is TaskRoute && ticks.contentEquals(other.ticks) &&
        nextPosition == other.nextPosition && nextId == other.nextId && order.contentEquals(other.order) &&
        savedToday == other.savedToday && updatedAt == other.updatedAt

    override fun hashCode() = ticks.contentHashCode() * 31 + (nextId ?: 0)

    companion object {
        const val TICK_TODO: Byte = 0
        const val TICK_DONE: Byte = 1
        const val TICK_FAILED: Byte = 2
    }
}
