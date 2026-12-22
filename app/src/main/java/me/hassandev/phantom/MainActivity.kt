package me.hassandev.phantom

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import kotlinx.coroutines.flow.MutableStateFlow
import me.hassandev.phantom.sync.NewItemKind
import me.hassandev.phantom.ui.PhantomNav
import me.hassandev.phantom.ui.theme.PhantomTheme

class MainActivity : ComponentActivity() {
    /** Text shared from another app, until the add-idea screen takes it. */
    private val sharedText = MutableStateFlow<String?>(null)
    /** What a tapped notification is about, until its screen is open. */
    private val tapped = MutableStateFlow<NewItemKind?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // On a restore the intent is the old one, already handled.
        if (savedInstanceState == null) handle(intent)
        setContent { PhantomTheme { PhantomNav(sharedText, tapped) } }
    }

    override fun onStart() {
        super.onStart()
        container.onForeground()
    }

    override fun onStop() {
        super.onStop()
        container.onBackground()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(intent: Intent) {
        // Reopened from Recents, Android repeats the intent that first started the app.
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        intent.getStringExtra(OPEN)?.let { name -> tapped.value = NewItemKind.entries.firstOrNull { it.name == name } }
        if (intent.action != Intent.ACTION_SEND) return
        val text = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim()
        if (text.isNullOrEmpty()) return
        // Browsers share a bare link, with the page's title as the subject.
        val title = intent.getStringExtra(Intent.EXTRA_SUBJECT)?.trim().orEmpty()
        sharedText.value = if (title.isNotEmpty() && Regex("""https?://\S+""").matches(text)) "$title\n$text" else text
    }

    companion object {
        /** A [NewItemKind]'s name. */
        const val OPEN = "open"
    }
}
