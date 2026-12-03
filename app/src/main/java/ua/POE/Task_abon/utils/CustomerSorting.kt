package ua.POE.Task_abon.utils

import android.graphics.Color
import ua.POE.Task_abon.presentation.model.CustomerMainData
import ua.POE.Task_abon.presentation.model.Icons
import ua.POE.Task_abon.presentation.model.Mark
import java.text.Collator
import java.util.Locale

/**
 * Helpers for the customer list: street / house parsing, natural order (2, 9, 10, 12а),
 * and short sticker labels for the icons.txt marks.
 */
object CustomerSorting {

    private val collator: Collator = Collator.getInstance(Locale("uk", "UA")).apply {
        strength = Collator.SECONDARY
    }

    private val tokenRegex = Regex("\\d+|\\D+")

    /** Natural comparison: digit runs compare as numbers, text runs with the Ukrainian collator. */
    val natural: Comparator<String> = Comparator { a, b ->
        val ta = tokenRegex.findAll(a.trim()).map { it.value }.toList()
        val tb = tokenRegex.findAll(b.trim()).map { it.value }.toList()
        val n = minOf(ta.size, tb.size)
        for (i in 0 until n) {
            val x = ta[i]
            val y = tb[i]
            val xd = x[0].isDigit()
            val yd = y[0].isDigit()
            val c = when {
                xd && yd -> {
                    val bx = x.trimStart('0').ifEmpty { "0" }
                    val by = y.trimStart('0').ifEmpty { "0" }
                    if (bx.length != by.length) bx.length - by.length else bx.compareTo(by)
                }
                xd -> -1
                yd -> 1
                else -> collator.compare(x.trim(), y.trim())
            }
            if (c != 0) return@Comparator c
        }
        ta.size - tb.size
    }

    private val streetTypeShort = mapOf(
        "вулиця" to "вул.", "провулок" to "пров.", "проспект" to "просп.",
        "площа" to "пл.", "бульвар" to "бул.", "проїзд" to "проїзд", "тупик" to "туп.",
        "шосе" to "шосе", "майдан" to "майдан", "узвіз" to "узвіз", "селище" to "сел.",
        "мікрорайон" to "мкр.", "квартал" to "кв-л",
    )

    private fun addressParts(c: CustomerMainData): List<String> =
        c.address.orEmpty().split(",").map { it.trim() }.filter { it.isNotEmpty() }

    private val streetPrefix = Regex(
        "^(вулиця|вул\\.?|провулок|пров\\.?|проспект|просп\\.?|площа|пл\\.|бульвар|бул\\.?|тупик|туп\\.|" +
            "шосе|майдан|узвіз|проїзд|мікрорайон|мкр\\.?|квартал|кв-л)(\\s|$)",
        RegexOption.IGNORE_CASE
    )
    private val housePrefix = Regex("^(буд\\.?|будинок)\\s*", RegexOption.IGNORE_CASE)
    private val aptPrefix = Regex("^(кв\\.|квартира)\\s*", RegexOption.IGNORE_CASE)

    /** Parsed from Adress when the task has no Street / House columns (e.g. legal entities). */
    private data class ParsedAddress(val streetType: String, val street: String, val house: String, val apartment: String)

    private fun parse(c: CustomerMainData): ParsedAddress {
        val parts = addressParts(c)
        val houseIdx = parts.indexOfFirst { housePrefix.containsMatchIn(it) }
        val streetIdx = parts.indexOfFirst { streetPrefix.containsMatchIn(it) }
            .let { if (it >= 0) it else if (houseIdx > 0) houseIdx - 1 else -1 }
        val streetPart = if (streetIdx >= 0) parts[streetIdx] else ""
        val m = streetPrefix.find(streetPart)
        val type = m?.groupValues?.get(1).orEmpty()
        val name = if (m != null) streetPart.substring(m.range.last + 1).trim() else streetPart
        val house = if (houseIdx >= 0) parts[houseIdx].replace(housePrefix, "").trim() else ""
        val apt = parts.firstOrNull { aptPrefix.containsMatchIn(it) }?.replace(aptPrefix, "")?.trim().orEmpty()
        return ParsedAddress(type, name, house, apt)
    }

    private fun shortType(type: String): String {
        val t = type.trim().lowercase().removeSuffix(".")
        return streetTypeShort[t] ?: streetTypeShort.entries.firstOrNull { it.value.removeSuffix(".") == t }?.value ?: type.trim()
    }

    /** Street name without type, used for sorting ("Полтавська"). */
    fun streetName(c: CustomerMainData): String {
        val s = c.street?.trim().orEmpty()
        return if (s.isNotEmpty()) s else parse(c).street
    }

