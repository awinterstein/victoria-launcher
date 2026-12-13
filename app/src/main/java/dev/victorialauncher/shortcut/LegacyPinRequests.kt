// SPDX-License-Identifier: GPL-3.0-or-later
package dev.victorialauncher.shortcut

import android.content.Context
import android.content.Intent
import android.os.SystemClock

/**
 * The one shortcut waiting for an answer, and the means of making sure it gets one.
 *
 * An app that pins the old way sends its broadcast and then, as often as not, sends the person
 * to the home screen, which is this app. That lands within a few milliseconds of the question
 * being raised, and the question would be left behind it. So the request is kept here until it
 * is answered, and the home screen raises the question again whenever it comes forward and one
 * is still waiting. A request that nobody has answered within [MAX_AGE_MS] is forgotten, so a
 * dialog never turns up long after the app that asked has been left.
 *
 * In memory only, deliberately: it is a question for the next few seconds, not something to
 * restore after a restart.
 */
object LegacyPinRequests {
    class Request(val uri: String, val label: String, val packageName: String, val icon: ByteArray?)

    private const val MAX_AGE_MS = 8_000L

    private var current: Request? = null
    private var raisedAt = 0L

    @Synchronized
    fun offer(request: Request) {
        current = request
        raisedAt = SystemClock.elapsedRealtime()
    }

    /** The request still waiting for an answer, or null. */
    @Synchronized
    fun pending(): Request? {
        if (SystemClock.elapsedRealtime() - raisedAt > MAX_AGE_MS) current = null
        return current
    }

    /** Called once it has been answered, either way. */
    @Synchronized
    fun clear() {
        current = null
    }

    /** Brings the question to the front if one is waiting. */
    fun showIfPending(context: Context) {
        if (pending() == null) return
        runCatching { context.startActivity(showIntent(context)) }
    }

    fun showIntent(context: Context): Intent =
        Intent(context, LegacyPinActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}
