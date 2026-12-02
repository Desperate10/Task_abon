package ua.POE.Task_abon.presentation.model

enum class SortMode { STREET, TP, NOT_DONE }

/** One sticker under a customer row: short label + background colour (ARGB). */
data class Mark(val label: String, val color: Int)

/** A customer prepared for the list: grouping keys and display strings are precomputed. */
data class CustomerRow(
    val id: Int,
    val name: String,
    val houseBadge: String,
    val details: String,
    val account: String,
    val marks: List<Mark>,
    val isDone: Boolean,
    val isFailed: Boolean,
    val failReason: String?,
    val isNext: Boolean,
    val street: String,
    val house: String,
)

sealed class CustomerListItem {
    abstract val key: String

    data class Header(
        override val key: String,
        val title: String,
        val right: String,
        val progress: Int?,
        val icon: HeaderIcon,
    ) : CustomerListItem()

    data class Customer(
        override val key: String,
        val row: CustomerRow,
        val isLastInGroup: Boolean,
    ) : CustomerListItem()
}

enum class HeaderIcon { STREET, POLE, WARN }

data class GroupChip(
    val key: String?,
    val title: String,
    val done: Int,
    val total: Int,
    val selected: Boolean,
    val countOnly: Boolean = false,
)

data class CustomerListState(
    val sortMode: SortMode = SortMode.STREET,
    val chips: List<GroupChip> = emptyList(),
    val items: List<CustomerListItem> = emptyList(),
    val order: List<Int> = emptyList(),
    val next: CustomerRow? = null,
    val doneCount: Int = 0,
    val total: Int = 0,
    val loaded: Boolean = false,
)
