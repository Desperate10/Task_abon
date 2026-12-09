package ua.POE.Task_abon.presentation.ui.task

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.*
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.permissionx.guolindev.PermissionX
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import ua.POE.Task_abon.BuildConfig
import ua.POE.Task_abon.R
import ua.POE.Task_abon.databinding.FragmentTasksBinding
import ua.POE.Task_abon.presentation.model.Task
import ua.POE.Task_abon.presentation.model.TaskItem
import ua.POE.Task_abon.presentation.adapters.TaskListAdapter
import ua.POE.Task_abon.presentation.ui.task.dialog.ClearTaskDataDialogFragment
import ua.POE.Task_abon.presentation.ui.task.dialog.DeleteTaskDialogFragment
import ua.POE.Task_abon.presentation.ui.task.dialog.TaskClickMenuFragmentDialog
import ua.POE.Task_abon.update.AppUpdater
import ua.POE.Task_abon.utils.autoCleaned
import ua.POE.Task_abon.utils.snackbar

@AndroidEntryPoint
class TasksFragment : Fragment(), TaskListAdapter.OnTaskClickListener {

    @Inject
    lateinit var updater: AppUpdater

    private var binding: FragmentTasksBinding by autoCleaned()
    private val viewModel: TaskViewModel by viewModels()
    private var adapter: TaskListAdapter by autoCleaned { TaskListAdapter(requireContext()) }
    private var taskId: Int = 0
    private var shownTasks: List<TaskItem> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestPermission()
        registerOnBackPressed()
    }

    private fun registerOnBackPressed() {
        requireActivity().onBackPressedDispatcher.addCallback(object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                requireActivity().finishAffinity()
                requireActivity().finish()
            }
        })
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        bindViews()
        observeViewModel()
        setupClickListeners()
        setupClickMenuDialog()
        setupClearDataDialogListener()
        setupDeleteTaskDialogListener()
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        binding = FragmentTasksBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onCreateOptionsMenu(menu: Menu, inflater: MenuInflater) {
        inflater.inflate(R.menu.tasksmenu, menu)
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return when (item.itemId) {
            android.R.id.home -> {
                requireActivity().onBackPressedDispatcher.onBackPressed()
                true
            }
            R.id.add_task -> {
                chooseFile()
                true
            }
            R.id.info -> {
                showInfo()
                true
            }
            else -> super.onOptionsItemSelected(item)
        }
    }

    private fun bindViews() {
        // the activity toolbar is hidden here: pad the screen under the status / navigation bars
        ViewCompat.setOnApplyWindowInsetsListener(binding.rootLayout) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(v.paddingLeft, bars.top, v.paddingRight, bars.bottom)
            insets
        }
        ViewCompat.requestApplyInsets(binding.rootLayout)
        val today = SimpleDateFormat("EEEE, d MMMM", Locale("uk", "UA")).format(Date())
        binding.today.text = today.replaceFirstChar { it.titlecase(Locale("uk", "UA")) }

        val linearLayoutManager = LinearLayoutManager(activity, RecyclerView.VERTICAL, false)
        binding.recyclerview.adapter = adapter
        binding.recyclerview.layoutManager = linearLayoutManager
        adapter.onTaskClickListener = this
    }

    private fun setupClickListeners() {
        binding.choose.setOnClickListener {
            chooseFile()
        }
        binding.addButton.setOnClickListener { chooseFile() }
        binding.infoButton.setOnClickListener { showInfo() }
        binding.navTasks.setOnClickListener { binding.scroll.smoothScrollTo(0, 0) }
        binding.navSearch.setOnClickListener { shownTasks.firstOrNull()?.let { navigateToSearch(it.task) } }
        binding.navUpload.setOnClickListener { chooseTaskToUpload() }
        binding.continueButton.setOnClickListener { shownTasks.firstOrNull()?.let { continueRoute(it) } }
    }

    override fun onResume() {
        super.onResume()
        // the sort order and today's saves may have changed in the list or the card
        viewModel.refresh()
    }

    /** Straight to the next customer of the task in work, in the order its list is sorted. */
    private fun continueRoute(item: TaskItem) {
        val route = item.route ?: return
        val next = route.nextId ?: return
        if (findNavController().currentDestination?.id != R.id.tasksFragment) return
        findNavController().navigate(
            TasksFragmentDirections.actionTasksFragmentToUserInfoFragment(
                item.task.id, item.task.filial, next, item.total
            ).setOrder(route.order)
        )
    }

    private fun navigateToSearch(task: Task) {
        if (findNavController().currentDestination?.id != R.id.tasksFragment) return
        findNavController().navigate(TasksFragmentDirections.actionTasksFragmentToFindUserFragment(task))
    }

    private fun chooseTaskToUpload() {
        val tasks = shownTasks
        when (tasks.size) {
            0 -> return
            1 -> createXmlDocument(tasks[0].task)
            else -> MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.choose_task_to_upload)
                .setItems(tasks.map { getString(R.string.done_of, it.done, it.total).let { p -> it.task.name + " · " + p } }.toTypedArray()) { _, which ->
                    createXmlDocument(tasks[which].task)
                }
                .setNegativeButton(R.string.cancel, null)
                .show()
        }
    }

    private fun observeViewModel() {
        viewLifecycleOwner.lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.tasks.collectLatest { tasks ->
                    binding.taskCount.text = tasks.size.toString()
                    binding.customerCount.text = tasks.sumOf { it.total }.toString()
                    shownTasks = tasks
                    val route = tasks.firstOrNull()?.route
                    binding.updatedAt.visibility = if (route?.updatedAt != null) View.VISIBLE else View.GONE
                    binding.updatedAt.text = route?.updatedAt?.let { getString(R.string.updated_at, it) }
                    binding.bottomBar.visibility = if (tasks.isNotEmpty()) View.VISIBLE else View.GONE
                    val next = route?.nextPosition
                    binding.continueButton.visibility = if (next != null) View.VISIBLE else View.GONE
                    binding.continueButton.contentDescription =
                        next?.let { getString(R.string.continue_route_next, it) } ?: getString(R.string.continue_route)
                    if (tasks.isNotEmpty()) {
                        adapter.submitList(tasks)
                        binding.noTasks.visibility = View.GONE
                        binding.recyclerview.visibility = View.VISIBLE
                    } else {
                        binding.noTasks.visibility = View.VISIBLE
                        binding.recyclerview.visibility = View.GONE
                    }
                }
            }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.createXmlState.collectLatest {
                    binding.rootLayout.snackbar(it)
                }
            }
        }
    }


    @SuppressLint("InlinedApi")
    private fun requestPermission() {
        val perm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            arrayOf(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE,
            Manifest.permission.POST_NOTIFICATIONS)
        }
        PermissionX.init(this)
            .permissions(*perm)
            .onExplainRequestReason { scope, deniedList ->
                scope.showRequestReasonDialog(
                    deniedList,
                    getString(R.string.explain_permission_text),
                    getString(R.string.yes), getString(R.string.cancel)
                )
            }
            .onForwardToSettings { scope, deniedList ->
                scope.showForwardToSettingsDialog(
                    deniedList,
                    getString(R.string.forward_to_settings_text),
                    getString(R.string.yes), getString(R.string.cancel)
                )
            }
            .request { allGranted, _, deniedList ->
                if (!allGranted) {
                    Toast.makeText(
                        requireContext(),
                        "${getString(R.string.denied_permissions_text)} $deniedList",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
    }

    override fun onClick(task: Task) {
        navigateToTaskDetailFragment(task)
    }

    override fun onLongClick(task: Task) {
        TaskClickMenuFragmentDialog.show(parentFragmentManager, task)
    }

    override fun onUpload(task: Task) {
        createXmlDocument(task)
    }

    private fun navigateToTaskDetailFragment(task: Task) {
        if (findNavController().currentDestination?.id == R.id.tasksFragment) {
            findNavController().navigate(
                TasksFragmentDirections.actionTasksFragmentToTaskDetailFragment(
                    task,
                    null
                )
            )
        }
    }

    private fun setupClickMenuDialog() {
        TaskClickMenuFragmentDialog.setupListeners(
            parentFragmentManager,
            viewLifecycleOwner
        ) { taskInfo, which ->
            val task = Gson().fromJson<Task>(taskInfo, object : TypeToken<Task>() {}.type)
            when (which) {
                getString(R.string.upload_task) -> {
                    createXmlDocument(task)
                }
                getString(R.string.clear_field_btn) -> {
                    ClearTaskDataDialogFragment.show(parentFragmentManager, task.id)
                }
                getString(R.string.delete_task) -> {
                    DeleteTaskDialogFragment.show(parentFragmentManager, task.id)
                }
            }
        }
    }

    private fun setupClearDataDialogListener() {
        ClearTaskDataDialogFragment.setupListeners(
            parentFragmentManager,
            viewLifecycleOwner
        ) { taskId ->
            viewModel.clearTaskData(taskId)
        }
    }

    private fun setupDeleteTaskDialogListener() {
        DeleteTaskDialogFragment.setupListeners(
            parentFragmentManager,
            viewLifecycleOwner
        ) { taskId ->
            viewModel.deleteTask(taskId)
        }
    }

    private fun chooseFile() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "text/xml"
        }
        startPickXMLIntent.launch(intent)
    }

    private val startPickXMLIntent: ActivityResultLauncher<Intent> = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        it.data?.data?.also { uri -> viewModel.insert(uri) }
    }

    private fun createXmlDocument(task: Task) {
        taskId = task.id
        val export = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "text/xml"
            putExtra(
                Intent.EXTRA_TITLE, "${task.fileName.split(".")[0].replace("E", "I")}_${
                    task.name.replace(
                        " ", "_"
                    )
                }"
            )
        }
        startCreateXMLIntent.launch(export)
    }

    private val startCreateXMLIntent: ActivityResultLauncher<Intent> = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        val uri = it?.data?.data
        viewModel.createXml(taskId, uri)
    }

    private fun showInfo() {
        val id = updater.installId
        val text = String.format(getString(R.string.app_info_text_template), BuildConfig.VERSION_NAME) +
            (id?.let { "\n" + getString(R.string.install_id_line, it) } ?: "")
        MaterialAlertDialogBuilder(requireContext()).setIcon(android.R.drawable.ic_dialog_alert)
            .setTitle(getString(R.string.app_info)).setMessage(text)
            .setNegativeButton("Oк") { dialog, _ -> dialog.dismiss() }
            .apply { if (id != null) setNeutralButton(R.string.copy_install_id) { _, _ -> copyInstallId(id) } }
            .show()
    }

    /** The ID goes to the administrator, who adds the phone to the first wave of an update (pilots.txt). */
    private fun copyInstallId(id: String) {
        val clipboard = requireContext().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("Task_abon ID", id))
        // Android 13+ shows its own confirmation
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            Toast.makeText(requireContext(), R.string.install_id_copied, Toast.LENGTH_SHORT).show()
        }
    }

}