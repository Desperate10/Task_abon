package ua.POE.Task_abon.presentation.ui.userinfo

import android.Manifest
import android.annotation.SuppressLint
import android.app.DatePickerDialog
import android.content.Context
import android.content.DialogInterface
import android.content.res.Configuration
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.ColorDrawable
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.text.TextWatcher
import android.text.util.Linkify
import android.util.Log
import android.view.*
import android.view.View.GONE
import android.view.View.VISIBLE
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import androidx.navigation.fragment.navArgs
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.permissionx.guolindev.PermissionX
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import ua.POE.Task_abon.BuildConfig
import ua.POE.Task_abon.R
import ua.POE.Task_abon.databinding.FragmentUserInfoBinding
import ua.POE.Task_abon.presentation.model.BasicInfo
import ua.POE.Task_abon.presentation.model.DataToSave
import ua.POE.Task_abon.presentation.model.FeatureItem
import ua.POE.Task_abon.presentation.model.SavedData
import ua.POE.Task_abon.presentation.model.Technical
import ua.POE.Task_abon.presentation.ui.userinfo.dialog.*
import ua.POE.Task_abon.presentation.ui.userinfo.listener.MyLocationListener
import ua.POE.Task_abon.presentation.ui.userinfo.textwatcher.DiffTextWatcher
import ua.POE.Task_abon.utils.UniversalInsetsHelper
import ua.POE.Task_abon.utils.autoCleaned
import ua.POE.Task_abon.utils.getIcons
import ua.POE.Task_abon.utils.hasPhoto
import ua.POE.Task_abon.utils.onItemSelected
import java.io.File
import java.text.SimpleDateFormat
import java.util.*

