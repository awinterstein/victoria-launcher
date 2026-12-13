// SPDX-License-Identifier: GPL-3.0-or-later
package dev.victorialauncher.shortcut

import android.graphics.BitmapFactory
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.widget.ImageView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import dev.victorialauncher.R
import dev.victorialauncher.VictoriaApp
import dev.victorialauncher.ui.theme.VictoriaTheme

private const val STATE_ADDED = "added"

/**
 * Asks whether to keep a shortcut an app sent by broadcast (see [InstallShortcutReceiver]),
 * the one question Android 7.1 never put to anybody.
 *
 * Not exported: only this app can start it, and what it asks about comes from [LegacyPinRequests],
 * where the receiver put it after checking it.
 * It shows what the shortcut will open — the app that answers the Intent — rather than who
 * sent it, since the sender is not something a broadcast says. Nothing is kept unless Add is
 * tapped, and a second tap, a rotation or a restart cannot add it twice.
 */
class LegacyPinActivity : ComponentActivity() {
    private var added = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Tapping through a decoy overlaid on Add must not keep a shortcut meant for something
        // else on screen (SEC-L2), the same guard the system's own confirmation has.
        window.decorView.filterTouchesWhenObscured = true
        added = savedInstanceState?.getBoolean(STATE_ADDED) == true

        // Not from the Intent that started this: that is only a nudge, and the request has been
        // waiting in LegacyPinRequests, which is where the home screen finds it too.
        val request = LegacyPinRequests.pending()
        if (added || request == null) {
            finish()
            return
        }
        val uri = request.uri
        val label = request.label
        val packageName = request.packageName
        val iconBitmap = request.icon
            ?.let { runCatching { BitmapFactory.decodeByteArray(it, 0, it.size) }.getOrNull() }
        val pm = packageManager
        val icon: Drawable? = iconBitmap?.let { BitmapDrawable(resources, it) }
            ?: runCatching { pm.getApplicationIcon(packageName) }.getOrNull()
        val opens = runCatching {
            pm.getApplicationInfo(packageName, 0).loadLabel(pm).toString()
        }.getOrNull() ?: packageName

        setContent {
            VictoriaTheme {
                AlertDialog(
                    onDismissRequest = { answered() },
                    icon = { LegacyShortcutIcon(icon) },
                    title = { Text(stringResource(R.string.shortcut_pin_title)) },
                    text = {
                        Column {
                            Text(label, style = MaterialTheme.typography.titleMedium)
                            Text(
                                stringResource(R.string.shortcut_legacy_opens, opens),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = { add(label, uri, packageName, iconBitmap) }) {
                            Text(stringResource(R.string.shortcut_pin_add))
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { answered() }) {
                            Text(stringResource(R.string.action_cancel))
                        }
                    },
                )
            }
        }
    }

    /** Said no, or looked away: either way the question is closed and must not come back. */
    private fun answered() {
        LegacyPinRequests.clear()
        finish()
    }

    // Raised again by the home screen while it waits; this one is already showing it.
    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
    }

    private fun add(label: String, uri: String, packageName: String, icon: android.graphics.Bitmap?) {
        if (added) return
        added = true
        LegacyPinRequests.clear()
        val kept = (application as VictoriaApp).appRepository.addLegacyShortcut(label, uri, packageName, icon)
        if (!kept) Toast.makeText(this, R.string.shortcut_pin_failed, Toast.LENGTH_SHORT).show()
        finish()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_ADDED, added)
    }

}

@Composable
private fun LegacyShortcutIcon(drawable: Drawable?) {
    AndroidView(
        modifier = Modifier.size(48.dp),
        factory = { ctx -> ImageView(ctx) },
        update = { it.setImageDrawable(drawable) },
    )
}
