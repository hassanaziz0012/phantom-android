package me.hassandev.phantom.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.store by preferencesDataStore("settings")

data class AppSettings(
    val signedIn: Boolean = false,
    /** The Google account's address, when Google tells us. Stays on the phone. */
    val account: String? = null,
    val sheetId: String? = null,
    val sheetTitle: String? = null,
    /** Debug builds only: a made-up sheet instead of Google. */
    val sampleData: Boolean = false,
    val lastSyncAt: Long? = null,
    val lastUpdateCheckAt: Long = 0,
    /** The last version the user got a notification about, so each one notifies once. */
    val notifiedVersion: String? = null,
    /** Notifications about new ideas and Shorts. Null until the user has said yes or no. */
    val notifyNew: Boolean? = null,
) {
    /** False shows Setup. */
    val isSetUp: Boolean get() = sampleData || (signedIn && sheetId != null)
}

class SettingsStore(private val context: Context) {
    private object Key {
        val signedIn = booleanPreferencesKey("signed_in")
        val account = stringPreferencesKey("account")
        val sheetId = stringPreferencesKey("sheet_id")
        val sheetTitle = stringPreferencesKey("sheet_title")
        val sampleData = booleanPreferencesKey("sample_data")
        val lastSyncAt = longPreferencesKey("last_sync_at")
        val lastUpdateCheckAt = longPreferencesKey("last_update_check_at")
        val notifiedVersion = stringPreferencesKey("notified_version")
        val notifyNew = booleanPreferencesKey("notify_new")
    }

    val flow: Flow<AppSettings> = context.store.data.map { it.toSettings() }
    suspend fun get(): AppSettings = flow.first()

    suspend fun update(change: (AppSettings) -> AppSettings) {
        context.store.edit { p ->
            val s = change(p.toSettings())
            p[Key.signedIn] = s.signedIn
            p.setOrRemove(Key.account, s.account)
            p.setOrRemove(Key.sheetId, s.sheetId)
            p.setOrRemove(Key.sheetTitle, s.sheetTitle)
            p[Key.sampleData] = s.sampleData
            p.setOrRemove(Key.lastSyncAt, s.lastSyncAt)
            p[Key.lastUpdateCheckAt] = s.lastUpdateCheckAt
            p.setOrRemove(Key.notifiedVersion, s.notifiedVersion)
            p.setOrRemove(Key.notifyNew, s.notifyNew)
        }
    }

    private fun <T> androidx.datastore.preferences.core.MutablePreferences.setOrRemove(key: Preferences.Key<T>, value: T?) {
        if (value == null) remove(key) else set(key, value)
    }

    private fun Preferences.toSettings() = AppSettings(
        signedIn = this[Key.signedIn] ?: false,
        account = this[Key.account],
        sheetId = this[Key.sheetId],
        sheetTitle = this[Key.sheetTitle],
        sampleData = this[Key.sampleData] ?: false,
        lastSyncAt = this[Key.lastSyncAt],
        lastUpdateCheckAt = this[Key.lastUpdateCheckAt] ?: 0,
        notifiedVersion = this[Key.notifiedVersion],
        notifyNew = this[Key.notifyNew],
    )
}
