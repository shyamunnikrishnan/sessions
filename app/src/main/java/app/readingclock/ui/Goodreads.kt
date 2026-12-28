package app.readingclock.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri

/**
 * Opens a Goodreads link in the Goodreads app, or in the browser when that app isn't there.
 * False if nothing can open it. It gets its own task, so the widget still comes back to the clock.
 */
fun openGoodreads(context: Context, url: String): Boolean {
    val view = Intent(Intent.ACTION_VIEW, url.toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    return listOf(Intent(view).setPackage("com.goodreads"), view).any { open(context, it) }
}

/** Opens [url] in the browser. False if there is none. */
fun openWebPage(context: Context, url: String): Boolean = open(context, Intent(Intent.ACTION_VIEW, url.toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

private fun open(context: Context, intent: Intent): Boolean =
    try {
        context.startActivity(intent)
        true
    } catch (e: ActivityNotFoundException) {
        false
    } catch (e: SecurityException) {
        false
    }
