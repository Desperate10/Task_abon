package ua.POE.Task_abon.presentation.ui.task

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.ExistingWorkPolicy
import androidx.work.WorkManager
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ua.POE.Task_abon.data.dao.DirectoryDao
import ua.POE.Task_abon.data.dao.ResultDao
import ua.POE.Task_abon.data.dao.TaskDao
import ua.POE.Task_abon.data.dao.TimingDao
import ua.POE.Task_abon.data.dao.TaskDataDaoImpl
import ua.POE.Task_abon.data.mapper.toTaskInfo
import ua.POE.Task_abon.data.xml.XmlRead
import ua.POE.Task_abon.data.xml.XmlWrite
import ua.POE.Task_abon.network.UploadWorker
import ua.POE.Task_abon.presentation.model.Task
import ua.POE.Task_abon.presentation.model.TaskItem
import ua.POE.Task_abon.presentation.model.TaskRoute
import ua.POE.Task_abon.utils.CustomerRoute
import ua.POE.Task_abon.utils.PhotoCleanup
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import ua.POE.Task_abon.utils.XmlResult
import javax.inject.Inject

@HiltViewModel
class TaskViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dynamicTaskData: TaskDataDaoImpl,
    private val task: TaskDao,
    private val directory: DirectoryDao,
    private val result: ResultDao,
    private val timing: TimingDao,
    private val xmlRead: XmlRead,
    private val xmlWrite: XmlWrite,
    private val workManager: WorkManager,
) : ViewModel() {

    private val _createXmlState = MutableSharedFlow<String>(0)
    val createXmlState : SharedFlow<String> = _createXmlState

    private val prefs = context.getSharedPreferences(CustomerRoute.PREFS, Context.MODE_PRIVATE)

    /** Bumped when the home screen comes back: the sort order and today's saves may have changed. */
    private val refreshTick = MutableStateFlow(0)

    fun refresh() {
        refreshTick.value++
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val tasks: Flow<List<TaskItem>> =
        combine(task.getAll(), result.getDoneCounts(), refreshTick) { entities, counts, _ ->
            val byTask = counts.associate { it.taskId to it.done }
            entities.map { it.toTaskInfo() }
                .map { TaskItem(it, byTask[it.id] ?: 0) }
                // unfinished tasks first, then by id (newest import last)
                .sortedWith(compareBy<TaskItem> { it.isReady }.thenBy { it.task.id })
        }
            // the first task is the one in work: it gets the big card with a tick per customer
            .mapLatest { items ->
                if (items.isEmpty()) items
                else listOf(items[0].copy(route = route(items[0].task.id))) + items.drop(1)
            }
            .flowOn(Dispatchers.IO)
            .shareIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), 1)

    /** The walk through a task in the order its customer list is sorted (see CustomerRoute). */
    private suspend fun route(taskId: Int): TaskRoute {
        val customers = dynamicTaskData.getCustomers(taskId, emptyList(), ArrayList(), ALL)
        val results = result.getResult(taskId).associateBy { it.index ?: -1 }
        val mode = prefs.getString(CustomerRoute.sortKey(taskId), null)
        val comparator = if (mode == SORT_TP) CustomerRoute.byNetwork else CustomerRoute.byAddress
        val sorted = customers.map { it to CustomerRoute.point(it) }
            .sortedWith { a, b -> comparator.compare(a.second, b.second) }
            .map { it.first }
        val ticks = ByteArray(sorted.size) { i ->
            val c = sorted[i]
            val r = results[c.id]
            when {
                r?.notDone == "1" -> TaskRoute.TICK_FAILED
                c.done == DONE || r != null -> TaskRoute.TICK_DONE
                else -> TaskRoute.TICK_TODO
            }
        }
        // the same "next" as the customer list: the first one nobody has visited, else a failed one
        val next = ticks.indexOfFirst { it == TaskRoute.TICK_TODO }
            .takeIf { it >= 0 } ?: ticks.indexOfFirst { it == TaskRoute.TICK_FAILED }.takeIf { it >= 0 }
        val order = if (mode == SORT_NOT_DONE) {
            // that list shows only the failed ones, then the ones not visited yet
            sorted.indices.filter { ticks[it] == TaskRoute.TICK_FAILED }.map { sorted[it].id } +
                sorted.indices.filter { ticks[it] == TaskRoute.TICK_TODO }.map { sorted[it].id }
        } else sorted.map { it.id }
        val nextPosition = next?.let { n -> if (mode == SORT_NOT_DONE) order.indexOf(sorted[n].id) + 1 else n + 1 }

        // timings keep "dd.MM.yyyy HH:mm:ss" of the first save and of the last edit
        val today = SimpleDateFormat("dd.MM.yyyy", Locale.getDefault()).format(Date())
        val timings = timing.getTiming(taskId)
        val savedToday = timings.count { it.endTaskTime.orEmpty().startsWith(today) }
        val updatedAt = timings.flatMap { listOf(it.endTaskTime.orEmpty(), it.lastEditDate) }
            .filter { it.startsWith(today) && it.length >= 16 }
            .maxOrNull()?.substring(11, 16)
        return TaskRoute(
            ticks = ticks,
            nextPosition = nextPosition,
            nextId = next?.let { sorted[it].id },
            order = order.toIntArray(),
            savedToday = savedToday,
            updatedAt = updatedAt,
        )
    }

    fun insert(uri: Uri) = viewModelScope.launch {

        withContext(Dispatchers.IO) {
            when(val result = xmlRead(uri)) {
                is XmlResult.Success -> {
                    _createXmlState.emit(result.message)
                }
                is XmlResult.Fail -> {
                    _createXmlState.emit(result.error)
                }
            }
        }
    }

    fun clearTaskData(taskId: Int) = viewModelScope.launch {
        dynamicTaskData.setUnDone(taskId)
        removePhotos(taskId)
        result.delete(taskId)
        timing.delete(taskId)
    }

    fun deleteTask(taskId: Int) = viewModelScope.launch {
        task.delete(taskId)
        dynamicTaskData.deleteTable(taskId)
        directory.delete(taskId)
        removePhotos(taskId)
        result.delete(taskId)
        timing.delete(taskId)
    }

    /** Deletes the task's photo files, or marks them to be deleted after their upload. */
    private suspend fun removePhotos(taskId: Int) = withContext(Dispatchers.IO) {
        PhotoCleanup.onTaskRemoved(context, workManager, result.getAllPhotos(taskId))
    }

    fun createXml(taskId: Int, uri: Uri?) {
        uri?.let {
            viewModelScope.launch {
                when (val result = xmlWrite(taskId, uri)) {
                    is XmlResult.Success -> {
                        _createXmlState.emit(result.message)
                        uploadImagesRequestBuilder(taskId)
                    }
                    is XmlResult.Fail -> {
                        _createXmlState.emit(result.error)
                    }
                }
            }
        }
    }

    private fun uploadImagesRequestBuilder(taskId: Int) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val photoUris = result.getAllPhotos(taskId)
                workManager.enqueueUniqueWork(
                    UploadWorker.WORK_NAME,
                    ExistingWorkPolicy.APPEND_OR_REPLACE,
                    UploadWorker.makeRequest(photoUris.toTypedArray())
                )
            }
        }
    }

    private companion object {
        const val ALL = "Всі"
        const val DONE = "Виконано"
        // SortMode names, as the customer list stores them
        const val SORT_TP = "TP"
        const val SORT_NOT_DONE = "NOT_DONE"
    }
}
