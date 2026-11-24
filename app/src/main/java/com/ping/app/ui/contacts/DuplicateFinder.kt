package com.ping.app.ui.contacts

import com.ping.app.model.Contact

/** Why cards were judged to be one person; the declared order is also the matching priority. */
enum class DuplicateReason {
    PHONE,
    EMAIL,
    NAME,
    SOCIAL,
}

/**
 * Cards that look like the same person. [contacts] holds the suggested survivor first, then the
 * rest by id; [key] comes from the sorted ids, so it stays the same across recomputations and
 * reorderings of the same set.
 */
data class DuplicateGroup(
    val key: String,
    val reason: DuplicateReason,
    val contacts: List<Contact>,
) {
    val keep: Contact get() = contacts.first()

    val duplicates: List<Contact> get() = contacts.drop(1)
}

/**
 * Groups cards that are the same person by a shared, non-blank value: a normalized phone, an
 * email ignoring case, a normalized name plus one other shared field, or a normalized social
 * handle. A name alone never groups, blanks never match, and groups that overlap are merged.
 * The result is sorted by [DuplicateGroup.key], so the same input always gives the same output.
 */
fun findDuplicates(contacts: List<Contact>): List<DuplicateGroup> {
    if (contacts.size < 2) return emptyList()
    val links = mutableListOf<Link>()
    for (i in contacts.indices) {
        for (j in i + 1 until contacts.size) {
            val reason = matchReason(contacts[i], contacts[j]) ?: continue
            links += Link(i, j, reason)
        }
    }
    if (links.isEmpty()) return emptyList()

    val parent = IntArray(contacts.size) { it }

    fun root(index: Int): Int {
        var r = index
        while (parent[r] != r) r = parent[r]
        var walk = index
        while (parent[walk] != r) {
            val next = parent[walk]
            parent[walk] = r
            walk = next
        }
        return r
    }
    links.forEach { link ->
        val a = root(link.a)
        val b = root(link.b)
        if (a != b) parent[maxOf(a, b)] = minOf(a, b)
    }

    val members = contacts.indices.groupBy { root(it) }
    return members
        .filterValues { it.size > 1 }
        .map { (rootIndex, indexes) ->
            val reason =
                links
                    .filter { root(it.a) == rootIndex && root(it.b) == rootIndex }
                    .minByOrNull { it.reason.ordinal }!!
                    .reason
            val keep =
                indexes
                    .map { contacts[it] }
                    .sortedWith(
                        compareByDescending<Contact> { filledFields(it) }
                            .thenBy { it.receivedAt }
                            .thenBy { it.id },
                    ).first()
            val rest = indexes.map { contacts[it] }.filter { it.id != keep.id }.sortedBy { it.id }
            DuplicateGroup(
                key = (rest + keep).map { it.id }.sorted().joinToString("|"),
                reason = reason,
                contacts = listOf(keep) + rest,
            )
        }.sortedBy { it.key }
}

private data class Link(
    val a: Int,
    val b: Int,
    val reason: DuplicateReason,
)

private fun matchReason(
    a: Contact,
    b: Contact,
): DuplicateReason? =
    when {
        sameValue(phone(a.phone), phone(b.phone)) -> DuplicateReason.PHONE
        sameValue(email(a.email), email(b.email)) -> DuplicateReason.EMAIL
        sameValue(name(a.displayName), name(b.displayName)) && sharesOtherField(a, b) -> DuplicateReason.NAME
        sameValue(social(a.social), social(b.social)) -> DuplicateReason.SOCIAL
        else -> null
    }

/** At least one non-blank field other than the name, equal after its own normalization. */
private fun sharesOtherField(
    a: Contact,
    b: Contact,
): Boolean =
    sameValue(phone(a.phone), phone(b.phone)) ||
        sameValue(email(a.email), email(b.email)) ||
        sameValue(social(a.social), social(b.social)) ||
        sameValue(text(a.note), text(b.note)) ||
        sameValue(text(a.memo), text(b.memo))

private fun sameValue(
    a: String,
    b: String,
): Boolean = a.isNotEmpty() && a == b

private fun filledFields(contact: Contact): Int =
    listOf(contact.displayName, contact.phone, contact.email, contact.social, contact.note, contact.memo)
        .count { it.isNotBlank() }

