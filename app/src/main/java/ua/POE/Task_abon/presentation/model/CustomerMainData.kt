package ua.POE.Task_abon.presentation.model

import androidx.room.ColumnInfo

/**
 *Model to hold main user data showing in TaskDetailFragment
 * Address and network columns (Street, House, tp, fider...) may be missing in older task files,
 * so they are nullable and the list falls back to parsing Adress / fiderpach.
 * */
data class CustomerMainData(val number : Int,
                            @ColumnInfo(name = "_id")val id : Int,
                            val num : Int,
                            @ColumnInfo(name = "Numbpers")val numbpers : String?,
                            val family : String?,
                            @ColumnInfo(name = "Adress") val address : String?,
                            @ColumnInfo(name = "Counter_numb") val counterNumb : String?,
                            @ColumnInfo(name = "fiderpach") val fider : String?,
                            @ColumnInfo(name = "opora") val opora : String?,
                            @ColumnInfo(name = "icons_account") val iconsAccount: String?,
                            @ColumnInfo(name = "icons_counter") val iconsCounter: String?,
                            @ColumnInfo(name = "IsDone") val done: String?,
                            @ColumnInfo(name = "City") val city: String? = null,
                            @ColumnInfo(name = "Street_type") val streetType: String? = null,
                            @ColumnInfo(name = "Street") val street: String? = null,
                            @ColumnInfo(name = "House") val house: String? = null,
                            @ColumnInfo(name = "Apartment") val apartment: String? = null,
                            @ColumnInfo(name = "tp") val tp: String? = null,
                            @ColumnInfo(name = "fider") val line: String? = null)
