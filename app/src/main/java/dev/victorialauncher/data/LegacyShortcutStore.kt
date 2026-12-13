// SPDX-License-Identifier: GPL-3.0-or-later
package dev.victorialauncher.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import java.util.UUID

/**
 * The shortcuts kept on behalf of apps that pinned them the Android 7.1 way (see
 * [LegacyShortcut]): a small JSON file for the records and one PNG per picture, in the app's
 * own storage, so nothing here is readable by another app.
 *
 * Read and written whole, under one lock, because there are at most [LegacyShortcuts.MAX_COUNT]
 * and they change only when someone taps Add or Remove.
 */
class LegacyShortcutStore(context: Context) {
    private val dir = File(context.filesDir, "legacy-shortcuts")
    private val file = File(dir, "shortcuts.json")
    private val lock = Any()

    fun all(): List<LegacyShortcut> = synchronized(lock) { read() }

    /**
     * Keeps a shortcut and returns it, or the one already kept for the same Intent and name, so
     * an app that pins on every start adds itself once. Null when the limit is reached.
     */
    fun add(label: String, uri: String, packageName: String, icon: Bitmap?): LegacyShortcut? =
        synchronized(lock) {
            val current = read()
            current.firstOrNull { it.uri == uri && it.label == label }?.let { return it }
            if (current.size >= LegacyShortcuts.MAX_COUNT) return null
            val shortcut = LegacyShortcut(UUID.randomUUID().toString(), label, uri, packageName)
            dir.mkdirs()
            if (icon != null) {
                runCatching {
                    iconFile(shortcut.id).outputStream().use { icon.compress(Bitmap.CompressFormat.PNG, 100, it) }
                }
            }
            write(current + shortcut)
            shortcut
        }

    fun remove(id: String) {
        synchronized(lock) {
            write(read().filterNot { it.id == id })
            iconFile(id).delete()
        }
    }

    /** Drops every shortcut whose package is no longer installed, and returns their ids. */
    fun removeWhere(gone: (LegacyShortcut) -> Boolean): List<String> = synchronized(lock) {
        val current = read()
        val dropped = current.filter(gone)
        if (dropped.isNotEmpty()) {
            write(current - dropped.toSet())
            dropped.forEach { iconFile(it.id).delete() }
        }
        dropped.map { it.id }
    }

    /** The stored picture, or null if it has none or cannot be read back. */
    fun icon(id: String): Bitmap? = synchronized(lock) {
        if (!LegacyShortcuts.isSafeId(id)) return null
        runCatching { BitmapFactory.decodeFile(iconFile(id).path) }.getOrNull()
    }

    private fun iconFile(id: String) = File(dir, "$id.png")

    private fun read(): List<LegacyShortcut> =
        LegacyShortcuts.fromJson(runCatching { file.readText() }.getOrNull())

    // Written beside and renamed over, so a crash half way leaves the old list, not a torn one.
    private fun write(list: List<LegacyShortcut>) {
        dir.mkdirs()
        val temp = File(dir, "shortcuts.json.tmp")
        runCatching {
            temp.writeText(LegacyShortcuts.toJson(list))
            if (!temp.renameTo(file)) {
                file.delete()
                temp.renameTo(file)
            }
        }
    }
}
