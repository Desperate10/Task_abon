package ua.POE.Task_abon.presentation.ui.taskdetail

import com.google.android.material.dialog.MaterialAlertDialogBuilder
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.*
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import androidx.navigation.fragment.navArgs
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import ua.POE.Task_abon.R
import ua.POE.Task_abon.databinding.FragmentTaskDetailBinding
import ua.POE.Task_abon.databinding.ItemGroupChipBinding
import ua.POE.Task_abon.presentation.adapters.CustomerListAdapter
import ua.POE.Task_abon.presentation.model.CustomerListState
import ua.POE.Task_abon.presentation.model.CustomerRow
import ua.POE.Task_abon.presentation.model.GroupChip
import ua.POE.Task_abon.presentation.model.SortMode
import ua.POE.Task_abon.presentation.ui.taskdetail.dialog.IconsHelpDialogFragment
import ua.POE.Task_abon.utils.CustomerSorting
import ua.POE.Task_abon.utils.autoCleaned
import ua.POE.Task_abon.utils.hideKeyboard


@AndroidEntryPoint
class TaskDetailFragment : Fragment(), CustomerListAdapter.OnCustomerClickListener {

    private val args by navArgs<TaskDetailFragmentArgs>()

    private var binding: FragmentTaskDetailBinding by autoCleaned()
    private val viewModel by viewModels<TaskDetailViewModel>()
    private var adapter: CustomerListAdapter by autoCleaned()

