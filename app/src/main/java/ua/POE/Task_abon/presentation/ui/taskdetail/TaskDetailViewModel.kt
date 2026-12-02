package ua.POE.Task_abon.presentation.ui.taskdetail

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import ua.POE.Task_abon.data.dao.CatalogDao
import ua.POE.Task_abon.data.dao.DirectoryDao
import ua.POE.Task_abon.data.dao.ResultDao
import ua.POE.Task_abon.data.dao.TaskDataDaoImpl
import ua.POE.Task_abon.data.entities.ResultEntity
import ua.POE.Task_abon.presentation.model.CustomerListItem
import ua.POE.Task_abon.presentation.model.CustomerListState
import ua.POE.Task_abon.presentation.model.CustomerMainData
import ua.POE.Task_abon.presentation.model.CustomerRow
import ua.POE.Task_abon.presentation.model.GroupChip
import ua.POE.Task_abon.presentation.model.HeaderIcon
import ua.POE.Task_abon.presentation.model.MARKS_SEARCH_KEY
import ua.POE.Task_abon.presentation.model.SearchMap
import ua.POE.Task_abon.presentation.model.SortMode
import ua.POE.Task_abon.presentation.model.Task
import ua.POE.Task_abon.utils.CustomerSorting
import ua.POE.Task_abon.utils.getIcons
import javax.inject.Inject

