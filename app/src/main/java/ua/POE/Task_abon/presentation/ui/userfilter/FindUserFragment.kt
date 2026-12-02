package ua.POE.Task_abon.presentation.ui.userfilter

import com.google.android.material.dialog.MaterialAlertDialogBuilder
import android.content.res.ColorStateList
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.util.TypedValue
import android.view.*
import android.view.inputmethod.EditorInfo
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import androidx.navigation.fragment.navArgs
import com.google.android.material.chip.Chip
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import ua.POE.Task_abon.R
import ua.POE.Task_abon.databinding.FragmentFindUserBinding
import ua.POE.Task_abon.databinding.ItemValueRowBinding
import ua.POE.Task_abon.utils.autoCleaned
import ua.POE.Task_abon.utils.hideKeyboard

/** Search screen, design D5. */
@AndroidEntryPoint
class FindUserFragment : Fragment() {

    private val args by navArgs<FindUserFragmentArgs>()
    private var binding: FragmentFindUserBinding by autoCleaned()
    private val viewModel: FindUserViewModel by viewModels()
    private var marksExpanded = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setHasOptionsMenu(true)
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        binding = FragmentFindUserBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        (activity as? androidx.appcompat.app.AppCompatActivity)?.supportActionBar?.title = ""
        binding.clearText.setOnClickListener { binding.editFilterValue.text.clear() }
        binding.addFilter.setOnClickListener { addTyped() }
        binding.editFilterValue.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) { addTyped(); true } else false
        }
        binding.editFilterValue.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                viewModel.setQuery(s?.toString().orEmpty())
                binding.clearText.visibility = if (s.isNullOrEmpty()) View.INVISIBLE else View.VISIBLE
            }
        })
        binding.clearText.visibility = View.INVISIBLE
        binding.doFilter.setOnClickListener { showResults() }

        viewLifecycleOwner.lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.state.collect { render(it) }
            }
        }
    }

    private fun addTyped() {
        if (viewModel.addCondition(binding.editFilterValue.text.toString())) {
            binding.editFilterValue.text.clear()
            hideKeyboard()
        }
    }

    private fun render(s: FindUserViewModel.UiState) {
        renderConditions(s)
        renderMarks(s)
        renderFields(s)
        renderValues(s)

        val n = s.matchCount
        binding.resultTitle.text = when {
            n == null -> getString(R.string.show_all_customers)
            s.conditions.isEmpty() && s.selectedMarks.isEmpty() -> getString(R.string.show_all_customers)
            else -> resources.getQuantityString(R.plurals.show_customers, n, n)
        }
        val parts = mutableListOf<String>()
        if (s.conditions.isNotEmpty()) parts += resources.getQuantityString(R.plurals.conditions_count, s.conditions.size, s.conditions.size)
        s.selectedMarks.forEach { parts += viewModel.markLabel(it) }
        binding.resultSubtitle.text = if (parts.isEmpty()) getString(R.string.no_conditions) else parts.joinToString(" · ")
    }

    private fun renderConditions(s: FindUserViewModel.UiState) {
        val group = binding.conditions
        group.removeAllViews()
        s.conditions.forEach { (label, value) ->
            val field = s.fields.firstOrNull { it.label == label }
            val name = field?.let { viewModel.shortLabel(it) } ?: label
            group.addView(chip("${name}: ${value}", selected = true).apply {
                isCloseIconVisible = true
                closeIcon = ContextCompat.getDrawable(context, R.drawable.d_ic_close)
                closeIconTint = ColorStateList.valueOf(color(R.color.d_surface))
                closeIconContentDescription = getString(R.string.remove_condition, name)
                setOnCloseIconClickListener { viewModel.removeCondition(label) }
                setOnClickListener { viewModel.removeCondition(label) }
            })
        }
        group.visibility = if (s.conditions.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun renderMarks(s: FindUserViewModel.UiState) {
        val group = binding.marks
        group.removeAllViews()
        val visibleMarks = if (marksExpanded || s.marks.size <= MARKS_COLLAPSED + 1) s.marks
            else s.marks.filterIndexed { i, m -> i < MARKS_COLLAPSED || m.code in s.selectedMarks }
        visibleMarks.forEach { m ->
            val selected = m.code in s.selectedMarks
            group.addView(chip("${m.label}  ${m.count}", selected = false).apply {
                chipBackgroundColor = ColorStateList.valueOf(if (selected) m.color else color(R.color.d_surface))
                chipStrokeWidth = if (selected) dp(1.5f) else 0f
                chipStrokeColor = ColorStateList.valueOf(color(R.color.d_ink))
                if (selected) setTypeface(typeface, android.graphics.Typeface.BOLD)
                setOnClickListener { viewModel.toggleMark(m.code) }
            })
        }
        if (visibleMarks.size < s.marks.size) {
            group.addView(chip(getString(R.string.more_marks, s.marks.size - visibleMarks.size), selected = false).apply {
                chipBackgroundColor = ColorStateList.valueOf(color(R.color.d_bg))
                chipStrokeWidth = dp(1f)
                chipStrokeColor = ColorStateList.valueOf(color(R.color.d_divider))
                setOnClickListener { marksExpanded = true; render(viewModel.state.value) }
            })
        }
        val visible = if (s.marks.isEmpty()) View.GONE else View.VISIBLE
        group.visibility = visible
        binding.marksTitle.visibility = visible
    }

    private fun renderFields(s: FindUserViewModel.UiState) {
        val group = binding.fields
        group.removeAllViews()
        val quick = viewModel.quickFields()
        val shown = if (s.selectedField != null && s.selectedField !in quick) quick + s.selectedField else quick
        shown.forEach { f ->
            group.addView(chip(viewModel.shortLabel(f), selected = f == s.selectedField).apply {
                setOnClickListener { viewModel.selectField(f) }
            })
        }
        if (s.fields.size > quick.size) {
            group.addView(chip(getString(R.string.all_fields), selected = false).apply {
                setOnClickListener { showAllFields(s) }
            })
        }
        binding.editFilterValue.hint = s.selectedField?.label ?: getString(R.string.enter_data_hint)
    }

    private fun showAllFields(s: FindUserViewModel.UiState) {
        val labels = s.fields.map { it.label }.toTypedArray()
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.search_by)
            .setItems(labels) { d, which ->
                viewModel.selectField(s.fields[which])
                d.dismiss()
            }
            .show()
    }

    private fun renderValues(s: FindUserViewModel.UiState) {
        val container = binding.values
        container.removeAllViews()
        if (s.values.isEmpty()) {
            container.addView(TextView(requireContext()).apply {
                text = getString(R.string.no_values)
                setTextColor(color(R.color.d_muted))
                setPadding(0, dp(16f).toInt(), 0, dp(16f).toInt())
            })
            return
        }
        s.values.forEachIndexed { i, value ->
            val row = ItemValueRowBinding.inflate(layoutInflater, container, false)
            row.valueText.text = value
            row.root.contentDescription = value
            row.root.setOnClickListener {
                viewModel.addCondition(value)
                binding.editFilterValue.text.clear()
                hideKeyboard()
            }
            container.addView(row.root)
            if (i < s.values.size - 1) container.addView(View(requireContext()).apply {
                layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1f).toInt())
                setBackgroundColor(color(R.color.d_divider))
            })
        }
    }

    private fun chip(text: String, selected: Boolean): Chip = Chip(requireContext()).apply {
        this.text = text
        isCheckable = false
        chipMinHeight = dp(40f)
        setEnsureMinTouchTargetSize(false)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        chipStartPadding = dp(6f)
        chipEndPadding = dp(6f)
        chipBackgroundColor = ColorStateList.valueOf(color(if (selected) R.color.d_ink else R.color.d_surface))
        setTextColor(color(if (selected) R.color.d_surface else R.color.d_ink))
        chipStrokeWidth = 0f
        rippleColor = ColorStateList.valueOf(color(R.color.d_divider))
    }

    private fun color(res: Int) = ContextCompat.getColor(requireContext(), res)
    private fun dp(v: Float) = v * resources.displayMetrics.density

    private fun showResults() {
        hideKeyboard()
        if (findNavController().currentDestination?.id != R.id.findUserFragment) return
        findNavController().navigate(
            FindUserFragmentDirections.actionFindUserFragmentToTaskDetailFragment(args.task, viewModel.buildSearchMap())
        )
    }

    override fun onCreateOptionsMenu(menu: Menu, inflater: MenuInflater) {
        menu.add(0, MENU_RESET, 0, R.string.reset_all).setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM)
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            android.R.id.home -> { findNavController().popBackStack(); return true }
            MENU_RESET -> { viewModel.resetAll(); return true }
        }
        return super.onOptionsItemSelected(item)
    }

    companion object {
        private const val MENU_RESET = 1001
        private const val MARKS_COLLAPSED = 6
    }
}