/** Spaces, dashes, parentheses and a leading plus are how the same number gets written. */
internal fun phone(value: String): String =
    value
        .filterNot { it == ' ' || it == '-' || it == '(' || it == ')' }
        .removePrefix("+")

internal fun email(value: String): String = value.trim().lowercase()

internal fun name(value: String): String = value.trim().lowercase().replace(Regex("\\s+"), " ")

/** "https://www.Instagram.com/ada/" and "@ada" are the same handle. */
internal fun social(value: String): String {
    val trimmed =
        value
            .trim()
            .lowercase()
            .removePrefix("https://")
            .removePrefix("http://")
            .removePrefix("www.")
    val lastSegment = trimmed.trimEnd('/').substringAfterLast('/')
    return lastSegment.removePrefix("@")
}

private fun text(value: String): String = value.trim().lowercase()

/**
 * Labels for the "merged from" lines [merge] writes into the note and memo. Pass a translated
 * copy from the UI; the defaults keep the pure function usable from tests and logs.
 */
data class MergeLabels(
    val mergedFrom: String = "merged from",
    val name: String = "name",
    val phone: String = "phone",
    val email: String = "email",
    val social: String = "social",
    val note: String = "note",
    val memo: String = "memo",
)

/**
 * The card that replaces [group] when [keep] survives. The survivor's values stay; blanks are
 * filled from the duplicates. A differing value never disappears: it becomes a "merged from"
 * line in the note (or memo), and added notes and memos are attributed the same way.
 */
fun merge(
    group: DuplicateGroup,
    keep: Contact,
    labels: MergeLabels = MergeLabels(),
): Contact {
    val others = group.contacts.filter { it.id != keep.id }
    if (others.isEmpty()) return keep
    val lines = mutableListOf<String>()

    fun who(contact: Contact): String =
        contact.displayName
            .ifBlank { contact.email }
            .ifBlank { contact.phone }
            .ifBlank { contact.social }
            .ifBlank { contact.id }

    fun fill(
        current: String,
        incoming: String,
        fieldLabel: String,
        from: Contact,
        normalize: (String) -> String = ::text,
    ): String =
        when {
            incoming.isBlank() -> current
            current.isBlank() -> incoming.trim()
            normalize(current) == normalize(incoming) -> current
            else -> {
                lines += "${labels.mergedFrom} ${who(from)}: $fieldLabel ${incoming.trim()}"
                current
            }
        }

    var displayName = keep.displayName
    var phoneValue = keep.phone
    var emailValue = keep.email
    var socialValue = keep.social
    var note = keep.note
    var memo = keep.memo
    for (other in others) {
        displayName = fill(displayName, other.displayName, labels.name, other) { name(it) }
        phoneValue = fill(phoneValue, other.phone, labels.phone, other, ::phone)
        emailValue = fill(emailValue, other.email, labels.email, other, ::email)
        socialValue = fill(socialValue, other.social, labels.social, other, ::social)
        note =
            when {
                other.note.isBlank() -> note
                note.isBlank() -> other.note.trim()
                note.contains(other.note.trim(), ignoreCase = true) -> note
                else -> {
                    val line = "${labels.mergedFrom} ${who(other)}: ${labels.note} ${other.note.trim()}"
                    if (note.isBlank()) line else note.trimEnd() + "\n" + line
                }
            }
        memo =
            when {
                other.memo.isBlank() -> memo
                memo.isBlank() -> other.memo.trim()
                memo.contains(other.memo.trim(), ignoreCase = true) -> memo
                else -> {
                    val line = "${labels.mergedFrom} ${who(other)}: ${labels.memo} ${other.memo.trim()}"
                    memo.trimEnd() + "\n" + line
                }
            }
    }
    if (lines.isNotEmpty()) {
        val recorded = lines.joinToString("\n")
        note = if (note.isBlank()) recorded else note.trimEnd() + "\n" + recorded
    }
    return keep.copy(
        displayName = displayName,
        phone = phoneValue,
        email = emailValue,
        social = socialValue,
        note = note,
        memo = memo,
        isFavorite = keep.isFavorite || others.any { it.isFavorite },
    )
}