    private var state = CustomerListState()
    private var lastMode: SortMode? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setHasOptionsMenu(true)
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        binding = FragmentTaskDetailBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        hideKeyboard()
        (activity as? AppCompatActivity)?.supportActionBar?.title = args.task.name
        createCustomerListAdapter()
        addClickListeners()
        observeViewModel()
    }

    override fun onStart() {
        super.onStart()
        viewModel.refresh()
    }

    override fun onDestroyView() {
        (activity as? AppCompatActivity)?.supportActionBar?.subtitle = null
        super.onDestroyView()
    }

    private fun createCustomerListAdapter() {
        binding.recyclerview.layoutManager = LinearLayoutManager(activity, RecyclerView.VERTICAL, false)
        adapter = CustomerListAdapter(requireContext())
        adapter.onCustomerClickListener = this
        binding.recyclerview.adapter = adapter
    }

    private fun addClickListeners() {
        binding.sortStreet.setOnClickListener { viewModel.setSortMode(SortMode.STREET) }
        binding.sortTp.setOnClickListener { viewModel.setSortMode(SortMode.TP) }
        binding.sortNotDone.setOnClickListener { viewModel.setSortMode(SortMode.NOT_DONE) }
        binding.filterButton.setOnClickListener { navigateToFindUserFragment() }
        binding.nextButton.setOnClickListener { state.next?.let { navigateToUserInfoFragment(it) } }
        binding.search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                viewModel.setQuery(s?.toString().orEmpty())
            }
        })
    }

    private fun observeViewModel() {
        viewLifecycleOwner.lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.state.collect { render(it) }
            }
        }
    }

    private fun render(newState: CustomerListState) {
        state = newState
        renderSortSwitch(newState.sortMode)
        renderChips(newState.chips)

        val modeChanged = lastMode != null && lastMode != newState.sortMode
        lastMode = newState.sortMode
        adapter.submitList(newState.items) {
            if (modeChanged) binding.recyclerview.scrollToPosition(0)
        }

        binding.empty.visibility =
            if (newState.loaded && newState.items.isEmpty()) View.VISIBLE else View.GONE

        (activity as? AppCompatActivity)?.supportActionBar?.subtitle =
            if (newState.loaded) getString(R.string.task_progress, newState.doneCount, newState.total) else null

        val next = newState.next
        if (next == null) {
            binding.nextButton.visibility = View.GONE
        } else {
            binding.nextButton.visibility = View.VISIBLE
            binding.nextTitle.text = if (next.house.isNotEmpty())
                getString(R.string.next_house, next.house) else getString(R.string.next_customer)
            binding.nextSubtitle.text = listOf(CustomerSorting.shortName(next.name), next.street)
                .filter { it.isNotBlank() }.joinToString(" · ")
        }
    }

    private fun renderSortSwitch(mode: SortMode) {
        listOf(
            binding.sortStreet to SortMode.STREET,
            binding.sortTp to SortMode.TP,
            binding.sortNotDone to SortMode.NOT_DONE
        ).forEach { (view, m) -> styleSegment(view, m == mode) }
    }

    private fun styleSegment(view: TextView, selected: Boolean) {
        view.isSelected = selected
        if (selected) {
            view.setBackgroundResource(R.drawable.d_bg_pill_ink)
            view.setTextColor(ContextCompat.getColor(requireContext(), R.color.d_surface))
            view.setTypeface(null, android.graphics.Typeface.BOLD)
        } else {
            view.background = null
            view.setTextColor(ContextCompat.getColor(requireContext(), R.color.d_ink))
            view.setTypeface(null, android.graphics.Typeface.NORMAL)
        }
    }

    private fun renderChips(chips: List<GroupChip>) {
        val container = binding.groupChips
        container.removeAllViews()
        val inflater = layoutInflater
        chips.forEach { chip ->
            val b = ItemGroupChipBinding.inflate(inflater, container, false)
            b.chipTitle.text = chip.title
            val ctx = requireContext()
            if (chip.countOnly) {
                b.chipCount.text = chip.total.toString()
                b.chipProgress.visibility = View.GONE
            } else {
                b.chipCount.text = getString(R.string.chip_progress, chip.done, chip.total)
                b.chipProgress.progress = if (chip.total == 0) 0 else chip.done * 100 / chip.total
            }
            if (chip.selected) {
                b.root.setBackgroundResource(R.drawable.d_bg_chip_selected)
                b.chipTitle.setTextColor(ContextCompat.getColor(ctx, R.color.d_surface))
                b.chipCount.setTextColor(ContextCompat.getColor(ctx, R.color.d_muted_on_ink))
            }
            b.root.contentDescription = "${chip.title}, ${b.chipCount.text}"
            b.root.setOnClickListener { viewModel.selectChip(chip.key) }
            container.addView(b.root)
        }
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            android.R.id.home -> findNavController().popBackStack()
            R.id.reset_filter -> {
                binding.search.setText("")
                viewModel.resetFilter()
            }
            R.id.marks -> IconsHelpDialogFragment.show(parentFragmentManager)
            R.id.task_info -> showTaskInfo()
        }
        return super.onOptionsItemSelected(item)
    }

    private fun showTaskInfo() {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(args.task.name)
            .setMessage(
                args.task.fileName + "\n\n" + String.format(
                    getString(R.string.info_template),
                    args.task.id,
                    args.task.userCount,
                    args.task.date,
                    args.task.isJur
                )
            )
            .setPositiveButton(R.string.ok) { d, _ -> d.dismiss() }
            .show()
    }

    override fun onCreateOptionsMenu(menu: Menu, inflater: MenuInflater) {
        inflater.inflate(R.menu.task_detail_menu, menu)
    }

    override fun onCustomerClick(customer: CustomerRow) {
        navigateToUserInfoFragment(customer)
    }

    private fun navigateToFindUserFragment() {
        if (findNavController().currentDestination?.id == R.id.taskDetailFragment) {
            findNavController().navigate(
                TaskDetailFragmentDirections.actionTaskDetailFragmentToFindUserFragment(args.task)
                    .setSearchList(args.searchList)
            )
        }
    }

    private fun navigateToUserInfoFragment(customer: CustomerRow) {
        if (findNavController().currentDestination?.id == R.id.taskDetailFragment) {
            hideKeyboard()
            findNavController().navigate(
                TaskDetailFragmentDirections.actionTaskDetailFragmentToUserInfoFragment(
                    args.task.id,
                    args.task.filial,
                    customer.id,
                    state.total
                ).setOrder(state.order.toIntArray())
            )
        }
    }
}
