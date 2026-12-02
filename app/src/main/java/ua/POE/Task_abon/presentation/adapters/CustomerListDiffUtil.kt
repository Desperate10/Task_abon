package ua.POE.Task_abon.presentation.adapters

import androidx.recyclerview.widget.DiffUtil
import ua.POE.Task_abon.presentation.model.CustomerListItem

object CustomerListDiffUtil : DiffUtil.ItemCallback<CustomerListItem>() {

    override fun areItemsTheSame(oldItem: CustomerListItem, newItem: CustomerListItem): Boolean =
        oldItem.key == newItem.key

    override fun areContentsTheSame(oldItem: CustomerListItem, newItem: CustomerListItem): Boolean =
        oldItem == newItem
}
