package me.hassandev.phantom.ui.setup

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.io.IOException
import kotlinx.coroutines.launch
import me.hassandev.phantom.AppContainer
import me.hassandev.phantom.BuildConfig
import me.hassandev.phantom.R
import me.hassandev.phantom.container
import me.hassandev.phantom.data.AppSettings
import me.hassandev.phantom.data.model.SheetTab
import me.hassandev.phantom.data.sheet.AuthRequiredException
import me.hassandev.phantom.data.sheet.SheetsHttpException
import me.hassandev.phantom.data.sheet.parseSheetLink

/** First run: sign in with Google, then paste the sheet's link. Leaving is automatic once both are saved. */
@Composable
fun SetupScreen() {
    val container = LocalContext.current.container
    val scope = rememberCoroutineScope()
    val settings by container.settings.flow.collectAsStateWithLifecycle(AppSettings())
    val signIn = rememberSignIn()
    var link by rememberSaveable { mutableStateOf("") }
    var checking by remember { mutableStateOf(false) }
    var linkError by rememberSaveable { mutableStateOf<String?>(null) }

    // Saving closes this screen, so the notification question comes first. Without a yes, Home offers it again later.
    var save by remember { mutableStateOf<((AppSettings) -> AppSettings)?>(null) }
    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val change = save ?: return@rememberLauncherForActivityResult
        container.scope.launch {
            container.sheetSync.reset { s -> change(s).let { if (granted) it.copy(notifyNew = true) else it } }
            container.repository.refresh()
        }
    }
    fun finish(change: (AppSettings) -> AppSettings) {
        save = change
        askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    fun connect() {
        if (checking) return
        linkError = null
        val id = parseSheetLink(link)
        if (id == null) {
            linkError = "That isn't a Google Sheets link. It looks like docs.google.com/spreadsheets/d/…"
            return
        }
        checking = true
        scope.launch {
            try {
                val title = checkSheet(container, id)
                finish { it.copy(sheetId = id, sheetTitle = title) }
            } catch (e: SetupException) {
                linkError = e.message
            } finally {
                checking = false
            }
        }
    }

    Column(
        Modifier.fillMaxSize().safeDrawingPadding().imePadding().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(
            Modifier.padding(top = 32.dp).size(96.dp).background(MaterialTheme.colorScheme.primaryContainer, MaterialShapes.Cookie9Sided.toShape()),
            contentAlignment = Alignment.Center,
        ) { Icon(painterResource(R.drawable.ic_notification), null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer) }
        Text("Your content calendar, in your pocket", style = MaterialTheme.typography.displaySmallEmphasized)
        Text(
            "Phantom reads your Google Sheet straight from this phone. Nothing goes through a server.",
            style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Step(1, "Sign in with Google", done = settings.signedIn) {
            if (settings.signedIn) {
                Text(settings.account ?: "Signed in", style = MaterialTheme.typography.bodyMedium)
                // The sheet may belong to another one, and Settings can't be reached from here.
                TextButton(signIn::start, enabled = !signIn.busy) { Text("Use another account") }
            } else {
                Text("Use the account that owns the sheet. Tick every box Google shows.", style = MaterialTheme.typography.bodyMedium)
                BigButton("Sign in", signIn.busy, signIn::start)
            }
            ErrorText(signIn.error)
        }
        Step(2, "Connect the sheet", done = false) {
            Text("In Google Sheets, tap Share, then Copy link.", style = MaterialTheme.typography.bodyMedium)
            AnimatedVisibility(settings.signedIn) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        link,
                        { link = it; linkError = null },
                        Modifier.fillMaxWidth(),
                        label = { Text("Sheet link") },
                        singleLine = true,
                        isError = linkError != null,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                        keyboardActions = KeyboardActions(onGo = { connect() }),
                    )
                    BigButton("Connect", checking, ::connect, enabled = link.isNotBlank())
                    ErrorText(linkError)
                }
            }
        }
        if (BuildConfig.DEBUG) {
            TextButton({ finish { it.copy(sampleData = true, sheetTitle = "Sample calendar") } }, Modifier.align(Alignment.CenterHorizontally)) {
                Text("Use sample data")
            }
        }
    }
}

private class SetupException(message: String) : Exception(message)

/** The sheet's title, once it's clear the account can open it and it is the content calendar. */
private suspend fun checkSheet(container: AppContainer, id: String): String {
    val info = try {
        container.sheets.info(id)
    } catch (e: AuthRequiredException) {
        throw SetupException(e.message!!)
    } catch (e: SheetsHttpException) {
        throw SetupException(if (e.code == 404) "Google can't find this sheet, or this account can't open it." else e.message!!)
    } catch (_: IOException) {
        throw SetupException("Couldn't reach Google. Check your connection and try again.")
    }
    if (SheetTab.entries.none { it.title in info.tabs }) {
        throw SetupException("\"${info.title}\" isn't the content calendar: it has none of its tabs (${SheetTab.entries.joinToString { it.title }}).")
    }
    return info.title
}

@Composable
private fun Step(number: Int, title: String, done: Boolean, content: @Composable () -> Unit) {
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(32.dp).background(MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.shapes.medium),
                    contentAlignment = Alignment.Center,
                ) {
                    val tint = MaterialTheme.colorScheme.onTertiaryContainer
                    if (done) Icon(Icons.Filled.Check, "Done", Modifier.size(20.dp), tint = tint)
                    else Text("$number", style = MaterialTheme.typography.titleMediumEmphasized, color = tint)
                }
                Text(title, style = MaterialTheme.typography.titleLargeEmphasized)
            }
            content()
        }
    }
}

@Composable
private fun BigButton(text: String, busy: Boolean, onClick: () -> Unit, enabled: Boolean = true) {
    val size = ButtonDefaults.MediumContainerHeight
    Button(
        onClick, modifier = Modifier.fillMaxWidth().heightIn(size), enabled = enabled && !busy,
        shapes = ButtonDefaults.shapesFor(size), contentPadding = ButtonDefaults.contentPaddingFor(size),
    ) {
        if (busy) LoadingIndicator(Modifier.size(32.dp)) else Text(text, style = ButtonDefaults.textStyleFor(size))
    }
}

@Composable
private fun ErrorText(text: String?) {
    AnimatedVisibility(text != null) {
        Text(text.orEmpty(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
    }
}
