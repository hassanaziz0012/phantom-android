package me.hassandev.phantom.ui.home

import android.Manifest
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import me.hassandev.phantom.container
import me.hassandev.phantom.data.AppSettings

/** Whether new items notify. [offer] is true until the user has answered. */
class NotifyChoice(val on: Boolean, val offer: Boolean, val set: (Boolean) -> Unit)

private const val DAY_MS = 24L * 60 * 60 * 1000

/**
 * Android's permission is only asked for once the user says yes to notifications. [insist] opens the
 * system's settings when Android won't ask any more: right for a switch, too pushy for an offer.
 */
@Composable
fun rememberNotifyChoice(insist: Boolean = false): NotifyChoice {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val container = context.container
    val scope = rememberCoroutineScope()
    // Loading counts as asked, so the offer doesn't flash.
    val settings by container.settings.flow.collectAsStateWithLifecycle(AppSettings(notifyNew = false))
    var allowed by remember { mutableStateOf(context.canNotify()) }
    LifecycleResumeEffect(Unit) { allowed = context.canNotify(); onPauseOrDispose {} }
    fun save(on: Boolean) { scope.launch { container.settings.update { it.copy(notifyNew = on) } } }
    fun canAskAgain() = activity?.shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS) == true

    var couldAsk by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        allowed = granted
        // Android refused without showing its question, or the user closed it unanswered.
        val blocked = !granted && !couldAsk && !canAskAgain()
        save(granted || (insist && blocked))
        if (insist && blocked) runCatching {
            context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
        }
    }
    return NotifyChoice(
        on = settings.notifyNew == true && allowed,
        offer = settings.notifyNew == null,
        set = { on ->
            if (!on || allowed) save(on) else { couldAsk = canAskAgain(); ask.launch(Manifest.permission.POST_NOTIFICATIONS) }
        },
    )
}

/** The first day is for looking around: asking then would only get a reflex "no". */
fun Context.isSettledIn(): Boolean =
    System.currentTimeMillis() - packageManager.getPackageInfo(packageName, 0).firstInstallTime > DAY_MS

private fun Context.canNotify() = NotificationManagerCompat.from(this).areNotificationsEnabled()
