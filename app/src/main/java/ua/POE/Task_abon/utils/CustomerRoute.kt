package ua.POE.Task_abon.utils

import ua.POE.Task_abon.presentation.model.CustomerMainData

/** What the walking order needs to know about a customer. */
interface RoutePoint {
    val id: Int
    val city: String
    /** Street name without the bracketed old name: "Човновий (Лодочний)" sorts as "Човновий". */
    val streetSort: String
    val house: String
    val apartment: String
    val tp: String
    val line: String
    val pole: String
}

/**
 * The orders the customer list walks in: by address (street, then house in natural order) or by
 * the network (ТП, line, pole). The list (D2) and the home screen's ticks and "continue" button (D1)
 * share them, so "next" means the same customer on both screens.
 */
object CustomerRoute {

    private val nat = CustomerSorting.natural

    val byAddress: Comparator<RoutePoint> = Comparator { a, b ->
        var r = nat.compare(a.city, b.city)
        if (r == 0) r = (if (a.streetSort.isEmpty()) 1 else 0) - (if (b.streetSort.isEmpty()) 1 else 0)
        if (r == 0) r = nat.compare(a.streetSort, b.streetSort)
        if (r == 0) r = nat.compare(a.house, b.house)
        if (r == 0) r = nat.compare(a.apartment, b.apartment)
        if (r == 0) r = a.id - b.id
        r
    }

    val byNetwork: Comparator<RoutePoint> = Comparator { a, b ->
        var r = (if (a.tp.isEmpty()) 1 else 0) - (if (b.tp.isEmpty()) 1 else 0)
        if (r == 0) r = nat.compare(a.tp, b.tp)
        if (r == 0) r = nat.compare(a.line, b.line)
        if (r == 0) r = nat.compare(a.pole, b.pole)
        if (r == 0) r = byAddress.compare(a, b)
        r
    }

    /** A plain route point for a customer (the list builds its own, richer one). */
    fun point(c: CustomerMainData): RoutePoint = object : RoutePoint {
        override val id = c.id
        override val city = CustomerSorting.city(c)
        override val streetSort = CustomerSorting.streetName(c).replace(Regex("\\(.*?\\)"), "").trim()
        override val house = CustomerSorting.house(c)
        override val apartment = CustomerSorting.apartment(c)
        override val tp = CustomerSorting.tp(c)
        override val line = CustomerSorting.line(c)
        override val pole = CustomerSorting.pole(c)
    }

    /** Where the customer list keeps the sort switch per task (TaskDetailViewModel). */
    const val PREFS = "customer_list"
    fun sortKey(taskId: Int) = "sort_mode_$taskId"
}
