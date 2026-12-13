// SPDX-License-Identifier: GPL-3.0-or-later
// The extras and the untyped getParcelableExtra are what the broadcast is made of on the only
// releases it is ever sent on; the typed replacements are Android 13.
@file:Suppress("DEPRECATION")

package dev.victorialauncher.shortcut

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.os.Build
import android.os.SystemClock
import android.util.Log
import dev.victorialauncher.data.LegacyShortcuts
import java.io.ByteArrayOutputStream

/**
 * Android 7.1 and older apps pin a shortcut by broadcasting `INSTALL_SHORTCUT` at whichever
 * launcher is home, with an Intent, a name and a picture in the extras. From 8.0 the system
 * never sends it (it asks through `PinShortcutActivity` instead), so this does nothing there.
 *
 * Whoever holds the permission can send it, which is any app a person has installed, so
 * nothing in it is trusted and nothing is kept until a person has said yes in
 * [LegacyPinActivity]. What is passed on is rebuilt from the Intent's plain parts rather than
 * forwarded: the extras of another app's Intent can hold anything, and only what survives a
 * round trip through its URI form — primitives, no flags — is ever started later.
 */
class InstallShortcutReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        // Android 8.0+ has its own, safer way in. A broadcast arriving there is not the system's.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) return
        if (intent.action != ACTION_INSTALL_SHORTCUT) return
        Log.i(TAG, "Pin request received")
        // Every refusal below says why in the log, because from the sender's side they all look
        // the same: the app files its shortcut and nothing ever appears.
        if (!isHome(context)) return refuse("Victoria is not the home app")
        // One dialog at a time is all a person can answer; a flood is dropped, not queued.
        val now = SystemClock.elapsedRealtime()
        if (now - lastAcceptedAt < MIN_GAP_MS) return refuse("too soon after the last one")
        val request = runCatching { read(context, intent) }
            .onFailure { Log.w(TAG, "Shortcut refused: could not be read", it) }
            .getOrNull() ?: return
        lastAcceptedAt = now
        // Kept, and not only passed along, because the sender is likely to send the person home
        // straight after: see LegacyPinRequests.
        LegacyPinRequests.offer(request)
        runCatching { context.startActivity(LegacyPinRequests.showIntent(context)) }
            .onFailure { Log.w(TAG, "Shortcut dialog could not be started", it) }
    }

    private fun refuse(reason: String) {
        Log.w(TAG, "Shortcut refused: $reason")
    }

    private fun read(context: Context, broadcast: Intent): LegacyPinRequests.Request? {
        val label = LegacyShortcuts.cleanLabel(broadcast.getStringExtra(Intent.EXTRA_SHORTCUT_NAME))
            ?: return null.also { refuse("no name") }
        // Reading a parcelable out of another app's extras can throw if it was built badly.
        val target = runCatching { broadcast.getParcelableExtra<Intent>(Intent.EXTRA_SHORTCUT_INTENT) }.getOrNull()
            ?: return null.also { refuse("no intent") }

        // The Intent as it will be kept: URI form drops anything that is not a primitive extra,
        // and the flags are cleared so it starts as plainly as possible.
        val parsed = runCatching {
            Intent.parseUri(target.toUri(Intent.URI_INTENT_SCHEME), Intent.URI_INTENT_SCHEME)
        }.getOrNull() ?: return null.also { refuse("intent cannot be stored") }
        val own = context.packageName
        val facts = LegacyShortcuts.IntentFacts(
            hasSelector = target.selector != null || parsed.selector != null,
            hasClipData = target.clipData != null,
            flags = target.flags,
            hasActionOrComponent = target.action != null || target.component != null,
            targetsThisApp = target.component?.packageName == own || target.`package` == own,
        )
        if (!LegacyShortcuts.isAcceptable(facts)) return null.also { refuse("intent not acceptable: $facts") }
        parsed.flags = 0
        parsed.sourceBounds = null
        val uri = parsed.toUri(Intent.URI_INTENT_SCHEME)
        if (uri.length > LegacyShortcuts.MAX_URI_LENGTH) return null.also { refuse("intent too long") }

        // It has to open something that exists and that is open to other apps, or the shortcut
        // would be a dead icon from the first tap.
        val resolved = context.packageManager.resolveActivity(parsed, 0)?.activityInfo
            ?: return null.also { refuse("nothing opens $uri") }
        if (!resolved.exported || resolved.packageName == own) {
            return null.also { refuse("${resolved.packageName}/${resolved.name} is not open to other apps") }
        }
        val packageName = parsed.component?.packageName ?: resolved.packageName

        return LegacyPinRequests.Request(uri, label, packageName, icon(context, broadcast))
    }

    /** The picture the sender attached, scaled down and re-encoded, or null if it has none usable. */
    private fun icon(context: Context, broadcast: Intent): ByteArray? = runCatching {
        val bitmap: Bitmap? = broadcast.getParcelableExtra<Bitmap>(Intent.EXTRA_SHORTCUT_ICON)
            ?: broadcast.getParcelableExtra<Intent.ShortcutIconResource>(Intent.EXTRA_SHORTCUT_ICON_RESOURCE)
                ?.let { res ->
                    val resources = context.packageManager.getResourcesForApplication(res.packageName)
                    val id = resources.getIdentifier(res.resourceName, null, null)
                    if (id == 0) return@let null
                    @Suppress("DEPRECATION")
                    (resources.getDrawable(id) as? BitmapDrawable)?.bitmap
                }
        if (bitmap == null || bitmap.width <= 0 || bitmap.height <= 0) return@runCatching null
        val scale = minOf(1f, LegacyShortcuts.ICON_PX.toFloat() / maxOf(bitmap.width, bitmap.height))
        val scaled = if (scale < 1f) {
            Bitmap.createScaledBitmap(
                bitmap,
                (bitmap.width * scale).toInt().coerceAtLeast(1),
                (bitmap.height * scale).toInt().coerceAtLeast(1),
                true,
            )
        } else {
            bitmap
        }
        ByteArrayOutputStream().use { out ->
            scaled.compress(Bitmap.CompressFormat.PNG, 100, out)
            out.toByteArray().takeIf { it.size <= MAX_ICON_BYTES }
        }
    }.getOrNull()

    /** Only the launcher in use asks anything: a second one installed would otherwise ask too. */
    private fun isHome(context: Context): Boolean {
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val current = context.packageManager
            .resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
        return current == context.packageName
    }

    private companion object {
        const val TAG = "InstallShortcut"
        const val ACTION_INSTALL_SHORTCUT = "com.android.launcher.action.INSTALL_SHORTCUT"
        const val MIN_GAP_MS = 2_000L
        /** Well under what an Intent can carry between processes. */
        const val MAX_ICON_BYTES = 200_000

        @Volatile var lastAcceptedAt = -MIN_GAP_MS
    }
}
