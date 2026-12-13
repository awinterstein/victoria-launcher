// SPDX-License-Identifier: GPL-3.0-or-later
package dev.victorialauncher.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * A shortcut pinned the way Android 7.1 and older apps do it: not an object the system keeps,
 * but a broadcast carrying an Intent, a name and a picture, for the launcher to remember
 * itself. Nothing is behind it that can say it has gone, so it is only ever as good as the
 * Intent it was handed.
 *
 * Kept free of Android types so the rules about what may be stored can run on the JVM.
 */
data class LegacyShortcut(
    val id: String,
    val label: String,
    /** The Intent as `Intent.toUri(URI_INTENT_SCHEME)`: primitives only, no flags worth keeping. */
    val uri: String,
    /** The package the Intent opened when it was added, to name it and to notice its removal. */
    val packageName: String,
)

object LegacyShortcuts {
    /** The most this launcher will hold, so one app sending in a loop cannot fill the disk. */
    const val MAX_COUNT = 100

    /** The longest name kept. A label is one line under an icon; more than this is never read. */
    const val MAX_LABEL_LENGTH = 80

    /** The longest Intent URI kept, which no real shortcut comes near. */
    const val MAX_URI_LENGTH = 4096

    /** Pixels along a side that a stored picture is scaled down to, and the cap on what is read. */
    const val ICON_PX = 192

    /**
     * A name safe to show and to store: one line, trimmed and cut short. Favorites are one
     * newline-joined string (CR-4), so a control character is removed here rather than trusted.
     * Null when nothing readable is left.
     */
    fun cleanLabel(raw: String?): String? {
        val cleaned = raw.orEmpty()
            .map { if (Character.isISOControl(it)) ' ' else it }
            .joinToString("")
            .trim()
            .replace(Regex("\\s+"), " ")
            .take(MAX_LABEL_LENGTH)
            .trim()
        return cleaned.ifEmpty { null }
    }

    /**
     * What an Intent has that decides whether it may be launched on a stranger's behalf. Plain
     * values so the decision is testable without Android.
     */
    data class IntentFacts(
        val hasSelector: Boolean,
        val hasClipData: Boolean,
        val flags: Int,
        val hasActionOrComponent: Boolean,
        val targetsThisApp: Boolean,
    )

    /** `FLAG_GRANT_READ_URI_PERMISSION`, `WRITE`, `PERSISTABLE` and `PREFIX`: 0x1, 0x2, 0x40, 0x80. */
    private const val GRANT_FLAGS = 0x1 or 0x2 or 0x40 or 0x80

    /**
     * Whether an Intent from another app may be kept.
     *
     * Anything that would hand the sender more than a plain start is refused: a selector or clip
     * data (a second Intent or URIs travelling inside this one), and any flag that grants access
     * to a URI. The launcher would be starting it with its own identity, and a URI grant from
     * here is exactly the leverage a shortcut has no business carrying. Nor one aimed back at
     * this app, whose own screens are not for another app to open.
     */
    fun isAcceptable(facts: IntentFacts): Boolean =
        !facts.hasSelector &&
            !facts.hasClipData &&
            facts.flags and GRANT_FLAGS == 0 &&
            facts.hasActionOrComponent &&
            !facts.targetsThisApp

    internal fun toJson(list: List<LegacyShortcut>): String {
        val array = JSONArray()
        list.forEach {
            array.put(
                JSONObject()
                    .put("id", it.id)
                    .put("label", it.label)
                    .put("uri", it.uri)
                    .put("pkg", it.packageName),
            )
        }
        return array.toString()
    }

    /** Whatever of the file can be read; one bad entry does not take the rest with it. */
    internal fun fromJson(json: String?): List<LegacyShortcut> {
        if (json.isNullOrBlank()) return emptyList()
        val array = runCatching { JSONArray(json) }.getOrNull() ?: return emptyList()
        return (0 until array.length()).mapNotNull { i ->
            runCatching {
                val o = array.getJSONObject(i)
                val id = o.getString("id")
                if (!isSafeId(id)) return@runCatching null
                LegacyShortcut(
                    id = id,
                    label = cleanLabel(o.getString("label")) ?: return@runCatching null,
                    uri = o.getString("uri").takeIf { it.length <= MAX_URI_LENGTH } ?: return@runCatching null,
                    packageName = o.getString("pkg"),
                )
            }.getOrNull()
        }.take(MAX_COUNT)
    }

    /** An id is used as a file name and inside a key, so it is only ever letters, digits and dashes. */
    fun isSafeId(id: String): Boolean = id.length in 1..64 && id.all { it.isLetterOrDigit() || it == '-' }
}
