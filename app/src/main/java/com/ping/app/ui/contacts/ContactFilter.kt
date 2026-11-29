package com.ping.app.ui.contacts

import com.ping.app.model.Contact
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/** What the chips above the list narrow to; the text query still applies on top. */
enum class ContactFilterKind {
    ALL,
    FAVOURITES,
    MEMO,
    THIS_MONTH,
}

/**
 * Case-insensitive match on name, phone, email, social, note and memo, plus a swap time:
 * a date ("2026-11-24"), a month ("2026-11"), a year ("2026"), or today/yesterday/this week.
 * Every whitespace-separated term must match, so "ada 2026-11" finds the card swapped then.
 * Favourites sort first, then newest.
 */
fun filterContacts(
    all: List<Contact>,
    query: String,
    kind: ContactFilterKind = ContactFilterKind.ALL,
    now: Long = System.currentTimeMillis(),
    zone: ZoneId = ZoneId.systemDefault(),
): List<Contact> {
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    val terms =
        query
            .trim()
            .lowercase()
            .replace("this week", "week")
            .replace("this month", "month")
            .replace("this year", "year")
            .split(' ')
            .filter { it.isNotEmpty() }
    val hits =
        all.filter { contact ->
            kind.accepts(contact, today, zone) &&
                terms.all { term -> matchesField(contact, term) || swapTimeMatches(contact.date(zone), term, today) }
        }
    return hits.sortedWith(compareByDescending<Contact> { it.isFavorite }.thenByDescending { it.receivedAt })
}

private fun ContactFilterKind.accepts(
    contact: Contact,
    today: LocalDate,
    zone: ZoneId,
): Boolean =
    when (this) {
        ContactFilterKind.ALL -> true
        ContactFilterKind.FAVOURITES -> contact.isFavorite
        ContactFilterKind.MEMO -> contact.memo.isNotBlank()
        ContactFilterKind.THIS_MONTH -> {
            val day = contact.date(zone)
            day.year == today.year && day.month == today.month
        }
    }

private fun matchesField(
    contact: Contact,
    term: String,
): Boolean =
    listOf(contact.displayName, contact.phone, contact.email, contact.social, contact.note, contact.memo)
        .any { it.contains(term, ignoreCase = true) }

private fun Contact.date(zone: ZoneId): LocalDate = Instant.ofEpochMilli(receivedAt).atZone(zone).toLocalDate()

/** A swap-time term, not a text term. False for anything that is not one, so text matching wins. */
internal fun swapTimeMatches(
    date: LocalDate,
    term: String,
    today: LocalDate,
): Boolean {
    val startOfWeek = today.minusDays(6)
    return when {
        term == "today" -> date == today
        term == "yesterday" -> date == today.minusDays(1)
        term == "week" || term == "this week" -> !date.isBefore(startOfWeek) && !date.isAfter(today)
        term == "month" || term == "this month" -> date.year == today.year && date.month == today.month
        term == "year" || term == "this year" -> date.year == today.year
        ISO_MONTH.matches(
            term,
        ) -> parse { YearMonth.parse(term).let { it.year == date.year && it.month == date.month } }
        ISO_DAY.matches(term) -> parse { LocalDate.parse(term) == date }
        YEAR.matches(term) -> parse { term.toInt() == date.year }
        else -> false
    }
}

private fun parse(read: () -> Boolean): Boolean = runCatching(read).getOrDefault(false)

private val ISO_DAY = Regex("""^\d{4}-\d{2}-\d{2}$""")
private val ISO_MONTH = Regex("""^\d{4}-\d{2}$""")
private val YEAR = Regex("""^\d{4}$""")
