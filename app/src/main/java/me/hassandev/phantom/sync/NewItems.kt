package me.hassandev.phantom.sync

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Bundle
import kotlinx.coroutines.flow.first
import me.hassandev.phantom.MainActivity
import me.hassandev.phantom.R
import me.hassandev.phantom.data.OWN_IDEA
import me.hassandev.phantom.data.PhantomRepository
import me.hassandev.phantom.data.SettingsStore
import me.hassandev.phantom.data.model.Idea
import me.hassandev.phantom.data.model.SheetTab
import me.hassandev.phantom.data.model.ShortClip

/** What a notification is about, and so what tapping it opens. Each has its own channel and one notification. */
enum class NewItemKind(val channel: String, val channelName: String, val notificationId: Int) {
    Ideas("new-ideas", "New ideas", 50),
    Shorts("new-shorts", "Shorts to approve", 51);

    fun title(count: Int) = when (this) {
        Ideas -> if (count == 1) "New idea to review" else "$count new ideas to review"
        Shorts -> if (count == 1) "New Short to approve" else "$count new Shorts to approve"
    }
}

/** Ideas new since the last sync that wait for a decision. The user's own ideas aren't news to them. */
fun newIdeas(report: SyncReport, ideas: List<Idea>): List<Idea> {
    val ids = report.added[SheetTab.Ideas].orEmpty().toSet()
    return ideas.filter { it.id in ids && it.needsReview && !it.sourceType.equals(OWN_IDEA, ignoreCase = true) }
}

/** Shorts rendered since the last sync, whether their row is new or was a candidate before. */
fun newShorts(report: SyncReport, clips: List<ShortClip>): List<ShortClip> {
    val ids = report.rendered.toSet()
    return clips.filter { it.id in ids && it.needsApproval }
}

/** Tells the user about new ideas and Shorts found in the background: at most one notification per kind. */
class NewItems(
    private val app: Context,
    private val settings: SettingsStore,
    private val repo: PhantomRepository,
    private val appIsOpen: () -> Boolean,
) {
    private val manager get() = app.getSystemService(NotificationManager::class.java)

    fun createChannels() = manager.createNotificationChannels(
        NewItemKind.entries.map { NotificationChannel(it.channel, it.channelName, NotificationManager.IMPORTANCE_DEFAULT) },
    )

    suspend fun afterSync(report: SyncReport) {
        if (appIsOpen() || settings.get().notifyNew != true) return
        val ideas = repo.ideas.first()
        val clips = repo.clips.first()
        post(NewItemKind.Ideas, newIdeas(report, ideas).map { it.id }, ideas.filter { it.needsReview }.associate { it.id to it.idea })
        post(NewItemKind.Shorts, newShorts(report, clips).map { it.id }, clips.filter { it.needsApproval }.associate { it.id to it.displayTitle })
    }

    /** The app is on screen, which shows all of this better. */
    fun clear() = NewItemKind.entries.forEach { manager.cancel(it.notificationId) }

    /** [waiting] has the title of every item that still needs the user. */
    private fun post(kind: NewItemKind, new: List<Long>, waiting: Map<Long, String>) {
        if (new.isEmpty()) return
        // One that's still up is replaced, so its items are counted again.
        val shown = manager.activeNotifications.firstOrNull { it.id == kind.notificationId }?.notification?.extras?.getLongArray(IDS)
        val ids = (new + shown?.toList().orEmpty()).distinct().filter { it in waiting }
        val titles = ids.map { waiting.getValue(it) }
        val open = PendingIntent.getActivity(
            app, kind.notificationId,
            Intent(app, MainActivity::class.java).putExtra(MainActivity.OPEN, kind.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val style = if (titles.size == 1) Notification.BigTextStyle().bigText(titles[0])
        else Notification.InboxStyle().also { inbox ->
            titles.take(MAX_LINES).forEach(inbox::addLine)
            if (titles.size > MAX_LINES) inbox.setSummaryText("+${titles.size - MAX_LINES} more")
        }
        // Without the permission Android drops it silently.
        manager.notify(
            kind.notificationId,
            Notification.Builder(app, kind.channel)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(kind.title(titles.size))
                .setContentText(titles.first())
                .setStyle(style)
                .setNumber(titles.size)
                .setContentIntent(open)
                .setAutoCancel(true)
                .addExtras(Bundle().apply { putLongArray(IDS, ids.toLongArray()) })
                .build(),
        )
    }

    private companion object {
        const val IDS = "phantom.ids"
        const val MAX_LINES = 5
    }
}
