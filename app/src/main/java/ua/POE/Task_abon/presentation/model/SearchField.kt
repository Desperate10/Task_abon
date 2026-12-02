package ua.POE.Task_abon.presentation.model

/** A searchable column of the task table: its SQL name and the label from the task file. */
data class SearchField(val fieldName: String, val label: String)

/** A mark (icons.txt) with how many customers of the task carry it. */
data class MarkCount(val code: String, val label: String, val color: Int, val count: Int)

/** Key in SearchMap that carries the selected mark codes ("8,14") instead of a column filter. */
const val MARKS_SEARCH_KEY = "__marks__"
