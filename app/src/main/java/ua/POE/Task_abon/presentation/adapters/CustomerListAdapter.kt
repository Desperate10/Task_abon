package ua.POE.Task_abon.presentation.adapters

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import ua.POE.Task_abon.R
import ua.POE.Task_abon.databinding.ItemCustomerBinding
import ua.POE.Task_abon.databinding.ItemCustomerHeaderBinding
import ua.POE.Task_abon.presentation.model.CustomerListItem
import ua.POE.Task_abon.presentation.model.CustomerRow
import ua.POE.Task_abon.presentation.model.HeaderIcon

/**
 * RecyclerViewAdapter for the customer list on TaskDetailFragment (design D):
 * a white card per group (street / pole / "не вдалося"), a header with progress,
 * and rows with house badge, name, details and mark stickers.
 * */
class CustomerListAdapter(
    private val context: Context,
) : ListAdapter<CustomerListItem, RecyclerView.ViewHolder>(CustomerListDiffUtil) {

    var onCustomerClickListener: OnCustomerClickListener? = null

    private val density = context.resources.displayMetrics.density
    private fun dp(v: Int) = (v * density).toInt()

    override fun getItemViewType(position: Int): Int = when (getItem(position)) {
        is CustomerListItem.Header -> TYPE_HEADER
        is CustomerListItem.Customer -> TYPE_CUSTOMER
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == TYPE_HEADER) {
            CustomerHeaderViewHolder(ItemCustomerHeaderBinding.inflate(inflater, parent, false))
        } else {
            CustomerListViewHolder(ItemCustomerBinding.inflate(inflater, parent, false)).also { holder ->
                holder.binding.rowContent.setOnClickListener {
                    val pos = holder.adapterPosition
                    if (pos != RecyclerView.NO_POSITION) {
                        (getItem(pos) as? CustomerListItem.Customer)?.let {
                            onCustomerClickListener?.onCustomerClick(it.row)
                        }
                    }
                }
            }
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val item = getItem(position)) {
            is CustomerListItem.Header -> bindHeader(holder as CustomerHeaderViewHolder, item, position)
            is CustomerListItem.Customer -> bindCustomer(holder as CustomerListViewHolder, item)
        }
    }

    private fun bindHeader(holder: CustomerHeaderViewHolder, item: CustomerListItem.Header, position: Int) {
        with(holder.binding) {
            (root.layoutParams as RecyclerView.LayoutParams).topMargin = if (position == 0) dp(4) else dp(14)
            headerTitle.text = item.title
            headerCount.text = item.right
            if (item.progress == null) {
                headerProgress.visibility = View.GONE
            } else {
                headerProgress.visibility = View.VISIBLE
                headerProgress.progress = item.progress
            }
            when (item.icon) {
                HeaderIcon.STREET -> {
                    headerIcon.setImageResource(R.drawable.d_ic_pin)
                    headerIcon.setBackgroundResource(R.drawable.d_bg_circle_lavender)
                }
                HeaderIcon.POLE -> {
                    headerIcon.setImageResource(R.drawable.d_ic_bolt)
                    headerIcon.setBackgroundResource(R.drawable.d_bg_circle_lavender)
                }
                HeaderIcon.WARN -> {
                    headerIcon.setImageResource(R.drawable.d_ic_warn)
                    headerIcon.setBackgroundResource(R.drawable.d_bg_circle_warn)
                }
            }
        }
    }

    private fun bindCustomer(holder: CustomerListViewHolder, item: CustomerListItem.Customer) {
        val row = item.row
        with(holder.binding) {
            root.setBackgroundResource(if (item.isLastInGroup) R.drawable.d_bg_card_bottom else R.drawable.d_bg_card_mid)
            root.setPadding(root.paddingLeft, 0, root.paddingRight, if (item.isLastInGroup) dp(4) else 0)

            name.text = row.name
            details.text = row.details
            account.text = row.account
            account.visibility = if (row.account.isEmpty()) View.GONE else View.VISIBLE
            nextTag.visibility = if (row.isNext) View.VISIBLE else View.GONE

            // badge: green tick for done, otherwise the house number (dark for "next")
            if (row.isDone) {
                doneBadge.visibility = View.VISIBLE
                houseBadge.visibility = View.INVISIBLE
                rowContent.alpha = 0.7f
            } else {
                doneBadge.visibility = View.GONE
                houseBadge.visibility = View.VISIBLE
                rowContent.alpha = 1f
                houseBadge.text = row.houseBadge
                houseBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, when {
                    row.houseBadge.length <= 3 -> 15f
                    row.houseBadge.length == 4 -> 12f
                    else -> 10f
                })
                houseBadge.setBackgroundResource(if (row.isNext) R.drawable.d_bg_house_next else R.drawable.d_bg_house)
                houseBadge.setTextColor(ContextCompat.getColor(context, if (row.isNext) R.color.d_surface else R.color.d_ink))
            }
            warnDot.visibility = if (row.isFailed) View.VISIBLE else View.GONE

            rowContent.contentDescription = buildString {
                append(row.name).append(", ").append(row.details)
                if (row.isDone) append(", ").append(context.getString(R.string.done))
                if (row.isFailed) append(", ").append(context.getString(R.string.failed_short))
            }

            bindStickers(stickers, row)
        }
    }

    private fun bindStickers(group: ViewGroup, row: CustomerRow) {
        group.removeAllViews()
        row.failReason?.takeIf { it.isNotBlank() }?.let { group.addView(reasonView(it)) }
        val shown = row.marks.take(MAX_STICKERS)
        shown.forEachIndexed { i, mark ->
            group.addView(stickerView(mark.label, mark.color, if (i % 2 == 0) -2f else 2f))
        }
        val extra = row.marks.size - shown.size
        if (extra > 0) group.addView(stickerView("+$extra", Color.WHITE, 0f))
        group.visibility = if (group.childCount == 0) View.GONE else View.VISIBLE
    }

    private fun stickerView(text: String, color: Int, rotation: Float): TextView =
        TextView(context).apply {
            this.text = text.uppercase()
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            letterSpacing = 0.04f
            setTextColor(ContextCompat.getColor(context, R.color.d_ink))
            setPadding(dp(7), dp(3), dp(7), dp(3))
            background = GradientDrawable().apply {
                setColor(color)
                cornerRadius = dp(8).toFloat()
                setStroke(dp(1) + dp(1) / 2, ContextCompat.getColor(context, R.color.d_ink))
            }
            this.rotation = rotation
            maxLines = 1
        }

    private fun reasonView(text: String): TextView =
        TextView(context).apply {
            this.text = text
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(ContextCompat.getColor(context, R.color.d_reason_fg))
            setPadding(dp(8), dp(4), dp(8), dp(4))
            setBackgroundResource(R.drawable.d_bg_reason)
            maxLines = 1
        }

    interface OnCustomerClickListener {
        fun onCustomerClick(customer: CustomerRow)
    }

    companion object {
        private const val TYPE_HEADER = 0
        private const val TYPE_CUSTOMER = 1
        private const val MAX_STICKERS = 2
    }
}
