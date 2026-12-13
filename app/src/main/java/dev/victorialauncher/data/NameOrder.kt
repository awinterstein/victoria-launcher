// SPDX-License-Identifier: GPL-3.0-or-later
package dev.victorialauncher.data

import java.text.Collator

/**
 * How names are put in order: the way the phone's language does it, not by character code.
 *
 * Comparing lowercased text sends every accented name to the end of its section, so "Émile"
 * landed after "Zebra". A collator files it beside "Emile" instead, and in Swedish or German
 * puts Ö and Ä where a reader of those languages looks for them. Looked up on each sort rather
 * than kept, so a change of language is followed without a restart.
 */
fun nameOrder(): Comparator<String> {
    val collator = Collator.getInstance()
    return Comparator { a, b -> collator.compare(a, b) }
}

/** Orders by a name taken from each item, with [nameOrder]. */
fun <T> byName(name: (T) -> String): Comparator<T> {
    val order = nameOrder()
    return Comparator { a, b -> order.compare(name(a), name(b)) }
}

/** The same as [byName] for a tie-break after another comparison. */
fun <T> Comparator<T>.thenByName(name: (T) -> String): Comparator<T> = thenComparing(byName(name))
