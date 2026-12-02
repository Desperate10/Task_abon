package ua.POE.Task_abon.presentation.ui.userfilter

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import ua.POE.Task_abon.data.dao.DirectoryDao
import ua.POE.Task_abon.data.dao.TaskDataDaoImpl
import ua.POE.Task_abon.presentation.model.CustomerMainData
import ua.POE.Task_abon.presentation.model.MARKS_SEARCH_KEY
import ua.POE.Task_abon.presentation.model.MarkCount
import ua.POE.Task_abon.presentation.model.SearchField
import ua.POE.Task_abon.presentation.model.SearchMap
import ua.POE.Task_abon.presentation.model.Task
import ua.POE.Task_abon.utils.CustomerSorting
import ua.POE.Task_abon.utils.getIcons
import javax.inject.Inject

/**
 * Search screen (design D5): conditions "field contains value", mark quick-filters,
 * values that exist in this task, and a live count of matching customers.
 */
@HiltViewModel
class FindUserViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    @ApplicationContext context: Context,
    private val directoryDao: DirectoryDao,
    private val dynamicTaskData: TaskDataDaoImpl
) : ViewModel() {

    private val task = savedStateHandle.get<Task>("task") ?: throw RuntimeException("task is null")
    private val taskId = task.id
    private val icons = context.getIcons()

    data class UiState(
        val fields: List<SearchField> = emptyList(),
        val selectedField: SearchField? = null,
        val conditions: Map<String, String> = emptyMap(),
        val marks: List<MarkCount> = emptyList(),
        val selectedMarks: Set<String> = emptySet(),
        val values: List<String> = emptyList(),
        val matchCount: Int? = null,
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var allCustomers: List<CustomerMainData> = emptyList()
    private var fieldValues: List<String> = emptyList()
    private var query = ""
    private var countJob: Job? = null

    init {
        val initial = savedStateHandle.get<SearchMap>("searchList")?.map.orEmpty()
        val marks = initial[MARKS_SEARCH_KEY].orEmpty().split(",").map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        val conditions = LinkedHashMap(initial.filterKeys { it != MARKS_SEARCH_KEY })
        _state.value = UiState(conditions = conditions, selectedMarks = marks)

        viewModelScope.launch(Dispatchers.IO) {
            val fields = directoryDao.getSearchFieldList(taskId)
            allCustomers = dynamicTaskData.getCustomers(taskId, emptyList(), ArrayList(), "Всі")
            val counts = HashMap<String, Int>()
            allCustomers.forEach { c -> CustomerSorting.markCodes(c).forEach { counts[it] = (counts[it] ?: 0) + 1 } }
            val markCounts = counts.mapNotNull { (code, n) ->
                CustomerSorting.mark(icons, code)?.let { MarkCount(code, it.label, it.color, n) }
            }.sortedByDescending { it.count }
            val first = PREFERRED.firstNotNullOfOrNull { name -> fields.firstOrNull { it.fieldName.equals(name, true) } }
                ?: fields.firstOrNull()
            _state.value = _state.value.copy(fields = fields, marks = markCounts)
            first?.let { selectField(it) }
            recount()
        }
    }

    /** Short labels for the common fields; anything else shows its label from the task file. */
    fun shortLabel(field: SearchField): String =
        SHORT_LABELS[field.fieldName.lowercase()] ?: field.label

    fun quickFields(): List<SearchField> {
        val fields = _state.value.fields
        return PREFERRED.mapNotNull { name -> fields.firstOrNull { it.fieldName.equals(name, true) } }
            .ifEmpty { fields.take(8) }
    }

    fun selectField(field: SearchField) {
        _state.value = _state.value.copy(selectedField = field, values = emptyList())
        viewModelScope.launch(Dispatchers.IO) {
            fieldValues = runCatching { dynamicTaskData.getSearchFieldValue("TD${taskId}", field.fieldName) }
                .getOrDefault(arrayListOf())
                .filterNotNull()
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinct()
                .sortedWith(CustomerSorting.natural)
            applyQuery()
        }
    }

    fun setQuery(text: String) {
        query = text.trim()
        applyQuery()
    }

    private fun applyQuery() {
        val q = query
        val list = if (q.isEmpty()) fieldValues else fieldValues.filter { it.contains(q, ignoreCase = true) }
        _state.value = _state.value.copy(values = list.take(MAX_VALUES))
    }

    /** Adds "selected field contains value"; returns false when there is nothing to add. */
    fun addCondition(value: String): Boolean {
        val field = _state.value.selectedField ?: return false
        val v = value.trim()
        if (v.isEmpty()) return false
        _state.value = _state.value.copy(conditions = LinkedHashMap(_state.value.conditions).apply { put(field.label, v) })
        recount()
        return true
    }

    fun removeCondition(label: String) {
        _state.value = _state.value.copy(conditions = LinkedHashMap(_state.value.conditions).apply { remove(label) })
        recount()
    }

    fun toggleMark(code: String) {
        val s = _state.value.selectedMarks
        _state.value = _state.value.copy(selectedMarks = if (code in s) s - code else s + code)
        recount()
    }

    fun resetAll() {
        _state.value = _state.value.copy(conditions = emptyMap(), selectedMarks = emptySet())
        recount()
    }

    fun buildSearchMap(): SearchMap {
        val map = HashMap(_state.value.conditions)
        val marks = _state.value.selectedMarks
        if (marks.isNotEmpty()) map[MARKS_SEARCH_KEY] = marks.joinToString(",")
        return SearchMap(map)
    }

    fun markLabel(code: String): String = _state.value.marks.firstOrNull { it.code == code }?.label ?: code

    private fun recount() {
        countJob?.cancel()
        countJob = viewModelScope.launch(Dispatchers.IO) {
            val s = _state.value
            val keys = ArrayList<String>()
            val values = ArrayList<String>()
            for ((label, value) in s.conditions) {
                keys.add(directoryDao.getSearchFieldName(taskId, label))
                values.add(value)
            }
            val list = if (keys.isEmpty()) allCustomers
            else dynamicTaskData.getCustomers(taskId, keys, values, "Всі")
            val n = if (s.selectedMarks.isEmpty()) list.size
            else list.count { c -> CustomerSorting.markCodes(c).any { it in s.selectedMarks } }
            _state.value = _state.value.copy(matchCount = n)
        }
    }

    companion object {
        private const val MAX_VALUES = 40
        private val PREFERRED = listOf("Adress", "family", "Numbpers", "Counter_numb", "opora", "tp", "fider", "dolg", "type")
        private val SHORT_LABELS = mapOf(
            "adress" to "Адреса", "family" to "ПІБ", "numbpers" to "О/р", "counter_numb" to "№ ліч.",
            "opora" to "Опора", "tp" to "ТП", "fider" to "Фідер", "dolg" to "Борг", "type" to "Тип ліч.",
        )
    }
}