    /** Street label with short type ("вул. Полтавська"). */
    fun streetLabel(c: CustomerMainData): String {
        val name = c.street?.trim().orEmpty()
        val type: String
        val street: String
        if (name.isNotEmpty()) {
            type = c.streetType.orEmpty()
            street = name
        } else {
            val p = parse(c)
            type = p.streetType
            street = p.street
        }
        if (street.isEmpty()) return ""
        val short = shortType(type)
        return if (short.isEmpty()) street else "$short $street"
    }

    fun city(c: CustomerMainData): String = c.city?.trim().orEmpty()

    fun house(c: CustomerMainData): String {
        val h = c.house?.trim().orEmpty()
        return if (h.isNotEmpty()) h else parse(c).house
    }

    fun apartment(c: CustomerMainData): String {
        val a = c.apartment?.trim().orEmpty().ifEmpty { if (c.street.isNullOrBlank()) parse(c).apartment else "" }
        return if (a.isEmpty() || a == house(c)) "" else a
    }

    fun tp(c: CustomerMainData): String {
        val tp = c.tp?.trim().orEmpty()
        if (tp.isNotEmpty()) return tp
        val parts = c.fider.orEmpty().split("/").map { it.trim() }.filter { it.isNotEmpty() }
        return if (parts.size >= 2) parts[parts.size - 2] else ""
    }

    fun line(c: CustomerMainData): String {
        val l = c.line?.trim().orEmpty()
        if (l.isNotEmpty()) return l
        val parts = c.fider.orEmpty().split("/").map { it.trim() }.filter { it.isNotEmpty() }
        return if (parts.size >= 2) parts.last() else ""
    }

    fun pole(c: CustomerMainData): String = c.opora?.trim().orEmpty()

    /** "Гончаренко Ірина Петрівна" -> "Гончаренко І. П." */
    fun shortName(full: String): String {
        val p = full.trim().split(Regex("\\s+"))
        if (p.size < 2) return full.trim()
        // "Бородай К.Л." already has its initials: keep them
        return p[0] + " " + p.drop(1).joinToString(" ") { if (it.contains('.')) it else it.take(1) + "." }
    }

    private val shortLabels = mapOf(
        "00" to "Покази дистанційно", "0" to "Покази дистанційно",
        "1" to "Акти", "2" to "Без показів 6 міс", "3" to "Пробл. фідер",
        "4" to "Відключений", "5" to "Спож. після відкл.", "6" to "Нуль 3 міс",
        "7" to "Якість е/е", "8" to "Боржник", "9" to "Опалення", "10" to "ТНЖ",
        "11" to "Без ІМП", "12" to "Поруш. об'єкта", "13" to "Повт. відкл.",
        "14" to "Без тел.", "15" to "Сонячні", "16" to "Неповна адреса",
        "17" to "Без договору", "18" to "Без ВАП", "19" to "Номінал ВАП",
        "20" to "Абонкнижка", "21" to "Працівник ПОЕ", "22" to "О/р на закриття",
        "23" to "Мешканці 2022", "24" to "Є вказівка", "25" to "Без ІД коду",
        "27" to "Ліч. протерм.",
    )

    private val orange = Color.parseColor("#FFB27A")
    private val lavender = Color.parseColor("#C3B2FF")
    private val blue = Color.parseColor("#9ED4FF")
    private val pink = Color.parseColor("#FFA6D2")

    /** All icon codes of a customer ("8/9" on the account + "27" on the meter). */
    fun markCodes(c: CustomerMainData): Set<String> =
        listOfNotNull(c.iconsAccount, c.iconsCounter)
            .flatMap { it.split("/", "\\", ",", " ") }
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()

    /** One sticker for a single code (used by the search screen). */
    fun mark(icons: List<Icons>, code: String): Mark? = marks(icons, code).firstOrNull()

    /** Turns "8/9" + "27" icon codes into stickers, most important (priority 1) first. */
    fun marks(icons: List<Icons>, vararg codes: String?): List<Mark> {
        val ids = codes.filterNotNull()
            .flatMap { it.split("/", "\\", ",", " ") }
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
        return ids.mapNotNull { id -> icons.firstOrNull { it.id == id } }
            .sortedBy { it.priority?.toIntOrNull() ?: 9 }
            .map { icon ->
                val label = shortLabels[icon.id]
                    ?: icon.hint?.takeIf { it.isNotBlank() }?.let { if (it.length > 18) it.take(17) + "…" else it }
                    ?: ""
                val color = when {
                    icon.id == "27" -> pink
                    icon.priority == "1" || icon.id == "8" -> orange
                    icon.priority == "2" -> lavender
                    else -> blue
                }
                Mark("${getEmojiByUnicode(icon.emoji)} $label".trim(), color)
            }
    }
}