@HiltViewModel
class TaskDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    @ApplicationContext context: Context,
    private val directoryDao: DirectoryDao,
    private val taskCustomerData: TaskDataDaoImpl,
    private val resultDao: ResultDao,
    private val catalogDao: CatalogDao,
) : ViewModel() {

    private val task = savedStateHandle.get<Task>("task")
    private val taskId = task?.id ?: throw NullPointerException("taskId in null")
    private val searchParams = savedStateHandle.get<SearchMap>("searchList")

    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val icons = context.getIcons()

    private val data = MutableStateFlow<LoadedData?>(null)
    private val _sortMode = MutableStateFlow(readSortMode())
    val sortMode: StateFlow<SortMode> = _sortMode.asStateFlow()
    private val selectedChip = MutableStateFlow<Map<SortMode, String?>>(emptyMap())
    private val query = MutableStateFlow("")

    val state: StateFlow<CustomerListState> =
        combine(data, _sortMode, selectedChip, query) { d, mode, chips, q ->
            if (d == null) CustomerListState(sortMode = mode)
            else buildState(d, mode, chips[mode], q)
        }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), CustomerListState())

    private data class LoadedData(
        val customers: List<CustomerMainData>,
        val results: Map<Int, ResultEntity>,
        val reasons: Map<String, String>,
        val multiCity: Boolean,
    )

    /** Reloads customers and saved results (called every time the list is shown). */
    fun refresh() {
        viewModelScope.launch(Dispatchers.IO) {
            val keys = ArrayList<String>()
            val values = ArrayList<String>()
            var marks: Set<String> = emptySet()
            searchParams?.let {
                for ((key, value) in it.map) {
                    if (key == MARKS_SEARCH_KEY) {
                        marks = value.split(",").map { m -> m.trim() }.filter { m -> m.isNotEmpty() }.toSet()
                        continue
                    }
                    keys.add(directoryDao.getSearchFieldName(taskId, key))
                    values.add(value)
                }
            }
            val customers = taskCustomerData.getCustomers(taskId, keys, values, ALL)
                .let { list -> if (marks.isEmpty()) list else list.filter { c -> CustomerSorting.markCodes(c).any { it in marks } } }
            val results = resultDao.getResult(taskId).associateBy { it.index ?: -1 }
            val reasons = catalogDao.getSourceList(REASON_CATALOG).associate { it.code.orEmpty() to it.text.orEmpty() }
            val multiCity = customers.map { CustomerSorting.city(it) }.filter { it.isNotEmpty() }.distinct().size > 1
            data.value = LoadedData(customers, results, reasons, multiCity)
        }
    }

    fun setSortMode(mode: SortMode) {
        _sortMode.value = mode
        prefs.edit().putString(sortKey(), mode.name).apply()
    }

    fun selectChip(key: String?) {
        selectedChip.value = selectedChip.value + (_sortMode.value to key)
    }

    fun setQuery(text: String) {
        query.value = text.trim()
    }

    fun resetFilter() {
        searchParams?.map?.clear()
        query.value = ""
        selectedChip.value = emptyMap()
        refresh()
    }

    private fun sortKey() = "sort_mode_${taskId}"

    private fun readSortMode(): SortMode =
        prefs.getString(sortKey(), null)
            ?.let { runCatching { SortMode.valueOf(it) }.getOrNull() }
            ?: SortMode.STREET

    // ---------------------------------------------------------------- building the list

    private class Prepared(
        val c: CustomerMainData,
        val street: String,
        val streetName: String,
        val city: String,
        val house: String,
        val apartment: String,
        val tp: String,
        val line: String,
        val pole: String,
        val isDone: Boolean,
        val isFailed: Boolean,
        val failReason: String?,
    ) {
        val streetSort = streetName.replace(Regex("\\(.*?\\)"), "").trim()
        val processed get() = isDone || isFailed
    }

    private fun prepare(d: LoadedData): List<Prepared> = d.customers.map { c ->
        val result = d.results[c.id]
        val failed = result?.notDone == "1"
        val reason = if (failed) {
            val text = d.reasons[result?.dataSource.orEmpty()] ?: ""
            val time = result?.doneDate.orEmpty().substringAfter(" ", "").take(5)
            listOf(text, time).filter { it.isNotBlank() }.joinToString(" · ")
        } else null
        Prepared(
            c = c,
            street = CustomerSorting.streetLabel(c),
            streetName = CustomerSorting.streetName(c),
            city = CustomerSorting.city(c),
            house = CustomerSorting.house(c),
            apartment = CustomerSorting.apartment(c),
            tp = CustomerSorting.tp(c),
            line = CustomerSorting.line(c),
            pole = CustomerSorting.pole(c),
            isDone = !failed && (c.done == DONE || result != null),
            isFailed = failed,
            failReason = reason,
        )
    }

    private val nat = CustomerSorting.natural
    private val byAddress: Comparator<Prepared> = Comparator { a, b ->
        var r = nat.compare(a.city, b.city)
        if (r == 0) r = (if (a.streetSort.isEmpty()) 1 else 0) - (if (b.streetSort.isEmpty()) 1 else 0)
        if (r == 0) r = nat.compare(a.streetSort, b.streetSort)
        if (r == 0) r = nat.compare(a.house, b.house)
        if (r == 0) r = nat.compare(a.apartment, b.apartment)
        if (r == 0) r = a.c.id - b.c.id
        r
    }
    private val byNetwork: Comparator<Prepared> = Comparator { a, b ->
        var r = (if (a.tp.isEmpty()) 1 else 0) - (if (b.tp.isEmpty()) 1 else 0)
        if (r == 0) r = nat.compare(a.tp, b.tp)
        if (r == 0) r = nat.compare(a.line, b.line)
        if (r == 0) r = nat.compare(a.pole, b.pole)
        if (r == 0) r = byAddress.compare(a, b)
        r
    }

    // "Човновий (Лодочний)" and "Човновий" are the same street: group by the name without brackets
    private fun streetKey(p: Prepared, multiCity: Boolean): String {
        val name = p.streetSort.lowercase()
        return (if (multiCity) p.city.lowercase() + "|" else "") + name
    }

    private fun streetGroupTitle(p: Prepared, multiCity: Boolean): String {
        val s = p.street.ifEmpty { NO_STREET }
        return if (multiCity && p.city.isNotEmpty()) "${p.city} · $s" else s
    }

    /** Groups by street key; the title is the longest spelling seen ("пров. Човновий (Лодочний)"). */
    private fun groupByStreet(list: List<Prepared>, multiCity: Boolean): List<Pair<String, List<Prepared>>> =
        list.groupBy { streetKey(it, multiCity) }.map { (_, members) ->
            members.map { streetGroupTitle(it, multiCity) }.maxByOrNull { it.length }!! to members
        }

    private fun poleTitle(p: Prepared, withTp: Boolean): String {
        val pole = if (p.pole.isEmpty()) NO_POLE else "опора ${p.pole}"
        return listOf(if (withTp) p.tp else "", p.line, pole).filter { it.isNotEmpty() }.joinToString(" · ")
    }

    private fun matches(p: Prepared, q: String): Boolean {
        if (q.isEmpty()) return true
        val c = p.c
        return listOf(c.family, c.address, c.numbpers, c.counterNumb, p.street, p.house)
            .any { it?.contains(q, ignoreCase = true) == true }
    }

    private fun buildState(d: LoadedData, mode: SortMode, chipKey: String?, q: String): CustomerListState {
        val all = prepare(d)
        val total = all.size
        val doneCount = all.count { it.processed }

        val chips: List<GroupChip>
        val visible: List<Prepared>
        // groups: title, icon, members
        val groups = ArrayList<Triple<String, HeaderIcon, List<Prepared>>>()

        when (mode) {
            SortMode.STREET -> {
                val sorted = all.sortedWith(byAddress)
                val byStreet = groupByStreet(sorted, d.multiCity)
                chips = listOf(GroupChip(null, ALL_STREETS, doneCount, total, chipKey == null)) +
                    byStreet.map { (title, list) ->
                        val key = streetKey(list.first(), d.multiCity)
                        GroupChip(key, chipTitle(title), list.count { it.processed }, list.size, chipKey == key)
                    }
                visible = sorted.filter { (chipKey == null || streetKey(it, d.multiCity) == chipKey) && matches(it, q) }
                groupByStreet(visible, d.multiCity).forEach { (title, list) ->
                    groups.add(Triple(title, HeaderIcon.STREET, list))
                }
            }
            SortMode.TP -> {
                val sorted = all.sortedWith(byNetwork)
                val byTp = sorted.groupBy { it.tp.ifEmpty { NO_TP } }
                chips = listOf(GroupChip(null, ALL_TP, doneCount, total, chipKey == null)) +
                    byTp.map { (tp, list) ->
                        GroupChip(tp, tp, list.count { it.processed }, list.size, chipKey == tp)
                    }
                visible = sorted.filter { (chipKey == null || it.tp.ifEmpty { NO_TP } == chipKey) && matches(it, q) }
                visible.groupBy { poleTitle(it, withTp = chipKey == null) }.forEach { (title, list) ->
                    groups.add(Triple(title, HeaderIcon.POLE, list))
                }
            }
            SortMode.NOT_DONE -> {
                val sorted = all.sortedWith(byAddress)
                val failed = sorted.filter { it.isFailed }
                val notVisited = sorted.filter { !it.processed }
                val key = chipKey
                chips = listOf(
                    GroupChip(null, ALL_SHORT, 0, failed.size + notVisited.size, key == null, countOnly = true),
                    GroupChip(CHIP_FAILED, FAILED_SHORT, 0, failed.size, key == CHIP_FAILED, countOnly = true),
                    GroupChip(CHIP_NOT_VISITED, NOT_VISITED, 0, notVisited.size, key == CHIP_NOT_VISITED, countOnly = true),
                )
                val f = if (key == null || key == CHIP_FAILED) failed.filter { matches(it, q) } else emptyList()
                val n = if (key == null || key == CHIP_NOT_VISITED) notVisited.filter { matches(it, q) } else emptyList()
                visible = f + n
                if (f.isNotEmpty()) groups.add(Triple(FAILED_GROUP, HeaderIcon.WARN, f))
                groupByStreet(n, d.multiCity).forEach { (title, list) ->
                    groups.add(Triple(title, HeaderIcon.STREET, list))
                }
            }
        }

        // the next customer: first one in list order that nobody has visited yet
        val nextId = (visible.firstOrNull { !it.processed } ?: visible.firstOrNull { it.isFailed })?.c?.id

        val items = ArrayList<CustomerListItem>()
        var nextRow: CustomerRow? = null
        groups.forEach { (title, icon, list) ->
            val right = when {
                icon == HeaderIcon.WARN -> list.size.toString()
                mode == SortMode.NOT_DONE -> "ще ${list.size}"
                else -> "${list.count { it.processed }} з ${list.size}"
            }
            val progress = if (mode == SortMode.NOT_DONE) null
            else if (list.isEmpty()) 0 else list.count { it.processed } * 100 / list.size
            items.add(CustomerListItem.Header("h:${mode}:$title", title, right, progress, icon))
            list.forEachIndexed { i, p ->
                val row = toRow(p, mode, p.c.id == nextId)
                if (row.isNext) nextRow = row
                items.add(CustomerListItem.Customer("c:${p.c.id}", row, i == list.lastIndex))
            }
        }

        return CustomerListState(
            sortMode = mode,
            chips = chips,
            items = items,
            order = visible.map { it.c.id },
            next = nextRow,
            doneCount = doneCount,
            total = total,
            loaded = true,
        )
    }

    private fun chipTitle(streetTitle: String): String =
        streetTitle.substringAfter(" · ").let { s ->
            // "вул. Полтавська" -> "Полтавська" to keep chips short
            val dot = s.indexOf(". ")
            if (dot in 1..7) s.substring(dot + 2) else s
        }

    private fun toRow(p: Prepared, mode: SortMode, isNext: Boolean): CustomerRow {
        val c = p.c
        val housePart = buildString {
            if (p.house.isNotEmpty()) append("буд. ").append(p.house)
            if (p.apartment.isNotEmpty()) append(", кв. ").append(p.apartment)
        }
        val counter = c.counterNumb?.trim().orEmpty().let { if (it.isEmpty()) "" else "ліч. $it" }
        val pole = if (p.pole.isEmpty()) "" else "оп. ${p.pole}"
        val details = when (mode) {
            SortMode.TP -> listOf(listOf(p.street, housePart.removePrefix("буд. ")).filter { it.isNotEmpty() }.joinToString(", "), counter)
            SortMode.NOT_DONE -> listOf(listOf(p.street, housePart.removePrefix("буд. ")).filter { it.isNotEmpty() }.joinToString(", "), counter)
            SortMode.STREET -> listOf(housePart, counter, pole)
        }.filter { it.isNotEmpty() }.joinToString(" · ")
        return CustomerRow(
            id = c.id,
            name = c.family?.trim().orEmpty(),
            houseBadge = p.house.ifEmpty { NO_HOUSE },
            details = details,
            account = c.numbpers?.trim().orEmpty().let { if (it.isEmpty()) "" else "о/р $it" },
            marks = CustomerSorting.marks(icons, c.iconsAccount, c.iconsCounter),
            isDone = p.isDone,
            isFailed = p.isFailed,
            failReason = p.failReason,
            isNext = isNext,
            street = p.street,
            house = p.house,
        )
    }

    companion object {
        private const val PREFS = "customer_list"
        private const val DONE = "Виконано"
        const val NOT_FINISHED = "Не виконано"
        const val ALL = "Всі"
        private const val REASON_CATALOG = "3"
        private const val CHIP_FAILED = "failed"
        private const val CHIP_NOT_VISITED = "not_visited"
        private const val ALL_STREETS = "Усі вулиці"
        private const val ALL_TP = "Усі ТП"
        private const val ALL_SHORT = "Усі"
        private const val FAILED_SHORT = "Не вдалося"
        private const val NOT_VISITED = "Не відвідані"
        private const val FAILED_GROUP = "Не вдалося — повернутися"
        private const val NO_STREET = "Без вулиці"
        private const val NO_TP = "Без ТП"
        private const val NO_POLE = "без опори"
        private const val NO_HOUSE = "б/н"
    }
}