@AndroidEntryPoint
class UserInfoFragment : Fragment(), View.OnClickListener,
    DatePickerDialog.OnDateSetListener, MyLocationListener,
    ActivityCompat.OnRequestPermissionsResultCallback {

    private val args by navArgs<UserInfoFragmentArgs>()
    private var binding: FragmentUserInfoBinding by autoCleaned()
    private val viewModel: UserInfoViewModel by viewModels()
    private val calendar = Calendar.getInstance(TimeZone.getDefault())
    private val date = "dd.MM.yyyy"
    private val dateFormat = SimpleDateFormat(date, Locale.getDefault())
    private var _status = 0
    private var zone1 = ""
    private var zone2 = ""
    private var zone3 = ""
    private var sourcePosition = 0
    private var isSavedData = false
    // form state right after a saved result was loaded or saved; null when the customer has no saved result
    private var savedSignature: String? = null
    private var statusResetFor: Int? = null
    private var sourceAdapter: ArrayAdapter<String>? = null
    private var locationManager: LocationManager? = null
    private var featureItems: List<FeatureItem> = emptyList()
    private var featureDialog: AlertDialog? = null
    private var saveAndNext = false
    private var lastInfoBlock: String? = null
    private var blocksInitialized = false
    private var lastIndex: Int? = null
    private var positionNumber = 0
    private var positionTotal = 0
    private var averageUsage: Int? = null
    private var singleZone = true
    private val backFromEntry = object : androidx.activity.OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = exitEntry()
    }

    private var zone1watcher: TextWatcher? = null
    private var zone2watcher: TextWatcher? = null
    private var zone3watcher: TextWatcher? = null

    private var latestTmpUri: Uri? = null
    // customer whose info card height is being kept (see updateView)
    private var infoCardCustomer = -1
    // file the camera is writing into; becomes latestTmpUri only when the shot succeeds with a real photo
    private var pendingPhotoUri: Uri? = null
    // customer index, status position and data last applied to the form by the savedData collector
    private var appliedSavedDataKey: Pair<Int, SavedData>? = null
    private val takeImageResult =
        registerForActivityResult(ActivityResultContracts.TakePicture()) { isSuccess ->
            val uri = pendingPhotoUri ?: return@registerForActivityResult
            pendingPhotoUri = null
            if (isSuccess && requireContext().contentResolver.hasPhoto(uri)) {
                // the new shot replaces the previous photo only now, so a cancelled shot keeps it
                if (latestTmpUri != null && latestTmpUri != uri) deletePhoto()
                latestTmpUri = uri
                setPic(uri)
            } else {
                // cancelled or nothing written: drop the empty file instead of attaching it to the customer
                deletePhotoFile(uri)
            }
        }


    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        setHasOptionsMenu(true)
        (activity as? androidx.appcompat.app.AppCompatActivity)?.supportActionBar?.title = ""
        renderStatus(0)
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, backFromEntry)
        binding.results.addPhoto.clipToOutline = true
        binding.checkBoxOpr.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: android.graphics.Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, view.height / 2f)
            }
        }
        binding.checkBoxOpr.clipToOutline = true
        listOf(binding.results.difference1, binding.results.difference2, binding.results.difference3)
            .forEachIndexed { i, v -> v.doAfterTextChanged { renderUsage(i + 1) } }
        val basePadding = binding.scroll.paddingBottom
        val fabMargin = (20 * resources.displayMetrics.density).toInt()
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets ->
            val bottom = insets.getInsets(
                androidx.core.view.WindowInsetsCompat.Type.navigationBars() or androidx.core.view.WindowInsetsCompat.Type.ime()
            ).bottom
            binding.scroll.setPadding(0, 0, 0, basePadding + bottom)
            listOf(binding.saveBtn, binding.enterButton).forEach { b ->
                (b.layoutParams as ViewGroup.MarginLayoutParams).bottomMargin = fabMargin + bottom
                b.requestLayout()
            }
            insets
        }

        if (savedInstanceState != null) {
            viewModel.setSelectedCustomer(savedInstanceState.getInt("index"))
            sourcePosition = savedInstanceState.getInt("sourcePosition")
            zone1 = savedInstanceState.getString("zone1") ?: ""
            zone2 = savedInstanceState.getString("zone2") ?: ""
            zone3 = savedInstanceState.getString("zone3") ?: ""
            latestTmpUri = savedInstanceState.getString("photoUri")?.let(Uri::parse)
            pendingPhotoUri = savedInstanceState.getString("pendingPhotoUri")?.let(Uri::parse)

        }

        checkPermissions()
        setupDialogs()
        registerItemListeners()
        registerClickListeners()
        observeViewModel()
        onShowOprNoteCheckBoxClicked()
    }

    private fun observeViewModel() {

        viewModel.getTask()
        viewModel.setStartEditTime()
        viewModel.getMobileOperatorsList()

        viewLifecycleOwner.lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.customerIndex.collect { index ->
                    val order = args.order
                    val pos = order?.indexOf(index)?.takeIf { it >= 0 }?.plus(1) ?: index
                    val total = order?.size ?: args.count
                    binding.position.text = getString(R.string.card_position, pos, total)
                    positionNumber = pos
                    positionTotal = total
                    binding.saveSubtitle.text = if (total > 1) getString(R.string.next_position, pos % total + 1) else ""
                    if (total > 1) {
                        // name the next customer too, as in the design: "далі № 13 · Савчук О. М."
                        val nextIndex = order?.getOrNull(pos % total) ?: (if (index < total) index + 1 else 1)
                        val nextPos = pos % total + 1
                        viewLifecycleOwner.lifecycleScope.launch {
                            val name = viewModel.customerName(nextIndex)
                            if (name.isNotEmpty() && positionNumber == pos) {
                                binding.saveSubtitle.text = getString(R.string.next_position, nextPos) +
                                    " · " + ua.POE.Task_abon.utils.CustomerSorting.shortName(name)
                            }
                        }
                    }
                    if (lastIndex != null && lastIndex != index && isEntry()) exitEntry()
                    lastIndex = index
                }
            }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.selectedBlock.collect { block ->
                    renderMode(block == RESULTS_BLOCK)
                    for (i in 0 until binding.blockName.childCount) {
                        val chip = binding.blockName.getChildAt(i) as? com.google.android.material.chip.Chip
                        chip?.isChecked = chip?.tag == block
                    }
                }
            }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.sources.collectLatest {
                    if (it.isNotEmpty()) {
                        setupSourceSpinner(it)
                    }
                }
            }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.resultSaved.collect { saved ->
                    savedSignature = null
                    // after the spinners and fields have applied the loaded values
                    if (saved) binding.root.post { if (viewModel.isResultSaved()) savedSignature = formSignature() }
                }
            }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.sourceSpinnerPosition.collectLatest { position ->
                    if (position != 0) {
                        binding.results.sourceSpinner.setSelection(position)
                        binding.results.note.isEnabled = true
                    } else {
                        binding.results.note.text.clear()
                        binding.results.note.isEnabled = false
                    }
                }
            }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.blockNames.collect {
                    if (it.isNotEmpty()) {
                        setupMainBlockSpinner(it)
                    }
                }
            }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.basicInfo.collectLatest {
                    if (it != null) {
                        getBasicInfo(it)
                    }
                }
            }
        }
        viewLifecycleOwner.lifecycleScope.launchWhenStarted {
            launch {
                viewModel.selectedBlockData.collectLatest {
                    if (viewModel.selectedBlock.value != "Результати") {
                        binding.infoCard.visibility = VISIBLE
                        binding.results.root.visibility = GONE
                        updateView(it)
                    } else {
                        binding.infoCard.visibility = GONE
                        binding.results.root.visibility = VISIBLE
                    }
                }
            }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.preloadResultTab.collectLatest {
                    preloadResultTab(it)
                    registerWatchers()
                }
            }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.savedData.collectLatest { savedData ->
                    // Coming back from the camera (or any other app) restarts this collector and it
                    // gets the same data again (replay, or a fresh read after WhileSubscribed timed out).
                    // Re-applying it would run resetFields() and wipe what the user has typed, so only
                    // apply when the customer, the status or the saved data really changed.
                    // The status is not part of the key: this flow also re-emits when the status changes
                    // (the source list depends on it), and re-applying then wiped the typed readings.
                    val applyKey = viewModel.customerIndex.value to savedData
                    if (applyKey == appliedSavedDataKey) return@collectLatest
                    appliedSavedDataKey = applyKey
                    resetFields()
                    savedData.status?.let { getResultIfExist(savedData) }
                    // a new customer without a saved result starts as "Виконано"; otherwise the status of the
                    // previous (e.g. saved "Не виконано") customer stayed selected. Only on a customer change:
                    // this flow also re-emits when the status itself is changed.
                    val index = viewModel.customerIndex.value
                    if (index != statusResetFor) {
                        statusResetFor = index
                        if (savedData.status == null && binding.results.statusSpinner.selectedItemPosition != 0) {
                            binding.results.statusSpinner.setSelection(0)
                        }
                    }
                }
            }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.customerFeatures.collect {
                    loadFeatureSpinner(it)
                }
            }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.saveAnswer.collect {
                    if (it.isNotEmpty()) {
                        Toast.makeText(requireContext(), it, Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    private fun preloadResultTab(it: Technical) {
        when (it.zoneCount) {
            "1" -> {
                binding.results.secondZoneRow.visibility = GONE
                binding.results.thirdZoneRow.visibility = GONE
            }

            "2" -> {
                binding.results.secondZoneRow.visibility = VISIBLE
                binding.results.thirdZoneRow.visibility = GONE
            }

            "3" -> {
                binding.results.secondZoneRow.visibility = VISIBLE
                binding.results.thirdZoneRow.visibility = VISIBLE
            }

            // no zone count in the task: one zone, and don't keep the previous customer's rows
            else -> {
                binding.results.secondZoneRow.visibility = GONE
                binding.results.thirdZoneRow.visibility = GONE
            }
        }
        binding.results.lastDate.text = it.lastDate
        binding.results.lastDate.gravity = Gravity.CENTER

        val lastCount: List<String> = it.lastCount.split("/")
        binding.results.previousMeters1.text = lastCount[0]
        if (lastCount.size == ZONE_COUNT_2) {
            binding.results.previousMeters2.text = lastCount[1]
        } else if (lastCount.size == ZONE_COUNT_3) {
            binding.results.previousMeters2.text = lastCount[1]
            binding.results.previousMeters3.text = lastCount[2]
        }
        binding.results.differenceText.text =
            if (it.averageUsage.isBlank()) "" else getString(R.string.average_template, it.averageUsage)
        averageUsage = it.averageUsage.trim().replace(",", ".").toFloatOrNull()?.let { a -> Math.round(a) }
        singleZone = it.zoneCount == "1" || it.zoneCount.isBlank()
        val dateText = if (it.lastDate.isBlank()) "" else "· " + it.lastDate
        listOf(binding.results.prevDate1, binding.results.prevDate2, binding.results.prevDate3).forEach { v -> v.text = dateText }
        val r = binding.results
        listOf(r.prevRow1 to r.previousMeters1, r.prevRow2 to r.previousMeters2, r.prevRow3 to r.previousMeters3)
            .forEach { (row, prev) -> row.visibility = if (prev.text.isNullOrBlank()) View.INVISIBLE else VISIBLE }
        val zones = it.zoneCount.toIntOrNull() ?: 1
        binding.enterSubtitle.text = getString(R.string.enter_subtitle, resources.getQuantityString(R.plurals.zones_count, zones, zones))
        binding.results.contrDate.text = it.checkDate
        binding.results.contrText.text = it.inspector.trim()
        renderMeterRows(it)
        binding.results.contrRow.visibility = if (it.inspector.isBlank()) GONE else VISIBLE
    }

    private fun onShowOprNoteCheckBoxClicked() {
        binding.checkBoxOpr!!.setOnCheckedChangeListener { _, isChecked ->
            if (isChecked) {
                if (binding.newOprRow?.visibility == VISIBLE) {
                    showDeleteNewPillarDialog()
                }
            } else {
                binding.newOprCoords?.visibility = VISIBLE
                binding.newOprRow?.visibility = VISIBLE
                binding.pillarLatitude?.text = binding.lat.text
                binding.pillarLongitude?.text = binding.lng.text
            }
        }
    }

    private fun registerWatchers() {
        zone1watcher = DiffTextWatcher.registerWatcher(
            binding.results.newMeters1,
            binding.results.difference1,
            binding.results.previousMeters1
        )
        zone2watcher = DiffTextWatcher.registerWatcher(
            binding.results.newMeters2,
            binding.results.difference2,
            binding.results.previousMeters2
        )
        zone3watcher = DiffTextWatcher.registerWatcher(
            binding.results.newMeters3,
            binding.results.difference3,
            binding.results.previousMeters3
        )
    }

    private fun removeTextWatchers() {
        binding.results.newMeters1.removeTextChangedListener(zone1watcher)
        binding.results.newMeters2.removeTextChangedListener(zone2watcher)
        binding.results.newMeters3.removeTextChangedListener(zone3watcher)
    }

    private fun registerClickListeners() {
        binding.personalAccount.setOnClickListener(this)
        binding.counter.setOnClickListener(this)
        binding.previous.setOnClickListener(this)
        binding.next.setOnClickListener(this)
        binding.results.date.setOnClickListener(this)
        binding.results.newDate.setOnClickListener(this)
        binding.results.addPhoto.setOnClickListener(this)
        binding.saveBtn.setOnClickListener(this)
        binding.enterButton.setOnClickListener { enterEntry() }
    }

    private fun setupMainBlockSpinner(list: List<String>) {
        val group = binding.blockName
        group.removeAllViews()
        val infoBlocks = list.filter { it != RESULTS_BLOCK }
        if (!blocksInitialized && infoBlocks.isNotEmpty()) {
            blocksInitialized = true
            lastInfoBlock = infoBlocks.first()
            if (viewModel.selectedBlock.value == RESULTS_BLOCK) viewModel.setSelectedBlock(infoBlocks.first())
        }
        val selected = viewModel.selectedBlock.value
        infoBlocks.forEach { name ->
            val chip = com.google.android.material.chip.Chip(requireContext()).apply {
                // "Фін.інформація" -> "Фін.": every tab says "інформація", so it only takes room
                text = shortBlockName(name)
                tag = name
                contentDescription = name
                isCheckable = true
                isCheckedIconVisible = false
                setEnsureMinTouchTargetSize(false)
                chipMinHeight = 40f * resources.displayMetrics.density
                chipStrokeWidth = 0f
                chipBackgroundColor = android.content.res.ColorStateList(
                    arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                    intArrayOf(color(R.color.d_ink), color(R.color.d_surface))
                )
                setTextColor(
                    android.content.res.ColorStateList(
                        arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                        intArrayOf(color(R.color.d_surface), color(R.color.d_ink))
                    )
                )
                isChecked = name == selected
                setOnClickListener { chip ->
                    lastInfoBlock = name
                    viewModel.setSelectedBlock(name)
                    // bring a half-hidden chip fully into view
                    (group.parent as? android.widget.HorizontalScrollView)?.let { scroller ->
                        val left = chip.left - dp(16)
                        val right = chip.right + dp(16) - scroller.width
                        when {
                            left < scroller.scrollX -> scroller.smoothScrollTo(left, 0)
                            right > scroller.scrollX -> scroller.smoothScrollTo(right, 0)
                        }
                    }
                }
            }
            group.addView(chip)
        }
    }

    private fun shortBlockName(name: String): String {
        val short = name.replace(Regex("\\s*інформація\\s*$", RegexOption.IGNORE_CASE), "").trim()
        return short.ifEmpty { name }
    }

    private fun color(res: Int) = ContextCompat.getColor(requireContext(), res)

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    /** Stickers for the customer's marks: under the name (card) and beside the title (entry). */
    private fun renderMarks(codes: String) {
        val marks = ua.POE.Task_abon.utils.CustomerSorting.marks(requireContext().getIcons(), codes)
        binding.nameMarks.removeAllViews()
        binding.results.entryMarks.removeAllViews()
        marks.forEachIndexed { i, m ->
            binding.nameMarks.addView(stickerView(m.label, m.color, if (i % 2 == 0) -2f else 2f))
            if (i < 3) binding.results.entryMarks.addView(stickerView(m.label, m.color, if (i % 2 == 0) 3f else -2f).apply {
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    .apply { topMargin = dp(6) }
            })
        }
        binding.nameMarks.visibility = if (marks.isEmpty()) GONE else VISIBLE
    }

    private fun stickerView(text: String, fill: Int, rotation: Float) = TextView(requireContext()).apply {
        this.text = text.uppercase()
        setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 11f)
        setTypeface(typeface, android.graphics.Typeface.BOLD)
        letterSpacing = 0.04f
        setTextColor(color(R.color.d_ink))
        setPadding(dp(7), dp(3), dp(7), dp(3))
        background = android.graphics.drawable.GradientDrawable().apply {
            setColor(fill)
            cornerRadius = dp(8).toFloat()
            setStroke(dp(1) + dp(1) / 2, color(R.color.d_ink))
        }
        this.rotation = rotation
        maxLines = 1
    }

    /** Previous readings per zone, usual usage and the control reading inside the meter block. */
    private fun renderMeterRows(t: Technical) {
        val box = binding.meterRows
        box.removeAllViews()
        binding.meterType.text = t.type.ifBlank { getString(R.string.meter) }
        val date = if (t.lastDate.isBlank()) "" else " · " + t.lastDate
        t.lastCount.split("/").map { it.trim() }.forEachIndexed { i, v ->
            if (v.isNotEmpty()) box.addView(meterRow(getString(R.string.zone_with_date, i + 1, date), v, big = true))
        }
        if (t.averageUsage.isNotBlank()) box.addView(meterRow(getString(R.string.average_usage), getString(R.string.usage_kwh, t.averageUsage.trim()), big = false))
        if (t.inspector.isNotBlank()) box.addView(meterRow(getString(R.string.control_reading), t.inspector.trim(), big = false, stacked = true))
    }

    /** Label left, value right; [stacked] puts a long value under its label so the label never squeezes to one letter per line. */
    private fun meterRow(label: String, value: String, big: Boolean, stacked: Boolean = false) = LinearLayout(requireContext()).apply {
        orientation = if (stacked) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
        gravity = if (stacked) Gravity.START else Gravity.CENTER_VERTICAL
        setPadding(0, dp(10), 0, 0)
        addView(TextView(context).apply {
            text = label
            setTextColor(color(R.color.d_muted))
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 12f)
        }, if (stacked) LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
           else LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        addView(TextView(context).apply {
            text = value
            gravity = if (stacked) Gravity.START else Gravity.END
            if (stacked) setPadding(0, dp(2), 0, 0)
            setTextColor(color(R.color.d_ink))
            if (big) {
                setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 22f)
                typeface = android.graphics.Typeface.create("sans-serif-light", android.graphics.Typeface.NORMAL)
            } else setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 13f)
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    /** Styles the Виконано / Не виконано segments after status_spinner, which keeps the value. */
    private fun renderStatus(position: Int) {
        listOf(binding.results.statusDone to 0, binding.results.statusNotDone to 1).forEach { (view, p) ->
            val on = p == position
            when {
                on && p == 0 -> view.setBackgroundResource(R.drawable.d_bg_pill_ink)
                on -> view.setBackgroundResource(R.drawable.d_bg_pill_warn)
                else -> view.background = null
            }
            view.setTextColor(color(if (on && p == 0) R.color.d_surface else R.color.d_ink))
            val icon = ContextCompat.getDrawable(requireContext(), if (p == 0) R.drawable.d_ic_check else R.drawable.d_ic_close)?.mutate()
            icon?.setTint(color(if (on && p == 0) R.color.d_lime else R.color.d_ink))
            view.setCompoundDrawablesRelativeWithIntrinsicBounds(icon, null, null, null)
            view.setTypeface(null, if (on) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
        }
    }

    private fun setupSourceSpinner(list: List<String>) {
        sourceAdapter = ArrayAdapter(
            requireContext(),
            android.R.layout.simple_spinner_dropdown_item,
            list
        )
        binding.results.sourceSpinner.adapter = sourceAdapter
        renderSourceChips(list, binding.results.sourceSpinner.selectedItemPosition)
    }

    private fun renderSourceChips(list: List<String>, selected: Int) {
        val group = binding.results.sourceChips
        group.removeAllViews()
        list.forEachIndexed { i, name ->
            if (i == 0) return@forEachIndexed // "-Не вибрано-"
            group.addView(toggleChip(name, i == selected) {
                binding.results.sourceSpinner.setSelection(if (i == selected) 0 else i)
            })
        }
    }

    private fun toggleChip(text: String, on: Boolean, onClick: () -> Unit) =
        com.google.android.material.chip.Chip(requireContext()).apply {
            this.text = text
            isCheckable = false
            setEnsureMinTouchTargetSize(false)
            chipMinHeight = 40f * resources.displayMetrics.density
            chipStrokeWidth = 0f
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 13f)
            chipBackgroundColor = android.content.res.ColorStateList.valueOf(color(if (on) R.color.d_ink else R.color.d_surface))
            setTextColor(color(if (on) R.color.d_surface else R.color.d_ink))
            if (on) {
                chipIcon = ContextCompat.getDrawable(context, R.drawable.d_ic_check)
                chipIconTint = android.content.res.ColorStateList.valueOf(color(R.color.d_lime))
                isChipIconVisible = true
            }
            setOnClickListener { onClick() }
        }

    private fun isEntry() = viewModel.selectedBlock.value == RESULTS_BLOCK && lastInfoBlock != null

    private fun enterEntry() {
        viewModel.setSelectedBlock(RESULTS_BLOCK)
        binding.scroll.scrollTo(0, 0)
    }

    private fun exitEntry() {
        lastInfoBlock?.let { viewModel.setSelectedBlock(it) }
        binding.scroll.scrollTo(0, 0)
    }

    /** Card (D3) vs reading entry (D4); entry = the results block. */
    private fun renderMode(entry: Boolean) {
        val showEntry = entry || lastInfoBlock == null
        binding.cardSection.visibility = if (showEntry) GONE else VISIBLE
        binding.enterButton.visibility = if (showEntry) GONE else VISIBLE
        binding.saveBtn.visibility = if (showEntry) VISIBLE else GONE
        backFromEntry.isEnabled = entry && lastInfoBlock != null
    }

    /** "+186 кВт·год", comparison with the usual usage and the bar, from the difference the watcher computed. */
    private fun renderUsage(zone: Int) {
        val r = binding.results
        val diffView = listOf(r.difference1, r.difference2, r.difference3)[zone - 1]
        val usageRow = listOf(r.usageRow1, r.usageRow2, r.usageRow3)[zone - 1]
        val usage = listOf(r.usage1, r.usage2, r.usage3)[zone - 1]
        val compare = listOf(r.compare1, r.compare2, r.compare3)[zone - 1]
        val barBlock = listOf(r.barBlock1, r.barBlock2, r.barBlock3)[zone - 1]
        val bar = listOf(r.bar1, r.bar2, r.bar3)[zone - 1]
        val marker = listOf(r.marker1, r.marker2, r.marker3)[zone - 1]
        val diff = diffView.text.toString().toIntOrNull()
        if (diff == null) {
            usageRow.visibility = GONE
            barBlock.visibility = GONE
            return
        }
        usageRow.visibility = VISIBLE
        usage.text = getString(R.string.usage_kwh, if (diff > 0) "+$diff" else diff.toString())
        usage.setTextColor(color(if (diff < 0) R.color.d_reason_fg else R.color.d_ink))
        val avg = averageUsage?.takeIf { it > 0 && singleZone && zone == 1 }
        if (avg == null) {
            compare.text = ""
            barBlock.visibility = GONE
            return
        }
        val pct = Math.round((diff - avg) * 100f / avg)
        compare.text = when {
            kotlin.math.abs(pct) <= 5 -> getString(R.string.compare_same, avg.toString())
            pct > 0 -> getString(R.string.compare_more, pct, avg.toString())
            else -> getString(R.string.compare_less, -pct, avg.toString())
        }
        barBlock.visibility = VISIBLE
        val fraction = (diff.toFloat() / avg / 2f).coerceIn(0f, 1f)
        bar.post {
            marker.translationX = fraction * (bar.width - marker.width)
        }
    }

    private fun registerItemListeners() {
        binding.results.statusDone.setOnClickListener { binding.results.statusSpinner.setSelection(0) }
        binding.results.statusNotDone.setOnClickListener { binding.results.statusSpinner.setSelection(1) }
        binding.results.statusSpinner.onItemSelected { position ->
            renderStatus(position)
            _status = if (isSavedData) {
                viewModel.handleStatusChange(position)
                position
            } else {
                viewModel.setStatusSpinnerPosition(position)
                viewModel.statusSpinnerPosition.value
            }
        }
        binding.results.sourceSpinner.onItemSelected { position ->
            renderSourceChips(viewModel.sources.value, position)
            viewModel.setSourceSpinnerPosition(position)
        }
    }

    override fun onStop() {
        super.onStop()
        if (locationManager != null) {
            locationManager?.removeUpdates(this)
            locationManager = null
        }
        removeTextWatchers()
    }

    override fun onLocationChanged(location: Location) {
        binding.lat.text = location.latitude.toString()
        binding.lng.text = location.longitude.toString()
        binding.gpsText.text = String.format(Locale.US, "%.5f, %.5f · ±%d м", location.latitude, location.longitude, location.accuracy.toInt())
    }

    @SuppressLint("MissingPermission")
    private fun checkPermissions() {
        PermissionX.init(this)
            .permissions(
                Manifest.permission.ACCESS_COARSE_LOCATION,
                Manifest.permission.ACCESS_FINE_LOCATION
            )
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
                if (allGranted) {
                    locationManager =
                        requireActivity().getSystemService(Context.LOCATION_SERVICE) as LocationManager
                    locationManager?.let {
                        it.requestLocationUpdates(
                            LocationManager.GPS_PROVIDER, EVERY_SECOND,
                            EVERY_10M, this
                        )
                        if (!it.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                            LocationToggleDialogFragment.show(parentFragmentManager)
                        }
                    }
                } else {
                    Toast.makeText(
                        requireContext(),
                        "${getString(R.string.denied_permissions_text)} $deniedList",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
    }

    private fun loadFeatureSpinner(
        customerFeatures: List<FeatureItem>
    ) {
        featureItems = customerFeatures
        val group = binding.results.featureChips
        group.removeAllViews()
        // only the selected characteristics, the first few of them; the full list lives in the dialog
        val selected = customerFeatures.filter { it.isSelected }
        selected.take(FEATURES_SHOWN).forEach { item ->
            group.addView(selectedFeature(item.name) {
                viewModel.setItems(featureItems.map { if (it.code == item.code) it.copy(isSelected = false) else it })
            })
        }
        val hidden = selected.size - FEATURES_SHOWN
        group.addView(com.google.android.material.chip.Chip(requireContext()).apply {
            text = when {
                hidden > 0 -> getString(R.string.more_count, hidden)
                selected.isEmpty() -> getString(R.string.features_add)
                else -> getString(R.string.features_add_more)
            }
            if (hidden <= 0) {
                chipIcon = ContextCompat.getDrawable(context, R.drawable.d_ic_plus)
                chipIconTint = android.content.res.ColorStateList.valueOf(color(R.color.d_ink))
                isChipIconVisible = true
            }
            run {
                setEnsureMinTouchTargetSize(false)
                chipMinHeight = 40f * resources.displayMetrics.density
                chipBackgroundColor = android.content.res.ColorStateList.valueOf(color(R.color.d_bg))
                chipStrokeWidth = 1f * resources.displayMetrics.density
                chipStrokeColor = android.content.res.ColorStateList.valueOf(color(R.color.d_lavender_line))
                setTextColor(color(R.color.d_ink))
                setOnClickListener { showFeatureDialog() }
            }
        })
    }

    /** A selected characteristic: wraps instead of being cut off; × removes it. */
    private fun selectedFeature(name: String, onRemove: () -> Unit) =
        TextView(requireContext()).apply {
            text = name
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(color(R.color.d_surface))
            background = ContextCompat.getDrawable(context, R.drawable.d_bg_feature_selected)
            minHeight = dp(40)
            gravity = android.view.Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
            compoundDrawablePadding = dp(8)
            val check = ContextCompat.getDrawable(context, R.drawable.d_ic_check)?.mutate()?.apply { setTint(color(R.color.d_lime)) }
            val close = ContextCompat.getDrawable(context, R.drawable.d_ic_close)?.mutate()?.apply { setTint(color(R.color.d_surface)) }
            setCompoundDrawablesRelativeWithIntrinsicBounds(check, null, close, null)
            contentDescription = getString(R.string.features_remove) + ": " + name
            setOnClickListener { onRemove() }
        }

    private fun getFeatureSpinnerText() =
        featureItems.filter { it.isSelected }
            .joinToString(", ") { it.name }
            .ifEmpty { getString(R.string.feature_spinner_hint) }

    //any way of closing the dialog (buttons, back, outside touch) keeps the selection
    private fun showFeatureDialog() {
        val items = featureItems
        val checked = items.map { it.isSelected }.toBooleanArray()
        featureDialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.feature_spinner_hint)
            .setMultiChoiceItems(items.map { it.name }.toTypedArray(), checked) { _, which, isChecked ->
                checked[which] = isChecked
            }
            .setPositiveButton(android.R.string.ok) { dialog, _ -> dialog.cancel() }
            .setNegativeButton(R.string.features_clear) { dialog, _ ->
                checked.fill(false)
                dialog.cancel()
            }
            //viewModel re-emits customerFeatures, which refreshes the spinner text
            .setOnCancelListener {
                viewModel.setItems(items.mapIndexed { i, item -> item.copy(isSelected = checked[i]) })
            }
            .show()
    }

    override fun onDestroyView() {
        featureDialog?.dismiss()
        featureDialog = null
        super.onDestroyView()
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        binding = FragmentUserInfoBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onCreateOptionsMenu(menu: Menu, inflater: MenuInflater) {
        inflater.inflate(R.menu.user_info_menu, menu)
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            android.R.id.home -> {
                if (isEntry()) exitEntry() else navigateToTaskDetailFragment()
                return true
            }

            R.id.save_customer_data -> {
                saveAndNext = false
                checkBeforeSave()
            }
        }
        return super.onOptionsItemSelected(item)
    }

    private fun checkBeforeSave() {
        if (binding.lat.text != "0.0" && binding.results.identCode.text.isNotEmpty()) {
            saveResult()
        } else if (binding.lat.text == "0.0") {
            showSaveCoordinatesDialog()
        } else {
            showSaveIdCodeDialog()
        }
    }

    private fun navigateToTaskDetailFragment() {
        findNavController().popBackStack()
    }

    private fun setupDialogs() {
        setupSaveConfirmationDialogFragmentListener()
        setupSaveCoordinatesDialogFragmentListener()
        setupSaveIdCodeDialogFragmentListener()
        setupAddPhotoDialogFragment()
        setupDeleteNewPillarDialogListener()
    }

    private fun showConfirmationDialog(isForward: Boolean) {
        SaveConfirmationDialogFragment.show(parentFragmentManager, isForward)
    }

    private fun setupSaveConfirmationDialogFragmentListener() {
        SaveConfirmationDialogFragment.setupListeners(
            parentFragmentManager,
            this
        ) { isNext, buttonPressed ->
            if (buttonPressed == DialogInterface.BUTTON_POSITIVE) {
                saveResult(true, isNext)
            } else {
                selectCustomer(isNext)
            }
        }
    }

    private fun showSaveCoordinatesDialog() {
        SaveCoordinatesDialogFragment.show(parentFragmentManager)
    }

    private fun setupSaveCoordinatesDialogFragmentListener() {
        SaveCoordinatesDialogFragment.setupListeners(parentFragmentManager, this) {
            when (it) {
                DialogInterface.BUTTON_POSITIVE -> {
                    if (binding.results.identCode.text.isEmpty()) {
                        showSaveIdCodeDialog()
                    } else {
                        saveResult()
                    }
                }
            }
        }
    }

    private fun showDeleteNewPillarDialog() {
        DeleteNewPillarDialogFragment.show(parentFragmentManager)
    }

    private fun setupDeleteNewPillarDialogListener() {
        DeleteNewPillarDialogFragment.setupListeners(parentFragmentManager, this) { button ->
            when (button) {
                DialogInterface.BUTTON_POSITIVE -> {
                    viewModel.clearNewPillarData()
                    binding.pillarLatitude?.text = ""
                    binding.pillarLongitude?.text = ""
                    binding.opr?.setText("")
                    binding.oprNote?.setText("")
                    binding.newOprRow?.visibility = GONE
                    binding.newOprCoords?.visibility = GONE
                }
                DialogInterface.BUTTON_NEGATIVE -> {
                    binding.checkBoxOpr?.isChecked = false
                }
            }

        }
    }

    private fun showSaveIdCodeDialog() {
        SaveIdCodeDialogFragment.show(parentFragmentManager)
    }

    private fun setupSaveIdCodeDialogFragmentListener() {
        SaveIdCodeDialogFragment.setupListeners(parentFragmentManager, viewLifecycleOwner) {
            when (it) {
                DialogInterface.BUTTON_POSITIVE -> {
                    saveResult()
                }
            }
        }
    }

    private fun showIconsDialogFragment(icons: String) {
        IconsDialogFragment.show(parentFragmentManager, icons)
    }

    /** Everything the inspector can change on the entry screen, to tell whether a saved result was edited. */
    private fun formSignature(): String {
        val r = binding.results
        return listOf(
            r.newMeters1.text, r.newMeters2.text, r.newMeters3.text,
            r.statusSpinner.selectedItemPosition, r.sourceSpinner.selectedItemPosition,
            r.note.text, r.phone.text, r.checkBox.isChecked, r.identCode.text, r.date.text,
            viewModel.selectedFeatureList.value.sorted(),
            binding.checkBoxOpr?.isChecked, binding.opr?.text, binding.oprNote?.text,
        ).joinToString("|") { it.toString() }
    }

    private fun changeCustomer(isNext: Boolean) {
        val editedSaved = viewModel.isResultSaved() && savedSignature != null && formSignature() != savedSignature
        if (editedSaved || !viewModel.isResultSaved() && (binding.results.newMeters1.text.isNotEmpty()
                    || binding.results.sourceSpinner.selectedItemPosition == 1)
        ) {
            showConfirmationDialog(isNext)
        } else {
            selectCustomer(isNext)
        }
    }

    override fun onClick(v: View) {
        when (v.id) {
            R.id.previous -> {
                changeCustomer(isNext = false)
            }

            R.id.next -> {
                changeCustomer(isNext = true)
            }

            R.id.personal_account, R.id.counter -> {
                showIconsDialogFragment((v as TextView).text.toString())
            }

            R.id.date, R.id.new_date -> {
                showDatePickerDialog()
            }

            R.id.add_photo -> {
                showAddPhotoDialogFragment()
            }

            R.id.save_Btn -> {
                saveAndNext = true
                checkBeforeSave()
            }
        }
    }

    private fun showAddPhotoDialogFragment() {
        if (latestTmpUri != null) {
            AddPhotoDialogFragment.show(parentFragmentManager)
        } else {
            pickPhoto()
        }
    }

    private fun setupAddPhotoDialogFragment() {
        AddPhotoDialogFragment.setupListeners(parentFragmentManager, viewLifecycleOwner) {
            when (it) {
                getString(R.string.replace_photo) -> {
                    pickPhoto()
                }

                getString(R.string.delete_photo) -> {
                    deletePhoto()
                }
            }
        }
    }

    private fun pickPhoto() {
        lifecycleScope.launchWhenStarted {
            getTmpFileUri().let { uri ->
                pendingPhotoUri = uri
                takeImageResult.launch(uri)
            }
        }
    }

    private fun deletePhotoFile(uri: Uri) {
        try {
            requireContext().contentResolver.delete(uri, null, null)
        } catch (e: Exception) {
            Log.w("UserInfoFragment", "Could not delete photo file", e)
        }
    }

    private fun deletePhoto() {
        binding.results.addPhoto.setImageDrawable(null)
        latestTmpUri?.let { deletePhotoFile(it) }
        viewModel.deletePhoto()
        latestTmpUri = null
    }

    private fun setPic(uri: Uri) {
        val resolver = context?.contentResolver ?: return
        // Read the size first, then decode a small copy (about THUMB_SIDE px) for the thumbnail.
        // Does not depend on the view size, which is 0 right after the app is recreated.
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= THUMB_SIDE) sample *= 2

        resolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        }?.also { bitmap ->
            binding.results.addPhoto.setImageBitmap(bitmap)
            binding.results.addPhoto.scaleType = ImageView.ScaleType.CENTER_CROP
        }
    }

    private fun getTmpFileUri(): Uri {
        val filename =
            args.filial + "_" + binding.personalAccount.text.toString().substringBefore(" ")
                .replace("/", "") + "_"
        val storageDirectory: File? =
            requireActivity().getExternalFilesDir(Environment.DIRECTORY_PICTURES)
        val tmpFile = File.createTempFile(filename, ".jpg", storageDirectory).apply {
            createNewFile()
            deleteOnExit()
        }

        return FileProvider.getUriForFile(
            requireActivity(),
            "${BuildConfig.APPLICATION_ID}.fileprovider",
            tmpFile
        )
    }

    private fun showDatePickerDialog() {
        // the app is in Ukrainian; the system picker would otherwise follow the phone's language
        val ukContext = android.view.ContextThemeWrapper(requireContext(), R.style.ThemeOverlay_D_DatePicker).apply {
            applyOverrideConfiguration(Configuration().apply { setLocale(Locale("uk")) })
        }
        val dialog = DatePickerDialog(
            ukContext, this,
            calendar[Calendar.YEAR], calendar[Calendar.MONTH],
            calendar[Calendar.DAY_OF_MONTH]
        )
        dialog.show()
    }

    private fun selectCustomer(isNext: Boolean) {
        latestTmpUri = null
        sourcePosition = 0
        viewModel.selectCustomer(isNext)
    }

    private fun resetFields() {
        isSavedData = false
        binding.results.date.text = dateFormat.format(calendar.time)
        binding.results.newDate.text = dateFormat.format(calendar.time)
        // check the spinner itself: the view model is already reset to 0 for the new customer,
        // so the previous customer's source stayed selected (and asked "Зберегти зміни?")
        if (sourcePosition == 0 && binding.results.sourceSpinner.selectedItemPosition != 0) {
            binding.results.sourceSpinner.setSelection(0)
        }
        binding.results.newMeters1.setText(zone1, TextView.BufferType.EDITABLE)
        binding.results.newMeters2.setText(zone2, TextView.BufferType.EDITABLE)
        binding.results.newMeters3.setText(zone3, TextView.BufferType.EDITABLE)
        zone1 = ""
        zone2 = ""
        zone3 = ""
        binding.opr?.setText("")
        binding.oprNote?.setText("")
        binding.pillarLatitude?.text = ""
        binding.pillarLongitude?.text = ""
        binding.results.checkBox.isChecked = false
        binding.newOprCoords?.visibility = GONE
        binding.newOprRow?.visibility = GONE
        binding.checkBoxOpr?.isChecked = true
        binding.results.difference1.text = ""
        binding.results.difference2.text = ""
        binding.results.difference3.text = ""
        binding.results.note.setText("")
        binding.results.phone.setText("")
        viewModel.setResultSavedState(false)
        if (latestTmpUri == null) {
            binding.results.addPhoto.setImageDrawable(null)
        }
    }

    private fun getResultIfExist(savedData: SavedData) {
        isSavedData = true
        viewModel.setStatusSpinnerPosition(savedData.status?.toInt() ?: 0)
        binding.results.statusSpinner.setSelection(viewModel.statusSpinnerPosition.value)
        binding.results.date.text = savedData.date
        binding.results.newDate.text = savedData.date
        binding.results.newMeters1.setText(savedData.zone1)
        if (!savedData.zone2.isNullOrEmpty())
            binding.results.newMeters2.setText(savedData.zone2)
        if (!savedData.zone3.isNullOrEmpty())
            binding.results.newMeters3.setText(savedData.zone3)
        binding.results.note.setText(savedData.note)
        binding.results.identCode.setText(savedData.identificationCode)
        binding.results.phone.setText(savedData.phoneNumber)
        binding.results.checkBox.isChecked = savedData.isMainPhone ?: true

        if (!savedData.photo.isNullOrEmpty() && latestTmpUri == null) {
            latestTmpUri = Uri.parse(savedData.photo)
            binding.results.addPhoto.setImageURI(latestTmpUri)
        }
        if (savedData.newPillar?.isNotEmpty() == true || savedData.newPillarNote?.isNotEmpty() == true) {
            binding.checkBoxOpr?.isChecked = false
            binding.opr?.setText(savedData.newPillar)
            binding.oprNote?.setText(savedData.newPillarNote)
            binding.pillarLatitude?.text = savedData.pillarLat
            binding.pillarLongitude?.text = savedData.pillarLng
        }

        val spinnerPosition = sourceAdapter?.getPosition(savedData.source)
        spinnerPosition?.let { binding.results.sourceSpinner.setSelection(it) }
        if (spinnerPosition == -1) {
            binding.results.sourceSpinner.setSelection(0)
        }
        viewModel.setResultSavedState(true)
    }

    override fun onSaveInstanceState(savedInstanceState: Bundle) {
        savedInstanceState.putInt("index", viewModel.customerIndex.value)
        savedInstanceState.putInt("sourcePosition", viewModel.sourceSpinnerPosition.value)
        savedInstanceState.putString("zone1", binding.results.newMeters1.text.toString())
        savedInstanceState.putString("zone2", binding.results.newMeters2.text.toString())
        savedInstanceState.putString("zone3", binding.results.newMeters3.text.toString())
        savedInstanceState.putString("photoUri", latestTmpUri?.toString())
        savedInstanceState.putString("pendingPhotoUri", pendingPhotoUri?.toString())
        savedInstanceState.putString("newOpr", binding.opr?.text.toString())
        savedInstanceState.putString("newOprNote", binding.oprNote?.text.toString())
        savedInstanceState.putString("newOprLat", binding.pillarLatitude?.text.toString())
        savedInstanceState.putString("newOprLng", binding.pillarLongitude?.text.toString())
        //declare values before saving the state
        super.onSaveInstanceState(savedInstanceState)
    }

    private fun getBasicInfo(basicInfo: BasicInfo) {
        binding.personalAccount.text = basicInfo.personalAccount
        binding.address.text = basicInfo.address
        binding.name.text = basicInfo.name
        // the name is the bold part; the number stays muted and regular
        val number = "№ $positionNumber · "
        binding.results.entryTitle.text = android.text.SpannableString(
            number + ua.POE.Task_abon.utils.CustomerSorting.shortName(basicInfo.name)
        ).apply {
            setSpan(android.text.style.ForegroundColorSpan(color(R.color.d_muted)), 0, number.length, 0)
            setSpan(android.text.style.StyleSpan(android.graphics.Typeface.BOLD), number.length, length, 0)
        }
        binding.counter.text = basicInfo.counter
        binding.meterPlace.text = basicInfo.counterPlace
        binding.meterPlace.visibility = if (basicInfo.counterPlace.isBlank()) GONE else VISIBLE
        binding.objRow.visibility = if (basicInfo.objectProperties.isBlank()) GONE else VISIBLE
        renderMarks(basicInfo.markCodes)
        binding.objectProperties!!.text = basicInfo.objectProperties
        // a bare "Оп." (no ТП, line or pole number in the task) reads as noise; say there is no data instead
        val other = basicInfo.other.trim()
        val noTp = other.isEmpty() || other == "Оп."
        binding.otherInfo.text = if (noTp) getString(R.string.no_tp_info) else other
        binding.otherInfo.setTextColor(color(if (noTp) R.color.d_muted else R.color.d_ink))
        binding.phoneNumber!!.text = basicInfo.phoneNumber
        Linkify.addLinks(binding.phoneNumber!!, Linkify.PHONE_NUMBERS)
        binding.phoneNumber!!.linksClickable = true

        if (basicInfo.identificationCode.isNotEmpty()) {
            binding.results.identCode.setText(basicInfo.identificationCode)
            binding.results.identCodeTv.visibility = GONE
            binding.results.identCode.visibility = GONE
        } else {
            binding.results.identCode.setText("")
            binding.results.identCodeTv.visibility = VISIBLE
            binding.results.identCode.visibility = VISIBLE
        }

        if (basicInfo.isPillarChecked) {
            binding.checkBoxOpr?.setBackgroundColor(
                ContextCompat.getColor(
                    requireContext(),
                    R.color.checked_color
                )
            )
        } else {
            binding.checkBoxOpr?.setBackgroundColor(
                ContextCompat.getColor(
                    requireContext(),
                    R.color.unchecked_color
                )
            )
        }
    }

    private fun updateView(tdHash: Map<String, String>) {
        // Switching to a block with fewer rows shrank the card, the page got shorter and the scroll
        // view jumped. Keep the tallest height this customer's card has had; reset for a new customer.
        val card = binding.infoCard
        val index = viewModel.customerIndex.value
        card.minimumHeight = if (index != infoCardCustomer) 0 else maxOf(card.minimumHeight, card.height)
        infoCardCustomer = index
        binding.infoTable.removeAllViews()
        var rows = 0
        tdHash.forEach { (key, value) ->
            if (key.isNotEmpty() && value.isNotBlank()) {
                createRow(key, value)
                rows++
            }
        }
        binding.infoEmpty.visibility = if (rows == 0) VISIBLE else GONE
    }

    @SuppressLint("InflateParams")
    private fun createRow(name: String, data: String) {
        val inflater = LayoutInflater.from(activity)
        val row: TableRow = inflater.inflate(R.layout.user_info_row, null) as TableRow
        val nameText: TextView = row.findViewById(R.id.name)
        nameText.text = name

        when (name) {
            "Телефон" -> {
                val text: TextView = row.findViewById(R.id.data)
                text.text = data
                Linkify.addLinks(text, Linkify.PHONE_NUMBERS)
                text.linksClickable = true
            }

            else -> {
                val text: TextView = row.findViewById(R.id.data)
                text.text = data
            }
        }
        binding.infoTable.addView(row)
    }

    override fun onDateSet(view: DatePicker?, year: Int, month: Int, dayOfMonth: Int) {
        calendar.set(Calendar.YEAR, year)
        calendar.set(Calendar.MONTH, month)
        calendar.set(Calendar.DAY_OF_MONTH, dayOfMonth)

        binding.results.date.text = dateFormat.format(calendar.time)
        binding.results.newDate.text = dateFormat.format(calendar.time)
    }

    private fun saveResult(selectCustomer: Boolean = saveAndNext, isNext: Boolean = true) {
        viewModel.saveResults(
            DataToSave(
                userIndex = viewModel.customerIndex.value,
                status = _status,//viewModel.statusSpinnerPosition.value
                sourceCode = viewModel.sourceSpinnerPositionCode.value,
                features = viewModel.selectedFeatureList.value,
                date = binding.results.newDate.text.toString(),
                zone1 = binding.results.newMeters1.text.toString(),
                zone2 = binding.results.newMeters2.text.toString(),
                zone3 = binding.results.newMeters3.text.toString(),
                note = binding.results.note.text.toString(),
                identificationCode = if (binding.results.identCode.visibility == VISIBLE
                    && binding.results.identCode.text.isNotEmpty()
                ) {
                    "${binding.results.identCode.text}*"
                } else {
                    binding.results.identCode.text.toString()
                },
                phoneNumber = binding.results.phone.text.toString(),
                lat = binding.lat.text.toString(),
                lng = binding.lng.text.toString(),
                isMainPhone = binding.results.checkBox.isChecked,
                photoUri = latestTmpUri?.takeIf { requireContext().contentResolver.hasPhoto(it) },
                pillarCheckedStatus = checkPillarStatus(),
                newPillar = binding.opr?.text.toString(),
                newPillarNote = binding.oprNote?.text.toString().replace("'", ""),
                newPillarLat = if (binding.pillarLatitude?.text.toString() == "0.0") {
                    ""
                } else {
                    binding.pillarLatitude?.text.toString()
                },
                newPillarLng = if (binding.pillarLongitude?.text.toString() == "0.0") {
                    ""
                } else {
                    binding.pillarLongitude?.text.toString()
                },
                selectCustomer = selectCustomer,
                isNext = isNext
            )
        )
    }

    private fun checkPillarStatus(): Int {
        val backgroundDrawable = binding.checkBoxOpr?.background
        val checkedColor = ContextCompat.getColor(requireContext(), R.color.checked_color)
        val backgroundColor = if (backgroundDrawable is ColorDrawable) {
            backgroundDrawable.color
        } else {
            ContextCompat.getColor(requireContext(), R.color.white)
        }

        return when {
            binding.checkBoxOpr?.isChecked == true -> if (backgroundColor != checkedColor) 0 else 1
            binding.opr?.text?.isEmpty() == true -> -2
            binding.opr?.text.toString() == viewModel.pillar.value -> 1
            else -> 2
        }
    }

    companion object {
        const val ZONE_COUNT_2 = 2
        const val RESULTS_BLOCK = "Результати"
        const val FEATURES_SHOWN = 3
        const val ZONE_COUNT_3 = 3
        const val EVERY_SECOND = 1000L
        const val EVERY_10M = 10f
        private const val THUMB_SIDE = 512
    }
}